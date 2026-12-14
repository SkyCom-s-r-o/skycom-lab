package sk.skycom.roadvision;
import org.junit.Test;
import static org.junit.Assert.*;
public class SignCatalogTest {
    @Test public void actualDatasetExamples(){assertEquals(SignCatalog.Kind.SPEED,SignCatalog.of("forb_speed_over_50").kind);assertEquals(50,SignCatalog.of("forb_speed_over_50").speed);assertEquals(SignCatalog.Kind.GIVE_WAY,SignCatalog.of("prio_give_way").kind);assertEquals(SignCatalog.Kind.STOP,SignCatalog.of("stop").kind);assertEquals(SignCatalog.Kind.PARKING,SignCatalog.of("info_parking").kind);}
    @Test public void speedIsStrict(){assertEquals(SignCatalog.Kind.TEXT,SignCatalog.of("50").kind);assertEquals(SignCatalog.Kind.TEXT,SignCatalog.of("forb_speed_over_200").kind);assertEquals(SignCatalog.Kind.TEXT,SignCatalog.of("speed_limit_50_truck").kind);assertEquals(SignCatalog.Kind.END_SPEED,SignCatalog.of("end_speed_limit_50").kind);}
    @Test public void unrelatedLabelsStayText(){assertEquals(SignCatalog.Kind.CURVE_RIGHT,SignCatalog.of("warn_right_curve").kind);assertEquals(SignCatalog.Kind.PASS_EITHER,SignCatalog.of("mand_pass_left_right").kind);assertEquals(SignCatalog.Kind.TEXT,SignCatalog.of("class 17").kind);}
    @Test public void recentDedupAndExpiry(){RecentSigns r=new RecentSigns();r.observe("stop",0);r.observe("STOP",100);r.observe("forb_speed_over_50",200);r.observe("class 17",300);assertEquals(2,r.current(300).size());assertEquals("forb_speed_over_50",r.current(300).get(0).label);assertEquals(1,r.current(1900).size());assertTrue(r.current(2000).isEmpty());r.observe("stop",2100);r.clear();assertTrue(r.current(2101).isEmpty());}
}
