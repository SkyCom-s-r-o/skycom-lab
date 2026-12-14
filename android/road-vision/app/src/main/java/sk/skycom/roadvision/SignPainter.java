package sk.skycom.roadvision;

import android.graphics.*;
import java.util.List;

/** Original vector-style schematic pictograms drawn into the same AI bitmap as detections.
 * They are illustrations of detected labels, not certified road-sign assets. */
final class SignPainter {
    private static final int RED=0xffce2028,WHITE=0xfffafafa,BLACK=0xff181818,BLUE=0xff1954a3,YELLOW=0xffffd332;
    private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
    private void fill(int color){p.setStyle(Paint.Style.FILL);p.setColor(color);}
    private void line(Canvas c,int color,float width,float x,float y,float a,float b){p.setStyle(Paint.Style.STROKE);p.setColor(color);p.setStrokeWidth(width);p.setStrokeCap(Paint.Cap.ROUND);c.drawLine(x,y,a,b,p);p.setStyle(Paint.Style.FILL);}
    private void circle(Canvas c,float x,float y,float r,int color){fill(color);c.drawCircle(x,y,r,p);}
    private void polygon(Canvas c,int color,float... xy){Path path=new Path();path.moveTo(xy[0],xy[1]);for(int i=2;i<xy.length;i+=2)path.lineTo(xy[i],xy[i+1]);path.close();fill(color);c.drawPath(path,p);}
    private void rect(Canvas c,int color,float l,float t,float r,float b){fill(color);c.drawRect(l,t,r,b,p);}
    private void text(Canvas c,String s,float x,float y,float size,int color){
        fill(color);p.setTypeface(Typeface.create("sans-serif-condensed",Typeface.BOLD));p.setTextAlign(Paint.Align.CENTER);p.setTextSize(size);c.drawText(s,x,y-(p.ascent()+p.descent())*.5f,p);
    }
    private void ring(Canvas c){circle(c,50,50,47,RED);circle(c,50,50,36,WHITE);}
    private void triangle(Canvas c){polygon(c,RED,50,3,98,91,2,91);polygon(c,WHITE,50,22,82,82,18,82);}
    private void slash(Canvas c){line(c,0xff444444,8,17,82,83,18);}
    private void arrow(Canvas c){polygon(c,WHITE,44,80,56,80,56,40,73,40,50,16,27,40,44,40);}
    private void person(Canvas c){circle(c,50,39,6,BLACK);line(c,BLACK,6,50,47,45,59);line(c,BLACK,5,45,59,32,75);line(c,BLACK,5,45,59,60,74);line(c,BLACK,5,49,48,62,54);line(c,BLACK,5,49,48,36,54);}
    private void car(Canvas c,int color,float x){polygon(c,color,x,49,x+4,37,x+18,37,x+23,49,x+23,70,x,70);rect(c,WHITE,x+5,43,x+18,49);}
    private void arrowAt(Canvas c,float angle,float x,float y,float scale,int color){
        int v=c.save();c.translate(x,y);c.rotate(angle);c.scale(scale,scale);c.translate(-50,-50);
        polygon(c,color,44,80,56,80,56,40,73,40,50,16,27,40,44,40);c.restoreToCount(v);
    }
    private void bend(Canvas c,int color,boolean left,boolean sharp){
        int v=c.save();if(left)c.scale(-1,1,50,50);
        if(sharp){line(c,color,9,38,77,38,49);line(c,color,9,38,49,66,34);}
        else{Path path=new Path();path.moveTo(37,77);path.cubicTo(37,51,39,39,67,34);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(9);p.setColor(color);c.drawPath(path,p);p.setStyle(Paint.Style.FILL);}
        polygon(c,color,57,25,76,32,63,45);c.restoreToCount(v);
    }
    private void truck(Canvas c,int color,float x,float y,float scale){int v=c.save();c.translate(x,y);c.scale(scale,scale);rect(c,color,0,0,39,26);polygon(c,color,39,8,50,8,59,19,59,26,39,26);circle(c,12,28,5,color);circle(c,48,28,5,color);c.restoreToCount(v);}
    private void bus(Canvas c,int color){rect(c,color,26,24,74,72);rect(c,WHITE,33,30,67,48);circle(c,36,73,6,color);circle(c,64,73,6,color);circle(c,36,61,4,WHITE);circle(c,64,61,4,WHITE);}
    private void bicycle(Canvas c,int color){p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(4);p.setColor(color);c.drawCircle(30,65,13,p);c.drawCircle(72,65,13,p);p.setStyle(Paint.Style.FILL);line(c,color,4,30,65,44,43);line(c,color,4,44,43,59,65);line(c,color,4,59,65,30,65);line(c,color,4,59,65,65,39);line(c,color,4,65,39,72,65);line(c,color,4,39,40,49,40);line(c,color,4,65,39,73,39);}
    private void animal(Canvas c,boolean wild){rect(c,BLACK,31,48,65,62);line(c,BLACK,5,37,59,34,76);line(c,BLACK,5,58,59,61,76);line(c,BLACK,6,62,52,71,39);circle(c,74,37,6,BLACK);line(c,BLACK,4,32,49,23,43);if(wild){line(c,BLACK,3,72,33,66,24);line(c,BLACK,3,76,33,80,24);}else{line(c,BLACK,3,70,34,65,31);line(c,BLACK,3,77,34,82,31);}}
    private void roundabout(Canvas c,int color){for(int i=0;i<3;i++){int v=c.save();c.rotate(i*120,50,50);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(5);p.setColor(color);c.drawArc(30,30,70,70,200,82,false,p);polygon(c,color,53,22,63,33,49,37);c.restoreToCount(v);}}
    /** Decorative post in image coordinates, not metric depth or measured ground contact. */
    void post(Canvas c,float x,float y,float size,float bottom){
        float cx=x+size*.5f,top=y+size*.70f,end=Math.min(bottom-size*.03f,y+size*2.7f);
        if(end<=top)return;float width=Math.max(2,size*.085f);
        fill(0x35000000);c.drawOval(cx-width*2.5f,end-width*.5f,cx+width*2.5f,end+width*.5f,p);
        rect(c,0xff556674,cx-width*.5f,top,cx+width*.5f,end);
        rect(c,0xffa1afba,cx-width*.5f,top,cx-width*.12f,end);
        rect(c,0xff354653,cx+width*.22f,top,cx+width*.5f,end);
    }
    void draw(Canvas c,SignCatalog s,float x,float y,float size){
        int saved=c.save();c.translate(x,y);c.scale(size/100f,size/100f);
        switch(s.kind){
            case SPEED:case END_SPEED:
                if(s.kind==SignCatalog.Kind.SPEED)ring(c);else{circle(c,50,50,47,BLACK);circle(c,50,50,43,WHITE);}
                text(c,Integer.toString(s.speed),50,50,s.speed>=100?39:49,BLACK);if(s.kind==SignCatalog.Kind.END_SPEED)slash(c);break;
            case STOP:polygon(c,WHITE,30,1,70,1,99,30,99,70,70,99,30,99,1,70,1,30);polygon(c,RED,32,5,68,5,95,32,95,68,68,95,32,95,5,68,5,32);text(c,"STOP",50,50,31,WHITE);break;
            case GIVE_WAY:polygon(c,RED,2,8,98,8,50,95);polygon(c,WHITE,18,19,82,19,50,77);break;
            case NO_ENTRY:circle(c,50,50,47,RED);rect(c,WHITE,13,39,87,61);break;
            case NO_VEHICLES:ring(c);break;
            case PRIORITY:case END_PRIORITY:polygon(c,BLACK,50,1,99,50,50,99,1,50);polygon(c,WHITE,50,4,96,50,50,96,4,50);polygon(c,YELLOW,50,18,82,50,50,82,18,50);if(s.kind==SignCatalog.Kind.END_PRIORITY)slash(c);break;
            case ROUNDABOUT:
                circle(c,50,50,47,BLUE);for(int i=0;i<3;i++){int v=c.save();c.rotate(i*120,50,50);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(7);p.setColor(WHITE);c.drawArc(23,23,77,77,200,82,false,p);polygon(c,WHITE,54,13,67,27,49,33);c.restoreToCount(v);}break;
            case ROADWORKS:triangle(c);circle(c,47,43,6,BLACK);line(c,BLACK,6,47,50,42,61);line(c,BLACK,5,42,61,32,77);line(c,BLACK,5,42,61,53,77);line(c,BLACK,5,47,51,60,58);line(c,BLACK,3,60,48,73,76);polygon(c,BLACK,61,79,73,66,79,79);break;
            case CROSSING:rect(c,BLUE,3,3,97,97);polygon(c,WHITE,50,12,89,87,11,87);person(c);for(int i=0;i<4;i++)rect(c,BLACK,23+i*14,81,31+i*14,85);break;
            case MOTORWAY:case END_MOTORWAY:rect(c,BLUE,3,3,97,97);line(c,WHITE,7,21,82,40,18);line(c,WHITE,7,79,82,60,18);line(c,WHITE,5,18,38,82,38);line(c,WHITE,4,50,53,50,66);if(s.kind==SignCatalog.Kind.END_MOTORWAY)line(c,RED,8,10,90,90,10);break;
            case TOWN:case END_TOWN:rect(c,WHITE,2,18,98,82);rect(c,BLACK,5,21,95,79);rect(c,WHITE,8,24,92,76);text(c,"OBEC",50,50,24,BLACK);if(s.kind==SignCatalog.Kind.END_TOWN)line(c,RED,8,10,77,90,23);break;
            case PARKING:rect(c,BLUE,3,3,97,97);text(c,"P",50,50,70,WHITE);break;
            case NO_PARKING:case NO_STOPPING:circle(c,50,50,47,RED);circle(c,50,50,36,BLUE);line(c,RED,9,24,24,76,76);if(s.kind==SignCatalog.Kind.NO_STOPPING)line(c,RED,9,24,76,76,24);break;
            case NO_OVERTAKING:ring(c);car(c,RED,24);car(c,BLACK,53);break;
            case STRAIGHT:case LEFT:case RIGHT:circle(c,50,50,47,BLUE);int v=c.save();if(s.kind==SignCatalog.Kind.LEFT)c.rotate(-90,50,50);else if(s.kind==SignCatalog.Kind.RIGHT)c.rotate(90,50,50);arrow(c);c.restoreToCount(v);break;
            case WARN:triangle(c);text(c,"!",50,58,50,BLACK);break;
            case NO_TRUCK_OVERTAKING:ring(c);truck(c,RED,17,40,.52f);car(c,BLACK,57);break;
            case NO_TRUCKS:ring(c);truck(c,BLACK,22,36,.94f);break;
            case NO_LEFT:case NO_RIGHT:ring(c);bend(c,BLACK,s.kind==SignCatalog.Kind.NO_LEFT,true);line(c,RED,8,18,18,82,82);break;
            case NO_U_TURN:ring(c);p.setStyle(Paint.Style.STROKE);p.setColor(BLACK);p.setStrokeWidth(9);c.drawArc(32,23,72,63,180,180,false,p);p.setStyle(Paint.Style.FILL);line(c,BLACK,9,32,43,32,76);line(c,BLACK,9,72,43,72,61);polygon(c,BLACK,58,56,85,56,72,77);line(c,RED,8,18,18,82,82);break;
            case WEIGHT_35:case WEIGHT_75:ring(c);text(c,s.kind==SignCatalog.Kind.WEIGHT_35?"3,5 t":"7,5 t",50,50,26,BLACK);break;
            case BUS_STOP:rect(c,BLUE,3,3,97,97);rect(c,WHITE,17,16,83,84);bus(c,BLACK);break;
            case ONE_WAY:rect(c,BLUE,3,3,97,97);arrowAt(c,0,50,50,1,WHITE);break;
            case TAXI:rect(c,BLUE,3,3,97,97);text(c,"TAXI",50,50,29,WHITE);break;
            case CHILDREN:triangle(c);int child=c.save();c.translate(-5,9);c.scale(.74f,.74f,50,50);person(c);c.restoreToCount(child);child=c.save();c.translate(13,15);c.scale(.54f,.54f,50,50);person(c);c.restoreToCount(child);break;
            case WARN_CROSSING:triangle(c);person(c);for(int i=0;i<3;i++)rect(c,BLACK,31+i*14,78,39+i*14,82);break;
            case CYCLISTS:triangle(c);int cycle=c.save();c.scale(.74f,.74f,50,58);bicycle(c,BLACK);c.restoreToCount(cycle);break;
            case BIKE_LANE:circle(c,50,50,47,BLUE);bicycle(c,WHITE);break;
            case CURVE_LEFT:case CURVE_RIGHT:case SHARP_LEFT:case SHARP_RIGHT:triangle(c);int bendSave=c.save();c.scale(.8f,.8f,50,58);bend(c,BLACK,s.kind==SignCatalog.Kind.CURVE_LEFT||s.kind==SignCatalog.Kind.SHARP_LEFT,s.kind==SignCatalog.Kind.SHARP_LEFT||s.kind==SignCatalog.Kind.SHARP_RIGHT);c.restoreToCount(bendSave);break;
            case DOMESTIC_ANIMALS:case WILD_ANIMALS:triangle(c);animal(c,s.kind==SignCatalog.Kind.WILD_ANIMALS);break;
            case ROUGH_ROAD:case HUMP:triangle(c);Path hump=new Path();hump.moveTo(24,73);hump.quadTo(35,47,47,73);if(s.kind==SignCatalog.Kind.ROUGH_ROAD)hump.quadTo(58,47,76,73);else hump.lineTo(76,73);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(6);p.setColor(BLACK);c.drawPath(hump,p);p.setStyle(Paint.Style.FILL);break;
            case WARN_ROUNDABOUT:triangle(c);int round=c.save();c.translate(0,10);c.scale(.8f,.8f,50,50);roundabout(c,BLACK);c.restoreToCount(round);break;
            case SLIPPERY:triangle(c);car(c,BLACK,39);line(c,BLACK,3,42,72,36,78);line(c,BLACK,3,36,78,41,83);line(c,BLACK,3,58,72,52,78);line(c,BLACK,3,52,78,57,83);break;
            case WARN_SIGNAL:triangle(c);rect(c,BLACK,41,34,59,79);circle(c,50,43,5,RED);circle(c,50,56,5,YELLOW);circle(c,50,69,5,0xff2a9c49);break;
            case TRAM:triangle(c);rect(c,BLACK,34,39,66,70);rect(c,WHITE,39,44,61,55);line(c,BLACK,4,35,78,65,78);line(c,BLACK,3,43,38,50,30);line(c,BLACK,3,50,30,57,38);break;
            case TWO_WAY:triangle(c);arrowAt(c,0,40,59,.55f,BLACK);arrowAt(c,180,61,59,.55f,BLACK);break;
            case LEFT_RIGHT:case STRAIGHT_LEFT:case STRAIGHT_RIGHT:circle(c,50,50,47,BLUE);line(c,WHITE,9,50,79,50,49);
                if(s.kind!=SignCatalog.Kind.LEFT_RIGHT)arrowAt(c,0,50,43,.78f,WHITE);
                if(s.kind!=SignCatalog.Kind.STRAIGHT_RIGHT)arrowAt(c,-90,37,49,.65f,WHITE);
                if(s.kind!=SignCatalog.Kind.STRAIGHT_LEFT)arrowAt(c,90,63,49,.65f,WHITE);break;
            case PASS_LEFT:case PASS_RIGHT:case PASS_EITHER:circle(c,50,50,47,BLUE);
                if(s.kind==SignCatalog.Kind.PASS_EITHER){arrowAt(c,135,32,51,.7f,WHITE);arrowAt(c,225,68,51,.7f,WHITE);}
                else arrowAt(c,s.kind==SignCatalog.Kind.PASS_RIGHT?135:225,50,50,1.05f,WHITE);break;
            case TEXT:circle(c,50,50,43,0xff60717e);circle(c,50,50,35,0xff23313d);circle(c,50,50,7,0xffa3b4c8);break;
        }
        c.restoreToCount(saved);
    }
    void strip(Canvas c,Bitmap b,List<RecentSigns.Entry> entries,long now){
        if(entries.isEmpty())return;
        float unit=Math.max(26,Math.min(b.getWidth()*.12f,b.getHeight()*.085f)),pad=unit*.18f;
        int n=Math.min(entries.size(),Math.min(5,Math.max(1,(int)((b.getWidth()-2*pad)/(unit+pad)))));
        float x=pad,y=Math.min(b.getHeight()*.17f,unit*1.6f),w=n*(unit+pad)+pad,h=unit+pad*2;
        fill(0xe6111923);c.drawRoundRect(x,y,x+w,y+h,pad,pad,p);
        for(int i=0;i<n;i++){RecentSigns.Entry entry=entries.get(i);SignCatalog s=SignCatalog.of(entry.label);draw(c,s,x+pad+i*(unit+pad),y+pad,unit);}
    }
}
