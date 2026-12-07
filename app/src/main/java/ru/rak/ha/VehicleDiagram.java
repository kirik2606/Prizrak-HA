package ru.rak.ha;
import android.content.Context;
import android.graphics.*;
import android.view.View;

final class VehicleDiagram extends View {
 final Paint p=new Paint(3);String[] states={"","","","","",""};boolean stale=true;String lock="",guard="",engineLabel="";int engine=-1;String[] telemetry={"","","",""};boolean compact=false;
 VehicleDiagram(Context c){super(c);setContentDescription("Схема автомобиля: двери, капот, багажник");}
 void update(String[] s,boolean old,String l,String g,int e,String label){states=s.clone();stale=old;lock=l;guard=g;engine=e;engineLabel=label;setContentDescription("Автомобиль: "+("on".equals(l)?"замок открыт": "off".equals(l)?"замок закрыт":"")+", "+label+", "+("on".equals(g)?"под охраной":"off".equals(g)?"снят с охраны":"")+(old?", последние показания":""));invalidate();}
 void metrics(String[] values,boolean small){telemetry=values.clone();compact=small;invalidate();}
 void rect(Canvas c,float l,float t,float r,float b,float radius,int color){p.setColor(color);p.setStyle(Paint.Style.FILL);c.drawRoundRect(l,t,r,b,radius,radius,p);}
 void line(Canvas c,float x,float y,float x2,float y2,int color,float width){p.setColor(color);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(width);p.setStrokeCap(Paint.Cap.ROUND);c.drawLine(x,y,x2,y2,p);p.setStyle(Paint.Style.FILL);}
 int color(int i){if(stale)return 0xff53616b;return "on".equals(states[i])?SYMBOL_WARN:"off".equals(states[i])?SYMBOL_GOOD:0xff53616b;}
 void panel(Canvas c,int i,float l,float t,float r,float b){rect(c,l,t,r,b,5,color(i));}
 void drawLabel(Canvas c,String label,float x,float y,int col){p.setStyle(Paint.Style.FILL);p.setTextAlign(Paint.Align.CENTER);p.setTextSize(10);p.setColor(col);c.drawText(label,x,y,p);}
 static final int SYMBOL_IDLE=0xff84939e,SYMBOL_GOOD=0xff69baff,SYMBOL_WARN=0xffffb366;
 void drawSymbol(Canvas c,int res,float x,float y,int color,boolean highlighted){
  // Semantic colors remain independent of the selected UI accent.
  if(highlighted){p.setStyle(Paint.Style.FILL);p.setShader(new RadialGradient(x,y,24,new int[]{(color&0xffffff)|0x66000000,(color&0xffffff)|0x18000000,color&0xffffff},new float[]{0f,.65f,1f},Shader.TileMode.CLAMP));c.drawCircle(x,y,24,p);p.setShader(null);}
  int fill=highlighted?(color==SYMBOL_WARN?0xff493424:0xff183c55):0xff28343e;
  rect(c,x-17,y-17,x+17,y+17,10,fill);
  p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(highlighted?1.8f:1f);p.setColor(highlighted?color:0xff596874);c.drawRoundRect(x-16,y-16,x+16,y+16,9,9,p);p.setStyle(Paint.Style.FILL);
  android.graphics.drawable.Drawable icon=getContext().getDrawable(res).mutate();icon.setTint(color);icon.setBounds((int)x-12,(int)y-12,(int)x+12,(int)y+12);icon.draw(c);
 }

 void shape(Canvas c,int color,float... xy){Path path=new Path();path.moveTo(xy[0],xy[1]);for(int i=2;i<xy.length;i+=2)path.lineTo(xy[i],xy[i+1]);path.close();p.setColor(color);p.setStyle(Paint.Style.FILL);c.drawPath(path,p);}
 void outline(Canvas c,Path path,int color,float width){p.setColor(color);p.setStrokeWidth(width);p.setStyle(Paint.Style.STROKE);c.drawPath(path,p);p.setStyle(Paint.Style.FILL);}
 void seat(Canvas c,float x,float y){rect(c,x,y,x+22,y+26,6,0xff475665);rect(c,x+3,y+3,x+19,y+10,4,0xff687988);rect(c,x+4,y+12,x+18,y+23,4,0xff293a48);}
 void wheel(Canvas c,float x,float y){p.setColor(0xffaebdc8);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(2.4f);c.drawCircle(x,y,7,p);p.setStyle(Paint.Style.FILL);line(c,x-6,y,x+6,y,0xffaebdc8,1.8f);line(c,x,y,x,y+6,0xffaebdc8,1.8f);p.setColor(0xffaebdc8);c.drawCircle(x,y,2,p);}
 void metric(Canvas c,int i,float x,float y){if(i>=telemetry.length||telemetry[i]==null||telemetry[i].isEmpty())return;String[] labels={"АКБ","Обороты","Скорость","Салон"};int[] icons={R.drawable.ic_battery,R.drawable.ic_engine,R.drawable.ic_gauge,R.drawable.ic_heat};String value=telemetry[i];int tint=stale?0xff84939e:0xff69baff;
  rect(c,x-36,y-25,x+36,y+25,9,0xff202f3b);
  android.graphics.drawable.Drawable icon=getContext().getDrawable(icons[i]).mutate();icon.setTint(tint);icon.setBounds((int)x-7,(int)y-20,(int)x+7,(int)y-6);icon.draw(c);
  p.setStyle(Paint.Style.FILL);p.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));p.setTextAlign(Paint.Align.CENTER);p.setTextSize(13);while(p.measureText(value)>64&&p.getTextSize()>8)p.setTextSize(p.getTextSize()-1);p.setColor(stale?0xffa1aeb8:0xffedf4f9);c.drawText(value,x,y+8,p);p.setTypeface(Typeface.DEFAULT);p.setTextSize(9);p.setColor(0xffa6b8c5);c.drawText(labels[i],x,y+20,p);
 }
 @Override protected void onDraw(Canvas c){super.onDraw(c);boolean show=!compact&&getWidth()/Math.max(1f,getHeight())>=1.13f;boolean any=false;for(String s:telemetry)if(s!=null&&!s.isEmpty())any=true;show&=any;float width=show?320:174;float scale=Math.min(getWidth()/width,getHeight()/220f);c.save();c.translate((getWidth()-320*scale)/2,(getHeight()-220*scale)/2);c.scale(scale,scale);
  if(show){metric(c,0,42,64);metric(c,1,278,64);metric(c,2,42,155);metric(c,3,278,155);}
  // Sculpted body, bumpers, wheel arches, glass and cabin.
  rect(c,103,37,120,79,6,0xff0a121b);rect(c,200,37,217,79,6,0xff0a121b);rect(c,103,151,120,191,6,0xff0a121b);rect(c,200,151,217,191,6,0xff0a121b);
  Path body=new Path();body.moveTo(132,9);body.cubicTo(110,14,111,31,110,49);body.lineTo(114,83);body.lineTo(112,160);body.cubicTo(110,184,117,205,136,210);body.quadTo(160,215,184,210);body.cubicTo(203,205,210,184,208,160);body.lineTo(206,83);body.lineTo(210,49);body.cubicTo(209,31,210,14,188,9);body.quadTo(160,4,132,9);body.close();
  p.setShader(new LinearGradient(109,0,211,0,new int[]{0xff334654,0xff6a8293,0xff344754},null,Shader.TileMode.CLAMP));p.setStyle(Paint.Style.FILL);c.drawPath(body,p);p.setShader(null);outline(c,body,0xff9aafbd,1.3f);
  rect(c,128,12,192,19,3,0xff15242e);rect(c,127,201,193,207,3,0xff192935);
  shape(c,0xff233543,120,52,130,24,190,24,200,52,191,62,129,62);
  shape(c,color(4),126,47,135,25,185,25,194,47,187,54,133,54);
  shape(c,0xff10212d,124,62,196,62,188,86,132,86);
  shape(c,0xff385063,129,65,191,65,185,81,135,81);
  rect(c,129,86,191,160,8,0xff172832);
  rect(c,132,88,188,100,4,0xff364b5b);
  seat(c,133,103);seat(c,165,103);rect(c,134,137,186,154,5,0xff475665);line(c,160,138,160,153,0xff253643,1.5f);
  wheel(c,144,96);
  shape(c,0xff142530,132,162,188,162,196,178,124,178);shape(c,0xff344b5c,136,165,184,165,190,174,130,174);
  shape(c,color(5),126,183,194,183,188,198,132,198);
  for(int i=0;i<4;i++){boolean left=i==0||i==2;float top=i<2?85:125,bot=top+35;float l=left?116:195,r=left?125:204;if("on".equals(states[i])&&!stale){float hinge=left?120:200;rect(c,l,top,r,bot,3,0xff192935);c.save();c.rotate(left?38:-38,hinge,top);rect(c,hinge-3.5f,top,hinge+3.5f,bot,2.5f,color(i));line(c,hinge-1.6f,top+4,hinge-1.6f,bot-5,0xff9f6b3b,1.2f);line(c,hinge-1.5f,bot-8,hinge+1.5f,bot-8,0xff14232e,1.4f);c.restore();}else{rect(c,l,top,r,bot,3,color(i));line(c,left?119:201,top+9,left?122:198,top+9,0xff14232e,1.4f);}}
  rect(c,101,70,116,79,4,0xff455e70);rect(c,204,70,219,79,4,0xff455e70);
  boolean running=engine==1&&!stale;
  if(running){for(float x:new float[]{133,187}){p.setShader(new RadialGradient(x,20,19,new int[]{0x99fff0b0,0x33ffe9a0,0x00ffe9a0},new float[]{0f,.45f,1f},Shader.TileMode.CLAMP));c.drawCircle(x,20,19,p);p.setShader(null);}}
  int frontLamp=running?0xffffedb3:0xff879eac,rearLamp=running?0xffd26c70:0xff6b434c;
  shape(c,frontLamp,118,22,141,16,138,24,120,29);shape(c,frontLamp,202,22,179,16,182,24,200,29);
  shape(c,rearLamp,120,193,140,200,139,205,123,202);shape(c,rearLamp,200,193,180,200,181,205,197,202);
  if(engine>=0){boolean highlighted=!stale&&engine==1;drawSymbol(c,R.drawable.ic_engine,160,39,highlighted?SYMBOL_WARN:SYMBOL_IDLE,highlighted);}
  if("on".equals(lock)||"off".equals(lock)){boolean closed="off".equals(lock);drawSymbol(c,closed?R.drawable.ic_lock:R.drawable.ic_unlock,160,116,stale?SYMBOL_IDLE:closed?SYMBOL_GOOD:SYMBOL_WARN,!stale);}
  if("on".equals(guard)||"off".equals(guard)){boolean armed="on".equals(guard);drawSymbol(c,armed?R.drawable.ic_guard_status:R.drawable.ic_guard_status_off,160,151,stale?SYMBOL_IDLE:armed?SYMBOL_GOOD:SYMBOL_WARN,!stale);}
  c.restore();
 }
}
