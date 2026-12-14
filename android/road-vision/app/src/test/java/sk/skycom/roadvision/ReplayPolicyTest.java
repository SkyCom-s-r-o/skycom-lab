package sk.skycom.roadvision;
import org.junit.Test;
import static org.junit.Assert.*;
public class ReplayPolicyTest {
    @Test public void bounds(){assertEquals(0,ReplayPolicy.clampSeek(-1000,60000));assertEquals(59999,ReplayPolicy.clampSeek(90000,60000));assertEquals(12345,ReplayPolicy.clampSeek(12345,60000));assertEquals(0,ReplayPolicy.clampSeek(100,0));}
    @Test public void scalesLandscape(){assertArrayEquals(new int[]{960,540},ReplayPolicy.fit(1920,1080,960));}
    @Test public void scalesPortrait(){assertArrayEquals(new int[]{540,960},ReplayPolicy.fit(1080,1920,960));}
    @Test public void noUpscaling(){assertArrayEquals(new int[]{640,360},ReplayPolicy.fit(640,360,1280));}
    @Test public void time(){assertEquals("01:02:03",ReplayPolicy.time(3723999));assertEquals("00:00:00",ReplayPolicy.time(-1));}
    @Test(expected=IllegalArgumentException.class) public void invalidDimensions(){ReplayPolicy.fit(0,100,960);}
}
