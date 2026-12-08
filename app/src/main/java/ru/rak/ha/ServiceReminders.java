package ru.rak.ha;

import android.content.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;
import org.json.*;

/** Local reminder settings and one last known odometer per vehicle/source. */
final class ServiceReminders {
 final SharedPreferences prefs;final String key;
 static final class Item {
  String id=UUID.randomUUID().toString(),name="";BigDecimal target;LocalDate date;boolean completed;long snooze;int triggered;
  int reason(BigDecimal odo){return ServicePolicy.reason(target,date,odo,LocalDate.now(),completed,snooze,System.currentTimeMillis(),triggered);}
 }
 ServiceReminders(Context c,String scope){prefs=c.getSharedPreferences("service_reminders",0);key=scope;}
 BigDecimal lastOdometer(){return ServicePolicy.kilometers(prefs.getString(key+"last_odometer",""),"km");}
 void rememberOdometer(BigDecimal km,long at){if(km==null||at<=0)return;String value=km.stripTrailingZeros().toPlainString();if(at==prefs.getLong(key+"odometer_time",0)&&value.equals(prefs.getString(key+"last_odometer","")))return;prefs.edit().putString(key+"last_odometer",value).putLong(key+"odometer_time",at).apply();}
 List<Item> read(){ArrayList<Item> result=new ArrayList<>();try{JSONArray a=new JSONArray(prefs.getString(key,"[]"));for(int i=0;i<a.length()&&result.size()<ServicePolicy.LIMIT;i++){try{JSONObject o=a.getJSONObject(i);Item v=new Item();v.id=o.getString("id");v.name=o.getString("name");String target=o.optString("target",""),date=o.optString("date","");if(!target.isEmpty())v.target=ServicePolicy.kilometers(target,"km");if(!date.isEmpty())v.date=LocalDate.parse(date);v.completed=o.optBoolean("completed");v.snooze=o.optLong("snooze",0);v.triggered=o.optInt("triggered",0)&3;if(!v.name.trim().isEmpty()&&(v.target!=null||v.date!=null))result.add(v);}catch(Exception ignored){}}}catch(Exception ignored){}return result;}
 boolean save(List<Item> list){if(list.size()>ServicePolicy.LIMIT)return false;try{JSONArray a=new JSONArray();for(Item v:list)a.put(new JSONObject().put("id",v.id).put("name",v.name).put("target",v.target==null?"":v.target.toPlainString()).put("date",v.date==null?"":v.date.toString()).put("completed",v.completed).put("snooze",v.snooze).put("triggered",v.triggered));return prefs.edit().putString(key,a.toString()).commit();}catch(Exception e){return false;}}
}
