package ru.rak.ha;
import android.app.Dialog;
import android.content.Context;
import android.os.Build;
import android.view.*;

/** Reject an entire obscured gesture, not only its final tap. */
final class SafeTouch {
 private SafeTouch(){}
 static void protect(Window window){if(window!=null&&Build.VERSION.SDK_INT>=31)window.setHideOverlayWindows(true);}
 interface Dispatch {boolean send(MotionEvent event);}
 static final class Guard {
  boolean blocked;
  boolean dispatch(MotionEvent event,Dispatch next){
   int action=event.getActionMasked();
   if(action==MotionEvent.ACTION_DOWN)blocked=false;
   int flags=MotionEvent.FLAG_WINDOW_IS_OBSCURED|MotionEvent.FLAG_WINDOW_IS_PARTIALLY_OBSCURED;
   if((event.getFlags()&flags)!=0&&!blocked){
    blocked=true;
    MotionEvent cancel=MotionEvent.obtain(event);cancel.setAction(MotionEvent.ACTION_CANCEL);
    try{next.send(cancel);}finally{cancel.recycle();}
   }
   if(blocked)return true;
   return next.send(event);
  }
 }
 static final class ProtectedDialog extends Dialog {
  final Guard guard=new Guard();
  ProtectedDialog(Context c){super(c);protect(getWindow());}
  ProtectedDialog(Context c,int theme){super(c,theme);protect(getWindow());}
  @Override public boolean dispatchTouchEvent(MotionEvent event){return guard.dispatch(event,super::dispatchTouchEvent);}
 }
}
