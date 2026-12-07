package ru.rak.ha;

import android.app.Dialog;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.view.Window;
import android.widget.Button;
import android.widget.LinearLayout;
import com.yandex.mapkit.MapKitFactory;
import com.yandex.mapkit.geometry.Point;
import com.yandex.mapkit.map.CameraPosition;
import com.yandex.mapkit.mapview.MapView;
import com.yandex.runtime.image.ImageProvider;

/** A single coordinate snapshot. No location layer, polling or tracking. */
final class VehicleMap {
 private static boolean keySet;
 static boolean configured(){return !BuildConfig.YANDEX_MAPKIT_API_KEY.isEmpty();}
 static double[] coordinates(String lat,String lon){
  try{
   double x=Double.parseDouble(lat),y=Double.parseDouble(lon);
   if(!Double.isFinite(x)||!Double.isFinite(y)||Math.abs(x)>90||Math.abs(y)>180)return null;
   return new double[]{x,y};
  }catch(NumberFormatException|NullPointerException e){return null;}
 }
 static void open(MainActivity a,double[] coords){
  if(!configured()||coords==null||!a.resumed||a.gate==null||a.gate.locked)return;
  new UiDialog(a).setTitle("Яндекс Карта").setMessage("Для загрузки карты Яндексу будут доступны область карты и технические данные SDK. Метка показывает последние полученные координаты автомобиля, не его положение в реальном времени.").setNegativeButton("Отмена",null).setPositiveButton("Открыть",(d,k)->show(a,coords)).show();
 }
 private static void show(MainActivity a,double[] coords){
  if(!a.resumed||a.isFinishing()||a.gate==null||a.gate.locked)return;
  Dialog dialog=new Dialog(a);
  MapView view=null;boolean started=false;
  try{
   if(!keySet){MapKitFactory.setApiKey(BuildConfig.YANDEX_MAPKIT_API_KEY);keySet=true;}
   MapKitFactory.initialize(a.getApplicationContext());
   dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
   LinearLayout root=a.vertical();
   root.setBackgroundColor(MainActivity.PANEL);
   root.setPadding(a.dp(12),a.dp(12),a.dp(12),a.dp(12));
   root.addView(a.text("Последние координаты автомобиля",18,MainActivity.TEXT));
   view=new MapView(a);
   root.addView(view,new LinearLayout.LayoutParams(-1,0,1));
   Button close=a.button("Закрыть",false);root.addView(close);close.setOnClickListener(v->dialog.dismiss());
   dialog.setContentView(root);
   Window window=dialog.getWindow();
   if(window!=null){window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));window.setWindowAnimations(0);}
   final MapView mapView=view;
   a.dialogs.add(dialog);
   a.vehicleMapDialog=dialog;
   dialog.setOnDismissListener(x->{a.dialogs.remove(dialog);if(a.vehicleMapDialog==dialog)a.vehicleMapDialog=null;mapView.onStop();MapKitFactory.getInstance().onStop();});
   MapKitFactory.getInstance().onStart();started=true;view.onStart();
   dialog.show();
   if(window!=null)window.setLayout(Math.min(a.dp(640),a.getResources().getDisplayMetrics().widthPixels-a.dp(24)),Math.min(a.dp(600),a.getResources().getDisplayMetrics().heightPixels-a.dp(100)));
   Point point=new Point(coords[0],coords[1]);
   com.yandex.mapkit.map.Map map=view.getMapWindow().getMap();
   map.move(new CameraPosition(point,16f,0f,0f));
   map.getMapObjects().addPlacemark(point,ImageProvider.fromResource(a,R.drawable.ic_map_pin));
  }catch(RuntimeException|LinkageError e){
   if(dialog.isShowing())dialog.dismiss();else{
    a.dialogs.remove(dialog);if(a.vehicleMapDialog==dialog)a.vehicleMapDialog=null;
    if(started){if(view!=null)view.onStop();MapKitFactory.getInstance().onStop();}
   }
   a.notice("Не удалось открыть карту");
  }
 }
}
