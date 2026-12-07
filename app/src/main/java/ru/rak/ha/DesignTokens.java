package ru.rak.ha;
final class DesignTokens {
 static final int ACTION_OFFSET=3;
 static final int SCREEN=16,GAP=8,CARD_MARGIN=GAP/2,CARD=16,BUTTON=16,HERO=24,DIALOG=28,NAV=26,TOUCH=48,ICON=24;
 private DesignTokens(){}
 static int tint(int surface,int accent,int percent){
  int r=(((surface>>16)&255)*(100-percent)+((accent>>16)&255)*percent)/100;
  int g=(((surface>>8)&255)*(100-percent)+((accent>>8)&255)*percent)/100;
  int b=((surface&255)*(100-percent)+(accent&255)*percent)/100;
  return 0xff000000|(r<<16)|(g<<8)|b;
 }
}
