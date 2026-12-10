package ru.rak.ha;

import java.io.IOException;
import android.content.Context;
import android.security.NetworkSecurityPolicy;
import static ru.rak.ha.RakConnectionLog.Stage.*;
import static ru.rak.ha.RakConnectionLog.Code.*;
import java.net.ConnectException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.NoRouteToHostException;
import java.net.Proxy;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.nio.ByteBuffer;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.cert.CertificateException;
import java.security.cert.X509Certificate;
import java.util.Collection;
import java.util.Iterator;
import java.util.List;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLEngine;
import javax.net.ssl.SSLEngineResult;
import javax.net.ssl.SSLException;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509TrustManager;
import okhttp3.CookieJar;
import okhttp3.Dns;
import okhttp3.HttpUrl;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.WebSocket;
import okhttp3.WebSocketListener;
import okio.ByteString;
import org.json.JSONObject;

/**
 * One bounded inner TLS connection to the frozen v1 endpoint.
 * All blocking methods run off the UI thread; close() also cancels a blocked reader.
 * No operation is retried or moved to another channel by this class.
 */
final class RakApiTransport implements AutoCloseable {
    enum Failure { NETWORK, SECURITY_OR_PROTOCOL, ENDPOINT, CLOSED }
    static final class ConnectFailure extends IOException {
        final Failure kind;
        ConnectFailure(Failure kind) { super("RAK HA connection: " + kind.name()); this.kind = kind; }
    }

    private static final byte[] END = new byte[0];
    private static final long IO_NANOS = TimeUnit.SECONDS.toNanos(10);
    private static final int BUFFER = 131072;
    private final ArrayBlockingQueue<byte[]> inbox = new ArrayBlockingQueue<>(128);
    private final CountDownLatch opened = new CountDownLatch(1);
    private final ByteBuffer input = ByteBuffer.allocate(BUFFER), plain = ByteBuffer.allocate(BUFFER);
    private final ByteBuffer output = ByteBuffer.allocate(65536), empty = ByteBuffer.allocate(0);
    private final OkHttpClient client;
    private final SSLEngine engine;
    private final byte[] pin;
    private final String expectedServer;
    final boolean external;
    final RakConnectionLog.Trace trace;
    private volatile WebSocket socket;
    private volatile boolean closed, upgraded, connected, tlsStarted, localPolicyRejected, badFrame;
    private volatile ConnectFailure connectFailure;
    private boolean verified;
    private int requestId;
    private long started;

    private RakApiTransport(String origin, boolean external, String serverId, String spki, RakConnectionLog.Trace trace) throws Exception {
        this.trace=trace;
        this.external = external;
        trace.scheme(origin!=null&&origin.startsWith("https://"));trace.begin(URL);
        expectedServer = RakApiWire.uuid(serverId);
        pin = RakApiWire.spki(spki);
        String url = RakApiWire.websocket(origin, external);
        HttpUrl http = HttpUrl.get(url.replaceFirst("^ws", "http"));
        boolean directHttp = url.startsWith("ws:");
        boolean literalHost = http.host().contains(":") || http.host().matches("[0-9.]+");
        trace.scheme(!directHttp);trace.ok();
        trace.begin(HTTP_POLICY);
        if(directHttp&&!NetworkSecurityPolicy.getInstance().isCleartextTrafficPermitted(http.host())){trace.event(HTTP_POLICY,DENIED);throw new ConnectFailure(Failure.SECURITY_OR_PROTOCOL);}else trace.event(HTTP_POLICY,directHttp?OK:SKIPPED);
        trace.begin(LAN_POLICY);
        if (directHttp && literalHost
                && !RakApiWire.localAddress(InetAddress.getByName(http.host())))
            throw new ConnectFailure(Failure.SECURITY_OR_PROTOCOL);
        trace.event(LAN_POLICY,directHttp?OK:SKIPPED);
        // Numeric IP origins do not require DNS, and OkHttp may bypass the DNS callback.
        if(literalHost)trace.event(DNS,SKIPPED);

        OkHttpClient.Builder builder = new OkHttpClient.Builder().proxy(Proxy.NO_PROXY)
                .cookieJar(CookieJar.NO_COOKIES).followRedirects(false).followSslRedirects(false)
                .retryOnConnectionFailure(false).connectTimeout(3, TimeUnit.SECONDS)
                .readTimeout(10, TimeUnit.SECONDS).writeTimeout(10, TimeUnit.SECONDS)
                .socketFactory(new javax.net.SocketFactory(){
                    @Override public java.net.Socket createSocket(){
                        return new java.net.Socket(){
                            @Override public void connect(java.net.SocketAddress endpoint,int timeout)throws IOException{
                                trace.begin(TCP);
                                try{super.connect(endpoint,timeout);connected=true;trace.ok();
                                    if(directHttp){trace.event(OUTER_TLS,SKIPPED);trace.begin(WEBSOCKET);}
                                    else{tlsStarted=true;trace.begin(OUTER_TLS);}
                                }catch(IOException e){trace.fail(e);throw e;}
                            }
                        };
                    }
                    // OkHttp's direct route uses the no-argument factory method.
                    @Override public java.net.Socket createSocket(String h,int p)throws IOException{return javax.net.SocketFactory.getDefault().createSocket(h,p);}
                    @Override public java.net.Socket createSocket(String h,int p,InetAddress l,int lp)throws IOException{return javax.net.SocketFactory.getDefault().createSocket(h,p,l,lp);}
                    @Override public java.net.Socket createSocket(InetAddress h,int p)throws IOException{return javax.net.SocketFactory.getDefault().createSocket(h,p);}
                    @Override public java.net.Socket createSocket(InetAddress h,int p,InetAddress l,int lp)throws IOException{return javax.net.SocketFactory.getDefault().createSocket(h,p,l,lp);}
                });
        builder.dns(host -> {
            if(literalHost)return java.util.Collections.singletonList(InetAddress.getByName(host));
            trace.begin(DNS);
            List<InetAddress> addresses;
            try{addresses=Dns.SYSTEM.lookup(host);trace.ok();}catch(UnknownHostException e){trace.fail(e);throw e;}
            if(directHttp){
                trace.begin(LAN_POLICY);
                for (InetAddress address : addresses) if (!RakApiWire.localAddress(address)) {
                    localPolicyRejected = true;trace.event(LAN_POLICY,DENIED);
                    throw new UnknownHostException("Not a direct local destination");
                }
                trace.ok();
            }
            return addresses;
        });
        client = builder.build();
        SSLContext context = SSLContext.getInstance("TLSv1.3");
        context.init(null, new TrustManager[]{new PinTrust(pin,trace)}, null);
        engine = context.createSSLEngine(RakApiWire.HOST, 443);
        engine.setUseClientMode(true);
        engine.setEnabledProtocols(new String[]{"TLSv1.3"});
    }

    static RakApiTransport open(String origin, boolean external, String serverId, String spki) throws Exception {
        return open(null,origin,external,serverId,spki);
    }
    static RakApiTransport open(Context context,String origin,boolean external,String serverId,String spki)throws Exception {
        return open(origin,external,serverId,spki,new RakConnectionLog.Trace(context,external));
    }
    private static RakApiTransport open(String origin,boolean external,String serverId,String spki,RakConnectionLog.Trace trace)throws Exception {
        RakApiTransport transport;
        try{transport=new RakApiTransport(origin,external,serverId,spki,trace);}catch(Exception e){trace.fail(e);trace.attach(e);throw e;}
        try {
            transport.connect(RakApiWire.websocket(origin, external));
            trace.begin(SERVER_INFO);
            JSONObject info = transport.exchange("server.info", null);
            if (!(info.opt("api_version") instanceof Integer) || info.getInt("api_version") != 1
                    || !serverId.equals(info.opt("server_id")))
                throw new ConnectFailure(Failure.SECURITY_OR_PROTOCOL);
            trace.ok();transport.verified = true;
            return transport;
        } catch (Exception failure) {
            trace.fail(failure);transport.close();
            // The only permitted fallback category comes from an outer pre-connect network failure.
            if (failure instanceof ConnectFailure){trace.attach(failure);throw failure;}
            if (failure instanceof InterruptedException) Thread.currentThread().interrupt();
            ConnectFailure safe=new ConnectFailure(Failure.SECURITY_OR_PROTOCOL);trace.attach(safe);throw safe;
        }
    }

    static RakApiTransport openPreferred(String local, String external, String serverId, String spki) throws Exception {
        return openPreferred(null,local,external,serverId,spki);
    }
    static RakApiTransport openPreferred(Context context,String local,String external,String serverId,String spki)throws Exception {
        if (local != null && !local.isEmpty()) {
            RakConnectionLog.Trace trace=new RakConnectionLog.Trace(context,false);
            try { return open(local,false,serverId,spki,trace); }
            catch (ConnectFailure failure) {
                if (failure.kind != Failure.NETWORK || external == null || external.isEmpty()) {trace.event(FALLBACK,DENIED);throw failure;}
                trace.event(FALLBACK,NETWORK_FALLBACK);
            }
        }
        if (external == null || external.isEmpty()) throw new ConnectFailure(Failure.NETWORK);
        return open(context,external, true, serverId, spki);
    }

    private static boolean preconnectNetwork(Throwable cause) {
        boolean network = false;
        for (Throwable item = cause; item != null; item = item.getCause()) {
            if (item instanceof SSLException || item instanceof java.net.ProtocolException) return false;
            if (item instanceof UnknownHostException || item instanceof ConnectException
                    || item instanceof NoRouteToHostException || item instanceof SocketTimeoutException) network = true;
            if (item == item.getCause()) break;
        }
        return network;
    }

    private void connect(String url) throws Exception {
        started = System.nanoTime();
        socket = client.newWebSocket(new Request.Builder().url(url).build(), new WebSocketListener() {
            @Override public void onOpen(WebSocket ws, Response response) {
                if(closed){ws.cancel();return;}
                if(url.startsWith("wss:")){trace.ok();trace.begin(WEBSOCKET);}
                trace.http(response.code());trace.ok();upgraded = true;
                opened.countDown();
            }
            @Override public void onFailure(WebSocket ws, Throwable error, Response response) {
                if(closed)return;
                if(response!=null){if(response.handshake()!=null&&trace.stage()==OUTER_TLS){trace.ok();trace.begin(WEBSOCKET);}trace.http(response.code());}
                trace.fail(error);
                Failure kind = response != null ? Failure.ENDPOINT
                        : !upgraded && !connected && !tlsStarted && !localPolicyRejected && preconnectNetwork(error)
                        ? Failure.NETWORK : Failure.SECURITY_OR_PROTOCOL;
                connectFailure = new ConnectFailure(kind);
                inbox.offer(END);
                opened.countDown();
            }
            @Override public void onClosing(WebSocket ws, int code, String reason) { ws.close(1000, null); }
            @Override public void onClosed(WebSocket ws, int code, String reason) { inbox.offer(END); opened.countDown(); }
            @Override public void onMessage(WebSocket ws, String text) { rejectFrame(ws); }
            @Override public void onMessage(WebSocket ws, ByteString bytes) {
                if (bytes.size() < 1 || bytes.size() > RakApiWire.MAX_FRAME || !inbox.offer(bytes.toByteArray()))
                    rejectFrame(ws);
            }
        });
        if (closed) { socket.cancel(); throw new ConnectFailure(Failure.CLOSED); }
        if (!opened.await(10, TimeUnit.SECONDS)) { trace.fail(new java.net.SocketTimeoutException());throw new ConnectFailure(Failure.SECURITY_OR_PROTOCOL); }
        if (!upgraded) throw connectFailure == null ? new ConnectFailure(Failure.SECURITY_OR_PROTOCOL) : connectFailure;
        trace.begin(INNER_TLS);engine.beginHandshake();
        long deadline = deadline();
        handshake(deadline);
        if (!"TLSv1.3".equals(engine.getSession().getProtocol())) throw new SSLException("TLS version");
        trace.ok();trace.begin(SERVER_KEY);
        java.security.cert.Certificate[] chain = engine.getSession().getPeerCertificates();
        if (chain.length != 1 || !(chain[0] instanceof X509Certificate)) throw new SSLException("TLS identity");
        new PinTrust(pin).checkServerTrusted(new X509Certificate[]{(X509Certificate) chain[0]}, "EC");trace.ok();
    }

    private void rejectFrame(WebSocket ws) {
        badFrame = true;
        ws.cancel();
        inbox.offer(END);
    }

    private static long deadline() { return System.nanoTime() + IO_NANOS; }
    private void check(long deadline) throws IOException {
        if(System.nanoTime()>=deadline)throw new java.net.SocketTimeoutException();
        if (closed || badFrame) throw new IOException("RAK HA transport closed or timed out");
    }

    private void receive(long deadline) throws Exception {
        check(deadline);
        byte[] bytes = inbox.poll(Math.max(1, deadline - System.nanoTime()), TimeUnit.NANOSECONDS);
        if(bytes==null)throw new java.net.SocketTimeoutException();
        if (bytes.length == 0 || bytes.length > input.remaining()) throw new IOException("RAK HA TLS input");
        input.put(bytes);
    }

    private void tasks(long deadline) throws IOException {
        Runnable task;
        while ((task = engine.getDelegatedTask()) != null) { check(deadline); task.run(); }
    }

    private SSLEngineResult wrap(ByteBuffer source, long deadline) throws Exception {
        check(deadline);
        output.clear();
        SSLEngineResult result = engine.wrap(source, output);
        if (result.getStatus() != SSLEngineResult.Status.OK) throw new SSLException("TLS wrap");
        output.flip();
        while (output.hasRemaining()) {
            check(deadline);
            byte[] part = new byte[Math.min(output.remaining(), RakApiWire.MAX_FRAME)];
            output.get(part);
            if (!socket.send(ByteString.of(part))) throw new IOException("RAK HA TLS send");
        }
        return result;
    }

    private SSLEngineResult unwrap(long deadline) throws Exception {
        for (int i = 0; i < 128; i++) {
            check(deadline);
            input.flip();
            SSLEngineResult result = engine.unwrap(input, plain);
            input.compact();
            if (result.getStatus() == SSLEngineResult.Status.BUFFER_UNDERFLOW) receive(deadline);
            else if (result.getStatus() == SSLEngineResult.Status.OK) return result;
            else throw new SSLException("TLS unwrap");
        }
        throw new SSLException("TLS input budget");
    }

    private void handshake(long deadline) throws Exception {
        for (int i = 0; i < 128; i++) {
            check(deadline);
            String status = engine.getHandshakeStatus().name();
            switch (status) {
                case "NOT_HANDSHAKING": case "FINISHED": return;
                case "NEED_WRAP": wrap(empty, deadline); break;
                case "NEED_TASK": tasks(deadline); break;
                case "NEED_UNWRAP": case "NEED_UNWRAP_AGAIN": unwrap(deadline); break;
                default: throw new SSLException("TLS handshake state");
            }
        }
        throw new SSLException("TLS handshake budget");
    }

    private byte[] exact(int size, long deadline) throws Exception {
        for (int i = 0; plain.position() < size; i++) {
            if (i >= 128) throw new IOException("RAK HA response budget");
            handshake(deadline);
            unwrap(deadline);
        }
        plain.flip();
        byte[] value = new byte[size];
        plain.get(value);
        plain.compact();
        return value;
    }

    // Callers must authenticate via RakApiSession. Never reuse this connection after uncertain IO.
    synchronized JSONObject request(String operation, JSONObject fields) throws Exception {
        if (!verified) throw new ConnectFailure(Failure.SECURITY_OR_PROTOCOL);
        return exchange(operation, fields);
    }

    private JSONObject exchange(String operation, JSONObject fields) throws Exception {
        if (closed || requestId >= RakApiWire.MAX_REQUESTS
                || System.nanoTime() - started >= TimeUnit.SECONDS.toNanos(285))
            throw new ConnectFailure(Failure.CLOSED);
        JSONObject request = new JSONObject();
        if (fields != null) for (Iterator<String> it = fields.keys(); it.hasNext();) {
            String key = it.next();
            if ("id".equals(key) || "op".equals(key)) throw new IllegalArgumentException("Reserved request field");
            request.put(key, fields.get(key));
        }
        int id = requestId + 1;
        request.put("id", id).put("op", operation);
        byte[] raw = request.toString().getBytes(StandardCharsets.UTF_8);
        if (raw.length < 1 || raw.length > RakApiWire.MAX_REQUEST) throw new IllegalArgumentException("RAK HA request size");
        ByteBuffer data = ByteBuffer.allocate(raw.length + 4).putInt(raw.length).put(raw);
        data.flip();
        requestId = id;
        try {
            long deadline = deadline();
            for (int i = 0; data.hasRemaining(); i++) {
                if (i >= 128) throw new IOException("RAK HA write budget");
                handshake(deadline);
                wrap(data, deadline);
            }
            int size = RakApiWire.responseSize(ByteBuffer.wrap(exact(4, deadline)).getInt());
            String json = StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(exact(size, deadline))).toString();
            JSONObject response = new JSONObject(json);
            if (!(response.opt("id") instanceof Integer) || response.getInt("id") != id
                    || !(response.opt("ok") instanceof Boolean) || response.length() != 3)
                throw new IOException("RAK HA response envelope");
            if (response.getBoolean("ok")) {
                if (!(response.opt("result") instanceof JSONObject)) throw new IOException("RAK HA response result");
                return response.getJSONObject("result");
            }
            Object error = response.opt("error");
            if (!"forbidden".equals(error) && !"unavailable".equals(error)) throw new IOException("RAK HA response error");
            throw new Refused("forbidden".equals(error));
        } catch (Refused refusal) {
            throw refusal;
        } catch (Exception failure) {
            close();
            if (failure instanceof InterruptedException) Thread.currentThread().interrupt();
            trace.fail(failure);IOException safe=new IOException("RAK HA request interrupted; outcome may be unknown");trace.attach(safe);throw safe;
        }
    }

    static final class Refused extends IOException {
        final boolean forbidden;
        Refused(boolean forbidden) { super(forbidden ? "RAK HA forbidden" : "RAK HA unavailable"); this.forbidden = forbidden; }
    }

    @Override public void close() {
        closed = true;
        WebSocket ws = socket;
        if (ws != null) ws.cancel();
        inbox.offer(END);
        opened.countDown();
        client.dispatcher().executorService().shutdownNow();
        client.connectionPool().evictAll();
    }

    private static final class PinTrust implements X509TrustManager {
        private final byte[] pin;
        final RakConnectionLog.Trace trace;
        PinTrust(byte[] pin) { this(pin,null); }
        PinTrust(byte[] pin,RakConnectionLog.Trace trace){this.pin=pin.clone();this.trace=trace;}
        @Override public X509Certificate[] getAcceptedIssuers() { return new X509Certificate[0]; }
        @Override public void checkClientTrusted(X509Certificate[] chain, String authType) throws CertificateException {
            throw new CertificateException("Client certificate not accepted");
        }
        @Override public void checkServerTrusted(X509Certificate[] chain, String authType) throws CertificateException {
            if(trace!=null)trace.begin(SERVER_KEY);
            try {
                if (chain == null || chain.length != 1) throw new CertificateException("Invalid TLS chain");
                X509Certificate cert = chain[0];
                if (!MessageDigest.isEqual(cert.getPublicKey().getEncoded(), pin)
                        || !cert.getIssuerX500Principal().equals(cert.getSubjectX500Principal())
                        || cert.getBasicConstraints() != -1) throw new CertificateException("Invalid TLS identity");
                cert.checkValidity();
                cert.verify(cert.getPublicKey());
                Collection<List<?>> names = cert.getSubjectAlternativeNames();
                if (names != null) for (List<?> name : names)
                    if (name.size() >= 2 && Integer.valueOf(2).equals(name.get(0))
                            && RakApiWire.HOST.equals(name.get(1))) {if(trace!=null){trace.ok();trace.begin(INNER_TLS);}return;}
                throw new CertificateException("Invalid TLS name");
            } catch (CertificateException error) { throw error; }
            catch (Exception error) { throw new CertificateException("Invalid TLS identity"); }
        }
    }
}
