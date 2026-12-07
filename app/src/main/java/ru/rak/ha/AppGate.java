package ru.rak.ha;
import android.app.*;
import android.content.*;
import android.graphics.Typeface;
import android.os.*;
import android.security.keystore.*;
import android.text.InputType;
import android.text.InputFilter;
import android.util.Base64;
import android.view.*;
import android.widget.*;
import java.security.*;
import javax.crypto.*;

/** Application PIN, separate from the alarm GSM code; system biometric prompt with PIN fallback. */
final class AppGate {
 static final String KEY="rak_app_lock_hmac_v1";
 final MainActivity a;final SharedPreferences p;boolean locked,offered;CancellationSignal bio;
 EditText field;TextView error;View lockView;
 AppGate(MainActivity a){this.a=a;p=a.prefs;locked=enabled();}
 boolean enabled(){return p.contains("app_pin_mac");}
 boolean biometricEnabled(){return enabled()&&p.getBoolean("app_biometric",false);}
 boolean availableBiometric(){return strongBiometric(a);}
 static boolean strongBiometric(Context a){try{android.hardware.biometrics.BiometricManager manager=a.getSystemService(android.hardware.biometrics.BiometricManager.class);if(manager==null)return false;if(Build.VERSION.SDK_INT>=30)return manager.canAuthenticate(android.hardware.biometrics.BiometricManager.Authenticators.BIOMETRIC_STRONG)==android.hardware.biometrics.BiometricManager.BIOMETRIC_SUCCESS;return false;}catch(Exception e){return false;}}
 static SecretKey secret(boolean create)throws Exception{KeyStore ks=KeyStore.getInstance("AndroidKeyStore");ks.load(null);java.security.Key key=ks.getKey(KEY,null);if(key instanceof SecretKey)return(SecretKey)key;if(!create)throw new GeneralSecurityException();KeyGenerator generator=KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_HMAC_SHA256,"AndroidKeyStore");generator.init(new KeyGenParameterSpec.Builder(KEY,KeyProperties.PURPOSE_SIGN|KeyProperties.PURPOSE_VERIFY).setDigests(KeyProperties.DIGEST_SHA256).build());return generator.generateKey();}
 static byte[] digest(String pin,byte[] salt,boolean create)throws Exception{Mac mac=Mac.getInstance("HmacSHA256");mac.init(secret(create));mac.update(salt);return mac.doFinal(pin.getBytes(java.nio.charset.StandardCharsets.UTF_8));}
 boolean validPin(String pin){return PinPolicy.valid(pin);}
 long waitSeconds(){return Math.max(0,(p.getLong("app_pin_wait",0)-System.currentTimeMillis()+999)/1000);}
 boolean verify(String pin){return verifyPin(p,pin);}
 static synchronized boolean verifyPin(SharedPreferences p,String pin){if(!PinPolicy.valid(pin)||p.getLong("app_pin_wait",0)>System.currentTimeMillis())return false;boolean ok=false;try{ok=MessageDigest.isEqual(Base64.decode(p.getString("app_pin_mac",""),Base64.NO_WRAP),digest(pin,Base64.decode(p.getString("app_pin_salt",""),Base64.NO_WRAP),false));}catch(Exception ignored){}
  if(ok){resetPinFailures(p);return true;}int count=PinPolicy.nextFailure(p.getInt("app_pin_fail",0));SharedPreferences.Editor ed=p.edit().putInt("app_pin_fail",count);if(count%5==0)ed.putLong("app_pin_wait",System.currentTimeMillis()+PinPolicy.delayMs(count));ed.commit();return false;}
 void resetFailures(){resetPinFailures(p);}
 static synchronized void resetPinFailures(SharedPreferences p){p.edit().remove("app_pin_fail").remove("app_pin_wait").commit();}
 void save(String pin)throws Exception{byte[] salt=new byte[16];new SecureRandom().nextBytes(salt);if(!p.edit().putString("app_pin_salt",Base64.encodeToString(salt,Base64.NO_WRAP)).putString("app_pin_mac",Base64.encodeToString(digest(pin,salt,true),Base64.NO_WRAP)).remove("app_pin_fail").remove("app_pin_wait").commit())throw new GeneralSecurityException();}
 SecretField pinField(String hint){SecretField entry=SecretField.themed(a,hint,true);entry.input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(6)});return entry;}
 void addPin(LinearLayout fields,String label,SecretField entry){TextView caption=a.text(label,14,MainActivity.TEXT);LinearLayout.LayoutParams title=new LinearLayout.LayoutParams(-1,-2);title.topMargin=a.dp(12);fields.addView(caption,title);LinearLayout.LayoutParams input=new LinearLayout.LayoutParams(-1,-2);input.topMargin=a.dp(6);fields.addView(entry,input);}
 void show(){if(!locked)return;a.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);if(lockView!=null&&lockView.isAttachedToWindow())return;a.cloud.detach();a.dashboardPanes=null;a.contentHost=null;a.contentScroll=null;a.bannerHost=null;a.root=null;a.page="locked";a.status=null;a.inbox=null;
  ScrollView scroll=new ScrollView(a);scroll.setFillViewport(true);scroll.setBackgroundColor(MainActivity.BG);LinearLayout outer=a.vertical();outer.setGravity(Gravity.CENTER);outer.setPadding(a.dp(24),a.dp(24),a.dp(24),a.dp(24));scroll.addView(outer,new ScrollView.LayoutParams(-1,-1));
  LinearLayout card=a.vertical();card.setGravity(Gravity.CENTER_HORIZONTAL);card.setPadding(a.dp(22),a.dp(22),a.dp(22),a.dp(22));card.setBackground(a.panel(MainActivity.PANEL,24));outer.addView(card,new LinearLayout.LayoutParams(Math.min(a.dp(360),Math.max(a.dp(180),a.getResources().getDisplayMetrics().widthPixels-a.dp(48))),-2));
  ImageView shield=new ImageView(a);shield.setImageResource(R.drawable.ic_guard_status);shield.setColorFilter(MainActivity.ACCENT);card.addView(shield,new LinearLayout.LayoutParams(a.dp(58),a.dp(58)));TextView title=a.text(a.getString(R.string.app_name),25,MainActivity.TEXT);title.setTypeface(null,Typeface.BOLD);card.addView(title);card.addView(a.text(a.getString(R.string.brand_expansion),15,MainActivity.MUTED));card.addView(a.text(a.getString(R.string.brand_ha),13,MainActivity.MUTED));card.addView(a.text("Введите PIN приложения",14,MainActivity.MUTED));SecretField entry=pinField("4 или 6 цифр");field=entry.input;LinearLayout.LayoutParams pinParams=new LinearLayout.LayoutParams(-1,-2);pinParams.topMargin=a.dp(12);card.addView(entry,pinParams);error=a.text("",13,MainActivity.WARN);error.setGravity(Gravity.CENTER);card.addView(error);Button unlock=a.button("Разблокировать",true);card.addView(unlock,new LinearLayout.LayoutParams(-1,-2));unlock.setOnClickListener(v->tryPin());field.setOnEditorActionListener((v,id,event)->{tryPin();return true;});
  if(biometricEnabled()){Button b=a.button("Отпечаток / лицо",false);card.addView(b,new LinearLayout.LayoutParams(-1,-2));b.setOnClickListener(v->authenticate());}outer.setFocusableInTouchMode(true);outer.requestFocus();lockView=scroll;a.setContentView(scroll);
 }
 void tryPin(){if(!locked||field==null)return;String pin=field.getText().toString();if(waitSeconds()>0){error.setText("Повторите через "+waitSeconds()+" сек.");return;}if(!validPin(pin)){error.setText("Введите PIN из 4 или 6 цифр");return;}field.setText("");if(verify(pin))unlock();else error.setText(waitSeconds()>0?"Слишком много попыток. Повторите через "+waitSeconds()+" сек.":"Неверный PIN");}
 void offerBiometric(){if(locked&&!offered&&biometricEnabled()){offered=true;if(availableBiometric())authenticate();}}
 void cancelBiometric(){CancellationSignal old=bio;bio=null;if(old!=null)old.cancel();offered=false;}
 void authenticate(){if(!locked||!biometricEnabled()||bio!=null)return;if(!availableBiometric()){if(error!=null)error.setText("Биометрия недоступна. Введите PIN.");return;}
  if(Build.VERSION.SDK_INT>=28){try{CancellationSignal signal=new CancellationSignal();bio=signal;android.hardware.biometrics.BiometricPrompt.Builder builder=new android.hardware.biometrics.BiometricPrompt.Builder(a).setTitle("Разблокировать RAK HA").setSubtitle("Используйте биометрию устройства").setNegativeButton("Ввести PIN",a::runOnUiThread,(d,k)->{if(bio==signal)bio=null;});if(Build.VERSION.SDK_INT>=30)builder.setAllowedAuthenticators(android.hardware.biometrics.BiometricManager.Authenticators.BIOMETRIC_STRONG);
   builder.build().authenticate(signal,a::runOnUiThread,new android.hardware.biometrics.BiometricPrompt.AuthenticationCallback(){@Override public void onAuthenticationSucceeded(android.hardware.biometrics.BiometricPrompt.AuthenticationResult result){if(bio!=signal||!locked||!a.resumed)return;bio=null;resetFailures();unlock();}@Override public void onAuthenticationError(int code,CharSequence msg){if(bio!=signal)return;bio=null;if(error!=null)error.setText("Используйте PIN приложения");}});
  }catch(Exception e){bio=null;if(error!=null)error.setText("Биометрия недоступна. Введите PIN.");}}
 }
 void unlock(){if(!locked||!a.resumed)return;cancelBiometric();locked=false;lockView=null;if(field!=null)field.setText("");field=null;error=null;View focus=a.getCurrentFocus();if(focus!=null)((android.view.inputmethod.InputMethodManager)a.getSystemService(Context.INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(focus.getWindowToken(),0);a.afterUnlock();}
 void settings(){if(locked)return;a.base("security","Защита приложения","PIN и системная биометрия");a.settingsBack(()->a.settings());int from=a.root.getChildCount();a.root.addView(a.text("PIN приложения не связан с GSM-кодом. Защита действует при повторном открытии после ухода в фон.",14,MainActivity.MUTED));
  Button set=a.button(enabled()?"Изменить PIN":"Установить PIN",true);a.root.addView(set);set.setOnClickListener(v->editPin(false));
  a.wrapCard(from,"PIN приложения",R.drawable.ic_lock);if(enabled()){from=a.root.getChildCount();Switch toggle=new StyledToggle(a);toggle.setText("Отпечаток пальца / лицо");toggle.setChecked(biometricEnabled());a.root.addView(toggle);toggle.setOnCheckedChangeListener((v,on)->{if(on&&!availableBiometric()){toggle.setChecked(false);a.notice("Настройте поддерживаемую биометрию в Android");return;}p.edit().putBoolean("app_biometric",on).apply();});a.root.addView(a.text("Используется только биометрия класса 3 (надёжная). На Android 10 и при отсутствии поддерживаемой биометрии используйте PIN.",13,MainActivity.MUTED));a.wrapCard(from,"Биометрия",R.drawable.ic_guard_status);from=a.root.getChildCount();Button off=a.button("Отключить защиту",false);a.root.addView(off);off.setOnClickListener(v->editPin(true));a.wrapCard(from,"Управление защитой",R.drawable.ic_nav_settings);}
  from=a.root.getChildCount();a.root.addView(a.text("Статус виджета доступен без PIN. Каждая команда виджета требует повторного PIN или системной биометрии, если защита включена.",13,MainActivity.WARN));a.wrapCard(from,"Безопасность виджетов",R.drawable.ic_nav_car);
 }
 void editPin(boolean remove){
  LinearLayout fields=a.vertical();boolean changing=enabled();
  SecretField current=changing?pinField("4 или 6 цифр"):null,next=remove?null:pinField("4 или 6 цифр"),repeat=remove?null:pinField("4 или 6 цифр");
  fields.addView(a.text(remove?"Подтвердите текущий PIN.": "PIN приложения: 4 или 6 цифр. Рекомендуется 6.",14,MainActivity.MUTED));
  if(current!=null)addPin(fields,"Текущий PIN",current);
  if(!remove){addPin(fields,"Новый PIN",next);addPin(fields,"Повторите новый PIN",repeat);}
  TextView validation=a.text("",13,MainActivity.WARN);validation.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);LinearLayout.LayoutParams errorParams=new LinearLayout.LayoutParams(-1,-2);errorParams.topMargin=a.dp(8);fields.addView(validation,errorParams);
  android.text.TextWatcher watcher=new android.text.TextWatcher(){public void beforeTextChanged(CharSequence s,int start,int count,int after){}public void onTextChanged(CharSequence s,int start,int before,int count){validation.setText("");}public void afterTextChanged(android.text.Editable e){}};
  for(SecretField entry:new SecretField[]{current,next,repeat})if(entry!=null)entry.input.addTextChangedListener(watcher);
  new UiDialog(a).setTitle(remove?"Отключить защиту?":changing?"Изменить PIN":"Установить PIN").setView(fields).setNegativeButton("Отмена",null)
   .setPositiveValidator(()->{
    if(locked||!a.resumed||changing!=enabled())return false;
    if(current!=null&&!validPin(current.input.getText().toString())){validation.setText("Введите текущий PIN из 4 или 6 цифр.");current.input.requestFocus();return false;}
    String value=remove?"":next.input.getText().toString();
    if(!remove&&!validPin(value)){validation.setText("Новый PIN должен состоять из 4 или 6 цифр.");next.input.requestFocus();return false;}
    if(!remove&&!value.equals(repeat.input.getText().toString())){validation.setText("PIN-коды не совпадают.");repeat.input.requestFocus();return false;}
    if(current!=null&&waitSeconds()>0){validation.setText("Повторите через "+waitSeconds()+" сек.");return false;}
    if(current!=null&&!verify(current.input.getText().toString())){current.input.setText("");current.reveal(false);validation.setText(waitSeconds()>0?"Слишком много попыток. Повторите через "+waitSeconds()+" сек.":"Неверный текущий PIN.");current.input.requestFocus();return false;}
    try{if(remove){if(!p.edit().remove("app_pin_mac").remove("app_pin_salt").remove("app_biometric").remove("app_pin_wait").remove("app_pin_fail").commit())throw new GeneralSecurityException();}else save(value);
     for(SecretField entry:new SecretField[]{current,next,repeat})if(entry!=null){entry.reveal(false);entry.input.setText("");}return true;
    }catch(Exception e){validation.setText("Не удалось сохранить защиту. Попробуйте ещё раз.");return false;}
   }).setPositiveButton(remove?"Отключить":"Сохранить",(d,k)->settings()).show();
 }
}
