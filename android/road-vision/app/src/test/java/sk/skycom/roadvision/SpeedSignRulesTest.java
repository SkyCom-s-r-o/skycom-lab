package sk.skycom.roadvision;
import org.junit.Test;
import static org.junit.Assert.*;
public class SpeedSignRulesTest {
    @Test public void exactDigitsOnly(){assertEquals(70,SpeedSignRules.read("70",.95f));assertEquals(130,SpeedSignRules.read("130",.9f));assertEquals(-1,SpeedSignRules.read("7O",.99f));assertEquals(-1,SpeedSignRules.read("70 km/h",.99f));assertEquals(-1,SpeedSignRules.read("70\n80",.99f));assertEquals(-1,SpeedSignRules.read("070",.99f));}
    @Test public void rejectsUncertainOrUnsupported(){assertEquals(-1,SpeedSignRules.read("70",.84f));assertEquals(-1,SpeedSignRules.read("70",Float.NaN));assertEquals(-1,SpeedSignRules.read("71",.99f));assertEquals(-1,SpeedSignRules.read("140",.99f));}
    @Test public void disagreementNeedsTemporalConfirmation(){SignCatalog sign=SignCatalog.of("forb_speed_over_80");assertNull(SpeedSignRules.verifiedLabel(sign,70,false));assertEquals("speed_limit_70",SpeedSignRules.verifiedLabel(sign,70,true));assertEquals("speed_limit_80",SpeedSignRules.verifiedLabel(sign,80,false));assertNull(SpeedSignRules.verifiedLabel(sign,-1,true));}
    @Test public void preservesEndAndNeverConvertsOtherSigns(){assertEquals("end_speed_limit_70",SpeedSignRules.verifiedLabel(SignCatalog.of("end_speed_limit_80"),70,true));assertNull(SpeedSignRules.verifiedLabel(SignCatalog.of("stop"),70,true));}
    @Test public void speedHistoryCanBeClearedIndependently(){RecentSigns r=new RecentSigns();r.observe("STOP",100);r.observe("speed_limit_80",100);r.clearSpeeds();assertEquals(1,r.current(101).size());assertEquals("STOP",r.current(101).get(0).label);}
}
