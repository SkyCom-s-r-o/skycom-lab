package sk.skycom.roadvision;

import android.Manifest;
import android.content.pm.PackageManager;
import android.graphics.*;
import android.os.Bundle;
import android.speech.tts.TextToSpeech;
import android.view.*;
import android.widget.*;
import androidx.activity.ComponentActivity;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.camera.core.*;
import androidx.camera.lifecycle.ProcessCameraProvider;
import androidx.camera.view.PreviewView;
import androidx.core.content.ContextCompat;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

public final class VehicleActivity extends ComponentActivity {
    final ExecutorService worker=Executors.newSingleThreadExecutor();
    final AtomicBoolean wanted=new AtomicBoolean(),busy=new AtomicBoolean();
    volatile boolean closed=false,ready=false,active=false,auto=true,preferGpu=true;
    volatile int generation=0; long lastScan=0;
    VehicleClassifier classifier;
    ProcessCameraProvider provider; Preview preview; ImageAnalysis analysis;
    PreviewView view; ImageView photo; Bitmap displayed;
    TextView title,detail,status; Button scan,again,speak,stop; CheckBox gpuBox,autoBox,voiceBox;
    TextToSpeech tts; boolean speechReady=false;
    String spoken="",lastSpoken=""; long lastSpeech=0;
    final ActivityResultLauncher<String> permission=registerForActivityResult(new ActivityResultContracts.RequestPermission(),ok->{if(ok)camera();else status.setText("Kamera nepovolená.");});
    final ActivityResultLauncher<String[]> picker=registerForActivityResult(new ActivityResultContracts.OpenDocument(),u->{if(u==null||!ready||!busy.compareAndSet(false,true))return;int token=generation;buttons();worker.execute(()->{try{Bitmap b=ImageDecoder.decodeBitmap(ImageDecoder.createSource(getContentResolver(),u),(d,i,src)->{d.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);int n=Math.max(i.getSize().getWidth(),i.getSize().getHeight());if(n>1600)d.setTargetSampleSize((int)Math.ceil(n/1600.0));});classify(b,token);}catch(Exception e){failure(e,token);}finally{done();}});});
    int dp(int x){return Math.round(x*getResources().getDisplayMetrics().density);}
    TextView text(String t,int size,int color){TextView v=new TextView(this);v.setText(t);v.setTextSize(size);v.setTextColor(color);return v;}
    Button button(String t,View.OnClickListener l){Button b=new Button(this);b.setText(t);b.setAllCaps(false);b.setOnClickListener(l);return b;}
    @Override public void onCreate(Bundle b){
        super.onCreate(b);
        LinearLayout root=new LinearLayout(this);root.setOrientation(1);root.setBackgroundColor(0xff0b1220);root.setPadding(dp(12),dp(10),dp(12),dp(10));
        if(android.os.Build.VERSION.SDK_INT>=30)root.setOnApplyWindowInsetsListener((v,i)->{android.graphics.Insets a=i.getInsets(WindowInsets.Type.systemBars());v.setPadding(dp(12)+a.left,dp(10)+a.top,dp(12)+a.right,dp(10)+a.bottom);return i;});
        root.addView(text("Vehicle Intelligence",24,0xff42e1c0));root.addView(text("Zaparkované vozidlo · bez EČV a GPS. Vyplň autom stred obrazu; skúšaj pri státí.",13,0xffa3b4c8));
        FrameLayout stage=new FrameLayout(this);view=new PreviewView(this);view.setImplementationMode(PreviewView.ImplementationMode.COMPATIBLE);view.setScaleType(PreviewView.ScaleType.FIT_CENTER);stage.addView(view,new FrameLayout.LayoutParams(-1,-1));
        View reticle=new View(this){final Paint p=new Paint(3);protected void onDraw(Canvas c){p.setColor(0xff42e1c0);p.setStrokeWidth(dp(2));p.setStyle(Paint.Style.STROKE);float n=Math.min(getWidth(),getHeight())*.7f;c.drawRect((getWidth()-n)/2,(getHeight()-n)/2,(getWidth()+n)/2,(getHeight()+n)/2,p);}};stage.addView(reticle,new FrameLayout.LayoutParams(-1,-1));root.addView(stage,new LinearLayout.LayoutParams(-1,0,2));
        LinearLayout bar=new LinearLayout(this);scan=button("Identifikovať",v->{wanted.set(true);status.setText("Čakám na snímku…");});again=button("Kamera",v->request());stop=button("Stop",v->stopCamera());Button file=button("Fotka",v->{stopCamera();picker.launch(new String[]{"image/*"});});for(Button x:new Button[]{again,scan,stop,file})bar.addView(x,new LinearLayout.LayoutParams(0,dp(48),1));root.addView(bar);
        photo=new ImageView(this);photo.setScaleType(ImageView.ScaleType.FIT_CENTER);root.addView(photo,new LinearLayout.LayoutParams(-1,0,1));
        ScrollView scroll=new ScrollView(this);LinearLayout info=new LinearLayout(this);info.setOrientation(1);scroll.addView(info);
        title=text("Namier kameru na auto",24,0xffe8f0fa);info.addView(title);detail=text("Modelové obdobie nie je presný rok výroby.",14,0xffa3b4c8);info.addView(detail);
        speak=button("Povedz mi o aute",v->say(true));info.addView(speak);
        autoBox=new CheckBox(this);autoBox.setText("Automatické rozpoznávanie každé 2 s");autoBox.setChecked(true);autoBox.setOnCheckedChangeListener((v,on)->auto=on);info.addView(autoBox);
        voiceBox=new CheckBox(this);voiceBox.setText("Automatické hlasové predstavenie");info.addView(voiceBox);
        gpuBox=new CheckBox(this);gpuBox.setText("Preferovať GPU (CPU fallback)");gpuBox.setChecked(true);gpuBox.setOnCheckedChangeListener((v,on)->{preferGpu=on;stopCamera();load();});info.addView(gpuBox);
        status=text("Pripravujem model…",13,0xffa3b4c8);info.addView(status);
        info.addView(text("AutoVision v5.13.0 · 896 generácií + pozadie · "+VehicleClassifier.NOTICE+" · iba nekomerčné použitie\n"+VehicleClassifier.LICENSE,11,0xffa3b4c8));
        root.addView(scroll,new LinearLayout.LayoutParams(-1,dp(270)));setContentView(root);
        tts=new TextToSpeech(this,result->{runOnUiThread(()->{if(result==TextToSpeech.SUCCESS&&!closed&&tts!=null){int l=tts.setLanguage(Locale.forLanguageTag("sk-SK"));speechReady=l>=TextToSpeech.LANG_AVAILABLE;buttons();}});});
        buttons();load();
    }
    void buttons(){if(closed)return;again.setEnabled(ready&&!active&&!busy.get());scan.setEnabled(ready&&active&&!busy.get());stop.setEnabled(active);gpuBox.setEnabled(ready&&!busy.get());speak.setEnabled(speechReady&&!spoken.isEmpty());if(active)getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);}
    void load(){ready=false;buttons();final boolean useGpu=preferGpu;worker.execute(()->{try{if(classifier!=null)classifier.close();classifier=null;VehicleClassifier.install(this,msg->runOnUiThread(()->{if(!closed)status.setText(msg);}));classifier=new VehicleClassifier(this,useGpu);ready=true;runOnUiThread(()->{if(!closed){status.setText("Model pripravený · offline");buttons();}});}catch(Exception e){runOnUiThread(()->{if(!closed)status.setText("Model: "+e.getMessage());});}});}
    void request(){if(ContextCompat.checkSelfPermission(this,Manifest.permission.CAMERA)==PackageManager.PERMISSION_GRANTED)camera();else permission.launch(Manifest.permission.CAMERA);}
    void camera(){if(!ready||active||closed)return;active=true;int token=++generation;wanted.set(false);buttons();var f=ProcessCameraProvider.getInstance(this);f.addListener(()->{if(closed||token!=generation)return;try{provider=f.get();provider.unbindAll();int rot=view.getDisplay()==null?0:view.getDisplay().getRotation();preview=new Preview.Builder().setTargetRotation(rot).build();preview.setSurfaceProvider(view.getSurfaceProvider());analysis=new ImageAnalysis.Builder().setTargetRotation(rot).setTargetResolution(new android.util.Size(1280,720)).setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888).build();
        analysis.setAnalyzer(worker,p->{boolean acquired=false;try{long now=android.os.SystemClock.elapsedRealtime();if(!active||token!=generation||(!wanted.get()&&(!auto||now-lastScan<2000))||!busy.compareAndSet(false,true))return;acquired=true;wanted.set(false);lastScan=now;Bitmap b=p.toBitmap();int r=p.getImageInfo().getRotationDegrees();if(r!=0){Matrix m=new Matrix();m.postRotate(r);Bitmap rb=Bitmap.createBitmap(b,0,0,b.getWidth(),b.getHeight(),m,true);if(rb!=b)b.recycle();b=rb;}classify(b,token);}catch(Exception e){failure(e,token);}finally{p.close();if(acquired)done();}});
        provider.bindToLifecycle(this,CameraSelector.DEFAULT_BACK_CAMERA,preview,analysis);status.setText("Kamera pripravená. Namier na jedno vozidlo.");}catch(Exception e){stopCamera();status.setText(e.getMessage());}},ContextCompat.getMainExecutor(this));}
    void classify(Bitmap b,int token)throws Exception{
        boolean transfer=false;try{VehicleClassifier.Result r=classifier.classify(b);if(closed||token!=generation)return;runOnUiThread(()->{if(closed||token!=generation){b.recycle();return;}Bitmap old=displayed;displayed=b;photo.setImageBitmap(b);if(old!=null)old.recycle();render(r);});transfer=true;}finally{if(!transfer)b.recycle();}
    }
    void render(VehicleClassifier.Result r){
        StringBuilder d=new StringBuilder();spoken="";
        if(r.accepted!=null){VehicleClassifier.Prediction p=r.accepted;title.setText(p.name());d.append("Modelové obdobie: ").append(p.years()).append("\nZhoda modelu: ").append(Math.round(p.score*100)).append(" %\nFarba: ").append(r.color).append("\nMotor, výkon, presný rok: nezistené z obrazu.");
            String make=java.text.Normalizer.normalize(p.make,java.text.Normalizer.Form.NFD).replaceAll("\\p{M}","").toLowerCase(Locale.ROOT);
            if(make.equals("skoda")&&p.model.equalsIgnoreCase("Fabia")&&p.yearStart!=null&&p.yearStart>=2014&&p.yearStart<=2018){
                d.append("\n\nKatalóg: modernizovaná Fabia III (2018) – benzínové 1.0 MPI/TSI, 44–81 kW podľa variantu. Nejde o identifikáciu motora tohto auta.\nZdroj: Škoda Storyboard, tlačová správa 9. 8. 2018.");
            }else d.append("\nKatalógové technické údaje nie sú dostupné.");
            spoken="Pravdepodobne "+p.make+" "+p.model+(p.generation.isEmpty()?"":", generácia "+p.generation)+(p.yearStart==null?"":", modelové obdobie "+p.years())+".";
        }else{title.setText("Neistá identifikácia");d.append(r.reason);}
        if(!r.candidates.isEmpty()){d.append("\n\nAlternatívy:");for(VehicleClassifier.Prediction p:r.candidates)d.append("\n").append(p.name()).append(" · ").append(Math.round(p.score*100)).append(" %");}
        detail.setText(d.toString());status.setText(r.backend+" · "+r.ms+" ms · AutoVision "+VehicleClassifier.RELEASE);buttons();if(auto&&voiceBox.isChecked()&&r.accepted!=null)say(false);
    }
    void say(boolean force){if(!speechReady||spoken.isEmpty()||closed)return;long now=android.os.SystemClock.elapsedRealtime();if(!force&&(spoken.equals(lastSpoken)||now-lastSpeech<8000))return;lastSpoken=spoken;lastSpeech=now;tts.speak(spoken,TextToSpeech.QUEUE_FLUSH,null,"vehicle-"+now);}
    void failure(Exception e,int token){runOnUiThread(()->{if(!closed&&token==generation){spoken="";title.setText("Analýza zlyhala");detail.setText("");status.setText(String.valueOf(e.getMessage()));buttons();}});}
    void done(){busy.set(false);runOnUiThread(this::buttons);}
    void stopCamera(){active=false;wanted.set(false);generation++;if(provider!=null)provider.unbindAll();if(tts!=null)tts.stop();buttons();}
    @Override protected void onStop(){super.onStop();stopCamera();}
    @Override protected void onDestroy(){closed=true;stopCamera();if(tts!=null)tts.shutdown();worker.execute(()->{if(classifier!=null)classifier.close();});worker.shutdown();if(displayed!=null)displayed.recycle();super.onDestroy();}
}
