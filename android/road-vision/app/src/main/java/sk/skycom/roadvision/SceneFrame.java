package sk.skycom.roadvision;
import java.util.*;
/** Scene snapshot separates road geometry from tracked actors and traffic controls. */
final class SceneFrame {
    final long timeMs;final LaneModel lanes;final List<RoadEngine.Box> actors,signs,lights;
    SceneFrame(long time,LaneModel lanes,List<RoadEngine.Box> actors,List<RoadEngine.Box> signs,List<RoadEngine.Box> lights){
        timeMs=time;this.lanes=lanes;this.actors=Collections.unmodifiableList(new ArrayList<>(actors));this.signs=Collections.unmodifiableList(new ArrayList<>(signs));this.lights=Collections.unmodifiableList(new ArrayList<>(lights));
    }
}
