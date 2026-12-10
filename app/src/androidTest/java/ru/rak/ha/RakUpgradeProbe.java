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
    private String legacyVerifier="not_checked";
    @Override public void onCreate(Bundle arguments){super.onCreate(arguments);args=arguments;start();}
    private static void require(boolean value,String label){if(!value)throw new AssertionError(label);}
    private static byte[] bytes(String s){return s.getBytes(StandardCharsets.UTF_8);}
    private static String sample(SecureStorage.Kind kind){return "synthetic-upgrade-"+kind.name();}
    private void providers(Context c)throws Exception {
        require(VehicleWidgets.PROVIDERS.length==4,"widget count");
        for(Class<?> type:VehicleWidgets.PROVIDERS)c.getPackageManager().getReceiverInfo(new ComponentName(c,type),0);
    }
    private static final String CLIENT="11111111-1111-4111-8111-111111111111";
    private static final String SERVER="22222222-2222-4222-8222-222222222222";
    private static final String ALIAS="rak_api_v1_sign_"+CLIENT;
    private static RakApiIdentity.Profile profile(Context c)throws Exception{
        byte[] der=SecureStorage.store().getCertificate(ALIAS).getPublicKey().getEncoded();
        return new RakApiIdentity.Profile(SERVER,RakApiWire.b64(der),"https://127.0.0.1:49152","",CLIENT,ALIAS);
    }
    private void seed(Context c)throws Exception{
        require("4.7.4".equals(AppUpdates.version(c)),"old version");
        SharedPreferences.Editor ed=SecureStorage.prefs(c).edit();
        for(SecureStorage.Kind k:new SecureStorage.Kind[]{SecureStorage.Kind.HA,SecureStorage.Kind.TECEL,SecureStorage.Kind.SMS})
            SecureStorage.write(c,ed,k,bytes(sample(k)));
        java.security.KeyPairGenerator keys=java.security.KeyPairGenerator.getInstance("EC","AndroidKeyStore");
        keys.initialize(new android.security.keystore.KeyGenParameterSpec.Builder(ALIAS,android.security.keystore.KeyProperties.PURPOSE_SIGN)
                .setAlgorithmParameterSpec(new java.security.spec.ECGenParameterSpec("secp256r1")).setDigests(android.security.keystore.KeyProperties.DIGEST_SHA256).build());
        keys.generateKeyPair();
        RakApiIdentity.Profile paired=profile(c);
        org.json.JSONObject stored=paired.json();stored.remove("profile_version");stored.put("local_url","http://127.0.0.1:8123");
        SecureStorage.write(c,ed,SecureStorage.Kind.RAK_PAIR,bytes(stored.toString()));
        require(ed.putString("ha_device",RakApiVehicle.device(paired)).putString("cloud_device",RakApiVehicle.device(paired))
            .putString("cloud_name","Synthetic vehicle").putString("theme_mode","dark").putInt("custom_color",0xff123456)
            .putBoolean("custom_accent",true).putString("online_source","ha").putInt("legal_revision",6).commit(),"seed preferences");
        require(AppUpdates.prefs(c).edit().putBoolean("auto_check",false).putBoolean("auto_download",false).commit(),"disable updates");
        ServiceReminders.Item item=new ServiceReminders.Item();item.name="Synthetic service";item.date=LocalDate.of(2030,1,1);
        require(new ServiceReminders(c,"vehicle:local:").save(Collections.singletonList(item)),"seed service reminder");
        require(c.getExternalFilesDir(null)!=null,"candidate directory");
        providers(c);
    }
    @SuppressWarnings("deprecation")
    private void validateCandidate(Context c)throws Exception{
        require("4.7.4".equals(AppUpdates.version(c)),"old verifier");
        File pushed=new File(c.getExternalFilesDir(null),"rak-candidate.apk");
        File folder=AppUpdates.folder(c);require(folder.isDirectory()||folder.mkdirs(),"private update directory");
        File apk=new File(folder,"upgrade-probe.apk");
        require(pushed.isFile()&&pushed.length()>0&&pushed.length()<=AppUpdates.LIMIT,"candidate file");
        try(java.io.FileInputStream in=new java.io.FileInputStream(pushed);FileOutputStream out=new FileOutputStream(apk)){
            byte[] buffer=new byte[16384];int n;while((n=in.read(buffer))!=-1)out.write(buffer,0,n);
        }
        require(apk.length()==pushed.length(),"candidate copied into actual updater directory");
        android.content.pm.PackageManager pm=c.getPackageManager();
        int flags=android.content.pm.PackageManager.GET_SIGNING_CERTIFICATES;
        android.content.pm.PackageInfo own=pm.getPackageInfo(c.getPackageName(),flags);
        android.content.pm.PackageInfo candidate=pm.getPackageArchiveInfo(apk.getAbsolutePath(),flags|android.content.pm.PackageManager.GET_SIGNATURES);
        require(candidate!=null&&c.getPackageName().equals(candidate.packageName)&&"5.0.0".equals(candidate.versionName)
                &&AppUpdates.code(candidate)==96&&AppUpdates.code(own)==95,"candidate identity/version");
        require(AppUpdates.signed(candidate)&&AppUpdates.signed(own),"both packages have the pinned current signer");
        if(AppUpdates.verified(c,apk,"5.0.0"))legacyVerifier="PASS";
        else throw new AssertionError("4.7.4 updater rejected signed candidate");
        require(!AppUpdates.verified(c,apk,"4.7.4"),"wrong version rejected");
        File bad=new File(c.getCacheDir(),"invalid.apk");
        try(FileOutputStream out=new FileOutputStream(bad)){out.write(bytes("not an APK"));}
        require(!AppUpdates.verified(c,bad,"5.0.0"),"invalid APK rejected");
        bad.delete();
    }
    private void after(Context c)throws Exception{
        require("5.0.0".equals(AppUpdates.version(c)),"upgraded version");
        for(SecureStorage.Kind k:new SecureStorage.Kind[]{SecureStorage.Kind.HA,SecureStorage.Kind.TECEL,SecureStorage.Kind.SMS})
            require(sample(k).equals(SecureStorage.readText(c,k)),"preserved encrypted "+k.name());
        SharedPreferences p=SecureStorage.prefs(c);
        require("Synthetic vehicle".equals(p.getString("cloud_name","")),"vehicle alias");
        require("dark".equals(p.getString("theme_mode",""))&&p.getBoolean("custom_accent",false)&&p.getInt("custom_color",0)==0xff123456,"appearance");
        require(OnlineSettings.haSaved(p),"existing pairing survives");
        RakApiIdentity.Profile paired=RakApiProfiles.active(c);
        require(paired!=null&&paired.local.isEmpty()&&paired.external.isEmpty()&&paired.alias.equals(ALIAS)&&paired.clientId.equals(CLIENT)&&paired.serverId.equals(SERVER)&&paired.spki.equals(profile(c).spki)&&RakApiVehicle.device(paired).equals(p.getString("cloud_device","")),"identity preserved, obsolete local origin removed");
        byte[] challenge=bytes("synthetic signed upgrade proof");
        java.security.Signature verify=java.security.Signature.getInstance("SHA256withECDSA");
        verify.initVerify(SecureStorage.store().getCertificate(ALIAS).getPublicKey());verify.update(challenge);
        require(verify.verify(RakApiWire.decode(RakApiIdentity.sign(c,ALIAS,challenge),80)),"existing nonexportable key signs after upgrade");
        require(!AppUpdates.auto(c)&&!AppUpdates.download(c),"update settings");
        require(new ServiceReminders(c,"vehicle:local:").read().stream().anyMatch(i->"Synthetic service".equals(i.name)),"service reminder");
        providers(c);
        File apk=new File(AppUpdates.folder(c),"upgrade-probe.apk");
        require(apk.isFile()&&AppUpdates.signed(AppUpdates.archiveInfo(c,apk)),"new archive parser verifies pinned signer");
        require(!AppUpdates.verified(c,apk,"5.0.0"),"same version rejected");
        apk.delete();new File(c.getExternalFilesDir(null),"rak-candidate.apk").delete();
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
            result.putString("legacy_verifier",legacyVerifier);result.putString("probe","PASS");finish(0,result);
        }catch(Throwable e){result.putString("probe","FAIL "+e.getClass().getSimpleName()+": "+e.getMessage());finish(1,result);}
    }
}
