package ru.prizrak.sms;
import android.content.*;
import android.os.*;
import androidx.annotation.NonNull;
import androidx.work.*;
import java.util.concurrent.TimeUnit;

/** Only read-only background tasks; Android may defer their execution. */
public final class WidgetRefreshWork extends Worker {
 public WidgetRefreshWork(@NonNull Context c,@NonNull WorkerParameters p){super(c,p);}
 static void burst(Context c){try{long end=System.currentTimeMillis()+135000;String device=c.getSharedPreferences("settings",0).getString("cloud_device","");if(device.isEmpty())return;for(int i=1;i<=4;i++){Data data=new Data.Builder().putString("device",device).putLong("end",end).build();OneTimeWorkRequest request=new OneTimeWorkRequest.Builder(WidgetRefreshWork.class).setInputData(data).setInitialDelay(i*30,TimeUnit.SECONDS).build();WorkManager.getInstance(c).enqueueUniqueWork("widget-read-burst-"+i,ExistingWorkPolicy.REPLACE,request);}}catch(Exception ignored){}}
 static void confirm(Context c,String device,String action,String sensor,String baseline,long deadline,boolean accepted){try{Data data=new Data.Builder().putString("device",device).putString("action",action).putString("sensor",sensor).putString("baseline",baseline).putLong("end",deadline).putBoolean("accepted",accepted).build();OneTimeWorkRequest request=new OneTimeWorkRequest.Builder(WidgetRefreshWork.class).setInputData(data).build();WorkManager.getInstance(c).enqueueUniqueWork("widget-confirm",ExistingWorkPolicy.REPLACE,request);
  OneTimeWorkRequest clear=new OneTimeWorkRequest.Builder(WidgetRefreshWork.class).setInputData(new Data.Builder().putLong("cleanup",deadline).build()).setInitialDelay(Math.max(0,deadline-System.currentTimeMillis()),TimeUnit.MILLISECONDS).build();WorkManager.getInstance(c).enqueueUniqueWork("widget-confirm-cleanup",ExistingWorkPolicy.REPLACE,clear);
 }catch(Exception ignored){}}
 void refresh(){new Handler(Looper.getMainLooper()).post(()->VehicleWidgets.refresh(getApplicationContext()));}
 @NonNull @Override public Result doWork(){Context c=getApplicationContext();SharedPreferences cache=c.getSharedPreferences(VehicleWidgets.CACHE,0);Data data=getInputData();long cleanup=data.getLong("cleanup",0);if(cleanup>0){if(cache.getLong("command_until",0)==cleanup){cache.edit().remove("command_until").remove("command_action").apply();refresh();}return Result.success();}
  long deadline=data.getLong("end",0);String device=data.getString("device"),action=data.getString("action");if(device==null||deadline<System.currentTimeMillis())return Result.success();
  if(action==null){try{WidgetTransport t=new WidgetTransport(c,device);if(!t.ids.isEmpty())t.publish(t.get(5000));}catch(Exception ignored){}finally{refresh();}return Result.success();}
  try{WidgetTransport t=new WidgetTransport(c,device);String sensor=data.getString("sensor"),baseline=data.getString("baseline");int index=WidgetCommand.index(action);
   while(!isStopped()&&cache.getLong("command_until",0)==deadline&&System.currentTimeMillis()<deadline&&t.current()){
    try{long remaining=deadline-System.currentTimeMillis();if(remaining<400)break;WidgetTransport.Snapshot s=t.get(Math.min(4500,remaining));t.publish(s);String changed=s.changed(sensor);if(data.getBoolean("accepted",false)&&index>=0&&baseline!=null&&!baseline.isEmpty()&&changed.compareTo(baseline)>0&&"on".equals(s.state(t.ids.get("connection")))&&WidgetCommand.target(index,s.state(sensor))){if(cache.getLong("command_until",0)==deadline){cache.edit().remove("command_until").remove("command_action").apply();WidgetCommand.result(c,action,"Выполнено",true);}return Result.success();}}catch(Exception ignored){}
    long wait=Math.min(2000,deadline-System.currentTimeMillis());if(wait>0)try{Thread.sleep(wait);}catch(InterruptedException e){Thread.currentThread().interrupt();break;}
   }
  }catch(Exception ignored){}finally{if(!isStopped()&&cache.getLong("command_until",0)==deadline)cache.edit().remove("command_until").remove("command_action").apply();refresh();}return Result.success();
 }
}
