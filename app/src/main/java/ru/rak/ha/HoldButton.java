package ru.rak.ha;
import android.content.Context;
import android.graphics.*;
import android.os.SystemClock;
import android.view.*;
import android.widget.Button;
import android.animation.ValueAnimator;
import android.view.animation.LinearInterpolator;

/** Tap requests confirmation; a deliberate uninterrupted hold sends once. */
final class HoldButton extends Button {
 static final long HOLD_MS=1000,TAP_MS=250;
 final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
 Runnable direct;boolean fast,tracking,consumed;int pointer=-1;long downAt;float x,y,progress;
 ValueAnimator animator;
 HoldButton(Context c){super(c);}
 void configure(boolean enable,Runnable confirm,Runnable send){cancelHold();fast=enable;direct=send;setOnClickListener(v->confirm.run());setLongClickable(false);}
 void cancelHold(){removeCallbacks(deadline);tracking=false;consumed=true;pointer=-1;stopAnimation();setPressed(false);}
 void stopAnimation(){if(animator!=null){animator.cancel();animator=null;}progress=0;invalidate();}
 void beginAnimation(){
  animator=ValueAnimator.ofFloat(0f,1f);animator.setDuration(HOLD_MS);animator.setInterpolator(new LinearInterpolator());
  animator.addUpdateListener(v->{if(!tracking||consumed)return;progress=(float)v.getAnimatedValue();invalidate();if(SystemClock.uptimeMillis()-downAt>=HOLD_MS)finishHold();});animator.start();
  postDelayed(deadline,HOLD_MS);
 }
 final Runnable deadline=()->{if(tracking&&!consumed)finishHold();};
 void finishHold(){
  if(!tracking||consumed||!isEnabled()||!isShown()||!isAttachedToWindow()||!hasWindowFocus()){cancelHold();return;}
  if(SystemClock.uptimeMillis()-downAt<HOLD_MS)return;
  consumed=true;tracking=false;removeCallbacks(deadline);if(animator!=null){animator.cancel();animator=null;}progress=1;invalidate();setPressed(false);
  performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
  Runnable action=direct;if(action!=null)action.run();postDelayed(()->{if(!tracking){progress=0;invalidate();}},180);
 }
 @Override public boolean onFilterTouchEventForSecurity(MotionEvent event){if((event.getFlags()&(MotionEvent.FLAG_WINDOW_IS_OBSCURED|MotionEvent.FLAG_WINDOW_IS_PARTIALLY_OBSCURED))!=0){cancelHold();return false;}return super.onFilterTouchEventForSecurity(event);}
 @Override public boolean onTouchEvent(MotionEvent event){
  if(!fast)return super.onTouchEvent(event);
  switch(event.getActionMasked()){
   case MotionEvent.ACTION_DOWN:
    if(!isEnabled())return false;
    removeCallbacks(deadline);stopAnimation();tracking=true;consumed=false;pointer=event.getPointerId(0);downAt=SystemClock.uptimeMillis();x=event.getX();y=event.getY();setPressed(true);beginAnimation();return true;
   case MotionEvent.ACTION_MOVE:
    if(tracking){int index=event.findPointerIndex(pointer);if(index<0){cancelHold();return true;}float px=event.getX(index),py=event.getY(index);float slop=ViewConfiguration.get(getContext()).getScaledTouchSlop()*2f;
     if(px<0||py<0||px>getWidth()||py>getHeight()||Math.abs(px-x)>slop||Math.abs(py-y)>slop)cancelHold();}
    return true;
   case MotionEvent.ACTION_POINTER_DOWN:
   case MotionEvent.ACTION_POINTER_UP:
   case MotionEvent.ACTION_CANCEL:cancelHold();return true;
   case MotionEvent.ACTION_UP:
    boolean tap=tracking&&!consumed&&SystemClock.uptimeMillis()-downAt<=TAP_MS&&event.getX()>=0&&event.getX()<=getWidth()&&event.getY()>=0&&event.getY()<=getHeight();
    removeCallbacks(deadline);cancelHold();if(tap&&isEnabled())performClick();return true;
   default:return true;
  }
 }
 @Override public boolean performClick(){return super.performClick();}
 @Override public void setEnabled(boolean enabled){super.setEnabled(enabled);if(!enabled&&paint!=null)cancelHold();}
 @Override protected void onDetachedFromWindow(){removeCallbacks(deadline);cancelHold();super.onDetachedFromWindow();}
 @Override public void onWindowFocusChanged(boolean focused){super.onWindowFocusChanged(focused);if(!focused){removeCallbacks(deadline);cancelHold();}else if(commandWaiting||commandCompleted>0)invalidate();}
 // Separate from the one-second hold animation. No callbacks send commands.
 static final long SPIN_MS=1000, STRIPE_MS=1500, COMPLETION_MS=1000;
 boolean commandWaiting;long commandSince,commandCompleted;
 void showCommandWaiting(long since){
  commandWaiting=true;commandSince=since;commandCompleted=0;cancelHold();
  android.graphics.drawable.Drawable prior=getCompoundDrawables()[1];int size=prior==null?Math.round(24*getResources().getDisplayMetrics().density):prior.getBounds().width();
  android.graphics.drawable.Drawable spinner=new WaitingGlyph();spinner.setBounds(0,0,size,size);setCompoundDrawables(null,spinner,null,null);invalidate();
 }
 void showCommandCompletion(long when){commandCompleted=when;invalidate();}
 float phase(long now,long period){return MotionUi.enabled()?((Math.max(0,now-commandSince)%period)/(float)period):0.25f;}
 final class WaitingGlyph extends android.graphics.drawable.Drawable {
  final Paint glyphPaint=new Paint(Paint.ANTI_ALIAS_FLAG);
  @Override public void draw(Canvas c){Rect bounds=getBounds();float d=getResources().getDisplayMetrics().density;float inset=2*d;RectF ring=new RectF(bounds.left+inset,bounds.top+inset,bounds.right-inset,bounds.bottom-inset);
   glyphPaint.setStyle(Paint.Style.STROKE);glyphPaint.setStrokeWidth(2.2f*d);glyphPaint.setStrokeCap(Paint.Cap.ROUND);glyphPaint.setColor(DesignTokens.tint(MainActivity.BORDER,MainActivity.ACCENT,18));c.drawOval(ring,glyphPaint);
   glyphPaint.setColor(MainActivity.ACCENT);c.drawArc(ring,-90+360*phase(SystemClock.uptimeMillis(),SPIN_MS),95,false,glyphPaint);
  }
  @Override public void setAlpha(int alpha){glyphPaint.setAlpha(alpha);}
  @Override public void setColorFilter(ColorFilter filter){glyphPaint.setColorFilter(filter);}
  @Override public int getOpacity(){return PixelFormat.TRANSLUCENT;}
 }
 void drawCommandVisual(Canvas c){
  long now=SystemClock.uptimeMillis();float d=getResources().getDisplayMetrics().density;float inset=d,radius=DesignTokens.BUTTON*d;
  RectF bounds=new RectF(inset,inset,getWidth()-inset,getHeight()-inset);if(bounds.width()<=0||bounds.height()<=0)return;
  boolean animate=MotionUi.enabled();boolean visible=isAttachedToWindow()&&isShown()&&getWindowVisibility()==View.VISIBLE&&hasWindowFocus();
  if(commandWaiting){
   int save=c.save();Path shape=new Path();shape.addRoundRect(bounds,radius,radius,Path.Direction.CW);c.clipPath(shape);
   float y=getHeight()-4*d;paint.setColor(MainActivity.BORDER);c.drawRect(0,y,getWidth(),getHeight(),paint);
   float segment=getWidth()*.33f,x=phase(now,STRIPE_MS)*(getWidth()+segment)-segment;paint.setColor(MainActivity.ACCENT);c.drawRoundRect(new RectF(x,y,x+segment,getHeight()),2*d,2*d,paint);c.restoreToCount(save);
   if(animate&&visible)postInvalidateOnAnimation();
  }else if(commandCompleted>0){
   float elapsed=(now-commandCompleted)/(float)COMPLETION_MS;
   if(animate&&elapsed>=0&&elapsed<1){
    // One subdued pulse, identical for confirmed, rejected and timed-out waits.
    float pulse=(float)Math.sin(Math.PI*elapsed);paint.setStyle(Paint.Style.FILL);paint.setColor((MainActivity.ACCENT&0xffffff)|(Math.round(34*pulse)<<24));c.drawRoundRect(bounds,radius,radius,paint);
    paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(1.5f*d);paint.setColor((MainActivity.ACCENT&0xffffff)|(Math.round(155*pulse)<<24));c.drawRoundRect(bounds,radius,radius,paint);paint.setStyle(Paint.Style.FILL);
    if(visible)postInvalidateOnAnimation();
   }
  }
 }
 @Override protected void onDraw(Canvas c){
  drawCommandVisual(c);
  if(!commandWaiting&&progress>0){int save=c.save();float inset=getResources().getDisplayMetrics().density;float radius=DesignTokens.BUTTON*inset;Path shape=new Path();shape.addRoundRect(new RectF(inset,inset,getWidth()-inset,getHeight()-inset),radius,radius,Path.Direction.CW);c.clipPath(shape);
   paint.setColor((MainActivity.ACCENT&0xffffff)|0x44000000);c.drawRect(0,0,getWidth()*progress,getHeight(),paint);
   paint.setColor(MainActivity.ACCENT);c.drawRect(0,getHeight()-4*inset,getWidth()*progress,getHeight(),paint);c.restoreToCount(save);}
  if(!IconLabelButton.drawContent(this,c,DesignTokens.ACTION_OFFSET))super.onDraw(c);
 }
}
