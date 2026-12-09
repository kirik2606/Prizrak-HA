package ru.rak.ha;

import android.app.Dialog;
import android.hardware.Camera;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.FrameLayout;
import android.view.Gravity;
import android.view.View;
import com.google.zxing.DecodeHintType;
import com.google.zxing.ReaderException;
import com.google.zxing.common.GlobalHistogramBinarizer;
import java.util.EnumMap;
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
    private int width,height,displayRotation;
    private PreviewFrame frame;
    private boolean manualFocus;
    private long lastFocus;
    private static final long FOCUS_INTERVAL=1800;

    /** Fit the camera buffer in the available window, never stretch it. */
    static int[] fit(int availableW,int availableH,int cameraW,int cameraH){
        if(availableW<=0||availableH<=0||cameraW<=0||cameraH<=0)return new int[]{0,0};
        double scale=Math.min((double)availableW/cameraW,(double)availableH/cameraH);
        return new int[]{Math.max(1,(int)Math.round(cameraW*scale)),Math.max(1,(int)Math.round(cameraH*scale))};
    }
    private final class PreviewFrame extends FrameLayout {
        final SurfaceView surface;
        PreviewFrame(){super(a);setBackgroundColor(android.graphics.Color.BLACK);surface=new SurfaceView(a);surface.setSecure(true);addView(surface,new FrameLayout.LayoutParams(-1,-1,Gravity.CENTER));}
        @Override protected void onMeasure(int ws,int hs){
            super.onMeasure(ws,hs);
            int cw=width>0?width:4,ch=height>0?height:3;
            if(displayRotation%180!=0){int tmp=cw;cw=ch;ch=tmp;}
            int[] size=fit(getMeasuredWidth(),getMeasuredHeight(),cw,ch);
            surface.measure(View.MeasureSpec.makeMeasureSpec(size[0],View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(size[1],View.MeasureSpec.EXACTLY));
        }
        @Override protected void onLayout(boolean changed,int l,int t,int r,int b){
            int sw=surface.getMeasuredWidth(),sh=surface.getMeasuredHeight();int x=(r-l-sw)/2,y=(b-t-sh)/2;
            surface.layout(x,y,x+sw,y+sh);
        }
    }
    RakQrScanner(MainActivity a,Consumer<String> result){this.a=a;this.result=result;}
    void show(){
        if(!a.resumed||a.gate.locked||!a.granted(android.Manifest.permission.CAMERA))return;
        LinearLayout content=a.vertical();
        content.addView(a.text("Поместите весь QR в кадр, без бликов. Коснитесь изображения для фокусировки. Кадры не сохраняются.",14,MainActivity.MUTED));
        frame=new PreviewFrame();
        LinearLayout.LayoutParams cameraArea=new LinearLayout.LayoutParams(-1,0,1);cameraArea.topMargin=a.dp(DesignTokens.GAP);
        content.addView(frame,cameraArea);
        frame.surface.getHolder().addCallback(this);
        frame.surface.setContentDescription("Камера QR · фокусировка");
        frame.surface.setOnClickListener(v->focus(true));
        dialog=new UiDialog(a).setTitle("Сканировать QR-приглашение").setFixedView(content).setNegativeButton("Отмена",null).show();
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
            java.util.List<String> modes=params.getSupportedFocusModes();
            manualFocus=false;
            if(modes!=null){
                if(modes.contains(Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE))params.setFocusMode(Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE);
                else if(modes.contains(Camera.Parameters.FOCUS_MODE_CONTINUOUS_VIDEO))params.setFocusMode(Camera.Parameters.FOCUS_MODE_CONTINUOUS_VIDEO);
                else if(modes.contains(Camera.Parameters.FOCUS_MODE_AUTO)){params.setFocusMode(Camera.Parameters.FOCUS_MODE_AUTO);manualFocus=true;}
            }
            camera.setParameters(params);width=best.width;height=best.height;
            Camera.getCameraInfo(id,info);
            int rotation=a.getWindowManager().getDefaultDisplay().getRotation();
            int degrees=rotation==android.view.Surface.ROTATION_90?90:rotation==android.view.Surface.ROTATION_180?180:rotation==android.view.Surface.ROTATION_270?270:0;
            displayRotation=(info.orientation-degrees+360)%360;
            camera.setDisplayOrientation(displayRotation);
            if(frame!=null)frame.requestLayout();
            camera.setPreviewDisplay(holder);camera.setPreviewCallback(this);camera.startPreview();focus(false);
        }catch(Exception e){a.notice("Камера недоступна. Можно ввести содержимое QR вручную.");close();}
    }
    private void focus(boolean requested){
        Camera current=camera;if(current==null||closed||(!manualFocus&&!requested))return;
        long now=android.os.SystemClock.elapsedRealtime();
        if(!requested&&now-lastFocus<FOCUS_INTERVAL)return;
        lastFocus=now;
        try{current.cancelAutoFocus();current.autoFocus((ok,source)->{if(!closed&&camera==source&&!manualFocus)try{source.cancelAutoFocus();}catch(RuntimeException ignored){}});}catch(RuntimeException ignored){}
    }
    @Override public void surfaceChanged(SurfaceHolder h,int format,int w,int z){}
    @Override public void surfaceDestroyed(SurfaceHolder h){release();}
    @Override public void onPreviewFrame(byte[] data,Camera source){
        if(source!=camera||closed)return;
        focus(false);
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
        EnumMap<DecodeHintType,Object> hints=new EnumMap<>(DecodeHintType.class);
        hints.put(DecodeHintType.TRY_HARDER,Boolean.TRUE);
        QRCodeReader reader=new QRCodeReader();
        try{return reader.decode(new BinaryBitmap(new HybridBinarizer(src)),hints).getText();}
        catch(ReaderException first){reader.reset();}
        try{return reader.decode(new BinaryBitmap(new HybridBinarizer(src.invert())),hints).getText();}
        catch(ReaderException second){reader.reset();}
        return reader.decode(new BinaryBitmap(new GlobalHistogramBinarizer(src)),hints).getText();
    }
    private void cui(Runnable r){a.runOnUiThread(r);}
    private void release(){Camera old=camera;camera=null;if(old!=null){try{old.setPreviewCallback(null);old.stopPreview();}catch(Exception ignored){}old.release();}}
    @Override public void close(){if(closed)return;closed=true;release();Dialog old=dialog;dialog=null;if(old!=null)old.dismiss();}
}
