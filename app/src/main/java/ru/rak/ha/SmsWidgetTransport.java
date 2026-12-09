package ru.rak.ha;
import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.security.keystore.*;
import android.telephony.SmsManager;
import android.util.Base64;
import java.security.KeyStore;
import javax.crypto.*;
import javax.crypto.spec.GCMParameterSpec;

/** Shared encrypted GSM credential; widget sends exactly once only after the existing auth flow. */
final class SmsWidgetTransport {
 private SmsWidgetTransport(){}
 static boolean send(Context c,String number,String cipher,String iv,boolean legacy,String code)throws Exception{
  if(DemoSession.enabled(c)||!LegalScreen.accepted(c)||c.checkSelfPermission(Manifest.permission.SEND_SMS)!=PackageManager.PERMISSION_GRANTED)return false;
  String pin=SecureStorage.readText(c,SecureStorage.Kind.SMS,cipher,iv);if(!pin.matches("[0-9]{4}")||number.trim().isEmpty())return false;
  Intent sent=new Intent(c,SmsWidgetResult.class).setAction("ru.rak.ha.SMS_WIDGET_SENT");PendingIntent pi=PendingIntent.getBroadcast(c,(int)(System.nanoTime()&0x7fffffff),sent,PendingIntent.FLAG_ONE_SHOT|PendingIntent.FLAG_IMMUTABLE);
  SmsManager.getDefault().sendTextMessage(number,null,pin+(legacy?"#":"*")+code,pi,null);return true;
 }
}
