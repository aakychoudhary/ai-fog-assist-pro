package com.aifogassist.pro;

import android.Manifest;
import android.app.Activity;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.SurfaceTexture;
import android.hardware.camera2.*;
import android.os.Bundle;
import android.os.Handler;
import android.os.HandlerThread;
import android.view.*;
import android.widget.*;
import android.graphics.Color;
import java.io.File;
import java.io.FileOutputStream;
import java.util.*;

public class MainActivity extends Activity implements TextureView.SurfaceTextureListener {
    private TextureView preview;
    private CameraManager manager;
    private CameraDevice camera;
    private CameraCaptureSession session;
    private HandlerThread thread;
    private Handler handler;
    private Spinner cameras;
    private TextView status;
    private String cameraId;
    private SeekBar brightness;
    private View dimmer;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().getDecorView().setSystemUiVisibility(5894 | 1024 | 512);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.BLACK);
        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(12, 8, 12, 8);
        bar.setBackgroundColor(0xff151a22);
        TextView title = new TextView(this); title.setText("AI FOG ASSIST PRO"); title.setTextColor(-1); title.setTextSize(16); title.setPadding(4,0,12,0);
        bar.addView(title);
        cameras = new Spinner(this); bar.addView(cameras, new LinearLayout.LayoutParams(0, 48, 1));
        Button snap = new Button(this); snap.setText("SNAPSHOT"); bar.addView(snap);
        root.addView(bar);
        FrameLayout frame = new FrameLayout(this);
        preview = new TextureView(this); preview.setSurfaceTextureListener(this);
        frame.addView(preview, new FrameLayout.LayoutParams(-1,-1));
        dimmer = new View(this); dimmer.setBackgroundColor(Color.BLACK); dimmer.setAlpha(0f);
        frame.addView(dimmer, new FrameLayout.LayoutParams(-1,-1));
        root.addView(frame, new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout controls = new LinearLayout(this); controls.setGravity(Gravity.CENTER_VERTICAL); controls.setPadding(14,4,14,4); controls.setBackgroundColor(0xff151a22);
        TextView label = new TextView(this); label.setText("Brightness"); label.setTextColor(-1); controls.addView(label);
        brightness = new SeekBar(this); brightness.setMax(100); brightness.setProgress(0);
        controls.addView(brightness, new LinearLayout.LayoutParams(0,48,1));
        status = new TextView(this); status.setTextColor(0xffb8c5d6); status.setText("Waiting for camera"); status.setPadding(12,0,4,0); controls.addView(status);
        root.addView(controls);
        setContentView(root);
        brightness.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar s,int p,boolean u){ dimmer.setAlpha((100-p)/100f*0.65f); }
            public void onStartTrackingTouch(SeekBar s){} public void onStopTrackingTouch(SeekBar s){}
        });
        snap.setOnClickListener(v -> saveSnapshot());
        cameras.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener(){
            public void onItemSelected(AdapterView<?> p, View v,int pos,long id){ Object x=p.getItemAtPosition(pos); if(x instanceof CameraChoice){ cameraId=((CameraChoice)x).id; if(preview.isAvailable()) openCamera(); } }
            public void onNothingSelected(AdapterView<?> p){}
        });
        manager=(CameraManager)getSystemService(CAMERA_SERVICE);
        loadCameras();
    }
    static class CameraChoice { String id,label; CameraChoice(String i,String l){id=i;label=l;} public String toString(){return label;} }
    private void loadCameras(){
        try {
            ArrayList<CameraChoice> list=new ArrayList<>();
            for(String id:manager.getCameraIdList()){
                CameraCharacteristics c=manager.getCameraCharacteristics(id);
                Integer facing=c.get(CameraCharacteristics.LENS_FACING);
                String side=facing==null?"Camera":facing==CameraCharacteristics.LENS_FACING_FRONT?"Front":facing==CameraCharacteristics.LENS_FACING_BACK?"Back":"External";
                list.add(new CameraChoice(id,side+" camera (ID "+id+")"));
            }
            ArrayAdapter<CameraChoice> adapter=new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,list);
            cameras.setAdapter(adapter);
            if(!list.isEmpty()){ cameraId=list.get(0).id; status.setText(list.size()+" camera(s) detected"); }
            else status.setText("No Android camera detected");
        } catch(Exception e){ status.setText("Camera list unavailable: "+e.getMessage()); }
    }
    private void startThread(){thread=new HandlerThread("CameraBackground");thread.start();handler=new Handler(thread.getLooper());}
    private void stopThread(){if(thread!=null){thread.quitSafely();try{thread.join();}catch(InterruptedException ignored){}thread=null;handler=null;}}
    private void openCamera(){
        if(cameraId==null)return;
        if(checkSelfPermission(Manifest.permission.CAMERA)!=PackageManager.PERMISSION_GRANTED){requestPermissions(new String[]{Manifest.permission.CAMERA},10);return;}
        try{
            if(camera!=null){camera.close();camera=null;}
            manager.openCamera(cameraId,new CameraDevice.StateCallback(){
                public void onOpened(CameraDevice c){camera=c;createPreview();}
                public void onDisconnected(CameraDevice c){c.close();camera=null;}
                public void onError(CameraDevice c,int e){c.close();camera=null;runOnUiThread(()->status.setText("Camera error "+e));}
            },handler);
            status.setText("Opening camera "+cameraId+"…");
        }catch(Exception e){status.setText("Cannot open camera: "+e.getMessage());}
    }
    private void createPreview(){
        try{
            SurfaceTexture st=preview.getSurfaceTexture(); if(st==null)return;
            st.setDefaultBufferSize(1280,720);
            Surface surface=new Surface(st);
            CaptureRequest.Builder req=camera.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW);
            req.addTarget(surface);
            camera.createCaptureSession(Collections.singletonList(surface),new CameraCaptureSession.StateCallback(){
                public void onConfigured(CameraCaptureSession s){session=s;try{s.setRepeatingRequest(req.build(),null,handler);runOnUiThread(()->status.setText("Live preview • ID "+cameraId));}catch(Exception e){runOnUiThread(()->status.setText("Preview failed"));}}
                public void onConfigureFailed(CameraCaptureSession s){runOnUiThread(()->status.setText("Camera preview configuration failed"));}
            },handler);
        }catch(Exception e){runOnUiThread(()->status.setText("Preview error: "+e.getMessage()));}
    }
    private void saveSnapshot(){
        if(!preview.isAvailable()){status.setText("No preview to capture");return;}
        Bitmap bmp=preview.getBitmap(); if(bmp==null){status.setText("Snapshot unavailable");return;}
        try{
            File dir=getExternalFilesDir("Snapshots"); if(dir==null)dir=getFilesDir();
            File out=new File(dir,"FogAssist_"+System.currentTimeMillis()+".jpg");
            FileOutputStream fos=new FileOutputStream(out); bmp.compress(Bitmap.CompressFormat.JPEG,92,fos); fos.close(); bmp.recycle();
            status.setText("Saved: "+out.getName());
        }catch(Exception e){status.setText("Save failed: "+e.getMessage());}
    }
    public void onSurfaceTextureAvailable(SurfaceTexture s,int w,int h){if(thread==null)startThread();openCamera();}
    public void onSurfaceTextureSizeChanged(SurfaceTexture s,int w,int h){}
    public boolean onSurfaceTextureDestroyed(SurfaceTexture s){return true;}
    public void onSurfaceTextureUpdated(SurfaceTexture s){}
    @Override public void onRequestPermissionsResult(int r,String[] p,int[] g){super.onRequestPermissionsResult(r,p,g);if(r==10&&g.length>0&&g[0]==PackageManager.PERMISSION_GRANTED)openCamera();else status.setText("Camera permission is required");}
    @Override protected void onResume(){super.onResume();if(thread==null)startThread();if(preview!=null&&preview.isAvailable())openCamera();}
    @Override protected void onPause(){if(session!=null){session.close();session=null;}if(camera!=null){camera.close();camera=null;}stopThread();super.onPause();}
}
