package ru.rak.ha;
import android.content.SharedPreferences;

/** SMS settings belong to the current vehicle; absent model preserves installed TEC settings. */
final class SmsProfile {
 static final String MODEL="sms_model",PASSWORD="sms_password";
 private SmsProfile(){}
 static String model(SharedPreferences p){return p.getString(MODEL,SmsProtocol.TEC);}
 static boolean password(SharedPreferences p){return p.getBoolean(PASSWORD,true);}
 static boolean configured(SharedPreferences p){
  return SmsProtocol.commands(model(p)).length>0&&p.contains("cipher")&&p.contains("iv")&&!SmsSenderName.phone(p.getString("number","")).isEmpty();
 }
 static String format(SharedPreferences p,String raw){return SmsProtocol.TEC.equals(model(p))?SmsDisplay.format(raw):raw==null?"":raw;}
 static String category(SharedPreferences p,String raw){return SmsProtocol.TEC.equals(model(p))?SmsDisplay.category(raw):"";}
}
