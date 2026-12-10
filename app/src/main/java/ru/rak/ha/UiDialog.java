package ru.rak.ha;
import android.app.Dialog;
import android.content.DialogInterface;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.*;
import android.view.*;
import android.widget.*;

/** App-styled modal, bottom aligned on compact windows and centered on large screens. */
final class UiDialog {
 final MainActivity a; String title="",message="",negative="",positive="";View custom;boolean fixedContent,centered;
 java.util.function.BooleanSupplier validator;
 DialogInterface.OnClickListener neg,pos,itemsListener;DialogInterface.OnMultiChoiceClickListener multi;
 CharSequence[] items;boolean[] checked;
 UiDialog(MainActivity a){this.a=a;}
 UiDialog setTitle(CharSequence s){title=s.toString();return this;}
 UiDialog setMessage(CharSequence s){message=s.toString();return this;}
 UiDialog setView(View v){custom=v;return this;}
 UiDialog setCentered(){centered=true;return this;}
 UiDialog setFixedView(View v){custom=v;fixedContent=true;return this;}
 UiDialog setNegativeButton(CharSequence s,DialogInterface.OnClickListener l){negative=s.toString();neg=l;return this;}
 UiDialog setPositiveButton(CharSequence s,DialogInterface.OnClickListener l){positive=s.toString();pos=l;return this;}
 UiDialog setPositiveValidator(java.util.function.BooleanSupplier check){validator=check;return this;}
 UiDialog setItems(CharSequence[] s,DialogInterface.OnClickListener l){items=s;itemsListener=l;return this;}
 UiDialog setMultiChoiceItems(CharSequence[] s,boolean[] c,DialogInterface.OnMultiChoiceClickListener l){items=s;checked=c;multi=l;return this;}
 static boolean narrowActions(MainActivity a,CharSequence first,CharSequence second){android.text.TextPaint paint=new android.text.TextPaint();paint.setTextSize(14*a.getResources().getDisplayMetrics().scaledDensity);int width=Math.min(a.dp(a.wide()?520:600),UiInsets.availableWidth(a)-a.dp(20))-a.dp(36+DesignTokens.GAP);return Math.max(paint.measureText(first.toString()),paint.measureText(second.toString()))+a.dp(24)>width/2f;}
 static LinearLayout.LayoutParams actionParams(MainActivity a,boolean vertical,boolean following){LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(vertical?-1:0,-2,vertical?0:1);if(following){if(vertical)lp.topMargin=a.dp(DesignTokens.GAP);else lp.leftMargin=a.dp(DesignTokens.GAP);}return lp;}
 // Preserve custom layouts and only increase spacing between neighboring actual buttons.
 static void spaceButtons(MainActivity a,View view){if(!(view instanceof ViewGroup))return;ViewGroup group=(ViewGroup)view;View previous=null;for(int i=0;i<group.getChildCount();i++){View child=group.getChildAt(i);if(child.getVisibility()==View.GONE)continue;if(group instanceof LinearLayout&&previous instanceof Button&&!(previous instanceof CompoundButton)&&child instanceof Button&&!(child instanceof CompoundButton)&&child.getLayoutParams() instanceof LinearLayout.LayoutParams){LinearLayout.LayoutParams lp=(LinearLayout.LayoutParams)child.getLayoutParams(),prev=(LinearLayout.LayoutParams)previous.getLayoutParams();int gap=a.dp(DesignTokens.GAP);if(((LinearLayout)group).getOrientation()==LinearLayout.VERTICAL)lp.topMargin=Math.max(lp.topMargin,Math.max(0,gap-prev.bottomMargin));else lp.leftMargin=Math.max(lp.leftMargin,Math.max(0,gap-prev.rightMargin));child.setLayoutParams(lp);}spaceButtons(a,child);previous=child;}}
 Dialog show(){
  Dialog dialog=new SafeTouch.ProtectedDialog(a);dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
  LinearLayout card=a.vertical();card.setPadding(a.dp(18),a.dp(12),a.dp(18),a.dp(18));GradientDrawable bg=a.panel(MainActivity.PANEL,DesignTokens.DIALOG);bg.setStroke(a.dp(1),MainActivity.BORDER);card.setBackground(bg);
  if(!a.wide()&&!centered){View handle=new View(a);handle.setBackground(a.panel(MainActivity.MUTED,3));LinearLayout.LayoutParams hp=new LinearLayout.LayoutParams(a.dp(36),a.dp(4));hp.gravity=Gravity.CENTER;hp.setMargins(0,0,0,a.dp(12));card.addView(handle,hp);}
  TextView h=a.text(title,21,MainActivity.TEXT);h.setTypeface(null,android.graphics.Typeface.BOLD);card.addView(h);
  LinearLayout content=a.vertical();content.setPadding(0,a.dp(12),0,0);if(!message.isEmpty())content.addView(a.text(message,14,MainActivity.MUTED));if(custom!=null)content.addView(custom,fixedContent?new LinearLayout.LayoutParams(-1,0,1):new LinearLayout.LayoutParams(-1,-2));
  if(items!=null)for(int i=0;i<items.length;i++){final int k=i;if(checked!=null){StyledToggle t=new StyledToggle(a);t.setText(items[i]);t.setChecked(checked[i]);content.addView(t,new LinearLayout.LayoutParams(-1,-2));t.setOnCheckedChangeListener((v,on)->{checked[k]=on;if(multi!=null)multi.onClick(dialog,k,on);});}else{Button b=a.button(items[i].toString(),false);content.addView(b);b.setOnClickListener(v->{dialog.dismiss();if(itemsListener!=null)itemsListener.onClick(dialog,k);});}}
  if(fixedContent)card.addView(content,new LinearLayout.LayoutParams(-1,0,1));else{ScrollView scroll=new ScrollView(a);scroll.setFillViewport(false);scroll.addView(content);int max=UiInsets.availableHeight(a)-a.dp(220);card.addView(scroll,new LinearLayout.LayoutParams(-1,-2));scroll.setLayoutParams(new LinearLayout.LayoutParams(-1,-2));scroll.post(()->{if(scroll.getHeight()>Math.max(a.dp(100),max)){scroll.getLayoutParams().height=Math.max(a.dp(100),max);scroll.requestLayout();}});}
  if(!negative.isEmpty()||!positive.isEmpty()){LinearLayout row=new LinearLayout(a);boolean stack=!negative.isEmpty()&&!positive.isEmpty()&&narrowActions(a,negative,positive);row.setOrientation(stack?LinearLayout.VERTICAL:LinearLayout.HORIZONTAL);row.setPadding(0,a.dp(12),0,0);card.addView(row);if(!negative.isEmpty()){Button b=a.button(negative,false);row.addView(b,actionParams(a,stack,false));b.setOnClickListener(v->{dialog.dismiss();if(neg!=null)neg.onClick(dialog,DialogInterface.BUTTON_NEGATIVE);});}if(!positive.isEmpty()){Button b=a.button(positive,true);row.addView(b,actionParams(a,stack,!negative.isEmpty()));b.setOnClickListener(v->{if(validator!=null&&!validator.getAsBoolean())return;v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);dialog.dismiss();if(pos!=null)pos.onClick(dialog,DialogInterface.BUTTON_POSITIVE);});}}
  spaceButtons(a,card);dialog.setContentView(card);Window secureWindow=dialog.getWindow();if(secureWindow!=null)secureWindow.getDecorView().setForceDarkAllowed(false);if(secureWindow!=null){secureWindow.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));secureWindow.setWindowAnimations(0);}if(secureWindow!=null&&(a.getWindow().getAttributes().flags&WindowManager.LayoutParams.FLAG_SECURE)!=0)secureWindow.addFlags(WindowManager.LayoutParams.FLAG_SECURE);dialog.setCanceledOnTouchOutside(true);a.dialogs.add(dialog);dialog.setOnDismissListener(d->a.dialogs.remove(dialog));dialog.show();Window window=dialog.getWindow();if(window!=null){window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);window.setDimAmount(.55f);window.setGravity(a.wide()||centered?Gravity.CENTER:Gravity.BOTTOM);int width=Math.max(1,Math.min(a.dp(centered?360:a.wide()?520:600),UiInsets.availableWidth(a)-a.dp(20)));window.setLayout(width,fixedContent?Math.max(1,UiInsets.availableHeight(a)-a.dp(56)):-2);window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);}
  MotionUi.enter(card,0,a.dp(a.wide()?8:20),a.wide()?.98f:1f,220);return dialog;
 }
}
final class StyledToggle extends Switch {
 StyledToggle(MainActivity a){super(a);setTextColor(MainActivity.TEXT);setTextSize(14);setMinHeight(a.dp(48));setPadding(0,a.dp(4),0,a.dp(4));setSwitchPadding(a.dp(12));setThumbTintList(new ColorStateList(new int[][]{new int[]{android.R.attr.state_checked},new int[]{}},new int[]{MainActivity.ACCENT,MainActivity.MUTED}));setTrackTintList(new ColorStateList(new int[][]{new int[]{android.R.attr.state_checked},new int[]{}},new int[]{(MainActivity.ACCENT&0xffffff)|0x66000000,MainActivity.BORDER}));}
}
final class StyledSlider extends SeekBar {
 StyledSlider(MainActivity a){super(a);setProgressTintList(ColorStateList.valueOf(MainActivity.ACCENT));setThumbTintList(ColorStateList.valueOf(MainActivity.ACCENT));setProgressBackgroundTintList(ColorStateList.valueOf(MainActivity.BORDER));}
}
