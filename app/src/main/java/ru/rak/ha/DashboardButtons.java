package ru.rak.ha;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.text.style.ReplacementSpan;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.Gravity;
import android.widget.Button;

/** A disclosure header and a distinct, centered map action. No transport logic. */
final class DashboardButtons {
 private DashboardButtons(){}
 static Drawable glyph(MainActivity a,int res,int tint){
  Drawable d=a.getDrawable(res).mutate();d.setTint(tint);d.setBounds(0,0,a.dp(22),a.dp(22));return d;
 }
 static Button disclosure(MainActivity a,boolean open){
  Button b=a.button("Все параметры",false);
  b.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);b.setTextAlignment(android.view.View.TEXT_ALIGNMENT_VIEW_START);b.setTypeface(null,Typeface.BOLD);
  b.setCompoundDrawablePadding(a.dp(12));b.setPadding(a.dp(14),a.dp(10),a.dp(14),a.dp(10));
  b.setMinimumHeight(a.dp(56));b.setMinHeight(a.dp(56));setExpanded(a,b,open);return b;
 }
 static void setExpanded(MainActivity a,Button b,boolean open){
  b.setCompoundDrawablesRelative(glyph(a,R.drawable.ic_list,MainActivity.ACCENT),null,glyph(a,open?R.drawable.ic_chevron_up:R.drawable.ic_chevron_down,MainActivity.ACCENT),null);
  b.setContentDescription(open?"Свернуть все параметры":"Раскрыть все параметры");b.setSelected(open);
 }
 /** A glyph centered on the text's ascent/descent, with balanced line metrics. */
 private static final class CenteredGlyph extends ReplacementSpan {
  final Drawable icon;final int gap;
  CenteredGlyph(Drawable d,int gap){icon=d;this.gap=gap;}
  int top(Paint paint){Paint.FontMetricsInt fm=paint.getFontMetricsInt();return Math.round((fm.ascent+fm.descent-icon.getBounds().height())/2f);}
  @Override public int getSize(Paint paint,CharSequence text,int start,int end,Paint.FontMetricsInt fm){
   if(fm!=null){Paint.FontMetricsInt original=paint.getFontMetricsInt();int t=top(paint),b=t+icon.getBounds().height();
    fm.ascent=Math.min(original.ascent,t);fm.descent=Math.max(original.descent,b);fm.top=Math.min(original.top,fm.ascent);fm.bottom=Math.max(original.bottom,fm.descent);fm.leading=original.leading;}
   return icon.getBounds().width()+gap;
  }
  @Override public void draw(Canvas canvas,CharSequence text,int start,int end,float x,int top,int y,int bottom,Paint paint){
   int saved=canvas.save();canvas.translate(x,y+top(paint));icon.draw(canvas);canvas.restoreToCount(saved);
  }
 }
 static Button map(MainActivity a,boolean available){
  Button b=a.button(available?"Посмотреть на карте":"Координаты недоступны",false);
  b.setGravity(Gravity.CENTER);b.setTextAlignment(android.view.View.TEXT_ALIGNMENT_CENTER);b.setIncludeFontPadding(false);b.setTypeface(null,Typeface.BOLD);
  b.setPadding(a.dp(12),a.dp(10),a.dp(12),a.dp(10));b.setMinHeight(a.dp(56));b.setMinimumHeight(a.dp(56));
  int tone=available?MainActivity.ACCENT:MainActivity.MUTED;
  // A centered icon/text group is drawn by a span instead of pinning the
  // icon to the button edge. Native button click/accessibility is unchanged.
  String label=b.getText().toString();
  android.text.SpannableString text=new android.text.SpannableString("\uFFFC"+label);
  Drawable icon=glyph(a,R.drawable.ic_map_pin,tone);
  text.setSpan(new CenteredGlyph(icon,a.dp(8)),0,1,android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
  b.setText(text);b.setTextColor(tone);b.setContentDescription(available?label:"Посмотреть на карте · координаты недоступны");
  int surface=available?AppPalette.statusSurface(MainActivity.PANEL,tone):MainActivity.PANEL;
  GradientDrawable bg=a.panel(surface,DesignTokens.BUTTON);bg.setStroke(a.dp(1),available?DesignTokens.tint(MainActivity.BORDER,tone,55):MainActivity.BORDER);
  b.setBackground(new RippleDrawable(ColorStateList.valueOf(a.ripple()),bg,null));b.setEnabled(available);return b;
 }
}
