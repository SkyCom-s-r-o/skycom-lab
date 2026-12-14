package sk.skycom.roadvision;

import android.graphics.*;
import ai.onnxruntime.*;
import java.nio.FloatBuffer;
import java.util.*;
import java.util.regex.*;

final class RoadEngine implements AutoCloseable {
    private static final OrtEnvironment ENV=OrtEnvironment.getEnvironment();
    private Model lanes, signs;
    static final class Result {
        final Bitmap image; final String status; final List<Box> vehicleBoxes,signBoxes;
        Result(Bitmap i,String s,List<Box> v,List<Box> signs){image=i;status=s;vehicleBoxes=v;signBoxes=signs;}
    }
    private static final class Model implements AutoCloseable {
        final String path; OrtSession session; boolean nnapi; int width,height; String input,output; Map<Integer,String> labels=new HashMap<>();
        Model(String p,boolean accelerated)throws Exception {path=p;open(accelerated);}
        void open(boolean accelerated)throws Exception {
            if(session!=null){session.close();session=null;}
            try(OrtSession.SessionOptions options=new OrtSession.SessionOptions()){
                options.setIntraOpNumThreads(4);
                options.setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT);
                if(accelerated)options.addNnapi();
                session=ENV.createSession(path,options);nnapi=accelerated;
            }catch(Exception e){if(accelerated){open(false);return;}throw e;}
            try{
                input=session.getInputNames().iterator().next();
                TensorInfo info=(TensorInfo)session.getInputInfo().get(input).getInfo();
                long[] s=info.getShape();
                if(s.length!=4||s[0]!=1||s[1]!=3||s[2]<32||s[3]<32||s[2]>1280||s[3]>1280||info.type!=OnnxJavaType.FLOAT)throw new IllegalArgumentException("Model requires fixed FP32 NCHW [1,3,H,W], max 1280.");
                height=(int)s[2];width=(int)s[3];output=session.getOutputNames().iterator().next();
                labels.clear();String names=session.getMetadata().getCustomMetadata().get("names");
                if(names!=null){
                    Matcher m=Pattern.compile("['\"]?(\\d+)['\"]?\\s*:\\s*['\"]([^'\"]+)['\"]").matcher(names);
                    while(m.find())labels.put(Integer.parseInt(m.group(1)),m.group(2));
                }
            }catch(Exception e){session.close();session=null;throw e;}
        }
        String backend(){return nnapi?"NNAPI povolené (môže časť počítať CPU)":"ARM64 CPU · 4 vlákna";}
        OrtSession.Result run(FloatBuffer data)throws Exception {
            try(OnnxTensor t=OnnxTensor.createTensor(ENV,data,new long[]{1,3,height,width})){
                try{return session.run(Collections.singletonMap(input,t));}
                catch(OrtException e){if(!nnapi)throw e;open(false);return session.run(Collections.singletonMap(input,t));}
            }
        }
        public void close()throws OrtException {if(session!=null){session.close();session=null;}}
    }
    void loadRoad(String path,boolean accelerated)throws Exception{
        Model next=new Model(path,accelerated);
        if(!next.session.getOutputNames().containsAll(Arrays.asList("drive_area_seg","lane_line_seg","det_out"))){next.close();throw new IllegalArgumentException("Not a supported YOLOP graph");}
        if(lanes!=null)lanes.close();lanes=next;
    }
    void loadSigns(String path,boolean accelerated)throws Exception{
        Model next=new Model(path,accelerated);
        try{
            TensorInfo info=(TensorInfo)next.session.getOutputInfo().get(next.output).getInfo();
            long[] shape=info.getShape();
            if(shape.length!=3||shape[0]!=1||shape[1]<5||shape[1]>512||shape[2]<=shape[1])throw new IllegalArgumentException("Expected YOLOv8/v11 detect [1,4+classes,N], no NMS");
            if(next.labels.size()!=(int)shape[1]-4||!java.util.stream.IntStream.range(0,(int)shape[1]-4).allMatch(next.labels::containsKey))throw new IllegalArgumentException("ONNX metadata must contain all class names.");
        }catch(Exception e){next.close();throw e;}
        if(signs!=null)signs.close();signs=next;
    }
    boolean hasRoad(){return lanes!=null;}
    boolean hasSigns(){return signs!=null;}
    private static final class Input {
        final int w,h,padX,padY,rw,rh; final FloatBuffer data;
        Input(Bitmap b,Model m,boolean normalize){
            w=m.width;h=m.height;float scale=Math.min(w/(float)b.getWidth(),h/(float)b.getHeight());rw=Math.max(1,Math.round(b.getWidth()*scale));rh=Math.max(1,Math.round(b.getHeight()*scale));padX=(w-rw)/2;padY=(h-rh)/2;
            Bitmap box=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);Canvas c=new Canvas(box);c.drawColor(Color.rgb(114,114,114));c.drawBitmap(b,null,new Rect(padX,padY,padX+rw,padY+rh),new Paint(Paint.FILTER_BITMAP_FLAG));
            int n=w*h;int[] px=new int[n];box.getPixels(px,0,w,0,0,w,h);box.recycle();float[] d=new float[3*n];
            for(int i=0;i<n;i++){float r=Color.red(px[i])/255f,g=Color.green(px[i])/255f,bl=Color.blue(px[i])/255f;d[i]=normalize?(r-.485f)/.229f:r;d[i+n]=normalize?(g-.456f)/.224f:g;d[i+2*n]=normalize?(bl-.406f)/.225f:bl;}
            data=FloatBuffer.wrap(d);
        }
        RectF transform(float x1,float y1,float x2,float y2,Bitmap b){
            float sx=b.getWidth()/(float)rw,sy=b.getHeight()/(float)rh;
            return new RectF(clamp((x1-padX)*sx,0,b.getWidth()),clamp((y1-padY)*sy,0,b.getHeight()),clamp((x2-padX)*sx,0,b.getWidth()),clamp((y2-padY)*sy,0,b.getHeight()));
        }
    }
    static float clamp(float a,float lo,float hi){return Math.max(lo,Math.min(hi,a));}
    static OnnxTensor tensor(OrtSession.Result r,String k){return (OnnxTensor)r.get(k).orElseThrow(()->new IllegalArgumentException("Missing output "+k));}
    static void mask(Canvas c,Bitmap b,Input in,OnnxTensor t,int color)throws Exception{
        long[] s=t.getInfo().getShape();if(s.length!=4||s[0]!=1||s[1]!=2)throw new IllegalArgumentException("Unexpected segmentation shape");
        int w=(int)s[3],h=(int)s[2],n=w*h;FloatBuffer d=t.getFloatBuffer();int[] px=new int[n];for(int i=0;i<n;i++)if(d.get(i+n)>d.get(i))px[i]=color;
        Bitmap m=Bitmap.createBitmap(px,w,h,Bitmap.Config.ARGB_8888);
        Rect src=new Rect(Math.round(in.padX*w/(float)in.w),Math.round(in.padY*h/(float)in.h),Math.round((in.padX+in.rw)*w/(float)in.w),Math.round((in.padY+in.rh)*h/(float)in.h));
        c.drawBitmap(m,src,new Rect(0,0,b.getWidth(),b.getHeight()),null);m.recycle();
    }
    static final class Box {
        final RectF rect;final float score;final String name;final int color;
        Box(RectF r,float s,String n,int c){rect=r;score=s;name=n;color=c;}
    }
    static float iou(RectF a,RectF b){float i=Math.max(0,Math.min(a.right,b.right)-Math.max(a.left,b.left))*Math.max(0,Math.min(a.bottom,b.bottom)-Math.max(a.top,b.top));return i/Math.max(1,a.width()*a.height()+b.width()*b.height()-i);}
    static List<Box> nms(List<Box> boxes){boxes.sort((a,b)->Float.compare(b.score,a.score));List<Box> out=new ArrayList<>();for(Box b:boxes){if(!Float.isFinite(b.score)||b.rect.width()<2||b.rect.height()<2)continue;boolean overlap=false;for(Box a:out)if(iou(a.rect,b.rect)>.5){overlap=true;break;}if(!overlap)out.add(b);if(out.size()>=60)break;}return out;}
    static void drawBoxes(Canvas c,Bitmap b,List<Box> boxes){Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);float fs=Math.max(12,b.getWidth()/55f);p.setTextSize(fs);p.setTypeface(Typeface.DEFAULT_BOLD);for(Box x:nms(boxes)){RectF r=x.rect;p.setColor(x.color);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(Math.max(2,b.getWidth()/400f));c.drawRect(r,p);p.setStyle(Paint.Style.FILL);String label=x.name+" "+Math.round(x.score*100)+"%";float y=Math.max(fs+4,r.top),w=Math.min(p.measureText(label)+8,b.getWidth()-r.left);c.drawRect(r.left,y-fs-4,r.left+w,y,p);p.setColor(Color.BLACK);c.save();c.clipRect(r.left,y-fs-4,r.left+w,y);c.drawText(label,r.left+4,y-3,p);c.restore();}}
    static List<Box> vehicles(OrtSession.Result r,Bitmap b,Input in,float threshold)throws Exception{
        OnnxTensor t=tensor(r,"det_out");long[] s=t.getInfo().getShape();if(s.length!=3||s[0]!=1||s[2]!=6)throw new IllegalArgumentException("Unexpected YOLOP det_out");
        FloatBuffer f=t.getFloatBuffer();List<Box> list=new ArrayList<>();for(int i=0;i<s[1];i++){int j=i*6;float score=f.get(j+4)*f.get(j+5);if(score<threshold||!Float.isFinite(score))continue;float x=f.get(j),y=f.get(j+1),w=f.get(j+2),h=f.get(j+3);list.add(new Box(in.transform(x-w/2,y-h/2,x+w/2,y+h/2,b),score,"Vozidlo",Color.CYAN));}return list;
    }
    static List<Box> signBoxes(Model m,OrtSession.Result r,Bitmap b,Input in,float threshold)throws Exception{
        OnnxTensor t=tensor(r,m.output);long[] s=t.getInfo().getShape();if(s.length!=3||s[0]!=1||s[1]<5||s[1]>512||s[2]<=s[1])throw new IllegalArgumentException("Unexpected sign output");
        int n=(int)s[2],classes=(int)s[1]-4;FloatBuffer f=t.getFloatBuffer();List<Box> list=new ArrayList<>();
        for(int i=0;i<n;i++){int cls=0;float best=f.get(4*n+i);for(int j=1;j<classes;j++){float q=f.get((4+j)*n+i);if(q>best){best=q;cls=j;}}if(!Float.isFinite(best)||best<threshold)continue;float x=f.get(i),y=f.get(n+i),w=f.get(2*n+i),h=f.get(3*n+i);list.add(new Box(in.transform(x-w/2,y-h/2,x+w/2,y+h/2,b),best,m.labels.getOrDefault(cls,"class "+cls),Color.rgb(255,161,65)));}return list;
    }
    Result infer(Bitmap image,boolean road,boolean objects,boolean sign,float threshold)throws Exception{
        Bitmap b=image.copy(Bitmap.Config.ARGB_8888,true);Canvas c=new Canvas(b);List<Box> boxes=new ArrayList<>(),vehicleDetections=new ArrayList<>(),signDetections=new ArrayList<>();StringBuilder status=new StringBuilder();long begin=System.nanoTime();
        if((road||objects)&&lanes!=null){long start=System.nanoTime();Input p=new Input(image,lanes,true);try(OrtSession.Result r=lanes.run(p.data)){if(road){mask(c,b,p,tensor(r,"drive_area_seg"),0x6020d992);mask(c,b,p,tensor(r,"lane_line_seg"),0xdcffcf56);}if(objects){vehicleDetections=nms(vehicles(r,b,p,threshold));boxes.addAll(vehicleDetections);}}status.append("YOLOP ").append((System.nanoTime()-start)/1000000).append(" ms · ").append(lanes.backend());}
        if(sign&&signs!=null){long start=System.nanoTime();Input p=new Input(image,signs,false);try(OrtSession.Result r=signs.run(p.data)){signDetections=nms(signBoxes(signs,r,b,p,threshold));boxes.addAll(signDetections);}status.append("\nZnačky ").append((System.nanoTime()-start)/1000000).append(" ms · ").append(signs.backend());}
        else if(sign)status.append("\nModel značiek nie je načítaný.");
        drawBoxes(c,b,vehicleDetections);drawBoxes(c,b,signDetections);long ms=(System.nanoTime()-begin)/1000000;status.append("\nCelkom ").append(ms).append(" ms · ").append(String.format(Locale.US,"%.1f",1000.0/Math.max(1,ms))).append(" FPS inferencie (nie kamera)");
        return new Result(b,status.toString(),vehicleDetections,signDetections);
    }
    public void close()throws Exception {if(lanes!=null)lanes.close();if(signs!=null)signs.close();}
}
