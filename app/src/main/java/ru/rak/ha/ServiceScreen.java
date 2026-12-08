package ru.rak.ha;

import android.app.*;
import android.text.InputType;
import android.view.*;
import android.widget.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.*;

/** Local service UI, scoped to a single selected vehicle and source. */
final class ServiceScreen {
 final CloudScreen c;final MainActivity a;final String scope;final ServiceReminders store;
 Dialog dialog,picker;boolean closed;
 ServiceScreen(CloudScreen c){this.c=c;a=c.a;scope=c.metricScope();store=new ServiceReminders(a,scope);}
 static boolean allowed(CloudScreen c){return c.attached&&c.a.resumed&&!c.a.gate.locked&&"cloud".equals(c.a.page)&&!c.selected.isEmpty()&&LegalScreen.accepted(c.p);}
 boolean valid(){return !closed&&c.serviceScreen==this&&allowed(c)&&scope.equals(c.metricScope());}
 static void open(CloudScreen c){if(!allowed(c))return;if(c.serviceScreen!=null)c.serviceScreen.close();ServiceScreen s=new ServiceScreen(c);c.serviceScreen=s;s.list();}
 void close(){closed=true;if(picker!=null)picker.dismiss();if(dialog!=null)dialog.dismiss();}
 void show(UiDialog ui){if(!valid())return;dialog=ui.show();Dialog active=dialog;active.setOnDismissListener(d->{a.dialogs.remove(active);if(dialog==active)dialog=null;c.queue();});}
 void replace(){if(dialog!=null){Dialog old=dialog;dialog=null;old.dismiss();}}
 static String number(BigDecimal n){return n.stripTrailingZeros().toPlainString();}
 static String date(LocalDate d){return d.format(DateTimeFormatter.ofPattern("dd.MM.yyyy"));}
 static String reason(int reason){return reason==3?"Наступили дата и пробег":reason==1?"Достигнут целевой пробег":"Наступила дата обслуживания";}
 String detail(ServiceReminders.Item v,BigDecimal odo){String result=v.target==null?"":"До "+number(v.target)+" км";if(v.date!=null)result+=(result.isEmpty()?"":" · ")+date(v.date);if(v.completed)return result+" · Выполнено";if(v.snooze>System.currentTimeMillis())return result+" · Отложено до "+new java.text.SimpleDateFormat("dd.MM HH:mm",Locale.getDefault()).format(new Date(v.snooze));int due=v.reason(odo);return result+(due==0?" · Активно":" · "+reason(due));}
 void list(){if(!valid())return;replace();List<ServiceReminders.Item> items=store.read();BigDecimal odo=c.serviceOdometer();LinearLayout box=a.vertical();box.addView(a.text(c.display(c.selected)+" · "+(a.demo()?"Деморежим":OnlineSettings.direct(c.p)?"Tecel":"Home Assistant"),12,MainActivity.MUTED));TextView odometer=a.text(odo==null?"—":number(odo)+" км",26,MainActivity.TEXT);odometer.setTypeface(null,android.graphics.Typeface.BOLD);box.addView(odometer);box.addView(a.text("Текущий пробег",12,MainActivity.MUTED));box.addView(a.text("Напоминания · "+items.size()+" из "+ServicePolicy.LIMIT,16,MainActivity.TEXT));
  for(ServiceReminders.Item v:items){LinearLayout row=a.vertical();android.graphics.drawable.GradientDrawable bg=a.panel(MainActivity.BG,DesignTokens.CARD);bg.setStroke(a.dp(1),MainActivity.BORDER);row.setBackground(bg);row.setPadding(a.dp(12),a.dp(8),a.dp(12),a.dp(8));LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.bottomMargin=a.dp(DesignTokens.GAP);box.addView(row,lp);LinearLayout inner=new LinearLayout(a);inner.setGravity(Gravity.CENTER_VERTICAL);row.addView(inner);ImageView icon=new ImageView(a);icon.setImageResource(R.drawable.ic_service);icon.setColorFilter(v.reason(odo)>0?MainActivity.WARN:MainActivity.MUTED);LinearLayout.LayoutParams ip=new LinearLayout.LayoutParams(a.dp(24),a.dp(24));ip.rightMargin=a.dp(8);inner.addView(icon,ip);LinearLayout copy=a.vertical();inner.addView(copy,new LinearLayout.LayoutParams(0,-2,1));TextView name=a.text(v.name,16,MainActivity.TEXT);name.setTypeface(null,android.graphics.Typeface.BOLD);copy.addView(name);copy.addView(a.text(detail(v,odo),12,v.reason(odo)>0?MainActivity.WARN:MainActivity.MUTED));inner.addView(a.text("›",24,MainActivity.MUTED));row.setOnClickListener(w->edit(v.id));}
  if(items.isEmpty())box.addView(a.text("Нет напоминаний. Добавьте обслуживание по пробегу или дате.",14,MainActivity.MUTED));
  Button add=a.button("Добавить напоминание",true);add.setEnabled(items.size()<ServicePolicy.LIMIT);box.addView(add);add.setOnClickListener(w->edit(null));show(new UiDialog(a).setTitle("Обслуживание").setView(box).setNegativeButton("Закрыть",null));
 }
 void edit(String id){if(!valid())return;replace();List<ServiceReminders.Item> items=store.read();ServiceReminders.Item existing=null;for(ServiceReminders.Item v:items)if(v.id.equals(id)){existing=v;break;}if(existing==null&&id!=null)return;if(existing==null&&items.size()>=ServicePolicy.LIMIT)return;final ServiceReminders.Item v=existing==null?new ServiceReminders.Item():existing;boolean fresh=existing==null;LinearLayout form=a.vertical();
  form.addView(a.text("Название",14,MainActivity.TEXT));EditText name=new EditText(a);name.setSingleLine(true);name.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(80)});name.setText(v.name);name.setHint("Например, замена масла");a.styleField(name);form.addView(name);
  form.addView(a.text("Целевой пробег, км (необязательно)",14,MainActivity.TEXT));EditText target=new EditText(a);target.setSingleLine(true);target.setInputType(InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_FLAG_DECIMAL);target.setHint("Например, 60000");target.setText(v.target==null?"":number(v.target));a.styleField(target);form.addView(target);BigDecimal current=c.serviceOdometer();form.addView(a.text("Текущий пробег: "+(current==null?"—":number(current)+" км"),12,MainActivity.MUTED));
  form.addView(a.text("Дата (необязательно)",14,MainActivity.TEXT));LocalDate[] chosen={v.date};LinearLayout dates=new LinearLayout(a);form.addView(dates);Button date=a.button(chosen[0]==null?"Выбрать дату":date(chosen[0]),false);dates.addView(date,new LinearLayout.LayoutParams(0,-2,1));Button clear=a.button("Сбросить",false);dates.addView(clear);clear.setOnClickListener(w->{chosen[0]=null;date.setText("Выбрать дату");});
  date.setOnClickListener(w->{if(!valid())return;LocalDate initial=chosen[0]==null?LocalDate.now():chosen[0];DatePickerDialog d=new DatePickerDialog(a,(view,y,m,day)->{if(valid()){chosen[0]=LocalDate.of(y,m+1,day);date.setText(date(chosen[0]));}},initial.getYear(),initial.getMonthValue()-1,initial.getDayOfMonth()){
   final SafeTouch.Guard guard=new SafeTouch.Guard();
   @Override public boolean dispatchTouchEvent(MotionEvent event){return guard.dispatch(event,super::dispatchTouchEvent);}
  };picker=d;a.dialogs.add(d);d.setOnDismissListener(x->{a.dialogs.remove(d);if(picker==d)picker=null;});d.show();if(d.getWindow()!=null){SafeTouch.protect(d.getWindow());}});
  form.addView(a.text("Если заданы оба условия, напоминание появится по первому из них.",12,MainActivity.MUTED));StyledToggle active=new StyledToggle(a);active.setText("Активно");active.setChecked(!v.completed);form.addView(active);TextView error=a.text("",13,MainActivity.WARN);form.addView(error);
  if(!fresh){Button delete=a.button("Удалить напоминание",false);form.addView(delete);delete.setOnClickListener(w->{if(!valid())return;replace();show(new UiDialog(a).setTitle("Удалить напоминание?").setMessage(v.name).setNegativeButton("Отмена",(d,k)->edit(v.id)).setPositiveButton("Удалить",(d,k)->{if(!valid())return;List<ServiceReminders.Item> all=store.read();all.removeIf(x->x.id.equals(v.id));if(!store.save(all))a.notice("Не удалось сохранить");list();}));});}
  show(new UiDialog(a).setTitle(fresh?"Добавить напоминание":"Редактировать напоминание").setView(form).setNegativeButton("Отмена",(d,k)->list()).setPositiveValidator(()->{if(!valid())return false;String n=name.getText().toString().trim(),t=target.getText().toString().trim().replace(',','.');BigDecimal km=t.isEmpty()?null:ServicePolicy.kilometers(t,"km");if(n.isEmpty()||!t.isEmpty()&&km==null||km==null&&chosen[0]==null){error.setText("Введите название и хотя бы одно корректное условие");return false;}List<ServiceReminders.Item> all=store.read();if(fresh&&all.size()>=ServicePolicy.LIMIT){error.setText("Достигнут предел: 5 напоминаний");return false;}v.name=n;v.target=km;v.date=chosen[0];v.completed=!active.isChecked();v.snooze=0;v.triggered=0;if(fresh)all.add(v);else{boolean found=false;for(int i=0;i<all.size();i++)if(all.get(i).id.equals(v.id)){all.set(i,v);found=true;break;}if(!found){error.setText("Напоминание удалено");return false;}}if(!store.save(all)){error.setText("Не удалось сохранить");return false;}return true;}).setPositiveButton("Сохранить",(d,k)->list()));
 }
}
