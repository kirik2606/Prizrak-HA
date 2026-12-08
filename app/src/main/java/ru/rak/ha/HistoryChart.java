package ru.rak.ha;

import android.graphics.*;
import android.view.*;
import java.text.SimpleDateFormat;
import java.util.*;

/** Native time-scaled chart. Unknown samples and unit changes break the path. */
final class HistoryChart extends View {
 final MainActivity a;final List<HistoryLogic.Point> points;final long start,end;final Paint p=new Paint(3);final AppPalette palette;
 double min=Double.POSITIVE_INFINITY,max=Double.NEGATIVE_INFINITY;int picked=-1;float left,right,top,bottom;
 HistoryChart(MainActivity a,List<HistoryLogic.Point> data,long start,long end){super(a);this.a=a;this.start=start;this.end=end;points=HistoryLogic.compress(data);palette=AppPalette.read(a);for(HistoryLogic.Point v:points)if(v.number()!=null){double n=v.number().doubleValue();min=Math.min(min,n);max=Math.max(max,n);}if(min==max){double margin=Math.max(1,Math.abs(min)*.01);min-=margin;max+=margin;}setContentDescription("График истории. Нажмите для выбора показания.");setFocusable(true);}
 float x(long time){return left+(right-left)*(float)((time-start)/(double)Math.max(1,end-start));}
 float y(double value){return bottom-(bottom-top)*(float)((value-min)/(max-min));}
 String format(double value){return String.format(Locale.getDefault(),"%.3f",value).replaceAll("0+$","").replaceAll("[,.]$","");}
 String date(long t){return new SimpleDateFormat(end-start>86400000L?"dd.MM HH:mm":"HH:mm",Locale.getDefault()).format(new Date(t));}
 @Override protected void onDraw(Canvas c){super.onDraw(c);left=a.dp(52);right=getWidth()-a.dp(12);top=a.dp(48);bottom=getHeight()-a.dp(28);if(right<=left||bottom<=top||!Double.isFinite(min)||!Double.isFinite(max))return;
  p.setTextSize(11*getResources().getDisplayMetrics().scaledDensity);p.setStrokeWidth(a.dp(1));p.setTextAlign(Paint.Align.RIGHT);
  for(int i=0;i<=4;i++){float yy=top+(bottom-top)*i/4f;p.setColor(palette.border);c.drawLine(left,yy,right,yy,p);p.setColor(palette.muted);c.drawText(format(max-(max-min)*i/4),left-a.dp(5),yy+a.dp(4),p);}
  p.setTextAlign(Paint.Align.CENTER);for(int i=0;i<=3;i++){long t=start+(end-start)*i/3;p.setColor(palette.muted);c.drawText(date(t),left+(right-left)*i/3,bottom+a.dp(19),p);}
  HistoryLogic.Point prev=null;p.setColor(palette.accent);p.setStrokeWidth(a.dp(2));for(HistoryLogic.Point point:points){if(point.number()==null){prev=null;continue;}float xx=x(point.time),yy=y(point.number().doubleValue());if(prev!=null&&prev.unit.equals(point.unit))c.drawLine(x(prev.time),y(prev.number().doubleValue()),xx,yy,p);c.drawCircle(xx,yy,a.dp(2),p);prev=point;}
  if(picked>=0){HistoryLogic.Point v=points.get(picked);float xx=x(v.time),yy=y(v.number().doubleValue());p.setColor(palette.muted);p.setStrokeWidth(a.dp(1));c.drawLine(xx,top,xx,bottom,p);p.setColor(palette.accent);c.drawCircle(xx,yy,a.dp(5),p);p.setColor(palette.text);p.setTextSize(14*getResources().getDisplayMetrics().scaledDensity);c.drawText(date(v.time)+" · "+v.state+" "+v.unit,getWidth()/2f,a.dp(26),p);}
 }
 @Override public boolean onTouchEvent(android.view.MotionEvent e){if(e.getActionMasked()==MotionEvent.ACTION_DOWN)return true;if(e.getActionMasked()==MotionEvent.ACTION_UP){float best=Float.MAX_VALUE;int index=-1;for(int i=0;i<points.size();i++){HistoryLogic.Point v=points.get(i);if(v.number()==null)continue;float distance=Math.abs(x(v.time)-e.getX());if(distance<best){best=distance;index=i;}}picked=index;if(index>=0){HistoryLogic.Point v=points.get(index);announceForAccessibility(date(v.time)+" "+v.state+" "+v.unit);}performClick();invalidate();return true;}return true;}
 @Override public boolean performClick(){super.performClick();return true;}
}
