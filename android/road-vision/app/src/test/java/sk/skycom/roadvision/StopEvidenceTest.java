package sk.skycom.roadvision;
import org.junit.Test;
import static org.junit.Assert.*;
public class StopEvidenceTest {
    private static int[] sign(boolean stop){
        int n=64;int[] p=new int[n*n];
        for(int y=0;y<n;y++)for(int x=0;x<n;x++){
            float dx=(x+.5f)/n-.5f,dy=(y+.5f)/n-.5f,dist=dx*dx+dy*dy;
            boolean red=stop?dist<.23f&&!(y>=28&&y<=35&&x>=17&&x<=46):dist<.23f&&dist>.125f;
            p[y*n+x]=red?0xffbe2328:0xffe6e5e2;
        }
        return p;
    }
    @Test public void acceptsRedField(){assertTrue(StopEvidence.supportsStop(sign(true),64,64));}
    @Test public void rejectsRedRimWhiteCenter(){assertFalse(StopEvidence.supportsStop(sign(false),64,64));}
    @Test public void rejectsSmallOrInvalidCrop(){assertFalse(StopEvidence.supportsStop(new int[64],8,8));assertFalse(StopEvidence.supportsStop(new int[2],64,64));}
    @Test public void rejectsDarkAndNeutral(){assertFalse(StopEvidence.supportsStop(new int[64*64],64,64));}
}
