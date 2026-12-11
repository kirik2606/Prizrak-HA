package ru.rak.ha;
import android.content.*;
import android.text.InputType;
import android.widget.*;
import android.util.Base64;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import org.json.JSONObject;

/** One online source; separate encrypted credentials and saved vehicle selections. */
final class OnlineSettings {
 static boolean direct(SharedPreferences p){return "tecel".equals(p.getString("online_source","ha"));}
 static boolean direct(Context c){return direct(c.getSharedPreferences("settings",0));}
 static boolean saved(SharedPreferences p){return p.contains("tecel_cipher")&&p.contains("tecel_iv");}
 static boolean haSaved(SharedPreferences p){return RakApiProfiles.configured(p);}
 static String name(SharedPreferences p){return direct(p)?"Tecel · экспериментально":"Home Assistant";}
 static JSONObject credentials(Context c)throws Exception{byte[] bytes=SecureStorage.read(c,SecureStorage.Kind.TECEL);try{return bytes.length==0?new JSONObject():new JSONObject(new String(bytes,java.nio.charset.StandardCharsets.UTF_8));}finally{java.util.Arrays.fill(bytes,(byte)0);}}
 static void store(MainActivity a,SharedPreferences.Editor ed,String login,String password)throws Exception{byte[] bytes=new JSONObject().put("login",login).put("password",password).toString().getBytes(java.nio.charset.StandardCharsets.UTF_8);SecureStorage.write(a,ed,SecureStorage.Kind.TECEL,bytes);}
 static boolean canSwitch(MainActivity a){if(a.cloud.scenarios.busy()||a.cloud.pendingAction!=null||WidgetCommand.busy(a)||WidgetCommand.appCommand.get()||WidgetRead.running.get()||a.cloud.pairing.busy.get()||a.cloud.rakCommand!=null){a.notice("Дождитесь завершения команды");return false;}return true;}
 static void select(MainActivity a,SharedPreferences.Editor ed,boolean direct,boolean changed)throws Exception{
  boolean old=direct(a.prefs);a.cloud.pause();if(old!=direct){ed.putString(old?"tecel_device":"ha_device",a.prefs.getString("cloud_device",""));ed.putString("cloud_device",changed?"":a.prefs.getString(direct?"tecel_device":"ha_device",""));}else if(changed)ed.remove("cloud_device");
  ed.putString("online_source",direct?"tecel":"ha").putBoolean("onboarding_seen",true);if(!ed.commit())throw new Exception();SecureStorage.cleanup(a);if(changed)DashboardSnapshot.clearSource(a,direct);a.cloud.resetSource();VehicleWidgets.clear(a);if(a.resumed)a.cloud.resume();a.cloud.show();
 }
 static final String TECEL_TERMS="https://tecel.ru/terms.html",TECEL_PRIVACY="https://tecel.ru/privacy.html";
 static void openPolicy(MainActivity a,String url){try{a.startActivity(new Intent(Intent.ACTION_VIEW,android.net.Uri.parse(url)));}catch(Exception e){a.notice(url);}}
 static void confirmTecel(MainActivity a,Runnable next){
  if(!a.resumed||a.gate==null||a.gate.locked||!LegalScreen.accepted(a.prefs))return;
  LinearLayout links=a.vertical();Button terms=a.button("Условия сервиса Tecel",false);links.addView(terms);terms.setOnClickListener(v->openPolicy(a,TECEL_TERMS));Button privacy=a.button("Политика конфиденциальности Tecel",false);LinearLayout.LayoutParams linkGap=new LinearLayout.LayoutParams(-1,-2);linkGap.topMargin=a.dp(DesignTokens.GAP);links.addView(privacy,linkGap);privacy.setOnClickListener(v->openPolicy(a,TECEL_PRIVACY));
  boolean source=direct(a.prefs);
  new UiDialog(a).setTitle("Прямое подключение Tecel").setMessage("Это экспериментальный независимый клиент, использующий неофициальный протокол. Поставщик не подтверждал разрешение на использование этого API сторонним приложением. Используйте только свою учётную запись и разрешённый доступ, в личных некоммерческих целях. Соблюдайте условия сервиса. Доступ может быть ограничен или прекращён; не обходите ограничения. Возможны конфликты с другими клиентами. Home Assistant остаётся рекомендуемым режимом. Продолжить?").setView(links).setNegativeButton("Отмена",null).setPositiveButton("Продолжить",(dialog,k)->{if(a.resumed&&!a.gate.locked&&LegalScreen.accepted(a.prefs)&&direct(a.prefs)==source&&canSwitch(a))next.run();}).show();
 }
 static void chooseSetup(MainActivity a,boolean direct){if(direct!=direct(a.prefs)){switchSource(a,direct);return;}if(direct)confirmTecel(a,()->tecel(a));else a.cloud.settings();}
 static void switchSource(MainActivity a,boolean direct){if(direct){if(!direct(a.prefs)&&canSwitch(a))confirmTecel(a,()->switchSourceNow(a,true));}else switchSourceNow(a,false);}
 private static void switchSourceNow(MainActivity a,boolean direct){
  if(direct==direct(a.prefs)||!canSwitch(a))return;
  try{
   boolean old=direct(a.prefs);a.cloud.pause();
   SharedPreferences.Editor ed=a.prefs.edit().putString(old?"tecel_device":"ha_device",a.prefs.getString("cloud_device","")).putString("cloud_device",a.prefs.getString(direct?"tecel_device":"ha_device","")).putString("online_source",direct?"tecel":"ha");
   if(!ed.commit())throw new Exception();a.cloud.resetSource();VehicleWidgets.clear(a);
   if(a.haConfigured()){if(a.resumed)a.cloud.resume();show(a);}else if(direct)tecel(a);else a.cloud.settings();
  }catch(Exception e){a.notice("Не удалось сменить источник");}
 }
 static void show(MainActivity a){a.base("online_settings","Онлайн-подключение",VehicleProfiles.label(a.prefs,VehicleProfiles.active(a.prefs)));a.settingsBack(()->a.settings());
  a.settingsEntry("Выбрать автомобиль","Сохранённые профили",R.drawable.ic_nav_car,()->VehicleProfiles.choose(a));
  boolean direct=direct(a.prefs);int from=a.root.getChildCount();a.root.addView(a.text("Активный источник: "+name(a.prefs),15,MainActivity.TEXT));
  Button change=a.button(direct?"Переключить на Home Assistant":"Переключить на Tecel",false);a.root.addView(change);change.setOnClickListener(v->{if(!direct){switchSource(a,true);return;}new UiDialog(a).setTitle("Переключить на Home Assistant?").setMessage("Текущее онлайн-подключение будет остановлено. Сохранённые настройки останутся на устройстве.").setNegativeButton("Отмена",null).setPositiveButton("Переключить",(d,k)->switchSource(a,false)).show();});
  a.root.addView(a.text("Для этого автомобиля работает один источник. Для другой машины добавьте отдельный профиль. SMS — резервный способ текущего профиля.",13,MainActivity.MUTED));a.wrapCard(from,"Режим работы",R.drawable.ic_signal);
  if(direct)a.settingsEntry("Настройки Tecel",saved(a.prefs)?"Логин · пароль · автомобиль":"Подключение не настроено",R.drawable.ic_signal,()->tecel(a));
  else a.settingsEntry("Настройки Home Assistant",haSaved(a.prefs)?"Сопряжение · локальный и внешний адрес":"Подключение не настроено",R.drawable.ic_signal,()->a.cloud.settings());
  from=a.root.getChildCount();a.root.addView(a.text("HA поддерживает сессию на сервере. Tecel подключается с телефона напрямую по неофициальному протоколу. В прямом режиме виджеты подключаются к Tecel для чтения и подтверждённых команд без открытия главного экрана.",13,MainActivity.MUTED));a.wrapCard(from,"О подключениях",R.drawable.ic_guard_status);
 }
 static void tecel(MainActivity a){if(!direct(a.prefs)){show(a);return;}a.base("tecel_settings","Tecel","Экспериментальное подключение");a.settingsBack(()->show(a));
  int warning=a.root.getChildCount();a.root.addView(a.text("Неофициальный протокол · личное некоммерческое использование. Разрешение поставщика на сторонний API не подтверждено. Соблюдайте условия сервиса.",14,MainActivity.WARN));Button terms=a.button("Условия Tecel",false);a.root.addView(terms);terms.setOnClickListener(v->openPolicy(a,TECEL_TERMS));Button privacy=a.button("Конфиденциальность Tecel",false);a.root.addView(privacy);privacy.setOnClickListener(v->openPolicy(a,TECEL_PRIVACY));a.wrapCard(warning,"Важно",R.drawable.ic_guard_status);
  int from=a.root.getChildCount();EditText login=new EditText(a);login.setSingleLine(true);login.setSaveEnabled(false);login.setImportantForAutofill(android.view.View.IMPORTANT_FOR_AUTOFILL_NO);login.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);login.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);login.setHint("Логин аккаунта Призрак");a.styleField(login);a.root.addView(login);
  SecretField passwordEntry=SecretField.themed(a,saved(a.prefs)?"Пароль сохранён · пустое поле — не менять":"Пароль аккаунта Призрак",false);EditText password=passwordEntry.input;a.root.addView(passwordEntry);try{login.setText(credentials(a).optString("login",""));}catch(Exception ignored){}
  a.root.addView(a.text("Данные шифруются на телефоне. Подключение только к monitoring.tecel.ru по HTTPS/WSS. Неофициальный API может измениться; параллельные сессии официального приложения или HA могут конфликтовать.",13,MainActivity.MUTED));a.wrapCard(from,"Авторизация",R.drawable.ic_signal);
  from=a.root.getChildCount();EditText alias=new EditText(a);alias.setSingleLine(true);alias.setHint("Название автомобиля (необязательно)");alias.setText(a.prefs.getString("tecel_name",""));a.styleField(alias);a.root.addView(alias);a.wrapCard(from,"Автомобиль",R.drawable.ic_nav_car);
  if(saved(a.prefs)){from=a.root.getChildCount();Button forget=a.button("Удалить подключение",false);a.root.addView(forget);forget.setOnClickListener(v->new UiDialog(a).setTitle("Удалить данные Tecel?").setNegativeButton("Отмена",null).setPositiveButton("Удалить",(d,k)->{if(!canSwitch(a))return;boolean selected=direct(a.prefs);if(selected)a.cloud.pause();SharedPreferences.Editor e=a.prefs.edit().remove("tecel_cipher").remove("tecel_iv").remove("tecel_device").remove("tecel_name");if(selected)e.remove("cloud_device");if(!e.commit()){a.notice("Не удалось удалить подключение");return;}SecureStorage.delete(a,SecureStorage.Kind.TECEL);DashboardSnapshot.clearSource(a,true);a.cloud.tecelAuth.clear();if(selected){a.cloud.resetSource();VehicleWidgets.clear(a);}tecel(a);}).show());a.wrapCard(from,"Управление подключением",R.drawable.ic_nav_settings);}
  from=a.root.getChildCount();Button save=a.button("Сохранить и подключиться",true);a.root.addView(save);save.setOnClickListener(v->{if(!canSwitch(a))return;try{JSONObject old=credentials(a);String l=login.getText().toString().trim(),pw=password.getText().toString();if(l.isEmpty()){login.setError("Введите логин");return;}boolean changed=!l.equals(old.optString("login",""))||!pw.isEmpty();if(pw.isEmpty()&&l.equals(old.optString("login","")))pw=old.optString("password","");if(pw.isEmpty()){password.setError("Введите пароль");return;}SharedPreferences.Editor e=a.prefs.edit().putString("tecel_name",alias.getText().toString().trim());if(changed||!saved(a.prefs))store(a,e,l,pw);password.setText("");select(a,e,true,changed);}catch(Exception ex){a.notice(SecureStorage.needsAuth(ex)?SecureStorage.error(ex):"Не удалось сохранить подключение Tecel");}});a.wrapCard(from,"Сохранение",R.drawable.ic_guard_status);
 }
}
