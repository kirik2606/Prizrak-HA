package ru.rak.ha;
import android.content.*;
import android.os.*;
import androidx.annotation.NonNull;
import androidx.work.*;
import java.util.concurrent.TimeUnit;

/** Only read-only background tasks; Android may defer their execution. */
public final class WidgetRefreshWork extends Worker {
 public WidgetRefreshWork(@NonNull Context c,@NonNull WorkerParameters p){super(c,p);}
 static void burst(Context c){if(DemoSession.enabled(c)||!LegalScreen.accepted(c)||OnlineSettings.direct(c))return;try{long end=System.currentTimeMillis()+135000;String device=c.getSharedPreferences("settings",0).getString("cloud_device","");if(device.isEmpty())return;for(int i=1;i<=4;i++){Data data=new Data.Builder().putString("device",device).putLong("end",end).build();OneTimeWorkRequest request=new OneTimeWorkRequest.Builder(WidgetRefreshWork.class).setInputData(data).setInitialDelay(i*30,TimeUnit.SECONDS).build();WorkManager.getInstance(c).enqueueUniqueWork("widget-read-burst-"+i,ExistingWorkPolicy.REPLACE,request);}}catch(Exception ignored){}}
 void refresh(){new Handler(Looper.getMainLooper()).post(()->VehicleWidgets.refresh(getApplicationContext()));}
 @NonNull @Override public Result doWork(){Context c=getApplicationContext();if(DemoSession.enabled(c)||!LegalScreen.accepted(c)||OnlineSettings.direct(c))return Result.success();SharedPreferences cache=c.getSharedPreferences(VehicleWidgets.CACHE,0);Data data=getInputData();long cleanup=data.getLong("cleanup",0);if(cleanup>0){if(cache.getLong("command_until",0)==cleanup){WidgetCommand.clearPending(c,cleanup);refresh();}return Result.success();}
  long deadline=data.getLong("end",0);String device=data.getString("device"),action=data.getString("action");if(device==null||deadline<System.currentTimeMillis())return Result.success();
  // Old confirmation work may survive an APK update. It is never executed as a command.
  if(action!=null)return Result.success();
  if(!device.equals(SecureStorage.prefs(c).getString("cloud_device","")))return Result.success();
  try{WidgetTransport t=new WidgetTransport(c,device);t.publish(t.get(5000));}catch(Exception ignored){}finally{refresh();}
  return Result.success();
 }
}
