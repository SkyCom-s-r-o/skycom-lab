package sk.skycom.roadvision;

import android.Manifest;
import android.app.AlertDialog;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.content.res.Configuration;
import androidx.camera.view.PreviewView;
import com.google.android.gms.tasks.Tasks;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.Text;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;
import java.nio.charset.StandardCharsets;
import java.util.*;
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
import android.view.WindowInsetsController;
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
    final ExecutorService worker=Executors.newSingleThreadExecutor(), cameraWorker=Executors.newSingleThreadExecutor();
    final AtomicBoolean cameraBusy=new AtomicBoolean(),videoBusy=new AtomicBoolean();
    volatile boolean replay=false; volatile int replayRevision=0; int analyzedRevision=-1; VideoReplay player; LinearLayout replayBar; boolean replayDirty=true;
    final AtomicBoolean pendingUi=new AtomicBoolean(),ocrBusy=new AtomicBoolean();
    final ExecutorService ocrWorker=Executors.newSingleThreadExecutor();
    final DetectionLog log=new DetectionLog();
    TextRecognizer recognizer;
    volatile boolean live=false,plates=false,gps=true,recordSigns=true;
    volatile Location lastFix;
    volatile long lastOcr=0;
    volatile String ocrStatus="EČV vypnuté";
    PreviewView previewView; Preview preview; ImageAnalysis analysis;
    LinearLayout root,fullBar; FrameLayout displayStage; final ArrayList<View> chrome=new ArrayList<>();
    Button fullscreen,fullMode,fullExit,fullStop; TextView fullStats,signState; CheckBox identifyBox; Spinner quality; long lastUiFrame=0,lastSummaryAt=0; double renderedFps=0; volatile int captureLongEdge=1280; volatile boolean aiFault=false; boolean cameraFrameReady=false; String cameraProblem="";
    volatile int displayMode=0; volatile int accelerator=0,loadedAccelerator=-1,modelRevision=0; Spinner backend; TextView backendState; String loadIssue=""; boolean resumeReplayAfterLoad=false; boolean sourceAiDisabled=false;
    static final String[] BACKENDS={"CPU","Qualcomm QNN HTP","NNAPI"};
    final ArrayList<Integer> availableBackends=new ArrayList<>();
    String[] backendLabels(){return availableBackends.stream().map(i->BACKENDS[i]).toArray(String[]::new);}
    void syncBackendSelection(){if(backend!=null){int pos=availableBackends.indexOf(accelerator);if(pos>=0&&backend.getSelectedItemPosition()!=pos)backend.setSelection(pos);}}
    String lastMetrics=""; int lastEngineGeneration=-1; Button visualMode;
    TextView logSummary; CheckBox gpsBox,plateBox,recordBox; Button exportCsv,showLog,clearLog;
    LocationManager locationManager;
    boolean gpsSubscribed=false;
    final LocationListener locationListener=new LocationListener(){
        public void onLocationChanged(Location l){if(!live||!gps)return;Location old=lastFix;if(old==null||l.getElapsedRealtimeNanos()>=old.getElapsedRealtimeNanos())lastFix=new Location(l);}
        public void onProviderEnabled(String p){}
        public void onProviderDisabled(String p){lastFix=null;}
        public void onStatusChanged(String p,int s,Bundle b){}
    };
    final ActivityResultLauncher<String[]> locationPermission=registerForActivityResult(new ActivityResultContracts.RequestMultiplePermissions(),r->{if(live&&gps)startLocation(false);});
    List<DetectionLog.Event> exportSnapshot;
    boolean exportPlates;
    final ActivityResultLauncher<String> csvPicker=registerForActivityResult(new ActivityResultContracts.CreateDocument("text/csv"),uri->{if(uri!=null&&exportSnapshot!=null){try(OutputStream out=getContentResolver().openOutputStream(uri,"wt")){if(out==null)throw new IOException("Súbor nedostupný");out.write(DetectionLog.csv(exportSnapshot,exportPlates).getBytes(StandardCharsets.UTF_8));message("CSV uložené.");}catch(Exception e){message("CSV: "+e.getMessage());}}exportSnapshot=null;});
    volatile RoadEngine engine; volatile boolean road=true,objects=true,signs=true,trafficLights=true,nnapi=false,active=false,closed=false,loading=false;
    volatile float threshold=.55f,lightThreshold=.55f,signThreshold=.55f; volatile boolean detailLights=false; CheckBox detailLightBox; final ArrayList<View> compactHidden=new ArrayList<>(); final ArrayList<TextView[]> thresholdLabels=new ArrayList<>(); final ArrayList<SeekBar[]> thresholdSliders=new ArrayList<>(); volatile int generation=0;
    ImageView analyzed; TextView status; Button start,stop,video,photo,importModel; CheckBox roadBox,objBox,signBox,lightBox,nnBox;
    ProcessCameraProvider provider; Bitmap displayed;
    File roadFile,signFile; volatile String signOrigin=""; volatile boolean signReady=false; volatile boolean objectReady=false,identityReady=false,identifyCars=false,schematic=false;
    final ActivityResultLauncher<String> permission=registerForActivityResult(new ActivityResultContracts.RequestPermission(),ok->{if(ok)startCamera();else message("Kamera nepovolená.");});
    final ActivityResultLauncher<String[]> photoPicker=registerForActivityResult(new ActivityResultContracts.OpenDocument(),u->{if(u!=null){if(loading){Toast.makeText(this,"Modely sa načítavajú, skús znova.",Toast.LENGTH_SHORT).show();return;}stopSource();analyzePhoto(u);}});
    final ActivityResultLauncher<String[]> videoPicker=registerForActivityResult(new ActivityResultContracts.OpenDocument(),u->{if(u!=null){if(loading){Toast.makeText(this,"Modely sa načítavajú, skús znova.",Toast.LENGTH_SHORT).show();return;}stopSource();analyzeVideo(u);}});
    final ActivityResultLauncher<String[]> modelPicker=registerForActivityResult(new ActivityResultContracts.OpenDocument(),u->{if(u!=null){if(loading){Toast.makeText(this,"Modely sa načítavajú.",Toast.LENGTH_SHORT).show();return;}stopSource();setDisplayMode(0);loadExternal(u);}});
    @Override public void onCreate(Bundle b){
        super.onCreate(b);
        availableBackends.add(0);if(RoadEngine.hasQnn())availableBackends.add(1);if(RoadEngine.hasNnapi())availableBackends.add(2);
        int saved=getPreferences(MODE_PRIVATE).getInt("accelerator",0);accelerator=availableBackends.contains(saved)?saved:0;nnapi=accelerator==2;
        if(saved!=accelerator){getPreferences(MODE_PRIVATE).edit().putInt("accelerator",accelerator).apply();android.util.Log.w("RoadVision","Stored backend unavailable: "+saved+"; reset to CPU");}
        threshold=getPreferences(MODE_PRIVATE).getInt("threshold_objects",55)/100f;lightThreshold=getPreferences(MODE_PRIVATE).getInt("threshold_lights",55)/100f;signThreshold=getPreferences(MODE_PRIVATE).getInt("threshold_signs",55)/100f;
        android.util.Log.i("RoadVision","QA7 startup: available="+RoadEngine.availableProviders()+" requested="+BACKENDS[accelerator]);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);locationManager=(LocationManager)getSystemService(LOCATION_SERVICE);getWindow().setStatusBarColor(0xff0b1220);getWindow().setNavigationBarColor(0xff0b1220);
        root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);root.setBackgroundColor(0xff0b1220);root.setPadding(dp(12),dp(10),dp(12),dp(8));
        if(android.os.Build.VERSION.SDK_INT>=30)root.setOnApplyWindowInsetsListener((v,insets)->{android.graphics.Insets a=insets.getInsets(WindowInsets.Type.systemBars());if(displayMode==0)v.setPadding(dp(12)+a.left,dp(10)+a.top,dp(12)+a.right,dp(8)+a.bottom);else v.setPadding(0,0,0,0);return insets;});
        TextView title=text("SKYCOM Road Vision · 0.6.3 QA7",22,0xff42e1c0);root.addView(title);compactHidden.add(title);
        TextView warning=text("Výskumný prototyp, nie ADAS. Obsluha iba spolujazdcom alebo pri státí.",12,0xffe6c180);root.addView(warning);compactHidden.add(warning);
        Button identityButton=button("Identifikátor vozidiel · Vehicle Intelligence",v->{stopSource();startActivity(new Intent(this,VehicleActivity.class));});root.addView(identityButton);compactHidden.add(identityButton);
        LinearLayout bar=row();start=button("Kamera",v->requestCamera());stop=button("Stop",v->stopSource());photo=button("Foto",v->photoPicker.launch(new String[]{"image/*"}));video=button("Video",v->videoPicker.launch(new String[]{"video/*"}));
        for(Button bt:new Button[]{start,stop,photo,video})bar.addView(bt,new LinearLayout.LayoutParams(0,dp(48),1));root.addView(bar);
        previewView=new PreviewView(this);previewView.setImplementationMode(PreviewView.ImplementationMode.COMPATIBLE);previewView.setScaleType(PreviewView.ScaleType.FIT_CENTER);previewView.setVisibility(View.GONE);
        displayStage=new FrameLayout(this);displayStage.setBackgroundColor(0xff000000);root.addView(displayStage,new LinearLayout.LayoutParams(-1,0,1));
        displayStage.addView(previewView,new FrameLayout.LayoutParams(-1,-1));
        player=new VideoReplay(this);displayStage.addView(player.texture,new FrameLayout.LayoutParams(-1,-1,Gravity.CENTER));
        analyzed=new ImageView(this);analyzed.setScaleType(ImageView.ScaleType.FIT_CENTER);analyzed.setBackgroundColor(0xff050910);analyzed.setContentDescription("Posledná analyzovaná snímka");displayStage.addView(analyzed,new FrameLayout.LayoutParams(-1,-1));
        LinearLayout menuActions=row();fullscreen=button("⛶ Fullscreen",v->setDisplayMode(1));menuActions.addView(fullscreen,new LinearLayout.LayoutParams(0,dp(44),1));menuActions.addView(button("AI funkcie",v->showQuickSettings()),new LinearLayout.LayoutParams(0,dp(44),1));root.addView(menuActions);
        signState=text("Značky: načítavam model…",13,0xffe6c180);root.addView(signState);compactHidden.add(signState);
        LinearLayout logBar=row();showLog=button("Detekcie",v->showEvents());exportCsv=button("CSV",v->exportEvents());clearLog=button("Vymazať",v->confirmClear());
        for(Button bt:new Button[]{showLog,exportCsv,clearLog})logBar.addView(bt,new LinearLayout.LayoutParams(0,dp(44),1));root.addView(logBar);compactHidden.add(logBar);
        logSummary=text("Záznam: 0 · GPS iba pri živej kamere",12,0xff42e1c0);root.addView(logSummary);compactHidden.add(logSummary);
        ScrollView scroll=new ScrollView(this);LinearLayout cfg=new LinearLayout(this);cfg.setOrientation(LinearLayout.VERTICAL);scroll.addView(cfg);
        LinearLayout toggles=row();roadBox=check("Pruhy",true,v->{road=v;invalidateAiFeatures();});objBox=check("Vozidlá",true,v->{objects=v;invalidateAiFeatures();});signBox=check("Značky",true,v->{signs=v;invalidateAiFeatures();});toggles.addView(roadBox);toggles.addView(objBox);toggles.addView(signBox);cfg.addView(toggles);
        lightBox=check("Semafory · farba (experiment)",true,v->{trafficLights=v;invalidateAiFeatures();});cfg.addView(lightBox);cfg.addView(button("Iba semafory",v->onlyTrafficLights()));
        identifyBox=check("Identifikovať značku/model áut",false,v->identifyCars=v);cfg.addView(identifyBox);
        quality=new Spinner(this);quality.setAdapter(new ArrayAdapter<String>(this,android.R.layout.simple_spinner_dropdown_item,new String[]{"Balanced · 1280 px","Fast · 960 px","Eco · 640 px"}));quality.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener(){public void onItemSelected(android.widget.AdapterView<?> a,View v,int p,long id){captureLongEdge=new int[]{1280,960,640}[p];}public void onNothingSelected(android.widget.AdapterView<?> a){}});cfg.addView(text("Max. rozmer snímky (mení sa aj počas analýzy)",12,0xffa3b4c8));cfg.addView(quality);
        gpsBox=check("GPS pri živej kamere",true,v->{gps=v;if(!v)stopLocation();else if(live)startLocation(true);});cfg.addView(gpsBox);
        recordBox=check("Zapisovať dopravné značky",true,v->recordSigns=v);cfg.addView(recordBox);
        plateBox=check("EČV – experimentálne OCR (voliteľné)",false,v->{if(v&&!plates)new AlertDialog.Builder(this).setTitle("Lokálne čítanie EČV").setMessage("Iba na oprávnené testovanie. Dva zhodné OCR výsledky, jeden záznam na EČV v relácii. Môže obsahovať chyby a osobné údaje. Žiadny cloud ani identifikácia majiteľa. Export je na tvoju zodpovednosť.").setPositiveButton("Zapnúť",(d,w)->{plates=true;ocrStatus="OCR čaká na vozidlo";}).setNegativeButton("Nie",(d,w)->plateBox.setChecked(false)).setOnCancelListener(d->plateBox.setChecked(false)).show();else if(!v){plates=false;ocrStatus="EČV vypnuté";log.resetPending();}});cfg.addView(plateBox);
        backend=new Spinner(this);backend.setAdapter(new ArrayAdapter<String>(this,android.R.layout.simple_spinner_dropdown_item,backendLabels()));syncBackendSelection();cfg.addView(text("AI akcelerátor (aj počas kamery a videa)",12,0xffa3b4c8));cfg.addView(backend);backendState=text("Načítavam modely…",12,0xff42e1c0);cfg.addView(backendState);backend.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener(){public void onItemSelected(AdapterView<?> a,View v,int pos,long id){if(pos>=0&&pos<availableBackends.size())switchAccelerator(availableBackends.get(pos));}public void onNothingSelected(AdapterView<?> a){}});nnBox=check("NNAPI",false,v->{});nnBox.setVisibility(View.GONE);
        cfg.addView(thresholdControls());
        detailLightBox=check("Detail semaforov · druhý AI prechod",false,v->{detailLights=v;invalidateAiFeatures();});cfg.addView(detailLightBox);
        importModel=button("Importovať vlastný ONNX značiek",v->{stopSource();modelPicker.launch(new String[]{"application/octet-stream","application/onnx","*/*"});});cfg.addView(importModel);
        status=text("Načítavam lokálne modely…",13,0xffe8f0fa);cfg.addView(status);
        root.addView(scroll,new LinearLayout.LayoutParams(-1,dp(200)));compactHidden.add(scroll);
        for(int i=0;i<root.getChildCount();i++){View v=root.getChildAt(i);if(v!=displayStage)chrome.add(v);}
        fullBar=row();fullBar.setPadding(dp(6),0,dp(6),dp(6));fullExit=button("Menu",v->setDisplayMode(0));fullMode=button("AI",v->{if(displayMode==2){schematic=false;setDisplayMode(1);}else if(!schematic){schematic=true;setDisplayMode(1);}else{schematic=false;setDisplayMode(live||replay?2:1);}});fullStop=button("Stop",v->{stopSource();setDisplayMode(0);});visualMode=button("AI funkcie",v->showQuickSettings());for(Button b2:new Button[]{fullExit,fullMode,visualMode,fullStop})fullBar.addView(b2,new LinearLayout.LayoutParams(0,dp(54),1));
        fullStats=text("",12,0xff42e1c0);fullStats.setPadding(dp(8),dp(4),dp(8),dp(4));fullStats.setOnClickListener(v->showPerformance());root.addView(fullStats);replayBar=player.controls;root.addView(replayBar);root.addView(fullBar);fullStats.setVisibility(View.GONE);fullBar.setVisibility(View.GONE);replayBar.setVisibility(View.GONE);
        getOnBackPressedDispatcher().addCallback(this,new androidx.activity.OnBackPressedCallback(true){public void handleOnBackPressed(){if(displayMode!=0)setDisplayMode(0);else{setEnabled(false);getOnBackPressedDispatcher().onBackPressed();}}});
        setContentView(root);
        roadFile=new File(getFilesDir(),"yolop.onnx");signFile=new File(getFilesDir(),"signs.onnx");
        loadModels();
    }
    void setDisplayMode(int mode){
        if(mode==2&&!live&&!replay)mode=1;displayMode=mode;if(replay){replayRevision++;replayDirty=true;cameraFrameReady=false;}boolean full=mode!=0;
        for(View v:chrome)v.setVisibility(full?View.GONE:View.VISIBLE);
        updateCameraLayers();
        fullBar.setVisibility(full?View.VISIBLE:View.GONE);refreshMenuLayout();
        fullMode.setText(mode==2?(replay?"RAW":"LIVE"):schematic?"2D":"AI");fullMode.setEnabled(true);fullStop.setEnabled(active);
        if(android.os.Build.VERSION.SDK_INT>=30){WindowInsetsController c=getWindow().getInsetsController();if(c!=null){if(full){c.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);c.hide(WindowInsets.Type.systemBars());}else c.show(WindowInsets.Type.systemBars());}}
        else getWindow().getDecorView().setSystemUiVisibility(full?5894:0);
        if(full)root.setPadding(0,0,0,0);else{root.setPadding(dp(12),dp(10),dp(12),dp(8));root.requestApplyInsets();}
        refreshFullStats();
    }
    void refreshMenuLayout(){boolean full=displayMode!=0;for(View v:compactHidden)v.setVisibility(full||replay?View.GONE:View.VISIBLE);if(fullStats!=null)fullStats.setVisibility(full||replay?View.VISIBLE:View.GONE);if(replayBar!=null)replayBar.setVisibility(replay?View.VISIBLE:View.GONE);}
    void updateCameraLayers(){
        // Keep the CameraX surface attached and visible even while the AI image overlays it.
        previewView.setVisibility(live?View.VISIBLE:View.GONE);
        player.texture.setVisibility(replay?View.VISIBLE:View.GONE);
        analyzed.setVisibility((live||replay)&&(displayMode==2||!cameraFrameReady||aiFault)?View.GONE:View.VISIBLE);
    }
    void switchAccelerator(int target){
        if(target==accelerator||closed)return;
        if(!availableBackends.contains(target)){syncBackendSelection();Toast.makeText(this,"Akcelerátor nie je dostupný v tejto ORT knižnici.",Toast.LENGTH_LONG).show();return;}
        if(active&&!live&&!replay){syncBackendSelection();Toast.makeText(this,"Počkaj na dokončenie analýzy fotografie.",Toast.LENGTH_SHORT).show();return;}
        if(loading){syncBackendSelection();Toast.makeText(this,"Prebieha načítanie modelov.",Toast.LENGTH_SHORT).show();return;}
        accelerator=target;nnapi=target==2;syncBackendSelection();
        modelRevision++;replayRevision++;replayDirty=true;cameraFrameReady=false;lastMetrics="";lastUiFrame=0;renderedFps=0;loadIssue="";
        // Keep decoder and playback clock untouched; RAW is visible while AI reloads.
        if((live||replay)&&!sourceAiDisabled){aiFault=false;cameraProblem="";}else if(live&&sourceAiDisabled){cameraProblem="Kamera iba LIVE · pre AI reštartuj kameru";}
        updateCameraLayers();loadModels();
    }
    void chooseAccelerator(){new AlertDialog.Builder(this).setTitle("AI akcelerátor").setSingleChoiceItems(backendLabels(),availableBackends.indexOf(accelerator),(dialog,which)->{dialog.dismiss();if(which>=0&&which<availableBackends.size())switchAccelerator(availableBackends.get(which));}).setNegativeButton("Zavrieť",null).show();}
    String backendReport(){RoadEngine current=engine;return "ORT EP: "+(current==null?"načítavam":RoadEngine.availableProviders())+"\nPožadovaný: "+BACKENDS[accelerator]+(loading?" · načítavam…":loadedAccelerator<0?" · modely nenačítané":" · načítaná voľba "+BACKENDS[loadedAccelerator])+(loadIssue.isEmpty()?"":"\n"+loadIssue)+(current==null?"":"\n"+current.backendReport());}
    void showPerformance(){android.os.PowerManager pm=(android.os.PowerManager)getSystemService(POWER_SERVICE);String thermal=pm==null?"?":String.valueOf(pm.getCurrentThermalStatus());new AlertDialog.Builder(this).setTitle("Performance monitor").setMessage(backendReport()+"\n\nAI výstup: "+String.format(Locale.US,"%.1f FPS",renderedFps)+"\nThermal status: "+thermal+" (0 = normálny, 6 = shutdown)\n\n"+lastMetrics+"\n\nProfil EP po 8 úspešných inferenciách; počty sú udalosti uzlov, nie percento výkonu NPU.").setPositiveButton("OK",null).show();}
    void invalidateAiFeatures(){modelRevision++;if(replay){replayRevision++;replayDirty=true;/* retain existing AI frame until replacement arrives */if(!player.playing())sampleReplay(generation);}}
    int thresholdPercent(int type){return Math.round((type==0?threshold:type==1?lightThreshold:signThreshold)*100);}
    String thresholdText(int type){return new String[]{"Objekty","Semafory","Značky"}[type]+": "+thresholdPercent(type)+" %";}
    void setThresholdPercent(int type,int requested){
        int next=Math.max(10,Math.min(90,requested));if(next==thresholdPercent(type))return;
        if(type==0)threshold=next/100f;else if(type==1)lightThreshold=next/100f;else signThreshold=next/100f;
        getPreferences(MODE_PRIVATE).edit().putInt(new String[]{"threshold_objects","threshold_lights","threshold_signs"}[type],next).apply();
        for(TextView[] labels:thresholdLabels)labels[type].setText(thresholdText(type));
        for(SeekBar[] sliders:thresholdSliders)if(sliders[type].getProgress()!=next-10)sliders[type].setProgress(next-10);
        invalidateAiFeatures();refreshFullStats();
    }
    LinearLayout thresholdControls(){
        LinearLayout panel=new LinearLayout(this);panel.setOrientation(LinearLayout.VERTICAL);
        TextView[] labels=new TextView[3];SeekBar[] sliders=new SeekBar[3];
        for(int i=0;i<3;i++){final int type=i;LinearLayout line=row();TextView label=text(thresholdText(i),14,0xffe8f0fa);label.setGravity(Gravity.CENTER);labels[i]=label;
            line.addView(button("−5",v->setThresholdPercent(type,thresholdPercent(type)-5)),new LinearLayout.LayoutParams(0,dp(44),1));line.addView(label,new LinearLayout.LayoutParams(0,dp(44),3));line.addView(button("+5",v->setThresholdPercent(type,thresholdPercent(type)+5)),new LinearLayout.LayoutParams(0,dp(44),1));panel.addView(line);
            SeekBar seek=new SeekBar(this);sliders[i]=seek;seek.setMax(80);seek.setProgress(thresholdPercent(i)-10);seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){public void onProgressChanged(SeekBar s,int p,boolean user){if(user)setThresholdPercent(type,p+10);}public void onStartTrackingTouch(SeekBar s){}public void onStopTrackingTouch(SeekBar s){}});panel.addView(seek);
        }
        thresholdLabels.add(labels);thresholdSliders.add(sliders);panel.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener(){public void onViewAttachedToWindow(View v){}public void onViewDetachedFromWindow(View v){thresholdLabels.remove(labels);thresholdSliders.remove(sliders);}});
        return panel;
    }
    void onlyTrafficLights(){roadBox.setChecked(false);objBox.setChecked(false);signBox.setChecked(false);identifyBox.setChecked(false);plateBox.setChecked(false);lightBox.setChecked(true);invalidateAiFeatures();}
    void showQuickSettings(){
        LinearLayout panel=new LinearLayout(this);panel.setOrientation(LinearLayout.VERTICAL);panel.setPadding(dp(20),dp(8),dp(20),dp(8));
        panel.addView(thresholdControls());
        CheckBox[] sources={roadBox,objBox,signBox,lightBox,detailLightBox,identifyBox,gpsBox,recordBox,plateBox};List<CheckBox> copies=new ArrayList<>();
        for(CheckBox source:sources){CheckBox item=check(source.getText().toString(),source.isChecked(),v->{source.setChecked(v);if(replay){replayRevision++;replayDirty=true;cameraFrameReady=false;updateCameraLayers();}});copies.add(item);panel.addView(item);}
        panel.addView(button("Iba semafory",v->{onlyTrafficLights();for(int i=0;i<sources.length;i++)copies.get(i).setChecked(sources[i].isChecked());}));
        TextView info=text(signReady?"Model značiek: "+signOrigin:"Značky: iba STOP (YOLOX), plný model chýba.",12,0xffe6c180);panel.addView(info);
        String[] names={"Balanced · 1280 px","Fast · 960 px","Eco · 640 px"};RadioGroup group=new RadioGroup(this);for(int i=0;i<names.length;i++){RadioButton b=new RadioButton(this);b.setId(100+i);b.setText(names[i]);group.addView(b);if(captureLongEdge==new int[]{1280,960,640}[i])group.check(b.getId());}group.setOnCheckedChangeListener((g,id)->{if(id>=100&&id<=102){captureLongEdge=new int[]{1280,960,640}[id-100];quality.setSelection(id-100);if(replay){replayRevision++;replayDirty=true;}}});panel.addView(group);panel.addView(button("Akcelerátor: "+BACKENDS[accelerator],v->chooseAccelerator()));panel.addView(button("Performance monitor",v->showPerformance()));panel.addView(button("Importovať ONNX značiek",v->{if(loading){Toast.makeText(this,"Modely sa načítavajú.",Toast.LENGTH_SHORT).show();return;}modelPicker.launch(new String[]{"application/octet-stream","application/onnx","*/*"}); }));
        ScrollView s=new ScrollView(this);s.addView(panel);new AlertDialog.Builder(this).setTitle("AI funkcie · okamžité zmeny").setView(s).setPositiveButton("Hotovo",null).show();
    }
    void refreshFullStats(){if(backendState!=null){String report=backendReport();if(!report.contentEquals(backendState.getText()))backendState.setText(report);}if(fullStats!=null){java.util.regex.Matcher m=java.util.regex.Pattern.compile("Celkom (\\d+) ms · ([\\d.]+) FPS").matcher(lastMetrics);String perf=m.find()?m.group(1)+" ms AI":"";fullStats.setText((loading?"Načítavam "+BACKENDS[accelerator]+" · ":BACKENDS[accelerator]+" · ")+(!cameraProblem.isEmpty()?cameraProblem+" · ":live&&!cameraFrameReady?"Čakám na AI · LIVE · ":"")+(displayMode==2?(replay?"RAW":"LIVE"):schematic?"2D SCHÉMA":"AI")+" · "+String.format(Locale.US,"%.1f FPS výstup",renderedFps)+" · "+perf+" · "+captureLongEdge+" px max"+(signs&&!signReady?" · iba STOP":"")+(replay?" · VIDEO":"")+" · "+thresholdPercent(0)+"/"+thresholdPercent(1)+"/"+thresholdPercent(2)+" %");}}
    interface Change{void set(boolean v);}
    int dp(int x){return Math.round(x*getResources().getDisplayMetrics().density);}
    TextView text(String s,int size,int color){TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(color);return t;}
    LinearLayout row(){LinearLayout r=new LinearLayout(this);r.setGravity(Gravity.CENTER_VERTICAL);return r;}
    Button button(String t,View.OnClickListener l){Button b=new Button(this);b.setText(t);b.setAllCaps(false);b.setTextSize(13);b.setTextColor(0xffe8f0fa);android.graphics.drawable.GradientDrawable bg=new android.graphics.drawable.GradientDrawable();bg.setColor(0xff1a2a3a);bg.setCornerRadius(dp(12));b.setBackground(new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(0x3342e1c0),bg,null));b.setPadding(dp(4),0,dp(4),0);b.setOnClickListener(l);return b;}
    CheckBox check(String t,boolean b,Change change){CheckBox x=new CheckBox(this);x.setText(t);x.setTextSize(13);x.setChecked(b);x.setOnCheckedChangeListener((v,z)->change.set(z));return x;}
    void message(String s){if(!closed)runOnUiThread(()->{if(!closed)status.setText(s);});}
    void buttons(){boolean ready=engine!=null&&!loading&&!closed;start.setEnabled(ready);photo.setEnabled(ready);video.setEnabled(ready);start.setAlpha(ready?1f:.45f);photo.setAlpha(ready?1f:.45f);video.setAlpha(ready?1f:.45f);stop.setAlpha(active?1f:.45f);refreshMenuLayout();stop.setEnabled(active);importModel.setEnabled(ready&&!active);nnBox.setEnabled(ready&&!active);if(backend!=null)backend.setEnabled(!loading&&!closed);if(backendState!=null)backendState.setText(backendReport());signState.setText(signReady?"Model značiek: "+signOrigin:(objectReady?"Značky: iba STOP – importuj špecializovaný ONNX":"Model značiek: CHÝBA – importuj ONNX v nastaveniach"));signState.setTextColor(signReady?0xff42e1c0:0xffffb86b);if(fullMode!=null){fullMode.setEnabled(true);fullStop.setEnabled(active);}showLog.setEnabled(log.size()>0&&!active);exportCsv.setEnabled(log.size()>0&&!active);clearLog.setEnabled(log.size()>0&&!active);}
    void copyAsset(String name,File dest)throws Exception{
        if(dest.isFile()&&dest.length()>1024)return;
        File tmp=new File(dest.getParentFile(),dest.getName()+".tmp");
        try(InputStream in=getAssets().open(name);OutputStream out=new FileOutputStream(tmp)){copy(in,out,150L*1024*1024);}
        if(!tmp.renameTo(dest))throw new IOException("Cannot install asset");
    }
    static void copy(InputStream in,OutputStream out,long max)throws Exception{if(in==null)throw new IOException("File unavailable");byte[] b=new byte[65536];long total=0;int n;while((n=in.read(b))!=-1){total+=n;if(total>max)throw new IOException("File too large");out.write(b,0,n);}}
    // Generated APK assets are separate from user-imported signs.onnx.
    File installBundledSigns() throws Exception {
        String digest;
        try(InputStream in=getAssets().open("bundled-signs.sha256")){
            digest=new String(in.readAllBytes(),StandardCharsets.UTF_8).trim().toLowerCase(Locale.ROOT);
        }catch(FileNotFoundException missing){return null;}
        if(!digest.matches("[a-f0-9]{64}"))throw new IOException("Invalid bundled sign fingerprint");
        File dest=new File(getFilesDir(),"bundled-signs-"+digest+".onnx");
        if(dest.isFile()&&digest.equals(sha256(dest)))return dest;
        File tmp=new File(getFilesDir(),"bundled-signs.tmp");
        try{
            try(InputStream in=getAssets().open("bundled-signs.onnx");OutputStream out=new FileOutputStream(tmp)){copy(in,out,100L*1024*1024);}
            if(!digest.equals(sha256(tmp)))throw new IOException("Bundled sign SHA-256 mismatch");
            java.nio.file.Files.move(tmp.toPath(),dest.toPath(),java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            return dest;
        }finally{if(tmp.exists())tmp.delete();}
    }
    static String sha256(File file)throws Exception{
        java.security.MessageDigest md=java.security.MessageDigest.getInstance("SHA-256");
        try(InputStream in=new FileInputStream(file)){byte[] buf=new byte[65536];int n;while((n=in.read(buf))!=-1)md.update(buf,0,n);}
        StringBuilder s=new StringBuilder();for(byte v:md.digest())s.append(String.format(Locale.ROOT,"%02x",v&255));return s.toString();
    }
    String loadSignPack(RoadEngine next,int accel)throws Exception{
        // An existing custom model has priority; an invalid custom model must not hide a valid built-in one.
        if(signFile.isFile()){
            try{next.loadSigns(signFile.getAbsolutePath(),accel);return "vlastný ONNX";}
            catch(Exception|LinkageError bad){android.util.Log.w("RoadVision","Custom sign model rejected; trying bundled pack",bad);}
        }
        File bundled=installBundledSigns();
        if(bundled!=null){next.loadSigns(bundled.getAbsolutePath(),accel);return "pribalený ONNX · SHA-256 OK";}
        // Maintain compatibility with old local development builds that included a raw asset.
        try(InputStream check=getAssets().open("signs.onnx")){
            File legacy=new File(getFilesDir(),"legacy-bundled-signs.onnx");
            copyAsset("signs.onnx",legacy);next.loadSigns(legacy.getAbsolutePath(),accel);return "lokálny ONNX asset (bez manifestu)";
        }catch(FileNotFoundException missing){throw new IOException("Špecializovaný model nie je pribalený ani importovaný");}
    }
    void loadModels(){if(loading||closed)return;loading=true;buttons();refreshFullStats();final int accel=accelerator;worker.execute(()->{
        RoadEngine next=null;boolean success=false;boolean objLoaded=false,idLoaded=false,signLoaded=false;String failure="";
        try{message("Načítavam YOLOP…");android.util.Log.i("RoadVision","Model reload start: "+BACKENDS[accel]);copyAsset("yolop.onnx",roadFile);next=new RoadEngine();next.configureNativeLibraries(getApplicationInfo().nativeLibraryDir);next.loadRoad(roadFile.getAbsolutePath(),accel);
            String extras="";
            try{message("Načítavam YOLOX…");File obj=new File(getFilesDir(),"yolox-nano.onnx");copyAsset("yolox-nano.onnx",obj);next.loadObjects(obj.getAbsolutePath(),accel);objLoaded=true;}catch(Exception|LinkageError e){extras+="\nYOLOX: "+e.getMessage();}
            try{message("Načítavam AutoVision…");next.loadIdentity(this);idLoaded=true;}catch(Exception|LinkageError e){extras+="\nAutoVision: "+e.getMessage();}
            String signStatus,origin="";
            try{origin=loadSignPack(next,accel);signLoaded=true;signStatus="Model značiek pripravený · "+origin;}catch(Exception|LinkageError e){signStatus="Značky: "+e.getMessage()+" · STOP fallback.";android.util.Log.w("RoadVision","Sign model unavailable",e);}
            RoadEngine old=engine;engine=next;next=null;objectReady=objLoaded;identityReady=idLoaded;signReady=signLoaded;signOrigin=origin;loadedAccelerator=accel;success=true;if(old!=null)try{old.close();}catch(Exception ignored){}message("Pripravené · "+signStatus+extras+"\nQNN/NNAPI sú experimentálne; skutočné priradenie uzlov ukáže profilovanie.");
        }catch(Exception|LinkageError e){if(next!=null)try{next.close();}catch(Exception ignored){}failure=e.getClass().getSimpleName()+": "+e.getMessage();android.util.Log.e("RoadVision","Model reload failed",e);message("Model: "+failure);}
        finally{final boolean ok=success;final String why=failure;runOnUiThread(()->{loading=false;if(closed)return;if(ok){android.util.Log.i("RoadVision","Model reload complete: "+BACKENDS[accel]);getPreferences(MODE_PRIVATE).edit().putInt("accelerator",accel).apply();loadIssue="";}else{loadIssue="Načítanie zlyhalo: "+why;if(loadedAccelerator>=0){accelerator=loadedAccelerator;syncBackendSelection();}Toast.makeText(this,loadIssue,Toast.LENGTH_LONG).show();}replayDirty=true;buttons();refreshFullStats();if(resumeReplayAfterLoad){resumeReplayAfterLoad=false;if(replay&&player.ready()&&!player.playing())player.toggle();}});}
    });}
    void requestCamera(){if(ContextCompat.checkSelfPermission(this,Manifest.permission.CAMERA)==PackageManager.PERMISSION_GRANTED)startCamera();else permission.launch(Manifest.permission.CAMERA);}
    void startCamera(){if(loading||engine==null||closed)return;stopSource();active=true;live=true;sourceAiDisabled=false;aiFault=false;cameraFrameReady=false;cameraProblem="";lastOcr=0;lastFix=null;log.resetPending();int token=++generation;lastUiFrame=0;renderedFps=0;schematic=false;setDisplayMode(1);buttons();startLocation(false);
        var future=ProcessCameraProvider.getInstance(this);
        future.addListener(()->{if(closed||token!=generation)return;try{provider=future.get();provider.unbindAll();preview=new Preview.Builder().setTargetRotation(previewView.getDisplay()==null?0:previewView.getDisplay().getRotation()).build();preview.setSurfaceProvider(previewView.getSurfaceProvider());analysis=new ImageAnalysis.Builder().setTargetRotation(previewView.getDisplay()==null?0:previewView.getDisplay().getRotation()).setTargetResolution(new android.util.Size(1280,720)).setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888).build();
            analysis.setAnalyzer(cameraWorker,proxy->{boolean acquired=false,handedOff=false;Bitmap src=null;try{if(closed||!active||loading||token!=generation||aiFault||pendingUi.get()||!cameraBusy.compareAndSet(false,true))return;acquired=true;long at=System.currentTimeMillis();DetectionLog.Fix fix=currentFix();src=proxy.toBitmap();int edge=Math.max(src.getWidth(),src.getHeight()),limit=captureLongEdge;if(edge>limit){Bitmap small=Bitmap.createScaledBitmap(src,Math.max(1,Math.round(src.getWidth()*limit/(float)edge)),Math.max(1,Math.round(src.getHeight()*limit/(float)edge)),true);if(small!=src)src.recycle();src=small;}int rotate=proxy.getImageInfo().getRotationDegrees();if(rotate!=0){Matrix matrix=new Matrix();matrix.postRotate(rotate);Bitmap rotated=Bitmap.createBitmap(src,0,0,src.getWidth(),src.getHeight(),matrix,true);if(rotated!=src)src.recycle();src=rotated;}final Bitmap frame=src;final int rev=modelRevision;worker.execute(()->{try{if(loading||rev!=modelRevision){frame.recycle();return;}process(frame,token,at,fix,true);}catch(Exception|LinkageError e){if(rev==modelRevision&&!loading)cameraAnalysisError(token,e);}finally{cameraBusy.set(false);}});handedOff=true;}catch(Exception|LinkageError e){cameraAnalysisError(token,e);}finally{proxy.close();if(acquired&&!handedOff){if(src!=null&&!src.isRecycled())src.recycle();cameraBusy.set(false);}}});
            try{provider.bindToLifecycle(this,CameraSelector.DEFAULT_BACK_CAMERA,preview,analysis);}catch(Exception bindError){android.util.Log.e("RoadVision","Preview + analysis binding failed",bindError);provider.unbindAll();provider.bindToLifecycle(this,CameraSelector.DEFAULT_BACK_CAMERA,preview);sourceAiDisabled=true;cameraAnalysisError(token,bindError);}
            if(!aiFault)message("Kamera pripravená · AI funkcie meníš bez zastavenia. AI výstup je synchronizovaný so snímkou.");
        }catch(Exception e){sourceError(token,e);}},ContextCompat.getMainExecutor(this));
    }
    void process(Bitmap src,int token)throws Exception{process(src,token,System.currentTimeMillis(),null,false);}
    void process(Bitmap src,int token,long at,DetectionLog.Fix fix,boolean camera)throws Exception{
        final int revision=modelRevision;try{if(token!=generation||closed||loading)return;RoadEngine local=engine;if(local==null)throw new IllegalStateException("Model not ready");if(lastEngineGeneration!=token){local.resetIdentity();lastEngineGeneration=token;}
            RoadEngine.Result r=local.infer(src,road,objects||(camera&&plates),signs,trafficLights,threshold,lightThreshold,signThreshold,detailLights,identifyCars&&objects,schematic);
            if(camera&&token==generation&&live){if(recordSigns&&signs)for(RoadEngine.Box box:r.signBoxes)log.sign(box.name,box.score,at,fix,"camera");if(plates)scheduleOcr(src,r.vehicleBoxes,at,fix,token);}
            if(token!=generation||closed||revision!=modelRevision||loading||!pendingUi.compareAndSet(false,true)){r.image.recycle();return;}
            runOnUiThread(()->{try{if(token!=generation||closed||revision!=modelRevision||loading){r.image.recycle();return;}Bitmap old=displayed;displayed=r.image;analyzed.setImageBitmap(displayed);if(camera&&!aiFault){cameraFrameReady=true;updateCameraLayers();}if(old!=null)old.recycle();long now=SystemClock.elapsedRealtime();if(lastUiFrame>0&&now>lastUiFrame){double instant=1000.0/(now-lastUiFrame);renderedFps=renderedFps==0?instant:renderedFps*.8+instant*.2;}lastUiFrame=now;lastMetrics=r.status.replace('\n',' ').trim();status.setText(r.status+(camera?"\n"+ocrStatus+" · model značiek: "+(signReady?"OK":(objectReady?"iba STOP":"importovať ONNX")):""));if(now-lastSummaryAt>=500){updateLogSummary();lastSummaryAt=now;}refreshFullStats();}finally{pendingUi.set(false);}});
        }finally{src.recycle();}
    }
    void cameraAnalysisError(int token,Throwable e){
        if(token!=generation||closed)return;aiFault=true;android.util.Log.e("RoadVision","Camera AI failed",e);
        runOnUiThread(()->{if(token!=generation||closed)return;cameraProblem="AI chyba: "+e.getClass().getSimpleName();cameraFrameReady=false;setDisplayMode(2);status.setText(cameraProblem+": "+String.valueOf(e.getMessage()));Toast.makeText(this,"AI zlyhala, živá kamera zostáva aktívna. Stop a Kamera pre nový pokus.",Toast.LENGTH_LONG).show();});
    }
    void sourceError(int token,Exception e){android.util.Log.e("RoadVision","Source failed",e);runOnUiThread(()->{if(token==generation&&!closed){stopSource();setDisplayMode(0);status.setText("Analýza: "+e.getClass().getSimpleName()+" · "+e.getMessage());Toast.makeText(this,"Zdroj zlyhal: "+e.getClass().getSimpleName(),Toast.LENGTH_LONG).show();}});}
    void stopSource(){active=false;live=false;replay=false;resumeReplayAfterLoad=false;replayRevision++;if(player!=null)player.close();if(replayBar!=null)replayBar.setVisibility(View.GONE);generation++;aiFault=false;cameraFrameReady=false;cameraProblem="";lastUiFrame=0;renderedFps=0;stopLocation();log.resetPending();if(analysis!=null)analysis.clearAnalyzer();if(provider!=null)provider.unbindAll();previewView.setVisibility(View.GONE);if(!closed){updateCameraLayers();if(displayMode==2)setDisplayMode(1);refreshMenuLayout();updateLogSummary();refreshFullStats();buttons();}}
    void analyzePhoto(Uri uri){if(loading||engine==null)return;active=true;int token=++generation;lastUiFrame=0;renderedFps=0;setDisplayMode(1);buttons();worker.execute(()->{
        try{ImageDecoder.Source s=ImageDecoder.createSource(getContentResolver(),uri);Bitmap b=ImageDecoder.decodeBitmap(s,(d,info,source)->{d.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);int max=Math.max(info.getSize().getWidth(),info.getSize().getHeight());if(max>1280)d.setTargetSampleSize((int)Math.ceil(max/1280.0));});process(b,token);}catch(Exception e){sourceError(token,e);}finally{finishSource(token);}
    });}
    void analyzeVideo(Uri uri){
        if(loading||engine==null||closed)return;
        active=true;replay=true;sourceAiDisabled=false;aiFault=false;cameraFrameReady=false;cameraProblem="";schematic=false;replayDirty=true;int token=++generation;replayRevision++;lastUiFrame=0;renderedFps=0;setDisplayMode(1);buttons();
        player.open(uri,()->{if(token!=generation||closed)return;replayRevision++;replayDirty=true;cameraFrameReady=false;aiFault=false;cameraProblem="";lastUiFrame=0;updateCameraLayers();refreshFullStats();},()->sampleReplay(token),err->{if(token==generation&&!closed)sourceError(token,new IOException(err));});
    }
    void sampleReplay(int token){
        if(closed||!replay||loading||token!=generation||displayMode==2||aiFault||!player.ready()||(!player.playing()&&!replayDirty)||!videoBusy.compareAndSet(false,true))return;
        Bitmap frame;
        try{frame=player.capture(captureLongEdge,replayDirty);}catch(RuntimeException e){videoBusy.set(false);return;}
        if(frame==null){videoBusy.set(false);return;}
        replayDirty=false;final int rev=replayRevision;final boolean lanes=road,objs=objects,sgn=signs,lights=trafficLights,id=identifyCars&&objects,scheme=schematic;final float th=threshold,lt=lightThreshold,st=signThreshold;final boolean detail=detailLights;final long mediaMs=player.position();
        worker.execute(()->{
            RoadEngine.Result result=null;boolean posted=false;
            try{
                if(token!=generation||rev!=replayRevision||closed)return;
                RoadEngine local=engine;if(local==null)return;
                if(lastEngineGeneration!=token||analyzedRevision!=rev){local.resetIdentity();lastEngineGeneration=token;analyzedRevision=rev;}
                result=local.infer(frame,lanes,objs,sgn,lights,th,lt,st,detail,id,scheme);
                final RoadEngine.Result out=result;result=null;posted=true;
                runOnUiThread(()->{try{
                    if(token!=generation||rev!=replayRevision||closed||!replay){out.image.recycle();return;}
                    Bitmap old=displayed;displayed=out.image;analyzed.setImageBitmap(displayed);if(old!=null)old.recycle();cameraFrameReady=true;updateCameraLayers();
                    long now=SystemClock.elapsedRealtime();if(lastUiFrame>0&&now>lastUiFrame){double f=1000.0/(now-lastUiFrame);renderedFps=renderedFps==0?f:renderedFps*.8+f*.2;}lastUiFrame=now;
                    lastMetrics=out.status.replace('\n',' ').trim();status.setText(out.status+"\nVideo AI sample: "+VideoReplay.time(mediaMs));player.setAnalyzed(mediaMs);refreshFullStats();
                }finally{videoBusy.set(false);}});
            }catch(Exception|LinkageError ex){runOnUiThread(()->{if(token==generation&&rev==replayRevision&&!closed){aiFault=true;cameraProblem="AI chyba: "+ex.getClass().getSimpleName();setDisplayMode(2);Toast.makeText(this,"AI zlyhala; RAW video pokračuje.",Toast.LENGTH_LONG).show();}});}
            finally{frame.recycle();if(result!=null)result.image.recycle();/* UI owns successful result */if(!posted)videoBusy.set(false);}
        });
    }
    void finishSource(int token){runOnUiThread(()->{if(!closed&&token==generation){active=false;updateLogSummary();refreshFullStats();buttons();}});}
    void loadExternal(Uri uri){if(loading||engine==null)return;loading=true;buttons();worker.execute(()->{
        File tmp=new File(getFilesDir(),"imported-signs.onnx");try(InputStream in=getContentResolver().openInputStream(uri);OutputStream out=new FileOutputStream(tmp)){copy(in,out,100L*1024*1024);}
        catch(Exception e){message("Import: "+e.getMessage());loading=false;runOnUiThread(()->{if(!closed)buttons();});return;}
        try{try(RoadEngine validation=new RoadEngine()){validation.loadSigns(tmp.getAbsolutePath(),0);}java.nio.file.Files.move(tmp.toPath(),signFile.toPath(),java.nio.file.StandardCopyOption.REPLACE_EXISTING);engine.loadSigns(signFile.getAbsolutePath(),accelerator);signReady=true;signOrigin="vlastný ONNX";message("Vlastný ONNX model značiek načítaný.");}catch(Exception e){message("Import: "+e.getMessage());}finally{loading=false;runOnUiThread(()->{if(!closed)buttons();});}
    });}
    boolean locationAllowed(){return ContextCompat.checkSelfPermission(this,Manifest.permission.ACCESS_FINE_LOCATION)==PackageManager.PERMISSION_GRANTED||ContextCompat.checkSelfPermission(this,Manifest.permission.ACCESS_COARSE_LOCATION)==PackageManager.PERMISSION_GRANTED;}
    void startLocation(boolean ask){if(!gps||!live||gpsSubscribed||locationManager==null)return;if(!locationAllowed()){if(ask)locationPermission.launch(new String[]{Manifest.permission.ACCESS_FINE_LOCATION,Manifest.permission.ACCESS_COARSE_LOCATION});return;}
        try{for(String p:new String[]{LocationManager.GPS_PROVIDER,LocationManager.NETWORK_PROVIDER})try{if(locationManager.isProviderEnabled(p)){locationManager.requestLocationUpdates(p,1000,0,locationListener);gpsSubscribed=true;}}catch(SecurityException|IllegalArgumentException ignored){}}
        catch(Exception e){message("GPS: "+e.getMessage());}
    }
    void stopLocation(){if(locationManager!=null)try{locationManager.removeUpdates(locationListener);}catch(Exception ignored){}gpsSubscribed=false;lastFix=null;}
    DetectionLog.Fix currentFix(){Location l=lastFix;if(!gps||l==null||!l.hasAccuracy())return null;long age=(SystemClock.elapsedRealtimeNanos()-l.getElapsedRealtimeNanos())/1000000;if(age<0||age>5000||l.getAccuracy()>100)return null;return new DetectionLog.Fix(l,age);}
    void updateLogSummary(){List<DetectionLog.Event> rows=log.snapshot();int p=0;for(DetectionLog.Event e:rows)if(e.type.equals("plate_candidate"))p++;DetectionLog.Fix f=currentFix();logSummary.setText("Značky "+(rows.size()-p)+" · EČV kandidáti "+p+" · GPS "+(f==null?"bez platnej polohy":("±"+Math.round(f.accuracy)+" m"))+(rows.size()>=DetectionLog.CAP?" · limit záznamu":""));}
    void scheduleOcr(Bitmap src,List<RoadEngine.Box> boxes,long at,DetectionLog.Fix fix,int token){
        long now=SystemClock.elapsedRealtime();if(now-lastOcr<900||boxes.isEmpty()||!ocrBusy.compareAndSet(false,true))return;
        // Only a bounded number of vehicle crops; the OCR is separate from the camera analyzer.
        ArrayList<Bitmap> crops=new ArrayList<>();try{ArrayList<RoadEngine.Box> ordered=new ArrayList<>(boxes);ordered.sort((a,b)->Float.compare(b.rect.width()*b.rect.height(),a.rect.width()*a.rect.height()));
            for(RoadEngine.Box b:ordered){if(crops.size()>=2)break;int x=Math.max(0,(int)b.rect.left),y=Math.max(0,(int)b.rect.top),r=Math.min(src.getWidth(),(int)Math.ceil(b.rect.right)),bt=Math.min(src.getHeight(),(int)Math.ceil(b.rect.bottom));if(r-x<100||bt-y<50)continue;Bitmap part=Bitmap.createBitmap(src,x,y,r-x,bt-y);Bitmap owned=part.copy(Bitmap.Config.ARGB_8888,false);if(part!=src)part.recycle();crops.add(owned);}
            if(crops.isEmpty()){ocrBusy.set(false);return;}lastOcr=now;
            ocrWorker.execute(()->{try{if(recognizer==null)recognizer=TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS);int candidates=0;Set<String> unique=new HashSet<>();
                for(Bitmap crop:crops){if(closed||!plates||!live||token!=generation)break;Text result=Tasks.await(recognizer.process(InputImage.fromBitmap(crop,0)));
                    for(Text.TextBlock block:result.getTextBlocks())for(Text.Line line:block.getLines()){String value=line.getText().toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]","");Rect rect=line.getBoundingBox();
                        if(rect==null||rect.width()<rect.height()*2||!DetectionLog.SK.matcher(value).matches()||!unique.add(value))continue;candidates++;if(!closed&&plates&&live&&token==generation)log.plateCandidate(value,at,fix);
                    }
                }ocrStatus="OCR kandidáti na snímke: "+candidates+" (neoverené)";
            }catch(Exception e){ocrStatus="OCR: "+String.valueOf(e.getMessage());}finally{for(Bitmap b:crops)b.recycle();ocrBusy.set(false);if(!closed)runOnUiThread(()->{if(!closed){updateLogSummary();buttons();}});}});
        }catch(Exception e){for(Bitmap b:crops)b.recycle();ocrBusy.set(false);ocrStatus="OCR: "+e.getMessage();}
    }
    void showEvents(){if(active)return;List<DetectionLog.Event> rows=log.snapshot();String[] items=new String[rows.size()];for(int i=0;i<rows.size();i++){DetectionLog.Event e=rows.get(rows.size()-1-i);items[i]=(e.type.equals("sign")?"Značka: ":"EČV kandidát: ")+e.value+(e.confidence==null?"":" · "+Math.round(e.confidence*100)+" %")+"\n"+java.time.Instant.ofEpochMilli(e.time)+(e.fix==null?" · GPS chýba":String.format(Locale.US," · %.6f, %.6f (±%.0f m)",e.fix.lat,e.fix.lon,e.fix.accuracy));}new AlertDialog.Builder(this).setTitle("Detekcie · "+rows.size()).setItems(items,(d,w)->{}).setPositiveButton("Zavrieť",null).show();}
    void exportEvents(){if(active||log.size()==0)return;List<DetectionLog.Event> snap=log.snapshot();boolean hasPlates=snap.stream().anyMatch(e->e.type.equals("plate_candidate"));if(hasPlates)new AlertDialog.Builder(this).setTitle("Export CSV").setMessage("EČV a poloha môžu byť osobné údaje. Exportuj ich len ak máš oprávnený účel. Súradnice označujú telefón, nie objekt.").setPositiveButton("Vrátane EČV",(d,w)->beginExport(snap,true)).setNeutralButton("Iba značky",(d,w)->beginExport(snap,false)).setNegativeButton("Zrušiť",null).show();else beginExport(snap,false);}
    void beginExport(List<DetectionLog.Event> snap,boolean include){exportSnapshot=snap;exportPlates=include;csvPicker.launch("road-vision-"+System.currentTimeMillis()+".csv");}
    void confirmClear(){if(active)return;new AlertDialog.Builder(this).setTitle("Vymazať záznam?").setMessage("Záznam je iba v pamäti aplikácie. Exportované CSV sa nevymažú.").setPositiveButton("Všetko",(d,w)->{log.clear();updateLogSummary();buttons();}).setNeutralButton("Iba EČV",(d,w)->{log.removePlates();updateLogSummary();buttons();}).setNegativeButton("Zrušiť",null).show();}
    @Override public void onConfigurationChanged(Configuration c){super.onConfigurationChanged(c);int rotation=previewView.getDisplay()==null?0:previewView.getDisplay().getRotation();if(preview!=null)preview.setTargetRotation(rotation);if(analysis!=null)analysis.setTargetRotation(rotation);if(displayMode!=0)setDisplayMode(displayMode);}
    @Override protected void onStop(){super.onStop();stopSource();}
    @Override protected void onDestroy(){closed=true;active=false;generation++;if(provider!=null)provider.unbindAll();worker.execute(()->{try{if(engine!=null)engine.close();}catch(Exception ignored){}});worker.shutdown();cameraWorker.shutdown();if(player!=null)player.close();ocrWorker.execute(()->{if(recognizer!=null)recognizer.close();});ocrWorker.shutdown();if(displayed!=null)displayed.recycle();super.onDestroy();}
}
