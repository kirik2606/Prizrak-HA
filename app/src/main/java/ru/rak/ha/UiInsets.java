package ru.rak.ha;

import android.app.Activity;
import android.os.Build;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.view.WindowMetrics;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;

/** The native Views screens keep their controls inside the safe area, including IME and cutouts. */
final class UiInsets {
    private UiInsets(){}
    static void barAppearance(Window window,boolean light){
        androidx.core.view.WindowInsetsControllerCompat controller=WindowCompat.getInsetsController(window,window.getDecorView());
        controller.setAppearanceLightStatusBars(light);controller.setAppearanceLightNavigationBars(light);
    }
    static void apply(Window window,View root,boolean keyboard){
        if(Build.VERSION.SDK_INT<35||window==null)return;
        WindowCompat.setDecorFitsSystemWindows(window,false);
        if(keyboard)window.setSoftInputMode((window.getAttributes().softInputMode&
                ~WindowManager.LayoutParams.SOFT_INPUT_MASK_ADJUST)|WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        final int left=root.getPaddingLeft(),top=root.getPaddingTop(),right=root.getPaddingRight(),bottom=root.getPaddingBottom();
        ViewCompat.setOnApplyWindowInsetsListener(root,(view,insets)->{
            Insets safe=insets.getInsets(WindowInsetsCompat.Type.systemBars()|WindowInsetsCompat.Type.displayCutout());
            int ime=keyboard?insets.getInsets(WindowInsetsCompat.Type.ime()).bottom:0;
            view.setPadding(left+safe.left,top+safe.top,right+safe.right,bottom+Math.max(safe.bottom,ime));
            return insets;
        });
        if(root.isAttachedToWindow())ViewCompat.requestApplyInsets(root);
        else root.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener(){
            @Override public void onViewAttachedToWindow(View v){v.removeOnAttachStateChangeListener(this);ViewCompat.requestApplyInsets(v);}
            @Override public void onViewDetachedFromWindow(View v){}
        });
    }
    static int availableWidth(Activity a){return available(a,true);}
    static int availableHeight(Activity a){return available(a,false);}
    private static int available(Activity a,boolean width){
        if(Build.VERSION.SDK_INT>=30){
            WindowMetrics metrics=a.getWindowManager().getCurrentWindowMetrics();
            android.graphics.Insets bars=metrics.getWindowInsets().getInsetsIgnoringVisibility(
                    android.view.WindowInsets.Type.systemBars()|android.view.WindowInsets.Type.displayCutout());
            return Math.max(1,width?metrics.getBounds().width()-bars.left-bars.right:
                    metrics.getBounds().height()-bars.top-bars.bottom);
        }
        return width?a.getResources().getDisplayMetrics().widthPixels:a.getResources().getDisplayMetrics().heightPixels;
    }
}
