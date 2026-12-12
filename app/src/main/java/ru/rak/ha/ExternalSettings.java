package ru.rak.ha;
import android.content.*;
import android.text.InputType;
import android.view.View;
import android.widget.*;
import org.json.JSONObject;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.nio.charset.StandardCharsets;

/** Authorize a chosen account, enumerate vehicles, then atomically replace only this profile's direct provider. */
final class ExternalSettings {
 static final AtomicBoolean busy=new AtomicBoolean();
 final MainActivity a;final String provider,profile;final EditText login,password,token,contact,appId,appSecret;final Button submit;
 DirectCloudApi api;String appToken="",user="",pass="";int challenges;
 static void show(MainActivity a,String provider){if(!OnlineSettings.external(provider)||!VehicleProfiles.allowed(a)||!OnlineSettings.canSwitch(a))return;new ExternalSettings(a,provider);}
 ExternalSettings(MainActivity a,String provider){
  this.a=a;this.provider=provider;profile=VehicleProfiles.token(a.prefs);
  a.base("external_settings",OnlineSettings.label(provider),"Экспериментальное подключение");a.settingsBack(()->OnlineSettings.show(a));
  a.root.addView(a.text("Неофициальный независимый клиент. Используйте только свою учётную запись и разрешённые ключи. Команды могут не выполняться; проверяйте состояние автомобиля. При успешном сохранении другое прямое подключение этого профиля будет заменено. HA и SMS не меняются.",14,MainActivity.WARN));
  login=field("Логин",false);password=field("Пароль",true);
  appId=field("Свой App ID",false);appSecret=field("Свой App Secret",true);contact=field("Контакт для API (X-ZONT-Client)",false);token=field("Собственный токен",true);
  boolean star="starline".equals(provider),zont="zont".equals(provider),pandora="pandora".equals(provider);
  appId.setVisibility(star||pandora?View.VISIBLE:View.GONE);appSecret.setVisibility(star||pandora?View.VISIBLE:View.GONE);contact.setVisibility(zont?View.VISIBLE:View.GONE);token.setVisibility(zont?View.VISIBLE:View.GONE);if(pandora){appId.setHint("Разрешённый OAuth Client ID");appSecret.setHint("Разрешённый OAuth Client Secret");}
  a.root.addView(a.text(star?"Требуются ключи своего приложения StarLine Open API. В этом выпуске подключение без App ID не поддерживается.":zont?"Укажите контакт и токен. Если токена нет, используется логин и пароль для его получения.":"Введите логин, пароль и разрешённые данные OAuth-клиента Pandora. Токен будет получен автоматически. Встроенная авторизация без данных клиента пока недоступна.",13,MainActivity.MUTED));
  submit=a.button("Проверить и выбрать автомобиль",true);a.root.addView(submit);submit.setOnClickListener(v->start());
  if(OnlineSettings.externalSaved(a.prefs)&&provider.equals(OnlineSettings.directProvider(a.prefs))){
   Button forget=a.button("Удалить подключение",false);a.root.addView(forget);forget.setOnClickListener(v->new UiDialog(a).setTitle("Удалить прямое подключение?").setNegativeButton("Отмена",null).setPositiveButton("Удалить",(d,k)->forget()).show());
  }
 }
 EditText field(String hint,boolean secret){EditText e=new EditText(a);e.setSingleLine(true);e.setHint(hint);e.setInputType(InputType.TYPE_CLASS_TEXT|(secret?InputType.TYPE_TEXT_VARIATION_PASSWORD:InputType.TYPE_TEXT_VARIATION_NORMAL));e.setSaveEnabled(false);e.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);e.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);a.styleField(e);a.root.addView(e);return e;}
 boolean current(){return VehicleProfiles.allowed(a)&&VehicleProfiles.current(a.prefs,profile)&&"external_settings".equals(a.page)&&!a.isFinishing();}
 void clear(){if(api!=null){api.close();api=null;}pass="";user="";appToken="";challenges=0;}
 void start(){if(!current()||!OnlineSettings.canSwitch(a)||!busy.compareAndSet(false,true))return;
  user=login.getText().toString().trim();pass=password.getText().toString();String own=token.getText().toString().trim(),email=contact.getText().toString().trim(),id=appId.getText().toString().trim(),secret=appSecret.getText().toString();
  password.setText("");token.setText("");appSecret.setText("");submit.setEnabled(false);
  new Thread(()->{try{
   api=new DirectCloudApi(provider,new JSONObject());
   if("starline".equals(provider)){appToken=api.starApplication(id,secret);star(null,null,null);return;}
   if("zont".equals(provider)){if(email.isEmpty())throw new IllegalArgumentException();api.credentials=own.isEmpty()?api.zontToken(user,pass,email):DirectCloudModel.obj("provider",provider,"account",user,"client_email",email,"token",own);}
   else api.credentials=api.pandoraLogin(user,pass,id,secret);
   choose();
  }catch(Exception e){failure(e);}},"external-auth").start();
 }
 void star(String sms,String sid,String captcha)throws Exception{
  DirectCloudApi.StarChallenge response=api.starLogin(appToken,user,pass,sms,sid,captcha);
  if("complete".equals(response.type)){api.credentials=api.starExchange(response.value);choose();return;}
  if(++challenges>3)throw new IllegalStateException();
  a.runOnUiThread(()->{
   busy.set(false);if(!current()){clear();return;}
   EditText code=new EditText(a);code.setSingleLine(true);code.setSaveEnabled(false);code.setHint("Код");a.styleField(code);LinearLayout form=a.vertical();
   if("captcha".equals(response.type)){Button open=a.button("Открыть CAPTCHA в браузере",false);form.addView(open);open.setOnClickListener(v->OnlineSettings.openPolicy(a,response.url));}
   form.addView(code);
   new UiDialog(a).setTitle("captcha".equals(response.type)?"StarLine · CAPTCHA":"StarLine · SMS-код").setView(form).setNegativeButton("Отмена",(d,k)->{clear();submit.setEnabled(true);}).setPositiveButton("Продолжить",(d,k)->{
    if(!current()||!busy.compareAndSet(false,true)){clear();submit.setEnabled(true);return;}String value=code.getText().toString().trim();code.setText("");
    new Thread(()->{try{star("mfa".equals(response.type)?value:null,"captcha".equals(response.type)?response.value:null,"captcha".equals(response.type)?value:null);}catch(Exception e){failure(e);}},"starline-challenge").start();
   }).show();
  });
 }
 void choose()throws Exception{
  List<DirectCloudModel.Vehicle> cars=api.read();JSONObject credentials=new JSONObject(api.credentials.toString());clear();
  a.runOnUiThread(()->{busy.set(false);submit.setEnabled(true);if(!current())return;if(cars.isEmpty()){a.notice("Автомобили не найдены");return;}
   String[] names=new String[cars.size()];for(int i=0;i<names.length;i++)names[i]=cars.get(i).name+" · "+cars.get(i).id;
   new UiDialog(a).setTitle("Выберите автомобиль").setItems(names,(d,i)->save(credentials,cars.get(i))).setNegativeButton("Отмена",null).show();
  });
 }
 void failure(Exception e){String msg=e instanceof DirectCloudApi.Failure?e.getMessage():"Не удалось авторизоваться. Проверьте данные подключения.";clear();a.runOnUiThread(()->{busy.set(false);submit.setEnabled(true);if(current())a.notice(msg);});}
 void save(JSONObject credentials,DirectCloudModel.Vehicle car){if(!current()||!OnlineSettings.canSwitch(a))return;try{
  a.cloud.pause();String old=OnlineSettings.source(a.prefs);SharedPreferences.Editor ed=a.prefs.edit();if("ha".equals(old))ed.putString("ha_device",a.prefs.getString("cloud_device",""));
  SecureStorage.write(a,ed,SecureStorage.Kind.EXTERNAL,credentials.toString().getBytes(StandardCharsets.UTF_8));
  ed.putString("direct_provider",provider).putString("online_source",provider).putString("external_device",car.id).putString("external_name",car.name).putString("cloud_device",car.id).putBoolean("onboarding_seen",true).remove("tecel_cipher").remove("tecel_iv").remove("tecel_device").remove("tecel_name");
  if(!ed.commit())throw new IllegalStateException();SecureStorage.delete(a,SecureStorage.Kind.TECEL);a.cloud.resetSource();VehicleWidgets.clear(a);a.cloud.show();a.cloud.resume();
 }catch(Exception e){a.notice(SecureStorage.error(e));a.cloud.resume();}}
 void forget(){if(!current()||!OnlineSettings.canSwitch(a))return;a.cloud.pause();SharedPreferences.Editor ed=a.prefs.edit().remove("external_cipher").remove("external_iv").remove("external_device").remove("external_name").remove("direct_provider");if(OnlineSettings.external(a.prefs))ed.putString("online_source","ha").putString("cloud_device",a.prefs.getString("ha_device",""));if(!ed.commit()){a.notice("Не удалось удалить подключение");a.cloud.resume();return;}SecureStorage.delete(a,SecureStorage.Kind.EXTERNAL);a.cloud.resetSource();VehicleWidgets.clear(a);OnlineSettings.show(a);a.cloud.resume();}
}
