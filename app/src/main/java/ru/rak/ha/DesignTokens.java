package ru.rak.ha;
final class DesignTokens {
 static final int ACTION_OFFSET=3;
 static final int SCREEN=16,GAP=8,CARD_MARGIN=GAP/2,CARD=16,BUTTON=16,HERO=24,DIALOG=28,NAV=26,TOUCH=48,ICON=24,FIELD=56;
 private DesignTokens(){}
 static android.graphics.drawable.Drawable fieldSurface(android.content.Context c,int fill,int border,int accent){
  float density=c.getResources().getDisplayMetrics().density;android.graphics.drawable.StateListDrawable states=new android.graphics.drawable.StateListDrawable();
  for(int i=0;i<2;i++){android.graphics.drawable.GradientDrawable d=new android.graphics.drawable.GradientDrawable();d.setColor(fill);d.setCornerRadius(CARD*density);d.setStroke(Math.max(1,Math.round((i==0?2:1)*density)),i==0?accent:border);states.addState(i==0?new int[]{android.R.attr.state_focused}:new int[]{},d);}return states;
 }
 static int tint(int surface,int accent,int percent){
  int r=(((surface>>16)&255)*(100-percent)+((accent>>16)&255)*percent)/100;
  int g=(((surface>>8)&255)*(100-percent)+((accent>>8)&255)*percent)/100;
  int b=((surface&255)*(100-percent)+(accent&255)*percent)/100;
  return 0xff000000|(r<<16)|(g<<8)|b;
 }
}
