package ru.rak.ha;

import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.os.SystemClock;
import android.view.View;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

/** Fresh disposable emulator, only the in-memory demo. No server, no commands. */
final class RakOfflineVisualProbe {
    final Instrumentation instrumentation;
    final Context context;
    RakOfflineVisualProbe(Instrumentation i, Context c){instrumentation=i;context=c;}
    static void require(boolean value){if(!value)throw new AssertionError("Offline visual assertion");}
    void ui(Runnable check){
        AtomicReference<Throwable> error=new AtomicReference<>();
        instrumentation.runOnMainSync(()->{try{check.run();}catch(Throwable failure){error.set(failure);}});
        if(error.get()!=null)throw new AssertionError("Offline UI",error.get());
    }
    void run()throws Exception{
        require(!RakApiProfiles.configured(SecureStorage.prefs(context))&&!OnlineSettings.saved(SecureStorage.prefs(context)));
        require(AppUpdates.prefs(context).edit().putBoolean("auto_check",false).putBoolean("auto_download",false).commit());
        require(SecureStorage.prefs(context).edit().putInt("legal_revision",LegalScreen.REVISION).putBoolean(DemoSession.FLAG,true).commit());
        MainActivity a=(MainActivity)instrumentation.startActivitySync(new Intent(context,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        try{
            AtomicBoolean ready=new AtomicBoolean();
            long until=SystemClock.elapsedRealtime()+15000;
            while(SystemClock.elapsedRealtime()<until){
                ui(()->ready.set(a.demo()&&a.resumed&&a.cloud.ready&&a.cloud.attached));
                if(ready.get())break;
                Thread.sleep(100);
            }
            require(ready.get());
            ui(()->{
                a.cloud.render();
                require("cloud".equals(a.page)&&a.cloud.diagram!=null&&a.cloud.actions!=null);
                require(a.serviceButton!=null&&a.serviceButton.getVisibility()==View.VISIBLE);
                require(a.scenarioButton!=null&&a.scenarioButton.getVisibility()==View.GONE);
                a.settings();
                require("settings".equals(a.page)&&a.root.getChildCount()>0);
                a.cloud.show();
                require("cloud".equals(a.page)&&a.cloud.diagram!=null);
            });
        }finally{
            instrumentation.runOnMainSync(a::finish);
            instrumentation.waitForIdleSync();
        }
    }
}
