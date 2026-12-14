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
            case TEXT:break;
        }
        c.restoreToCount(saved);
    }
    void strip(Canvas c,Bitmap b,List<RecentSigns.Entry> entries,long now){
        if(entries.isEmpty())return;
        float unit=Math.max(26,Math.min(b.getWidth()*.12f,b.getHeight()*.085f)),pad=unit*.18f;
        int n=Math.min(entries.size(),Math.min(5,Math.max(1,(int)((b.getWidth()-2*pad)/(unit+pad)))));
        float x=pad,y=Math.min(b.getHeight()*.17f,unit*1.6f),w=n*(unit+pad)+pad,h=unit+pad*2+unit*.34f;
        fill(0xe6111923);c.drawRoundRect(x,y,x+w,y+h,pad,pad,p);
        p.setTextAlign(Paint.Align.LEFT);p.setTypeface(Typeface.create("sans-serif",Typeface.NORMAL));p.setTextSize(unit*.24f);p.setColor(WHITE);c.drawText("Nedávno detegované",x+pad,y+pad+unit*.22f,p);
        for(int i=0;i<n;i++){RecentSigns.Entry entry=entries.get(i);SignCatalog s=SignCatalog.of(entry.label);draw(c,s,x+pad+i*(unit+pad),y+pad+unit*.34f,unit);}
    }
}
