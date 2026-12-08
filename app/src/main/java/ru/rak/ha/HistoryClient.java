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
  for(String id:ids){JSONObject entity=c.entities.get(id);if(entity==null||!c.dashboardSensor(entity)||!id.matches("(sensor|binary_sensor|device_tracker)\\.[a-z0-9_]+"))throw new IllegalArgumentException();}
  String raw=c.p.getString(c.backupRoute?"cloud_backup_url":"cloud_url","");
  String ws=c.endpoint(raw,c.p.getBoolean("cloud_http",false));
  String base=ws.replaceFirst("^wss:","https:").replaceFirst("^ws:","http:");
  HttpUrl root=HttpUrl.get(base.substring(0,base.length()-"/api/websocket".length()));
  HttpUrl url=root.newBuilder().addPathSegments("api/history/period").addPathSegment(Instant.ofEpochMilli(start).toString()).addQueryParameter("end_time",Instant.ofEpochMilli(end).toString()).addQueryParameter("filter_entity_id",android.text.TextUtils.join(",",ids)).addQueryParameter("significant_changes_only","0").build();
  String token=c.token();if(token.isEmpty())throw new IllegalStateException();
  return c.client.newBuilder().callTimeout(35,TimeUnit.SECONDS).build().newCall(new Request.Builder().url(url).header("Authorization","Bearer "+token).build());
 }
 static Map<String,List<HistoryLogic.Point>> parse(Response response,List<String> ids,long start,long end)throws Exception{
  if(!response.isSuccessful()||response.body()==null)throw new IOException("HTTP "+response.code());
  final int limit=16*1024*1024;ByteArrayOutputStream bytes=new ByteArrayOutputStream();
  try(InputStream in=response.body().byteStream()){byte[] b=new byte[8192];int n;while((n=in.read(b))!=-1){if(bytes.size()+n>limit)throw new IOException("Объём истории слишком велик");bytes.write(b,0,n);}}
  JSONArray root=new JSONArray(bytes.toString("UTF-8"));Map<String,List<HistoryLogic.Point>> result=new HashMap<>();
  for(int i=0;i<root.length();i++){JSONArray group=root.optJSONArray(i);if(group==null||group.length()==0)continue;JSONObject first=group.optJSONObject(0);if(first==null)continue;String id=first.optString("entity_id");if(!ids.contains(id))continue;
   List<HistoryLogic.Point> list=result.computeIfAbsent(id,k->new ArrayList<>());
   for(int j=0;j<group.length();j++){JSONObject s=group.optJSONObject(j);if(s==null||!id.equals(s.optString("entity_id",id)))continue;try{
    long time=Instant.parse(s.optString("last_updated",s.optString("last_changed"))).toEpochMilli();
    if(time>end)continue;JSONObject at=s.optJSONObject("attributes");String unit=at==null?"":at.optString("unit_of_measurement","");
    list.add(new HistoryLogic.Point(time,s.optString("state","unknown"),unit));
   }catch(java.time.format.DateTimeParseException ignored){}}
   list.sort(Comparator.comparingLong(v->v.time));int keep=0;while(keep+1<list.size()&&list.get(keep+1).time<start)keep++;if(keep>0)list.subList(0,keep).clear();
  }return result;
 }
}
