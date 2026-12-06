package ru.prizrak.sms;
import android.content.Context;
import android.graphics.*;
import android.view.View;

final class VehicleDiagram extends View {
 final Paint p=new Paint(3);String[] states={"","","","","",""};boolean stale=true;
 VehicleDiagram(Context c){super(c);setContentDescription("Схема автомобиля: двери, капот, багажник");}
 void update(String[] s,boolean old){states=s.clone();stale=old;invalidate();}
 void rect(Canvas c,float l,float t,float r,float b,float radius,int color){p.setColor(color);p.setStyle(Paint.Style.FILL);c.drawRoundRect(l,t,r,b,radius,radius,p);}
 void line(Canvas c,float x,float y,float x2,float y2,int color,float width){p.setColor(color);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(width);p.setStrokeCap(Paint.Cap.ROUND);c.drawLine(x,y,x2,y2,p);p.setStyle(Paint.Style.FILL);}
 int color(int i){if(stale)return 0xff53616b;return "on".equals(states[i])?MainActivity.WARN:"off".equals(states[i])?MainActivity.GOOD:0xff53616b;}
 void panel(Canvas c,int i,float l,float t,float r,float b){rect(c,l,t,r,b,5,color(i));}
 @Override protected void onDraw(Canvas c){super.onDraw(c);float scale=Math.min(getWidth()/320f,getHeight()/210f);c.save();c.translate((getWidth()-320*scale)/2,(getHeight()-210*scale)/2);c.scale(scale,scale);
  rect(c,109,14,211,196,29,0xff293c4b);rect(c,117,19,203,191,24,0xff41586a);
  rect(c,102,37,115,74,5,0xff080e14);rect(c,205,37,218,74,5,0xff080e14);rect(c,102,139,115,176,5,0xff080e14);rect(c,205,139,218,176,5,0xff080e14);
  panel(c,4,126,25,194,50);panel(c,5,126,167,194,184);
  rect(c,124,57,196,83,8,0xff14232e);rect(c,128,88,192,132,9,0xff263a49);rect(c,124,137,196,160,8,0xff14232e);
  for(int i=0;i<4;i++){boolean left=i==0||i==2;float top=i<2?85:121,bot=top+30;float l=left?116:195,r=left?125:204;panel(c,i,l,top,r,bot);
   if("on".equals(states[i])&&!stale){float hinge=left?120:200;float end=left?84:236;line(c,hinge,top,end,top+22,color(i),6);}}
  rect(c,126,17,142,22,3,0xffe6d9bb);rect(c,178,17,194,22,3,0xffe6d9bb);rect(c,126,188,142,193,3,0xffbb6264);rect(c,178,188,194,193,3,0xffbb6264);
  p.setStyle(Paint.Style.FILL);p.setTextSize(10);p.setTextAlign(Paint.Align.CENTER);p.setColor(MainActivity.MUTED);c.drawText("ПЕРЕД",160,10,p);c.drawText("ЗАД",160,207,p);
  c.restore();
 }
}
