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

/** Home-screen widgets use a cached, labelled snapshot; no continuous background network connection. */
public abstract class VehicleWidgets extends AppWidgetProvider {
 static final String CACHE="vehicle_widget_snapshot";
 static final String[] DOORS={"driver_door","front_pass_door","rear_left_door","rear_right_door","hood","trunk"};
 static final Class<?>[] PROVIDERS={Large.class,Car.class,Open.class,Close.class};
 public static final class Large extends VehicleWidgets{int kind(){return 0;}}
 public static final class Car extends VehicleWidgets{int kind(){return 1;}}
 public static final class Open extends VehicleWidgets{int kind(){return 2;}}
 public static final class Close extends VehicleWidgets{int kind(){return 3;}}
 abstract int kind();
 @Override public void onUpdate(Context c,AppWidgetManager m,int[] ids){for(int id:ids)draw(c,m,id,kind());}
 @Override public void onAppWidgetOptionsChanged(Context c,AppWidgetManager m,int id,Bundle options){draw(c,m,id,kind());}
 static void refresh(Context c){AppWidgetManager manager=AppWidgetManager.getInstance(c);for(int k=0;k<PROVIDERS.length;k++)for(int id:manager.getAppWidgetIds(new ComponentName(c,PROVIDERS[k])))draw(c,manager,id,k);}
 static void clear(Context c){c.getSharedPreferences(CACHE,0).edit().clear().apply();refresh(c);}
 static void publish(Context c,String device,String[] doors,boolean stale,String lock,String guard,int engine,long received){if(device==null||device.isEmpty()||received<=0)return;SharedPreferences p=c.getSharedPreferences(CACHE,0);StringBuilder sig=new StringBuilder(device).append('|').append(stale).append('|').append(lock).append('|').append(guard).append('|').append(engine).append('|').append(received/60000);for(String s:doors)sig.append('|').append(s);
  String signature=sig.toString();if(signature.equals(p.getString("sig","")))return;SharedPreferences.Editor ed=p.edit().putString("sig",signature).putString("device",device).putBoolean("stale",stale).putString("lock",lock).putString("guard",guard).putInt("engine",engine).putLong("received",received);for(int i=0;i<doors.length;i++)ed.putString(DOORS[i],doors[i]);ed.apply();refresh(c);}
 static PendingIntent launch(Context c,int id,String action,String device){boolean car="car".equals(action);Intent i=new Intent(c,car?MainActivity.class:WidgetActionActivity.class).setAction("ru.prizrak.sms.WIDGET."+action).setData(android.net.Uri.parse("prizrak-widget://"+id+"/"+action)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP);if(!car)i.putExtra("widget_action",action).putExtra("widget_device",device);return PendingIntent.getActivity(c,id,i,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);}
 static Bitmap image(Context c,String[] doors,boolean stale,String lock,String guard,int engine){VehicleDiagram view=new VehicleDiagram(c);view.update(doors,stale,lock,guard,engine,"");int width=240,height=252;view.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(height,View.MeasureSpec.EXACTLY));view.layout(0,0,width,height);Bitmap b=Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888);view.draw(new Canvas(b));return b;}
 static void draw(Context c,AppWidgetManager m,int id,int kind){SharedPreferences p=c.getSharedPreferences(CACHE,0);String device=p.getString("device","");long time=p.getLong("received",0);String selected=c.getSharedPreferences("settings",0).getString("cloud_device","");boolean valid=!device.isEmpty()&&device.equals(selected)&&time>0;boolean stale=!valid||p.getBoolean("stale",true)||System.currentTimeMillis()-time>120000||System.currentTimeMillis()<time;String guard=valid?p.getString("guard",""):"",lock=valid?p.getString("lock",""):"";String[] doors=new String[6];for(int i=0;i<6;i++)doors[i]=valid?p.getString(DOORS[i],""):"";
  int layout=kind==0?R.layout.widget_large:kind==1?R.layout.widget_car:R.layout.widget_button;RemoteViews v=new RemoteViews(c.getPackageName(),layout);
  if(kind<=1){v.setImageViewBitmap(R.id.widget_car,image(c,doors,stale,lock,guard,valid?p.getInt("engine",-1):-1));v.setTextViewText(R.id.widget_time,valid?"Последнее · "+new SimpleDateFormat("HH:mm",Locale.getDefault()).format(new Date(time)):"Нет данных");v.setOnClickPendingIntent(R.id.widget_car,launch(c,id,"car",device));if(kind==0){v.setOnClickPendingIntent(R.id.widget_open,launch(c,id,"open",selected));v.setOnClickPendingIntent(R.id.widget_close,launch(c,id,"close",selected));}}
  else{boolean open=kind==2;v.setTextViewText(R.id.widget_button,open?"Открыть":"Закрыть");v.setImageViewResource(R.id.widget_button_icon,open?R.drawable.ic_unlock:R.drawable.ic_lock);v.setOnClickPendingIntent(R.id.widget_button_root,launch(c,id,open?"open":"close",selected));}
  m.updateAppWidget(id,v);
 }
}
