package ru.rak.ha;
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
 static final class Grant{final String action,device,verifier;final long expires;Grant(String a,String d,String v){action=a;device=d;verifier=v;expires=SystemClock.elapsedRealtime()+15000;}}
 static void dispatch(Context c,String action,String device,String verifier,Runnable done){execute(c.getApplicationContext(),new Grant(action,device,verifier),done);}
 static synchronized Grant consume(String nonce){return grants.remove(nonce);}
 static int index(String action){return Arrays.asList(VehicleWidgets.ACTIONS).indexOf(action);}
 static boolean target(int i,String v){if(i==0)return "off".equals(v);if(i==1)return "on".equals(v);try{double rpm=Double.parseDouble(v);return !Double.isNaN(rpm)&&!Double.isInfinite(rpm)&&rpm>=0&&(i==2?rpm>0:rpm==0);}catch(Exception e){return false;}}
 static boolean known(int i,String v){if(i<2)return "on".equals(v)||"off".equals(v);try{double rpm=Double.parseDouble(v);return !Double.isNaN(rpm)&&!Double.isInfinite(rpm)&&rpm>=0;}catch(Exception e){return false;}}
 static boolean busy(Context c){SharedPreferences p=c.getSharedPreferences(VehicleWidgets.CACHE,0);return p.getLong("command_until",0)>System.currentTimeMillis()||sending.get()&&!p.getBoolean("dispatch_finished",false);}
 static void clearPending(Context c,long deadline){synchronized(lock){SharedPreferences p=c.getSharedPreferences(VehicleWidgets.CACHE,0);if(p.getLong("command_until",0)==deadline)p.edit().remove("command_until").remove("command_action").remove("command_device").remove("command_baseline").remove("command_started").remove("command_sent").apply();}}
 static void observe(Context c,String device,String[] values,long received){synchronized(lock){SharedPreferences p=c.getSharedPreferences(VehicleWidgets.CACHE,0);long deadline=p.getLong("command_until",0);String action=p.getString("command_action","");int i=index(action);if(deadline<=System.currentTimeMillis()||i<0||!p.getBoolean("command_sent",false)||!device.equals(p.getString("command_device",""))||received<p.getLong("command_started",0)||!"on".equals(values[9]))return;String value=values[i<2?7:8];if(known(i,value)&&target(i,value)&&known(i,p.getString("command_baseline",""))&&!target(i,p.getString("command_baseline",""))){p.edit().putBoolean("dispatch_finished",true).apply();clearPending(c,deadline);Runnable settled=onSettled;onSettled=null;if(settled!=null)ui.post(settled);result(c,action,"Выполнено",true);}}}
 static void result(Context c,String action,String message,boolean success){ui.post(()->{SharedPreferences p=c.getSharedPreferences(VehicleWidgets.CACHE,0);long expiry=System.currentTimeMillis()+(success?3000:5000);p.edit().putString("command_result",message).putString("result_action",action).putBoolean("result_success",success).putLong("result_until",expiry).apply();VehicleWidgets.refresh(c);ui.postDelayed(()->{if(p.getLong("result_until",0)==expiry){p.edit().remove("command_result").remove("result_action").remove("result_success").remove("result_until").apply();VehicleWidgets.refresh(c);}},success?3000:5000);});}
 @Override public void onReceive(Context context,Intent intent){/* legacy receiver intentionally cannot send commands */}
 static void execute(Context c,Grant grant,Runnable done){SharedPreferences settings=c.getSharedPreferences("settings",0),cache=c.getSharedPreferences(VehicleWidgets.CACHE,0);
  if(DemoSession.enabled(c)||!LegalScreen.accepted(settings)||grant==null||SystemClock.elapsedRealtime()>grant.expires||index(grant.action)<0||!grant.verifier.equals(settings.getString("app_pin_mac",""))||!grant.device.equals(settings.getString("cloud_device",""))||((KeyguardManager)c.getSystemService(Context.KEYGUARD_SERVICE)).isDeviceLocked()||appCommand.get()||busy(c)){ui.post(done);return;}
  final long ticket;synchronized(lock){if(busy(c)||appCommand.get()||OnlineSettings.direct(settings)&&WidgetRead.running.get()){ui.post(done);return;}ticket=++generation;onSettled=done;sending.set(true);cache.edit().putBoolean("dispatch_finished",false).apply();}
  cache.edit().remove("command_result").remove("result_action").remove("result_until").apply();VehicleWidgets.refresh(c);
  if(OnlineSettings.direct(settings)){WidgetTecel.command(c,grant,ticket,done);return;}
  new Thread(()->{WidgetTransport.Session session=null;try{
   int i=index(grant.action);WidgetTransport transport=null;WidgetTransport.Snapshot before=null;String sensor="",entity="";Exception lastError=null;
   // At most two read-only preflight attempts. The second uses the primary address.
   for(int attempt=0;attempt<2&&SystemClock.elapsedRealtime()<grant.expires;attempt++){
    try{
     if(!grant.verifier.equals(settings.getString("app_pin_mac",""))||!grant.device.equals(settings.getString("cloud_device",""))||((KeyguardManager)c.getSystemService(Context.KEYGUARD_SERVICE)).isDeviceLocked())return;
     transport=new WidgetTransport(c,grant.device,attempt>0);sensor=transport.ids.get(i<2?"guard":"rpm");entity=cache.getString("cmd_"+KEYS[i],"");
     if(sensor==null||entity.isEmpty()){result(c,grant.action,"Откройте приложение для синхронизации",false);return;}
     session=new WidgetTransport.Session(transport);long limit=Math.min(grant.expires,SystemClock.elapsedRealtime()+6500);session.connect(limit);before=session.states(limit);break;
    }catch(WidgetTransport.AuthFailure e){result(c,grant.action,"Ошибка авторизации HA",false);return;}
     catch(Exception e){lastError=e;if(session!=null)session.close();session=null;before=null;}
   }
   if(before==null||session==null||transport==null){result(c,grant.action,"Нет связи с HA",false);return;}
   final WidgetTransport t=transport;String state=before.state(sensor);t.publish(before);
   if(!"on".equals(before.state(t.ids.get("connection")))){result(c,grant.action,"Автомобиль не на связи",false);return;}
   if(!known(i,state)){result(c,grant.action,i<2?"Статус охраны неизвестен":"Статус двигателя неизвестен",false);return;}
   if(before.state(entity).isEmpty()||"unavailable".equals(before.state(entity))){result(c,grant.action,"Кнопка HA недоступна",false);return;}
   if(target(i,state)){result(c,grant.action,"Уже в нужном состоянии",true);return;}
   if(!t.current()||!grant.verifier.equals(settings.getString("app_pin_mac",""))||!entity.equals(cache.getString("cmd_"+KEYS[i],""))||SystemClock.elapsedRealtime()>=grant.expires||((KeyguardManager)c.getSystemService(Context.KEYGUARD_SERVICE)).isDeviceLocked()){result(c,grant.action,"Команда отменена до отправки",false);return;}
   long commandStarted=System.currentTimeMillis(),deadline=commandStarted+20000;
   synchronized(lock){if(ticket!=generation)return;cache.edit().putLong("command_until",deadline).putLong("command_started",commandStarted).putString("command_action",grant.action).putString("command_device",grant.device).putString("command_baseline",state).putBoolean("command_sent",true).apply();}
   // Only this one call can transmit a command. After it starts, there is no route fallback or automatic retry.
   WidgetRefreshWork.confirm(c,grant.device,grant.action,sensor,before.changed(sensor),deadline,true);
   new Thread(()->{while(cache.getLong("command_until",0)==deadline&&System.currentTimeMillis()<deadline&&t.current()){try{long left=deadline-System.currentTimeMillis();if(left<300)break;t.publish(t.get(Math.min(4500,left)));Thread.sleep(Math.min(2000,Math.max(0,deadline-System.currentTimeMillis())));}catch(InterruptedException e){break;}catch(Exception e){try{Thread.sleep(1000);}catch(InterruptedException stop){break;}}}},"widget-state-watch").start();
   ui.postDelayed(()->{clearPending(c,deadline);VehicleWidgets.refresh(c);},20000);
   try{boolean accepted=session.pressOnce(entity,SystemClock.elapsedRealtime()+15000);if(!accepted){synchronized(lock){if(cache.getLong("command_until",0)==deadline){clearPending(c,deadline);result(c,grant.action,"HA отклонил команду",false);}}}}catch(Exception ignored){/* delivery uncertain: read states only, never resend */}
  }catch(Exception e){result(c,grant.action,"Ошибка подготовки команды",false);}finally{if(session!=null)session.close();synchronized(lock){if(ticket==generation){sending.set(false);onSettled=null;}}ui.post(()->{try{VehicleWidgets.refresh(c);}finally{done.run();}});}},"widget-command").start();
 }
}
