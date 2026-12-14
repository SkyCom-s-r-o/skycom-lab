package sk.skycom.roadvision;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.SurfaceTexture;
import android.media.MediaPlayer;
import android.media.PlaybackParams;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.Surface;
import android.view.TextureView;
import android.view.View;
import android.widget.*;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.slider.Slider;
import java.util.function.Consumer;

/** A single decoder and TextureView owned by the activity; layout changes never reopen it. */
final class VideoReplay {
    final TextureView texture; final LinearLayout controls; final Slider timeline;
    final TextView clock,aiTime; final MaterialButton play,speed,stop,back,forward;
    private final Context context; private final Handler handler=new Handler(Looper.getMainLooper());
    private MediaPlayer media; private Surface surface; private Uri source;
    private boolean prepared,dragging,seeking,ended,hasFrame,wantPlay,diagnostics;
    private int duration,videoW,videoH; private long analyzed=-1,frameSerial=0,capturedSerial=-1,lastClockUpdate=0,restorePosition=0,queuedSeek=-1;
    private float rate=1f;
    private int speedIndex=3;
    private java.util.function.IntConsumer speedChanged=index->{};
    private static final String[] SPEED_LABELS={"0.25×","0.5×","0.75×","1×","1.5×","2×"};
    private static final float[] RATES={.25f,.5f,.75f,1f,1.5f,2f};
    private Runnable invalidate=()->{},sample=()->{},clockChanged=()->{}; private Consumer<String> error=x->{};
    private final Runnable tick=new Runnable(){public void run(){if(source==null)return;if(prepared){long now=android.os.SystemClock.elapsedRealtime();if(!dragging&&!seeking&&now-lastClockUpdate>=200){updateClock(position());lastClockUpdate=now;clockChanged.run();}if(ready()&&!dragging&&!seeking)sample.run();}handler.postDelayed(this,16);}};
    VideoReplay(Context c){
        context=c;texture=new TextureView(c);texture.setVisibility(View.GONE);texture.setSurfaceTextureListener(new TextureView.SurfaceTextureListener(){
            public void onSurfaceTextureAvailable(SurfaceTexture t,int w,int h){if(source!=null)prepare(t);}
            public void onSurfaceTextureSizeChanged(SurfaceTexture t,int w,int h){}
            public boolean onSurfaceTextureDestroyed(SurfaceTexture t){if(source!=null){restorePosition=position();}releaseMedia();return true;}
            public void onSurfaceTextureUpdated(SurfaceTexture t){hasFrame=true;frameSerial++;}
        });
        texture.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->fit());
        controls=new LinearLayout(c);controls.setOrientation(LinearLayout.VERTICAL);controls.setPadding(RoadVisionUi.dp(c,12),0,RoadVisionUi.dp(c,12),RoadVisionUi.dp(c,4));controls.setBackgroundColor(RoadVisionUi.surface(c));
        clock=RoadVisionUi.text(c,"00:00:00 / 00:00:00",12);aiTime=RoadVisionUi.text(c,"",11);aiTime.setVisibility(View.GONE);
        timeline=new Slider(c);timeline.setValueFrom(0);timeline.setValueTo(1000);timeline.setValue(0);timeline.setLabelFormatter(value->time((long)(duration*value/1000f)));
        timeline.addOnSliderTouchListener(new Slider.OnSliderTouchListener(){public void onStartTrackingTouch(Slider slider){dragging=true;}public void onStopTrackingTouch(Slider slider){dragging=false;seek((long)(duration*slider.getValue()/1000f));}});
        timeline.addOnChangeListener((slider,value,user)->{if(user){clock.setText(time((long)(duration*value/1000f))+" / "+time(duration));if(!dragging)seek((long)(duration*value/1000f));}});
        LinearLayout row=new LinearLayout(c);row.setGravity(Gravity.CENTER_VERTICAL);
        back=RoadVisionUi.icon(c,R.drawable.rv_rewind,"Späť 10 sekúnd",v->seek(position()-10000));forward=RoadVisionUi.icon(c,R.drawable.rv_forward,"Dopredu 10 sekúnd",v->seek(position()+10000));
        play=RoadVisionUi.primaryIcon(c,R.drawable.rv_play,"Prehrať",v->toggle());stop=RoadVisionUi.icon(c,R.drawable.rv_stop,"Zastaviť a vrátiť na začiatok",v->stopPlayback());
        speed=RoadVisionUi.button(c,"1×",v->chooseSpeed());speed.setContentDescription("Rýchlosť prehrávania");
        for(MaterialButton button:new MaterialButton[]{back,play,forward,stop,speed}){LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,RoadVisionUi.dp(c,48),1);p.setMargins(RoadVisionUi.dp(c,2),0,RoadVisionUi.dp(c,2),0);row.addView(button,p);}
        controls.addView(clock);controls.addView(timeline,new LinearLayout.LayoutParams(-1,RoadVisionUi.dp(c,48)));controls.addView(row);controls.addView(aiTime);controls.setVisibility(View.GONE);enableControls(false);
    }
    void restoreSpeed(int index,java.util.function.IntConsumer listener){speedIndex=index>=0&&index<RATES.length?index:3;rate=RATES[speedIndex];speed.setText(SPEED_LABELS[speedIndex]);speedChanged=listener;}
    void setClockChanged(Runnable listener){clockChanged=listener;}
    void setDiagnostics(boolean enabled){diagnostics=enabled;aiTime.setVisibility(View.GONE); /* timestamps are displayed in the optional stage overlay */}
    private void enableControls(boolean value){for(MaterialButton b:new MaterialButton[]{back,play,forward,stop,speed})b.setEnabled(value);timeline.setEnabled(value);}
    private void updateClock(long ms){clock.setText(time(ms)+" / "+time(duration));timeline.setValue(duration>0?Math.max(0,Math.min(1000,ms*1000f/duration)):0);}
    private void updatePlayIcon(){play.setIconResource(wantPlay?R.drawable.rv_pause:R.drawable.rv_play);play.setContentDescription(wantPlay?"Pozastaviť":"Prehrať");}
    void open(Uri uri,Runnable invalidated,Runnable sampler,Consumer<String> onError){close();source=uri;invalidate=invalidated;sample=sampler;error=onError;wantPlay=true;rate=RATES[speedIndex];speed.setText(SPEED_LABELS[speedIndex]);clock.setText("Načítavam video…");aiTime.setText("AI: čakám na snímku");texture.setVisibility(View.VISIBLE);controls.setVisibility(View.VISIBLE);updatePlayIcon();if(texture.isAvailable())prepare(texture.getSurfaceTexture());handler.post(tick);}
    private void prepare(SurfaceTexture t){
        if(media!=null||source==null||t==null)return;
        try{surface=new Surface(t);MediaPlayer m=new MediaPlayer();media=m;m.setDataSource(context,source);m.setSurface(surface);
            m.setOnPreparedListener(p->{if(p!=media)return;prepared=true;duration=p.getDuration();videoW=p.getVideoWidth();videoH=p.getVideoHeight();fit();enableControls(true);long resume=restorePosition;restorePosition=0;if(resume>0||!wantPlay){seek(resume);}else if(wantPlay){p.start();applyRate();}updatePlayIcon();});
            m.setOnVideoSizeChangedListener((p,w,h)->{if(p!=media)return;videoW=w;videoH=h;fit();});
            m.setOnSeekCompleteListener(p->{if(p!=media)return;seeking=false;ended=false;if(queuedSeek>=0){long next=queuedSeek;queuedSeek=-1;seek(next);return;}invalidate.run();if(wantPlay&&!p.isPlaying()){p.start();applyRate();}else if(!wantPlay&&p.isPlaying())p.pause();updateClock(position());updatePlayIcon();});
            m.setOnCompletionListener(p->{if(p!=media)return;ended=true;wantPlay=false;updatePlayIcon();updateClock(duration);invalidate.run();});
            m.setOnErrorListener((p,what,extra)->{if(p==media)error.accept("Video decoder: "+what+"/"+extra);return true;});
            m.prepareAsync();
        }catch(Exception e){error.accept("Video: "+e.getMessage());}
    }
    void fit(){if(!(texture.getParent() instanceof FrameLayout)||videoW<=0||videoH<=0)return;FrameLayout parent=(FrameLayout)texture.getParent();if(parent.getWidth()==0||parent.getHeight()==0)return;float factor=Math.min(parent.getWidth()/(float)videoW,parent.getHeight()/(float)videoH);int w=Math.max(1,Math.round(videoW*factor)),h=Math.max(1,Math.round(videoH*factor));android.view.ViewGroup.LayoutParams lp=texture.getLayoutParams();if(lp.width!=w||lp.height!=h)texture.setLayoutParams(new FrameLayout.LayoutParams(w,h,Gravity.CENTER));}
    boolean ready(){return prepared&&media!=null&&hasFrame&&!seeking;}
    boolean playing(){try{return media!=null&&prepared&&media.isPlaying();}catch(IllegalStateException e){return false;}}
    long position(){try{return prepared&&media!=null?media.getCurrentPosition():0;}catch(IllegalStateException e){return 0;}}
    void toggle(){if(!prepared||media==null)return;try{if(wantPlay){wantPlay=false;if(playing())media.pause();invalidate.run();}else{wantPlay=true;if(ended)seek(0);else if(!seeking){media.start();applyRate();}}updatePlayIcon();}catch(Exception e){error.accept("Prehrávanie: "+e.getMessage());}}
    void stopPlayback(){if(!prepared||media==null)return;try{wantPlay=false;if(playing())media.pause();updatePlayIcon();seek(0);}catch(Exception e){error.accept("Stop: "+e.getMessage());}}
    void seek(long value){if(!prepared||media==null)return;long target=ReplayPolicy.clampSeek(value,duration);if(seeking){queuedSeek=target;return;}try{if(!ended&&hasFrame&&Math.abs(position()-target)<2){invalidate.run();updateClock(target);return;}seeking=true;hasFrame=false;analyzed=-1;aiTime.setText("AI: čakám po posune");invalidate.run();media.seekTo(target,MediaPlayer.SEEK_CLOSEST);}catch(Exception e){seeking=false;error.accept("Posun: "+e.getMessage());}}
    private void chooseSpeed(){new MaterialAlertDialogBuilder(context).setTitle("Rýchlosť prehrávania").setSingleChoiceItems(SPEED_LABELS,speedIndex,(d,w)->{speedIndex=w;rate=RATES[w];speed.setText(SPEED_LABELS[w]);speedChanged.accept(w);applyRate();d.dismiss();}).setNegativeButton("Zavrieť",null).show();}
    private void applyRate(){if(!prepared||media==null)return;try{if(!playing())return;media.setPlaybackParams(new PlaybackParams().setSpeed(rate).setPitch(1f));}catch(Exception e){Toast.makeText(context,"Rýchlosť nepodporovaná dekodérom",Toast.LENGTH_SHORT).show();}}
    Bitmap capture(int maxEdge,boolean force){if(!ready()||videoW<=0||videoH<=0||!texture.isAvailable()||(!force&&capturedSerial==frameSerial))return null;int[] size=ReplayPolicy.fit(videoW,videoH,maxEdge);Bitmap b=texture.getBitmap(size[0],size[1]);if(b!=null)capturedSerial=frameSerial;return b;}
    void setAnalyzed(long ms){analyzed=ms;}
    String diagnosticPosition(boolean raw){return "Video "+time(position())+" / "+time(duration)+(raw?"":analyzed<0?" · AI čaká":" · AI snímka "+time(analyzed));}
    private void releaseMedia(){prepared=false;hasFrame=false;seeking=false;queuedSeek=-1;if(media!=null){media.release();media=null;}if(surface!=null){surface.release();surface=null;}enableControls(false);}
    void close(){handler.removeCallbacks(tick);source=null;frameSerial=0;capturedSerial=-1;lastClockUpdate=0;restorePosition=0;releaseMedia();duration=0;videoW=0;videoH=0;ended=false;dragging=false;wantPlay=false;analyzed=-1;texture.setVisibility(View.GONE);controls.setVisibility(View.GONE);}
    static String time(long ms){return ReplayPolicy.time(ms);}
}
