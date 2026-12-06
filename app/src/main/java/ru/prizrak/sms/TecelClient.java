package ru.prizrak.sms;
import android.os.*;
import android.util.Base64;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.TimeUnit;
import okhttp3.*;
import okio.ByteString;
import org.json.*;

/** Experimental SignalR client. Protocol adapted from dsultanr/prizrak-ha-integration (MIT). */
final class TecelClient {
 static final String BASE="https://monitoring.tecel.ru",UA="Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36",SEP="\u001e";
 static final MediaType JSON=MediaType.parse("application/json");
 static final OkHttpClient HTTP=new OkHttpClient.Builder().connectTimeout(10,TimeUnit.SECONDS).readTimeout(10,TimeUnit.SECONDS).callTimeout(15,TimeUnit.SECONDS).retryOnConnectionFailure(false).followRedirects(false).followSslRedirects(false).build();
 static final OkHttpClient SOCKET=HTTP.newBuilder().callTimeout(0,TimeUnit.SECONDS).readTimeout(0,TimeUnit.SECONDS).pingInterval(20,TimeUnit.SECONDS).build();
 static final class AuthCache{private String token="";private long at; synchronized String get(){return SystemClock.elapsedRealtime()-at<43200000L?token:"";}synchronized void set(String t){token=t;at=SystemClock.elapsedRealtime();}synchronized void clear(){token="";at=0;}}
 static final AuthCache SHARED_AUTH=new AuthCache();
 interface Listener{void devices(JSONArray list);void event(String device,JSONObject state);void completion(int id,boolean ok);void failure(String reason,boolean credentials);}
 private static TecelClient owner;
 static synchronized boolean inUse(){return owner!=null;}
 private static synchronized boolean acquire(TecelClient client){if(owner!=null)return false;owner=client;return true;}
 private static synchronized void release(TecelClient client){if(owner==client)owner=null;}
 final Handler ui=new Handler(Looper.getMainLooper());final Listener listener;final AuthCache auth;final String selectedOnly;
 volatile boolean closed;volatile Call currentCall;volatile WebSocket ws;
 boolean handshake,listed;int seq,devicesRequest,watchRequest;long started,lastMessage,lastEvent;JSONArray watched=new JSONArray();final HashSet<Integer> commands=new HashSet<>();
 final Runnable watchdog=new Runnable(){public void run(){if(closed)return;long now=SystemClock.elapsedRealtime();if(!listed){if(now-started>60000){fail("Tecel не ответил при подключении",false);return;}}else if(now-lastMessage>60000||watched.length()>0&&now-lastEvent>120000){fail("Tecel: нет свежих событий",false);return;}else try{send(json("type",6));}catch(Exception e){fail("Связь с Tecel потеряна",false);return;}ui.postDelayed(this,15000);}};
 TecelClient(AuthCache cache,Listener l){this(cache,l,null);}
 TecelClient(AuthCache cache,Listener l,String device){auth=cache;listener=l;selectedOnly=device;}
 static JSONObject json(Object... pairs)throws JSONException{JSONObject j=new JSONObject();for(int i=0;i<pairs.length;i+=2)j.put((String)pairs[i],pairs[i+1]);return j;}
 static String fingerprint()throws Exception{byte[] bytes=MessageDigest.getInstance("MD5").digest("browser_fingerprint".getBytes(StandardCharsets.UTF_8));StringBuilder out=new StringBuilder();for(byte b:bytes)out.append(String.format(Locale.US,"%02x",b&255));return out.toString();}
 static final class Rejected extends Exception{}
 static final class HttpError extends Exception{final int code;HttpError(int c){code=c;}}
 static final class Reply{final JSONObject body;final String token;Reply(JSONObject b,String t){body=b;token=t;}}
 Reply request(Request r)throws Exception{if(closed)throw new java.io.IOException();Call call=HTTP.newCall(r);currentCall=call;if(closed){call.cancel();throw new java.io.IOException();}try(Response response=call.execute()){if(!response.isSuccessful())throw new HttpError(response.code());ResponseBody body=response.body();if(body==null)throw new java.io.IOException();return new Reply(new JSONObject(body.string()),response.header("x-atoken",""));}finally{if(currentCall==call)currentCall=null;}}
 Request rpc(String method,JSONObject params,String vtoken)throws Exception{return new Request.Builder().url(BASE+"/passport/api").header("User-Agent",UA).header("x-vtoken",vtoken).post(RequestBody.create(json("jsonrpc","2.0","id",System.currentTimeMillis(),"method",method,"params",params).toString(),JSON)).build();}
 String login(String login,String password)throws Exception{
  String version="296.0.0.0";try{version=request(new Request.Builder().url(BASE+"/passport/version_data").get().build()).body.optString("app_version",version);}catch(Exception ignored){if(closed)throw new java.io.IOException();}
  String vtoken=Base64.encodeToString(json("VTokenKey","x-vtoken","FingerPrint",fingerprint(),"UniqId","mit9hov5mit9hov6mit9hov7mit9hov8","AppVersion",version,"Service","").toString().getBytes(StandardCharsets.UTF_8),Base64.NO_WRAP);
  request(rpc("CheckLogin",json("login",login,"language_code","EN"),vtoken));
  Reply reply=request(rpc("Authorization",json("login",login,"password",password,"forever",true,"language_code","EN"),vtoken));String token=reply.token;JSONObject result=reply.body.optJSONObject("result");
  if(token.isEmpty()&&result!=null){token=result.optString("atoken","");if(token.isEmpty())token=result.optString("session_id","");}if(token.isEmpty()||"null".equals(token))throw new Rejected();return token;
 }
 void start(String login,String password){if(!acquire(this)){fail("Другая сессия Tecel активна",false);return;}started=lastMessage=lastEvent=SystemClock.elapsedRealtime();ui.postDelayed(watchdog,15000);new Thread(()->{try{
  String token=auth.get();if(token.isEmpty()){token=login(login,password);if(closed)return;auth.set(token);}
  JSONObject payload=json("Type",2154785295L,"Atoken",token,"ClientData",json("AppName","Monitoring Web","AppVersion","1.0.174","AppHost","monitoring.tecel.ru","UniqueId",fingerprint(),"OsVersion",UA),"Lang","ru");
  String connection=request(new Request.Builder().url(BASE+"/api/Control/negotiate?negotiateVersion=1").header("Authorization","Bearer "+payload.toString()).header("User-Agent",UA).header("X-SignalR-User-Agent","Microsoft SignalR/7.0").post(RequestBody.create(new byte[0],null)).build()).body.optString("connectionToken","");
  if(connection.isEmpty())throw new java.io.IOException();if(closed)return;
  HttpUrl url=HttpUrl.parse(BASE+"/api/Control").newBuilder().addQueryParameter("id",connection).addQueryParameter("access_token",payload.toString()).build();
  WebSocket socket=SOCKET.newWebSocket(new Request.Builder().url(url).header("Origin",BASE).build(),new WebSocketListener(){
   @Override public void onOpen(WebSocket socket,Response response){ui.post(()->{if(closed){socket.cancel();return;}try{ws=socket;send(json("protocol","json","version",1));}catch(Exception e){fail("Не удалось начать SignalR",false);}});}
   @Override public void onMessage(WebSocket socket,String message){ui.post(()->receive(message));}
   @Override public void onMessage(WebSocket socket,ByteString bytes){ui.post(()->receive(bytes.utf8()));}
   @Override public void onFailure(WebSocket socket,Throwable error,Response response){ui.post(()->{if(closed)return;int code=response==null?0:response.code();if(code==401||code==403)auth.clear();fail(code==409?"Tecel: конфликт сессий":"Нет связи с Tecel",false);});}
   @Override public void onClosing(WebSocket socket,int code,String reason){ui.post(()->fail("Tecel завершил сессию",false));}
   @Override public void onClosed(WebSocket socket,int code,String reason){ui.post(()->fail("Соединение Tecel закрыто",false));}
  });synchronized(this){if(closed)socket.cancel();else ws=socket;}
 }catch(Rejected e){ui.post(()->fail("Tecel отклонил логин или пароль",true));}catch(HttpError e){ui.post(()->{if(closed)return;if(e.code==401||e.code==403)auth.clear();fail("Tecel: ошибка HTTP "+e.code,false);});}catch(Exception e){ui.post(()->fail("Не удалось подключиться к Tecel",false));}},"tecel-login").start();}
 void send(JSONObject j){WebSocket socket=ws;if(closed||socket==null||!socket.send(j.toString()+SEP))throw new IllegalStateException();}
 int invoke(String target,JSONObject arg)throws Exception{int id=++seq;send(json("type",1,"invocationId",String.valueOf(id),"target",target,"arguments",new JSONArray().put(arg)));return id;}
 void refresh()throws Exception{if(!listed||watched.length()==0)throw new IllegalStateException();watchRequest=invoke("WatchDevice",json("device_ids",watched));}
 void receive(String raw){if(closed)return;lastMessage=SystemClock.elapsedRealtime();try{for(String part:raw.split(SEP)){if(part.trim().isEmpty())continue;JSONObject j=new JSONObject(part);
  if(!handshake){if(j.has("error")||j.has("type")){fail("Tecel отклонил SignalR",false);return;}handshake=true;devicesRequest=invoke("GetDevices",json("registrations",true,"custom_fields",true,"possible_commands",true));continue;}
  int type=j.optInt("type",-1);if(type==6){send(json("type",6));continue;}if(type==7){fail("Tecel завершил сессию",false);return;}
  if(type==3){int id=j.optInt("invocationId",-1);if(id==devicesRequest){JSONObject result=j.optJSONObject("result"),data=result==null?null:result.optJSONObject("data");JSONArray list=data==null?null:data.optJSONArray("devices");if(j.has("error")||list==null){fail("Tecel не вернул список автомобилей",false);return;}listed=true;lastEvent=SystemClock.elapsedRealtime();listener.devices(list);watched=new JSONArray();for(int i=0;i<list.length();i++){JSONObject d=list.optJSONObject(i);if(d!=null&&d.optLong("device_id",-1)>0&&(selectedOnly==null||selectedOnly.equals(String.valueOf(d.optLong("device_id")))))watched.put(d.optLong("device_id"));}if(watched.length()>0)refresh();}
   else if(id==watchRequest&&j.has("error")){fail("Tecel отклонил подписку на автомобиль",false);return;}
   else if(commands.remove(id)){JSONObject result=j.optJSONObject("result");listener.completion(id,!j.has("error")&&(result==null||!result.has("success")||result.optBoolean("success")));}continue;}
  if(type==1&&"EventObject".equals(j.optString("target"))){JSONArray args=j.optJSONArray("arguments");JSONObject e=args==null?null:args.optJSONObject(0),state=e==null?null:e.optJSONObject("device_state");long id=e==null?-1:e.optLong("device_id",-1);if(state!=null&&id>0){lastEvent=SystemClock.elapsedRealtime();listener.event(String.valueOf(id),state);}}
 }}catch(Exception e){fail("Ошибка обмена с Tecel",false);}}
 int command(String device,String key)throws Exception{if(closed||!listed||!handshake)throw new IllegalStateException();String target;switch(key){case "guard_on":target="GuardOn";break;case "guard_off":target="GuardOff";break;case "autolaunch_on":target="AutolaunchOn";break;case "autolaunch_off":target="AutolaunchOff";break;default:throw new IllegalArgumentException();}long id=Long.parseLong(device);boolean found=false;for(int i=0;i<watched.length();i++)if(watched.optLong(i)==id)found=true;if(!found||id<=0)throw new IllegalArgumentException();int request=invoke(target,json("device_id",id));commands.add(request);ui.postDelayed(()->commands.remove(request),20000);return request;}
 void fail(String reason,boolean credentials){if(closed)return;close();listener.failure(reason,credentials);}
 synchronized void close(){closed=true;ui.removeCallbacks(watchdog);Call call=currentCall;if(call!=null)call.cancel();WebSocket socket=ws;ws=null;if(socket!=null)socket.cancel();release(this);}
}
