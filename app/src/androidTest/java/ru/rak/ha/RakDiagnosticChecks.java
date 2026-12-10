package ru.rak.ha;

import android.content.Context;
import org.json.*;
import java.net.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.KeyPairGenerator;
import java.security.spec.ECGenParameterSpec;
import java.util.UUID;

/** Loopback fixtures and private journal only. No HA requests or vehicle operations. */
final class RakDiagnosticChecks {
    static void require(boolean ok){if(!ok)throw new AssertionError("Diagnostic assertion");}
    static void run(Context c)throws Exception {
        RakConnectionLog.clear(c);
        KeyPairGenerator gen=KeyPairGenerator.getInstance("EC");gen.initialize(new ECGenParameterSpec("secp256r1"));
        String key=RakApiWire.b64(gen.generateKeyPair().getPublic().getEncoded()),id=UUID.randomUUID().toString();
        for(int code:new int[]{400,403,429,503})http(c,key,id,code);
        http(c,key,id,0);
        tls(c,key,id,true);
        tls(c,key,id,false);
        int unused;
        try(ServerSocket s=new ServerSocket(0,1,InetAddress.getByName("127.0.0.1"))){unused=s.getLocalPort();}
        try(RakApiTransport ignored=RakApiTransport.open(c,"http://127.0.0.1:"+unused,false,id,key)){throw new AssertionError();}
        catch(RakApiTransport.ConnectFailure e){require(e.kind==RakApiTransport.Failure.NETWORK&&RakConnectionLog.diagnostic(e).stage==RakConnectionLog.Stage.TCP);}
        ByteArrayOutputStream out=new ByteArrayOutputStream();RakConnectionLog.write(c,out);
        String raw=out.toString("UTF-8");
        JSONArray events=new JSONObject(raw).getJSONArray("events");
        for(int status:new int[]{400,403,429,503}){boolean found=false;for(int n=0;n<events.length();n++)if(events.getJSONObject(n).optInt("http_status")==status)found=true;require(found);}
        require(!raw.contains(id)&&!raw.contains(key)&&!raw.contains("127.0.0.1")&&!raw.contains("synthetic-secret"));
        RakConnectionLog.Trace trace=new RakConnectionLog.Trace(c,false);
        trace.begin(RakConnectionLog.Stage.DNS);
        UnknownHostException dns=new UnknownHostException("synthetic-secret");
        trace.fail(dns);
        IOException wrapped=new IOException("synthetic-secret");
        trace.attach(wrapped);
        RakConnectionLog.Diagnostic d=RakConnectionLog.diagnostic(wrapped);
        require(d!=null&&d.stage==RakConnectionLog.Stage.DNS&&d.error==RakConnectionLog.ErrorClass.DNS);
        require(!new String(RakConnectionLog.export(c),StandardCharsets.UTF_8).contains("synthetic-secret"));
        for(int n=0;n<800;n++)trace.event(RakConnectionLog.Stage.DNS,RakConnectionLog.Code.OK);
        require(new File(c.getNoBackupFilesDir(),"rak-connect.previous.jsonl").isFile());
        require(new File(c.getNoBackupFilesDir(),"rak-connect.jsonl").length()<=65536);
        require(new File(c.getNoBackupFilesDir(),"rak-connect.previous.jsonl").length()<=65536);
        require(new JSONObject(new String(RakConnectionLog.export(c),StandardCharsets.UTF_8)).getJSONArray("events").length()>0);
        RakConnectionLog.clear(c);require(new JSONObject(new String(RakConnectionLog.export(c),StandardCharsets.UTF_8)).getJSONArray("events").length()==0);
        concurrentJournal(c);
    }

    static void concurrentJournal(Context c)throws Exception {
        require(!RakApiProfiles.configured(SecureStorage.prefs(c)));
        java.util.concurrent.ExecutorService pool=java.util.concurrent.Executors.newFixedThreadPool(4);
        java.util.List<java.util.concurrent.Future<?>> writers=new java.util.ArrayList<>();
        try{
            for(int i=0;i<4;i++){
                final boolean external=(i%2)==0;
                writers.add(pool.submit(()->{
                    RakConnectionLog.Trace t=new RakConnectionLog.Trace(c,external);
                    for(int n=0;n<20;n++)t.event(RakConnectionLog.Stage.DNS,RakConnectionLog.Code.OK);
                }));
            }
            for(java.util.concurrent.Future<?> writer:writers)writer.get(10,java.util.concurrent.TimeUnit.SECONDS);
        }finally{pool.shutdownNow();}
        JSONArray entries=new JSONObject(new String(RakConnectionLog.export(c),StandardCharsets.UTF_8)).getJSONArray("events");
        java.util.Map<String,Integer> counts=new java.util.HashMap<>();
        java.util.Set<String> allowed=new java.util.HashSet<>(java.util.Arrays.asList(
            "utc","attempt","route","stage","code","elapsed_ms","stage_ms","exception_code",
            "android_sdk","android_version","app_version","wifi","cellular","vpn",
            "network_available","internet_permission","exception_class","websocket_url","http_status"));
        require(entries.length()==84);
        for(int i=0;i<entries.length();i++){
            JSONObject row=entries.getJSONObject(i);
            java.util.Iterator<String> keys=row.keys();
            while(keys.hasNext())require(allowed.contains(keys.next()));
            String attempt=UUID.fromString(row.getString("attempt")).toString();
            counts.put(attempt,counts.getOrDefault(attempt,0)+1);
        }
        require(counts.size()==4);
        for(int count:counts.values())require(count==21);
        RakConnectionLog.clear(c);
        require(new JSONObject(new String(RakConnectionLog.export(c),StandardCharsets.UTF_8)).getJSONArray("events").length()==0);
    }

    /** Outer TLS receives plaintext; inner TLS receives a fatal TLS alert in a valid binary WS frame. */
    static void tls(Context c,String key,String id,boolean external)throws Exception {
        try(ServerSocket server=new ServerSocket(0,1,InetAddress.getByName("127.0.0.1"))){
            server.setSoTimeout(15000);
            java.util.concurrent.atomic.AtomicBoolean sent=new java.util.concurrent.atomic.AtomicBoolean();
            Thread fixture=new Thread(()->{
                try(Socket peer=server.accept()){
                    peer.setSoTimeout(5000);
                    InputStream in=peer.getInputStream();
                    OutputStream out=peer.getOutputStream();
                    if(external){
                        if(in.read()<0)return;
                        out.write("HTTP/1.1 400 Test\r\nContent-Length: 0\r\n\r\n".getBytes(StandardCharsets.US_ASCII));
                    }else{
                        BufferedReader reader=new BufferedReader(new InputStreamReader(in,StandardCharsets.US_ASCII));
                        String line,wsKey=null;
                        for(int n=0;n<100;n++){
                            line=reader.readLine();
                            if(line==null)return;
                            if(line.isEmpty())break;
                            if(line.regionMatches(true,0,"Sec-WebSocket-Key:",0,18))wsKey=line.substring(18).trim();
                        }
                        if(wsKey==null)return;
                        String accept=java.util.Base64.getEncoder().encodeToString(java.security.MessageDigest.getInstance("SHA-1")
                            .digest((wsKey+"258EAFA5-E914-47DA-95CA-C5AB0DC85B11").getBytes(StandardCharsets.US_ASCII)));
                        out.write(("HTTP/1.1 101 Switching Protocols\r\nConnection: Upgrade\r\nUpgrade: websocket\r\nSec-WebSocket-Accept: "+accept+"\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
                        // Unmasked FIN binary frame, TLS fatal handshake_failure alert.
                        out.write(new byte[]{(byte)0x82,7,21,3,3,0,2,2,40});
                    }
                    out.flush();sent.set(true);
                    Thread.sleep(12000);
                }catch(Exception ignored){}
            },"synthetic-tls-diagnostic");
            fixture.start();
            try(RakApiTransport ignored=RakApiTransport.open(c,(external?"https":"http")+"://127.0.0.1:"+server.getLocalPort(),external,id,key)){
                throw new AssertionError();
            }catch(RakApiTransport.ConnectFailure e){
                RakConnectionLog.Diagnostic d=RakConnectionLog.diagnostic(e);
                require(e.kind==RakApiTransport.Failure.SECURITY_OR_PROTOCOL&&d!=null
                        &&d.stage==(external?RakConnectionLog.Stage.OUTER_TLS:RakConnectionLog.Stage.INNER_TLS)
                        &&d.error==RakConnectionLog.ErrorClass.TLS);
            }finally{fixture.interrupt();fixture.join(16000);}
            require(sent.get());
        }
    }
    static void http(Context c,String key,String id,int status)throws Exception {
        try(ServerSocket server=new ServerSocket(0,1,InetAddress.getByName("127.0.0.1"))){
            server.setSoTimeout(15000);
            Thread fixture=new Thread(()->{
                try(Socket peer=server.accept()){
                    peer.setSoTimeout(4000);
                    InputStream in=peer.getInputStream();int end=0;
                    for(int n=0;n<16384&&end<4;n++){int b=in.read();if(b<0)return;end=b=="\r\n\r\n".charAt(end)?end+1:b=='\r'?1:0;}
                    if(status==0){Thread.sleep(12000);return;}
                    peer.getOutputStream().write(("HTTP/1.1 "+status+" Test\r\nContent-Length: 0\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
                }catch(Exception ignored){}
            },"synthetic-diagnostic");fixture.start();
            try(RakApiTransport ignored=RakApiTransport.open(c,"http://127.0.0.1:"+server.getLocalPort(),false,id,key)){throw new AssertionError();}
            catch(RakApiTransport.ConnectFailure e){
                RakConnectionLog.Diagnostic d=RakConnectionLog.diagnostic(e);require(d!=null&&d.stage==RakConnectionLog.Stage.WEBSOCKET);
                if(status==0)require(d.error==RakConnectionLog.ErrorClass.TIMEOUT);else require(e.kind==RakApiTransport.Failure.ENDPOINT&&d.http==status);
            }finally{fixture.interrupt();fixture.join(16000);}
        }
    }
}
