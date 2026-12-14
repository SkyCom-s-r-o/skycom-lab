package sk.skycom.roadvision;
import java.util.Locale;
final class ReplayPolicy {
    private ReplayPolicy(){}
    static long clampSeek(long requested,long duration){return Math.max(0,Math.min(Math.max(0,duration-1),requested));}
    static int[] fit(int width,int height,int maxEdge){
        if(width<=0||height<=0||maxEdge<=0)throw new IllegalArgumentException("Invalid dimensions");
        float scale=Math.min(1f,maxEdge/(float)Math.max(width,height));
        return new int[]{Math.max(1,Math.round(width*scale)),Math.max(1,Math.round(height*scale))};
    }
    static String time(long ms){long s=Math.max(0,ms)/1000;return String.format(Locale.ROOT,"%02d:%02d:%02d",s/3600,(s/60)%60,s%60);}
}
