package sk.skycom.roadvision;
import java.util.*;
/** Normalized image-space geometry. No calibrated distances or inferred traffic directions. */
final class LaneModel {
    enum Type { SOLID_CANDIDATE, DASHED_CANDIDATE, UNKNOWN }
    enum Direction { EGO_CANDIDATE, UNKNOWN, SAME, OPPOSITE }
    static final class Point {final float x,y;Point(float x,float y){this.x=x;this.y=y;}}
    static final class Boundary {
        final List<Point> points;final Type type;
        Boundary(List<Point> p,Type t){points=Collections.unmodifiableList(new ArrayList<>(p));type=t;}
    }
    static final class Region {
        final List<Point> polygon;final Direction direction;
        Region(List<Point> p,Direction d){polygon=Collections.unmodifiableList(new ArrayList<>(p));direction=d;}
    }
    final List<Boundary> boundaries;final List<Region> regions;final List<Point> roadOutline;
    LaneModel(List<Boundary> b,List<Region> r,List<Point> outline){boundaries=Collections.unmodifiableList(new ArrayList<>(b));regions=Collections.unmodifiableList(new ArrayList<>(r));roadOutline=Collections.unmodifiableList(new ArrayList<>(outline));}
    static LaneModel empty(){return new LaneModel(Collections.emptyList(),Collections.emptyList(),Collections.emptyList());}
}
