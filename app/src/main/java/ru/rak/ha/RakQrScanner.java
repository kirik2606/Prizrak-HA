package ru.rak.ha;

import android.app.Dialog;
import android.content.pm.PackageManager;
import android.hardware.Camera;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;
import com.google.zxing.BinaryBitmap;
import com.google.zxing.PlanarYUVLuminanceSource;
import com.google.zxing.qrcode.QRCodeReader;
import com.google.zxing.common.HybridBinarizer;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/** Foreground-only camera. Decode locally; never save, upload, or log frames or invitations. */
@SuppressWarnings("deprecation")
final class RakQrScanner implements SurfaceHolder.Callback, Camera.PreviewCallback, AutoCloseable {
    static final int REQUEST_CAMERA=85;
    private static final int PIXEL_LIMIT=2500000;
    final MainActivity a;
    final Consumer<String> result;
    private Camera camera;
    private Dialog dialog;
    private volatile boolean closed;
    private final AtomicBoolean decoding=new AtomicBoolean();
    private int width,height;
    RakQrScanner(MainActivity a,Consumer<String> result){this.a=a;this.result=result;}
    void show(){
        if(!a.resumed||a.gate.locked||!a.granted(android.Manifest.permission.CAMERA))return;
        LinearLayout content=a.vertical();
        content.addView(a.text("Наведите камеру на QR из настроек интеграции RAK HA. Изображение не сохраняется.",14,MainActivity.MUTED));
        SurfaceView preview=new SurfaceView(a);preview.setSecure(true);
        content.addView(preview,new LinearLayout.LayoutParams(-1,a.dp(280)));
        preview.getHolder().addCallback(this);
        dialog=new UiDialog(a).setTitle("Сканировать QR-приглашение").setView(content).setNegativeButton("Отмена",null).show();
        if(dialog.getWindow()!=null)dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        Dialog owned=dialog;
        dialog.setOnDismissListener(d->{a.dialogs.remove(owned);close();});
    }
    @Override public void surfaceCreated(SurfaceHolder holder){
        if(closed||!a.resumed||a.gate.locked||!a.granted(android.Manifest.permission.CAMERA))return;
        try{
            int id=-1;Camera.CameraInfo info=new Camera.CameraInfo();
            for(int i=0;i<Camera.getNumberOfCameras();i++){Camera.getCameraInfo(i,info);if(info.facing==Camera.CameraInfo.CAMERA_FACING_BACK){id=i;break;}}
            if(id<0)throw new IllegalStateException("Back camera unavailable");
            camera=Camera.open(id);
            Camera.Parameters params=camera.getParameters();
            Camera.Size best=null;
            for(Camera.Size size:params.getSupportedPreviewSizes()){
                long pixels=(long)size.width*size.height;
                if(pixels>0&&pixels<=PIXEL_LIMIT&&(best==null||pixels> (long)best.width*best.height))best=size;
            }
            if(best==null)throw new IllegalStateException("Camera preview size");
            params.setPreviewSize(best.width,best.height);
            params.setPreviewFormat(android.graphics.ImageFormat.NV21);
            if(params.getSupportedFocusModes().contains(Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE))
                params.setFocusMode(Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE);
            camera.setParameters(params);width=best.width;height=best.height;
            Camera.getCameraInfo(id,info);
            int rotation=a.getWindowManager().getDefaultDisplay().getRotation();
            int degrees=rotation==android.view.Surface.ROTATION_90?90:rotation==android.view.Surface.ROTATION_180?180:rotation==android.view.Surface.ROTATION_270?270:0;
            camera.setDisplayOrientation((info.orientation-degrees+360)%360);
            camera.setPreviewDisplay(holder);camera.setPreviewCallback(this);camera.startPreview();
        }catch(Exception e){a.notice("Камера недоступна. Можно ввести содержимое QR вручную.");close();}
    }
    @Override public void surfaceChanged(SurfaceHolder h,int format,int w,int z){}
    @Override public void surfaceDestroyed(SurfaceHolder h){release();}
    @Override public void onPreviewFrame(byte[] data,Camera source){
        int w=width,h=height,n=w*h;
        if(closed||data==null||n<=0||n>PIXEL_LIMIT||data.length<n||!decoding.compareAndSet(false,true))return;
        byte[] luminance=Arrays.copyOf(data,n);
        new Thread(()->{
            try{
                String qr=decode(luminance,w,h);
                if(qr!=null&&qr.length()<=8192)cui(()->{if(!closed&&a.resumed&&!a.gate.locked&&"cloud_settings".equals(a.page)){close();result.accept(qr);}});
            }catch(Exception ignored){}finally{Arrays.fill(luminance,(byte)0);decoding.set(false);}
        },"rak-qr-decode").start();
    }
    static String decode(byte[] luminance,int w,int h)throws Exception{
        if(w<=0||h<=0||(long)w*h>PIXEL_LIMIT||luminance.length<(long)w*h)throw new IllegalArgumentException();
        PlanarYUVLuminanceSource src=new PlanarYUVLuminanceSource(luminance,w,h,0,0,w,h,false);
        return new QRCodeReader().decode(new BinaryBitmap(new HybridBinarizer(src))).getText();
    }
    private void cui(Runnable r){a.runOnUiThread(r);}
    private void release(){Camera old=camera;camera=null;if(old!=null){try{old.setPreviewCallback(null);old.stopPreview();}catch(Exception ignored){}old.release();}}
    @Override public void close(){if(closed)return;closed=true;release();Dialog old=dialog;dialog=null;if(old!=null)old.dismiss();}
}
