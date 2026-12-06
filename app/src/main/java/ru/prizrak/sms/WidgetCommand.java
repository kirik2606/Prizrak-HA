package ru.prizrak.sms;
import android.app.*;
import android.content.*;
import android.os.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;

/** Single-use in-memory authorization; never persists a command for later execution. */
public final class WidgetCommand extends BroadcastReceiver {
 static final String[] KEYS={"guard_off","guard_on","autolaunch_on","autolaunch_off"};
 static final AtomicBoolean sending=new AtomicBoolean();static final AtomicBoolean appCommand=new AtomicBoolean();
 static final Handler ui=new Handler(Looper.getMainLooper());
 static final Map<String,Grant> grants=new HashMap<>();
 static final class Grant{final String action,device,verifier;final long expires;Grant(String a,String d,String v){action=a;device=d;verifier=v;expires=SystemClock.elapsedRealtime()+5000;}}
 static synchronized void dispatch(Context c,String action,String device,String verifier){String nonce=UUID.randomUUID().toString();grants.clear();grants.put(nonce,new Grant(action,device,verifier));c.sendBroadcast(new Intent(c,WidgetCommand.class).putExtra("nonce",nonce));}
 static synchronized Grant consume(String nonce){return grants.remove(nonce);}
 static int index(String action){return Arrays.asList(VehicleWidgets.ACTIONS).indexOf(action);}
 static boolean target(int i,String v){if(i==0)return "off".equals(v);if(i==1)return "on".equals(v);try{double rpm=Double.parseDouble(v);return !Double.isNaN(rpm)&&!Double.isInfinite(rpm)&&rpm>=0&&(i==2?rpm>0:rpm==0);}catch(Exception e){return false;}}
 static boolean known(int i,String v){if(i<2)return "on".equals(v)||"off".equals(v);try{double rpm=Double.parseDouble(v);return !Double.isNaN(rpm)&&!Double.isInfinite(rpm)&&rpm>=0;}catch(Exception e){return false;}}
 static boolean busy(Context c){return sending.get()||c.getSharedPreferences(VehicleWidgets.CACHE,0).getLong("command_until",0)>System.currentTimeMillis();}
 static void result(Context c,String action,String message,boolean success){ui.post(()->{SharedPreferences p=c.getSharedPreferences(VehicleWidgets.CACHE,0);long expiry=System.currentTimeMillis()+(success?3000:5000);p.edit().putString("command_result",message).putString("result_action",action).putBoolean("result_success",success).putLong("result_until",expiry).apply();VehicleWidgets.refresh(c);ui.postDelayed(()->{if(p.getLong("result_until",0)==expiry){p.edit().remove("command_result").remove("result_action").remove("result_success").remove("result_until").apply();VehicleWidgets.refresh(c);}},success?3000:5000);});}
 @Override public void onReceive(Context context,Intent intent){Context c=context.getApplicationContext();Grant grant=consume(intent.getStringExtra("nonce"));SharedPreferences settings=c.getSharedPreferences("settings",0),cache=c.getSharedPreferences(VehicleWidgets.CACHE,0);
  if(grant==null||SystemClock.elapsedRealtime()>grant.expires||index(grant.action)<0||!grant.verifier.equals(settings.getString("app_pin_mac",""))||!grant.device.equals(settings.getString("cloud_device",""))||((KeyguardManager)c.getSystemService(Context.KEYGUARD_SERVICE)).isDeviceLocked()||appCommand.get()||busy(c)||!sending.compareAndSet(false,true))return;
  PendingResult pending=goAsync();long started=SystemClock.elapsedRealtime();VehicleWidgets.refresh(c);
  new Thread(()->{boolean monitor=false;try{
   int i=index(grant.action);WidgetTransport t=new WidgetTransport(c,grant.device);String sensor=t.ids.get(i<2?"guard":"rpm"),entity=cache.getString("cmd_"+KEYS[i],"");if(sensor==null||entity.isEmpty())throw new IllegalStateException();
   WidgetTransport.Snapshot before=t.get(2500);t.publish(before);String state=before.state(sensor);if(!"on".equals(before.state(t.ids.get("connection")))||!known(i,state)||before.state(entity).isEmpty()||"unavailable".equals(before.state(entity))){result(c,grant.action,"Команда недоступна",false);return;}
   if(target(i,state))return;
   if(!t.current()||!grant.verifier.equals(settings.getString("app_pin_mac",""))||!entity.equals(cache.getString("cmd_"+KEYS[i],""))||SystemClock.elapsedRealtime()-started>3500||((KeyguardManager)c.getSystemService(Context.KEYGUARD_SERVICE)).isDeviceLocked())return;
   long deadline=System.currentTimeMillis()+20000;cache.edit().putLong("command_until",deadline).putString("command_action",grant.action).apply();monitor=true;boolean accepted=false;try{int code=t.press(entity,5000);accepted=code>=200&&code<300;if(!accepted&&code>=400){monitor=false;cache.edit().remove("command_until").remove("command_action").apply();result(c,grant.action,"Команда отклонена",false);}}catch(Exception ignored){/* delivery uncertain; do not resend */}
   if(monitor)WidgetRefreshWork.confirm(c,grant.device,grant.action,sensor,before.changed(sensor),deadline,accepted);
  }catch(Exception e){result(c,grant.action,"Команда недоступна",false);}finally{sending.set(false);ui.post(()->{try{VehicleWidgets.refresh(c);WidgetRefreshWork.burst(c);}finally{pending.finish();}});}},"widget-command").start();
 }
}
