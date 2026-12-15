package sk.skycom.roadvision;
import android.graphics.*;
import java.util.*;
/** Independent illustrative 2.5D view. Projection is normalized, not metric. */
final class TeslaSceneRenderer {
    private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
    private float w,h;
    private float y(float v){return h*(.12f+.74f*Math.max(0,Math.min(1,(v-.33f)/.67f)));}
    private float x(float u,float v){float t=Math.max(0,Math.min(1,(v-.33f)/.67f));return w*(.5f+(u-.5f)*(.95f+.45f*t));}
    private Path path(List<LaneModel.Point> pts,boolean close){Path path=new Path();boolean first=true;for(LaneModel.Point q:pts){if(first){path.moveTo(x(q.x,q.y),y(q.y));first=false;}else path.lineTo(x(q.x,q.y),y(q.y));}if(close)path.close();return path;}
    private void fill(int c){p.setShader(null);p.setStyle(Paint.Style.FILL);p.setColor(c);}
    private void line(Canvas c,Path path,int color,float width){p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(width);p.setColor(color);p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeJoin(Paint.Join.ROUND);c.drawPath(path,p);p.setStyle(Paint.Style.FILL);}
    void render(Canvas c,Bitmap bitmap,SceneFrame scene){
        w=bitmap.getWidth();h=bitmap.getHeight();c.drawColor(0xff111923);
        LaneModel lane=scene.lanes;
        if(!lane.roadOutline.isEmpty()){Path road=path(lane.roadOutline,true);fill(0xff354451);c.drawPath(road,p);int mid=lane.roadOutline.size()/2;float edgeWidth=Math.max(1,w*.003f);line(c,path(lane.roadOutline.subList(0,mid),false),0xff74828b,edgeWidth);line(c,path(lane.roadOutline.subList(mid,lane.roadOutline.size()),false),0xff74828b,edgeWidth);}
        for(LaneModel.Region region:lane.regions){fill(region.direction==LaneModel.Direction.EGO_CANDIDATE?0xff285d53:region.direction==LaneModel.Direction.OPPOSITE?0xff813e43:0xff40505c);c.drawPath(path(region.polygon,true),p);}
        for(LaneModel.Boundary boundary:lane.boundaries){
            float width=Math.max(1.5f,w*.004f);
            if(boundary.type==LaneModel.Type.DASHED_CANDIDATE){p.setPathEffect(new DashPathEffect(new float[]{w*.035f,w*.023f},0));line(c,path(boundary.points,false),0xffd0dbe4,width);p.setPathEffect(null);}
            else if(boundary.type==LaneModel.Type.SOLID_CANDIDATE)line(c,path(boundary.points,false),0xffd0dbe4,width);
            else {List<LaneModel.Point> segment=new ArrayList<>();float last=2;for(LaneModel.Point q:boundary.points){if(last-q.y>2.1f/SceneFusionEngine.GRID){if(segment.size()>1)line(c,path(segment,false),0xff8998a7,width);segment.clear();}segment.add(q);last=q.y;}if(segment.size()>1)line(c,path(segment,false),0xff8998a7,width);}
        }
        List<RoadEngine.Box> actors=new ArrayList<>(scene.actors);actors.sort(Comparator.comparingDouble(a->a.rect.bottom));
        for(RoadEngine.Box box:actors){
            float u=box.rect.centerX()/w,v=box.rect.bottom/h;float cx=x(u,v),cy=y(v);
            float size=Math.max(w*.022f,Math.min(w*.23f,box.rect.width()*.86f));if(box.retained)size*=.97f;
            if(box.name.equals("Chodec")){fill(box.retained?0xff85949d:0xffc7d4dc);c.drawCircle(cx,cy-size*1.6f,size*.24f,p);c.drawRoundRect(cx-size*.19f,cy-size*1.32f,cx+size*.19f,cy-size*.48f,size*.12f,size*.12f,p);p.setStrokeWidth(size*.13f);c.drawLine(cx-size*.08f,cy-size*.52f,cx-size*.19f,cy,p);c.drawLine(cx+size*.08f,cy-size*.52f,cx+size*.19f,cy,p);}
            else if(box.name.equals("Bicykel")||box.name.equals("Motocykel")){fill(0xff9aaeba);c.drawOval(cx-size*.22f,cy-size*.85f,cx+size*.22f,cy,p);fill(0xff40586a);c.drawRoundRect(cx-size*.16f,cy-size*.66f,cx+size*.16f,cy-size*.19f,size*.12f,size*.12f,p);}
            else car(c,cx,cy,size,box.name.equals("Autobus")||box.name.equals("Nákladné vozidlo")?size*1.5f:size*1.13f,box.retained?0xff586775:0xff8da4b6,false);
        }
        // Project sign faces and lights independently of the vehicle anchor. No lane relevance assumed.
        RoadEngine.drawBoxes(c,bitmap,projectControls(scene.signs),true);RoadEngine.drawBoxes(c,bitmap,projectControls(scene.lights),true);
        float egoW=w*.13f;car(c,w*.5f,h*.965f,egoW,Math.min(h*.16f,egoW*1.65f),0xffd4e4ed,true);
    }
    private List<RoadEngine.Box> projectControls(List<RoadEngine.Box> boxes){
        ArrayList<RoadEngine.Box> out=new ArrayList<>();
        for(RoadEngine.Box b:boxes){RectF r=b.rect;float v=r.centerY()/h,cx=x(r.centerX()/w,v),cy=h*Math.max(.035f,Math.min(.78f,v*.86f));float bw=Math.max(3,r.width()*.8f),bh=Math.max(3,r.height()*.8f);out.add(new RoadEngine.Box(new RectF(cx-bw/2,cy-bh/2,cx+bw/2,cy+bh/2),b.score,b.name,b.color,b.light,b.retained,b.reliableLabel));}
        return out;
    }
    private void car(Canvas c,float cx,float bottom,float width,float height,int color,boolean ego){
        float l=cx-width*.5f,t=bottom-height,r=cx+width*.5f,rad=width*.19f;
        fill(0x70000000);c.drawRoundRect(l+width*.06f,t+width*.06f,r+width*.06f,bottom+width*.06f,rad,rad,p);
        fill(0xff263744);c.drawRoundRect(l,t,r,bottom,rad,rad,p);
        fill(color);c.drawRoundRect(l+width*.04f,t+width*.03f,r-width*.04f,bottom-width*.04f,rad,rad,p);
        fill(0xff3d5669);c.drawRoundRect(l+width*.15f,t+height*.19f,r-width*.15f,t+height*.37f,rad*.5f,rad*.5f,p);
        c.drawRoundRect(l+width*.15f,t+height*.66f,r-width*.15f,t+height*.79f,rad*.5f,rad*.5f,p);
        fill(0xffcfdce5);c.drawRoundRect(l+width*.13f,t+height*.42f,r-width*.13f,t+height*.62f,rad*.6f,rad*.6f,p);
        fill(0xffa65e62);c.drawRect(l+width*.10f,bottom-height*.13f,l+width*.29f,bottom-height*.08f,p);c.drawRect(r-width*.29f,bottom-height*.13f,r-width*.10f,bottom-height*.08f,p);
    }
}
