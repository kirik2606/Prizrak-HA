package ru.rak.ha;
import android.app.Dialog;
import android.view.Gravity;
import android.widget.*;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.Locale;
import java.util.function.BiConsumer;

/** One or two taps select an inclusive range. Theme follows the application palette. */
final class HistoryCalendar {
 final MainActivity a;final LocalDate today;final BiConsumer<LocalDate,LocalDate> result;
 final LinearLayout content,grid;final TextView monthLabel,summary;final Button next;
 YearMonth month;LocalDate first,last;boolean awaiting;Dialog dialog;
 HistoryCalendar(MainActivity a,LocalDate first,LocalDate last,BiConsumer<LocalDate,LocalDate> result){
  this.a=a;this.result=result;today=LocalDate.now();this.first=first==null?today:first;this.last=last==null?this.first:last;month=YearMonth.from(this.last);
  content=a.vertical();LinearLayout bar=new LinearLayout(a);bar.setGravity(Gravity.CENTER_VERTICAL);content.addView(bar);
  Button prev=a.button("‹",false);prev.setContentDescription("Предыдущий месяц");bar.addView(prev,new LinearLayout.LayoutParams(a.dp(48),-2));
  monthLabel=a.text("",16,MainActivity.TEXT);monthLabel.setGravity(Gravity.CENTER);bar.addView(monthLabel,new LinearLayout.LayoutParams(0,-2,1));
  next=a.button("›",false);next.setContentDescription("Следующий месяц");bar.addView(next,new LinearLayout.LayoutParams(a.dp(48),-2));
  prev.setOnClickListener(v->{month=month.minusMonths(1);render();});next.setOnClickListener(v->{if(month.isBefore(YearMonth.from(today))){month=month.plusMonths(1);render();}});
  grid=new LinearLayout(a);grid.setOrientation(LinearLayout.VERTICAL);content.addView(grid);summary=a.text("",13,MainActivity.MUTED);content.addView(summary);render();
 }
 void show(){dialog=new UiDialog(a).setTitle("Выберите период").setView(content).setNegativeButton("Отмена",null).setPositiveButton("Показать",(d,w)->result.accept(first,last)).show();}
 void render(){
  monthLabel.setText(month.format(DateTimeFormatter.ofPattern("LLLL yyyy",Locale.getDefault())));next.setEnabled(month.isBefore(YearMonth.from(today)));next.setAlpha(next.isEnabled()?1f:.4f);
  grid.removeAllViews();LinearLayout labels=new LinearLayout(a);grid.addView(labels);for(String label:new String[]{"Пн","Вт","Ср","Чт","Пт","Сб","Вс"}){TextView t=a.text(label,12,MainActivity.MUTED);t.setGravity(Gravity.CENTER);labels.addView(t,new LinearLayout.LayoutParams(0,a.dp(25),1));}
  LocalDate d=month.atDay(1).minusDays(month.atDay(1).getDayOfWeek().getValue()-1L);
  for(int w=0;w<6;w++){LinearLayout row=new LinearLayout(a);grid.addView(row);for(int i=0;i<7;i++,d=d.plusDays(1)){final LocalDate day=d;TextView t=a.text(YearMonth.from(d).equals(month)?String.valueOf(d.getDayOfMonth()):"",14,MainActivity.TEXT);t.setGravity(Gravity.CENTER);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,a.dp(44),1);lp.setMargins(a.dp(1),a.dp(1),a.dp(1),a.dp(1));row.addView(t,lp);if(!YearMonth.from(d).equals(month))continue;boolean enabled=!d.isAfter(today);boolean selected=!d.isBefore(first)&&!d.isAfter(last);boolean edge=d.equals(first)||d.equals(last);
   t.setTextColor(edge?MainActivity.onAccent(MainActivity.ACCENT):enabled?MainActivity.TEXT:MainActivity.MUTED);t.setAlpha(enabled?1f:.35f);t.setBackground(a.panel(edge?MainActivity.ACCENT:selected?DesignTokens.tint(MainActivity.PANEL,MainActivity.ACCENT,20):MainActivity.PANEL,8));t.setContentDescription(d.format(DateTimeFormatter.ofPattern("dd MMMM yyyy",Locale.getDefault())));t.setSelected(selected);t.setEnabled(enabled);if(enabled)t.setOnClickListener(v->choose(day));
  }}
  long count=ChronoUnit.DAYS.between(first,last)+1;DateTimeFormatter fmt=DateTimeFormatter.ofPattern("dd.MM.yyyy");summary.setText(first.format(fmt)+(first.equals(last)?"":" — "+last.format(fmt))+" · "+count+" / 7 дней\n"+(awaiting?"Выберите конец периода или нажмите «Показать».":"Нажмите день, затем при необходимости конец периода."));
 }
 void choose(LocalDate d){if(!awaiting){first=last=d;awaiting=true;}else{LocalDate lo=d.isBefore(first)?d:first,hi=d.isBefore(first)?first:d;if(ChronoUnit.DAYS.between(lo,hi)>=7){summary.setText("Максимум 7 дней. Выберите более близкую дату.");return;}first=lo;last=hi;awaiting=false;}render();}
}
