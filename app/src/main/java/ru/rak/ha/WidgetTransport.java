package ru.rak.ha;
import android.content.*;
import android.net.*;
import android.net.wifi.*;
import android.os.*;
import android.util.Base64;
import java.security.KeyStore;
import javax.crypto.*;
import javax.crypto.spec.GCMParameterSpec;
import java.util.*;
import java.util.concurrent.TimeUnit;
import okhttp3.*;
import org.json.*;

/** Shared widget transport; only a validated, explicit command can call button.press. */
final class WidgetTransport {
 static final OkHttpClient client=new OkHttpClient.Builder().connectTimeout(5,TimeUnit.SECONDS).followRedirects(false).followSslRedirects(false).retryOnConnectionFailure(false).build();
 final Context c;final SharedPreferences prefs,cache;final String device,raw,cipher,iv,token,url,backup;final Map<String,String> ids=new HashMap<>();
 WidgetTransport(Context context,String requested)throws Exception{this(context,requested,false);}
 WidgetTransport(Context context,String requested,boolean primaryOnly)throws Exception{
  c=context.getApplicationContext();prefs=c.getSharedPreferences("settings",0);cache=c.getSharedPreferences(VehicleWidgets.CACHE,0);device=prefs.getString("cloud_device","");raw=prefs.getString("cloud_url","");cipher=prefs.getString("cloud_cipher","");iv=prefs.getString("cloud_iv","");
  if(DemoSession.enabled(c)||OnlineSettings.direct(prefs)||device.isEmpty()||!device.equals(requested)||!device.equals(cache.getString("device",""))||cipher.isEmpty())throw new IllegalStateException();
  backup=prefs.getString("cloud_backup_url","");String chosen=raw;try{if(!primaryOnly){ConnectivityManager manager=(ConnectivityManager)c.getSystemService(Context.CONNECTIVITY_SERVICE);NetworkCapabilities caps=manager.getNetworkCapabilities(manager.getActiveNetwork());if(caps!=null&&caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)&&c.checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION)==android.content.pm.PackageManager.PERMISSION_GRANTED){WifiInfo info=((WifiManager)c.getSystemService(Context.WIFI_SERVICE)).getConnectionInfo();String ssid=info==null?"":info.getSSID();if(ssid!=null&&ssid.startsWith("\"")&&ssid.endsWith("\""))ssid=ssid.substring(1,ssid.length()-1);String backup=prefs.getString("cloud_backup_url","");for(String name:prefs.getString("cloud_wifi_names","").split("\\r?\\n"))if(!backup.isEmpty()&&!name.trim().isEmpty()&&name.trim().equals(ssid))chosen=backup;}}}catch(Exception ignored){}
  Uri uri=Uri.parse(chosen);String scheme=uri.getScheme();if(uri.getHost()==null||uri.getUserInfo()!=null||uri.getQuery()!=null||uri.getFragment()!=null||(!"https".equals(scheme)&&!("http".equals(scheme)&&prefs.getBoolean("cloud_http",false)))||!(uri.getPath()==null||uri.getPath().isEmpty()||"/".equals(uri.getPath())))throw new IllegalArgumentException();
  url=scheme+"://"+uri.getEncodedAuthority();KeyStore ks=KeyStore.getInstance("AndroidKeyStore");ks.load(null);java.security.Key key=ks.getKey(MainActivity.KEY,null);if(key==null)throw new IllegalStateException();Cipher x=Cipher.getInstance("AES/GCM/NoPadding");x.init(Cipher.DECRYPT_MODE,key,new GCMParameterSpec(128,Base64.decode(iv,Base64.NO_WRAP)));token=new String(x.doFinal(Base64.decode(cipher,Base64.NO_WRAP)),java.nio.charset.StandardCharsets.UTF_8);
  for(String k:VehicleWidgets.KEYS){String id=cache.getString("id_"+k,"");if(!id.isEmpty())ids.put(k,id);}
 }
 boolean current(){return !DemoSession.enabled(c)&&!OnlineSettings.direct(prefs)&&device.equals(prefs.getString("cloud_device",""))&&raw.equals(prefs.getString("cloud_url",""))&&backup.equals(prefs.getString("cloud_backup_url",""))&&cipher.equals(prefs.getString("cloud_cipher",""))&&iv.equals(prefs.getString("cloud_iv",""))&&device.equals(cache.getString("device",""));}
 Request.Builder request(String path){return new Request.Builder().url(url+path).header("Authorization","Bearer "+token);}
 static final class Snapshot {
  long received=System.currentTimeMillis();
  final Map<String,JSONObject> entries=new HashMap<>();
  String state(String id){JSONObject s=entries.get(id);return s==null?"":s.optString("state","");}
  String changed(String id){JSONObject s=entries.get(id);return s==null?"":s.optString("last_changed","");}
 }
 Snapshot get(long timeout)throws Exception{if(!current())throw new IllegalStateException();try(Response response=client.newBuilder().callTimeout(timeout,TimeUnit.MILLISECONDS).build().newCall(request("/api/states").build()).execute()){if(!response.isSuccessful()||response.body()==null)throw new java.io.IOException("HA read");JSONArray arr=new JSONArray(response.body().string());Snapshot s=new Snapshot();for(int i=0;i<arr.length();i++){JSONObject item=arr.optJSONObject(i);if(item!=null)s.entries.put(item.optString("entity_id"),item);}return s;}}
 void publish(Snapshot s){String[] values=new String[VehicleWidgets.KEYS.length];for(int i=0;i<values.length;i++)values[i]=s.state(ids.get(VehicleWidgets.KEYS[i]));long now=s.received;new Handler(Looper.getMainLooper()).post(()->{if(current()&&cache.getLong("received",0)<=now)VehicleWidgets.publish(c,device,values,!"on".equals(values[9]),now,ids);});}
 int press(String entity,long timeout)throws Exception{if(!current()||entity==null||!entity.matches("button\\.[a-z0-9_]+"))throw new IllegalStateException();JSONObject body=new JSONObject().put("entity_id",entity);Request q=request("/api/services/button/press").post(RequestBody.create(body.toString(),MediaType.parse("application/json"))).build();try(Response response=client.newBuilder().callTimeout(timeout,TimeUnit.MILLISECONDS).build().newCall(q).execute()){return response.code();}}

 static final class AuthFailure extends java.io.IOException{AuthFailure(){super("HA auth");}}
 static final class Session implements AutoCloseable{
  final WidgetTransport t;final java.util.concurrent.BlockingQueue<JSONObject> inbox=new java.util.concurrent.LinkedBlockingQueue<>();volatile boolean failed;WebSocket ws;boolean attempted;
  Session(WidgetTransport t){this.t=t;}
  void connect(long deadline)throws Exception{
   if(!t.current())throw new IllegalStateException();
   String address=(t.url.startsWith("https:")?"wss:":"ws:")+t.url.substring(t.url.indexOf(':')+1)+"/api/websocket";
   ws=client.newWebSocket(new Request.Builder().url(address).build(),new WebSocketListener(){
    @Override public void onMessage(WebSocket socket,String message){try{inbox.offer(new JSONObject(message));}catch(Exception ignored){}}
    @Override public void onFailure(WebSocket socket,Throwable error,Response response){failed=true;inbox.offer(new JSONObject());}
    @Override public void onClosed(WebSocket socket,int code,String reason){failed=true;inbox.offer(new JSONObject());}
   });
   JSONObject first=next(deadline);if(!"auth_required".equals(first.optString("type")))throw new java.io.IOException("HA handshake");
   if(!ws.send(new JSONObject().put("type","auth").put("access_token",t.token).toString()))throw new java.io.IOException("HA auth send");
   JSONObject auth=next(deadline);if("auth_invalid".equals(auth.optString("type")))throw new AuthFailure();if(!"auth_ok".equals(auth.optString("type")))throw new java.io.IOException("HA auth");
  }
  JSONObject next(long deadline)throws Exception{long left=deadline-SystemClock.elapsedRealtime();if(left<=0)throw new java.net.SocketTimeoutException();JSONObject j=inbox.poll(left,TimeUnit.MILLISECONDS);if(j==null)throw new java.net.SocketTimeoutException();if(failed&&j.length()==0)throw new java.io.IOException("HA disconnected");return j;}
  JSONObject response(int id,long deadline)throws Exception{while(true){JSONObject j=next(deadline);if("result".equals(j.optString("type"))&&j.optInt("id")==id)return j;}}
  Snapshot states(long deadline)throws Exception{
   if(failed||!t.current()||!ws.send(new JSONObject().put("id",1).put("type","get_states").toString()))throw new java.io.IOException("HA read");
   JSONObject j=response(1,deadline);JSONArray arr=j.optJSONArray("result");if(!j.optBoolean("success")||arr==null)throw new java.io.IOException("HA read");Snapshot s=new Snapshot();for(int i=0;i<arr.length();i++){JSONObject item=arr.optJSONObject(i);if(item!=null)s.entries.put(item.optString("entity_id"),item);}return s;
  }
  boolean pressOnce(String entity,long deadline)throws Exception{
   if(attempted||failed||!t.current()||entity==null||!entity.matches("button\\.[a-z0-9_]+"))throw new IllegalStateException();
   JSONObject message=new JSONObject().put("id",2).put("type","call_service").put("domain","button").put("service","press").put("target",new JSONObject().put("entity_id",entity));
   attempted=true;if(!ws.send(message.toString()))throw new java.io.IOException("HA send");
   return response(2,deadline).optBoolean("success");
  }
  @Override public void close(){if(ws!=null)ws.cancel();}
 }
}
