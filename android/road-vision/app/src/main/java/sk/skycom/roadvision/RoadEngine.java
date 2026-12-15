package sk.skycom.roadvision;

import android.graphics.*;
import ai.onnxruntime.*;
import java.nio.FloatBuffer;
import java.util.*;
import java.util.regex.*;

final class RoadEngine implements AutoCloseable {
    private static final OrtEnvironment ENV=OrtEnvironment.getEnvironment();
    private volatile Model lanes, signs, coco;
    private static volatile String nativeDir="";
    static String availableProviders(){return OrtEnvironment.getAvailableProviders().toString();}
    static boolean hasNnapi(){return OrtEnvironment.getAvailableProviders().stream().anyMatch(p->p.name().equalsIgnoreCase("NNAPI"));}
    static boolean hasQnn(){return OrtEnvironment.getAvailableProviders().stream().anyMatch(p->p.name().equalsIgnoreCase("QNN"));}
    void configureNativeLibraries(String dir){nativeDir=dir==null?"":dir;if(nativeDir.isEmpty())return;try{String old=android.system.Os.getenv("ADSP_LIBRARY_PATH");String paths=nativeDir+";/vendor/lib/rfsa/adsp;/odm/lib/rfsa/adsp;/system/lib/rfsa/adsp;/system/vendor/lib/rfsa/adsp;/dsp";if(old!=null&&!old.isEmpty()&&!old.startsWith(nativeDir+";"))paths+=";"+old;android.system.Os.setenv("ADSP_LIBRARY_PATH",paths,true);android.util.Log.i("RoadVision","DSP library directory: "+nativeDir+"; HTP v79 stub="+new java.io.File(nativeDir,"libQnnHtpV79Stub.so").isFile()+"; skel="+new java.io.File(nativeDir,"libQnnHtpV79Skel.so").isFile());}catch(Exception ex){android.util.Log.w("RoadVision","DSP library path setup failed",ex);}}
    String backendReport(){Model l=lanes,c=coco,s=signs;return "YOLOP: "+(l==null?"nenačítaný":l.backend())+"\nYOLOX: "+(c==null?"nenačítaný":c.backend())+"\nZnačky: "+(s==null?"iba STOP / COCO":s.backend());}
    private final java.util.concurrent.ExecutorService objectWorker=java.util.concurrent.Executors.newSingleThreadExecutor();
    private static final class TimedBoxes {final List<Box> boxes;final long ms;TimedBoxes(List<Box> b,long t){boxes=b;ms=t;}}
    private VehicleClassifier classifier;
    private final TemporalObjectTracker lightTracker=new TemporalObjectTracker(),objectTracker=new TemporalObjectTracker(),signTracker=new TemporalObjectTracker();
    private final RecentSigns recentSigns=new RecentSigns();
    private final SceneFusionEngine fusion=new SceneFusionEngine();
    private final TeslaSceneRenderer sceneRenderer=new TeslaSceneRenderer();
    private final TemporalObjectTracker pedestrianTracker=new TemporalObjectTracker(),bikeTracker=new TemporalObjectTracker();
    private final SpeedSignVerifier speedVerifier=new SpeedSignVerifier();
    private final Map<Long,TrafficLightClassifier.Stability> lightColors=new HashMap<>();
    private int trackedWidth=-1,trackedHeight=-1;
    private void resetTracking(){lightTracker.clear();objectTracker.clear();signTracker.clear();pedestrianTracker.clear();bikeTracker.clear();fusion.clear();recentSigns.clear();lightColors.clear();trackedWidth=-1;trackedHeight=-1;}
    private TrafficLightClassifier.State observeLight(Bitmap image,RectF r){
        int l=Math.max(0,(int)Math.floor(r.left)),t=Math.max(0,(int)Math.floor(r.top)),rr=Math.min(image.getWidth(),(int)Math.ceil(r.right)),bb=Math.min(image.getHeight(),(int)Math.ceil(r.bottom));
        int w=rr-l,h=bb-t;if(w<6||h<6||Math.max(w,h)<9||w>256||h>256)return TrafficLightClassifier.State.UNKNOWN;
        int[] pixels=new int[w*h];image.getPixels(pixels,0,w,l,t,w,h);return TrafficLightClassifier.classify(pixels,w,h);
    }
    private List<TemporalObjectTracker.Observation> observations(List<Box> boxes){
        List<TemporalObjectTracker.Observation> out=new ArrayList<>();for(Box box:boxes){RectF r=box.rect;out.add(new TemporalObjectTracker.Observation(r.left,r.top,r.right,r.bottom,box.score,box.name,box.reliableLabel));}return out;
    }
    private List<Box> classifyLights(Bitmap image,List<Box> detected,float acquire,long now){
        List<Box> output=new ArrayList<>();Set<Long> present=new HashSet<>();
        for(TemporalObjectTracker.Result result:lightTracker.update(observations(detected),acquire,now)){
            TemporalObjectTracker.Observation o=result.geometry;RectF r=new RectF(o.left,o.top,o.right,o.bottom);present.add(result.id);
            TrafficLightClassifier.Stability stability=lightColors.computeIfAbsent(result.id,id->new TrafficLightClassifier.Stability());
            // Never reuse an old lamp color when current detection is weak or missing.
            TrafficLightClassifier.State state=stability.observe(result.retained?TrafficLightClassifier.State.UNKNOWN:observeLight(image,r));
            output.add(new Box(r,o.score,"Semafor",state.color,state,result.retained,true));
        }
        lightColors.keySet().retainAll(present);return output;
    }
    private void trackedGroup(List<Box> out,List<Box> group,TemporalObjectTracker tracker,float acquire,long now,boolean temporal,boolean requireConfirmed){
        if(!temporal){tracker.clear();for(Box box:group)if(box.score>=acquire){if(TemporalObjectTracker.heavy(box.name))out.add(new Box(box.rect,box.score,"Vozidlo",box.color));else out.add(box);}return;}
        for(TemporalObjectTracker.Result result:tracker.update(observations(group),acquire,now)){
            if(requireConfirmed&&!result.confirmed)continue;
            TemporalObjectTracker.Observation o=result.geometry;
            out.add(new Box(new RectF(o.left,o.top,o.right,o.bottom),o.score,result.label,Color.CYAN,null,result.retained,true));
        }
    }
    private List<Box> stabilizeObjects(List<Box> boxes,float acquire,long now,Bitmap image,SceneOptions options,boolean temporal){
        List<Box> out=new ArrayList<>(),cars=new ArrayList<>(),people=new ArrayList<>(),bikes=new ArrayList<>();
        for(Box box:boxes){RectF r=box.rect;if(options.excluded(r.centerX()/image.getWidth(),r.bottom/image.getHeight()))continue;
            if(box.name.equals("Chodec")){if(options.plausiblePerson(r.width(),r.height()))people.add(box);}
            else if(box.name.equals("Bicykel")||box.name.equals("Motocykel"))bikes.add(box);else cars.add(box);}
        trackedGroup(out,cars,objectTracker,acquire,now,temporal,false);
        trackedGroup(out,people,pedestrianTracker,options.pedestrian,now,temporal,options.strict);
        trackedGroup(out,bikes,bikeTracker,options.bike,now,temporal,false);
        return out;
    }
    private boolean supportsStop(Bitmap image,Box box){
        if(SignCatalog.of(box.name).kind!=SignCatalog.Kind.STOP)return true;
        RectF r=box.rect;int l=Math.max(0,(int)Math.floor(r.left)),top=Math.max(0,(int)Math.floor(r.top));
        int right=Math.min(image.getWidth(),(int)Math.ceil(r.right)),bottom=Math.min(image.getHeight(),(int)Math.ceil(r.bottom));
        int w=right-l,h=bottom-top;if(w<10||h<10||w>512||h>512)return false;
        int[] pixels=new int[w*h];image.getPixels(pixels,0,w,l,top,w,h);
        return StopEvidence.supportsStop(pixels,w,h);
    }
    private List<Box> stabilizeSigns(List<Box> boxes,float acquire,long now,boolean temporal){
        if(!temporal){signTracker.clear();recentSigns.clear();List<Box> out=new ArrayList<>();for(Box box:boxes)if(box.score>=acquire)out.add(box);return out;}
        List<Box> out=new ArrayList<>();
        for(TemporalObjectTracker.Result result:signTracker.update(observations(boxes),acquire,now)){
            if(!result.confirmed)continue;
            TemporalObjectTracker.Observation o=result.geometry;
            if(!result.retained)recentSigns.observe(result.label,now);
            out.add(new Box(new RectF(o.left,o.top,o.right,o.bottom),o.score,result.label,Color.rgb(255,161,65),null,result.retained,true));
        }
        return out;
    }
    private long nextClassify=0;
    private final List<Identity> identities=new ArrayList<>();
    private static final class Identity {final RectF rect;final String name;final long expires;Identity(RectF r,String n,long t){rect=new RectF(r);name=n;expires=t;}}
    static final class Result {
        final Bitmap image; final String status; final List<Box> vehicleBoxes,signBoxes;
        Result(Bitmap i,String s,List<Box> v,List<Box> signs){image=i;status=s;vehicleBoxes=v;signBoxes=signs;}
    }
    private static final class Model implements AutoCloseable {
        final MaskScratch maskScratch=new MaskScratch(); long preNs,runNs,postNs;
        String stageTimes(){return String.format(Locale.US," [pre %.1f / ORT %.1f / post %.1f ms]",preNs/1e6,runNs/1e6,postNs/1e6);}
        final String path; OrtSession session; volatile int accelerator; int profileRuns=0; volatile boolean cpuOnly=false; volatile String evidence=""; Bitmap inputBitmap; Canvas inputCanvas; final Paint resizePaint=new Paint(Paint.FILTER_BITMAP_FLAG); final Rect inputRect=new Rect(); int[] pixels; float[] tensorPixels; FloatBuffer inputBuffer; int width,height; String input,output; Map<Integer,String> labels=new HashMap<>();
        Model(String p,int accelerated)throws Exception {path=p;open(accelerated);}
        void open(int accelerated)throws Exception {
            final long initStart=android.os.SystemClock.elapsedRealtime();
            final String modelName=new java.io.File(path).getName();
            android.util.Log.i("RoadVision","ORT session start: "+modelName+" backend="+accelerated+" available="+OrtEnvironment.getAvailableProviders());
            if(session!=null){session.close();session=null;}
            try(OrtSession.SessionOptions options=new OrtSession.SessionOptions()){
                options.setIntraOpNumThreads(3);
                options.setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT);
                if(accelerated==1){
                    options.setLoggerId("RoadVision-"+modelName);
                    options.setSessionLogLevel(OrtLoggingLevel.ORT_LOGGING_LEVEL_VERBOSE);
                    options.setSessionLogVerbosityLevel(1);
                }
                if(accelerated==1){java.io.File lib=new java.io.File(nativeDir,"libQnnHtp.so");options.addQnn(Map.of("backend_path",lib.isFile()?lib.getAbsolutePath():"libQnnHtp.so","enable_htp_fp16_precision","1","htp_performance_mode","balanced"));}
                if(accelerated==2)options.addNnapi();
                if(accelerated!=0)options.enableProfiling(path+".ortprofile");
                session=ENV.createSession(path,options);android.util.Log.i("RoadVision","ORT session created: "+modelName+" backend="+accelerated+" in "+(android.os.SystemClock.elapsedRealtime()-initStart)+" ms; hardware assignment pending profile");accelerator=accelerated;cpuOnly=accelerated==0;profileRuns=0;evidence=accelerated==0?"":" · čakám na profil";
            }catch(Exception|LinkageError e){if(accelerated!=0){android.util.Log.w("RoadVision","Accelerator init failed; CPU fallback",e);open(0);evidence=" · fallback: "+errorText(e);return;}throw e;}
            try{
                input=session.getInputNames().iterator().next();
                TensorInfo info=(TensorInfo)session.getInputInfo().get(input).getInfo();
                long[] s=info.getShape();
                if(s.length!=4||s[0]!=1||s[1]!=3||s[2]<32||s[3]<32||s[2]>1280||s[3]>1280||info.type!=OnnxJavaType.FLOAT)throw new IllegalArgumentException("Model requires fixed FP32 NCHW [1,3,H,W], max 1280.");
                height=(int)s[2];width=(int)s[3];if(inputBitmap==null||inputBitmap.getWidth()!=width||inputBitmap.getHeight()!=height){if(inputBitmap!=null)inputBitmap.recycle();inputBitmap=Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888);inputCanvas=new Canvas(inputBitmap);pixels=new int[width*height];tensorPixels=new float[width*height*3];inputBuffer=java.nio.ByteBuffer.allocateDirect(width*height*3*4).order(java.nio.ByteOrder.nativeOrder()).asFloatBuffer();}output=session.getOutputNames().iterator().next();
                labels.clear();String names=session.getMetadata().getCustomMetadata().get("names");
                if(names!=null){
                    Matcher m=Pattern.compile("['\"]?(\\d+)['\"]?\\s*:\\s*['\"]([^'\"]+)['\"]").matcher(names);
                    while(m.find())labels.put(Integer.parseInt(m.group(1)),m.group(2));
                }
            }catch(Exception e){session.close();session=null;throw e;}
        }
        FloatBuffer prepare(Bitmap image,int left,int top,int rw,int rh,PixelTensor.Layout layout){
            inputCanvas.drawColor(Color.rgb(114,114,114));
            inputRect.set(left,top,left+rw,top+rh);
            inputCanvas.drawBitmap(image,null,inputRect,resizePaint);
            inputBitmap.getPixels(pixels,0,width,0,0,width,height);
            PixelTensor.pack(pixels,tensorPixels,layout);
            inputBuffer.clear();
            inputBuffer.put(tensorPixels);
            inputBuffer.flip();
            return inputBuffer;
        }
        static String errorText(Throwable e){String msg=e.getClass().getSimpleName()+": "+String.valueOf(e.getMessage());return msg.length()>240?msg.substring(0,240):msg;}
        String backend(){return (cpuOnly?"ARM64 CPU · 3 vlákna":accelerator==1?"QNN HTP":accelerator==2?"NNAPI":"CPU")+evidence;}
        void profile(){if(accelerator==0||++profileRuns!=8)return;try{String file=session.endProfiling();org.json.JSONArray events=new org.json.JSONArray(new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(file)),java.nio.charset.StandardCharsets.UTF_8));Map<String,Integer> counts=new TreeMap<>();for(int i=0;i<events.length();i++){org.json.JSONObject event=events.optJSONObject(i);if(event==null||!"Node".equals(event.optString("cat")))continue;org.json.JSONObject a=event.optJSONObject("args");if(a==null)continue;String provider=a.optString("provider");if(!provider.isEmpty())counts.merge(provider,1,Integer::sum);}boolean qnn=counts.keySet().stream().anyMatch(x->x.toLowerCase(Locale.ROOT).contains("qnn"));boolean nn=counts.keySet().stream().anyMatch(x->x.toLowerCase(Locale.ROOT).contains("nnapi"));cpuOnly=!counts.isEmpty()&&counts.keySet().stream().allMatch(x->x.equals("CPUExecutionProvider"));evidence=" · "+(counts.isEmpty()?"EP nepotvrdený":(cpuOnly?"nulový offload · ":((accelerator==1&&!qnn||accelerator==2&&!nn)?"bez potvrdeného akcelerátora · ":""))+counts.toString());android.util.Log.i("RoadVision",path+evidence);new java.io.File(file).delete();}catch(Exception ex){evidence=" · profil nedostupný";}}
        OrtSession.Result run(FloatBuffer data)throws Exception {
            try(OnnxTensor t=OnnxTensor.createTensor(ENV,data,new long[]{1,3,height,width})){
                try{OrtSession.Result result=session.run(Collections.singletonMap(input,t));profile();return result;}
                catch(OrtException e){if(accelerator==0)throw e;android.util.Log.w("RoadVision","Accelerator inference failed",e);open(0);evidence=" · fallback: "+errorText(e);return session.run(Collections.singletonMap(input,t));}
            }
        }
        public void close()throws OrtException {if(session!=null){session.close();session=null;}if(inputBitmap!=null){inputBitmap.recycle();inputBitmap=null;}inputCanvas=null;pixels=null;tensorPixels=null;inputBuffer=null;maskScratch.close();}
    }
    void loadRoad(String path,int accelerated)throws Exception{
        Model next=new Model(path,accelerated);
        if(!next.session.getOutputNames().containsAll(Arrays.asList("drive_area_seg","lane_line_seg","det_out"))){next.close();throw new IllegalArgumentException("Not a supported YOLOP graph");}
        if(lanes!=null)lanes.close();lanes=next;
    }
    void loadSigns(String path,int accelerated)throws Exception{
        Model next=new Model(path,accelerated);
        try{
            TensorInfo info=(TensorInfo)next.session.getOutputInfo().get(next.output).getInfo();
            long[] shape=info.getShape();
            if(info.type!=OnnxJavaType.FLOAT||next.session.getInputNames().size()!=1||next.session.getOutputNames().size()!=1||shape.length!=3||shape[0]!=1||shape[1]<5||shape[1]>512||shape[2]<=shape[1]||shape[2]>100000)throw new IllegalArgumentException("Expected one FP32 YOLO detect output [1,4+classes,N], no NMS");
            if(next.labels.size()!=(int)shape[1]-4||!java.util.stream.IntStream.range(0,(int)shape[1]-4).allMatch(i->next.labels.containsKey(i)&&!next.labels.get(i).trim().isEmpty()))throw new IllegalArgumentException("ONNX metadata must contain all class names.");
        }catch(Exception e){next.close();throw e;}
        if(signs!=null)signs.close();signs=next;
    }
    void loadObjects(String path,int accelerated)throws Exception{
        Model next=new Model(path,accelerated);
        long[] shape=((TensorInfo)next.session.getOutputInfo().get(next.output).getInfo()).getShape();
        if(next.width!=416||next.height!=416||!Arrays.equals(shape,new long[]{1,3549,85})){next.close();throw new IllegalArgumentException("Expected YOLOX Nano raw output [1,3549,85]");}
        if(coco!=null)coco.close();coco=next;
    }
    void resetIdentity(){identities.clear();nextClassify=0;resetTracking();}
    void loadIdentity(android.content.Context ctx)throws Exception{if(classifier==null){VehicleClassifier.install(ctx,m->{});classifier=new VehicleClassifier(ctx,true);}}
    static boolean vehicle(Box b){return Arrays.asList("Vozidlo","Motocykel","Autobus","Nákladné vozidlo").contains(b.name);}
    static List<Box> cocoBoxes(Model m,Bitmap image,float threshold,float lightThreshold,float signThreshold,boolean objects,boolean lights,boolean stopSigns,SceneOptions options)throws Exception{
        long start=System.nanoTime();int w=m.width,h=m.height,n=w*h;float ratio=Math.min(w/(float)image.getWidth(),h/(float)image.getHeight());int rw=Math.max(1,(int)(ratio*image.getWidth())),rh=Math.max(1,(int)(ratio*image.getHeight()));
        FloatBuffer data=m.prepare(image,0,0,rw,rh,PixelTensor.Layout.BGR_255);
        Map<Integer,String> classes=Map.of(0,"Chodec",1,"Bicykel",2,"Vozidlo",3,"Motocykel",5,"Autobus",7,"Nákladné vozidlo",9,"Semafor",11,"STOP");
        List<Box> boxes=new ArrayList<>();float minThreshold=Math.min(objects?Math.min(threshold,Math.min(TemporalObjectTracker.retentionThreshold(options.pedestrian),TemporalObjectTracker.retentionThreshold(options.bike))):1f,Math.min(lights?lightThreshold:1f,stopSigns?signThreshold:1f));
        m.preNs=System.nanoTime()-start;long runStart=System.nanoTime(),postStart;
        try(OrtSession.Result r=m.run(data)){postStart=System.nanoTime();m.runNs=postStart-runStart;OnnxTensor t=tensor(r,m.output);FloatBuffer d=t.getFloatBuffer();int index=0;
            for(int stride:new int[]{8,16,32})for(int y=0;y<h/stride;y++)for(int x=0;x<w/stride;x++,index++){
                int j=index*85,cls=0;float obj=d.get(j+4);if(!Float.isFinite(obj)||obj<minThreshold)continue;float best=d.get(j+5);for(int k=1;k<80;k++){float v=d.get(j+5+k);if(v>best){best=v;cls=k;}}
                float score=best*obj;float cutoff=cls==9?lightThreshold:cls==11?signThreshold:cls==0?TemporalObjectTracker.retentionThreshold(options.pedestrian):cls==1||cls==3?TemporalObjectTracker.retentionThreshold(options.bike):threshold;if(!Float.isFinite(score)||score<cutoff||!classes.containsKey(cls))continue;
                if(cls==9?!lights:cls==11?!stopSigns:!objects)continue;
                double cx=(d.get(j)+x)*stride,cy=(d.get(j+1)+y)*stride,bw=Math.exp(d.get(j+2))*stride,bh=Math.exp(d.get(j+3))*stride;
                if(!Double.isFinite(cx+cy+bw+bh))continue;
                RectF box=new RectF(clamp((float)((cx-bw/2)/ratio),0,image.getWidth()),clamp((float)((cy-bh/2)/ratio),0,image.getHeight()),clamp((float)((cx+bw/2)/ratio),0,image.getWidth()),clamp((float)((cy+bh/2)/ratio),0,image.getHeight()));
                boolean reliable=true;if(cls==5||cls==7){float competitor=Math.max(d.get(j+5+2),d.get(j+5+(cls==5?7:5)))*obj;reliable=TemporalObjectTracker.reliableHeavy(score,competitor);}
                boxes.add(new Box(box,score,classes.get(cls),cls==11?Color.rgb(255,161,65):Color.CYAN,null,false,reliable));
            }
        }
        boxes.sort((a,b)->Float.compare(b.score,a.score));List<Box> result=new ArrayList<>();for(Box b:boxes){if(b.rect.width()<2||b.rect.height()<2)continue;boolean duplicate=false;for(Box a:result)if(TemporalObjectTracker.family(a.name).equals(TemporalObjectTracker.family(b.name))&&iou(a.rect,b.rect)>.45){duplicate=true;break;}if(!duplicate)result.add(b);if(result.size()>=60)break;}m.postNs=System.nanoTime()-postStart;return result;
    }
    List<Box> identify(Bitmap src,List<Box> original,boolean enabled){
        if(!enabled||classifier==null)return original;
        long now=android.os.SystemClock.elapsedRealtime();identities.removeIf(i->now>i.expires);
        List<Box> cars=new ArrayList<>();for(Box b:original)if(!b.retained&&b.name.equals("Vozidlo")&&b.rect.width()>=120&&b.rect.height()>=80)cars.add(b);
        cars.sort((a,b)->Float.compare(b.rect.width()*b.rect.height(),a.rect.width()*a.rect.height()));
        if(now>=nextClassify&&!cars.isEmpty()){
            nextClassify=now+2200;Box target=cars.get(0);for(Box b:cars){if(identities.stream().noneMatch(i->iou(i.rect,b.rect)>.65)){target=b;break;}}
            int l=Math.max(0,(int)target.rect.left),t=Math.max(0,(int)target.rect.top),r=Math.min(src.getWidth(),(int)Math.ceil(target.rect.right)),b=Math.min(src.getHeight(),(int)Math.ceil(target.rect.bottom));
            if(r>l&&b>t){Bitmap crop=Bitmap.createBitmap(src,l,t,r-l,b-t);try{VehicleClassifier.Result pred=classifier.classify(crop);RectF match=target.rect;identities.removeIf(i->iou(i.rect,match)>.4);if(pred.accepted!=null&&pred.accepted.score>=.65){VehicleClassifier.Prediction p=pred.accepted;identities.add(new Identity(match,shortName(p),now+3000));}}catch(Exception|LinkageError ignored){}finally{if(crop!=src)crop.recycle();}}
        }
        List<Box> out=new ArrayList<>();Set<Identity> used=new HashSet<>();for(Box b:original){Identity best=null;float overlap=.65f;if(!b.retained&&b.name.equals("Vozidlo"))for(Identity id:identities)if(!used.contains(id)&&iou(id.rect,b.rect)>overlap){best=id;overlap=iou(id.rect,b.rect);}if(best!=null){used.add(best);out.add(new Box(b.rect,b.score,best.name,b.color));}else out.add(b);}return out;
    }
    boolean hasRoad(){return lanes!=null;}
    boolean hasSigns(){return signs!=null;}
    private static final class Input {
        final int w,h,padX,padY,rw,rh; final FloatBuffer data;
        Input(Bitmap b,Model m,boolean normalize){
            w=m.width;h=m.height;float scale=Math.min(w/(float)b.getWidth(),h/(float)b.getHeight());rw=Math.max(1,Math.round(b.getWidth()*scale));rh=Math.max(1,Math.round(b.getHeight()*scale));padX=(w-rw)/2;padY=(h-rh)/2;
            data=m.prepare(b,padX,padY,rw,rh,normalize?PixelTensor.Layout.RGB_IMAGENET:PixelTensor.Layout.RGB_01);
        }
        RectF transform(float x1,float y1,float x2,float y2,Bitmap b){
            float sx=b.getWidth()/(float)rw,sy=b.getHeight()/(float)rh;
            return new RectF(clamp((x1-padX)*sx,0,b.getWidth()),clamp((y1-padY)*sy,0,b.getHeight()),clamp((x2-padX)*sx,0,b.getWidth()),clamp((y2-padY)*sy,0,b.getHeight()));
        }
    }
    static float clamp(float a,float lo,float hi){return Math.max(lo,Math.min(hi,a));}
    static OnnxTensor tensor(OrtSession.Result r,String k){return (OnnxTensor)r.get(k).orElseThrow(()->new IllegalArgumentException("Missing output "+k));}
    private static final class MaskScratch {
        Bitmap bitmap; int[] pixels;
        void ensure(int w,int h){if(bitmap!=null&&bitmap.getWidth()==w&&bitmap.getHeight()==h)return;close();bitmap=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);pixels=new int[w*h];}
        void close(){if(bitmap!=null)bitmap.recycle();bitmap=null;pixels=null;}
    }
    static void mask(Canvas c,Bitmap b,Input in,OnnxTensor t,int color,MaskScratch scratch)throws Exception{
        long[] s=t.getInfo().getShape();if(s.length!=4||s[0]!=1||s[1]!=2)throw new IllegalArgumentException("Unexpected segmentation shape");
        int w=(int)s[3],h=(int)s[2],n=w*h;FloatBuffer d=t.getFloatBuffer();scratch.ensure(w,h);int[] px=scratch.pixels;
        for(int i=0;i<n;i++)px[i]=d.get(i+n)>d.get(i)?color:0;
        scratch.bitmap.setPixels(px,0,w,0,0,w,h);
        Rect src=new Rect(Math.round(in.padX*w/(float)in.w),Math.round(in.padY*h/(float)in.h),Math.round((in.padX+in.rw)*w/(float)in.w),Math.round((in.padY+in.rh)*h/(float)in.h));
        // The destination is a software Bitmap Canvas, so drawBitmap consumes the mask synchronously.
        c.drawBitmap(scratch.bitmap,src,new Rect(0,0,b.getWidth(),b.getHeight()),null);
    }
    private static boolean[] sampleMask(Input in,OnnxTensor tensor)throws Exception{
        long[] shape=tensor.getInfo().getShape();if(shape.length!=4||shape[0]!=1||shape[1]!=2)throw new IllegalArgumentException("Unexpected segmentation shape");
        int w=(int)shape[3],h=(int)shape[2],n=w*h,g=SceneFusionEngine.GRID;FloatBuffer f=tensor.getFloatBuffer();boolean[] out=new boolean[g*g];
        for(int y=0;y<g;y++)for(int x=0;x<g;x++){
            int xx=Math.min(w-1,Math.max(0,(int)((in.padX+(x+.5f)*in.rw/g)*w/in.w))),yy=Math.min(h-1,Math.max(0,(int)((in.padY+(y+.5f)*in.rh/g)*h/in.h))),i=yy*w+xx;
            out[y*g+x]=f.get(i+n)>f.get(i);
        }return out;
    }
    static final class Box {
        final RectF rect;final float score;final String name;final int color;final TrafficLightClassifier.State light;final boolean retained,reliableLabel;
        Box(RectF r,float s,String n,int c){this(r,s,n,c,null,false,true);}
        Box(RectF r,float s,String n,int c,TrafficLightClassifier.State light){this(r,s,n,c,light,false,true);}
        Box(RectF r,float s,String n,int c,TrafficLightClassifier.State light,boolean retained,boolean reliableLabel){rect=r;score=s;name=n;color=c;this.light=light;this.retained=retained;this.reliableLabel=reliableLabel;}
    }
    static float iou(RectF a,RectF b){float i=Math.max(0,Math.min(a.right,b.right)-Math.max(a.left,b.left))*Math.max(0,Math.min(a.bottom,b.bottom)-Math.max(a.top,b.top));return i/Math.max(1,a.width()*a.height()+b.width()*b.height()-i);}
    static List<Box> nms(List<Box> boxes){boxes.sort((a,b)->Float.compare(b.score,a.score));List<Box> out=new ArrayList<>();for(Box b:boxes){if(!Float.isFinite(b.score)||b.rect.width()<2||b.rect.height()<2)continue;boolean overlap=false;for(Box a:out)if(iou(a.rect,b.rect)>.5){overlap=true;break;}if(!overlap)out.add(b);if(out.size()>=60)break;}return out;}
    static String shortName(VehicleClassifier.Prediction p){
        String make=p.make.equalsIgnoreCase("Volkswagen")?"VW":p.make;
        String gen=p.generation==null?"":p.generation.trim();
        gen=gen.replaceAll("(?i)\\bgen(?:eration)?\\b","").trim();
        java.util.regex.Matcher m=java.util.regex.Pattern.compile("(?i)^(\\d+)(?:st|nd|rd|th)?$").matcher(gen);
        if(m.matches()){int i=Integer.parseInt(m.group(1));String[] roman={"","I","II","III","IV","V","VI","VII","VIII","IX","X"};if(i>0&&i<roman.length)gen=roman[i];}
        if(gen.equalsIgnoreCase(p.model)||gen.equalsIgnoreCase("unknown"))gen="";
        return (make+" "+p.model+(gen.isEmpty()?"":" "+gen)).trim();
    }
    static void drawBoxes(Canvas c,Bitmap b,List<Box> boxes,boolean schematic){
        SignPainter signPainter=new SignPainter();
        Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);float fs=Math.max(15,Math.min(b.getWidth(),b.getHeight())/34f);p.setTextSize(fs);p.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
        List<Box> ordered=new ArrayList<>(boxes);ordered.sort((x,y)->Float.compare(x.rect.bottom,y.rect.bottom));
        for(Box x:ordered){RectF r=x.rect;if(r.width()<3||r.height()<3)continue;
            boolean human=x.name.equals("Chodec"),bike=x.name.equals("Motocykel")||x.name.equals("Bicykel"),signal=x.name.equals("Semafor"),sign=x.color==Color.rgb(255,161,65);
            int color=x.retained?0xffa3b4c8:signal&&x.light!=null?x.light.color:sign?0xffffc66a:human?0xffefb5ff:signal?0xfff0d187:0xff7dd9e7;
            float w=r.width(),h=r.height(),cx=r.centerX(),cy=r.centerY(),stroke=Math.max(2,fs*.08f);p.setStrokeWidth(stroke);p.setStyle(Paint.Style.FILL);p.setColor(color);
            if(schematic){
                if(human){float rad=Math.min(w*.24f,h*.14f);c.drawCircle(cx,r.top+rad,rad,p);c.drawRoundRect(cx-w*.22f,r.top+h*.3f,cx+w*.22f,r.bottom-h*.3f,rad,rad,p);p.setStrokeWidth(Math.max(2,w*.13f));c.drawLine(cx-w*.08f,r.bottom-h*.33f,cx-w*.2f,r.bottom,p);c.drawLine(cx+w*.08f,r.bottom-h*.33f,cx+w*.2f,r.bottom,p);}
                else if(bike){p.setStyle(Paint.Style.STROKE);c.drawOval(new RectF(r.left,r.bottom-h*.35f,r.left+w*.38f,r.bottom),p);c.drawOval(new RectF(r.right-w*.38f,r.bottom-h*.35f,r.right,r.bottom),p);c.drawLine(r.left+w*.2f,r.bottom-h*.17f,cx,r.top+h*.25f,p);c.drawLine(cx,r.top+h*.25f,r.right-w*.2f,r.bottom-h*.17f,p);}
                else if(signal){drawTrafficLight(c,b,r,x.light,fs,p);}
                else if(sign){/* drawn below as a sign face and decorative post */}
                else{p.setColor(0xff536879);c.drawRoundRect(r,w*.14f,w*.14f,p);p.setColor(0xff9bb0c0);c.drawRoundRect(new RectF(r.left+w*.15f,r.top+h*.12f,r.right-w*.15f,r.top+h*.47f),w*.08f,w*.08f,p);p.setColor(0xffe6edf2);c.drawRoundRect(new RectF(r.left+w*.12f,r.bottom-h*.21f,r.left+w*.3f,r.bottom-h*.1f),2,2,p);c.drawRoundRect(new RectF(r.right-w*.3f,r.bottom-h*.21f,r.right-w*.12f,r.bottom-h*.1f),2,2,p);}
            }else{
                p.setStyle(Paint.Style.STROKE);float k=Math.min(w,h)*.25f;c.drawLine(r.left,r.top,r.left+k,r.top,p);c.drawLine(r.left,r.top,r.left,r.top+k,p);c.drawLine(r.right,r.top,r.right-k,r.top,p);c.drawLine(r.right,r.top,r.right,r.top+k,p);c.drawLine(r.left,r.bottom,r.left+k,r.bottom,p);c.drawLine(r.left,r.bottom,r.left,r.bottom-k,p);c.drawLine(r.right,r.bottom,r.right-k,r.bottom,p);c.drawLine(r.right,r.bottom,r.right,r.bottom-k,p);
            }
            SignCatalog symbol=sign?SignCatalog.of(x.name):null;
            if(symbol!=null&&(schematic||symbol.kind!=SignCatalog.Kind.TEXT)){
                float size=Math.min(b.getWidth()*.18f,Math.max(fs*(schematic?.90f:1.9f),Math.min(w,h)));
                float sx=clamp(cx-size/2,0,b.getWidth()-size),sy=clamp(schematic?cy-size/2:r.top-size-fs*.15f,0,b.getHeight()-size);
                int layer=x.retained?c.saveLayerAlpha(sx-size*.25f,sy,sx+size*1.25f,Math.min(b.getHeight(),sy+size*2.85f),150):-1;
                if(schematic)signPainter.post(c,sx,sy,size,b.getHeight());
                signPainter.draw(c,symbol,sx,sy,size);if(layer>=0)c.restoreToCount(layer);
            }
            if(schematic)continue; // all semantic labels hidden in 2D; icon faces remain
            p.setStyle(Paint.Style.FILL);String label=signal&&x.light!=null?"Semafor · "+(x.retained?"sledovaný":x.light.label):(symbol!=null?symbol.label:x.name)+(x.retained?" · sledované":"");float maxW=b.getWidth()*.9f;while(p.measureText(label)>maxW&&label.length()>4)label=label.substring(0,label.length()-2);float tw=p.measureText(label)+fs*.65f;float lx=clamp(cx-tw/2,0,Math.max(0,b.getWidth()-tw)),ly=symbol!=null&&symbol.kind!=SignCatalog.Kind.TEXT?Math.min(b.getHeight()-fs*.12f,r.bottom+fs*1.25f):Math.max(fs*1.35f,r.top-fs*.15f);
            p.setColor(0xd9111923);c.drawRoundRect(lx,ly-fs*1.25f,lx+tw,ly+fs*.1f,fs*.23f,fs*.23f,p);p.setColor(color);c.drawText(label,lx+fs*.32f,ly-fs*.16f,p);
        }
    }
    private static void drawTrafficLight(Canvas c,Bitmap image,RectF box,TrafficLightClassifier.State state,float fs,Paint p){
        float rad=Math.max(fs*.28f,Math.min(fs*.65f,box.height()/7f));
        float half=rad*1.55f,h=rad*8.6f;
        float cx=clamp(box.centerX(),half,Math.max(half,image.getWidth()-half));
        float top=clamp(box.centerY()-h*.5f,0,Math.max(0,image.getHeight()-h));
        p.setStyle(Paint.Style.FILL);p.setColor(0xff0a1018);c.drawRoundRect(cx-half,top,cx+half,top+h,rad*.65f,rad*.65f,p);
        p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(Math.max(1,rad*.14f));p.setColor(0xff738294);c.drawRoundRect(cx-half,top,cx+half,top+h,rad*.65f,rad*.65f,p);p.setStyle(Paint.Style.FILL);
        TrafficLightClassifier.State[] states={TrafficLightClassifier.State.RED,TrafficLightClassifier.State.AMBER,TrafficLightClassifier.State.GREEN};
        for(int i=0;i<3;i++){p.setColor(state==states[i]?states[i].color:0xff29323c);c.drawCircle(cx,top+rad*(1.55f+i*2.75f),rad,p);}
    }
    static List<Box> vehicles(OrtSession.Result r,Bitmap b,Input in,float threshold)throws Exception{
        OnnxTensor t=tensor(r,"det_out");long[] s=t.getInfo().getShape();if(s.length!=3||s[0]!=1||s[2]!=6)throw new IllegalArgumentException("Unexpected YOLOP det_out");
        FloatBuffer f=t.getFloatBuffer();List<Box> list=new ArrayList<>();for(int i=0;i<s[1];i++){int j=i*6;float score=f.get(j+4)*f.get(j+5);if(score<threshold||!Float.isFinite(score))continue;float x=f.get(j),y=f.get(j+1),w=f.get(j+2),h=f.get(j+3);list.add(new Box(in.transform(x-w/2,y-h/2,x+w/2,y+h/2,b),score,"Vozidlo",Color.CYAN));}return list;
    }
    static List<Box> signBoxes(Model m,OrtSession.Result r,Bitmap b,Input in,float threshold)throws Exception{
        OnnxTensor t=tensor(r,m.output);long[] s=t.getInfo().getShape();if(s.length!=3||s[0]!=1||s[1]<5||s[1]>512||s[2]<=s[1])throw new IllegalArgumentException("Unexpected sign output");
        int n=(int)s[2],classes=(int)s[1]-4;FloatBuffer f=t.getFloatBuffer();List<Box> list=new ArrayList<>();
        for(int i=0;i<n;i++){int cls=0;float best=f.get(4*n+i);for(int j=1;j<classes;j++){float q=f.get((4+j)*n+i);if(q>best){best=q;cls=j;}}if(!Float.isFinite(best)||best<threshold)continue;float x=f.get(i),y=f.get(n+i),w=f.get(2*n+i),h=f.get(3*n+i);list.add(new Box(in.transform(x-w/2,y-h/2,x+w/2,y+h/2,b),best,m.labels.getOrDefault(cls,"class "+cls),Color.rgb(255,161,65)));}return list;
    }
    Result infer(Bitmap image,boolean road,boolean objects,boolean sign,boolean lights,float threshold,float lightThreshold,float signThreshold,boolean detailLights,boolean identify,boolean schematic,boolean temporalSigns,SceneOptions options)throws Exception{
        long begin=System.nanoTime();
        long trackingTime=android.os.SystemClock.elapsedRealtime();if(trackedWidth!=image.getWidth()||trackedHeight!=image.getHeight()){resetTracking();trackedWidth=image.getWidth();trackedHeight=image.getHeight();}
        float lightRetention=TemporalObjectTracker.retentionThreshold(lightThreshold),objectRetention=TemporalObjectTracker.retentionThreshold(threshold),signRetention=temporalSigns?TemporalObjectTracker.retentionThreshold(signThreshold):signThreshold;
        Bitmap b=schematic?Bitmap.createBitmap(image.getWidth(),image.getHeight(),Bitmap.Config.ARGB_8888):image.copy(Bitmap.Config.ARGB_8888,true);Canvas c=new Canvas(b);if(schematic)c.drawColor(0xff111923);List<Box> boxes=new ArrayList<>(),vehicleDetections=new ArrayList<>(),signDetections=new ArrayList<>();StringBuilder status=new StringBuilder();
        LaneModel laneModel=LaneModel.empty();boolean newScene=schematic&&options.scene;
        boolean useCoco=coco!=null&&(objects||lights||(sign&&signs==null));boolean useLane=(road||(objects&&coco==null))&&lanes!=null;
        java.util.concurrent.CompletableFuture<TimedBoxes> objectFuture=null;
        if(useLane&&useCoco&&lanes.cpuOnly&&coco.cpuOnly){objectFuture=java.util.concurrent.CompletableFuture.supplyAsync(()->{long st=System.nanoTime();try{return new TimedBoxes(cocoBoxes(coco,image,objectRetention,lightRetention,signRetention,objects,lights,sign&&signs==null,options),(System.nanoTime()-st)/1000000);}catch(Exception ex){throw new java.util.concurrent.CompletionException(ex);}},objectWorker);}
        try{
        if(useLane){
            long start=System.nanoTime();Input p=new Input(image,lanes,true);long runStart=System.nanoTime(),postStart;lanes.preNs=runStart-start;
            try(OrtSession.Result r=lanes.run(p.data)){
                postStart=System.nanoTime();lanes.runNs=postStart-runStart;
                if(road){
                    OnnxTensor drive=tensor(r,"drive_area_seg"),lines=tensor(r,"lane_line_seg");
                    if(newScene)laneModel=fusion.extract(sampleMask(p,drive),sampleMask(p,lines),temporalSigns);
                    else{mask(c,b,p,drive,schematic?0xff344453:0x5020d992,lanes.maskScratch);mask(c,b,p,lines,schematic?0xffd5e0ed:0xdcffcf56,lanes.maskScratch);}
                }
                if(objects&&coco==null){vehicleDetections=nms(vehicles(r,b,p,objectRetention));boxes.addAll(vehicleDetections);}
            }
            long finish=System.nanoTime();lanes.postNs=finish-postStart;status.append("YOLOP ").append((finish-start)/1000000).append(" ms").append(lanes.stageTimes()).append(" · ").append(lanes.backend());
        }
        List<Box> generic=new ArrayList<>(),lightDetections=new ArrayList<>();if(useCoco){long st=System.nanoTime();TimedBoxes detected=objectFuture==null?new TimedBoxes(cocoBoxes(coco,image,objectRetention,lightRetention,signRetention,objects,lights,sign&&signs==null,options),(System.nanoTime()-st)/1000000):objectFuture.get();for(Box x:detected.boxes){if(x.name.equals("STOP")){if(sign&&signs==null)signDetections.add(x);}else if(x.name.equals("Semafor")){if(lights)lightDetections.add(x);}else if(objects){generic.add(x);}}status.append("\nYOLOX ").append(detected.ms).append(" ms").append(coco.stageTimes()).append(" · ").append(coco.backend());if(objectFuture!=null)status.append(" · paralelne s YOLOP");}
        if(objects){List<Box> stabilized=stabilizeObjects(coco!=null?generic:vehicleDetections,threshold,trackingTime,image,options,temporalSigns);generic=stabilized;vehicleDetections=new ArrayList<>();for(Box x:stabilized)if(vehicle(x)&&!x.retained)vehicleDetections.add(x);long held=stabilized.stream().filter(x->x.retained).count();status.append("\nObjekty: ").append(stabilized.size()-held).append(" detegované / ").append(held).append(" sledované");}else{objectTracker.clear();pedestrianTracker.clear();bikeTracker.clear();}
        if(sign&&signs!=null){long start=System.nanoTime();Input p=new Input(image,signs,false);try(OrtSession.Result r=signs.run(p.data)){signDetections=nms(signBoxes(signs,r,b,p,signRetention));}status.append("\nZnačky ").append((System.nanoTime()-start)/1000000).append(" ms · ").append(signs.backend());}
        else if(sign)status.append(coco!=null?"\nZnačky: iba STOP (COCO), širší model importuj":"\nModel značiek nie je načítaný.");
        List<Box> uncertainSigns=new ArrayList<>();
        if(sign){
            List<Box> verified=new ArrayList<>();
            long ocrStart=android.os.SystemClock.elapsedRealtime(),ocrDeadline=ocrStart+100;
            int attempts=0,agreed=0,corrected=0,uncertain=0,stopRejected=0;
            StringBuilder speedEvidence=new StringBuilder();
            // Larger crops first; at most two attempts and a shared 100 ms wait budget.
            signDetections.sort((x,y)->Float.compare(y.rect.width()*y.rect.height(),x.rect.width()*x.rect.height()));
            for(Box candidate:signDetections){
                SignCatalog symbol=SignCatalog.of(candidate.name);
                if(SpeedSignRules.speedKind(symbol.kind)){
                    if(candidate.score<signThreshold)continue;
                    int read=-1;if(attempts<2&&android.os.SystemClock.elapsedRealtime()<ocrDeadline){attempts++;read=speedVerifier.read(image,candidate.rect,ocrDeadline);}
                    String label=SpeedSignRules.verifiedLabel(symbol,read,temporalSigns);
                    if(speedEvidence.length()<90)speedEvidence.append(" ").append(symbol.speed).append("→").append(read<0?"?":read);
                    if(label!=null){
                        if(read==symbol.speed)agreed++;else{corrected++;recentSigns.clearSpeeds();}
                        verified.add(new Box(candidate.rect,candidate.score,label,candidate.color));
                    }else{
                        uncertain++;recentSigns.clearSpeeds();
                        uncertainSigns.add(new Box(candidate.rect,candidate.score,"Rýchlosť · neurčená",candidate.color));
                    }
                }else if(supportsStop(image,candidate))verified.add(candidate);
                else if(candidate.score>=signThreshold){stopRejected++;uncertainSigns.add(new Box(candidate.rect,candidate.score,"Značka · neurčená",Color.rgb(255,161,65)));}
            }
            signDetections=stabilizeSigns(verified,signThreshold,trackingTime,temporalSigns);
            // A retained STOP must still have red-field evidence at its last position.
            signDetections.removeIf(box->box.retained&&(SpeedSignRules.speedKind(SignCatalog.of(box.name).kind)||!supportsStop(image,box)));
            status.append("\nZnačky: ").append(signs==null?"COCO (iba STOP)":"špecializovaný ONNX").append(" · ").append(signDetections.size()).append(" potvrdené · ").append(stopRejected).append(" STOP nepotvrdené");
            if(attempts>0||uncertain>0)status.append("\nOCR limit: ").append(agreed).append(" zhoda / ").append(corrected).append(" návrh opravy / ").append(uncertain).append(" neisté · ").append(android.os.SystemClock.elapsedRealtime()-ocrStart).append(" ms · model→OCR").append(speedEvidence);
        }else{signTracker.clear();recentSigns.clear();}
        if(lights){long lightStart=System.nanoTime();if(detailLights&&coco!=null){long detailStart=System.nanoTime();int cropH=Math.max(1,Math.round(image.getHeight()*.65f));Bitmap crop=Bitmap.createBitmap(image,0,0,image.getWidth(),cropH);try{List<Box> extra=cocoBoxes(coco,crop,objectRetention,lightRetention,signThreshold,false,true,false,options);lightDetections.addAll(extra);lightDetections=nms(lightDetections);status.append("\nDetail semaforov ").append((System.nanoTime()-detailStart)/1000000).append(" ms");}finally{if(crop!=image)crop.recycle();}}lightDetections=classifyLights(image,lightDetections,lightThreshold,trackingTime);long heldLights=lightDetections.stream().filter(x->x.retained).count();status.append("\nSemafory: ").append(lightDetections.size()-heldLights).append(" detegované / ").append(heldLights).append(" sledované · farba (heuristika) ").append((System.nanoTime()-lightStart)/1000000).append(" ms");}else{lightTracker.clear();lightColors.clear();}
        if(newScene){long sceneStart=System.nanoTime();List<Box> controls=new ArrayList<>(signDetections);controls.addAll(uncertainSigns);SceneFrame scene=new SceneFrame(trackingTime,laneModel,generic,controls,lightDetections);sceneRenderer.render(c,b,scene);status.append("\nScéna 2.5D: ").append(laneModel.boundaries.size()).append(" hraníc / ").append(laneModel.regions.size()).append(" oblastí · smer neurčený · ").append((System.nanoTime()-sceneStart)/1000000).append(" ms");}else{drawBoxes(c,b,identify(image,generic,identify),schematic);drawBoxes(c,b,signDetections,schematic);drawBoxes(c,b,uncertainSigns,schematic);drawBoxes(c,b,lightDetections,schematic);}if(schematic&&sign)new SignPainter().strip(c,b,recentSigns.current(trackingTime),trackingTime);long ms=(System.nanoTime()-begin)/1000000;status.append("\nCelkom ").append(ms).append(" ms · ").append(String.format(Locale.US,"%.1f",1000.0/Math.max(1,ms))).append(" FPS inferencie (nie kamera)");
        List<Box> freshSigns=new ArrayList<>();for(Box box:signDetections)if(!box.retained)freshSigns.add(box);return new Result(b,status.toString(),vehicleDetections,freshSigns);
        }catch(Exception|LinkageError failure){b.recycle();throw failure;}finally{if(objectFuture!=null)try{objectFuture.join();}catch(java.util.concurrent.CompletionException ignored){}}
    }
    public void close()throws Exception {objectWorker.shutdown();speedVerifier.close();if(lanes!=null)lanes.close();if(signs!=null)signs.close();if(coco!=null)coco.close();if(classifier!=null)classifier.close();}
}
