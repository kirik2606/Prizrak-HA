package ru.prizrak.sms;
import android.animation.ValueAnimator;
import android.os.Build;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

/** Short, interruptible visual transitions. Never schedules vehicle actions. */
final class MotionUi {
 static boolean enabled(){return Build.VERSION.SDK_INT<26||ValueAnimator.areAnimatorsEnabled();}
 static void reset(View v){if(v==null)return;v.animate().cancel();v.setAlpha(1f);v.setTranslationX(0);v.setTranslationY(0);v.setScaleX(1f);v.setScaleY(1f);}
 static void enter(View v,float x,float y,float scale,long duration){if(v==null)return;reset(v);if(!enabled())return;v.setAlpha(.0f);v.setTranslationX(x);v.setTranslationY(y);v.setScaleX(scale);v.setScaleY(scale);v.animate().alpha(1).translationX(0).translationY(0).scaleX(1).scaleY(1).setDuration(duration).setInterpolator(new DecelerateInterpolator(1.6f)).start();}
 static void reveal(View v,float dy){enter(v,0,dy,1,190);}
 static void state(View v){if(v==null||!enabled())return;v.animate().cancel();v.setScaleX(.95f);v.setScaleY(.95f);v.animate().scaleX(1).scaleY(1).setDuration(180).setInterpolator(new DecelerateInterpolator(1.4f)).start();}
}
