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
import java.util.Locale;
import java.util.function.Consumer;

/** Local decoder with bounded frame sampling; no AI work runs on the playback thread. */
final class VideoReplay {
    final TextureView texture; final LinearLayout controls; final SeekBar timeline;
    final TextView clock,aiTime; final Button play; final Spinner speed;
    private final Context context; private final Handler handler=new Handler(Looper.getMainLooper());
    private MediaPlayer media; private Surface surface; private Uri source;
    private boolean prepared,dragging,seeking,ended,hasFrame,wantPlay;
    private int duration,videoW,videoH; private long analyzed=-1,frameSerial=0,capturedSerial=-1,lastClockUpdate=0; private float rate=1f;
    private Runnable invalidate=()->{},sample=()->{}; private Consumer<String> error=x->{};
    private final Runnable tick=new Runnable(){public void run(){if(source==null)return;if(ready()){long now=android.os.SystemClock.elapsedRealtime();if(!dragging&&now-lastClockUpdate>=200){int pos=(int)position();timeline.setProgress(pos);clock.setText(time(pos)+" / "+time(duration));lastClockUpdate=now;}if(!dragging&&!seeking)sample.run();}handler.postDelayed(this,16);}};
    VideoReplay(Context c){
        context=c;texture=new TextureView(c);texture.setVisibility(View.GONE);texture.setSurfaceTextureListener(new TextureView.SurfaceTextureListener(){
            public void onSurfaceTextureAvailable(SurfaceTexture t,int w,int h){if(source!=null)prepare(t);}
            public void onSurfaceTextureSizeChanged(SurfaceTexture t,int w,int h){}
            public boolean onSurfaceTextureDestroyed(SurfaceTexture t){releaseMedia();return true;}
            public void onSurfaceTextureUpdated(SurfaceTexture t){hasFrame=true;frameSerial++;}
        });
        texture.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->fit());
        controls=new LinearLayout(c);controls.setOrientation(LinearLayout.VERTICAL);controls.setPadding(12,0,12,4);controls.setBackgroundColor(0xff111923);
        clock=new TextView(c);clock.setTextColor(0xffe8f0fa);aiTime=new TextView(c);aiTime.setTextColor(0xff42e1c0);aiTime.setTextSize(11);
        timeline=new SeekBar(c);timeline.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            public void onStartTrackingTouch(SeekBar s){dragging=true;}
            public void onProgressChanged(SeekBar s,int p,boolean user){if(user)clock.setText(time(p)+" / "+time(duration));}
            public void onStopTrackingTouch(SeekBar s){dragging=false;seek(s.getProgress());}
        });
        LinearLayout row=new LinearLayout(c);row.setGravity(Gravity.CENTER_VERTICAL);
        play=button("▶",()->toggle());Button back=button("−10 s",()->seek(position()-10000));Button forward=button("+10 s",()->seek(position()+10000));
        for(Button b:new Button[]{back,play,forward})row.addView(b,new LinearLayout.LayoutParams(0,-2,1));
        speed=new Spinner(c);String[] labels={"0.25×","0.5×","0.75×","1×","1.5×","2×"};speed.setAdapter(new ArrayAdapter<String>(c,android.R.layout.simple_spinner_dropdown_item,labels));speed.setSelection(3);
        speed.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener(){public void onNothingSelected(AdapterView<?> a){}public void onItemSelected(AdapterView<?> a,View v,int p,long id){rate=new float[]{.25f,.5f,.75f,1f,1.5f,2f}[p];applyRate();}});
        row.addView(speed,new LinearLayout.LayoutParams(0,-2,1.2f));controls.addView(clock);controls.addView(timeline);controls.addView(row);controls.addView(aiTime);controls.setVisibility(View.GONE);
    }
    private Button button(String text,Runnable action){Button b=new Button(context);b.setText(text);b.setAllCaps(false);b.setTextColor(0xffe8f0fa);android.graphics.drawable.GradientDrawable bg=new android.graphics.drawable.GradientDrawable();bg.setColor(0xff203747);bg.setCornerRadius(12*context.getResources().getDisplayMetrics().density);b.setBackground(new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(0x3342e1c0),bg,null));b.setOnClickListener(v->action.run());return b;}
    void open(Uri uri,Runnable invalidated,Runnable sampler,Consumer<String> onError){close();source=uri;invalidate=invalidated;sample=sampler;error=onError;wantPlay=true;rate=1;speed.setSelection(3);clock.setText("Načítavam video…");aiTime.setText("AI: čakám na snímku");texture.setVisibility(View.VISIBLE);controls.setVisibility(View.VISIBLE);if(texture.isAvailable())prepare(texture.getSurfaceTexture());handler.post(tick);}
    private void prepare(SurfaceTexture t){
        if(media!=null||source==null||t==null)return;
        try{surface=new Surface(t);MediaPlayer m=new MediaPlayer();media=m;m.setDataSource(context,source);m.setSurface(surface);
            m.setOnPreparedListener(p->{if(p!=media)return;prepared=true;duration=p.getDuration();timeline.setMax(Math.max(0,duration));videoW=p.getVideoWidth();videoH=p.getVideoHeight();fit();if(wantPlay){p.start();applyRate();}play.setText("Ⅱ");});
            m.setOnVideoSizeChangedListener((p,w,h)->{if(p!=media)return;videoW=w;videoH=h;fit();});
            m.setOnSeekCompleteListener(p->{if(p!=media)return;seeking=false;ended=false;invalidate.run();if(wantPlay&&!p.isPlaying()){p.start();applyRate();}});
            m.setOnCompletionListener(p->{if(p!=media)return;ended=true;wantPlay=false;play.setText("▶");invalidate.run();});
            m.setOnErrorListener((p,what,extra)->{if(p==media)error.accept("Video decoder: "+what+"/"+extra);return true;});
            m.prepareAsync();
        }catch(Exception e){error.accept("Video: "+e.getMessage());}
    }
    private void fit(){if(!(texture.getParent() instanceof FrameLayout)||videoW<=0||videoH<=0)return;FrameLayout parent=(FrameLayout)texture.getParent();if(parent.getWidth()==0||parent.getHeight()==0)return;float factor=Math.min(parent.getWidth()/(float)videoW,parent.getHeight()/(float)videoH);int w=Math.max(1,Math.round(videoW*factor)),h=Math.max(1,Math.round(videoH*factor));android.view.ViewGroup.LayoutParams lp=texture.getLayoutParams();if(lp.width!=w||lp.height!=h){texture.setLayoutParams(new FrameLayout.LayoutParams(w,h,Gravity.CENTER));}}
    boolean ready(){return prepared&&media!=null&&hasFrame&&!seeking;}
    boolean playing(){try{return media!=null&&prepared&&media.isPlaying();}catch(IllegalStateException e){return false;}}
    long position(){try{return prepared&&media!=null?media.getCurrentPosition():0;}catch(IllegalStateException e){return 0;}}
    void toggle(){if(!prepared||media==null)return;try{if(playing()){wantPlay=false;media.pause();play.setText("▶");invalidate.run();}else{wantPlay=true;if(ended){seek(0);}else{media.start();applyRate();}play.setText("Ⅱ");}}catch(Exception e){error.accept("Prehrávanie: "+e.getMessage());}}
    void seek(long value){if(!prepared||media==null)return;try{seeking=true;hasFrame=false;analyzed=-1;aiTime.setText("AI: čakám po posune");invalidate.run();media.seekTo(ReplayPolicy.clampSeek(value,duration),MediaPlayer.SEEK_CLOSEST);}catch(Exception e){seeking=false;error.accept("Posun: "+e.getMessage());}}
    private void applyRate(){if(!prepared||media==null)return;try{boolean wasPlaying=playing();if(!wasPlaying)return;media.setPlaybackParams(new PlaybackParams().setSpeed(rate).setPitch(1f));}catch(Exception e){aiTime.setText("Rýchlosť nepodporovaná dekodérom");}}
    Bitmap capture(int maxEdge,boolean force){if(!ready()||videoW<=0||videoH<=0||!texture.isAvailable()||(!force&&capturedSerial==frameSerial))return null;int[] size=ReplayPolicy.fit(videoW,videoH,maxEdge);Bitmap b=texture.getBitmap(size[0],size[1]);if(b!=null)capturedSerial=frameSerial;return b;}
    void setAnalyzed(long ms){analyzed=ms;aiTime.setText("AI snímka "+time(ms)+" · RAW "+time(position())+" (môže mať oneskorenie)");}
    private void releaseMedia(){prepared=false;hasFrame=false;seeking=false;if(media!=null){media.release();media=null;}if(surface!=null){surface.release();surface=null;}}
    void close(){handler.removeCallbacks(tick);frameSerial=0;capturedSerial=-1;lastClockUpdate=0;source=null;releaseMedia();duration=0;videoW=0;videoH=0;ended=false;dragging=false;wantPlay=false;analyzed=-1;texture.setVisibility(View.GONE);controls.setVisibility(View.GONE);}
    static String time(long ms){return ReplayPolicy.time(ms);}
}
