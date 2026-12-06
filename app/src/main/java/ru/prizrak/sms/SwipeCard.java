package ru.prizrak.sms;
import android.content.Context;
import android.view.*;
import android.widget.LinearLayout;
final class SwipeCard extends LinearLayout {
 interface Listener {void swipe(int direction);}
 final Listener listener;float x,y;boolean horizontal;
 SwipeCard(Context c,Listener l){super(c);listener=l;setClickable(true);}
 @Override public boolean onInterceptTouchEvent(MotionEvent e){switch(e.getActionMasked()){case MotionEvent.ACTION_DOWN:x=e.getX();y=e.getY();horizontal=false;break;case MotionEvent.ACTION_MOVE:float dx=e.getX()-x,dy=e.getY()-y;if(Math.abs(dx)>ViewConfiguration.get(getContext()).getScaledTouchSlop()*2&&Math.abs(dx)>Math.abs(dy)*1.5f){horizontal=true;getParent().requestDisallowInterceptTouchEvent(true);return true;}break;}return false;}
 @Override public boolean onTouchEvent(MotionEvent e){switch(e.getActionMasked()){case MotionEvent.ACTION_DOWN:x=e.getX();y=e.getY();horizontal=false;return true;case MotionEvent.ACTION_MOVE:float dx=e.getX()-x,dy=e.getY()-y;if(Math.abs(dx)>ViewConfiguration.get(getContext()).getScaledTouchSlop()*2&&Math.abs(dx)>Math.abs(dy)*1.5f){horizontal=true;getParent().requestDisallowInterceptTouchEvent(true);}return true;case MotionEvent.ACTION_UP:float delta=e.getX()-x;if(horizontal&&Math.abs(delta)>getResources().getDisplayMetrics().density*40)listener.swipe(delta<0?1:-1);else performClick();getParent().requestDisallowInterceptTouchEvent(false);horizontal=false;return true;case MotionEvent.ACTION_CANCEL:getParent().requestDisallowInterceptTouchEvent(false);horizontal=false;return true;}return true;}
 @Override public boolean performClick(){super.performClick();return true;}
}