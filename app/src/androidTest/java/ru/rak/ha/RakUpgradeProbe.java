package ru.rak.ha;

import android.app.Instrumentation;
import android.content.ComponentName;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Bundle;
import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.Collections;

/** Offline, disposable emulator only. The same test APK targets the old and new signed release. */
public final class RakUpgradeProbe extends Instrumentation {
    private Bundle args;
    @Override public void onCreate(Bundle arguments){super.onCreate(arguments);args=arguments;start();}
    private static void require(boolean value,String label){if(!value)throw new AssertionError(label);}
    private static byte[] bytes(String s){return s.getBytes(StandardCharsets.UTF_8);}
    private static String sample(SecureStorage.Kind kind){return "synthetic-upgrade-"+kind.name();}
    private void providers(Context c)throws Exception {
        require(VehicleWidgets.PROVIDERS.length==4,"widget count");
        for(Class<?> type:VehicleWidgets.PROVIDERS)c.getPackageManager().getReceiverInfo(new ComponentName(c,type),0);
    }
    private void seed(Context c)throws Exception{
        require("4.6.5".equals(AppUpdates.version(c)),"old version");
        SharedPreferences.Editor ed=SecureStorage.prefs(c).edit();
        for(SecureStorage.Kind k:new SecureStorage.Kind[]{SecureStorage.Kind.HA,SecureStorage.Kind.TECEL,SecureStorage.Kind.SMS})
            SecureStorage.write(c,ed,k,bytes(sample(k)));
        require(ed.putString("cloud_url","https://synthetic.invalid").putString("cloud_device","synthetic-old")
            .putString("cloud_name","Synthetic vehicle").putString("theme_mode","dark").putInt("custom_color",0xff123456)
            .putBoolean("custom_accent",true).putString("online_source","ha").putInt("legal_revision",5).commit(),"seed preferences");
        require(AppUpdates.prefs(c).edit().putBoolean("auto_check",false).putBoolean("auto_download",false).commit(),"disable updates");
        ServiceReminders.Item item=new ServiceReminders.Item();item.name="Synthetic service";item.date=LocalDate.of(2030,1,1);
        require(new ServiceReminders(c,"vehicle:local:").save(Collections.singletonList(item)),"seed service reminder");
        require(c.getExternalFilesDir(null)!=null,"candidate directory");
        providers(c);
    }
    private void validateCandidate(Context c)throws Exception{
        require("4.6.5".equals(AppUpdates.version(c)),"old verifier");
        File apk=new File(c.getExternalFilesDir(null),"rak-candidate.apk");
        require(AppUpdates.verified(c,apk,"4.7.0"),"candidate signature/version");
        require(!AppUpdates.verified(c,apk,"4.6.5"),"wrong version rejected");
        File bad=new File(c.getCacheDir(),"invalid.apk");
        try(FileOutputStream out=new FileOutputStream(bad)){out.write(bytes("not an APK"));}
        require(!AppUpdates.verified(c,bad,"4.7.0"),"invalid APK rejected");
        bad.delete();
    }
    private void after(Context c)throws Exception{
        require("4.7.0".equals(AppUpdates.version(c)),"upgraded version");
        for(SecureStorage.Kind k:new SecureStorage.Kind[]{SecureStorage.Kind.HA,SecureStorage.Kind.TECEL,SecureStorage.Kind.SMS})
            require(sample(k).equals(SecureStorage.readText(c,k)),"preserved encrypted "+k.name());
        SharedPreferences p=SecureStorage.prefs(c);
        require("Synthetic vehicle".equals(p.getString("cloud_name","")),"vehicle alias");
        require("dark".equals(p.getString("theme_mode",""))&&p.getBoolean("custom_accent",false)&&p.getInt("custom_color",0)==0xff123456,"appearance");
        require(!OnlineSettings.haSaved(p),"legacy token must not activate API v1");
        require(!AppUpdates.auto(c)&&!AppUpdates.download(c),"update settings");
        require(new ServiceReminders(c,"vehicle:local:").read().stream().anyMatch(i->"Synthetic service".equals(i.name)),"service reminder");
        providers(c);
        require(!AppUpdates.verified(c,new File(c.getExternalFilesDir(null),"rak-candidate.apk"),"4.7.0"),"same version rejected");
    }
    @Override public void onStart(){
        Bundle result=new Bundle();
        try {
            Context c=getTargetContext();
            String mode=args.getString("mode","");
            if("seed".equals(mode))seed(c);
            else if("verify".equals(mode))validateCandidate(c);
            else if("after".equals(mode))after(c);
            else throw new IllegalArgumentException("unknown mode");
            result.putString("probe","PASS");finish(0,result);
        }catch(Throwable e){result.putString("probe","FAIL "+e.getClass().getSimpleName()+": "+e.getMessage());finish(1,result);}
    }
}
