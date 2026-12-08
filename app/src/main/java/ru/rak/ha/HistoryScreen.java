package ru.rak.ha;

import android.app.Dialog;
import android.view.*;
import android.widget.*;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.*;
import okhttp3.*;
import org.json.*;

/** Modal read-only history scoped to the vehicle, source and current HA generation. */
final class HistoryScreen {
 final CloudScreen c;final MainActivity a;final List<String> ids;final boolean journal,demo;final String scope;final int generation;
 final LinearLayout body;final Button[] periods=new Button[3];Dialog dialog;Call call;int request,days=1,filter;long start,end;Map<String,List<HistoryLogic.Point>> data;
 static boolean allowed(CloudScreen c){return c.attached&&c.a.resumed&&!c.a.gate.locked&&"cloud".equals(c.a.page)&&!c.selected.isEmpty()&&(c.a.demo()||!OnlineSettings.direct(c.p));}
 static void sensor(CloudScreen c,String id){if(!allowed(c)||id==null||id.isEmpty())return;JSONObject e=c.entities.get(id);if(e==null||!c.dashboardSensor(e))return;JSONObject s=c.states.get(id);String[] m=c.metric(e);String label=m==null?c.label(e,s):m[1];new HistoryScreen(c,Collections.singletonList(id),false,label,s==null?"—":c.dashboardValue(e,s,m)).show();}
 static void journal(CloudScreen c){if(!allowed(c))return;ArrayList<String> ids=new ArrayList<>();String guard=c.historyEntity("binary_sensor","guard"),rpm=c.exactSensor("rpm");if(!guard.isEmpty())ids.add(guard);if(!rpm.isEmpty())ids.add(rpm);if(ids.isEmpty()){c.a.notice("Нет датчиков охраны и двигателя");return;}new HistoryScreen(c,ids,true,"Журнал автомобиля","").show();}
 final LinearLayout content;final String title,current;
 HistoryScreen(CloudScreen c,List<String> ids,boolean journal,String title,String current){this.c=c;a=c.a;this.ids=ids;this.journal=journal;this.title=title;this.current=current;demo=a.demo();scope=c.metricScope();generation=c.gen;content=a.vertical();body=a.vertical();}
 boolean valid(){return allowed(c)&&scope.equals(c.metricScope())&&generation==c.gen&&c.history==this;}
 void show(){c.closeHistory();c.history=this;content.addView(a.text(demo?"Деморежим · имитация данных":"Home Assistant",13,MainActivity.MUTED));if(!journal)content.addView(a.text("Текущее значение · "+current,18,MainActivity.TEXT));
  LinearLayout row=new LinearLayout(a);content.addView(row);String[] names={"24 ч","7 дней","30 дней"};int[] values={1,7,30};for(int i=0;i<3;i++){final int k=i;periods[i]=a.button(names[i],i==0);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-2,1);if(i>0)lp.leftMargin=a.dp(4);row.addView(periods[i],lp);periods[i].setOnClickListener(v->{days=values[k];load();});}
  if(journal){LinearLayout filters=new LinearLayout(a);content.addView(filters);String[] labels={"Все","Охрана","Двигатель"};for(int i=0;i<3;i++){final int k=i;Button b=a.button(labels[i],i==0);filters.addView(b,new LinearLayout.LayoutParams(0,-2,1));b.setOnClickListener(v->{filter=k;for(int j=0;j<filters.getChildCount();j++)style((Button)filters.getChildAt(j),j==k);render();});}}
  content.addView(body);dialog=new UiDialog(a).setTitle(title).setView(content).setNegativeButton("Закрыть",null).show();dialog.setOnDismissListener(d->{a.dialogs.remove(dialog);cancel();if(c.history==this)c.history=null;});load();
 }
 void style(Button b,boolean selected){b.setTextColor(selected?MainActivity.onAccent(MainActivity.ACCENT):MainActivity.TEXT);b.setBackground(a.panel(selected?MainActivity.ACCENT:MainActivity.PANEL,DesignTokens.BUTTON));}
 void cancel(){request++;if(call!=null)call.cancel();call=null;}
 void close(){cancel();if(dialog!=null)dialog.dismiss();}
 void message(String s){body.removeAllViews();body.addView(a.text(s,14,MainActivity.MUTED));}
 void load(){cancel();data=null;for(int i=0;i<3;i++)style(periods[i],days==(i==0?1:i==1?7:30));if(!valid())return;end=System.currentTimeMillis();start=end-days*86400000L;message("Загрузка истории…");int seq=request;
  if(demo){data=new HashMap<>();for(String id:ids){List<HistoryLogic.Point> list=new ArrayList<>();boolean binary=id.startsWith("binary_sensor.");String unit=c.states.get(id)==null?"":c.states.get(id).optJSONObject("attributes")==null?"":c.states.get(id).optJSONObject("attributes").optString("unit_of_measurement","");String raw=c.states.get(id)==null?"":c.states.get(id).optString("state","");for(int i=0;i<8;i++){String value=binary?(i%4<2?"off":"on"):id.contains("rpm")?(i%4<2?"0":"800"):id.contains("battery_voltage")?(i<2?"12.0":i<6?"12.1":"12.3"):raw;list.add(new HistoryLogic.Point(start+(end-start)*i/7,value,unit));}data.put(id,list);}render();return;}
  try{Call active=HistoryClient.call(c,ids,start,end);call=active;long from=start,to=end;active.enqueue(new Callback(){public void onFailure(Call ignored,IOException error){a.runOnUiThread(()->failure(seq,"Не удалось получить историю HA"));}public void onResponse(Call ignored,Response response){try(Response r=response){Map<String,List<HistoryLogic.Point>> result=HistoryClient.parse(r,ids,from,to);a.runOnUiThread(()->{if(seq!=request||!valid())return;data=result;render();});}catch(Exception e){a.runOnUiThread(()->failure(seq,"История HA недоступна или слишком велика"));}}});}catch(Exception e){failure(seq,"Проверьте подключение Home Assistant");}
 }
 void failure(int seq,String text){if(seq!=request||!valid())return;message(text);Button retry=a.button("Повторить",false);body.addView(retry);retry.setOnClickListener(v->load());}
 String date(long time,String pattern){return new SimpleDateFormat(pattern,Locale.getDefault()).format(new Date(time));}
 void entry(String label,long time,String[] day){String key=date(time,"dd.MM.yyyy");if(!key.equals(day[0])){day[0]=key;body.addView(a.text(key,14,MainActivity.ACCENT));}body.addView(a.text(date(time,"HH:mm")+"   "+label,15,MainActivity.TEXT));}
 void render(){if(!valid()||data==null)return;body.removeAllViews();String[] day={""};if(journal){List<HistoryLogic.Event> events=new ArrayList<>();for(String id:ids){boolean engine=id.startsWith("sensor.");if(filter==1&&engine||filter==2&&!engine)continue;events.addAll(HistoryLogic.transitions(data.getOrDefault(id,Collections.emptyList()),engine));}events.sort((x,y)->Long.compare(y.time,x.time));if(events.isEmpty()){message("Нет записанных событий за этот период");return;}int count=0;for(HistoryLogic.Event e:events){if(count++>=500)break;entry(e.engine?(e.on?"Двигатель запущен":"Двигатель остановлен"):(e.on?"Поставлен на охрану":"Снят с охраны"),e.time,day);}if(events.size()>500)body.addView(a.text("Показано 500 последних событий",12,MainActivity.MUTED));return;}
  List<HistoryLogic.Point> list=data.getOrDefault(ids.get(0),Collections.emptyList());if(list.isEmpty()){message("Нет данных за этот период. История зависит от HA Recorder.");return;}boolean numeric=false,nonNumeric=false;Set<String> units=new HashSet<>();for(HistoryLogic.Point p:list)if(p.known()){if(p.number()!=null){numeric=true;units.add(p.unit);}else nonNumeric=true;}if(numeric&&!nonNumeric&&units.size()==1&&ids.get(0).startsWith("sensor.")){body.addView(new HistoryChart(a,list,start,end),new LinearLayout.LayoutParams(-1,a.dp(260)));body.addView(a.text("Нажмите на график, чтобы увидеть время и значение",12,MainActivity.MUTED));}else{if(numeric&&units.size()>1)body.addView(a.text("Единица измерения менялась · показан список значений",12,MainActivity.MUTED));int count=0;String previous=null,previousUnit=null;ArrayList<HistoryLogic.Point> changes=new ArrayList<>();for(HistoryLogic.Point p:list){if(!p.state.equals(previous)||!p.unit.equals(previousUnit))changes.add(p);previous=p.state;previousUnit=p.unit;}for(int i=changes.size()-1;i>=0&&count<500;i--,count++){HistoryLogic.Point p=changes.get(i);JSONObject e=c.entities.get(ids.get(0));String label=p.state;try{JSONObject s=new JSONObject().put("state",p.state).put("attributes",new JSONObject().put("unit_of_measurement",p.unit));if(e!=null)label=c.dashboardValue(e,s,c.metric(e));}catch(Exception ignored){}entry(label,p.time,day);}if(changes.size()>500)body.addView(a.text("Показано 500 последних изменений",12,MainActivity.MUTED));}
 }
}
