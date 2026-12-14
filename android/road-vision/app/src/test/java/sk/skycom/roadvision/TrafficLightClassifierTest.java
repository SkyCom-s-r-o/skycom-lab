package sk.skycom.roadvision;
import org.junit.Test;
import static org.junit.Assert.*;
import java.util.Arrays;
public class TrafficLightClassifierTest {
    private int[] crop(int color){int[] p=new int[20*48];Arrays.fill(p,0xff181818);for(int y=5;y<12;y++)for(int x=7;x<13;x++)p[y*20+x]=color;return p;}
    @Test public void colors(){assertEquals(TrafficLightClassifier.State.RED,TrafficLightClassifier.classify(crop(0xfff52c20),20,48));assertEquals(TrafficLightClassifier.State.AMBER,TrafficLightClassifier.classify(crop(0xffffb020),20,48));assertEquals(TrafficLightClassifier.State.GREEN,TrafficLightClassifier.classify(crop(0xff23ee54),20,48));}
    @Test public void unknown(){assertEquals(TrafficLightClassifier.State.UNKNOWN,TrafficLightClassifier.classify(crop(0xffeeeeee),20,48));assertEquals(TrafficLightClassifier.State.UNKNOWN,TrafficLightClassifier.classify(crop(0xff481010),20,48));assertEquals(TrafficLightClassifier.State.UNKNOWN,TrafficLightClassifier.classify(new int[12],3,4));int[] p=crop(0xfff52c20);for(int y=30;y<37;y++)for(int x=7;x<13;x++)p[y*20+x]=0xff23ee54;assertEquals(TrafficLightClassifier.State.UNKNOWN,TrafficLightClassifier.classify(p,20,48));}
    @Test public void isolatedPixel(){int[] p=new int[20*48];p[10*20+10]=0xffff0000;assertEquals(TrafficLightClassifier.State.UNKNOWN,TrafficLightClassifier.classify(p,20,48));}
    @Test public void noStaleColorDuringTransition(){TrafficLightClassifier.Stability s=new TrafficLightClassifier.Stability();assertEquals(TrafficLightClassifier.State.RED,s.observe(TrafficLightClassifier.State.RED));assertEquals(TrafficLightClassifier.State.UNKNOWN,s.observe(TrafficLightClassifier.State.GREEN));assertEquals(TrafficLightClassifier.State.GREEN,s.observe(TrafficLightClassifier.State.GREEN));assertEquals(TrafficLightClassifier.State.UNKNOWN,s.observe(TrafficLightClassifier.State.UNKNOWN));}
}
