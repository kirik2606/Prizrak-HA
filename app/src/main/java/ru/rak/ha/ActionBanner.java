package ru.rak.ha;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.view.*;
import android.widget.*;

/** Transient, in-app result banner; no system notification or Toast. */
final class ActionBanner extends LinearLayout {
 ActionBanner(MainActivity a,String title,String detail,boolean success){super(a);setOrientation(HORIZONTAL);setGravity(Gravity.CENTER_VERTICAL);setPadding(a.dp(12),a.dp(11),a.dp(12),a.dp(11));int tint=success?MainActivity.ACCENT:MainActivity.WARN;GradientDrawable bg=a.panel(MainActivity.PANEL,DesignTokens.CARD);bg.setStroke(a.dp(1),tint);setBackground(bg);setElevation(a.dp(10));setClickable(true);
  View icon=new View(a){final Paint p=new Paint(3);@Override protected void onDraw(Canvas c){float x=getWidth()/2f,y=getHeight()/2f,r=Math.min(x,y)-a.dp(1);p.setColor((tint&0xffffff)|0x26000000);p.setStyle(Paint.Style.FILL);c.drawCircle(x,y,r,p);p.setColor(tint);p.setStrokeWidth(a.dp(2));p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeJoin(Paint.Join.ROUND);p.setStyle(Paint.Style.STROKE);if(success){Path path=new Path();path.moveTo(x-r*.43f,y);path.lineTo(x-r*.09f,y+r*.31f);path.lineTo(x+r*.49f,y-r*.36f);c.drawPath(path,p);}else{c.drawLine(x,y-r*.47f,x,y+r*.08f,p);p.setStyle(Paint.Style.FILL);c.drawCircle(x,y+r*.45f,a.dp(1),p);}}};
  addView(icon,new LinearLayout.LayoutParams(a.dp(38),a.dp(38)));LinearLayout copy=a.vertical();copy.setPadding(a.dp(10),0,0,0);TextView header=a.text(title,15,MainActivity.TEXT);header.setPadding(0,0,0,0);header.setTypeface(null,Typeface.BOLD);copy.addView(header);if(!detail.isEmpty()){TextView body=a.text(detail,12,MainActivity.MUTED);body.setPadding(0,a.dp(3),0,0);copy.addView(body);}addView(copy,new LinearLayout.LayoutParams(0,-2,1));setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
 }
}
