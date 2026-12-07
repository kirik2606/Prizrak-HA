package ru.rak.ha;
import android.content.Context;
import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.text.Layout;
import android.os.SystemClock;
import android.view.*;
import android.widget.Button;
import android.animation.ValueAnimator;
import android.view.animation.LinearInterpolator;

/** Tap requests confirmation; a deliberate uninterrupted hold sends once. */
final class HoldButton extends Button {
 static final long HOLD_MS=1500,TAP_MS=250;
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
 @Override public void onWindowFocusChanged(boolean focused){super.onWindowFocusChanged(focused);if(!focused){removeCallbacks(deadline);cancelHold();}}
 @Override protected void onDraw(Canvas c){
  if(progress>0){int save=c.save();float inset=getResources().getDisplayMetrics().density;float radius=DesignTokens.BUTTON*inset;Path shape=new Path();shape.addRoundRect(new RectF(inset,inset,getWidth()-inset,getHeight()-inset),radius,radius,Path.Direction.CW);c.clipPath(shape);
   paint.setColor((MainActivity.ACCENT&0xffffff)|0x44000000);c.drawRect(0,0,getWidth()*progress,getHeight(),paint);
   paint.setColor(MainActivity.ACCENT);c.drawRect(0,getHeight()-4*inset,getWidth()*progress,getHeight(),paint);c.restoreToCount(save);}
  // TextView anchors a top compound drawable to the padding, not to the
  // centered text. Draw both as one measured group instead. Keep Button's
  // native layout, drawable state, text, accessibility and touch handling.
  Drawable icon=getCompoundDrawables()[1];Layout layout=getLayout();
  if(icon==null||layout==null||layout.getLineCount()==0){super.onDraw(c);return;}
  Rect bounds=icon.getBounds();int textHeight=layout.getHeight();int gap=getCompoundDrawablePadding();
  float groupHeight=bounds.height()+gap+textHeight;
  float offset=DesignTokens.ACTION_OFFSET*getResources().getDisplayMetrics().density;
  float top=Math.max(getPaddingTop(),Math.min((getHeight()-groupHeight)/2f+offset,getHeight()-getPaddingBottom()-groupHeight));
  int save=c.save();c.translate((getWidth()-bounds.width())/2f-bounds.left,top-bounds.top);icon.draw(c);c.restoreToCount(save);
  save=c.save();c.translate((getWidth()-layout.getWidth())/2f,top+bounds.height()+gap);layout.getPaint().setColor(getCurrentTextColor());layout.draw(c);c.restoreToCount(save);
 }
}
