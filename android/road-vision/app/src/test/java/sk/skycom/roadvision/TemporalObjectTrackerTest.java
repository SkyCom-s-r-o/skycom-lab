package sk.skycom.roadvision;

import org.junit.Test;
import static org.junit.Assert.*;
import java.util.*;

public class TemporalObjectTrackerTest {
    private static TemporalObjectTracker.Observation obs(float score,String label,boolean reliable){
        return new TemporalObjectTracker.Observation(10,10,30,50,score,label,reliable);
    }
    private static List<TemporalObjectTracker.Result> step(TemporalObjectTracker t,long time,float threshold,TemporalObjectTracker.Observation... o){
        return t.update(Arrays.asList(o),threshold,time);
    }
    @Test public void stableSignalSurvivesThreeMissingFrames(){
        TemporalObjectTracker t=new TemporalObjectTracker();TemporalObjectTracker.Observation s=obs(.8f,"Semafor",true);
        long id=step(t,0,.60f,s).get(0).id;step(t,40,.60f,s);step(t,80,.60f,s);
        for(int i=1;i<=3;i++){TemporalObjectTracker.Result r=step(t,80+i*40,.60f).get(0);assertEquals(id,r.id);assertTrue(r.retained);}
        assertTrue(step(t,240,.60f).isEmpty());
    }
    @Test public void unconfirmedAndWeakCannotCreateGhost(){
        TemporalObjectTracker t=new TemporalObjectTracker();
        assertTrue(step(t,0,.60f,obs(.50f,"Semafor",true)).isEmpty());
        step(t,40,.60f,obs(.80f,"Semafor",true));assertTrue(step(t,80,.60f).isEmpty());
    }
    @Test public void weakDetectionRetainsConfirmedTrackAndStrongRecovers(){
        TemporalObjectTracker t=new TemporalObjectTracker();TemporalObjectTracker.Observation car=obs(.8f,"Vozidlo",true);
        long id=step(t,0,.35f,car).get(0).id;step(t,40,.35f,car);step(t,80,.35f,car);
        TemporalObjectTracker.Result weak=step(t,120,.35f,obs(.25f,"Vozidlo",true)).get(0);assertTrue(weak.retained);assertEquals(id,weak.id);
        TemporalObjectTracker.Result fresh=step(t,160,.35f,car).get(0);assertFalse(fresh.retained);assertEquals(id,fresh.id);
        assertTrue(step(t,561,.35f).isEmpty());
    }
    @Test public void truckLabelNeedsThreeReliableConsecutiveObservations(){
        TemporalObjectTracker t=new TemporalObjectTracker();TemporalObjectTracker.Observation truck=obs(.82f,"Nákladné vozidlo",true),car=obs(.75f,"Vozidlo",true);
        long id=step(t,0,.35f,car).get(0).id;
        assertEquals("Vozidlo",step(t,40,.35f,truck).get(0).label);
        assertEquals("Vozidlo",step(t,80,.35f,car).get(0).label);
        assertEquals("Vozidlo",step(t,120,.35f,truck).get(0).label);
        assertEquals("Vozidlo",step(t,160,.35f,truck).get(0).label);
        TemporalObjectTracker.Result result=step(t,200,.35f,truck).get(0);assertEquals("Nákladné vozidlo",result.label);assertEquals(id,result.id);
        assertEquals("Nákladné vozidlo",step(t,240,.35f,car).get(0).label);
        assertEquals("Nákladné vozidlo",step(t,280,.35f,car).get(0).label);
        assertEquals("Vozidlo",step(t,320,.35f,car).get(0).label);
    }
    @Test public void uncertainTruckStaysGeneric(){
        TemporalObjectTracker t=new TemporalObjectTracker();
        for(int i=0;i<5;i++)assertEquals("Vozidlo",step(t,i*40,.35f,obs(.55f,"Nákladné vozidlo",false)).get(0).label);
        assertFalse(TemporalObjectTracker.reliableHeavy(.58f,.10f));assertFalse(TemporalObjectTracker.reliableHeavy(.85f,.80f));assertTrue(TemporalObjectTracker.reliableHeavy(.80f,.55f));
    }
    @Test public void gapAndResetDiscardHistory(){
        TemporalObjectTracker t=new TemporalObjectTracker();TemporalObjectTracker.Observation s=obs(.8f,"Semafor",true);
        step(t,0,.6f,s);step(t,50,.6f,s);step(t,500,.6f,s);assertTrue(step(t,550,.6f).isEmpty());
        step(t,600,.6f,s);step(t,650,.6f,s);step(t,700,.6f,s);t.clear();assertTrue(step(t,720,.6f).isEmpty());
    }
    @Test public void separateLightsAreNotMerged(){
        TemporalObjectTracker t=new TemporalObjectTracker();TemporalObjectTracker.Observation a=obs(.8f,"Semafor",true),b=new TemporalObjectTracker.Observation(80,10,100,50,.9f,"Semafor",true);
        List<TemporalObjectTracker.Result> r=step(t,0,.6f,a,b);assertEquals(2,r.size());assertNotEquals(r.get(0).id,r.get(1).id);
    }
}
