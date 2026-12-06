package ru.prizrak.sms;
import android.app.*;
import android.appwidget.*;
import android.content.*;
import android.graphics.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.text.SimpleDateFormat;
import java.util.*;

public abstract class VehicleWidgets extends AppWidgetProvider {
 static final String CACHE="vehicle_widget_snapshot",REFRESH="ru.prizrak.sms.WIDGET_REFRESH";
 static final String[] KEYS={"driver_door","front_pass_door","rear_left_door","rear_right_door","hood","trunk","central_lock","guard","rpm","connection","last_device_exchange_time"};
 static final Class<?>[] PROVIDERS={Large.class,Car.class,Open.class,Close.class,Start.class,Stop.class};
 static final String[] ACTIONS={"open","close","start","stop"}, LABELS={"Открыть","Закрыть","Автозапуск","Остановить"};
 static final int[] ICONS={R.drawable.ic_unlock,R.drawable.ic_lock,R.drawable.ic_engine,R.drawable.ic_stop};
 static final int[] BUTTONS={R.id.widget_guard_action,R.id.widget_engine_action}, BUTTON_ICONS={R.id.widget_guard_icon,R.id.widget_engine_icon}, BUTTON_LABELS={R.id.widget_guard_label,R.id.widget_engine_label};
 public static final class Large extends VehicleWidgets{int kind(){return 0;}}
 public static final class Car extends VehicleWidgets{int kind(){return 1;}}
 public static final class Open extends VehicleWidgets{int kind(){return 2;}}
 public static final class Close extends VehicleWidgets{int kind(){return 3;}}
 public static final class Start extends VehicleWidgets{int kind(){return 4;}}
 public static final class Stop extends VehicleWidgets{int kind(){return 5;}}
 abstract int kind();
 @Override public void onUpdate(Context c,AppWidgetManager m,int[] ids){for(int id:ids)draw(c,m,id,kind());if(kind()<2)WidgetRead.request(c,goAsync());}
 @Override public void onReceive(Context c,Intent i){if(REFRESH.equals(i.getAction())){WidgetRead.request(c,goAsync());WidgetRefreshWork.burst(c);return;}super.onReceive(c,i);}
 @Override public void onAppWidgetOptionsChanged(Context c,AppWidgetManager m,int id,Bundle options){draw(c,m,id,kind());}
 static void refresh(Context c){AppWidgetManager manager=AppWidgetManager.getInstance(c);for(int k=0;k<PROVIDERS.length;k++)for(int id:manager.getAppWidgetIds(new ComponentName(c,PROVIDERS[k])))draw(c,manager,id,k);}
 static void clear(Context c){c.getSharedPreferences(CACHE,0).edit().clear().commit();refresh(c);}
 static void publish(Context c,String device,String[] values,boolean stale,long received,Map<String,String> ids){if(device==null||device.isEmpty()||received<=0)return;SharedPreferences p=c.getSharedPreferences(CACHE,0);if(device.equals(p.getString("device",""))&&received<p.getLong("received",0))return;StringBuilder sig=new StringBuilder(device).append('|').append(stale).append('|').append(received/1000);for(String s:values)sig.append('|').append(s);for(String key:KEYS)sig.append('|').append(ids.get(key));
  String signature=sig.toString();if(signature.equals(p.getString("sig",""))&&!p.getBoolean("read_failed",false))return;SharedPreferences.Editor ed=p.edit().putBoolean("read_failed",false).putString("sig",signature).putString("device",device).putBoolean("stale",stale).putLong("received",received);for(int i=0;i<KEYS.length;i++)ed.putString(KEYS[i],values[i]).putString("id_"+KEYS[i],ids.get(KEYS[i])==null?"":ids.get(KEYS[i]));ed.apply();WidgetCommand.observe(c,device,values,received);refresh(c);}
 static PendingIntent launch(Context c,int id,String action,String device){Intent i=new Intent(c,WidgetActionActivity.class).setAction("ru.prizrak.sms.DIRECT_WIDGET."+action).setData(android.net.Uri.parse("prizrak-widget://"+id+"/"+action)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_NO_ANIMATION|Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS).putExtra("widget_action",action).putExtra("widget_device",device);return PendingIntent.getActivity(c,id,i,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);}
 static PendingIntent read(Context c,int id,int kind){Intent i=new Intent(c,PROVIDERS[kind]).setAction(REFRESH).setData(android.net.Uri.parse("prizrak-widget://"+id+"/refresh"));return PendingIntent.getBroadcast(c,id,i,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);}
 static Bitmap image(Context c,String[] doors,boolean stale,String lock,String guard,int engine){VehicleDiagram view=new VehicleDiagram(c);view.update(doors,stale,lock,guard,engine,"");int width=240,height=252;view.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(height,View.MeasureSpec.EXACTLY));view.layout(0,0,width,height);Bitmap b=Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888);view.draw(new Canvas(b));return b;}
 static void draw(Context c,AppWidgetManager m,int id,int kind){
  Bundle options=m.getAppWidgetOptions(id);
  if(Build.VERSION.SDK_INT>=31){try{ArrayList<android.util.SizeF> sizes=options.getParcelableArrayList(AppWidgetManager.OPTION_APPWIDGET_SIZES);if(sizes!=null&&!sizes.isEmpty()&&sizes.size()<=16){Map<android.util.SizeF,RemoteViews> layouts=new LinkedHashMap<>();for(android.util.SizeF size:sizes)if(size!=null&&size.getWidth()>0&&size.getHeight()>0)layouts.put(size,layout(c,id,kind,size.getWidth(),size.getHeight()));if(!layouts.isEmpty()){m.updateAppWidget(id,new RemoteViews(layouts));return;}}}catch(Exception ignored){}}
  float width=options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH,kind==0?220:kind==1?110:56),height=options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT,kind==0?220:kind==1?110:56);
  m.updateAppWidget(id,layout(c,id,kind,width,height));
 }
 static String formatExchange(String value){try{String normalized=value.replaceFirst("(\\.\\d+)(?=Z|[+-]\\d{2}:?\\d{2}$)","").replace("Z","+0000").replaceFirst("([+-]\\d{2}):(\\d{2})$","$1$2");SimpleDateFormat parser=new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssZ",Locale.US);parser.setLenient(false);Date date=parser.parse(normalized);return date==null?"":new SimpleDateFormat("dd.MM HH:mm:ss",Locale.getDefault()).format(date);}catch(Exception e){return "";}}
 static RemoteViews layout(Context c,int id,int kind,float width,float height){
  SharedPreferences p=c.getSharedPreferences(CACHE,0);String device=p.getString("device","");long time=p.getLong("received",0);String selected=c.getSharedPreferences("settings",0).getString("cloud_device","");
  boolean valid=!device.isEmpty()&&device.equals(selected)&&time>0;boolean commandBusy=WidgetCommand.busy(c);String commandAction=p.getString("command_action",""),commandResult=p.getLong("result_until",0)>System.currentTimeMillis()?p.getString("command_result",""):"";String resultAction=p.getString("result_action","");boolean resultSuccess=p.getBoolean("result_success",false);boolean busy=WidgetRead.running.get()||commandBusy,failed=p.getBoolean("read_failed",false);boolean stale=!valid||failed||p.getBoolean("stale",true)||System.currentTimeMillis()-time>120000||System.currentTimeMillis()<time;String guard=valid?p.getString("guard",""):"",lock=valid?p.getString("central_lock",""):"";
  String[] doors=new String[6];for(int i=0;i<6;i++)doors[i]=valid?p.getString(KEYS[i],""):"";int engine=-1;try{double rpm=Double.parseDouble(p.getString("rpm",""));if(valid&&!Double.isNaN(rpm)&&!Double.isInfinite(rpm)&&rpm>=0)engine=rpm>0?1:0;}catch(Exception ignored){}
  int resource;boolean hasCar=false,hasTime=false,hasControls=false;
  if(kind==0){
   hasControls=true;
   if(width>=270&&height>=126&&width>height*1.15f){resource=R.layout.widget_adaptive_wide;hasCar=true;hasTime=true;}
   else if(width>=144&&height>=176){resource=R.layout.widget_large;hasCar=true;hasTime=true;}
   else if(width>=144&&height<100){resource=R.layout.widget_adaptive_strip;}
   else resource=R.layout.widget_adaptive_compact;
  }else if(kind==1){resource=R.layout.widget_car;hasCar=true;hasTime=true;}
  else if(width>=115&&height<100){resource=R.layout.widget_button_wide;}
  else if(width<76||height<68){resource=R.layout.widget_button_icon;}
  else resource=R.layout.widget_button;
  RemoteViews v=new RemoteViews(c.getPackageName(),resource);
  if(hasCar){if(Build.VERSION.SDK_INT>=31){float ch=kind==1?Math.max(32,Math.min(126,height-48)):resource==R.layout.widget_adaptive_wide?Math.max(44,Math.min(116,height-48)):Math.max(44,Math.min(126,height-104));v.setViewLayoutHeight(R.id.widget_car,ch,android.util.TypedValue.COMPLEX_UNIT_DIP);}v.setImageViewBitmap(R.id.widget_car,image(c,doors,stale,lock,guard,engine));v.setOnClickPendingIntent(R.id.widget_car,read(c,id,kind));}
  if(hasTime){String status=!valid?"Нет данных":failed?"Нет связи с HA":!"on".equals(p.getString("connection",""))?"Авто офлайн":stale?"Старые данные":"На связи";String timestamp=valid?new SimpleDateFormat("HH:mm:ss",Locale.getDefault()).format(new Date(time)):"—";
   v.setTextViewText(R.id.widget_status,commandBusy?"Команда…":!commandResult.isEmpty()?commandResult:busy?"Обновление…":status);v.setTextColor(R.id.widget_status,busy?0xff69baff:stale?0xff9aabb9:0xff67d9b6);
   v.setTextViewText(R.id.widget_time,"HA "+timestamp);v.setContentDescription(R.id.widget_time,valid?"Последнее получение данных HA: "+new SimpleDateFormat("dd.MM.yyyy HH:mm:ss",Locale.getDefault()).format(new Date(time)):"Нет данных");
   v.setViewVisibility(R.id.widget_refresh,busy?View.GONE:View.VISIBLE);v.setViewVisibility(R.id.widget_loading,busy?View.VISIBLE:View.GONE);v.setOnClickPendingIntent(R.id.widget_refresh_area,read(c,id,kind));v.setOnClickPendingIntent(R.id.widget_status,read(c,id,kind));v.setOnClickPendingIntent(R.id.widget_time,read(c,id,kind));
   boolean narrow=width<155||(kind==0&&resource==R.layout.widget_adaptive_wide&&width<400);if(narrow){v.setViewVisibility(R.id.widget_time,View.GONE);v.setTextViewText(R.id.widget_status,commandBusy?"Команда…":!commandResult.isEmpty()?commandResult:busy?"Обновление…":valid&&!stale?"HA "+timestamp:status);v.setContentDescription(R.id.widget_status,status+" · HA "+timestamp);}else v.setViewVisibility(R.id.widget_time,View.VISIBLE);
   String exchange=formatExchange(p.getString("last_device_exchange_time",""));v.setTextViewText(R.id.widget_exchange,"Авто "+exchange);v.setViewVisibility(R.id.widget_exchange,valid&&!exchange.isEmpty()&&width>=180&&height>=240&&resource!=R.layout.widget_adaptive_wide?View.VISIBLE:View.GONE);
   if(kind==1&&height<74)v.setViewVisibility(R.id.widget_header,View.GONE);
  }
  if(hasControls){if(Build.VERSION.SDK_INT>=31){float available=resource==R.layout.widget_adaptive_wide?(width-24)*.53f:width-16;float bw=Math.max(48,Math.min(108,(available-8)/2));float bh=Math.max(44,Math.min(70,resource==R.layout.widget_large?height-116:height-16));for(int button:BUTTONS){v.setViewLayoutWidth(button,bw,android.util.TypedValue.COMPLEX_UNIT_DIP);v.setViewLayoutHeight(button,bh,android.util.TypedValue.COMPLEX_UNIT_DIP);}}int guardIndex=stale?-1:"on".equals(guard)?0:"off".equals(guard)?1:-1;int engineIndex=stale||engine<0?-1:engine==1?3:2;
   for(int group=0;group<2;group++){int i=group==0?guardIndex:engineIndex;int resultIndex=WidgetCommand.index(resultAction),pendingIndex=WidgetCommand.index(commandAction);boolean pending=commandBusy&&pendingIndex>=0&&(group==0?pendingIndex<2:pendingIndex>=2);boolean result=!commandResult.isEmpty()&&resultIndex>=0&&(group==0?resultIndex<2:resultIndex>=2);
    String label=i<0?(group==0?"Охрана":"Двигатель"):LABELS[i];if(i==0&&!"off".equals(lock))label="Снять с охраны";if(i==1&&!"on".equals(lock))label="На охрану";
    int icon=i<0?(group==0?R.drawable.ic_guard_status:R.drawable.ic_engine):ICONS[i];if(pending)icon=ICONS[pendingIndex];
    v.setImageViewResource(BUTTON_ICONS[group],icon);v.setInt(BUTTON_ICONS[group],"setColorFilter",i<0?0xff84939e:0xff69baff);
    v.setTextViewText(BUTTON_LABELS[group],pending?"Ожидание…":label);
    v.setViewVisibility(BUTTON_LABELS[group],height<70?View.GONE:View.VISIBLE);
    v.setContentDescription(BUTTONS[group],pending?"Ожидание выполнения":i<0?label+" · обновить состояние":label);
    v.setInt(BUTTONS[group],"setBackgroundResource",pending?R.drawable.widget_command_pending:result?(resultSuccess?R.drawable.widget_command_success:R.drawable.widget_command_pending):R.drawable.widget_button_bg);
    v.setOnClickPendingIntent(BUTTONS[group],i<0||commandBusy?read(c,id,kind):launch(c,id,ACTIONS[i],selected));
   }}
  if(kind>=2){int i=kind-2;v.setImageViewResource(R.id.widget_button_icon,ICONS[i]);v.setContentDescription(R.id.widget_button_root,LABELS[i]);if(resource!=R.layout.widget_button_icon){v.setTextViewText(R.id.widget_button,commandBusy&&ACTIONS[i].equals(commandAction)?"Ожидание…":LABELS[i]);v.setTextViewTextSize(R.id.widget_button,android.util.TypedValue.COMPLEX_UNIT_SP,width>=150?14:12);}v.setInt(R.id.widget_button_root,"setBackgroundResource",commandBusy&&ACTIONS[i].equals(commandAction)?R.drawable.widget_command_pending:!commandResult.isEmpty()&&ACTIONS[i].equals(resultAction)?(resultSuccess?R.drawable.widget_command_success:R.drawable.widget_command_pending):R.drawable.widget_panel);v.setOnClickPendingIntent(R.id.widget_button_root,launch(c,id,ACTIONS[i],selected));}
  return v;
 }
}
