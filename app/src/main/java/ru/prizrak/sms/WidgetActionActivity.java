package ru.prizrak.sms;
import android.app.*;
import android.content.*;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.*;
import android.text.*;
import android.view.*;
import android.widget.*;

/** Only this non-exported transient activity authenticates a widget tap. No dashboard is opened. */
public final class WidgetActionActivity extends Activity {
 SharedPreferences prefs;String action,device,verifier;boolean submitted,resumed,authorized;CancellationSignal bio;EditText pin;TextView error;Dialog dialog;
 @Override public void onCreate(Bundle b){super.onCreate(b);getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);prefs=getSharedPreferences("settings",0);action=getIntent().getStringExtra("widget_action");device=getIntent().getStringExtra("widget_device");verifier=prefs.getString("app_pin_mac","");if(b!=null||WidgetCommand.index(action)<0||device==null||device.isEmpty()||!device.equals(prefs.getString("cloud_device",""))||WidgetCommand.busy(this)){finish();return;}}
 @Override protected void onResume(){super.onResume();resumed=true;if(isFinishing()||submitted)return;if(authorized){send();return;}if(((KeyguardManager)getSystemService(KEYGUARD_SERVICE)).isDeviceLocked()){finish();return;}if(!prefs.contains("app_pin_mac")){send();return;}if(verifier.isEmpty()||!verifier.equals(prefs.getString("app_pin_mac",""))){finish();return;}if(dialog==null){if(prefs.getBoolean("app_biometric",false)&&Build.VERSION.SDK_INT>=28)biometric();else showPin();}}
 @Override protected void onPause(){resumed=false;super.onPause();}
 @Override protected void onStop(){super.onStop();if(!submitted){cancelBio();finish();}}
 @Override protected void onDestroy(){cancelBio();if(dialog!=null)dialog.dismiss();super.onDestroy();}
 void cancelBio(){CancellationSignal s=bio;bio=null;if(s!=null)s.cancel();}
 void send(){if(submitted||!resumed||prefs.contains("app_pin_mac")&&!authorized||!verifier.equals(prefs.getString("app_pin_mac","")))return;submitted=true;cancelBio();WidgetCommand.dispatch(this,action,device,verifier);if(dialog!=null)dialog.dismiss();finish();overridePendingTransition(0,0);}
 int dp(float x){return (int)(getResources().getDisplayMetrics().density*x+.5f);}
 String label(){return VehicleWidgets.LABELS[WidgetCommand.index(action)];}
 void biometric(){if(bio!=null)return;try{CancellationSignal s=new CancellationSignal();bio=s;android.hardware.biometrics.BiometricPrompt.Builder b=new android.hardware.biometrics.BiometricPrompt.Builder(this).setTitle(label()).setSubtitle("Prizrak HA · подтвердите команду").setNegativeButton("Ввести PIN",this::runOnUiThread,(d,k)->{if(bio==s){bio=null;showPin();}});if(Build.VERSION.SDK_INT>=30)b.setAllowedAuthenticators(android.hardware.biometrics.BiometricManager.Authenticators.BIOMETRIC_WEAK);b.build().authenticate(s,this::runOnUiThread,new android.hardware.biometrics.BiometricPrompt.AuthenticationCallback(){@Override public void onAuthenticationSucceeded(android.hardware.biometrics.BiometricPrompt.AuthenticationResult result){if(bio!=s)return;bio=null;AppGate.resetPinFailures(prefs);authorized=true;if(resumed)send();}@Override public void onAuthenticationError(int code,CharSequence message){if(bio!=s)return;bio=null;if(code==android.hardware.biometrics.BiometricPrompt.BIOMETRIC_ERROR_USER_CANCELED||code==android.hardware.biometrics.BiometricPrompt.BIOMETRIC_ERROR_CANCELED)finish();else showPin();}});}catch(Exception e){bio=null;showPin();}}
 void showPin(){if(isFinishing()||submitted||dialog!=null)return;dialog=new Dialog(this);dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);LinearLayout card=new LinearLayout(this);card.setOrientation(1);card.setPadding(dp(20),dp(18),dp(20),dp(14));GradientDrawable bg=new GradientDrawable();bg.setColor(0xff1d2b38);bg.setCornerRadius(dp(22));card.setBackground(bg);
  TextView title=new TextView(this);title.setText(label());title.setTextSize(21);title.setTextColor(0xffedf4f9);title.setTypeface(null,Typeface.BOLD);card.addView(title);
  TextView caption=new TextView(this);caption.setText("Введите PIN приложения");caption.setTextColor(0xffa8bac9);caption.setPadding(0,dp(8),0,dp(8));card.addView(caption);
  pin=new EditText(this);pin.setInputType(InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_VARIATION_PASSWORD);pin.setFilters(new InputFilter[]{new InputFilter.LengthFilter(4)});pin.setSingleLine(true);pin.setTextSize(24);pin.setTextColor(0xffedf4f9);pin.setGravity(Gravity.CENTER);pin.setSaveEnabled(false);card.addView(pin,new LinearLayout.LayoutParams(-1,dp(56)));error=new TextView(this);error.setTextColor(0xffffb366);card.addView(error);
  Button ok=new Button(this);ok.setText("Выполнить");ok.setAllCaps(false);ok.setOnClickListener(v->verify());card.addView(ok);Button cancel=new Button(this);cancel.setText("Отмена");cancel.setAllCaps(false);cancel.setOnClickListener(v->finish());card.addView(cancel);pin.setOnEditorActionListener((v,i,e)->{verify();return true;});
  dialog.setContentView(card);dialog.setOnCancelListener(d->finish());dialog.show();Window window=dialog.getWindow();if(window!=null){window.addFlags(WindowManager.LayoutParams.FLAG_SECURE);window.setBackgroundDrawableResource(android.R.color.transparent);window.setLayout(Math.min(dp(360),getResources().getDisplayMetrics().widthPixels-dp(24)),-2);window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE|WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);}pin.requestFocus();
 }
 void verify(){if(!resumed||pin==null)return;String value=pin.getText().toString();pin.setText("");if(AppGate.verifyPin(prefs,value)){authorized=true;send();}else error.setText("Неверный PIN или временная блокировка");}
}
