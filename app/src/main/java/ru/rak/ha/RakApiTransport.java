package ru.rak.ha;

import android.content.Context;
import android.os.Looper;
import static ru.rak.ha.RakConnectionLog.Stage.*;
import static ru.rak.ha.RakConnectionLog.Code.*;
import java.io.IOException;
import java.net.*;
import java.nio.ByteBuffer;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.cert.CertificateException;
import java.security.cert.X509Certificate;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import javax.net.ssl.*;
import okhttp3.*;
import org.json.JSONObject;

/** Sequential HTTPS JSON session. No transport retry or route change after session creation. */
final class RakApiTransport implements AutoCloseable {
    enum Failure { NETWORK, SECURITY_OR_PROTOCOL, ENDPOINT, CLOSED }
    static final class ConnectFailure extends IOException {
        final Failure kind;
        ConnectFailure(Failure kind) { super("RAK HA connection: "+kind.name()); this.kind=kind; }
    }
    static final class Refused extends IOException {
        final boolean forbidden;
        Refused(boolean forbidden){super(forbidden?"RAK HA forbidden":"RAK HA unavailable");this.forbidden=forbidden;}
    }
    private static final MediaType JSON=MediaType.get("application/json; charset=utf-8");
    private static final ThreadPoolExecutor CLEANUP=new ThreadPoolExecutor(1,1,15,TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(8),r->{Thread t=new Thread(r,"rak-session-close");t.setDaemon(true);return t;},new ThreadPoolExecutor.AbortPolicy());
    static { CLEANUP.allowCoreThreadTimeOut(true); }
    private final OkHttpClient client;
    private final String origin;
    final boolean external;
    final RakConnectionLog.Trace trace;
    private final Object lifecycle=new Object();
    private volatile String token;
    private volatile boolean closed,verified,tcpConnected,tlsStarted,localRejected;
    private volatile Call activeCall;
    private volatile int requestId;
    private long started;

    private RakApiTransport(String address,boolean external,String serverId,String spki,RakConnectionLog.Trace trace)throws Exception{
        this.external=external;this.trace=trace;
        trace.scheme(true);trace.begin(URL);
        origin=RakApiWire.origin(address,external);
        RakApiWire.uuid(serverId);
        byte[] pin=RakApiWire.spki(spki);
        HttpUrl url=HttpUrl.get(origin);
        trace.ok();
        boolean numeric=url.host().matches("[0-9.]+")||url.host().contains(":");
        trace.begin(LAN_POLICY);
        if(!external&&numeric&&!RakApiWire.localAddress(InetAddress.getByName(url.host()))){
            trace.event(LAN_POLICY,DENIED);throw new ConnectFailure(Failure.SECURITY_OR_PROTOCOL);
        }
        trace.event(LAN_POLICY,external?SKIPPED:OK);
        if(numeric)trace.event(DNS,SKIPPED);
        OkHttpClient.Builder builder=new OkHttpClient.Builder()
            .proxy(Proxy.NO_PROXY).cookieJar(CookieJar.NO_COOKIES)
            .authenticator(okhttp3.Authenticator.NONE).proxyAuthenticator(okhttp3.Authenticator.NONE)
            .followRedirects(false).followSslRedirects(false).retryOnConnectionFailure(false)
            .connectTimeout(3,TimeUnit.SECONDS).readTimeout(35,TimeUnit.SECONDS)
            .writeTimeout(10,TimeUnit.SECONDS).callTimeout(45,TimeUnit.SECONDS)
            .connectionPool(new ConnectionPool(1,30,TimeUnit.SECONDS))
            // A POST may cross the network interceptor at most once, even on HTTP-level follow-ups.
            .addNetworkInterceptor(chain->{
                AtomicBoolean once=chain.request().tag(AtomicBoolean.class);
                if(once==null||!once.compareAndSet(false,true))throw new ProtocolException("HTTP follow-up refused");
                RakConnectionLog.Stage phase=chain.request().tag(RakConnectionLog.Stage.class);
                if(phase!=null)trace.begin(phase);
                return chain.proceed(chain.request());
            })
            .dns(host->{
                List<InetAddress> addresses=Dns.SYSTEM.lookup(host);
                if(!external)for(InetAddress ip:addresses)if(!RakApiWire.localAddress(ip)){
                    localRejected=true;trace.event(LAN_POLICY,DENIED);throw new UnknownHostException("Not a local address");
                }
                return addresses;
            })
            .eventListener(new okhttp3.EventListener(){
                @Override public void dnsStart(Call call,String domain){if(!numeric)trace.begin(DNS);}
                @Override public void dnsEnd(Call call,String domain,List<InetAddress> addresses){if(!numeric)trace.event(DNS,OK);}
                @Override public void connectStart(Call call,InetSocketAddress address,Proxy proxy){trace.begin(TCP);}
                @Override public void secureConnectStart(Call call){tcpConnected=true;tlsStarted=true;trace.event(TCP,OK);trace.begin(TLS);}
                @Override public void secureConnectEnd(Call call,Handshake handshake){trace.event(TLS,OK);}
                @Override public void connectEnd(Call call,InetSocketAddress address,Proxy proxy,Protocol protocol){tcpConnected=true;trace.event(TCP,OK);}
            });
        if(!external){
            X509TrustManager trust=new PinTrust(pin,trace);
            SSLContext tls=SSLContext.getInstance("TLSv1.3");
            tls.init(null,new TrustManager[]{trust},null);
            builder.sslSocketFactory(tls.getSocketFactory(),trust)
                .connectionSpecs(Collections.singletonList(new ConnectionSpec.Builder(ConnectionSpec.MODERN_TLS).tlsVersions(TlsVersion.TLS_1_3).build()));
            // The default OkHttp hostname verifier additionally checks the actual IP SAN.
        }else builder.connectionSpecs(Collections.singletonList(ConnectionSpec.MODERN_TLS));
        client=builder.build();
    }
    static RakApiTransport open(String origin,boolean external,String serverId,String spki)throws Exception{
        return open(null,origin,external,serverId,spki);
    }
    static RakApiTransport open(Context context,String origin,boolean external,String serverId,String spki)throws Exception{
        return open(origin,external,serverId,spki,new RakConnectionLog.Trace(context,external));
    }
    private static RakApiTransport open(String origin,boolean external,String serverId,String spki,RakConnectionLog.Trace trace)throws Exception{
        RakApiTransport t=null;
        try{
            t=new RakApiTransport(origin,external,serverId,spki,trace);
            if(!external&&trace.localPermissionMissing()){
                trace.begin(LAN_PERMISSION);throw new ConnectFailure(Failure.NETWORK);
            }
            t.started=System.nanoTime();trace.begin(SESSION);
            JSONObject created=t.post("session",new JSONObject(),null,201,false);
            if(!(created.opt("api_version") instanceof Integer)||created.getInt("api_version")!=2||
               !(created.opt("expires_in") instanceof Integer)||created.getInt("expires_in")!=60||created.length()!=3)
                throw new ProtocolException("Invalid session response");
            t.token=RakApiWire.nonce(RakApiIdentity.string(created,"session"));
            trace.event(SESSION,OK);trace.begin(SERVER_INFO);
            JSONObject info=t.exchange("server.info",null);
            if(!(info.opt("api_version") instanceof Integer)||info.getInt("api_version")!=2||
                !serverId.equals(info.opt("server_id")))throw new ProtocolException("Unexpected API or server identity");
            trace.ok();t.verified=true;return t;
        }catch(Exception e){
            Failure kind=e instanceof ConnectFailure?((ConnectFailure)e).kind:
                    t!=null&&!t.tcpConnected&&!t.tlsStarted&&!t.localRejected&&t.token==null&&preconnectNetwork(e)
                    ?Failure.NETWORK:Failure.SECURITY_OR_PROTOCOL;
            if(!external&&kind==Failure.NETWORK&&trace.localPermissionMissing()&&trace.stage()!=LAN_PERMISSION)
                trace.begin(LAN_PERMISSION);
            trace.fail(e);
            ConnectFailure safe=new ConnectFailure(kind);trace.attach(safe);if(t!=null)t.close();throw safe;
        }
    }
    static RakApiTransport openPreferred(String local,String external,String serverId,String spki)throws Exception{
        return openPreferred(null,local,external,serverId,spki);
    }
    static RakApiTransport openPreferred(Context context,String local,String external,String serverId,String spki)throws Exception{
        if(local!=null&&!local.isEmpty()){
            RakConnectionLog.Trace trace=new RakConnectionLog.Trace(context,false);
            try{return open(local,false,serverId,spki,trace);}
            catch(ConnectFailure failure){
                if(failure.kind!=Failure.NETWORK||external==null||external.isEmpty()){
                    trace.event(FALLBACK,DENIED);throw failure;
                }
                trace.event(FALLBACK,NETWORK_FALLBACK);
            }
        }
        if(external==null||external.isEmpty()){
            RakConnectionLog.Trace trace=new RakConnectionLog.Trace(context,false);
            trace.begin(ADDRESS_REQUIRED);
            ConnectFailure failure=new ConnectFailure(Failure.SECURITY_OR_PROTOCOL);
            trace.fail(failure);trace.attach(failure);throw failure;
        }
        return open(context,external,true,serverId,spki);
    }
    private static boolean preconnectNetwork(Throwable cause){
        boolean network=false;
        for(Throwable item=cause;item!=null;item=item.getCause()){
            if(item instanceof SSLException||item instanceof ProtocolException||item instanceof CertificateException)return false;
            if(item instanceof UnknownHostException||item instanceof ConnectException||
                item instanceof NoRouteToHostException||item instanceof SocketTimeoutException)network=true;
            // A generic SocketException is not proof of network unavailability.
            // Only explicit route/connect errno may justify switching HTTPS origins.
            if(item instanceof android.system.ErrnoException){
                int errno=((android.system.ErrnoException)item).errno;
                if(errno==android.system.OsConstants.ENETUNREACH||errno==android.system.OsConstants.EHOSTUNREACH||
                   errno==android.system.OsConstants.ENETDOWN||errno==android.system.OsConstants.ECONNREFUSED||
                   errno==android.system.OsConstants.ETIMEDOUT)network=true;
            }
            if(item==item.getCause())break;
        }
        return network;
    }
    private JSONObject post(String op,JSONObject body,String session,int status,boolean cleanup)throws Exception{
        byte[] bytes=body.toString().getBytes(StandardCharsets.UTF_8);
        if(bytes.length<1||bytes.length>RakApiWire.MAX_REQUEST)throw new IllegalArgumentException("Request size");
        Request.Builder request=new Request.Builder().url(RakApiWire.endpoint(origin,external,op))
            .post(new RequestBody(){
                @Override public MediaType contentType(){return JSON;}
                @Override public long contentLength(){return bytes.length;}
                @Override public boolean isOneShot(){return true;}
                @Override public void writeTo(okio.BufferedSink sink)throws IOException{sink.write(bytes);}
            }).header("Accept","application/json")
            .header("Cache-Control","no-store").tag(AtomicBoolean.class,new AtomicBoolean());
        if(session!=null)request.header("X-RAK-Session",session);
        if(!cleanup)request.tag(RakConnectionLog.Stage.class,trace.stage());
        Call call=client.newCall(request.build());
        if(!cleanup)synchronized(lifecycle){
            if(closed)throw new ConnectFailure(Failure.CLOSED);
            activeCall=call;
        }
        else call.timeout().timeout(3,TimeUnit.SECONDS);
        RakConnectionLog.Stage stage=trace.stage();
        try(Response response=call.execute()){
            if(!cleanup){trace.begin(stage);trace.http(response.code());}
            if(response.code()!=status){
                if(response.code()==403&&session!=null)throw new Refused(true);
                throw new ConnectFailure(Failure.ENDPOINT);
            }
            ResponseBody payload=response.body();
            if(payload==null||payload.contentType()==null||!"application".equals(payload.contentType().type())||
               !"json".equals(payload.contentType().subtype()))throw new ProtocolException("Invalid response media type");
            if(payload.contentLength()>RakApiWire.MAX_RESPONSE)throw new ProtocolException("Response size");
            okio.BufferedSource source=payload.source();
            if(source.request((long)RakApiWire.MAX_RESPONSE+1))throw new ProtocolException("Response size");
            byte[] raw=source.readByteArray();RakApiWire.responseSize(raw.length);
            String json=StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(raw)).toString();
            org.json.JSONTokener parser=new org.json.JSONTokener(json);
            Object result=parser.nextValue();
            if(!(result instanceof JSONObject)||parser.nextClean()!=0)throw new ProtocolException("Invalid JSON response");
            return (JSONObject)result;
        }finally{
            if(!cleanup)synchronized(lifecycle){if(activeCall==call)activeCall=null;}
        }
    }
    synchronized JSONObject request(String operation,JSONObject fields)throws Exception{
        if(!verified)throw new ConnectFailure(Failure.SECURITY_OR_PROTOCOL);
        return exchange(operation,fields);
    }
    private JSONObject exchange(String op,JSONObject fields)throws Exception{
        if(closed||requestId>=RakApiWire.MAX_REQUESTS-1||
            System.nanoTime()-started>=TimeUnit.SECONDS.toNanos(850))throw new ConnectFailure(Failure.CLOSED);
        JSONObject request=new JSONObject();
        if(fields!=null)for(Iterator<String> it=fields.keys();it.hasNext();){
            String key=it.next();
            if("id".equals(key)||"op".equals(key))throw new IllegalArgumentException("Reserved request field");
            request.put(key,fields.get(key));
        }
        int id=++requestId;
        request.put("id",id).put("op",op);
        try{
            JSONObject response=post(op,request,token,200,false);
            if(!(response.opt("id") instanceof Integer)||response.getInt("id")!=id||
               !(response.opt("ok") instanceof Boolean)||response.length()!=3)throw new ProtocolException("Invalid response envelope");
            if(response.getBoolean("ok")){
                if(!(response.opt("result") instanceof JSONObject))throw new ProtocolException("Invalid response result");
                JSONObject result=response.getJSONObject("result");
                if("session.close".equals(op))token=null;
                return result;
            }
            Object error=response.opt("error");
            if(!"forbidden".equals(error)&&!"unavailable".equals(error))throw new ProtocolException("Invalid response error");
            throw new Refused("forbidden".equals(error));
        }catch(Refused e){trace.fail(e);trace.attach(e);throw e;}
        catch(Exception e){
            trace.fail(e);trace.attach(e);
            if(e instanceof ConnectFailure){close();throw e;}
            if(e instanceof SSLException||e instanceof ProtocolException||e instanceof org.json.JSONException){
                ConnectFailure safe=new ConnectFailure(Failure.SECURITY_OR_PROTOCOL);trace.attach(safe);close();throw safe;
            }
            IOException safe=new IOException("RAK HA request interrupted; outcome may be unknown");trace.attach(safe);close();throw safe;
        }
    }
    @Override public void close(){
        final String session;final int id;final Call pending;
        synchronized(lifecycle){
            if(closed)return;
            closed=true;session=token;token=null;id=requestId+1;pending=activeCall;
            if(pending!=null)pending.cancel();
        }
        Runnable dispose=()->{
            try{
                if(session!=null&&id<=RakApiWire.MAX_REQUESTS)
                    post("session.close",new JSONObject().put("id",id).put("op","session.close"),session,200,true);
            }catch(Exception ignored){/* no retry, session expires on server */}
            finally{client.dispatcher().cancelAll();client.connectionPool().evictAll();client.dispatcher().executorService().shutdownNow();}
        };
        if(Looper.myLooper()!=Looper.getMainLooper()&&pending==null)dispose.run();
        else try{CLEANUP.execute(dispose);}catch(RejectedExecutionException ignored){client.dispatcher().cancelAll();client.connectionPool().evictAll();}
    }
    private static final class PinTrust implements X509TrustManager {
        final byte[] pin;final RakConnectionLog.Trace trace;
        PinTrust(byte[] pin,RakConnectionLog.Trace trace){this.pin=pin.clone();this.trace=trace;}
        @Override public X509Certificate[] getAcceptedIssuers(){return new X509Certificate[0];}
        @Override public void checkClientTrusted(X509Certificate[] chain,String authType)throws CertificateException{throw new CertificateException("Client certificate refused");}
        @Override public void checkServerTrusted(X509Certificate[] chain,String authType)throws CertificateException{
            trace.begin(SERVER_KEY);
            try{
                if(chain==null||chain.length!=1)throw new CertificateException("Invalid chain");
                X509Certificate cert=chain[0];
                if(!MessageDigest.isEqual(cert.getPublicKey().getEncoded(),pin)||
                   !cert.getIssuerX500Principal().equals(cert.getSubjectX500Principal())||cert.getBasicConstraints()!=-1)
                    throw new CertificateException("Invalid identity");
                cert.checkValidity();cert.verify(cert.getPublicKey());trace.ok();
            }catch(CertificateException e){throw e;}
            catch(Exception e){throw new CertificateException("Invalid identity");}
        }
    }
}
