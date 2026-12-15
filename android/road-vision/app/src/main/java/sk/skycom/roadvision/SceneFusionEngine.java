package sk.skycom.roadvision;
import java.util.*;

/** Low-resolution row-scan geometry from YOLOP binary masks. Only observed support is drawn. */
final class SceneFusionEngine {
    static final int GRID=96;
    private static final class Trace {
        final List<LaneModel.Point> points=new ArrayList<>();int first,last,hits,runs=1;
        Trace(int row,float x){first=last=row;add(row,x);}
        void add(int row,float x){if(hits>0&&last-row>1)runs++;last=row;hits++;points.add(new LaneModel.Point(x,(row+.5f)/GRID));}
        float predict(int row){LaneModel.Point p=points.get(points.size()-1);if(points.size()<2)return p.x;LaneModel.Point prev=points.get(points.size()-2);float dy=p.y-prev.y;if(Math.abs(dy)<.001f)return p.x;float slope=Math.max(-2,Math.min(2,(p.x-prev.x)/dy));return p.x+slope*((row+.5f)/GRID-p.y);}
    }
    private LaneModel previous;
    void clear(){previous=null;}
    LaneModel extract(boolean[] road,boolean[] marking,boolean temporal){
        if(road.length!=GRID*GRID||marking.length!=road.length)throw new IllegalArgumentException("grid size");
        ArrayList<LaneModel.Point> left=new ArrayList<>(),right=new ArrayList<>();
        int[] lo=new int[GRID],hi=new int[GRID];Arrays.fill(lo,-1);Arrays.fill(hi,-1);
        // Select widest contiguous observed road run, never bridge a disconnected island.
        for(int y=GRID-1;y>=GRID/3;y--){
            int start=-1,best=0;
            for(int x=0;x<=GRID;x++){boolean on=x<GRID&&road[y*GRID+x];if(on&&start<0)start=x;if(!on&&start>=0){if(x-start>best){best=x-start;lo[y]=start;hi[y]=x-1;}start=-1;}}
            if(best<8){lo[y]=hi[y]=-1;continue;}
            if(!left.isEmpty()){float lastL=left.get(left.size()-1).x,lastR=right.get(right.size()-1).x;float overlap=Math.min(lastR,(hi[y]+1f)/GRID)-Math.max(lastL,lo[y]/(float)GRID);if(overlap<.035f){lo[y]=hi[y]=-1;break;}}
            if(!left.isEmpty()&&Math.abs(y-(left.get(left.size()-1).y*GRID-.5f))>3)break;
            left.add(new LaneModel.Point(lo[y]/(float)GRID,(y+.5f)/GRID));right.add(new LaneModel.Point((hi[y]+1f)/GRID,(y+.5f)/GRID));
        }
        ArrayList<Trace> traces=new ArrayList<>();
        for(int y=GRID-1;y>=GRID/3;y--){
            if(lo[y]<0)continue;
            ArrayList<Float> centers=new ArrayList<>();
            for(int x=lo[y];x<=hi[y];){if(!marking[y*GRID+x]){x++;continue;}int st=x;while(x<=hi[y]&&marking[y*GRID+x])x++;int len=x-st;if(len<=Math.max(3,(hi[y]-lo[y])/5))centers.add((st+x)*.5f/GRID);}
            HashSet<Trace> used=new HashSet<>();
            for(float center:centers){
                Trace match=null;float best=.035f;
                for(Trace t:traces){int gap=t.last-y;if(gap<1||gap>8||used.contains(t))continue;float distance=Math.abs(center-t.predict(y));if(distance<best){best=distance;match=t;}}
                if(match!=null){match.add(y,center);used.add(match);}else if(traces.size()<120){Trace t=new Trace(y,center);traces.add(t);used.add(t);}
            }
        }
        ArrayList<LaneModel.Boundary> boundaries=new ArrayList<>();
        for(Trace t:traces){
            int span=t.first-t.last+1;if(span<12||t.hits<7||t.hits/(float)span<.42f)continue;
            float coverage=t.hits/(float)span;
            LaneModel.Type type=span>=20&&coverage>=.88f?LaneModel.Type.SOLID_CANDIDATE:span>=20&&t.runs>=3&&coverage<.78f?LaneModel.Type.DASHED_CANDIDATE:LaneModel.Type.UNKNOWN;
            List<LaneModel.Point> pts=smooth(t.points);
            if(temporal&&previous!=null)pts=blend(pts,previous.boundaries);
            boundaries.add(new LaneModel.Boundary(pts,type));
        }
        boundaries.sort(Comparator.comparingDouble(a->a.points.get(0).x));
        ArrayList<LaneModel.Region> regions=new ArrayList<>();
        for(int i=1;i<boundaries.size();i++){
            List<LaneModel.Point> a=boundaries.get(i-1).points,b=boundaries.get(i).points;
            float bottom=Math.min(a.get(0).y,b.get(0).y),top=Math.max(a.get(a.size()-1).y,b.get(b.size()-1).y);
            if(bottom-top<.14f)continue;
            ArrayList<LaneModel.Point> l=new ArrayList<>(),rr=new ArrayList<>();boolean valid=true;
            for(int k=0;k<=18;k++){float y=bottom+(top-bottom)*k/18f,x1=at(a,y),x2=at(b,y);int row=Math.max(0,Math.min(GRID-1,(int)(y*GRID)));
                if(x2-x1<.035f||lo[row]<0||x1<lo[row]/(float)GRID-.02f||x2>(hi[row]+1f)/GRID+.02f){valid=false;break;}l.add(new LaneModel.Point(x1,y));rr.add(new LaneModel.Point(x2,y));}
            if(!valid)continue;
            boolean ego=bottom>.72f&&l.get(0).x<.5f&&rr.get(0).x>.5f;
            Collections.reverse(rr);l.addAll(rr);regions.add(new LaneModel.Region(l,ego?LaneModel.Direction.EGO_CANDIDATE:LaneModel.Direction.UNKNOWN));
        }
        ArrayList<LaneModel.Point> outline=new ArrayList<>();if(left.size()>=8){outline.addAll(smooth(left));Collections.reverse(right);outline.addAll(smooth(right));}
        LaneModel result=new LaneModel(boundaries,regions,outline);previous=temporal?result:null;return result;
    }
    private static List<LaneModel.Point> smooth(List<LaneModel.Point> p){ArrayList<LaneModel.Point> out=new ArrayList<>();for(int i=0;i<p.size();i++){float sum=0;int n=0;for(int j=Math.max(0,i-2);j<=Math.min(p.size()-1,i+2);j++){sum+=p.get(j).x;n++;}out.add(new LaneModel.Point(sum/n,p.get(i).y));}return out;}
    private static float at(List<LaneModel.Point> p,float y){
        if(y>=p.get(0).y)return p.get(0).x;
        for(int i=1;i<p.size();i++){LaneModel.Point a=p.get(i-1),b=p.get(i);if(y>=b.y){float f=(a.y-y)/(a.y-b.y);return a.x+(b.x-a.x)*f;}}
        return p.get(p.size()-1).x;
    }
    private static List<LaneModel.Point> blend(List<LaneModel.Point> pts,List<LaneModel.Boundary> prior){
        LaneModel.Boundary best=null;float dist=.035f;float y=pts.get(0).y;
        for(LaneModel.Boundary b:prior){if(y>b.points.get(0).y+.04f||y<b.points.get(b.points.size()-1).y)continue;float q=Math.abs(at(b.points,y)-pts.get(0).x);if(q<dist){dist=q;best=b;}}
        if(best==null)return pts;ArrayList<LaneModel.Point> out=new ArrayList<>();
        for(LaneModel.Point p:pts){float x=at(best.points,p.y);out.add(new LaneModel.Point(Math.abs(x-p.x)<.04f?p.x*.7f+x*.3f:p.x,p.y));}return out;
    }
}
