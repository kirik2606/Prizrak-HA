package ru.rak.ha;

import java.io.*;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.TimeUnit;
import okhttp3.*;
import org.json.*;

/** One bounded, authenticated read of the already selected HA endpoint. */
final class HistoryClient {
 static Call call(CloudScreen c,List<String> ids,long start,long end)throws Exception{
  if(c.a.demo()||OnlineSettings.direct(c.p)||!c.attached||c.a.gate.locked||!c.a.resumed||!LegalScreen.accepted(c.p))throw new IllegalStateException();
  for(String id:ids){JSONObject entity=c.entities.get(id);if(entity==null||!id.matches("(sensor|binary_sensor|device_tracker|button)\\.[a-z0-9_]+")||!c.dashboardSensor(entity)&&!(c.history!=null&&c.history.journal&&c.history.journalIds.containsValue(id)&&c.belongs(entity)))throw new IllegalArgumentException();}
  if(RakApiProfiles.configured(c.p))throw new IllegalStateException("RAK v1 history adapter required");
  String raw=c.p.getString(c.backupRoute?"cloud_backup_url":"cloud_url","");
  String ws=c.endpoint(raw,c.p.getBoolean("cloud_http",false));
  String base=ws.replaceFirst("^wss:","https:").replaceFirst("^ws:","http:");
  HttpUrl root=HttpUrl.get(base.substring(0,base.length()-"/api/websocket".length()));
  HttpUrl url=root.newBuilder().addPathSegments("api/history/period").addPathSegment(Instant.ofEpochMilli(start).toString()).addQueryParameter("end_time",Instant.ofEpochMilli(end).toString()).addQueryParameter("filter_entity_id",android.text.TextUtils.join(",",ids)).build();
  String token=c.token();if(token.isEmpty())throw new IllegalStateException();
  return c.client.newBuilder().readTimeout(45,TimeUnit.SECONDS).callTimeout(60,TimeUnit.SECONDS).build().newCall(new Request.Builder().url(url).header("Authorization","Bearer "+token).build());
 }
 static final class HttpFailure extends IOException {final int code;HttpFailure(int code){super("HTTP "+code);this.code=code;}}
 static final class TooLarge extends IOException {TooLarge(){super("History response limit");}}
 static String errorText(Exception e){if(e instanceof HttpFailure){int code=((HttpFailure)e).code;return "HA: HTTP "+code+(code==401||code==403?" · проверьте токен и права":code==429?" · сервер ограничил запросы":code==404?" · история недоступна":"");}if(e instanceof TooLarge)return "Ответ HA превышает допустимый объём";if(e instanceof java.net.SocketTimeoutException||e instanceof InterruptedIOException)return "Истекло время ожидания HA";if(e instanceof java.net.UnknownHostException)return "Не найден адрес Home Assistant";if(e instanceof javax.net.ssl.SSLException)return "Ошибка защищённого соединения HA";if(e instanceof IOException)return "Ошибка сети при чтении истории";return "Некорректный ответ истории HA";}
 static boolean retryable(Exception e){if(e instanceof HttpFailure){int code=((HttpFailure)e).code;return code==408||code==500||code==502||code==503||code==504;}return e instanceof IOException&&!(e instanceof TooLarge)&&!(e instanceof javax.net.ssl.SSLException);}
 static boolean splittable(Exception e){return e instanceof TooLarge||e instanceof InterruptedIOException||e instanceof HttpFailure&&((HttpFailure)e).code==504;}
 static Map<String,List<HistoryLogic.Point>> parse(Response response,List<String> ids,long start,long end)throws Exception{
  if(!response.isSuccessful())throw new HttpFailure(response.code());if(response.body()==null)throw new IOException("Empty body");
  final int limit=16*1024*1024;ByteArrayOutputStream bytes=new ByteArrayOutputStream();
  try(InputStream in=response.body().byteStream()){byte[] b=new byte[8192];int n;while((n=in.read(b))!=-1){if(bytes.size()+n>limit)throw new TooLarge();bytes.write(b,0,n);}}
  JSONArray root=new JSONArray(bytes.toString("UTF-8"));Map<String,List<HistoryLogic.Point>> result=new HashMap<>();
  for(int i=0;i<root.length();i++){JSONArray group=root.optJSONArray(i);if(group==null||group.length()==0)continue;JSONObject first=group.optJSONObject(0);if(first==null)continue;String id=first.optString("entity_id");if(!ids.contains(id))continue;
   List<HistoryLogic.Point> list=result.computeIfAbsent(id,k->new ArrayList<>());
   for(int j=0;j<group.length();j++){JSONObject s=group.optJSONObject(j);if(s==null||!id.equals(s.optString("entity_id",id)))continue;try{
    long time=Instant.parse(s.optString("last_updated",s.optString("last_changed"))).toEpochMilli();
    if(time>end)continue;JSONObject at=s.optJSONObject("attributes");String unit=at==null?"":at.optString("unit_of_measurement","");
    list.add(new HistoryLogic.Point(time,s.optString("state","unknown"),unit,time<=start));
   }catch(java.time.format.DateTimeParseException ignored){}}
   list.sort(Comparator.comparingLong(v->v.time));int keep=0;while(keep+1<list.size()&&list.get(keep+1).time<start)keep++;if(keep>0)list.subList(0,keep).clear();
  }return result;
 }
}
