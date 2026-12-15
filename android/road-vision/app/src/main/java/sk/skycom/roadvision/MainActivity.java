package sk.skycom.roadvision;

import android.Manifest;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.color.DynamicColors;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.button.MaterialButtonToggleGroup;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.google.android.material.slider.Slider;
import com.google.android.material.appbar.MaterialToolbar;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;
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

public final class MainActivity extends AppCompatActivity {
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
    LinearLayout root,body,mediaColumn,playerActions,sourceBar; ScrollView settingsScroll; MaterialToolbar toolbar; FrameLayout displayStage; TextView emptyState,diagnosticBottom; MaterialButton fullToggle,screenshotButton; MaterialButtonToggleGroup modeGroup; int rawId,aiId,schemeId; boolean fullscreenMode=false,controlsVisible=true,diagnostics=false,syncMode=false; final ExecutorService screenshotWorker=Executors.newSingleThreadExecutor();
    TextView fullStats,signState; MaterialSwitch identifyBox,diagnosticsSwitch; Spinner quality; long lastUiFrame=0,lastSummaryAt=0; double renderedFps=0; volatile int captureLongEdge=1280; volatile boolean aiFault=false; boolean cameraFrameReady=false; String cameraProblem="";
    private android.content.SharedPreferences settings;
    private int preferredView=1; // 0=RAW, 1=AI, 2=2D; separate from effective display mode
    volatile int displayMode=1; volatile int accelerator=0,loadedAccelerator=-1,modelRevision=0; Spinner backend; TextView backendState; String loadIssue=""; boolean resumeReplayAfterLoad=false; boolean sourceAiDisabled=false;
    static final String[] BACKENDS={"CPU","Qualcomm QNN HTP","NNAPI"};
    final ArrayList<Integer> availableBackends=new ArrayList<>();
    String[] backendLabels(){return availableBackends.stream().map(i->BACKENDS[i]).toArray(String[]::new);}
    void syncBackendSelection(){if(backend!=null){int pos=availableBackends.indexOf(accelerator);if(pos>=0&&backend.getSelectedItemPosition()!=pos)backend.setSelection(pos);}}
    String lastMetrics=""; int lastEngineGeneration=-1,lastLiveModelRevision=-1;
    TextView logSummary; MaterialSwitch gpsBox,plateBox,recordBox; Button exportCsv,showLog,clearLog;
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
    volatile float threshold=.35f,lightThreshold=.60f,signThreshold=.55f,pedestrianThreshold=.65f,bikeThreshold=.45f; volatile boolean strictPedestrian=true,ignoreLeft=false,ignoreRight=false,ignoreBottom=false,sceneRenderer=true; volatile boolean detailLights=false; MaterialSwitch detailLightBox; final ArrayList<TextView[]> thresholdLabels=new ArrayList<>(); final ArrayList<Slider[]> thresholdSliders=new ArrayList<>(); volatile int generation=0;
    ImageView analyzed; TextView status; Button start,stop,video,photo,importModel; MaterialSwitch roadBox,objBox,signBox,lightBox;
    ProcessCameraProvider provider; Bitmap displayed;
    File roadFile,signFile; volatile String signOrigin=""; volatile boolean signReady=false; volatile boolean objectReady=false,identityReady=false,identifyCars=false,schematic=false;
    final ActivityResultLauncher<String> permission=registerForActivityResult(new ActivityResultContracts.RequestPermission(),ok->{if(ok)startCamera();else message("Kamera nepovolená.");});
    final ActivityResultLauncher<String[]> photoPicker=registerForActivityResult(new ActivityResultContracts.OpenDocument(),u->{if(u!=null){if(loading){Toast.makeText(this,"Modely sa načítavajú, skús znova.",Toast.LENGTH_SHORT).show();return;}stopSource();analyzePhoto(u);}});
    final ActivityResultLauncher<String[]> videoPicker=registerForActivityResult(new ActivityResultContracts.OpenDocument(),u->{if(u!=null){if(loading){Toast.makeText(this,"Modely sa načítavajú, skús znova.",Toast.LENGTH_SHORT).show();return;}stopSource();analyzeVideo(u);}});
    final ActivityResultLauncher<String[]> modelPicker=registerForActivityResult(new ActivityResultContracts.OpenDocument(),u->{if(u!=null){if(loading){Toast.makeText(this,"Modely sa načítavajú.",Toast.LENGTH_SHORT).show();return;}stopSource();setDisplayMode(0);loadExternal(u);}});
    @Override public void onCreate(Bundle b){
        super.onCreate(b);DynamicColors.applyToActivityIfAvailable(this);WindowCompat.setDecorFitsSystemWindows(getWindow(),false);
        availableBackends.add(0);if(RoadEngine.hasQnn())availableBackends.add(1);if(RoadEngine.hasNnapi())availableBackends.add(2);
        settings=getPreferences(MODE_PRIVATE); // retain existing QA preference file and keys
        restoreSettings();
        int saved=settingInt("accelerator",0);accelerator=availableBackends.contains(saved)?saved:0;nnapi=accelerator==2;
        if(saved!=accelerator){settings.edit().putInt("accelerator",accelerator).apply();android.util.Log.w("RoadVision","Stored backend unavailable: "+saved+"; reset to CPU");}

        android.util.Log.i("RoadVision","QA16 startup: available="+RoadEngine.availableProviders()+" requested="+BACKENDS[accelerator]);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        locationManager=(LocationManager)getSystemService(LOCATION_SERVICE);

        root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);root.setBackgroundColor(RoadVisionUi.surface(this));
        ViewCompat.setOnApplyWindowInsetsListener(root,(view,insets)->{
            androidx.core.graphics.Insets a=insets.getInsets(WindowInsetsCompat.Type.systemBars()|WindowInsetsCompat.Type.displayCutout());
            view.setPadding(a.left,a.top,a.right,a.bottom);return insets;
        });
        toolbar=new MaterialToolbar(this);toolbar.setTitle("SKYCOM Road Vision");toolbar.setSubtitle("0.6.3 QA16 · offline AI");root.addView(toolbar,new LinearLayout.LayoutParams(-1,dp(64)));
        sourceBar=row();sourceBar.setPadding(dp(12),0,dp(12),dp(4));
        start=button("Kamera",v->requestCamera());photo=button("Foto",v->photoPicker.launch(new String[]{"image/*"}));video=RoadVisionUi.primary(this,"Video",v->videoPicker.launch(new String[]{"video/*"}));
        for(Button bt:new Button[]{start,photo,video})addWeighted(sourceBar,bt);
        stop=RoadVisionUi.icon(this,R.drawable.rv_close,"Zavrieť zdroj",v->{stopSource();setFullscreen(false);});sourceBar.addView(stop,new LinearLayout.LayoutParams(dp(48),dp(48)));root.addView(sourceBar);

        body=new LinearLayout(this);root.addView(body,new LinearLayout.LayoutParams(-1,0,1));
        mediaColumn=new LinearLayout(this);mediaColumn.setOrientation(LinearLayout.VERTICAL);mediaColumn.setBackgroundColor(RoadVisionUi.surface(this));
        body.addView(mediaColumn,new LinearLayout.LayoutParams(-1,0,1.35f));
        displayStage=new FrameLayout(this);displayStage.setBackgroundColor(android.graphics.Color.BLACK);mediaColumn.addView(displayStage,new LinearLayout.LayoutParams(-1,0,1));
        previewView=new PreviewView(this);previewView.setImplementationMode(PreviewView.ImplementationMode.COMPATIBLE);previewView.setScaleType(PreviewView.ScaleType.FIT_CENTER);previewView.setVisibility(View.GONE);
        displayStage.addView(previewView,new FrameLayout.LayoutParams(-1,-1));
        player=new VideoReplay(this);player.restoreSpeed(settingInt("playback_speed_index",3),index->saveInt("playback_speed_index",index));player.setClockChanged(()->{if(diagnostics)refreshFullStats();});displayStage.addView(player.texture,new FrameLayout.LayoutParams(-1,-1,Gravity.CENTER));
        displayStage.addOnLayoutChangeListener((vv,l,t,rr,bb,ol,ot,orr,obb)->player.fit());
        analyzed=new ImageView(this);analyzed.setScaleType(ImageView.ScaleType.FIT_CENTER);analyzed.setBackgroundColor(android.graphics.Color.BLACK);analyzed.setContentDescription("Analyzovaná snímka");analyzed.setVisibility(View.GONE);displayStage.addView(analyzed,new FrameLayout.LayoutParams(-1,-1));
        emptyState=new TextView(this);emptyState.setText("Otvoriť video, fotografiu alebo kameru");emptyState.setTextColor(0xffe2e2e2);emptyState.setTextSize(15);emptyState.setGravity(Gravity.CENTER);displayStage.addView(emptyState,new FrameLayout.LayoutParams(-1,-1));
        fullStats=diagnosticText();diagnosticBottom=diagnosticText();fullStats.setMaxLines(3);diagnosticBottom.setMaxLines(6);
        FrameLayout.LayoutParams top=new FrameLayout.LayoutParams(-1,-2,Gravity.TOP);FrameLayout.LayoutParams bottom=new FrameLayout.LayoutParams(-1,-2,Gravity.BOTTOM);
        displayStage.addView(fullStats,top);displayStage.addView(diagnosticBottom,bottom);
        displayStage.setOnClickListener(view->{if(!hasSource())return;if(fullscreenMode){controlsVisible=!controlsVisible;refreshMenuLayout();}else setFullscreen(true);});
        displayStage.setContentDescription("Video · klepnutím celá obrazovka alebo zobrazenie ovládania");

        playerActions=row();playerActions.setPadding(dp(8),dp(2),dp(8),dp(2));
        modeGroup=new MaterialButtonToggleGroup(this);modeGroup.setSingleSelection(true);modeGroup.setSelectionRequired(true);
        rawId=View.generateViewId();aiId=View.generateViewId();schemeId=View.generateViewId();
        int[] modeIds={rawId,aiId,schemeId};String[] modeNames={"RAW","AI","2D"};
        for(int i=0;i<3;i++){MaterialButton bt=RoadVisionUi.segment(this,modeNames[i]);bt.setId(modeIds[i]);modeGroup.addView(bt,new LinearLayout.LayoutParams(0,dp(48),1));}
        modeGroup.check(schematic?schemeId:aiId);modeGroup.addOnButtonCheckedListener((group,id,checked)->{if(!checked||syncMode)return;preferredView=id==rawId?0:id==schemeId?2:1;saveInt("preferred_view",preferredView);applyPreferredView(live||replay);});
        playerActions.addView(modeGroup,new LinearLayout.LayoutParams(0,dp(48),1));
        screenshotButton=RoadVisionUi.icon(this,R.drawable.rv_capture,"Uložiť snímku",view->captureScreenshot());
        fullToggle=RoadVisionUi.icon(this,R.drawable.rv_fullscreen,"Celá obrazovka",view->setFullscreen(!fullscreenMode));
        playerActions.addView(screenshotButton,new LinearLayout.LayoutParams(dp(48),dp(48)));playerActions.addView(fullToggle,new LinearLayout.LayoutParams(dp(48),dp(48)));
        mediaColumn.addView(playerActions);replayBar=player.controls;mediaColumn.addView(replayBar,new LinearLayout.LayoutParams(-1,-2));

        settingsScroll=new ScrollView(this);settingsScroll.setFillViewport(true);settingsScroll.setClipToPadding(false);settingsScroll.setPadding(dp(12),dp(8),dp(12),dp(12));
        LinearLayout cfg=new LinearLayout(this);cfg.setOrientation(LinearLayout.VERTICAL);settingsScroll.addView(cfg);body.addView(settingsScroll,new LinearLayout.LayoutParams(-1,0,1f));
        LinearLayout detection=RoadVisionUi.section(this,cfg,"AI detekcia","Vyber moduly, ktoré majú bežať.");
        roadBox=check("Jazdné pruhy a cesta",road,v->{road=v;saveBool("ai_road",v);invalidateAiFeatures();});detection.addView(roadBox);
        objBox=check("Vozidlá a objekty",objects,v->{objects=v;saveBool("ai_objects",v);invalidateAiFeatures();});detection.addView(objBox);
        lightBox=check("Semafory a farba",trafficLights,v->{trafficLights=v;saveBool("ai_lights",v);invalidateAiFeatures();});detection.addView(lightBox);
        signBox=check("Dopravné značky",signs,v->{signs=v;saveBool("ai_signs",v);invalidateAiFeatures();});detection.addView(signBox);
        detailLightBox=check("Detail semaforov · druhý prechod",detailLights,v->{detailLights=v;saveBool("ai_detail_lights",v);invalidateAiFeatures();});detection.addView(detailLightBox);
        identifyBox=check("Značka a model automobilu",identifyCars,v->{identifyCars=v;saveBool("ai_identify",v);invalidateAiFeatures();});detection.addView(identifyBox);
        detection.addView(button("Iba semafory",v->onlyTrafficLights()));
        LinearLayout sensitivity=RoadVisionUi.section(this,cfg,"Citlivosť","Samostatné prahy; zmena prepočíta pozastavenú snímku.");sensitivity.addView(thresholdControls());
        LinearLayout sceneSettings=RoadVisionUi.section(this,cfg,"Scéna a filtre","Experimentálna geometria. Neurčené smery zostávajú sivé; zóny ignorovania zapni iba pre interiér.");
        sceneSettings.addView(check("Perspektívna 2.5D scéna",sceneRenderer,v->{sceneRenderer=v;saveBool("scene_renderer",v);invalidateAiFeatures();}));
        sceneSettings.addView(check("Prísnejšie overovanie chodcov",strictPedestrian,v->{strictPedestrian=v;saveBool("strict_pedestrian",v);invalidateAiFeatures();}));
        sceneSettings.addView(check("Ignorovať ľavý dolný roh (25 % × 44 %)",ignoreLeft,v->{ignoreLeft=v;saveBool("ignore_left",v);invalidateAiFeatures();}));
        sceneSettings.addView(check("Ignorovať pravý dolný roh (25 % × 44 %)",ignoreRight,v->{ignoreRight=v;saveBool("ignore_right",v);invalidateAiFeatures();}));
        sceneSettings.addView(check("Ignorovať spodných 17 %",ignoreBottom,v->{ignoreBottom=v;saveBool("ignore_bottom",v);invalidateAiFeatures();}));
        LinearLayout performance=RoadVisionUi.section(this,cfg,"Výkon a zobrazenie","Nastavenia akcelerácie a diagnostika.");
        quality=new Spinner(this);quality.setAdapter(new ArrayAdapter<String>(this,android.R.layout.simple_spinner_dropdown_item,new String[]{"Balanced · 1280 px","Fast · 960 px","Eco · 640 px"}));
        quality.setSelection(captureLongEdge==640?2:captureLongEdge==960?1:0);
        quality.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener(){public void onItemSelected(AdapterView<?> a,View v,int p,long id){int n=new int[]{1280,960,640}[p];if(n!=captureLongEdge){captureLongEdge=n;saveInt("capture_long_edge",n);invalidateAiFeatures();}}public void onNothingSelected(AdapterView<?> a){}});
        performance.addView(text("Maximálne rozlíšenie snímky",13,0));performance.addView(quality,new LinearLayout.LayoutParams(-1,dp(48)));
        backend=new Spinner(this);backend.setAdapter(new ArrayAdapter<String>(this,android.R.layout.simple_spinner_dropdown_item,backendLabels()));syncBackendSelection();performance.addView(text("AI akcelerátor",13,0));performance.addView(backend,new LinearLayout.LayoutParams(-1,dp(48)));
        backendState=text("Načítavam modely…",12,0);performance.addView(backendState);backend.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener(){public void onItemSelected(AdapterView<?> a,View v,int pos,long id){if(pos>=0&&pos<availableBackends.size())switchAccelerator(availableBackends.get(pos));}public void onNothingSelected(AdapterView<?> a){}});
        diagnosticsSwitch=check("Diagnostika vo videu",diagnostics,v->{diagnostics=v;settings.edit().putBoolean("diagnostics_overlay",v).apply();refreshFullStats();refreshMenuLayout();});performance.addView(diagnosticsSwitch);
        performance.addView(button("Performance monitor",v->showPerformance()));
        LinearLayout models=RoadVisionUi.section(this,cfg,"AI modely","Lokálne modely a import vlastných značiek.");
        signState=text("Značky: načítavam model…",13,0);models.addView(signState);
        importModel=button("Importovať ONNX značiek",v->modelPicker.launch(new String[]{"application/octet-stream","application/onnx","*/*"}));models.addView(importModel);
        status=text("Načítavam lokálne modely…",12,0);status.setMaxLines(8);models.addView(status);
        models.addView(button("Vehicle Intelligence",v->{stopSource();startActivity(new Intent(this,VehicleActivity.class));}));
        LinearLayout logs=RoadVisionUi.section(this,cfg,"Záznam a súkromie","GPS a OCR iba pri živej kamere.");
        gpsBox=check("GPS pri kamere",gps,v->{gps=v;saveBool("gps_enabled",v);if(!v)stopLocation();else if(live)startLocation(true);});logs.addView(gpsBox);
        recordBox=check("Zapisovať dopravné značky",recordSigns,v->{recordSigns=v;saveBool("record_signs",v);});logs.addView(recordBox);
        plateBox=check("EČV · experimentálne OCR",plates,v->{if(v&&!plates)new MaterialAlertDialogBuilder(this).setTitle("Lokálne čítanie EČV").setMessage("Iba na oprávnené testovanie. Dva zhodné OCR výsledky, jeden záznam na EČV v relácii. Môže obsahovať chyby a osobné údaje. Žiadny cloud ani identifikácia majiteľa.").setPositiveButton("Zapnúť",(dialog,w)->{plates=true;saveBool("plates_opt_in",true);ocrStatus="OCR čaká na vozidlo";}).setNegativeButton("Nie",(dialog,w)->plateBox.setChecked(false)).setOnCancelListener(dialog->plateBox.setChecked(false)).show();else if(!v){plates=false;saveBool("plates_opt_in",false);ocrStatus="EČV vypnuté";log.resetPending();}});logs.addView(plateBox);
        logSummary=text("Záznam: 0",12,0);logs.addView(logSummary);
        LinearLayout logBar=row();showLog=button("Detekcie",v->showEvents());exportCsv=button("CSV",v->exportEvents());clearLog=button("Vymazať",v->confirmClear());for(Button bt:new Button[]{showLog,exportCsv,clearLog})addWeighted(logBar,bt);logs.addView(logBar);
        TextView warning=text("Výskumný prototyp, nie ADAS. Obsluha iba pri státí alebo spolujazdcom.",12,0);warning.setPadding(dp(8),dp(12),dp(8),dp(12));cfg.addView(warning);
        getOnBackPressedDispatcher().addCallback(this,new androidx.activity.OnBackPressedCallback(true){public void handleOnBackPressed(){if(fullscreenMode)setFullscreen(false);else{setEnabled(false);getOnBackPressedDispatcher().onBackPressed();}}});
        setContentView(root);applyResponsiveLayout();refreshMenuLayout();ViewCompat.requestApplyInsets(root);
        roadFile=new File(getFilesDir(),"yolop.onnx");signFile=new File(getFilesDir(),"signs.onnx");
        loadModels();
    }
    private int settingInt(String key,int fallback){try{return settings.getInt(key,fallback);}catch(ClassCastException e){return fallback;}}
    private boolean settingBool(String key,boolean fallback){try{return settings.getBoolean(key,fallback);}catch(ClassCastException e){return fallback;}}
    private void saveInt(String key,int value){settings.edit().putInt(key,value).apply();}
    private void saveBool(String key,boolean value){settings.edit().putBoolean(key,value).apply();}
    private float restoredThreshold(String key,int fallback){return Math.max(10,Math.min(90,settingInt(key,fallback)))/100f;}
    private void restoreSettings(){
        threshold=restoredThreshold("threshold_objects",35);
        lightThreshold=restoredThreshold("threshold_lights",60);
        signThreshold=restoredThreshold("threshold_signs",55);pedestrianThreshold=restoredThreshold("threshold_pedestrian",65);bikeThreshold=restoredThreshold("threshold_bike",45);
        strictPedestrian=settingBool("strict_pedestrian",true);ignoreLeft=settingBool("ignore_left",false);ignoreRight=settingBool("ignore_right",false);ignoreBottom=settingBool("ignore_bottom",false);sceneRenderer=settingBool("scene_renderer",true);
        road=settingBool("ai_road",true);objects=settingBool("ai_objects",true);
        trafficLights=settingBool("ai_lights",true);signs=settingBool("ai_signs",true);
        detailLights=settingBool("ai_detail_lights",false);identifyCars=settingBool("ai_identify",false);
        diagnostics=settingBool("diagnostics_overlay",false);
        gps=settingBool("gps_enabled",true);recordSigns=settingBool("record_signs",true);
        // Only a previously explicit positive consent is restored, not an unconfirmed dialog.
        plates=settingBool("plates_opt_in",false);ocrStatus=plates?"OCR čaká na vozidlo":"EČV vypnuté";
        int edge=settingInt("capture_long_edge",1280);captureLongEdge=edge==640||edge==960||edge==1280?edge:1280;
        int view=settingInt("preferred_view",1);preferredView=view>=0&&view<=2?view:1;
        schematic=preferredView==2;displayMode=1;
    }
    private void applyPreferredView(boolean rawAvailable){
        schematic=preferredView==2;setDisplayMode(rawAvailable&&preferredView==0?2:1);
    }
    boolean hasSource(){return live||replay||active||displayed!=null;}
    void addWeighted(LinearLayout row,View v){LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,dp(48),1);lp.setMargins(dp(2),0,dp(2),0);row.addView(v,lp);}
    TextView diagnosticText(){TextView t=new TextView(this);t.setTextColor(0xfff4f4f4);t.setTextSize(11);t.setTypeface(Typeface.MONOSPACE);t.setPadding(dp(8),dp(5),dp(8),dp(5));t.setBackgroundColor(0xb8000000);t.setVisibility(View.GONE);t.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);return t;}
    void applyResponsiveLayout(){
        boolean wide=getResources().getConfiguration().orientation==Configuration.ORIENTATION_LANDSCAPE&&!fullscreenMode;
        body.setOrientation(wide?LinearLayout.HORIZONTAL:LinearLayout.VERTICAL);
        mediaColumn.setLayoutParams(wide?new LinearLayout.LayoutParams(0,-1,1.7f):new LinearLayout.LayoutParams(-1,0,fullscreenMode?1f:1.35f));
        settingsScroll.setLayoutParams(wide?new LinearLayout.LayoutParams(0,-1,1f):new LinearLayout.LayoutParams(-1,0,1f));
    }
    void setFullscreen(boolean full){
        if(fullscreenMode==full)return;
        fullscreenMode=full;controlsVisible=true;
        // Never touch the player, surface, AI revision, visualization or media clock here.
        applyResponsiveLayout();
        WindowInsetsControllerCompat controller=WindowCompat.getInsetsController(getWindow(),root);
        if(full){controller.setSystemBarsBehavior(WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);controller.hide(WindowInsetsCompat.Type.systemBars());}
        else controller.show(WindowInsetsCompat.Type.systemBars());
        fullToggle.setIconResource(full?R.drawable.rv_fullscreen_exit:R.drawable.rv_fullscreen);
        fullToggle.setContentDescription(full?"Ukončiť celú obrazovku":"Celá obrazovka");fullToggle.setTooltipText(full?"Ukončiť celú obrazovku":"Celá obrazovka");
        refreshMenuLayout();ViewCompat.requestApplyInsets(root);
    }
    void setDisplayMode(int mode){
        if(mode==0){setFullscreen(false);return;}
        if(mode==2&&!live&&!replay)mode=1;
        displayMode=mode;if(replay){replayRevision++;replayDirty=true;cameraFrameReady=false;}
        syncMode=true;modeGroup.check(mode==2?rawId:schematic?schemeId:aiId);syncMode=false;
        updateCameraLayers();refreshFullStats();
    }
    void refreshMenuLayout(){
        if(toolbar==null||settingsScroll==null)return;
        toolbar.setVisibility(fullscreenMode?View.GONE:View.VISIBLE);
        sourceBar.setVisibility(fullscreenMode?View.GONE:View.VISIBLE);
        settingsScroll.setVisibility(fullscreenMode?View.GONE:View.VISIBLE);
        boolean show=!fullscreenMode||controlsVisible;
        playerActions.setVisibility(show?View.VISIBLE:View.GONE);
        replayBar.setVisibility(replay&&show?View.VISIBLE:View.GONE);
        boolean overlay=diagnostics&&hasSource();fullStats.setVisibility(overlay?View.VISIBLE:View.GONE);diagnosticBottom.setVisibility(overlay?View.VISIBLE:View.GONE);
        player.setDiagnostics(diagnostics);
        screenshotButton.setEnabled(hasSource());fullToggle.setEnabled(hasSource()||fullscreenMode);
        if(modeGroup.findViewById(rawId)!=null)modeGroup.findViewById(rawId).setEnabled(live||replay);
    }
    void updateCameraLayers(){
        previewView.setVisibility(live?View.VISIBLE:View.GONE);
        // Keep the same TextureView attached and visible under the AI bitmap in both layouts.
        player.texture.setVisibility(replay?View.VISIBLE:View.GONE);
        analyzed.setVisibility((live||replay)?(displayMode==2||!cameraFrameReady||aiFault?View.GONE:View.VISIBLE):(displayed!=null?View.VISIBLE:View.GONE));
        emptyState.setVisibility(hasSource()?View.GONE:View.VISIBLE);
    }
    void captureScreenshot(){
        if(!hasSource()||displayStage.getWidth()<1||displayStage.getHeight()<1)return;
        int[] xy=new int[2];displayStage.getLocationInWindow(xy);
        Rect region=new Rect(xy[0],xy[1],xy[0]+displayStage.getWidth(),xy[1]+displayStage.getHeight());
        Bitmap shot=Bitmap.createBitmap(region.width(),region.height(),Bitmap.Config.ARGB_8888);
        screenshotButton.setEnabled(false);
        try{android.view.PixelCopy.request(getWindow(),region,shot,result->{
            if(closed||result!=android.view.PixelCopy.SUCCESS){shot.recycle();if(!closed){screenshotButton.setEnabled(true);Toast.makeText(this,"Snímku sa nepodarilo zachytiť.",Toast.LENGTH_SHORT).show();}return;}
            screenshotButton.setEnabled(hasSource());
            try{screenshotWorker.execute(()->saveScreenshot(shot));}catch(java.util.concurrent.RejectedExecutionException e){shot.recycle();}
        },new android.os.Handler(android.os.Looper.getMainLooper()));}
        catch(RuntimeException e){shot.recycle();screenshotButton.setEnabled(hasSource());Toast.makeText(this,"Snímka nedostupná.",Toast.LENGTH_SHORT).show();}
    }
    void saveScreenshot(Bitmap shot){
        Uri uri=null;String result;
        try{
            android.content.ContentValues values=new android.content.ContentValues();
            values.put(android.provider.MediaStore.Images.Media.DISPLAY_NAME,"RoadVision_"+System.currentTimeMillis()+".png");
            values.put(android.provider.MediaStore.Images.Media.MIME_TYPE,"image/png");
            values.put(android.provider.MediaStore.Images.Media.RELATIVE_PATH,"Pictures/SKYCOM Road Vision");
            values.put(android.provider.MediaStore.Images.Media.IS_PENDING,1);
            uri=getContentResolver().insert(android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI,values);if(uri==null)throw new IOException("MediaStore");
            try(OutputStream out=getContentResolver().openOutputStream(uri)){if(out==null||!shot.compress(Bitmap.CompressFormat.PNG,100,out))throw new IOException("PNG");}
            values.clear();values.put(android.provider.MediaStore.Images.Media.IS_PENDING,0);getContentResolver().update(uri,values,null,null);result="Snímka uložená · Galéria";
        }catch(Exception e){if(uri!=null)try{getContentResolver().delete(uri,null,null);}catch(Exception ignored){}result="Snímku sa nepodarilo uložiť";}
        finally{shot.recycle();}
        final String msg=result;runOnUiThread(()->{if(!closed)Toast.makeText(this,msg,Toast.LENGTH_SHORT).show();});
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
    void chooseAccelerator(){new MaterialAlertDialogBuilder(this).setTitle("AI akcelerátor").setSingleChoiceItems(backendLabels(),availableBackends.indexOf(accelerator),(dialog,which)->{dialog.dismiss();if(which>=0&&which<availableBackends.size())switchAccelerator(availableBackends.get(which));}).setNegativeButton("Zavrieť",null).show();}
    String backendReport(){RoadEngine current=engine;return "ORT EP: "+(current==null?"načítavam":RoadEngine.availableProviders())+"\nPožadovaný: "+BACKENDS[accelerator]+(loading?" · načítavam…":loadedAccelerator<0?" · modely nenačítané":" · načítaná voľba "+BACKENDS[loadedAccelerator])+(loadIssue.isEmpty()?"":"\n"+loadIssue)+(current==null?"":"\n"+current.backendReport());}
    void showPerformance(){android.os.PowerManager pm=(android.os.PowerManager)getSystemService(POWER_SERVICE);String thermal=pm==null?"?":String.valueOf(pm.getCurrentThermalStatus());new MaterialAlertDialogBuilder(this).setTitle("Performance monitor").setMessage(backendReport()+"\n\nAI výstup: "+String.format(Locale.US,"%.1f FPS",renderedFps)+"\nThermal status: "+thermal+" (0 = normálny, 6 = shutdown)\n\n"+lastMetrics+"\n\nProfil EP po 8 úspešných inferenciách; počty sú udalosti uzlov, nie percento výkonu NPU.").setPositiveButton("OK",null).show();}
    void invalidateAiFeatures(){modelRevision++;if(replay){replayRevision++;replayDirty=true;/* retain existing AI frame until replacement arrives */if(!player.playing())sampleReplay(generation);}}
    SceneOptions sceneOptions(){return new SceneOptions(pedestrianThreshold,bikeThreshold,strictPedestrian,ignoreLeft,ignoreRight,ignoreBottom,sceneRenderer);}
    int thresholdPercent(int type){return Math.round((type==0?threshold:type==1?lightThreshold:type==2?signThreshold:type==3?pedestrianThreshold:bikeThreshold)*100);}
    String thresholdText(int type){return new String[]{"Vozidlá a objekty","Semafory","Značky","Chodci","Motocykle a bicykle"}[type]+": "+thresholdPercent(type)+" %";}
    void setThresholdPercent(int type,int requested){
        int next=Math.max(10,Math.min(90,requested));if(next==thresholdPercent(type))return;
        if(type==0)threshold=next/100f;else if(type==1)lightThreshold=next/100f;else if(type==2)signThreshold=next/100f;else if(type==3)pedestrianThreshold=next/100f;else bikeThreshold=next/100f;
        settings.edit().putInt(new String[]{"threshold_objects","threshold_lights","threshold_signs","threshold_pedestrian","threshold_bike"}[type],next).apply();
        for(TextView[] labels:thresholdLabels)labels[type].setText(thresholdText(type));
        for(Slider[] sliders:thresholdSliders)if(Math.round(sliders[type].getValue())!=next)sliders[type].setValue(next);
        invalidateAiFeatures();refreshFullStats();
    }
    LinearLayout thresholdControls(){
        LinearLayout panel=new LinearLayout(this);panel.setOrientation(LinearLayout.VERTICAL);
        TextView[] labels=new TextView[5];Slider[] sliders=new Slider[5];
        for(int i=0;i<5;i++){final int type=i;LinearLayout line=row();TextView label=text(thresholdText(i),14,0);label.setGravity(Gravity.CENTER);labels[i]=label;
            line.addView(button("−5",v->setThresholdPercent(type,thresholdPercent(type)-5)),new LinearLayout.LayoutParams(0,dp(44),1));line.addView(label,new LinearLayout.LayoutParams(0,dp(44),3));line.addView(button("+5",v->setThresholdPercent(type,thresholdPercent(type)+5)),new LinearLayout.LayoutParams(0,dp(44),1));panel.addView(line);
            Slider seek=new Slider(this);sliders[i]=seek;seek.setValueFrom(10);seek.setValueTo(90);seek.setStepSize(1);seek.setValue(thresholdPercent(i));seek.addOnChangeListener((slider,value,user)->{if(user)setThresholdPercent(type,Math.round(value));});panel.addView(seek,new LinearLayout.LayoutParams(-1,dp(48)));
        }
        thresholdLabels.add(labels);thresholdSliders.add(sliders);panel.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener(){public void onViewAttachedToWindow(View v){}public void onViewDetachedFromWindow(View v){thresholdLabels.remove(labels);thresholdSliders.remove(sliders);}});
        return panel;
    }
    void onlyTrafficLights(){roadBox.setChecked(false);objBox.setChecked(false);signBox.setChecked(false);identifyBox.setChecked(false);plateBox.setChecked(false);lightBox.setChecked(true);invalidateAiFeatures();}
    void refreshFullStats(){
        if(backendState!=null){String report=backendReport();if(!report.contentEquals(backendState.getText()))backendState.setText(report);}
        if(fullStats==null||!diagnostics)return;
        android.os.PowerManager pm=(android.os.PowerManager)getSystemService(POWER_SERVICE);
        boolean rawReplay=replay&&displayMode==2;
        String top=(replay?"VIDEO":live?"KAMERA":"FOTO")+" · "+(displayMode==2?"RAW":schematic?"2D":"AI")+" · "+(rawReplay?"AI pozastavená":String.format(Locale.US,"%.1f FPS AI",renderedFps))+" · "+BACKENDS[accelerator]+" (voľba)"+(loading?" · načítavam":"")+(pm==null?"":" · thermal "+pm.getCurrentThermalStatus());
        if(replay)top+="\n"+player.diagnosticPosition(rawReplay);
        String bottom=(signs?"Model značiek: "+(signReady?signOrigin:"COCO · iba STOP")+"\n":"")+"Prahy "+thresholdPercent(0)+"/"+thresholdPercent(1)+"/"+thresholdPercent(2)+" % · "+captureLongEdge+" px"+(cameraProblem.isEmpty()?"":" · "+cameraProblem)+"\n"+(rawReplay?"RAW prehrávanie bez AI analýzy":lastMetrics.isEmpty()?"Čakám na AI výsledok":lastMetrics);
        if(!top.contentEquals(fullStats.getText()))fullStats.setText(top);if(!bottom.contentEquals(diagnosticBottom.getText()))diagnosticBottom.setText(bottom);
    }
    interface Change{void set(boolean v);}
    int dp(int x){return Math.round(x*getResources().getDisplayMetrics().density);}
    TextView text(String s,int size,int color){return RoadVisionUi.text(this,s,size); }
    LinearLayout row(){LinearLayout r=new LinearLayout(this);r.setGravity(Gravity.CENTER_VERTICAL);return r;}
    Button button(String t,View.OnClickListener l){return RoadVisionUi.button(this,t,l); }
    MaterialSwitch check(String t,boolean b,Change change){MaterialSwitch x=new MaterialSwitch(this);x.setText(t);x.setMinHeight(dp(48));x.setPadding(0,0,dp(4),0);x.setChecked(b);x.setOnCheckedChangeListener((view,z)->change.set(z));return x;}
    void message(String s){if(!closed)runOnUiThread(()->{if(!closed)status.setText(s);});}
    void buttons(){
        boolean ready=engine!=null&&!loading&&!closed;
        start.setEnabled(ready);photo.setEnabled(ready);video.setEnabled(ready);stop.setEnabled(hasSource());importModel.setEnabled(ready);
        if(backend!=null)backend.setEnabled(!loading&&!closed);if(backendState!=null)backendState.setText(backendReport());
        signState.setText(signReady?"Model značiek: "+signOrigin:objectReady?"Značky: iba STOP – plný model chýba":"Model značiek nie je načítaný");
        showLog.setEnabled(log.size()>0&&!active);exportCsv.setEnabled(log.size()>0&&!active);clearLog.setEnabled(log.size()>0&&!active);
        refreshMenuLayout();updateCameraLayers();
    }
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
        finally{final boolean ok=success;final String why=failure;runOnUiThread(()->{loading=false;if(closed)return;if(ok){android.util.Log.i("RoadVision","Model reload complete: "+BACKENDS[accel]);settings.edit().putInt("accelerator",accel).apply();loadIssue="";}else{loadIssue="Načítanie zlyhalo: "+why;if(loadedAccelerator>=0){accelerator=loadedAccelerator;syncBackendSelection();}Toast.makeText(this,loadIssue,Toast.LENGTH_LONG).show();}replayDirty=true;buttons();refreshFullStats();if(resumeReplayAfterLoad){resumeReplayAfterLoad=false;if(replay&&player.ready()&&!player.playing())player.toggle();}});}
    });}
    void requestCamera(){if(ContextCompat.checkSelfPermission(this,Manifest.permission.CAMERA)==PackageManager.PERMISSION_GRANTED)startCamera();else permission.launch(Manifest.permission.CAMERA);}
    void startCamera(){if(loading||engine==null||closed)return;stopSource();active=true;live=true;sourceAiDisabled=false;aiFault=false;cameraFrameReady=false;cameraProblem="";lastOcr=0;lastFix=null;log.resetPending();int token=++generation;lastUiFrame=0;renderedFps=0;applyPreferredView(true);buttons();startLocation(false);
        var future=ProcessCameraProvider.getInstance(this);
        future.addListener(()->{if(closed||token!=generation)return;try{provider=future.get();provider.unbindAll();preview=new Preview.Builder().setTargetRotation(previewView.getDisplay()==null?0:previewView.getDisplay().getRotation()).build();preview.setSurfaceProvider(previewView.getSurfaceProvider());analysis=new ImageAnalysis.Builder().setTargetRotation(previewView.getDisplay()==null?0:previewView.getDisplay().getRotation()).setTargetResolution(new android.util.Size(1280,720)).setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888).build();
            analysis.setAnalyzer(cameraWorker,proxy->{boolean acquired=false,handedOff=false;Bitmap src=null;try{if(closed||!active||loading||token!=generation||aiFault||pendingUi.get()||!cameraBusy.compareAndSet(false,true))return;acquired=true;long at=System.currentTimeMillis();DetectionLog.Fix fix=currentFix();src=proxy.toBitmap();int edge=Math.max(src.getWidth(),src.getHeight()),limit=captureLongEdge;if(edge>limit){Bitmap small=Bitmap.createScaledBitmap(src,Math.max(1,Math.round(src.getWidth()*limit/(float)edge)),Math.max(1,Math.round(src.getHeight()*limit/(float)edge)),true);if(small!=src)src.recycle();src=small;}int rotate=proxy.getImageInfo().getRotationDegrees();if(rotate!=0){Matrix matrix=new Matrix();matrix.postRotate(rotate);Bitmap rotated=Bitmap.createBitmap(src,0,0,src.getWidth(),src.getHeight(),matrix,true);if(rotated!=src)src.recycle();src=rotated;}final Bitmap frame=src;final int rev=modelRevision;worker.execute(()->{try{if(loading||rev!=modelRevision){frame.recycle();return;}process(frame,token,at,fix,true);}catch(Exception|LinkageError e){if(rev==modelRevision&&!loading)cameraAnalysisError(token,e);}finally{cameraBusy.set(false);}});handedOff=true;}catch(Exception|LinkageError e){cameraAnalysisError(token,e);}finally{proxy.close();if(acquired&&!handedOff){if(src!=null&&!src.isRecycled())src.recycle();cameraBusy.set(false);}}});
            try{provider.bindToLifecycle(this,CameraSelector.DEFAULT_BACK_CAMERA,preview,analysis);}catch(Exception bindError){android.util.Log.e("RoadVision","Preview + analysis binding failed",bindError);provider.unbindAll();provider.bindToLifecycle(this,CameraSelector.DEFAULT_BACK_CAMERA,preview);sourceAiDisabled=true;cameraAnalysisError(token,bindError);}
            if(!aiFault)message("Kamera pripravená · AI funkcie meníš bez zastavenia. AI výstup je synchronizovaný so snímkou.");
        }catch(Exception e){sourceError(token,e);}},ContextCompat.getMainExecutor(this));
    }
    void process(Bitmap src,int token)throws Exception{process(src,token,System.currentTimeMillis(),null,false);}
    void process(Bitmap src,int token,long at,DetectionLog.Fix fix,boolean camera)throws Exception{
        final int revision=modelRevision;try{if(token!=generation||closed||loading)return;RoadEngine local=engine;if(local==null)throw new IllegalStateException("Model not ready");if(lastEngineGeneration!=token||lastLiveModelRevision!=revision){local.resetIdentity();lastEngineGeneration=token;lastLiveModelRevision=revision;}
            RoadEngine.Result r=local.infer(src,road,objects||(camera&&plates),signs,trafficLights,threshold,lightThreshold,signThreshold,detailLights,identifyCars&&objects,schematic,camera,sceneOptions());
            if(camera&&token==generation&&live){if(recordSigns&&signs)for(RoadEngine.Box box:r.signBoxes)log.sign(box.name,box.score,at,fix,"camera");if(plates)scheduleOcr(src,r.vehicleBoxes,at,fix,token);}
            if(token!=generation||closed||revision!=modelRevision||loading||!pendingUi.compareAndSet(false,true)){r.image.recycle();return;}
            runOnUiThread(()->{try{if(token!=generation||closed||revision!=modelRevision||loading){r.image.recycle();return;}Bitmap old=displayed;displayed=r.image;analyzed.setImageBitmap(displayed);if(camera&&!aiFault)cameraFrameReady=true;updateCameraLayers();if(old!=null)old.recycle();long now=SystemClock.elapsedRealtime();if(lastUiFrame>0&&now>lastUiFrame){double instant=1000.0/(now-lastUiFrame);renderedFps=renderedFps==0?instant:renderedFps*.8+instant*.2;}lastUiFrame=now;lastMetrics=r.status.trim();status.setText(r.status+(camera?"\n"+ocrStatus+" · model značiek: "+(signReady?"OK":(objectReady?"iba STOP":"importovať ONNX")):""));if(now-lastSummaryAt>=500){updateLogSummary();lastSummaryAt=now;}refreshFullStats();}finally{pendingUi.set(false);}});
        }finally{src.recycle();}
    }
    void cameraAnalysisError(int token,Throwable e){
        if(token!=generation||closed)return;aiFault=true;android.util.Log.e("RoadVision","Camera AI failed",e);
        runOnUiThread(()->{if(token!=generation||closed)return;cameraProblem="AI chyba: "+e.getClass().getSimpleName();cameraFrameReady=false;setDisplayMode(2);status.setText(cameraProblem+": "+String.valueOf(e.getMessage()));Toast.makeText(this,"AI zlyhala, živá kamera zostáva aktívna. Zavri zdroj a otvor kameru znova.",Toast.LENGTH_LONG).show();});
    }
    void sourceError(int token,Exception e){android.util.Log.e("RoadVision","Source failed",e);runOnUiThread(()->{if(token==generation&&!closed){stopSource();setDisplayMode(0);status.setText("Analýza: "+e.getClass().getSimpleName()+" · "+e.getMessage());Toast.makeText(this,"Zdroj zlyhal: "+e.getClass().getSimpleName(),Toast.LENGTH_LONG).show();}});}
    void stopSource(){active=false;live=false;replay=false;resumeReplayAfterLoad=false;replayRevision++;if(player!=null)player.close();if(replayBar!=null)replayBar.setVisibility(View.GONE);generation++;aiFault=false;cameraFrameReady=false;cameraProblem="";lastUiFrame=0;renderedFps=0;stopLocation();log.resetPending();if(analysis!=null)analysis.clearAnalyzer();if(provider!=null)provider.unbindAll();previewView.setVisibility(View.GONE);if(displayed!=null){analyzed.setImageDrawable(null);displayed.recycle();displayed=null;}lastMetrics="";if(!closed){updateCameraLayers();if(displayMode==2)setDisplayMode(1);refreshMenuLayout();updateLogSummary();refreshFullStats();buttons();}}
    void analyzePhoto(Uri uri){if(loading||engine==null)return;active=true;int token=++generation;lastUiFrame=0;renderedFps=0;applyPreferredView(false);buttons();worker.execute(()->{
        try{ImageDecoder.Source s=ImageDecoder.createSource(getContentResolver(),uri);Bitmap b=ImageDecoder.decodeBitmap(s,(d,info,source)->{d.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);int max=Math.max(info.getSize().getWidth(),info.getSize().getHeight());if(max>1280)d.setTargetSampleSize((int)Math.ceil(max/1280.0));});process(b,token);}catch(Exception e){sourceError(token,e);}finally{finishSource(token);}
    });}
    void analyzeVideo(Uri uri){
        if(loading||engine==null||closed)return;
        active=true;replay=true;sourceAiDisabled=false;aiFault=false;cameraFrameReady=false;cameraProblem="";replayDirty=true;int token=++generation;replayRevision++;lastUiFrame=0;renderedFps=0;applyPreferredView(true);buttons();
        player.open(uri,()->{if(token!=generation||closed)return;replayRevision++;replayDirty=true;cameraFrameReady=false;aiFault=false;cameraProblem="";lastUiFrame=0;updateCameraLayers();refreshFullStats();},()->sampleReplay(token),err->{if(token==generation&&!closed)sourceError(token,new IOException(err));});
    }
    void sampleReplay(int token){
        if(closed||!replay||loading||token!=generation||displayMode==2||aiFault||!player.ready()||(!player.playing()&&!replayDirty)||!videoBusy.compareAndSet(false,true))return;
        Bitmap frame;
        try{frame=player.capture(captureLongEdge,replayDirty);}catch(RuntimeException e){videoBusy.set(false);return;}
        if(frame==null){videoBusy.set(false);return;}
        replayDirty=false;final int rev=replayRevision;final boolean lanes=road,objs=objects,sgn=signs,lights=trafficLights,id=identifyCars&&objects,scheme=schematic;final float th=threshold,lt=lightThreshold,st=signThreshold;final boolean detail=detailLights,temporalSigns=player.playing();final SceneOptions options=sceneOptions();final long mediaMs=player.position();
        worker.execute(()->{
            RoadEngine.Result result=null;boolean posted=false;
            try{
                if(token!=generation||rev!=replayRevision||closed)return;
                RoadEngine local=engine;if(local==null)return;
                if(lastEngineGeneration!=token||analyzedRevision!=rev){local.resetIdentity();lastEngineGeneration=token;analyzedRevision=rev;}
                result=local.infer(frame,lanes,objs,sgn,lights,th,lt,st,detail,id,scheme,temporalSigns,options);
                final RoadEngine.Result out=result;result=null;posted=true;
                runOnUiThread(()->{try{
                    if(token!=generation||rev!=replayRevision||closed||!replay){out.image.recycle();return;}
                    Bitmap old=displayed;displayed=out.image;analyzed.setImageBitmap(displayed);if(old!=null)old.recycle();cameraFrameReady=true;updateCameraLayers();
                    long now=SystemClock.elapsedRealtime();if(lastUiFrame>0&&now>lastUiFrame){double f=1000.0/(now-lastUiFrame);renderedFps=renderedFps==0?f:renderedFps*.8+f*.2;}lastUiFrame=now;
                    lastMetrics=out.status.trim();status.setText(out.status+"\nVideo AI sample: "+VideoReplay.time(mediaMs));player.setAnalyzed(mediaMs);refreshFullStats();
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
    void showEvents(){if(active)return;List<DetectionLog.Event> rows=log.snapshot();String[] items=new String[rows.size()];for(int i=0;i<rows.size();i++){DetectionLog.Event e=rows.get(rows.size()-1-i);items[i]=(e.type.equals("sign")?"Značka: ":"EČV kandidát: ")+e.value+(e.confidence==null?"":" · "+Math.round(e.confidence*100)+" %")+"\n"+java.time.Instant.ofEpochMilli(e.time)+(e.fix==null?" · GPS chýba":String.format(Locale.US," · %.6f, %.6f (±%.0f m)",e.fix.lat,e.fix.lon,e.fix.accuracy));}new MaterialAlertDialogBuilder(this).setTitle("Detekcie · "+rows.size()).setItems(items,(d,w)->{}).setPositiveButton("Zavrieť",null).show();}
    void exportEvents(){if(active||log.size()==0)return;List<DetectionLog.Event> snap=log.snapshot();boolean hasPlates=snap.stream().anyMatch(e->e.type.equals("plate_candidate"));if(hasPlates)new MaterialAlertDialogBuilder(this).setTitle("Export CSV").setMessage("EČV a poloha môžu byť osobné údaje. Exportuj ich len ak máš oprávnený účel. Súradnice označujú telefón, nie objekt.").setPositiveButton("Vrátane EČV",(d,w)->beginExport(snap,true)).setNeutralButton("Iba značky",(d,w)->beginExport(snap,false)).setNegativeButton("Zrušiť",null).show();else beginExport(snap,false);}
    void beginExport(List<DetectionLog.Event> snap,boolean include){exportSnapshot=snap;exportPlates=include;csvPicker.launch("road-vision-"+System.currentTimeMillis()+".csv");}
    void confirmClear(){if(active)return;new MaterialAlertDialogBuilder(this).setTitle("Vymazať záznam?").setMessage("Záznam je iba v pamäti aplikácie. Exportované CSV sa nevymažú.").setPositiveButton("Všetko",(d,w)->{log.clear();updateLogSummary();buttons();}).setNeutralButton("Iba EČV",(d,w)->{log.removePlates();updateLogSummary();buttons();}).setNegativeButton("Zrušiť",null).show();}
    @Override public void onConfigurationChanged(Configuration c){super.onConfigurationChanged(c);int rotation=previewView.getDisplay()==null?0:previewView.getDisplay().getRotation();if(preview!=null)preview.setTargetRotation(rotation);if(analysis!=null)analysis.setTargetRotation(rotation);applyResponsiveLayout();refreshMenuLayout();ViewCompat.requestApplyInsets(root);}
    @Override protected void onStop(){super.onStop();stopSource();}
    @Override protected void onDestroy(){closed=true;active=false;generation++;if(provider!=null)provider.unbindAll();worker.execute(()->{try{if(engine!=null)engine.close();}catch(Exception ignored){}});worker.shutdown();cameraWorker.shutdown();screenshotWorker.shutdown();if(player!=null)player.close();ocrWorker.execute(()->{if(recognizer!=null)recognizer.close();});ocrWorker.shutdown();if(displayed!=null)displayed.recycle();super.onDestroy();}
}
