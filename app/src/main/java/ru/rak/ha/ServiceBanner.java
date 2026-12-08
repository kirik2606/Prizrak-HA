package ru.rak.ha;

import android.graphics.drawable.GradientDrawable;
import android.view.*;
import android.widget.*;
import java.math.BigDecimal;
import java.util.*;

/** Inline, persistent card: does not cover commands, PIN, or existing banners. */
final class ServiceBanner extends LinearLayout {
 final CloudScreen c;final MainActivity a;String shown="";
 ServiceBanner(CloudScreen c){super(c.a);this.c=c;a=c.a;setOrientation(VERTICAL);setVisibility(GONE);setPadding(a.dp(12),a.dp(8),a.dp(12),a.dp(12));GradientDrawable bg=a.panel(MainActivity.PANEL,DesignTokens.CARD);bg.setStroke(a.dp(1),MainActivity.WARN);setBackground(bg);}
 void refresh(){
  if(!ServiceScreen.allowed(c)){hide();return;}
  String scope=c.metricScope();ServiceReminders store=new ServiceReminders(a,scope);BigDecimal odo=c.serviceOdometer();
  List<ServiceReminders.Item> items=store.read();boolean changed=false;
  for(ServiceReminders.Item v:items){if(v.completed)continue;int due=ServicePolicy.reason(v.target,v.date,odo,java.time.LocalDate.now(),false,0,System.currentTimeMillis(),v.triggered);if(due!=v.triggered){v.triggered=due;changed=true;}}
  if(changed&&!store.save(items)){hide();return;}
  if(c.startup!=null&&!c.startup.disposed||!a.dialogs.isEmpty()||a.actionBanner!=null||!c.waitingKey().isEmpty()){hide();return;}
  for(ServiceReminders.Item v:items){int due=v.reason(odo);if(due==0)continue;String signature=scope+v.id+v.name+due+":"+(getWidth()<a.dp(340));if(signature.equals(shown)&&getVisibility()==VISIBLE)return;shown=signature;removeAllViews();LinearLayout heading=new LinearLayout(a);heading.setGravity(Gravity.CENTER_VERTICAL);addView(heading);ImageView icon=new ImageView(a);icon.setImageResource(R.drawable.ic_service);icon.setColorFilter(MainActivity.WARN);LayoutParams ip=new LayoutParams(a.dp(24),a.dp(24));ip.rightMargin=a.dp(8);heading.addView(icon,ip);LinearLayout copy=a.vertical();heading.addView(copy,new LayoutParams(0,-2,1));TextView title=a.text(v.name,17,MainActivity.TEXT);title.setTypeface(null,android.graphics.Typeface.BOLD);copy.addView(title);String detail=ServiceScreen.reason(due)+(v.target!=null&&(due&1)!=0?" "+ServiceScreen.number(v.target)+" км":"");copy.addView(a.text(detail,13,MainActivity.MUTED));
   LinearLayout row=new LinearLayout(a);row.setOrientation(getWidth()<a.dp(340)?VERTICAL:HORIZONTAL);addView(row);Button done=a.button("Выполнено",true),later=a.button("Отложить на 24 часа",false);if(row.getOrientation()==VERTICAL){row.addView(done);row.addView(later);}else{row.addView(done,new LayoutParams(0,-2,1));LayoutParams lp=new LayoutParams(0,-2,1);lp.leftMargin=a.dp(8);row.addView(later,lp);}
   done.setOnClickListener(w->act(scope,v.id,true));later.setOnClickListener(w->act(scope,v.id,false));setVisibility(VISIBLE);announceForAccessibility(v.name+". "+ServiceScreen.reason(due));return;
  }hide();
 }
 void hide(){if(getVisibility()!=GONE)setVisibility(GONE);shown="";}
 void act(String scope,String id,boolean done){if(!ServiceScreen.allowed(c)||!scope.equals(c.metricScope())||!a.dialogs.isEmpty()||a.actionBanner!=null||!c.waitingKey().isEmpty())return;ServiceReminders store=new ServiceReminders(a,scope);List<ServiceReminders.Item> items=store.read();for(ServiceReminders.Item v:items)if(v.id.equals(id)&&v.reason(c.serviceOdometer())>0){if(done){v.completed=true;v.snooze=0;v.triggered=0;}else v.snooze=System.currentTimeMillis()+ServicePolicy.SNOOZE_MS;if(!store.save(items))a.notice("Не удалось сохранить напоминание");break;}shown="";refresh();}
}
