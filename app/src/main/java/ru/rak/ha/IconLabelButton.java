package ru.rak.ha;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.text.Layout;
import android.widget.Button;

/** Shared optical centering for icon above label; native Button handles layout and clicks. */
final class IconLabelButton extends Button {
 IconLabelButton(Context c){super(c);}
 @Override protected void onDraw(Canvas c){if(!drawContent(this,c,0))super.onDraw(c);}
 static boolean drawContent(Button button,Canvas c,int offsetDp){
  Drawable icon=button.getCompoundDrawables()[1];Layout layout=button.getLayout();
  if(icon==null||layout==null||layout.getLineCount()==0)return false;
  Rect bounds=icon.getBounds();int textHeight=layout.getHeight(),gap=button.getCompoundDrawablePadding();
  float height=bounds.height()+gap+textHeight,offset=offsetDp*button.getResources().getDisplayMetrics().density;
  float top=Math.max(button.getPaddingTop(),Math.min((button.getHeight()-height)/2f+offset,button.getHeight()-button.getPaddingBottom()-height));
  int save=c.save();c.translate((button.getWidth()-bounds.width())/2f-bounds.left,top-bounds.top);icon.draw(c);c.restoreToCount(save);
  save=c.save();c.translate((button.getWidth()-layout.getWidth())/2f,top+bounds.height()+gap);layout.getPaint().setColor(button.getCurrentTextColor());layout.draw(c);c.restoreToCount(save);
  return true;
 }
}
