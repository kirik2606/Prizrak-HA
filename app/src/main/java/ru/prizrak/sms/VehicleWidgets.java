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
 static final String[] KEYS={"driver_door","front_pass_door","rear_left_door","rear_right_door","hood","trunk","central_lock","guard","rpm","connection"};
 static final Class<?>[] PROVIDERS={Large.class,Car.class,Open.class,Close.class};
 public static final class Large extends VehicleWidgets{int kind(){return 0;}}
 public static final class Car extends VehicleWidgets{int kind(){return 1;}}
 public static final class Open extends VehicleWidgets{int kind(){return 2;}}
 public static final class Close extends VehicleWidgets{int kind(){return 3;}}
 abstract int kind();
 @Override public void onUpdate(Context c,AppWidgetManager m,int[] ids){for(int id:ids)draw(c,m,id,kind());if(kind()<2)WidgetRead.request(c,goAsync());}
 @Override public void onReceive(Context c,Intent i){if(REFRESH.equals(i.getAction())){WidgetRead.request(c,goAsync());return;}super.onReceive(c,i);}
 @Override public void onAppWidgetOptionsChanged(Context c,AppWidgetManager m,int id,Bundle options){draw(c,m,id,kind());}
 static void refresh(Context c){AppWidgetManager manager=AppWidgetManager.getInstance(c);for(int k=0;k<PROVIDERS.length;k++)for(int id:manager.getAppWidgetIds(new ComponentName(c,PROVIDERS[k])))draw(c,manager,id,k);}
 static void clear(Context c){c.getSharedPreferences(CACHE,0).edit().clear().commit();refresh(c);}
 static void publish(Context c,String device,String[] values,boolean stale,long received,Map<String,String> ids){if(device==null||device.isEmpty()||received<=0)return;SharedPreferences p=c.getSharedPreferences(CACHE,0);StringBuilder sig=new StringBuilder(device).append('|').append(stale).append('|').append(received/60000);for(String s:values)sig.append('|').append(s);for(String key:KEYS)sig.append('|').append(ids.get(key));
  String signature=sig.toString();if(signature.equals(p.getString("sig","")))return;SharedPreferences.Editor ed=p.edit().putString("sig",signature).putString("device",device).putBoolean("stale",stale).putLong("received",received);for(int i=0;i<KEYS.length;i++)ed.putString(KEYS[i],values[i]).putString("id_"+KEYS[i],ids.get(KEYS[i])==null?"":ids.get(KEYS[i]));ed.apply();refresh(c);}
 static PendingIntent launch(Context c,int id,String action,String device){Intent i=new Intent(c,MainActivity.class).setAction("ru.prizrak.sms.WIDGET."+action).setData(android.net.Uri.parse("prizrak-widget://"+id+"/"+action)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP).putExtra("widget_action",action).putExtra("widget_device",device);return PendingIntent.getActivity(c,id,i,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);}
 static PendingIntent read(Context c,int id,int kind){Intent i=new Intent(c,PROVIDERS[kind]).setAction(REFRESH).setData(android.net.Uri.parse("prizrak-widget://"+id+"/refresh"));return PendingIntent.getBroadcast(c,id,i,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);}
 static Bitmap image(Context c,String[] doors,boolean stale,String lock,String guard,int engine){VehicleDiagram view=new VehicleDiagram(c);view.update(doors,stale,lock,guard,engine,"");int width=240,height=252;view.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(height,View.MeasureSpec.EXACTLY));view.layout(0,0,width,height);Bitmap b=Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888);view.draw(new Canvas(b));return b;}
 static void draw(Context c,AppWidgetManager m,int id,int kind){SharedPreferences p=c.getSharedPreferences(CACHE,0);String device=p.getString("device","");long time=p.getLong("received",0);String selected=c.getSharedPreferences("settings",0).getString("cloud_device","");boolean valid=!device.isEmpty()&&device.equals(selected)&&time>0;boolean stale=!valid||p.getBoolean("stale",true)||System.currentTimeMillis()-time>120000||System.currentTimeMillis()<time;String guard=valid?p.getString("guard",""):"",lock=valid?p.getString("central_lock",""):"";String[] doors=new String[6];for(int i=0;i<6;i++)doors[i]=valid?p.getString(KEYS[i],""):"";int engine=-1;try{double rpm=Double.parseDouble(p.getString("rpm",""));if(valid&&!Double.isNaN(rpm)&&!Double.isInfinite(rpm)&&rpm>=0)engine=rpm>0?1:0;}catch(Exception ignored){}
  int layout=kind==0?R.layout.widget_large:kind==1?R.layout.widget_car:R.layout.widget_button;RemoteViews v=new RemoteViews(c.getPackageName(),layout);
  if(kind<=1){v.setImageViewBitmap(R.id.widget_car,image(c,doors,stale,lock,guard,engine));v.setTextViewText(R.id.widget_time,valid?"HA · "+new SimpleDateFormat("dd.MM HH:mm",Locale.getDefault()).format(new Date(time)):"Нет данных");v.setOnClickPendingIntent(R.id.widget_car,read(c,id,kind));v.setOnClickPendingIntent(R.id.widget_time,read(c,id,kind));if(kind==0){v.setOnClickPendingIntent(R.id.widget_open,launch(c,id,"open",selected));v.setOnClickPendingIntent(R.id.widget_close,launch(c,id,"close",selected));}}
  else{boolean open=kind==2;v.setTextViewText(R.id.widget_button,open?"Открыть":"Закрыть");v.setImageViewResource(R.id.widget_button_icon,open?R.drawable.ic_unlock:R.drawable.ic_lock);v.setOnClickPendingIntent(R.id.widget_button_root,launch(c,id,open?"open":"close",selected));}
  m.updateAppWidget(id,v);
 }
}
