package ru.rak.ha;

import android.app.Dialog;
import android.view.*;
import android.widget.*;
import java.math.BigDecimal;
import java.util.*;

/** Foreground service reminder dialog, never placed over another modal or pending command. */
final class ServiceBanner {
 final CloudScreen c;final MainActivity a;Dialog dialog;String shownScope="";
 ServiceBanner(CloudScreen c){this.c=c;a=c.a;}
 void refresh(){
  if(!ServiceScreen.allowed(c)){hide();return;}
  String scope=ServiceReminders.sharedScope(c);ServiceReminders store=new ServiceReminders(a,scope);BigDecimal odo=c.serviceOdometer();
  List<ServiceReminders.Item> items=store.read();boolean changed=false;
  for(ServiceReminders.Item v:items){if(v.completed)continue;int due=ServicePolicy.reason(v.target,v.date,odo,java.time.LocalDate.now(),false,0,System.currentTimeMillis(),v.triggered);if(due!=v.triggered){v.triggered=due;changed=true;}}
  if(changed&&!store.save(items)){hide();return;}
  if(dialog!=null&&dialog.isShowing()){if(!scope.equals(shownScope)||a.actionBanner!=null||!c.waitingKey().isEmpty())hide();else return;}
  if(c.startup!=null&&!c.startup.disposed||!a.dialogs.isEmpty()||a.actionBanner!=null||!c.waitingKey().isEmpty())return;
  for(ServiceReminders.Item v:items){int due=v.reason(odo);if(due==0)continue;
   LinearLayout box=a.vertical();ImageView icon=new ImageView(a);icon.setImageResource(R.drawable.ic_service);icon.setColorFilter(MainActivity.WARN);LinearLayout.LayoutParams ip=new LinearLayout.LayoutParams(a.dp(32),a.dp(32));ip.gravity=Gravity.CENTER_HORIZONTAL;box.addView(icon,ip);TextView title=a.text(v.name,19,MainActivity.TEXT);title.setTypeface(null,android.graphics.Typeface.BOLD);box.addView(title);
   String detail=ServiceScreen.reason(due)+(v.target!=null&&(due&1)!=0?" · "+ServiceScreen.km(v.target)+" км":"")+(v.date!=null&&(due&2)!=0?" · "+ServiceScreen.date(v.date):"");box.addView(a.text(detail,14,MainActivity.MUTED));
   Button done=a.button("Выполнено",true),later=a.button("Отложить на 24 часа",false);box.addView(done,new LinearLayout.LayoutParams(-1,-2));LinearLayout.LayoutParams laterParams=new LinearLayout.LayoutParams(-1,-2);laterParams.topMargin=a.dp(DesignTokens.GAP);box.addView(later,laterParams);
   shownScope=scope;Dialog active=new UiDialog(a).setTitle("Сервисное напоминание").setView(box).show();dialog=active;active.setCancelable(false);active.setCanceledOnTouchOutside(false);active.setOnDismissListener(d->{a.dialogs.remove(active);if(dialog==active)dialog=null;c.queue();});
   done.setOnClickListener(w->act(scope,v.id,true));later.setOnClickListener(w->act(scope,v.id,false));return;
  }
 }
 void hide(){if(dialog!=null){Dialog old=dialog;dialog=null;old.dismiss();}shownScope="";}
 void act(String scope,String id,boolean done){if(!ServiceScreen.allowed(c)||!scope.equals(ServiceReminders.sharedScope(c))||a.actionBanner!=null||!c.waitingKey().isEmpty())return;ServiceReminders store=new ServiceReminders(a,scope);List<ServiceReminders.Item> items=store.read();for(ServiceReminders.Item v:items)if(v.id.equals(id)&&v.reason(c.serviceOdometer())>0){if(done){v.completed=true;v.snooze=0;v.triggered=0;}else v.snooze=System.currentTimeMillis()+ServicePolicy.SNOOZE_MS;if(!store.save(items)){a.notice("Не удалось сохранить напоминание");return;}break;}hide();c.queue();}
}
