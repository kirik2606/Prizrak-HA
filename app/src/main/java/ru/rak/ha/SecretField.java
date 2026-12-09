package ru.rak.ha;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.method.PasswordTransformationMethod;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.LinearLayout;

/** Secret input: masked by default, reveal only on explicit tap, never saved as view state. */
final class SecretField extends LinearLayout {
 final EditText input;final ImageButton eye;final boolean numeric;boolean visible;
 SecretField(Context c,String hint,boolean pin,int text,int muted,int background,int border,int accent){
  super(c);numeric=pin;setOrientation(HORIZONTAL);setGravity(Gravity.CENTER_VERTICAL);
  GradientDrawable bg=new GradientDrawable();bg.setColor(background);bg.setCornerRadius(dp(DesignTokens.CARD));bg.setStroke(dp(1),border);setBackground(bg);
  input=new EditText(c);input.setSingleLine(true);input.setInputType(pin?InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_VARIATION_PASSWORD:InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);
  if(pin){input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(4)});input.setGravity(Gravity.CENTER);input.setTextSize(22);input.setLetterSpacing(.15f);}else input.setTextSize(16);
  input.setTypeface(Typeface.DEFAULT);input.setTextColor(text);input.setHintTextColor(muted);AppPalette.tintInput(input,accent);input.setHint(hint);input.setSaveEnabled(false);input.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);input.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
  input.setBackground(null);input.setPadding(dp(12),dp(10),dp(8),dp(10));input.setMinHeight(dp(56));addView(input,new LinearLayout.LayoutParams(0,-2,1));
  eye=new ImageButton(c);eye.setColorFilter(accent);eye.setScaleType(android.widget.ImageView.ScaleType.CENTER);GradientDrawable mask=new GradientDrawable();mask.setColor(0xffffffff);mask.setCornerRadius(dp(12));eye.setBackground(new RippleDrawable(ColorStateList.valueOf((accent&0xffffff)|0x33000000),null,mask));addView(eye,new LinearLayout.LayoutParams(dp(48),dp(48)));
  eye.setOnClickListener(v->reveal(!visible));reveal(false);
 }
 static SecretField themed(MainActivity a,String hint,boolean pin){return new SecretField(a,hint,pin,MainActivity.TEXT,MainActivity.MUTED,MainActivity.BG,MainActivity.BORDER,MainActivity.ACCENT);}
 int dp(float x){return Math.round(x*getResources().getDisplayMetrics().density);}
 void reveal(boolean show){visible=show;int cursor=input.getSelectionStart();input.setTransformationMethod(show?null:PasswordTransformationMethod.getInstance());if(cursor>=0)input.setSelection(Math.min(cursor,input.length()));eye.setImageResource(show?R.drawable.ic_eye_off:R.drawable.ic_eye);eye.setContentDescription(show?"Скрыть код или пароль":"Показать код или пароль");}
 @Override public void onWindowFocusChanged(boolean focused){super.onWindowFocusChanged(focused);if(!focused&&visible)reveal(false);}
 @Override protected void onDetachedFromWindow(){if(visible)reveal(false);input.setText("");super.onDetachedFromWindow();}
}
