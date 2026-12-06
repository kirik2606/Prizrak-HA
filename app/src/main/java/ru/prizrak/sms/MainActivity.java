package ru.prizrak.sms;
import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.database.*;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.RippleDrawable;
import android.os.*;
import android.provider.Telephony;
import android.security.keystore.*;
import android.telephony.SmsManager;
import android.text.InputType;
import android.view.*;
import android.widget.*;
import java.security.KeyStore;
import java.text.SimpleDateFormat;
import java.util.*;
import javax.crypto.*;
import javax.crypto.spec.GCMParameterSpec;
import android.util.Base64;

public class MainActivity extends Activity {
 static int BG=0xff101923,PANEL=0xff1d2b38,TEXT=0xffedf4f9,MUTED=0xffa8bac9,ACCENT=0xff67d9b6,BORDER=0xff304453,GOOD=0xff67d9b6,WARN=0xffffc477;
 static boolean LIGHT=false;
 static final int[] DARK_ACCENTS={0xff67d9b6,0xff85baff,0xffc7a6ff,0xffffbd80,0xfff49cb8};
 static final int[] LIGHT_ACCENTS={0xff08785f,0xff1859b4,0xff7141b1,0xffa64d10,0xffa92b61};
 static final String[] PALETTE_NAMES={"Мятный","Синий","Фиолетовый","Янтарный","Розовый"};
 void applyPalette(){
  String mode=prefs.getString("theme_mode","system");
  LIGHT="light".equals(mode)||("system".equals(mode)&&(getResources().getConfiguration().uiMode&android.content.res.Configuration.UI_MODE_NIGHT_MASK)!=android.content.res.Configuration.UI_MODE_NIGHT_YES);
  setTheme(LIGHT?android.R.style.Theme_Material_Light_NoActionBar:android.R.style.Theme_Material_NoActionBar);
  BG=LIGHT?0xfff1f4f7:0xff101923;PANEL=LIGHT?0xffffffff:0xff1d2b38;TEXT=LIGHT?0xff172732:0xffedf4f9;MUTED=LIGHT?0xff546471:0xffa8bac9;BORDER=LIGHT?0xffd5dfe6:0xff304453;GOOD=LIGHT?0xff08785f:0xff67d9b6;WARN=LIGHT?0xffa64d10:0xffffc477;
  int i=Math.max(0,Math.min(PALETTE_NAMES.length-1,prefs.getInt("accent_index",0)));ACCENT=(LIGHT?LIGHT_ACCENTS:DARK_ACCENTS)[i];
 }
 int ripple(){return (ACCENT&0x00ffffff)|0x33000000;}
 GradientDrawable panel(int color,int radius){GradientDrawable bg=new GradientDrawable();bg.setColor(color);bg.setCornerRadius(dp(radius));return bg;}
 void wrapCard(int from,String title,int icon){
  LinearLayout card=vertical();card.setPadding(dp(16),dp(13),dp(16),dp(13));GradientDrawable bg=panel(PANEL,18);bg.setStroke(dp(1),BORDER);card.setBackground(bg);
  LinearLayout header=new LinearLayout(this);header.setGravity(Gravity.CENTER_VERTICAL);ImageView im=new ImageView(this);im.setImageResource(icon);im.setColorFilter(ACCENT);header.addView(im,new LinearLayout.LayoutParams(dp(25),dp(25)));TextView label=text(title,17,TEXT);label.setTypeface(null,Typeface.BOLD);label.setPadding(dp(10),0,0,0);header.addView(label);card.addView(header);
  while(root.getChildCount()>from){View v=root.getChildAt(from);root.removeViewAt(from);card.addView(v);}
  LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.setMargins(0,dp(6),0,dp(6));root.addView(card,lp);
 }
 void styleField(EditText e){e.setTextColor(TEXT);e.setHintTextColor(MUTED);e.setBackgroundTintList(ColorStateList.valueOf(ACCENT));}
 void reopenSettings(){recreate();}
 @Override protected void onSaveInstanceState(Bundle out){super.onSaveInstanceState(out);out.putString("page",page);}
 void appearance(){
  int from=root.getChildCount();String[] modes={"system","light","dark"},labels={"Системная","Светлая","Тёмная"};
  LinearLayout row=new LinearLayout(this);root.addView(row);String mode=prefs.getString("theme_mode","system");
  for(int i=0;i<modes.length;i++){final String chosen=modes[i];Button b=button(labels[i],mode.equals(chosen));b.setTextSize(12);row.addView(b,new LinearLayout.LayoutParams(0,-2,1));b.setOnClickListener(v->{prefs.edit().putString("theme_mode",chosen).apply();reopenSettings();});}
  root.addView(text("Акцентный цвет",14,MUTED));LinearLayout colors=new LinearLayout(this);root.addView(colors);int sel=prefs.getInt("accent_index",0);
  for(int i=0;i<PALETTE_NAMES.length;i++){final int k=i;Button b=new Button(this);b.setText(sel==i?"✓":"");b.setTextColor(LIGHT?0xffffffff:0xff101923);b.setContentDescription(PALETTE_NAMES[i]);b.setBackground(panel((LIGHT?LIGHT_ACCENTS:DARK_ACCENTS)[i],24));LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,dp(42),1);lp.setMargins(dp(4),dp(5),dp(4),dp(5));colors.addView(b,lp);b.setOnClickListener(v->{prefs.edit().putInt("accent_index",k).apply();reopenSettings();});}
  root.addView(text(PALETTE_NAMES[Math.max(0,Math.min(4,sel))],12,MUTED));wrapCard(from,"Оформление",R.drawable.ic_nav_settings);
 }

 static final String SENT="ru.prizrak.sms.SENT",KEY="prizrak_gsm_v1";
 SharedPreferences prefs; LinearLayout root,inbox; TextView status; String page="",pendingCode,pendingLabel; boolean observing;
 BroadcastReceiver receiver;
 CloudScreen cloud;
 final ContentObserver observer=new ContentObserver(new Handler(Looper.getMainLooper())) {
  @Override public void onChange(boolean self){if("inbox".equals(page))loadInbox();}
 };
 static final String[][] COMMANDS={
 {"Поставить на охрану","822#","0"},{"Снять с охраны","823#","1"},{"Запустить двигатель","835#","1"},{"Остановить двигатель","836#","0"},{"Запуск с прогревом","834#","1"},{"Включить отопитель","832#","1"},{"Выключить отопитель","833#","0"},{"Открыть багажник","828#On","1"},{"Поиск автомобиля","827#On","0"},{"Остановить поиск","827#Off","0"},{"Включить тревогу","824#On","1"},{"Выключить тревогу","824#Off","0"},{"Включить блокировку","825#On","1"},{"Выключить блокировку","825#Off","1"},{"Включить сервисный режим","829#On","1"},{"Выключить сервисный режим","829#Off","1"},{"Баланс SIM-карты","842#","0"}};
 @Override public void onCreate(Bundle b){
  prefs=getSharedPreferences("settings",MODE_PRIVATE);applyPalette();super.onCreate(b);
  getWindow().setStatusBarColor(BG);getWindow().setNavigationBarColor(BG);getWindow().getDecorView().setSystemUiVisibility(LIGHT?(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|(Build.VERSION.SDK_INT>=26?View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR:0)):0);getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
  receiver=new BroadcastReceiver(){@Override public void onReceive(Context c,Intent i){notice(getResultCode()==RESULT_OK?"SMS отправлена. Ответ смотрите во входящих.":"Ошибка отправки SMS: "+getResultCode());}};
  if(Build.VERSION.SDK_INT>=33)registerReceiver(receiver,new IntentFilter(SENT),Context.RECEIVER_NOT_EXPORTED);else registerReceiver(receiver,new IntentFilter(SENT));
  cloud=new CloudScreen(this);String restore=b==null?"":b.getString("page","");if("settings".equals(restore))settings();else if("cloud_settings".equals(restore))cloud.settings();else if("controls".equals(restore))controls();else if("inbox".equals(restore))showInbox();else cloud.show();
 }
 @Override protected void onResume(){super.onResume();if(cloud!=null)cloud.resume();observe();if("inbox".equals(page))loadInbox();}
 @Override protected void onPause(){super.onPause();if(cloud!=null)cloud.pause();if(observing){getContentResolver().unregisterContentObserver(observer);observing=false;}}
 @Override protected void onDestroy(){super.onDestroy();if(cloud!=null)cloud.close();if(receiver!=null)unregisterReceiver(receiver);}
 @Override protected void onActivityResult(int request,int result,Intent data){super.onActivityResult(request,result,data);if(cloud!=null)cloud.photoResult(request,result,data);}
 void observe(){if(!observing&&granted(Manifest.permission.READ_SMS))try{getContentResolver().registerContentObserver(Telephony.Sms.CONTENT_URI,true,observer);observing=true;}catch(SecurityException ignored){}}
 boolean granted(String p){return checkSelfPermission(p)==PackageManager.PERMISSION_GRANTED;}
 int dp(float x){return (int)(getResources().getDisplayMetrics().density*x+.5f);}
 LinearLayout vertical(){LinearLayout l=new LinearLayout(this);l.setOrientation(1);return l;}
 TextView text(String s,int size,int color){TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(color);t.setPadding(0,dp(5),0,dp(5));return t;}
 Button button(String s,boolean a){Button b=new Button(this);b.setText(s);b.setAllCaps(false);b.setTextSize(15);b.setTextColor(a?(LIGHT?0xffffffff:0xff101923):TEXT);b.setBackgroundTintList(ColorStateList.valueOf(a?ACCENT:PANEL));b.setMinHeight(dp(52));return b;}
 void base(String id,String title,String sub){
  if(cloud!=null)cloud.detach();page=id;status=null;inbox=null;LinearLayout shell=vertical();shell.setBackgroundColor(BG);shell.setPadding(dp(16),dp(12),dp(16),dp(8));
  TextView brand=text("ПРИЗРАК / CLOUD",14,ACCENT);brand.setTypeface(null,Typeface.BOLD);shell.addView(brand);
  TextView h=text(title,28,TEXT);h.setTypeface(null,Typeface.BOLD);shell.addView(h);shell.addView(text(sub,14,MUTED));
  ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);root=vertical();root.setPadding(0,dp(8),0,dp(8));scroll.addView(root);shell.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
  LinearLayout nav=new LinearLayout(this);String[] names={"Автомобиль","SMS-команды","Входящие SMS","Настройки"},ids={"cloud","controls","inbox","settings"};int[] icons={R.drawable.ic_nav_car,R.drawable.ic_nav_sms,R.drawable.ic_nav_inbox,R.drawable.ic_nav_settings};
  View line=new View(this);line.setBackgroundColor(BORDER);shell.addView(line,new LinearLayout.LayoutParams(-1,dp(1)));
  for(int j=0;j<4;j++){final int k=j;boolean active=id.equals(ids[j])||(j==3&&id.equals("cloud_settings"));ImageButton b=new ImageButton(this);b.setImageResource(icons[j]);b.setColorFilter(active?ACCENT:MUTED);b.setScaleType(ImageView.ScaleType.CENTER_INSIDE);b.setPadding(dp(13),dp(13),dp(13),dp(13));b.setContentDescription(names[j]);if(Build.VERSION.SDK_INT>=26)b.setTooltipText(names[j]);b.setSelected(active);
   GradientDrawable bg=new GradientDrawable();bg.setColor(active?PANEL:BG);bg.setCornerRadius(dp(14));b.setBackground(new RippleDrawable(ColorStateList.valueOf(ripple()),bg,null));LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,dp(58),1);lp.setMargins(dp(4),dp(6),dp(4),dp(2));nav.addView(b,lp);b.setOnClickListener(v->{if(k==0)cloud.show();else if(k==1)controls();else if(k==2)showInbox();else settings();});}
  shell.addView(nav);setContentView(shell);
 }
 void section(String s){TextView t=text(s,17,ACCENT);t.setTypeface(null,Typeface.BOLD);root.addView(t);}
 static final int[] ICONS={R.drawable.ic_lock,R.drawable.ic_unlock,R.drawable.ic_engine,R.drawable.ic_stop,R.drawable.ic_heat,R.drawable.ic_heat,R.drawable.ic_snow,R.drawable.ic_trunk,R.drawable.ic_search,R.drawable.ic_search_off,R.drawable.ic_alarm,R.drawable.ic_alarm_off,R.drawable.ic_shield_lock,R.drawable.ic_shield_unlock,R.drawable.ic_tool,R.drawable.ic_tool_off,R.drawable.ic_wallet};
 static final String[] TILE_LABELS={"На охрану","Снять с охраны","Автозапуск / продлить","Остановить автозапуск","Запуск с прогревом","Включить отопитель","Выключить отопитель","Открыть багажник","Поиск автомобиля","Остановить поиск","Включить тревогу","Выключить тревогу","Включить блокировку","Выключить блокировку","Сервисный режим: вкл.","Сервисный режим: выкл.","Баланс SIM"};
 Button tile(int index){
  Button b=new Button(this);b.setAllCaps(false);b.setText(TILE_LABELS[index]);b.setContentDescription(COMMANDS[index][0]);b.setTextSize(14);b.setTextColor(TEXT);b.setGravity(Gravity.CENTER);b.setPadding(dp(8),dp(15),dp(8),dp(12));b.setMinHeight(dp(104));b.setMinimumHeight(dp(104));b.setStateListAnimator(null);
  GradientDrawable bg=new GradientDrawable();bg.setColor(PANEL);bg.setCornerRadius(dp(16));bg.setStroke(dp(1),BORDER);
  b.setBackground(new RippleDrawable(ColorStateList.valueOf(ripple()),bg,null));
  Drawable icon=getDrawable(ICONS[index]).mutate();icon.setBounds(0,0,dp(34),dp(34));icon.setTint(ACCENT);
  b.setCompoundDrawables(null,icon,null,null);b.setCompoundDrawablePadding(dp(9));return b;
 }
 void controls(){
  String n=prefs.getString("number","");base("controls","Управление","SMS → "+(n.isEmpty()?"номер не задан":n));final boolean hold=prefs.getBoolean("hold_to_send",true);status=text(hold?"Удерживайте кнопку для отправки SMS.":"Нажмите кнопку для отправки SMS.",14,MUTED);root.addView(status);
  LinearLayout tiles=null;int col=0;
  for(int j=0;j<COMMANDS.length;j++){
   String heading=j==0?"Охрана":j==2?"Двигатель и отопитель":j==7?"Дополнительные команды":j==16?"Информация":null;
   if(heading!=null){if(tiles!=null&&col==1){View filler=new View(this);tiles.addView(filler,new LinearLayout.LayoutParams(0,1,1));}section(heading);col=0;}
   if(col==0){tiles=new LinearLayout(this);tiles.setOrientation(LinearLayout.HORIZONTAL);root.addView(tiles,new LinearLayout.LayoutParams(-1,-2));}
   final String[] c=COMMANDS[j];Button b=tile(j);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,dp(112),1);lp.setMargins(dp(4),dp(4),dp(4),dp(4));tiles.addView(b,lp);col=(col+1)%2;
   Runnable activate=()->{
    if(prefs.getString("number","").isEmpty()){settings();return;}
    if("1".equals(c[2]))new AlertDialog.Builder(this).setTitle(c[0]+"?").setMessage("Отправить команду сигнализации?"+(c[1].equals("825#On")?" Блокировка только на безопасно остановленном автомобиле.":c[1].equals("835#")||c[1].equals("834#")?" Не запускайте двигатель в закрытом помещении.":"")).setNegativeButton("Отмена",null).setPositiveButton("Отправить",(d,w)->requestSend(c[1],c[0])).show();else requestSend(c[1],c[0]);
   };
   if(hold){
    b.setOnClickListener(v->notice("Удерживайте кнопку для отправки SMS."));
    b.setOnLongClickListener(v->{activate.run();return true;});
   }else{b.setOnClickListener(v->activate.run());b.setLongClickable(false);}

  }if(tiles!=null&&col==1){View filler=new View(this);tiles.addView(filler,new LinearLayout.LayoutParams(0,1,1));}
  root.addView(text("Доступность команд зависит от модели сигнализации.",13,MUTED));
 }
 void settings(){
  base("settings","Настройки","Cloud и резервный SMS");
  int from=root.getChildCount();Button cs=button("Подключение и фото автомобиля",true);root.addView(cs);cs.setOnClickListener(v->cloud.settings());wrapCard(from,"Home Assistant",R.drawable.ic_signal);appearance();from=root.getChildCount();
  root.addView(text("Номер SIM-карты сигнализации",15,TEXT));EditText phone=new EditText(this);phone.setSingleLine(true);phone.setInputType(InputType.TYPE_CLASS_PHONE);phone.setHint("+7…");phone.setText(prefs.getString("number",""));styleField(phone);root.addView(phone);
  root.addView(text("GSM-код доступа (PIN)",15,TEXT));EditText pin=new EditText(this);pin.setSingleLine(true);pin.setInputType(InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_VARIATION_PASSWORD);pin.setHint(prefs.contains("cipher")?"Код сохранён; пустое поле — не менять":"4 цифры");styleField(pin);root.addView(pin);
  root.addView(text("Код хранится зашифрованным на устройстве. В отправленных SMS он будет виден по требованиям протокола.",13,MUTED));
  CheckBox legacy=new CheckBox(this);legacy.setText("Старый формат с # вместо * (если указан в инструкции)");legacy.setTextColor(TEXT);legacy.setChecked(prefs.getBoolean("legacy",false));root.addView(legacy);
  wrapCard(from,"Резервные SMS",R.drawable.ic_nav_sms);from=root.getChildCount();
  Switch hold=new Switch(this);hold.setText("Отправка длительным нажатием");hold.setTextColor(TEXT);hold.setChecked(prefs.getBoolean("hold_to_send",true));hold.setMinHeight(dp(52));root.addView(hold);
  TextView holdHint=text(hold.isChecked()?"Короткое касание не отправляет SMS. Удерживайте кнопку.":"SMS отправляется при обычном нажатии.",13,MUTED);root.addView(holdHint);
  hold.setOnCheckedChangeListener((v,checked)->{prefs.edit().putBoolean("hold_to_send",checked).apply();holdHint.setText(checked?"Короткое касание не отправляет SMS. Удерживайте кнопку.":"SMS отправляется при обычном нажатии.");});
  wrapCard(from,"Управление кнопками",R.drawable.ic_lock);from=root.getChildCount();Button save=button("Сохранить SMS-настройки",true);root.addView(save);save.setOnClickListener(v->{
   String n=phone.getText().toString().replaceAll("[\\s()\\-]",""),p=pin.getText().toString();
   if(!n.matches("\\+?[0-9]{7,15}")){phone.setError("Проверьте номер");return;}
   if((!p.isEmpty()&&!p.matches("[0-9]{4}"))||(p.isEmpty()&&!prefs.contains("cipher"))){pin.setError("Требуется 4-значный GSM-код");return;}
   try{SharedPreferences.Editor e=prefs.edit().putString("number",n).putBoolean("legacy",legacy.isChecked());if(!p.isEmpty())savePin(e,p);if(!e.commit())throw new IllegalStateException();pin.setText("");controls();notice("Настройки сохранены");}catch(Exception ex){notice("Не удалось сохранить код");}
  });
  Button clear=button("Удалить настройки",false);root.addView(clear);clear.setOnClickListener(v->new AlertDialog.Builder(this).setTitle("Удалить номер и код?").setNegativeButton("Отмена",null).setPositiveButton("Удалить",(d,w)->{prefs.edit().remove("number").remove("cipher").remove("iv").remove("legacy").commit();settings();}).show());
  root.addView(text("При двух SIM выберите SIM для SMS по умолчанию в настройках Android. SMS оплачиваются по тарифу оператора.",13,MUTED));wrapCard(from,"Сохранение",R.drawable.ic_nav_inbox);
 }
 SecretKey key()throws Exception{KeyStore ks=KeyStore.getInstance("AndroidKeyStore");ks.load(null);java.security.Key k=ks.getKey(KEY,null);if(k!=null)return(SecretKey)k;KeyGenerator g=KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore");g.init(new KeyGenParameterSpec.Builder(KEY,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT).setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());return g.generateKey();}
 void savePin(SharedPreferences.Editor e,String p)throws Exception{Cipher c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.ENCRYPT_MODE,key());e.putString("iv",Base64.encodeToString(c.getIV(),Base64.NO_WRAP));e.putString("cipher",Base64.encodeToString(c.doFinal(p.getBytes("UTF-8")),Base64.NO_WRAP));}
 String pin()throws Exception{Cipher c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.DECRYPT_MODE,key(),new GCMParameterSpec(128,Base64.decode(prefs.getString("iv",""),Base64.NO_WRAP)));return new String(c.doFinal(Base64.decode(prefs.getString("cipher",""),Base64.NO_WRAP)),"UTF-8");}
 void notice(String s){if(status!=null)status.setText(s);Toast.makeText(this,s,Toast.LENGTH_LONG).show();}
 void requestSend(String cmd,String label){if(!granted(Manifest.permission.SEND_SMS)){pendingCode=cmd;pendingLabel=label;requestPermissions(new String[]{Manifest.permission.SEND_SMS},11);}else send(cmd,label);}
 void send(String cmd,String label){try{String n=prefs.getString("number",""),p=pin();if(n.isEmpty()||!p.matches("[0-9]{4}"))throw new IllegalStateException();String body=p+(prefs.getBoolean("legacy",false)?"#":"*")+cmd;
 Intent i=new Intent(SENT).setPackage(getPackageName());PendingIntent pi=PendingIntent.getBroadcast(this,(int)(System.nanoTime()&0x7fffffff),i,PendingIntent.FLAG_ONE_SHOT|PendingIntent.FLAG_IMMUTABLE);
 SmsManager.getDefault().sendTextMessage(n,null,body,pi,null);if(status!=null)status.setText("Отправляется: "+label);
 }catch(Exception e){notice("Ошибка. Проверьте GSM-код, разрешение SMS и SIM.");}}
 void showInbox(){base("inbox","Входящие","Только SMS от номера сигнализации");Button b=button("Обновить / разрешить чтение SMS",true);root.addView(b);b.setOnClickListener(v->{if(!granted(Manifest.permission.READ_SMS))requestPermissions(new String[]{Manifest.permission.READ_SMS},12);else loadInbox();});inbox=vertical();root.addView(inbox);loadInbox();}
 static String normalize(String s){if(s==null)return"";String n=s.replaceAll("[^0-9]","");if(n.startsWith("00"))n=n.substring(2);if(n.length()==11&&n.startsWith("8"))n="7"+n.substring(1);return n;}
 void loadInbox(){if(inbox==null)return;inbox.removeAllViews();String n=normalize(prefs.getString("number",""));if(n.isEmpty()||!granted(Manifest.permission.READ_SMS)){inbox.addView(text("Укажите номер и разрешите чтение SMS.",15,MUTED));return;}int count=0;
 try(Cursor c=getContentResolver().query(Telephony.Sms.Inbox.CONTENT_URI,new String[]{"address","body","date"},null,null,"date DESC")){if(c!=null)while(c.moveToNext()&&count<100){if(!n.equals(normalize(c.getString(0))))continue;LinearLayout card=vertical();GradientDrawable shape=new GradientDrawable();shape.setColor(PANEL);shape.setCornerRadius(dp(12));card.setBackground(shape);card.setPadding(dp(14),dp(8),dp(14),dp(8));card.addView(text(new SimpleDateFormat("dd.MM.yyyy HH:mm",Locale.getDefault()).format(new Date(c.getLong(2))),12,ACCENT));TextView msg=text(c.getString(1),15,TEXT);msg.setTextIsSelectable(true);card.addView(msg);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.setMargins(0,dp(8),0,0);inbox.addView(card,lp);count++;}}catch(Exception e){inbox.addView(text("Android не предоставил доступ к SMS.",15,MUTED));return;}if(count==0)inbox.addView(text("Сообщений пока нет.",15,MUTED));}
 @Override public void onRequestPermissionsResult(int req,String[] p,int[] r){super.onRequestPermissionsResult(req,p,r);boolean ok=r.length>0&&r[0]==PackageManager.PERMISSION_GRANTED;if(req==11){String c=pendingCode,l=pendingLabel;pendingCode=null;pendingLabel=null;if(ok&&c!=null)send(c,l);else notice("Нет разрешения на отправку SMS");}else if(req==12){observe();loadInbox();}}
}
