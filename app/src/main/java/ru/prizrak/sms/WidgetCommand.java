package ru.prizrak.sms;
import android.app.*;
import android.content.*;
import android.os.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;

/** Single-use in-memory authorization; never persists a command for later execution. */
public final class WidgetCommand extends BroadcastReceiver {
 static final String[] KEYS={"guard_off","guard_on","autolaunch_on","autolaunch_off"};
 static final AtomicBoolean sending=new AtomicBoolean();static final AtomicBoolean appCommand=new AtomicBoolean();static final Object lock=new Object();static long generation;static Runnable onSettled;
 static final Handler ui=new Handler(Looper.getMainLooper());
 static final Map<String,Grant> grants=new HashMap<>();
 static final class Grant{final String action,device,verifier;final long expires;Grant(String a,String d,String v){action=a;device=d;verifier=v;expires=SystemClock.elapsedRealtime()+5000;}}
 static void dispatch(Context c,String action,String device,String verifier,Runnable done){execute(c.getApplicationContext(),new Grant(action,device,verifier),done);}
 static synchronized Grant consume(String nonce){return grants.remove(nonce);}
 static int index(String action){return Arrays.asList(VehicleWidgets.ACTIONS).indexOf(action);}
 static boolean target(int i,String v){if(i==0)return "off".equals(v);if(i==1)return "on".equals(v);try{double rpm=Double.parseDouble(v);return !Double.isNaN(rpm)&&!Double.isInfinite(rpm)&&rpm>=0&&(i==2?rpm>0:rpm==0);}catch(Exception e){return false;}}
 static boolean known(int i,String v){if(i<2)return "on".equals(v)||"off".equals(v);try{double rpm=Double.parseDouble(v);return !Double.isNaN(rpm)&&!Double.isInfinite(rpm)&&rpm>=0;}catch(Exception e){return false;}}
 static boolean busy(Context c){SharedPreferences p=c.getSharedPreferences(VehicleWidgets.CACHE,0);return p.getLong("command_until",0)>System.currentTimeMillis()||sending.get()&&!p.getBoolean("dispatch_finished",false);}
 static void clearPending(Context c,long deadline){synchronized(lock){SharedPreferences p=c.getSharedPreferences(VehicleWidgets.CACHE,0);if(p.getLong("command_until",0)==deadline)p.edit().remove("command_until").remove("command_action").remove("command_device").remove("command_baseline").remove("command_started").remove("command_sent").apply();}}
 static void observe(Context c,String device,String[] values,long received){synchronized(lock){SharedPreferences p=c.getSharedPreferences(VehicleWidgets.CACHE,0);long deadline=p.getLong("command_until",0);String action=p.getString("command_action","");int i=index(action);if(deadline<=System.currentTimeMillis()||i<0||!p.getBoolean("command_sent",false)||!device.equals(p.getString("command_device",""))||received<p.getLong("command_started",0)||!"on".equals(values[9]))return;String value=values[i<2?7:8];if(target(i,value)&&!target(i,p.getString("command_baseline",""))){p.edit().putBoolean("dispatch_finished",true).apply();clearPending(c,deadline);Runnable settled=onSettled;onSettled=null;if(settled!=null)ui.post(settled);result(c,action,"Выполнено",true);}}}
 static void result(Context c,String action,String message,boolean success){ui.post(()->{SharedPreferences p=c.getSharedPreferences(VehicleWidgets.CACHE,0);long expiry=System.currentTimeMillis()+(success?3000:5000);p.edit().putString("command_result",message).putString("result_action",action).putBoolean("result_success",success).putLong("result_until",expiry).apply();VehicleWidgets.refresh(c);ui.postDelayed(()->{if(p.getLong("result_until",0)==expiry){p.edit().remove("command_result").remove("result_action").remove("result_success").remove("result_until").apply();VehicleWidgets.refresh(c);}},success?3000:5000);});}
 @Override public void onReceive(Context context,Intent intent){/* legacy receiver intentionally cannot send commands */}
 static void execute(Context c,Grant grant,Runnable done){SharedPreferences settings=c.getSharedPreferences("settings",0),cache=c.getSharedPreferences(VehicleWidgets.CACHE,0);
  if(grant==null||SystemClock.elapsedRealtime()>grant.expires||index(grant.action)<0||!grant.verifier.equals(settings.getString("app_pin_mac",""))||!grant.device.equals(settings.getString("cloud_device",""))||((KeyguardManager)c.getSystemService(Context.KEYGUARD_SERVICE)).isDeviceLocked()||appCommand.get()||busy(c)){ui.post(done);return;}
  final long ticket;synchronized(lock){if(busy(c)){ui.post(done);return;}ticket=++generation;onSettled=done;sending.set(true);cache.edit().putBoolean("dispatch_finished",false).apply();}
  long started=SystemClock.elapsedRealtime();cache.edit().remove("command_result").remove("result_action").remove("result_until").apply();VehicleWidgets.refresh(c);
  new Thread(()->{boolean monitor=false;try{
   int i=index(grant.action);WidgetTransport t=new WidgetTransport(c,grant.device);String sensor=t.ids.get(i<2?"guard":"rpm"),entity=cache.getString("cmd_"+KEYS[i],"");if(sensor==null||entity.isEmpty())throw new IllegalStateException();
   WidgetTransport.Snapshot before=t.get(2500);t.publish(before);String state=before.state(sensor);if(!"on".equals(before.state(t.ids.get("connection")))||!known(i,state)||before.state(entity).isEmpty()||"unavailable".equals(before.state(entity))){result(c,grant.action,"Команда недоступна",false);return;}
   if(target(i,state))return;
   if(!t.current()||!grant.verifier.equals(settings.getString("app_pin_mac",""))||!entity.equals(cache.getString("cmd_"+KEYS[i],""))||SystemClock.elapsedRealtime()-started>3500||((KeyguardManager)c.getSystemService(Context.KEYGUARD_SERVICE)).isDeviceLocked())return;
   long commandStarted=System.currentTimeMillis(),deadline=commandStarted+20000; synchronized(lock){cache.edit().putLong("command_until",deadline).putLong("command_started",commandStarted).putString("command_action",grant.action).putString("command_device",grant.device).putString("command_baseline",state).putBoolean("command_sent",true).apply();}monitor=true;
   // Send the fixed action once, keep the HTTP connection alive while HA waits for its upstream acknowledgement.
   WidgetRefreshWork.confirm(c,grant.device,grant.action,sensor,before.changed(sensor),deadline,true);
   new Thread(()->{while(cache.getLong("command_until",0)==deadline&&System.currentTimeMillis()<deadline&&t.current()){try{long left=deadline-System.currentTimeMillis();if(left<300)break;t.publish(t.get(Math.min(3500,left)));Thread.sleep(Math.min(2000,Math.max(0,deadline-System.currentTimeMillis())));}catch(InterruptedException e){break;}catch(Exception e){try{Thread.sleep(1000);}catch(InterruptedException stop){break;}}}},"widget-state-watch").start();
   ui.postDelayed(()->{clearPending(c,deadline);VehicleWidgets.refresh(c);},20000);
   try{int code=t.press(entity,13000);if(code>=400){synchronized(lock){if(cache.getLong("command_until",0)==deadline){clearPending(c,deadline);result(c,grant.action,"Команда отклонена",false);}}}}catch(Exception ignored){/* delivery uncertain; do not resend */}
   // Continue read-only monitoring regardless of whether the HTTP acknowledgement arrived.

  }catch(Exception e){result(c,grant.action,"Команда недоступна",false);}finally{synchronized(lock){if(ticket==generation){sending.set(false);onSettled=null;}}ui.post(()->{try{VehicleWidgets.refresh(c);WidgetRefreshWork.burst(c);}finally{done.run();}});}},"widget-command").start();
 }
}
