package ru.rak.ha;

import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;

/** Android 17 gates direct LAN sockets independently of INTERNET. No scan or location access. */
final class RakLanPermission {
    static final String PERMISSION="android.permission.ACCESS_LOCAL_NETWORK";
    static final int REQUEST=86;
    static final String WARNING="Нет разрешения на локальную сеть. Разрешите доступ в настройках подключения HA.";
    static boolean required(int sdk,int target){return sdk>=37&&target>=37;}
    static boolean required(Context c){return c!=null&&required(Build.VERSION.SDK_INT,c.getApplicationInfo().targetSdkVersion);}
    static boolean missing(Context c){return required(c)&&c.checkSelfPermission(PERMISSION)!=PackageManager.PERMISSION_GRANTED;}
    private RakLanPermission(){}
}
