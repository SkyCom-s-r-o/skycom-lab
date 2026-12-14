package sk.skycom.roadvision;

import android.content.Context;
import android.graphics.*;
import org.json.*;
import org.tensorflow.lite.*;
import org.tensorflow.lite.gpu.GpuDelegate;
import java.io.*;
import java.net.*;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;

final class VehicleClassifier implements AutoCloseable {
    static final String RELEASE="5.13.0";
    static final String LICENSE="https://github.com/bmoldo/carvision/blob/main/LICENSE";
    static final String NOTICE="Copyright (c) 2026 AutoVision / Bogdan Moldovan";
    static final String BASE="https://github.com/bmoldo/carvision/releases/download/v"+RELEASE+"/";
    static final String[] NAMES={"car_classifier.tflite","class_mapping.json","model_manifest.json","confusion_pairs.json"};
    static final String[] HASHES={"dc194f500890f7aaa96f80222fed246784cffed052e3dc173f6bfc4ac0edb825","ec5ae6e9f14553fafc5fafd529ae440af56ceede2a625240191b1ae1fc4aad0e","ffa64c2519326a791d3b2a7c60768e98acb2e18dc7ace9ac8f6105e59649b0fc","d05757b913cb345d4718fdd3e34eaca9b3eac9f86c8e0992cc6522871ac86115"};
    static final long[] LIMITS={46000000,250000,20000,30000};
    interface Progress{void update(String msg);}
    static File dir(Context c){return new File(c.getFilesDir(),"autovision-"+RELEASE);}
    static String hex(byte[] b){StringBuilder s=new StringBuilder();for(byte v:b)s.append(String.format(Locale.ROOT,"%02x",v&255));return s.toString();}
    static boolean verified(File f,String hash,long limit)throws Exception{
        if(!f.isFile()||f.length()<1||f.length()>limit)return false;
        MessageDigest d=MessageDigest.getInstance("SHA-256");try(InputStream in=new FileInputStream(f)){byte[] b=new byte[65536];int n;while((n=in.read(b))!=-1)d.update(b,0,n);}return hex(d.digest()).equals(hash);
    }
    static void download(Context context,Progress p)throws Exception{
        File folder=dir(context);if(!folder.isDirectory()&&!folder.mkdirs())throw new IOException("Model directory unavailable");
        for(int i=0;i<NAMES.length;i++){File dst=new File(folder,NAMES[i]);if(verified(dst,HASHES[i],LIMITS[i]))continue;File tmp=new File(folder,NAMES[i]+".part");p.update("Sťahujem "+NAMES[i]+"…");
            URL u=new URL(BASE+NAMES[i]);HttpURLConnection conn=null;try{
                for(int redirects=0;redirects<6;redirects++){if(!"https".equals(u.getProtocol())||!(u.getHost().equals("github.com")||u.getHost().endsWith(".githubusercontent.com")))throw new IOException("Unexpected model host");
                    conn=(HttpURLConnection)u.openConnection();conn.setConnectTimeout(15000);conn.setReadTimeout(30000);conn.setInstanceFollowRedirects(false);int code=conn.getResponseCode();
                    if(code>=300&&code<400){String loc=conn.getHeaderField("Location");conn.disconnect();conn=null;if(loc==null)throw new IOException("Missing redirect");u=new URL(u,loc);continue;}if(code!=200)throw new IOException("HTTP "+code);break;}
                if(conn==null)throw new IOException("Too many redirects");
                try(InputStream in=conn.getInputStream();OutputStream out=new FileOutputStream(tmp)){byte[] b=new byte[65536];long total=0;int n;while((n=in.read(b))!=-1){total+=n;if(total>LIMITS[i])throw new IOException("Model file too large");out.write(b,0,n);}}
                if(!verified(tmp,HASHES[i],LIMITS[i]))throw new IOException("SHA-256 mismatch: "+NAMES[i]);
                java.nio.file.Files.move(tmp.toPath(),dst.toPath(),java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            }finally{if(conn!=null)conn.disconnect();tmp.delete();}
        }
    }
    static String read(File f)throws IOException{return new String(java.nio.file.Files.readAllBytes(f.toPath()),StandardCharsets.UTF_8);}
    private final File model;
    private final JSONArray labels;
    private final JSONObject thresholds;
    private final Map<String,Double> confusion=new HashMap<>();
    private final int size,count;
    private final double temperature,ood;
    private Interpreter interpreter;private GpuDelegate gpu;private String backend;
    VehicleClassifier(Context c,boolean preferGpu)throws Exception{
        File folder=dir(c);for(int i=0;i<NAMES.length;i++)if(!verified(new File(folder,NAMES[i]),HASHES[i],LIMITS[i]))throw new IOException("Model chýba alebo má nesprávny SHA-256. Stiahni ho znovu.");
        model=new File(folder,NAMES[0]);labels=new JSONArray(read(new File(folder,NAMES[1])));JSONObject m=new JSONObject(read(new File(folder,NAMES[2])));
        size=m.getInt("input_size");count=m.getInt("num_classes");temperature=m.getDouble("temperature");ood=m.optDouble("ood_threshold",.05);thresholds=m.getJSONObject("confidence_thresholds");
        if(size!=384||count!=897||labels.length()!=count||temperature<=0||!Double.isFinite(temperature))throw new IOException("Unexpected manifest");
        JSONArray pairs=new JSONArray(read(new File(folder,NAMES[3])));for(int i=0;i<pairs.length();i++){JSONObject p=pairs.getJSONObject(i);confusion.put(pair(p.getString("class_a"),p.getString("class_b")),p.optDouble("margin_threshold",m.optDouble("confusion_pair_margin",.08)));}
        open(preferGpu);
    }
    static String pair(String a,String b){return a.compareTo(b)<=0?a+"\n"+b:b+"\n"+a;}
    private void open(boolean preferGpu)throws Exception{
        close();try{
            Interpreter.Options opts=new Interpreter.Options().setNumThreads(4);
            if(preferGpu){gpu=new GpuDelegate();opts.addDelegate(gpu);}
            interpreter=new Interpreter(model,opts);interpreter.allocateTensors();
            if(!Arrays.equals(interpreter.getInputTensor(0).shape(),new int[]{1,size,size,3})||interpreter.getInputTensor(0).dataType()!=DataType.FLOAT32||interpreter.getOutputTensor(0).numElements()!=count||interpreter.getOutputTensor(0).dataType()!=DataType.FLOAT32)throw new IOException("Unexpected model tensors");
            backend=preferGpu?"GPU delegate (možný CPU podiel)":"CPU · 4 vlákna";
        }catch(Exception|LinkageError e){close();if(preferGpu){open(false);return;}throw new IOException("LiteRT: "+e.getMessage(),e);}
    }
    static final class Prediction {
        final String make,model,generation,rarity,className;final Integer yearStart,yearEnd;final double score;
        Prediction(JSONObject o,double p){make=o.optString("make","");model=o.optString("model","");generation=o.isNull("generation")?"":o.optString("generation","");rarity=o.optString("rarity","UNKNOWN");className=o.optString("class_name","");yearStart=o.isNull("year_start")?null:o.optInt("year_start");yearEnd=o.isNull("year_end")?null:o.optInt("year_end");score=p;}
        String name(){return (make+" "+model+(generation.isEmpty()?"":" · "+generation)).trim();}
        String years(){return yearStart==null?"Neznáme":yearEnd==null?yearStart+" – koniec neznámy":yearStart+" – "+yearEnd;}
    }
    static final class Result {
        final Prediction accepted;final List<Prediction> candidates;final String reason,backend,color;final long ms;
        Result(Prediction a,List<Prediction> c,String r,String b,String col,long ms){accepted=a;candidates=c;reason=r;backend=b;color=col;this.ms=ms;}
    }
    Result classify(Bitmap src)throws Exception{
        long start=android.os.SystemClock.elapsedRealtime();
        int n=Math.min(src.getWidth(),src.getHeight());Bitmap crop=Bitmap.createBitmap(src,(src.getWidth()-n)/2,(src.getHeight()-n)/2,n,n);Bitmap resized=Bitmap.createScaledBitmap(crop,size,size,true);
        int[] pixels=new int[size*size];resized.getPixels(pixels,0,size,0,0,size,size);if(resized!=crop&&resized!=src)resized.recycle();if(crop!=src)crop.recycle();
        ByteBuffer in=ByteBuffer.allocateDirect(size*size*3*4).order(ByteOrder.nativeOrder());for(int px:pixels){in.putFloat((Color.red(px)/255f-.485f)/.229f);in.putFloat((Color.green(px)/255f-.456f)/.224f);in.putFloat((Color.blue(px)/255f-.406f)/.225f);}in.rewind();
        ByteBuffer out=ByteBuffer.allocateDirect(count*4).order(ByteOrder.nativeOrder());try{interpreter.run(in,out);}catch(Exception|LinkageError e){if(gpu==null)throw e;open(false);in.rewind();out.rewind();interpreter.run(in,out);}
        out.rewind();double[] p=new double[count];double max=-Double.MAX_VALUE,sum=0;for(int i=0;i<count;i++){p[i]=out.getFloat()/temperature;if(!Double.isFinite(p[i]))throw new IOException("Invalid model logits");max=Math.max(max,p[i]);}
        Integer[] order=new Integer[count];for(int i=0;i<count;i++){order[i]=i;p[i]=Math.exp(p[i]-max);sum+=p[i];}for(int i=0;i<count;i++)p[i]/=sum;Arrays.sort(order,(a,b)->Double.compare(p[b],p[a]));
        List<Prediction> top=new ArrayList<>();for(int idx:order){Prediction c=new Prediction(labels.getJSONObject(idx),p[idx]);if(!"BACKGROUND".equals(c.rarity)){top.add(c);if(top.size()==3)break;}}
        Prediction first=new Prediction(labels.getJSONObject(order[0]),p[order[0]]);String reason=null;
        if("BACKGROUND".equals(first.rarity)||first.score<ood)reason="Vozidlo nerozpoznané";
        else if(first.score<thresholds.optDouble(first.rarity,.5))reason="Nízka zhoda";
        else if(top.size()>1&&first.score-top.get(1).score<Math.max(.06,confusion.getOrDefault(pair(first.className,top.get(1).className),0.0)))reason="Nejednoznačný model";
        return new Result(reason==null?first:null,top,reason,backend,reason==null?estimateColor(src):"Neurčená",android.os.SystemClock.elapsedRealtime()-start);
    }
    // Sample central body region only; this is a heuristic, not paint identification.
    static String estimateColor(Bitmap b){
        Bitmap small=Bitmap.createScaledBitmap(b,64,48,true);int[] px=new int[64*48];small.getPixels(px,0,64,0,0,64,48);if(small!=b)small.recycle();
        String[] names={"čierna","sivá / strieborná","biela","červená","oranžová / hnedá","žltá","zelená","tyrkysová","modrá","fialová"};int[] votes=new int[names.length];float[] hsv=new float[3];int total=0;
        for(int y=20;y<35;y++)for(int x=12;x<52;x++){Color.colorToHSV(px[y*64+x],hsv);float h=hsv[0],s=hsv[1],v=hsv[2];int k=v<.18?0:s<.19?(v>.78?2:1):h<15||h>=345?3:h<43?4:h<70?5:h<160?6:h<195?7:h<270?8:9;votes[k]++;total++;}
        int best=0;for(int i=1;i<votes.length;i++)if(votes[i]>votes[best])best=i;return votes[best]<total*.45?"Neistá":names[best]+" (odhad)";
    }
    @Override public void close(){if(interpreter!=null){interpreter.close();interpreter=null;}if(gpu!=null){gpu.close();gpu=null;}}
}
