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
        trace.fail(new UnknownHostException("synthetic-secret"));
        require(!new String(RakConnectionLog.export(c),StandardCharsets.UTF_8).contains("synthetic-secret"));
        for(int n=0;n<800;n++)trace.event(RakConnectionLog.Stage.DNS,RakConnectionLog.Code.OK);
        require(new File(c.getNoBackupFilesDir(),"rak-connect.previous.jsonl").isFile());
        require(new File(c.getNoBackupFilesDir(),"rak-connect.jsonl").length()<=65536);
        require(new File(c.getNoBackupFilesDir(),"rak-connect.previous.jsonl").length()<=65536);
        require(new JSONObject(new String(RakConnectionLog.export(c),StandardCharsets.UTF_8)).getJSONArray("events").length()>0);
        RakConnectionLog.clear(c);require(new JSONObject(new String(RakConnectionLog.export(c),StandardCharsets.UTF_8)).getJSONArray("events").length()==0);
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
