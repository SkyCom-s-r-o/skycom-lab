package sk.skycom.roadvision;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.*;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.widget.*;
import androidx.activity.ComponentActivity;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.camera.core.*;
import androidx.camera.lifecycle.ProcessCameraProvider;
import androidx.core.content.ContextCompat;
import java.io.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

public final class MainActivity extends ComponentActivity {
    final ExecutorService worker=Executors.newSingleThreadExecutor();
    final AtomicBoolean pendingUi=new AtomicBoolean();
    volatile RoadEngine engine; volatile boolean road=true,objects=true,signs=true,nnapi=false,active=false,closed=false,loading=false;
    volatile float threshold=.35f; volatile int generation=0;
    ImageView analyzed; TextView status; Button start,stop,video,photo,importModel; CheckBox roadBox,objBox,signBox,nnBox;
    ProcessCameraProvider provider; Bitmap displayed;
    File roadFile,signFile; volatile boolean signReady=false;
    final ActivityResultLauncher<String> permission=registerForActivityResult(new ActivityResultContracts.RequestPermission(),ok->{if(ok)startCamera();else message("Kamera nepovolená.");});
    final ActivityResultLauncher<String[]> photoPicker=registerForActivityResult(new ActivityResultContracts.OpenDocument(),u->{if(u!=null)analyzePhoto(u);});
    final ActivityResultLauncher<String[]> videoPicker=registerForActivityResult(new ActivityResultContracts.OpenDocument(),u->{if(u!=null)analyzeVideo(u);});
    final ActivityResultLauncher<String[]> modelPicker=registerForActivityResult(new ActivityResultContracts.OpenDocument(),u->{if(u!=null)loadExternal(u);});
    @Override public void onCreate(Bundle b){
        super.onCreate(b);getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);getWindow().setStatusBarColor(0xff0b1220);getWindow().setNavigationBarColor(0xff0b1220);
        LinearLayout root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);root.setBackgroundColor(0xff0b1220);root.setPadding(dp(12),dp(10),dp(12),dp(8));
        if(android.os.Build.VERSION.SDK_INT>=30)root.setOnApplyWindowInsetsListener((v,insets)->{android.graphics.Insets a=insets.getInsets(WindowInsets.Type.systemBars());v.setPadding(dp(12)+a.left,dp(10)+a.top,dp(12)+a.right,dp(8)+a.bottom);return insets;});
        TextView title=text("SKYCOM Road Vision · Native 0.1",22,0xff42e1c0);root.addView(title);
        TextView warning=text("Výskumný prototyp, nie ADAS. Obsluha iba spolujazdcom alebo pri státí.",12,0xffe6c180);root.addView(warning);
        LinearLayout bar=row();start=button("Kamera",v->requestCamera());stop=button("Stop",v->stopSource());photo=button("Foto",v->{stopSource();photoPicker.launch(new String[]{"image/*"});});video=button("Video",v->{stopSource();videoPicker.launch(new String[]{"video/*"});});
        for(Button bt:new Button[]{start,stop,photo,video})bar.addView(bt,new LinearLayout.LayoutParams(0,dp(48),1));root.addView(bar);
        analyzed=new ImageView(this);analyzed.setScaleType(ImageView.ScaleType.FIT_CENTER);analyzed.setBackgroundColor(0xff050910);root.addView(analyzed,new LinearLayout.LayoutParams(-1,0,1));
        ScrollView scroll=new ScrollView(this);LinearLayout cfg=new LinearLayout(this);cfg.setOrientation(LinearLayout.VERTICAL);scroll.addView(cfg);
        LinearLayout toggles=row();roadBox=check("Pruhy",true,v->road=v);objBox=check("Vozidlá",true,v->objects=v);signBox=check("Značky",true,v->signs=v);toggles.addView(roadBox);toggles.addView(objBox);toggles.addView(signBox);cfg.addView(toggles);
        nnBox=check("Skúsiť NNAPI (experiment, nie potvrdená NPU)",false,v->{nnapi=v;stopSource();loadModels();});cfg.addView(nnBox);
        TextView th=text("Prah: 35 %",13,0xffa3b4c8);cfg.addView(th);SeekBar seek=new SeekBar(this);seek.setMax(80);seek.setProgress(25);seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){public void onProgressChanged(SeekBar s,int p,boolean u){threshold=(p+10)/100f;th.setText("Prah: "+(p+10)+" %");}public void onStartTrackingTouch(SeekBar s){}public void onStopTrackingTouch(SeekBar s){}});cfg.addView(seek);
        importModel=button("Importovať vlastný ONNX značiek",v->{stopSource();modelPicker.launch(new String[]{"application/octet-stream","application/onnx","*/*"});});cfg.addView(importModel);
        status=text("Načítavam lokálne modely…",13,0xffe8f0fa);cfg.addView(status);
        root.addView(scroll,new LinearLayout.LayoutParams(-1,dp(240)));setContentView(root);
        roadFile=new File(getFilesDir(),"yolop.onnx");signFile=new File(getFilesDir(),"signs.onnx");
        loadModels();
    }
    interface Change{void set(boolean v);}
    int dp(int x){return Math.round(x*getResources().getDisplayMetrics().density);}
    TextView text(String s,int size,int color){TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(color);return t;}
    LinearLayout row(){LinearLayout r=new LinearLayout(this);r.setGravity(Gravity.CENTER_VERTICAL);return r;}
    Button button(String t,View.OnClickListener l){Button b=new Button(this);b.setText(t);b.setAllCaps(false);b.setTextSize(13);b.setOnClickListener(l);return b;}
    CheckBox check(String t,boolean b,Change change){CheckBox x=new CheckBox(this);x.setText(t);x.setTextSize(13);x.setChecked(b);x.setOnCheckedChangeListener((v,z)->change.set(z));return x;}
    void message(String s){if(!closed)runOnUiThread(()->{if(!closed)status.setText(s);});}
    void buttons(){boolean ready=engine!=null&&!loading&&!closed;start.setEnabled(ready&&!active);photo.setEnabled(ready&&!active);video.setEnabled(ready&&!active);stop.setEnabled(active);importModel.setEnabled(ready&&!active);nnBox.setEnabled(ready&&!active);}
    void copyAsset(String name,File dest)throws Exception{
        if(dest.isFile()&&dest.length()>1024)return;
        File tmp=new File(dest.getParentFile(),dest.getName()+".tmp");
        try(InputStream in=getAssets().open(name);OutputStream out=new FileOutputStream(tmp)){copy(in,out,150L*1024*1024);}
        if(!tmp.renameTo(dest))throw new IOException("Cannot install asset");
    }
    static void copy(InputStream in,OutputStream out,long max)throws Exception{if(in==null)throw new IOException("File unavailable");byte[] b=new byte[65536];long total=0;int n;while((n=in.read(b))!=-1){total+=n;if(total>max)throw new IOException("File too large");out.write(b,0,n);}}
    void loadModels(){if(loading||closed)return;loading=true;buttons();final boolean accel=nnapi;worker.execute(()->{
        RoadEngine next=null;
        try{message("Načítavam YOLOP…");copyAsset("yolop.onnx",roadFile);next=new RoadEngine();next.loadRoad(roadFile.getAbsolutePath(),accel);
            String signStatus;
            try{copyAsset("signs.onnx",signFile);next.loadSigns(signFile.getAbsolutePath(),accel);signReady=true;signStatus="Model značiek pripravený.";}catch(Exception e){signReady=false;signStatus="Značky: "+e.getMessage()+" · importuj kompatibilný ONNX.";}
            RoadEngine old=engine;engine=next;next=null;if(old!=null)old.close();message("Pripravené · "+signStatus+"\nNNAPI je voliteľné; NPU/GPU sa nepotvrdzuje.");
        }catch(Exception e){if(next!=null)try{next.close();}catch(Exception ignored){}message("Model: "+e.getMessage());}
        finally{loading=false;runOnUiThread(()->{if(!closed)buttons();});}
    });}
    void requestCamera(){if(ContextCompat.checkSelfPermission(this,Manifest.permission.CAMERA)==PackageManager.PERMISSION_GRANTED)startCamera();else permission.launch(Manifest.permission.CAMERA);}
    void startCamera(){if(active||loading||engine==null||closed)return;active=true;int token=++generation;buttons();
        var future=ProcessCameraProvider.getInstance(this);
        future.addListener(()->{if(closed||token!=generation)return;try{provider=future.get();provider.unbindAll();ImageAnalysis analysis=new ImageAnalysis.Builder().setTargetResolution(new android.util.Size(1280,720)).setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888).build();
            analysis.setAnalyzer(worker,proxy->{try{if(closed||!active||token!=generation)return;Bitmap src=proxy.toBitmap();int rotate=proxy.getImageInfo().getRotationDegrees();if(rotate!=0){Matrix matrix=new Matrix();matrix.postRotate(rotate);Bitmap rotated=Bitmap.createBitmap(src,0,0,src.getWidth(),src.getHeight(),matrix,true);if(rotated!=src)src.recycle();src=rotated;}process(src,token);}catch(Exception e){sourceError(token,e);}finally{proxy.close();}});
            provider.bindToLifecycle(this,CameraSelector.DEFAULT_BACK_CAMERA,analysis);message("Kamera aktívna · spracovanie najnovšej snímky.");
        }catch(Exception e){sourceError(token,e);}},ContextCompat.getMainExecutor(this));
    }
    void process(Bitmap src,int token)throws Exception{
        try{if(token!=generation||closed)return;RoadEngine local=engine;if(local==null)throw new IllegalStateException("Model not ready");RoadEngine.Result r=local.infer(src,road,objects,signs,threshold);
            if(token!=generation||closed||!pendingUi.compareAndSet(false,true)){r.image.recycle();return;}
            runOnUiThread(()->{try{if(token!=generation||closed){r.image.recycle();return;}Bitmap old=displayed;displayed=r.image;analyzed.setImageBitmap(displayed);if(old!=null)old.recycle();status.setText(r.status);}finally{pendingUi.set(false);}});
        }finally{src.recycle();}
    }
    void sourceError(int token,Exception e){runOnUiThread(()->{if(token==generation&&!closed){stopSource();status.setText("Analýza: "+e.getMessage());}});}
    void stopSource(){active=false;generation++;if(provider!=null)provider.unbindAll();if(!closed)buttons();}
    void analyzePhoto(Uri uri){if(loading||engine==null)return;active=true;int token=++generation;buttons();worker.execute(()->{
        try{ImageDecoder.Source s=ImageDecoder.createSource(getContentResolver(),uri);Bitmap b=ImageDecoder.decodeBitmap(s,(d,info,source)->{d.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);int max=Math.max(info.getSize().getWidth(),info.getSize().getHeight());if(max>1280)d.setTargetSampleSize((int)Math.ceil(max/1280.0));});process(b,token);}catch(Exception e){sourceError(token,e);}finally{finishSource(token);}
    });}
    void analyzeVideo(Uri uri){if(loading||engine==null)return;active=true;int token=++generation;buttons();worker.execute(()->{
        try(MediaMetadataRetriever retriever=new MediaMetadataRetriever()){retriever.setDataSource(this,uri);long duration=Long.parseLong(retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION));long at=0;while(token==generation&&!closed&&at<duration){Bitmap b=retriever.getFrameAtTime(at*1000,MediaMetadataRetriever.OPTION_CLOSEST);if(b==null)throw new IOException("Video frame unavailable");int max=Math.max(b.getWidth(),b.getHeight());if(max>1280){Bitmap resized=Bitmap.createScaledBitmap(b,Math.max(1,Math.round(b.getWidth()*1280f/max)),Math.max(1,Math.round(b.getHeight()*1280f/max)),true);if(resized!=b)b.recycle();b=resized;}process(b,token);at+=250;}}catch(Exception e){sourceError(token,e);}finally{finishSource(token);}
    });}
    void finishSource(int token){runOnUiThread(()->{if(!closed&&token==generation){active=false;buttons();}});}
    void loadExternal(Uri uri){if(loading||engine==null)return;loading=true;buttons();worker.execute(()->{
        File tmp=new File(getFilesDir(),"imported-signs.onnx");try(InputStream in=getContentResolver().openInputStream(uri);OutputStream out=new FileOutputStream(tmp)){copy(in,out,100L*1024*1024);}
        catch(Exception e){message("Import: "+e.getMessage());loading=false;runOnUiThread(()->{if(!closed)buttons();});return;}
        try{try(RoadEngine validation=new RoadEngine()){validation.loadSigns(tmp.getAbsolutePath(),false);}java.nio.file.Files.move(tmp.toPath(),signFile.toPath(),java.nio.file.StandardCopyOption.REPLACE_EXISTING);engine.loadSigns(signFile.getAbsolutePath(),nnapi);signReady=true;message("Vlastný ONNX model značiek načítaný.");}catch(Exception e){message("Import: "+e.getMessage());}finally{loading=false;runOnUiThread(()->{if(!closed)buttons();});}
    });}
    @Override protected void onStop(){super.onStop();stopSource();}
    @Override protected void onDestroy(){closed=true;active=false;generation++;if(provider!=null)provider.unbindAll();worker.execute(()->{try{if(engine!=null)engine.close();}catch(Exception ignored){}});worker.shutdown();if(displayed!=null)displayed.recycle();super.onDestroy();}
}
