package sk.skycom.roadvision;

import android.graphics.*;
import android.os.SystemClock;
import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.Text;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;
import java.util.concurrent.TimeUnit;

/** On-device OCR of the original sign crop. Single in-flight task, bounded caller wait.
 * Late results are discarded, never applied to a different frame. */
final class SpeedSignVerifier implements AutoCloseable {
    private TextRecognizer recognizer;
    private Task<Text> pending;
    int read(Bitmap image,RectF box,long deadline){
        if(pending!=null&&!pending.isComplete())return -1;
        int l=Math.max(0,(int)Math.floor(box.left)),t=Math.max(0,(int)Math.floor(box.top));
        int r=Math.min(image.getWidth(),(int)Math.ceil(box.right)),b=Math.min(image.getHeight(),(int)Math.ceil(box.bottom));
        int w=r-l,h=b-t;
        if(w<24||h<24||w>512||h>512||w/(float)h<.60f||w/(float)h>1.65f||SystemClock.elapsedRealtime()>=deadline)return -1;
        // Keep the entire detected crop; upscale only to help OCR segmentation,
        // never interpret added pixels as new visual information.
        int cw=Math.max(1,Math.round(160f*w/Math.max(w,h))),ch=Math.max(1,Math.round(160f*h/Math.max(w,h)));
        Bitmap crop=Bitmap.createBitmap(cw,ch,Bitmap.Config.ARGB_8888);
        new Canvas(crop).drawBitmap(image,new Rect(l,t,r,b),new Rect(0,0,cw,ch),new Paint(Paint.FILTER_BITMAP_FLAG));
        boolean owned=true;
        try{
            if(recognizer==null)recognizer=TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS);
            Task<Text> task=recognizer.process(InputImage.fromBitmap(crop,0));
            pending=task;
            // Keep the bitmap alive even if await times out.
            task.addOnCompleteListener(Runnable::run,done->crop.recycle());
            owned=false;
            long left=deadline-SystemClock.elapsedRealtime();if(left<=0)return -1;
            Text result=Tasks.await(task,left,TimeUnit.MILLISECONDS);
            String all=result.getText().trim();
            Text.Element only=null;
            for(Text.TextBlock block:result.getTextBlocks())for(Text.Line line:block.getLines())for(Text.Element element:line.getElements()){
                if(only!=null)return -1;only=element;
            }
            if(only==null||!all.equals(only.getText().trim()))return -1;
            Rect bounds=only.getBoundingBox();
            if(bounds==null||bounds.width()<cw*.16f||bounds.height()<ch*.10f||bounds.centerX()<cw*.22f||bounds.centerX()>cw*.78f||bounds.centerY()<ch*.22f||bounds.centerY()>ch*.78f)return -1;
            return SpeedSignRules.read(all,only.getConfidence());
        }catch(InterruptedException interrupted){Thread.currentThread().interrupt();return -1;}
        catch(Exception|LinkageError bad){return -1;}
        finally{if(owned)crop.recycle();}
    }
    @Override public void close(){if(recognizer!=null){recognizer.close();recognizer=null;}pending=null;}
}
