package ru.prizrak.sms;
import android.animation.*;
import android.content.Context;
import android.view.*;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;

/** Circular two-page carousel. Both pages are measured even when off screen. */
final class SwipeCard extends FrameLayout {
 interface Listener {void swipe(int direction);}
 final Listener listener;final int slop;int selected=0,pointer=-1;float x,y,progress;boolean dragging,rejected,settling;ValueAnimator motion;final int[] heights={0,0};
 SwipeCard(Context c,Listener l){super(c);listener=l;slop=ViewConfiguration.get(c).getScaledTouchSlop();setClickable(true);setFocusable(true);setClipChildren(true);setClipToPadding(true);}
 void setPage(int index){cancelMotion();selected=index==1?1:0;updatePages();}
 void advance(int direction){if(getChildCount()!=2||settling||dragging)return;animateTo(direction<0?1f:-1f,true);}
 void updatePages(){
  if(getChildCount()!=2)return;float width=Math.max(1,getWidth()-getPaddingLeft()-getPaddingRight());View current=getChildAt(selected),other=getChildAt(1-selected);
  current.setVisibility(VISIBLE);other.setVisibility(progress==0&&!dragging&&!settling?INVISIBLE:VISIBLE);
  current.setTranslationX(progress*width);other.setTranslationX((progress+(progress>0?-1:1))*width);
  current.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_AUTO);other.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
  requestLayout();invalidate();
 }
 @Override protected void onMeasure(int ws,int hs){
  int w=MeasureSpec.getSize(ws),inner=Math.max(0,w-getPaddingLeft()-getPaddingRight());
  int childW=MeasureSpec.makeMeasureSpec(inner,MeasureSpec.EXACTLY),childH=MeasureSpec.makeMeasureSpec(0,MeasureSpec.UNSPECIFIED);
  for(int i=0;i<getChildCount();i++){View v=getChildAt(i);v.measure(childW,childH);if(i<2)heights[i]=v.getMeasuredHeight();}
  int height=getChildCount()==2?Math.round(heights[selected]+(heights[1-selected]-heights[selected])*Math.abs(progress)):getChildCount()==1?getChildAt(0).getMeasuredHeight():0;
  setMeasuredDimension(resolveSize(w,ws),resolveSize(height+getPaddingTop()+getPaddingBottom(),hs));
 }
 @Override protected void onLayout(boolean changed,int l,int t,int r,int b){
  int left=getPaddingLeft(),top=getPaddingTop(),width=Math.max(0,r-l-left-getPaddingRight());
  for(int i=0;i<getChildCount();i++){View v=getChildAt(i);v.layout(left,top,left+width,top+v.getMeasuredHeight());}
  if(getChildCount()==2){getChildAt(selected).setTranslationX(progress*width);getChildAt(1-selected).setTranslationX((progress+(progress>0?-1:1))*width);}
 }
 void disallow(boolean value){if(getParent()!=null)getParent().requestDisallowInterceptTouchEvent(value);}
 void down(MotionEvent e){if(settling){rejected=true;pointer=-1;return;}pointer=e.getPointerId(0);x=e.getX();y=e.getY();dragging=false;rejected=false;}
 boolean detect(MotionEvent e){if(pointer<0||rejected||settling)return false;int i=e.findPointerIndex(pointer);if(i<0){rejected=true;return false;}float dx=e.getX(i)-x,dy=e.getY(i)-y;if(Math.abs(dy)>slop&&Math.abs(dy)>Math.abs(dx)){rejected=true;return false;}if(Math.abs(dx)>slop*1.35f&&Math.abs(dx)>Math.abs(dy)*1.25f){dragging=true;disallow(true);return true;}return false;}
 void move(MotionEvent e){int i=e.findPointerIndex(pointer);if(i<0){release(false);return;}float width=Math.max(1,getWidth()-getPaddingLeft()-getPaddingRight());progress=Math.max(-.99f,Math.min(.99f,(e.getX(i)-x)/width));updatePages();}
 void release(boolean commit){boolean wasDragging=dragging;dragging=false;pointer=-1;rejected=false;disallow(false);if(wasDragging){float target=commit&&Math.abs(progress)>0?(progress<0?-1:1):0;animateTo(target,target!=0);}}
 @Override public boolean onInterceptTouchEvent(MotionEvent e){
  switch(e.getActionMasked()){
   case MotionEvent.ACTION_DOWN:down(e);return settling;
   case MotionEvent.ACTION_MOVE:if(settling)return true;if(dragging||detect(e)){move(e);return true;}break;
   case MotionEvent.ACTION_POINTER_DOWN:case MotionEvent.ACTION_CANCEL:case MotionEvent.ACTION_UP:if(dragging)release(false);break;
  }return false;
 }
 @Override public boolean onTouchEvent(MotionEvent e){
  switch(e.getActionMasked()){
   case MotionEvent.ACTION_DOWN:down(e);return true;
   case MotionEvent.ACTION_MOVE:if(settling)return true;if(dragging||detect(e))move(e);return true;
   case MotionEvent.ACTION_UP:if(settling)return true;if(dragging){float threshold=Math.min(.25f,Math.max(.10f,32*getResources().getDisplayMetrics().density/Math.max(1,getWidth())));release(Math.abs(progress)>=threshold);}else{pointer=-1;disallow(false);if(!rejected)performClick();}return true;
   case MotionEvent.ACTION_POINTER_DOWN:case MotionEvent.ACTION_POINTER_UP:case MotionEvent.ACTION_CANCEL:if(!settling)release(false);return true;
  }return true;
 }
 void finishMove(float target,boolean commit){motion=null;settling=false;if(commit)selected=1-selected;progress=0;updatePages();if(commit){listener.swipe(target<0?1:-1);sendAccessibilityEvent(android.view.accessibility.AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED);}}
 void animateTo(float target,boolean commit){
  if(settling)return;if(!MotionUi.enabled()||Math.abs(progress-target)<.002f){finishMove(target,commit);return;}
  settling=true;ValueAnimator a=ValueAnimator.ofFloat(progress,target);motion=a;a.setDuration((long)Math.max(110,Math.min(260,260*Math.abs(target-progress))));a.setInterpolator(new DecelerateInterpolator(1.7f));
  a.addUpdateListener(v->{progress=(Float)v.getAnimatedValue();updatePages();});
  a.addListener(new AnimatorListenerAdapter(){@Override public void onAnimationEnd(Animator animation){if(motion==a)finishMove(target,commit);}});a.start();
 }
 void cancelMotion(){ValueAnimator old=motion;motion=null;if(old!=null)old.cancel();dragging=false;settling=false;rejected=false;pointer=-1;progress=0;disallow(false);updatePages();}
 @Override protected void onDetachedFromWindow(){cancelMotion();super.onDetachedFromWindow();}
 @Override public boolean performClick(){super.performClick();return true;}
 @Override public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info){super.onInitializeAccessibilityNodeInfo(info);info.setScrollable(true);info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD);info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD);}
 @Override public boolean performAccessibilityAction(int action,android.os.Bundle args){if(action==AccessibilityNodeInfo.ACTION_SCROLL_FORWARD||action==AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD){advance(action==AccessibilityNodeInfo.ACTION_SCROLL_FORWARD?1:-1);return true;}return super.performAccessibilityAction(action,args);}
}
