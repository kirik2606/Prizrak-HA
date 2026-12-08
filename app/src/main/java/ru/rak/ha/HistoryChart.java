package ru.rak.ha;

import android.graphics.*;
import android.view.*;
import android.widget.TextView;
import java.text.SimpleDateFormat;
import java.util.*;

/** One average per bucket; selected point reports min/max as well. */
final class HistoryChart extends View {
 final MainActivity a;final List<HistoryLogic.Bucket> buckets;final long start,end;final Paint p=new Paint(3);final AppPalette palette;
 final TextView stats;final String unit;final int digits,days;
 double min=Double.POSITIVE_INFINITY,max=Double.NEGATIVE_INFINITY;int picked=-1;float left,right,top,bottom;
 HistoryChart(MainActivity a,List<HistoryLogic.Point> data,long start,long end,int days,String key,String unit,TextView stats){
  super(a);this.a=a;this.start=start;this.end=end;this.days=days;this.unit=unit;this.stats=stats;
  digits="battery_voltage".equals(key)||"V".equalsIgnoreCase(unit)||"В".equals(unit)?1:Arrays.asList("latitude","longitude").contains(key)?5:0;
  buckets=HistoryLogic.aggregate(data,start,end,days,java.time.ZoneId.systemDefault());palette=AppPalette.read(a);
  for(HistoryLogic.Bucket b:buckets)if(b.count>0){min=Math.min(min,b.mean());max=Math.max(max,b.mean());}
  if(Double.isFinite(min)&&Double.isFinite(max)){double step=Math.pow(10,-digits);double high=max,low=min;double tick=Math.max(step,Math.ceil((high-low)/4/step)*step);min=Math.floor(low/tick)*tick;max=min+4*tick;if(max<high){tick=Math.max(tick+step,Math.ceil((high-low)/3/step)*step);min=Math.floor(low/tick)*tick;max=min+4*tick;}}
  setContentDescription("График средних значений. Нажмите для выбора интервала.");setFocusable(true);
 }
 float x(long time){return left+(right-left)*(float)((time-start)/(double)Math.max(1,end-start));}
 float y(double value){return bottom-(bottom-top)*(float)((value-min)/(max-min));}
 String format(double value){return String.format(new Locale("ru","RU"),"%."+digits+"f",value);}
 String date(long t,String pattern){return new SimpleDateFormat(pattern,new Locale("ru","RU")).format(new Date(t));}
 long center(HistoryLogic.Bucket b){return b.from+(b.to-b.from)/2;}
 String label(HistoryLogic.Bucket b){return days==1?date(b.from,"HH:mm")+"–"+date(b.to,"HH:mm"):date(b.from,"dd.MM.yyyy");}
 @Override protected void onDraw(Canvas c){super.onDraw(c);left=a.dp(digits>2?74:58);right=getWidth()-a.dp(12);top=a.dp(14);bottom=getHeight()-a.dp(28);if(right<=left||bottom<=top||!Double.isFinite(min)||!Double.isFinite(max))return;
  p.setTextSize(11*getResources().getDisplayMetrics().scaledDensity);p.setStrokeWidth(a.dp(1));p.setTextAlign(Paint.Align.RIGHT);
  for(int i=0;i<=4;i++){float yy=top+(bottom-top)*i/4f;p.setColor(palette.border);c.drawLine(left,yy,right,yy,p);p.setColor(palette.muted);c.drawText(format(max-(max-min)*i/4),left-a.dp(5),yy+a.dp(4),p);}
  p.setTextAlign(Paint.Align.CENTER);for(int i=0;i<=3;i++){long t=start+(end-start)*i/3;p.setColor(palette.muted);c.drawText(date(t,days==1?"HH:mm":"dd.MM"),left+(right-left)*i/3,bottom+a.dp(19),p);}
  HistoryLogic.Bucket prev=null;p.setColor(palette.accent);p.setStrokeWidth(a.dp(2));for(HistoryLogic.Bucket b:buckets){if(b.count==0){prev=null;continue;}float xx=x(center(b)),yy=y(b.mean());if(prev!=null&&!prev.gap&&!b.gap)c.drawLine(x(center(prev)),y(prev.mean()),xx,yy,p);c.drawCircle(xx,yy,a.dp(3),p);prev=b;}
  if(picked>=0){HistoryLogic.Bucket b=buckets.get(picked);float xx=x(center(b)),yy=y(b.mean());p.setColor(palette.muted);p.setStrokeWidth(a.dp(1));c.drawLine(xx,top,xx,bottom,p);p.setColor(palette.accent);c.drawCircle(xx,yy,a.dp(5),p);}
 }
 @Override public boolean onTouchEvent(MotionEvent e){if(e.getActionMasked()==MotionEvent.ACTION_DOWN)return true;if(e.getActionMasked()==MotionEvent.ACTION_UP){float best=Float.MAX_VALUE;int index=-1;for(int i=0;i<buckets.size();i++){HistoryLogic.Bucket b=buckets.get(i);if(b.count==0)continue;float distance=Math.abs(x(center(b))-e.getX());if(distance<best){best=distance;index=i;}}picked=index;if(index>=0){HistoryLogic.Bucket b=buckets.get(index);String u=unit.isEmpty()?"":" "+unit;String detail=label(b)+"\nСреднее: "+format(b.mean())+u+" · Мин: "+format(b.min)+u+" · Макс: "+format(b.max)+u;stats.setText(detail);announceForAccessibility(detail);}performClick();invalidate();return true;}return true;}
 @Override public boolean performClick(){super.performClick();return true;}
}
