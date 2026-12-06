package ru.prizrak.sms;
import android.content.Context;
import android.graphics.*;
import android.view.View;

final class VehicleDiagram extends View {
 final Paint p=new Paint(3);String[] states={"","","","","",""};boolean stale=true;String lock="",guard="",engineLabel="";int engine=-1;
 VehicleDiagram(Context c){super(c);setContentDescription("Схема автомобиля: двери, капот, багажник");}
 void update(String[] s,boolean old,String l,String g,int e,String label){states=s.clone();stale=old;lock=l;guard=g;engine=e;engineLabel=label;setContentDescription("Автомобиль: "+("on".equals(l)?"замок открыт": "off".equals(l)?"замок закрыт":"")+", "+label+", "+("on".equals(g)?"под охраной":"off".equals(g)?"снят с охраны":"")+(old?", последние показания":""));invalidate();}
 void rect(Canvas c,float l,float t,float r,float b,float radius,int color){p.setColor(color);p.setStyle(Paint.Style.FILL);c.drawRoundRect(l,t,r,b,radius,radius,p);}
 void line(Canvas c,float x,float y,float x2,float y2,int color,float width){p.setColor(color);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(width);p.setStrokeCap(Paint.Cap.ROUND);c.drawLine(x,y,x2,y2,p);p.setStyle(Paint.Style.FILL);}
 int color(int i){if(stale)return 0xff53616b;return "on".equals(states[i])?MainActivity.WARN:"off".equals(states[i])?MainActivity.GOOD:0xff53616b;}
 void panel(Canvas c,int i,float l,float t,float r,float b){rect(c,l,t,r,b,5,color(i));}
 void drawLabel(Canvas c,String label,float x,float y,int col){p.setStyle(Paint.Style.FILL);p.setTextAlign(Paint.Align.CENTER);p.setTextSize(10);p.setColor(col);c.drawText(label,x,y,p);}
 static final int SYMBOL_IDLE=0xff84939e,SYMBOL_GOOD=0xff67e0b0,SYMBOL_WARN=0xffffb366;
 void drawSymbol(Canvas c,int res,float x,float y,int color,boolean highlighted){
  // Semantic colors remain independent of the selected UI accent.
  if(highlighted){p.setStyle(Paint.Style.FILL);p.setShader(new RadialGradient(x,y,24,new int[]{(color&0xffffff)|0x66000000,(color&0xffffff)|0x18000000,color&0xffffff},new float[]{0f,.65f,1f},Shader.TileMode.CLAMP));c.drawCircle(x,y,24,p);p.setShader(null);}
  int fill=highlighted?(color==SYMBOL_WARN?0xff493424:0xff174238):0xff28343e;
  rect(c,x-17,y-17,x+17,y+17,10,fill);
  p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(highlighted?1.8f:1f);p.setColor(highlighted?color:0xff596874);c.drawRoundRect(x-16,y-16,x+16,y+16,9,9,p);p.setStyle(Paint.Style.FILL);
  android.graphics.drawable.Drawable icon=getContext().getDrawable(res).mutate();icon.setTint(color);icon.setBounds((int)x-12,(int)y-12,(int)x+12,(int)y+12);icon.draw(c);
 }
 @Override protected void onDraw(Canvas c){super.onDraw(c);float scale=Math.min(getWidth()/320f,getHeight()/210f);c.save();c.translate((getWidth()-320*scale)/2,(getHeight()-210*scale)/2);c.scale(scale,scale);
  rect(c,109,14,211,196,29,0xff293c4b);rect(c,117,19,203,191,24,0xff41586a);
  rect(c,102,37,115,74,5,0xff080e14);rect(c,205,37,218,74,5,0xff080e14);rect(c,102,139,115,176,5,0xff080e14);rect(c,205,139,218,176,5,0xff080e14);
  panel(c,4,126,25,194,50);panel(c,5,126,167,194,184);
  rect(c,124,57,196,83,8,0xff14232e);rect(c,128,88,192,132,9,0xff263a49);rect(c,124,137,196,160,8,0xff14232e);
  for(int i=0;i<4;i++){boolean left=i==0||i==2;float top=i<2?85:121,bot=top+30;float l=left?116:195,r=left?125:204;panel(c,i,l,top,r,bot);
   if("on".equals(states[i])&&!stale){float hinge=left?120:200;float end=left?84:236;line(c,hinge,top,end,top+22,color(i),6);}}
  // Headlamps are a visual engine-running indicator, not actual lamp telemetry.
  boolean running=engine==1&&!stale;
  if(running){for(float x:new float[]{134,186}){p.setStyle(Paint.Style.FILL);p.setShader(new RadialGradient(x,17,14,new int[]{0x99fff0b0,0x33ffe9a0,0x00ffe9a0},new float[]{0f,.45f,1f},Shader.TileMode.CLAMP));c.drawCircle(x,17,14,p);p.setShader(null);}}
  int frontLamp=running?0xffffedb3:0xff53616b, rearLamp=running?0xffd26c70:0xff583f49;
  rect(c,126,17,142,22,3,frontLamp);rect(c,178,17,194,22,3,frontLamp);rect(c,126,188,142,193,3,rearLamp);rect(c,178,188,194,193,3,rearLamp);
  if(engine>=0){boolean highlighted=!stale&&(engine==1||engine==2);int col=stale?SYMBOL_IDLE:engine==1?SYMBOL_GOOD:engine==2?SYMBOL_WARN:SYMBOL_IDLE;drawSymbol(c,R.drawable.ic_engine,160,40,col,highlighted);drawLabel(c,engineLabel,257,39,stale?MainActivity.MUTED:engine==1?MainActivity.GOOD:engine==2?MainActivity.WARN:MainActivity.MUTED);line(c,181,40,208,40,MainActivity.MUTED,1);}
  if("on".equals(lock)||"off".equals(lock)){boolean closed="off".equals(lock);drawSymbol(c,closed?R.drawable.ic_lock:R.drawable.ic_unlock,160,109,stale?SYMBOL_IDLE:closed?SYMBOL_GOOD:SYMBOL_WARN,!stale);drawLabel(c,closed?"Закрыт":"Открыт",257,108,stale?MainActivity.MUTED:closed?MainActivity.GOOD:MainActivity.WARN);line(c,181,109,208,109,MainActivity.MUTED,1);}
  if("on".equals(guard)||"off".equals(guard)){boolean armed="on".equals(guard);drawLabel(c,armed?"Под охраной":"Снят с охраны",257,125,stale?MainActivity.MUTED:armed?MainActivity.GOOD:MainActivity.MUTED);}
  p.setStyle(Paint.Style.FILL);p.setTextSize(10);p.setTextAlign(Paint.Align.CENTER);p.setColor(MainActivity.MUTED);c.drawText("ПЕРЕД",160,10,p);c.drawText("ЗАД",160,207,p);
  c.restore();
 }
}
