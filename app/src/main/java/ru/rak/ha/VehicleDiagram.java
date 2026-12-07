package ru.rak.ha;
import android.content.Context;
import android.graphics.*;
import android.view.View;

final class VehicleDiagram extends View {
 final Paint p=new Paint(3);final AppPalette palette;String[] states={"","","","","",""};boolean stale=true;String lock="",guard="",engineLabel="";int engine=-1;String[] telemetry={"","","",""};boolean compact=false;boolean reserveMetricSpace;
 VehicleDiagram(Context c){super(c);palette=AppPalette.read(c);setContentDescription("Схема автомобиля: двери, капот, багажник");}
 void update(String[] s,boolean old,String l,String g,int e,String label){states=s.clone();stale=old;lock=l;guard=g;engine=e;engineLabel=label;setContentDescription("Автомобиль: "+("on".equals(l)?"замок открыт": "off".equals(l)?"замок закрыт":"")+", "+label+", "+("on".equals(g)?"под охраной":"off".equals(g)?"снят с охраны":"")+(old?", последние показания":""));invalidate();}
 void metrics(String[] values,boolean small){telemetry=values.clone();compact=small;invalidate();}
 void rect(Canvas c,float l,float t,float r,float b,float radius,int color){p.setColor(color);p.setStyle(Paint.Style.FILL);c.drawRoundRect(l,t,r,b,radius,radius,p);}
 void line(Canvas c,float x,float y,float x2,float y2,int color,float width){p.setColor(color);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(width);p.setStrokeCap(Paint.Cap.ROUND);c.drawLine(x,y,x2,y2,p);p.setStyle(Paint.Style.FILL);}
 int color(int i){if(stale)return 0xff53616b;return "on".equals(states[i])?SYMBOL_WARN:"off".equals(states[i])?SYMBOL_GOOD:0xff53616b;}
 static final int SYMBOL_IDLE=0xff84939e,SYMBOL_GOOD=0xff69baff,SYMBOL_WARN=0xffffb366;
 void drawSymbol(Canvas c,int res,float x,float y,int color,boolean highlighted){
  // Semantic colors remain independent of the selected UI accent.
  if(highlighted){p.setStyle(Paint.Style.FILL);p.setShader(new RadialGradient(x,y,17,new int[]{(color&0xffffff)|0x66000000,(color&0xffffff)|0x18000000,color&0xffffff},new float[]{0f,.65f,1f},Shader.TileMode.CLAMP));c.drawCircle(x,y,17,p);p.setShader(null);}
  int fill=highlighted?(color==SYMBOL_WARN?0xff493424:0xff183c55):0xff28343e;
  rect(c,x-12,y-12,x+12,y+12,7,fill);
  p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(highlighted?1.8f:1f);p.setColor(highlighted?color:0xff596874);c.drawRoundRect(x-12,y-12,x+12,y+12,7,7,p);p.setStyle(Paint.Style.FILL);
  android.graphics.drawable.Drawable icon=getContext().getDrawable(res).mutate();icon.setTint(color);icon.setBounds((int)x-9,(int)y-9,(int)x+9,(int)y+9);icon.draw(c);
 }

 void outline(Canvas c,Path path,int color,float width){p.setColor(color);p.setStrokeWidth(width);p.setStyle(Paint.Style.STROKE);c.drawPath(path,p);p.setStyle(Paint.Style.FILL);}
 void metric(Canvas c,int i,float x,float y){if(i>=telemetry.length||telemetry[i]==null||telemetry[i].isEmpty())return;String[] labels={"АКБ","Обороты","Скорость","Салон"};int[] icons={R.drawable.ic_battery,R.drawable.ic_engine,R.drawable.ic_gauge,R.drawable.ic_temperature};String value=telemetry[i];int tint=stale?palette.muted:palette.accent;
  rect(c,x-36,y-25,x+36,y+25,11,palette.bg);
  android.graphics.drawable.Drawable icon=getContext().getDrawable(icons[i]).mutate();icon.setTint(tint);icon.setBounds((int)x-7,(int)y-20,(int)x+7,(int)y-6);icon.draw(c);
  p.setStyle(Paint.Style.FILL);p.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));p.setTextAlign(Paint.Align.CENTER);p.setTextSize(13);while(p.measureText(value)>64&&p.getTextSize()>8)p.setTextSize(p.getTextSize()-1);p.setColor(stale?palette.muted:palette.text);c.drawText(value,x,y+8,p);p.setTypeface(Typeface.DEFAULT);p.setTextSize(9);p.setColor(palette.muted);c.drawText(labels[i],x,y+20,p);
 }
 @Override protected void onDraw(Canvas c){super.onDraw(c);boolean show=!compact&&getWidth()/Math.max(1f,getHeight())>=1.13f;boolean any=false;for(String s:telemetry)if(s!=null&&!s.isEmpty())any=true;show&=any||reserveMetricSpace;float width=show?320:174;float scale=Math.min(getWidth()/width,getHeight()/220f);c.save();c.translate((getWidth()-320*scale)/2,(getHeight()-220*scale)/2);c.scale(scale,scale);
  if(show){metric(c,0,42,64);metric(c,1,278,64);metric(c,2,42,155);metric(c,3,278,155);}
  // One continuous body; moving panels are drawn only when the corresponding
  // fresh sensor reports open. All paths stay within the existing 320 x 220 canvas.
  for(float y:new float[]{38,158}){rect(c,114,y,128,y+33,5,0xff0b121a);rect(c,192,y,206,y+33,5,0xff0b121a);}
  Path body=new Path();body.moveTo(139,12);body.quadTo(160,6,181,12);body.cubicTo(198,16,203,32,203,52);body.lineTo(198,85);body.lineTo(201,167);body.quadTo(205,188,193,204);body.quadTo(180,214,160,214);body.quadTo(140,214,127,204);body.quadTo(115,188,119,167);body.lineTo(122,85);body.lineTo(117,52);body.cubicTo(117,32,122,16,139,12);body.close();
  paintBody(c,body);
  Path front=new Path();front.moveTo(129,62);front.quadTo(160,55,191,62);front.lineTo(183,86);front.quadTo(160,80,137,86);front.close();glass(c,front,58,86);
  Path side=new Path();side.moveTo(130,69);side.lineTo(136,92);side.lineTo(136,157);side.lineTo(128,171);side.lineTo(126,97);side.close();glass(c,side,69,171);
  c.save();c.scale(-1,1,160,0);glass(c,side,69,171);c.restore();
  Path roof=new Path();roof.moveTo(139,89);roof.quadTo(160,83,181,89);roof.lineTo(182,157);roof.quadTo(160,164,138,157);roof.close();paintBody(c,roof);
  Path rear=new Path();rear.moveTo(137,164);rear.quadTo(160,171,183,164);rear.lineTo(191,182);rear.quadTo(160,190,129,182);rear.close();glass(c,rear,164,186);
  Path mirror=new Path();mirror.moveTo(119,77);mirror.lineTo(109,82);mirror.quadTo(107,89,119,89);mirror.lineTo(124,83);mirror.close();fill(c,mirror,0xff6d8493);outline(c,mirror,0xffa2b7c4,1);
  c.save();c.scale(-1,1,160,0);fill(c,mirror,0xff6d8493);outline(c,mirror,0xffa2b7c4,1);c.restore();
  // Hood hinge is at the windshield side. The open lid is foreshortened
  // toward its hinge; the engine icon stays at (160,34) in both states.
  boolean hood=isOpen(4);Path hoodPath=new Path();hoodPath.moveTo(133,20);hoodPath.quadTo(160,13,187,20);hoodPath.lineTo(190,55);hoodPath.quadTo(160,59,130,55);hoodPath.close();
  if(hood){fill(c,hoodPath,0xff101e28);outline(c,hoodPath,SYMBOL_WARN,1);rect(c,144,23,176,50,5,0xff41525e);for(int x=149;x<=173;x+=6)line(c,x,26,x,46,0xff263b49,1.6f);
   Path lid=new Path();lid.moveTo(132,55);lid.lineTo(135,49);lid.quadTo(160,46,185,49);lid.lineTo(188,55);lid.quadTo(160,59,132,55);lid.close();lid(c,lid,47,59,SYMBOL_WARN,1.5f);
  }else{lid(c,hoodPath,17,59,seam(4),.9f);line(c,140,23,135,49,0x88b3c2ca,1);line(c,180,23,185,49,0x88b3c2ca,1);}
  // Narrow trunk opening and lid are between the fixed rear lights.
  boolean trunk=isOpen(5);Path trunkPath=new Path();trunkPath.moveTo(140,188);trunkPath.quadTo(160,192,180,188);trunkPath.lineTo(179,207);trunkPath.quadTo(160,211,141,207);trunkPath.close();
  if(trunk){fill(c,trunkPath,0xff101d26);outline(c,trunkPath,SYMBOL_WARN,1);Path floor=new Path();floor.moveTo(146,201);floor.quadTo(160,204,174,201);outline(c,floor,0xff526571,1);Path lid=new Path();lid.moveTo(140,188);lid.quadTo(160,193,180,188);lid.lineTo(179,196);lid.quadTo(160,201,141,196);lid.close();lid(c,lid,188,201,SYMBOL_WARN,1.5f);
  }else{fill(c,trunkPath,0xff738997);outline(c,trunkPath,seam(5),1);}
  for(int i=0;i<4;i++){boolean left=i==0||i==2;float x=left?124:196,y=i<2?92:130;
   if(isOpen(i)){rect(c,x-5,y,x+7,y+30,2,0xff101d26);p.setColor(SYMBOL_WARN);p.setStrokeWidth(.7f);p.setStyle(Paint.Style.STROKE);c.drawRoundRect(x-5,y,x+7,y+30,2,2,p);p.setStyle(Paint.Style.FILL);
    c.save();c.rotate(left?42:-42,x,y);Path door=new Path();door.moveTo(x-4,y);door.quadTo(x,y-2,x+5,y+3);door.lineTo(x+4,y+29);door.quadTo(x,y+33,x-4,y+29);door.close();fill(c,door,0xff8298a7);outline(c,door,SYMBOL_WARN,1.5f);line(c,x,y+5,x,y+26,0xff263d4c,1.8f);c.restore();
   }else{float outer=left?123:197,inner=left?136:184;line(c,left?128:192,y,outer,y+30,seam(i),1);line(c,outer,y+30,inner,y+30,seam(i),1);}
  }
  boolean running=engine==1&&!stale;
  if(running){for(float x:new float[]{127,193}){p.setShader(new RadialGradient(x,27,13,new int[]{0x66ffedb3,0x00ffedb3},null,Shader.TileMode.CLAMP));p.setStyle(Paint.Style.FILL);c.drawCircle(x,27,13,p);p.setShader(null);}}
  Path lamp=new Path();lamp.moveTo(123,33);lamp.quadTo(125,22,131,19);p.setStrokeCap(Paint.Cap.ROUND);outline(c,lamp,running?0xfffff1c1:0xffa5bac8,3);
  Path tail=new Path();tail.moveTo(126,193);tail.quadTo(129,202,135,205);outline(c,tail,running?0xffed7275:0xff855660,3.5f);
  c.save();c.scale(-1,1,160,0);outline(c,lamp,running?0xfffff1c1:0xffa5bac8,3);outline(c,tail,running?0xffed7275:0xff855660,3.5f);c.restore();
  if(engine>=0)drawSymbol(c,R.drawable.ic_engine,160,34,running?SYMBOL_WARN:SYMBOL_IDLE,running);
  if("on".equals(lock)||"off".equals(lock)){boolean closed="off".equals(lock);drawSymbol(c,closed?R.drawable.ic_lock:R.drawable.ic_unlock,160,111,stale?SYMBOL_IDLE:closed?SYMBOL_GOOD:SYMBOL_WARN,!stale);}
  if("on".equals(guard)||"off".equals(guard)){boolean armed="on".equals(guard);drawSymbol(c,armed?R.drawable.ic_guard_status:R.drawable.ic_guard_status_off,160,145,stale?SYMBOL_IDLE:armed?SYMBOL_GOOD:SYMBOL_WARN,!stale);}
  c.restore();
 }
 boolean isOpen(int i){return !stale&&"on".equals(states[i]);}
 // Known closed seams are discreet blue-gray; unknown/stale seams neutral.
 int seam(int i){return !stale&&"off".equals(states[i])?0xff345c73:0xff84939e;}
 void fill(Canvas c,Path path,int color){p.setShader(null);p.setColor(color);p.setStyle(Paint.Style.FILL);c.drawPath(path,p);}
 void paintBody(Canvas c,Path path){p.setShader(new LinearGradient(117,0,203,0,new int[]{0xff425460,0xff899eac,0xff657c8b,0xff899eac,0xff425460},new float[]{0,.2f,.5f,.8f,1},Shader.TileMode.CLAMP));p.setStyle(Paint.Style.FILL);c.drawPath(path,p);p.setShader(null);outline(c,path,0xffa9becb,1.2f);}
 void glass(Canvas c,Path path,float top,float bottom){p.setShader(new LinearGradient(0,top,0,bottom,0xff2b4252,0xff13232f,Shader.TileMode.CLAMP));p.setStyle(Paint.Style.FILL);c.drawPath(path,p);p.setShader(null);outline(c,path,0xff94a9b8,.8f);}
 void lid(Canvas c,Path path,float top,float bottom,int border,float width){p.setShader(new LinearGradient(0,top,0,bottom,0xffa1b3be,0xff647b8a,Shader.TileMode.CLAMP));p.setStyle(Paint.Style.FILL);c.drawPath(path,p);p.setShader(null);outline(c,path,border,width);}
}
