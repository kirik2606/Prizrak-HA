package ru.rak.ha;

import android.annotation.SuppressLint;
import android.app.Dialog;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.net.Uri;
import android.view.View;
import android.view.Window;
import android.webkit.*;
import android.widget.Button;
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
 @SuppressLint("SetJavaScriptEnabled")
 private static void show(MainActivity a,Uri uri){
  if(!a.resumed||a.isFinishing()||a.gate==null||a.gate.locked||a.vehicleMapDialog!=null)return;
  Dialog dialog=new Dialog(a);
  dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
  LinearLayout root=a.vertical();
  root.setBackgroundColor(MainActivity.PANEL);
  root.setPadding(a.dp(8),a.dp(8),a.dp(8),a.dp(8));
  TextView title=a.text("Последние координаты автомобиля",18,MainActivity.TEXT);
  title.setPadding(a.dp(4),0,a.dp(4),a.dp(8));root.addView(title);
  TextView status=a.text("Загрузка карты…",13,MainActivity.MUTED);
  root.addView(status);
  LinearLayout area=a.vertical();root.addView(area,new LinearLayout.LayoutParams(-1,0,1));
  LinearLayout footer=new LinearLayout(a);footer.setOrientation(LinearLayout.HORIZONTAL);footer.setPadding(0,a.dp(10),0,0);root.addView(footer,new LinearLayout.LayoutParams(-1,-2));
  Button external=a.button("Открыть в браузере",false);footer.addView(external,new LinearLayout.LayoutParams(0,-2,2f));
  external.setOnClickListener(v->browser(a,uri));
  Button close=a.button("Закрыть",false);LinearLayout.LayoutParams closeParams=new LinearLayout.LayoutParams(0,-2,1f);closeParams.leftMargin=a.dp(10);footer.addView(close,closeParams);close.setOnClickListener(v->dialog.dismiss());
  WebView web;
  try{web=new WebView(a);}catch(RuntimeException|LinkageError e){a.notice("WebView недоступен. Откройте карту в браузере.");browser(a,uri);return;}
  area.addView(web,new LinearLayout.LayoutParams(-1,-1));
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
  dialog.setContentView(root);
  Window window=dialog.getWindow();
  if(window!=null){window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));window.setWindowAnimations(0);}
  a.dialogs.add(dialog);a.vehicleMapDialog=dialog;
  dialog.setOnDismissListener(x->{
   closed[0]=true;a.dialogs.remove(dialog);if(a.vehicleMapDialog==dialog)a.vehicleMapDialog=null;
   status.removeCallbacks(timeout);web.stopLoading();area.removeView(web);web.destroy();
  });
  try{
   dialog.show();
   if(window!=null){
    // Use the available activity bounds, not a fixed phone-size height cap.
    int width=a.getWindow().getDecorView().getWidth(),height=a.getWindow().getDecorView().getHeight();
    android.util.DisplayMetrics metrics=a.getResources().getDisplayMetrics();
    if(width<=0)width=metrics.widthPixels;if(height<=0)height=metrics.heightPixels;
    window.setLayout(Math.max(a.dp(160),width-a.dp(12)),Math.max(a.dp(160),height-a.dp(24)));
   }
   status.postDelayed(timeout,15000);
   web.loadUrl(uri.toString());
  }catch(RuntimeException e){if(dialog.isShowing())dialog.dismiss();else{a.dialogs.remove(dialog);a.vehicleMapDialog=null;area.removeView(web);web.destroy();}a.notice("Не удалось открыть карту");}
 }
}
