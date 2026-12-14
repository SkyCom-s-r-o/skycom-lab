package sk.skycom.roadvision;

import java.util.*;

/** Lightweight, frame-local association with bounded temporal hysteresis. No predicted motion. */
final class TemporalObjectTracker {
    static final int CONFIRM_HITS=3, DROP_MISSES=4;
    static final long MAX_GAP_MS=400;
    static float retentionThreshold(float acquisition){return Math.max(.10f,acquisition-.15f);}
    static String family(String label){
        return label.equals("Vozidlo")||label.equals("Nákladné vozidlo")||label.equals("Autobus")?"Vozidlo":label;
    }
    static boolean heavy(String label){return label.equals("Nákladné vozidlo")||label.equals("Autobus");}
    static boolean reliableHeavy(float score,float competingScore){
        return Float.isFinite(score)&&Float.isFinite(competingScore)&&score>=.60f&&score-competingScore>=.12f;
    }
    static final class Observation {
        final float left,top,right,bottom,score;final String label;final boolean reliableLabel;
        Observation(float l,float t,float r,float b,float score,String label,boolean reliable){
            left=l;top=t;right=r;bottom=b;this.score=score;this.label=label;reliableLabel=reliable;
        }
    }
    static final class Result {
        final long id;final Observation geometry;final String label;final boolean retained,confirmed;
        Result(long id,Observation g,String label,boolean retained,boolean confirmed){this.id=id;geometry=g;this.label=label;this.retained=retained;this.confirmed=confirmed;}
    }
    private static final class Track {
        final long id;final String family;Observation geometry;String stable,pending="";int pendingHits,hits,misses;long lastStrong=-1;boolean confirmed;
        Track(long id,Observation o){this.id=id;family=family(o.label);stable=family;geometry=o;}
        boolean expired(long now){return lastStrong<0||now-lastStrong>MAX_GAP_MS||misses>=DROP_MISSES;}
        void strong(Observation o,long now){
            if(!confirmed&&(misses>0||lastStrong<0||now-lastStrong>MAX_GAP_MS))hits=0;
            lastStrong=now;misses=0;geometry=o;
            if(++hits>=CONFIRM_HITS)confirmed=true;
            String candidate=heavy(o.label)&&!o.reliableLabel?family:o.label;
            if(candidate.equals(stable)){pending="";pendingHits=0;}
            else {if(!candidate.equals(pending)){pending=candidate;pendingHits=0;}if(++pendingHits>=CONFIRM_HITS){stable=candidate;pending="";pendingHits=0;}}
        }
        void weak(Observation o){misses++;if(!confirmed)hits=0;pending="";pendingHits=0;if(o!=null)geometry=o;}
        boolean retain(long now){return confirmed&&!expired(now);}
    }
    private List<Track> tracks=new ArrayList<>();private long nextId=1;
    void clear(){tracks.clear();nextId=1;}
    static float iou(Observation a,Observation b){
        float intersection=Math.max(0,Math.min(a.right,b.right)-Math.max(a.left,b.left))*Math.max(0,Math.min(a.bottom,b.bottom)-Math.max(a.top,b.top));
        float aa=(a.right-a.left)*(a.bottom-a.top),bb=(b.right-b.left)*(b.bottom-b.top);
        return intersection/Math.max(1,aa+bb-intersection);
    }
    List<Result> update(List<Observation> observations,float acquire,long now){
        List<Observation> ordered=new ArrayList<>(observations);
        ordered.sort((a,b)->Float.compare(b.score,a.score));
        List<Track> next=new ArrayList<>();List<Result> out=new ArrayList<>();Set<Track> used=new HashSet<>();
        for(Observation o:ordered){
            if(!Float.isFinite(o.score)||o.score<retentionThreshold(acquire)||o.right-o.left<2||o.bottom-o.top<2)continue;
            boolean strong=o.score>=acquire;Track match=null;float overlap=.30f;
            for(Track t:tracks){
                if(used.contains(t)||t.expired(now)||!t.family.equals(family(o.label)))continue;
                float value=iou(t.geometry,o);if(value>overlap){overlap=value;match=t;}
            }
            if(!strong&&(match==null||!match.confirmed))continue;
            // Do not create a second track for a duplicate overlapping observation.
            boolean duplicate=false;
            for(Result result:out)if(family(result.label).equals(family(o.label))&&iou(result.geometry,o)>.60f){duplicate=true;break;}
            if(duplicate)continue;
            Track t=match==null?new Track(nextId++,o):match;
            if(match!=null)used.add(match);
            if(strong){t.strong(o,now);out.add(new Result(t.id,t.geometry,t.stable,false,t.confirmed));next.add(t);}
            else {t.weak(o);if(t.retain(now)){out.add(new Result(t.id,t.geometry,t.stable,true,t.confirmed));next.add(t);}}
        }
        for(Track t:tracks){
            if(used.contains(t)||t.expired(now))continue;
            t.weak(null);if(!t.retain(now))continue;
            boolean duplicate=false;for(Result result:out)if(family(result.label).equals(t.family)&&iou(t.geometry,result.geometry)>.30f){duplicate=true;break;}
            if(!duplicate){out.add(new Result(t.id,t.geometry,t.stable,true,t.confirmed));next.add(t);}
        }
        tracks=next;return out;
    }
}
