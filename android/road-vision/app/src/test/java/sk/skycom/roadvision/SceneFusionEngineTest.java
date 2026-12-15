package sk.skycom.roadvision;
import org.junit.Test;
import static org.junit.Assert.*;
public class SceneFusionEngineTest {
    @Test public void emptyMasksDoNotInventRoad(){int n=96*96;LaneModel l=new SceneFusionEngine().extract(new boolean[n],new boolean[n],false);assertTrue(l.boundaries.isEmpty());assertTrue(l.regions.isEmpty());assertTrue(l.roadOutline.isEmpty());}
    @Test public void twoObservedLinesCreateEgoCandidateWithoutInventingDirection(){boolean[] road=new boolean[96*96],lines=new boolean[96*96];for(int y=32;y<96;y++){for(int x=12;x<85;x++)road[y*96+x]=true;lines[y*96+33]=true;lines[y*96+64]=true;}LaneModel l=new SceneFusionEngine().extract(road,lines,false);assertEquals(2,l.boundaries.size());assertEquals(1,l.regions.size());assertEquals(LaneModel.Direction.EGO_CANDIDATE,l.regions.get(0).direction);assertEquals(LaneModel.Type.SOLID_CANDIDATE,l.boundaries.get(0).type);}
    @Test public void repeatedGapsCanProduceDashedCandidate(){boolean[] road=new boolean[96*96],lines=new boolean[96*96];for(int y=32;y<96;y++){for(int x=12;x<85;x++)road[y*96+x]=true;if(y%10<6)lines[y*96+33]=true;}LaneModel l=new SceneFusionEngine().extract(road,lines,false);assertTrue(l.boundaries.stream().anyMatch(x->x.type==LaneModel.Type.DASHED_CANDIDATE));}
    @Test public void exclusionsAreOptIn(){SceneOptions a=new SceneOptions(.65f,.45f,true,false,false,false,true),b=new SceneOptions(.65f,.45f,true,true,false,false,true);assertFalse(a.excluded(.1f,.8f));assertTrue(b.excluded(.1f,.8f));assertFalse(b.excluded(.5f,.8f));assertFalse(b.plausiblePerson(4,40));assertTrue(b.plausiblePerson(20,50));}
}
