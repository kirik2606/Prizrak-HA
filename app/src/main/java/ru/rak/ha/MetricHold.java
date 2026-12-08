package ru.rak.ha;
import android.view.*;
import android.os.SystemClock;

/** Read-only metric picker: one second, no progress animation, never a command. */
final class MetricHold implements View.OnTouchListener {
 interface Hit {int slot(View v,float x,float y);}
 interface Pick {void open(int slot);}
 static final long HOLD_MS=1000;
 final Hit hit;final Pick pick;final Pick tap;View target;int slot=-1,pointer=-1;float x,y;long began;boolean fired;
 MetricHold(Hit h,Pick p){this(h,p,null);}
 MetricHold(Hit h,Pick p,Pick t){hit=h;pick=p;tap=t;}
 final Runnable deadline=this::finish;
 void finish(){View v=target;if(v==null||fired||!v.isAttachedToWindow()||!v.isShown()||!v.hasWindowFocus()||SystemClock.uptimeMillis()-began<HOLD_MS){cancel();return;}fired=true;v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);pick.open(slot); }
 void cancel(){if(target!=null)target.removeCallbacks(deadline);target=null;pointer=-1;slot=-1;fired=false;}
 @Override public boolean onTouch(View v,MotionEvent e){
  switch(e.getActionMasked()){
   case MotionEvent.ACTION_DOWN:cancel();int i=hit.slot(v,e.getX(),e.getY());if(i<0)return true;target=v;slot=i;pointer=e.getPointerId(0);x=e.getX();y=e.getY();began=SystemClock.uptimeMillis();v.postDelayed(deadline,HOLD_MS);return true;
   case MotionEvent.ACTION_MOVE:if(target==v&&!fired){int j=e.findPointerIndex(pointer);float slop=ViewConfiguration.get(v.getContext()).getScaledTouchSlop();if(j<0||Math.abs(e.getX(j)-x)>slop||Math.abs(e.getY(j)-y)>slop||hit.slot(v,e.getX(j),e.getY(j))!=slot)cancel();}return true;
   case MotionEvent.ACTION_UP:if(target==v&&!fired&&tap!=null&&SystemClock.uptimeMillis()-began<HOLD_MS&&hit.slot(v,e.getX(),e.getY())==slot&&Math.abs(e.getX()-x)<=ViewConfiguration.get(v.getContext()).getScaledTouchSlop()&&Math.abs(e.getY()-y)<=ViewConfiguration.get(v.getContext()).getScaledTouchSlop()&&v.hasWindowFocus()){int chosen=slot;cancel();tap.open(chosen);return true;}cancel();return true;
    case MotionEvent.ACTION_CANCEL:case MotionEvent.ACTION_POINTER_DOWN:case MotionEvent.ACTION_POINTER_UP:cancel();return true;
  }return target==v;
 }
}
