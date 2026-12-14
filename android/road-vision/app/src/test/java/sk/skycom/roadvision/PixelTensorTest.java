package sk.skycom.roadvision;

import org.junit.Test;
import static org.junit.Assert.*;
import java.util.Arrays;
import java.util.Random;

public class PixelTensorTest {
    @Test public void exactMatchWithPreviousPreprocessing(){
        int[] px=new int[4096];
        Random rng=new Random(63);
        for(int i=0;i<px.length;i++)px[i]=rng.nextInt();
        for(int i=0;i<256;i++)px[i]=0xff000000|(i<<16)|((255-i)<<8)|i;
        for(PixelTensor.Layout mode:PixelTensor.Layout.values()){
            float[] out=new float[px.length*3];
            PixelTensor.pack(px,out,mode);
            int n=px.length;
            for(int i=0;i<n;i++){
                int p=px[i],r=(p>>>16)&255,g=(p>>>8)&255,b=p&255;
                float rf=r/255f,gf=g/255f,bf=b/255f;
                float[] expected=mode==PixelTensor.Layout.BGR_255?new float[]{b,g,r}:mode==PixelTensor.Layout.RGB_01?new float[]{rf,gf,bf}:new float[]{(rf-.485f)/.229f,(gf-.456f)/.224f,(bf-.406f)/.225f};
                for(int c=0;c<3;c++)assertEquals(Float.floatToIntBits(expected[c]),Float.floatToIntBits(out[c*n+i]));
            }
            Arrays.fill(px,0xff727272);
            PixelTensor.pack(px,out,mode);
            float[] fresh=new float[out.length];
            PixelTensor.pack(px,fresh,mode);
            assertArrayEquals(fresh,out,0f);
            for(int i=0;i<px.length;i++)px[i]=rng.nextInt();
            for(int i=0;i<256;i++)px[i]=0xff000000|(i<<16)|((255-i)<<8)|i;
        }
    }
    @Test public void channelOrder(){
        float[] out=new float[6];
        PixelTensor.pack(new int[]{0xff123456,0xffabcdef},out,PixelTensor.Layout.BGR_255);
        assertArrayEquals(new float[]{86,239,52,205,18,171},out,0f);
    }
    @Test(expected=IllegalArgumentException.class) public void invalidSize(){
        PixelTensor.pack(new int[]{0},new float[2],PixelTensor.Layout.RGB_01);
    }
}
