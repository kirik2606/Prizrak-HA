package ru.rak.ha;

import android.annotation.SuppressLint;
import android.app.Dialog;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Canvas;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.view.View;
import android.view.Gravity;
import android.view.WindowManager;
import android.view.Window;
import android.webkit.*;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/** On-demand web map for a single coordinate snapshot. No location layer or tracking. */
final class VehicleMap {
 static double[] coordinates(String lat,String lon){
  try{
   double x=Double.parseDouble(lat),y=Double.parseDouble(lon);
   if(!Double.isFinite(x)||!Double.isFinite(y)||Math.abs(x)>90||Math.abs(y)>180)return null;
   return new double[]{x,y};
  }catch(NumberFormatException|NullPointerException e){return null;}
 }
 static Uri mapUri(double[] coords){
  String point=Double.toString(coords[1])+","+Double.toString(coords[0]);
  return Uri.parse("https://yandex.ru/maps/").buildUpon().appendQueryParameter("ll",point)
   .appendQueryParameter("pt",point).appendQueryParameter("z","16").build();
 }
 static boolean allowed(Uri uri){
  String host=uri.getHost(),path=uri.getPath();
  return "https".equalsIgnoreCase(uri.getScheme())&&("yandex.ru".equalsIgnoreCase(host)||"www.yandex.ru".equalsIgnoreCase(host))
   &&uri.getUserInfo()==null&&(uri.getPort()==-1||uri.getPort()==443)
   &&path!=null&&(path.equals("/maps")||path.startsWith("/maps/"));
 }
 static void open(MainActivity a,double[] coords){
  if(coords==null||!a.resumed||a.gate==null||a.gate.locked)return;
  show(a,mapUri(coords));
 }
 static void browser(MainActivity a,Uri uri){
  if(!a.resumed||a.gate==null||a.gate.locked)return;
  try{a.startActivity(new Intent(Intent.ACTION_VIEW,uri));}catch(RuntimeException e){a.notice("Не удалось открыть Яндекс Карты во внешнем приложении");}
 }
 /** Match the actual navigation island in screen coordinates; system insets are handled by the window. */
 private static void position(MainActivity a,FrameLayout overlay,LinearLayout card){
  int[] origin=new int[2];overlay.getLocationOnScreen(origin);
  int width=overlay.getWidth(),height=overlay.getHeight();
  if(width<=0||height<=0)return;
  int left=a.dp(DesignTokens.SCREEN),right=width-a.dp(DesignTokens.SCREEN),top=a.dp(DesignTokens.GAP),bottom=height-a.dp(DesignTokens.GAP);
  View host=a.bannerHost;
  if(host!=null&&host.getWidth()>0&&host.getHeight()>0){int[] p=new int[2];host.getLocationOnScreen(p);top=p[1]-origin[1]+a.dp(8);bottom=p[1]-origin[1]+host.getHeight()-a.dp(8);}
  NavIsland nav=a.navigation;
  if(nav!=null&&!nav.rail&&nav.getWidth()>0&&nav.getHeight()>0){int[] p=new int[2];nav.getLocationOnScreen(p);left=p[0]-origin[0];right=left+nav.getWidth();bottom=p[1]-origin[1]+nav.getHeight();}
  else if(a.wide()&&a.contentHost!=null&&a.contentHost.getWidth()>0){int[] p=new int[2];a.contentHost.getLocationOnScreen(p);left=p[0]-origin[0];right=left+a.contentHost.getWidth();}
  int safeLeft=overlay.getPaddingLeft(),safeTop=overlay.getPaddingTop();
  int safeRight=Math.max(safeLeft+1,width-overlay.getPaddingRight()),safeBottom=Math.max(safeTop+1,height-overlay.getPaddingBottom());
  left=Math.max(safeLeft,Math.min(safeRight-1,left));right=Math.max(left+1,Math.min(safeRight,right));top=Math.max(safeTop,Math.min(safeBottom-1,top));bottom=Math.max(top+1,Math.min(safeBottom,bottom));
  FrameLayout.LayoutParams lp=(FrameLayout.LayoutParams)card.getLayoutParams();
  if(lp.width!=right-left||lp.height!=bottom-top||lp.leftMargin!=left-overlay.getPaddingLeft()||lp.topMargin!=top-overlay.getPaddingTop()){lp.width=right-left;lp.height=bottom-top;lp.gravity=Gravity.TOP|Gravity.LEFT;lp.leftMargin=left-overlay.getPaddingLeft();lp.topMargin=top-overlay.getPaddingTop();card.setLayoutParams(lp);}
  if(card.getVisibility()!=View.VISIBLE)card.setVisibility(View.VISIBLE);
 }
 @SuppressLint("SetJavaScriptEnabled")
 private static void show(MainActivity a,Uri uri){
  if(!a.resumed||a.isFinishing()||a.gate==null||a.gate.locked||a.vehicleMapDialog!=null)return;
  Dialog dialog=new Dialog(a);
  dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
  FrameLayout overlay=new FrameLayout(a);
  overlay.setOnClickListener(v->dialog.dismiss());
  final float top=a.dp(DesignTokens.HERO),bottom=a.dp(DesignTokens.NAV);
  final float[] radii={top,top,top,top,bottom,bottom,bottom,bottom};
  LinearLayout root=new LinearLayout(a){
   final Path clip=new Path();
   @Override protected void dispatchDraw(Canvas canvas){
    clip.reset();clip.addRoundRect(new RectF(0,0,getWidth(),getHeight()),radii,Path.Direction.CW);
    int save=canvas.save();canvas.clipPath(clip);super.dispatchDraw(canvas);canvas.restoreToCount(save);
   }
  };
  root.setOrientation(LinearLayout.VERTICAL);root.setClickable(true);
  GradientDrawable shape=new GradientDrawable();shape.setColor(MainActivity.PANEL);shape.setCornerRadii(radii);shape.setStroke(a.dp(1),MainActivity.BORDER);root.setBackground(shape);
  root.setPadding(a.dp(10),a.dp(10),a.dp(10),a.dp(12));
  root.setVisibility(View.INVISIBLE);
  overlay.addView(root,new FrameLayout.LayoutParams(-1,-1));
  overlay.addOnLayoutChangeListener((view,ll,tt,rr,bb,ol,ot,orr,obb)->{
   if(overlay.getWidth()>0&&overlay.getHeight()>0)position(a,overlay,root);
  });
  TextView title=a.text("Последние координаты автомобиля",18,MainActivity.TEXT);
  title.setPadding(a.dp(6),0,a.dp(6),a.dp(8));root.addView(title);
  TextView status=a.text("Загрузка карты…",13,MainActivity.MUTED);
  root.addView(status);
  LinearLayout area=a.vertical();area.setBackground(a.panel(MainActivity.BG,DesignTokens.CARD));area.setClipToOutline(true);root.addView(area,new LinearLayout.LayoutParams(-1,0,1));
  LinearLayout footer=new LinearLayout(a);footer.setOrientation(LinearLayout.HORIZONTAL);footer.setPadding(0,a.dp(10),0,0);root.addView(footer,new LinearLayout.LayoutParams(-1,-2));
  Button external=a.button("Открыть в браузере",false);footer.addView(external,new LinearLayout.LayoutParams(0,-2,2f));
  external.setOnClickListener(v->browser(a,uri));
  Button close=a.button("Закрыть",false);LinearLayout.LayoutParams closeParams=new LinearLayout.LayoutParams(0,-2,1f);closeParams.leftMargin=a.dp(10);footer.addView(close,closeParams);close.setOnClickListener(v->dialog.dismiss());
  WebView web;
  try{web=new WebView(a);}catch(RuntimeException|LinkageError e){a.notice("WebView недоступен. Откройте карту в браузере.");browser(a,uri);return;}
  web.setBackgroundColor(MainActivity.BG);area.addView(web,new LinearLayout.LayoutParams(-1,-1));
  WebSettings settings=web.getSettings();
  settings.setJavaScriptEnabled(true);
  settings.setDomStorageEnabled(true);
  settings.setAllowFileAccess(false);
  settings.setAllowContentAccess(false);
  settings.setGeolocationEnabled(false);
  settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
  settings.setJavaScriptCanOpenWindowsAutomatically(false);
  settings.setSupportMultipleWindows(false);
  settings.setCacheMode(WebSettings.LOAD_NO_CACHE);
  CookieManager.getInstance().setAcceptThirdPartyCookies(web,false);
  // No JS bridge, no file chooser, no geolocation permission and no external intents from web content.
  final boolean[] closed={false},failed={false};
  Runnable timeout=()->{if(!closed[0]&&status.getVisibility()==View.VISIBLE&&!failed[0])status.setText("Карта загружается долго. Можно открыть её в браузере.");};
  web.setWebViewClient(new WebViewClient(){
   @Override public boolean shouldOverrideUrlLoading(WebView view,WebResourceRequest request){
    return request.isForMainFrame()&&!allowed(request.getUrl());
   }
   @Override public void onPageFinished(WebView view,String url){
    if(!closed[0]&&!failed[0])status.setVisibility(View.GONE);
   }
   private void failure(){
    if(closed[0])return;failed[0]=true;status.setVisibility(View.VISIBLE);
    status.setText("Не удалось загрузить карту. Попробуйте открыть её в браузере.");
   }
   @Override public void onReceivedError(WebView view,WebResourceRequest request,WebResourceError error){if(request.isForMainFrame())failure();}
   @Override public void onReceivedHttpError(WebView view,WebResourceRequest request,WebResourceResponse error){if(request.isForMainFrame())failure();}
   @Override public boolean onRenderProcessGone(WebView view,RenderProcessGoneDetail detail){dialog.dismiss();a.notice("Не удалось отобразить карту. Откройте её повторно или в браузере.");return true;}
  });
  dialog.setContentView(overlay);
  Window window=dialog.getWindow();
  if(window!=null){window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));window.setWindowAnimations(0);window.setGravity(Gravity.TOP|Gravity.LEFT);window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);window.setDimAmount(.55f);window.setStatusBarColor(MainActivity.BG);window.setNavigationBarColor(MainActivity.BG);window.getDecorView().setSystemUiVisibility(a.getWindow().getDecorView().getSystemUiVisibility());if((a.getWindow().getAttributes().flags&WindowManager.LayoutParams.FLAG_SECURE)!=0)window.addFlags(WindowManager.LayoutParams.FLAG_SECURE);}
  a.dialogs.add(dialog);a.vehicleMapDialog=dialog;
  dialog.setOnDismissListener(x->{
   closed[0]=true;a.dialogs.remove(dialog);if(a.vehicleMapDialog==dialog)a.vehicleMapDialog=null;
   status.removeCallbacks(timeout);web.stopLoading();area.removeView(web);web.destroy();
  });
  try{
   dialog.show();
   if(window!=null){window.setLayout(-1,-1);UiInsets.apply(window,overlay,false);}
   overlay.post(()->{if(!closed[0]&&overlay.getWidth()>0&&overlay.getHeight()>0)position(a,overlay,root);});
   status.postDelayed(timeout,15000);
   web.loadUrl(uri.toString());
  }catch(RuntimeException e){if(dialog.isShowing())dialog.dismiss();else{a.dialogs.remove(dialog);a.vehicleMapDialog=null;area.removeView(web);web.destroy();}a.notice("Не удалось открыть карту");}
 }
}
