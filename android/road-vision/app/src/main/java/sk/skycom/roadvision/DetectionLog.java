package sk.skycom.roadvision;

import android.location.Location;
import java.time.Instant;
import java.util.*;
import java.util.regex.Pattern;

// Bounded local session log. No network, owner lookup or cross-session plate tracking.
final class DetectionLog {
    static final int CAP=10000;
    static final class Fix {
        final double lat,lon;final float accuracy;final Float speed;final long ageMs;
        Fix(Location l,long age){lat=l.getLatitude();lon=l.getLongitude();accuracy=l.getAccuracy();speed=l.hasSpeed()?l.getSpeed()*3.6f:null;ageMs=age;}
    }
    static final class Event {
        final String type,value,source,method;final long time;final Float confidence;final Fix fix;
        Event(String t,String v,String s,String m,long at,Float c,Fix f){type=t;value=v;source=s;method=m;time=at;confidence=c;fix=f;}
    }
    private final ArrayList<Event> events=new ArrayList<>();
    private final Map<String,Event> lastSigns=new HashMap<>();
    private final Set<String> seenPlates=new HashSet<>();
    private final Map<String,Long> pendingPlates=new HashMap<>();
    static final Pattern SK=Pattern.compile("[A-Z]{2}[0-9]{3}[A-Z]{2}");
    synchronized boolean sign(String label,float score,long at,Fix fix,String source){
        if(events.size()>=CAP||label==null||label.isBlank()||!Float.isFinite(score))return false;
        String key=source+"|"+label;Event prev=lastSigns.get(key);
        if(prev!=null&&at-prev.time>=0&&at-prev.time<8000){
            if(fix==null||prev.fix==null)return false;
            float[] distance=new float[1];Location.distanceBetween(fix.lat,fix.lon,prev.fix.lat,prev.fix.lon,distance);
            if(distance[0]<Math.max(35,fix.accuracy+prev.fix.accuracy))return false;
        }
        Event e=new Event("sign",label,source,"yolo",at,score,fix);events.add(e);lastSigns.put(key,e);return true;
    }
    synchronized boolean plateCandidate(String text,long at,Fix fix){
        if(events.size()>=CAP)return false;
        String value=text.toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]","");
        if(!SK.matcher(value).matches()||seenPlates.contains(value))return false;
        pendingPlates.entrySet().removeIf(x->at-x.getValue()>5000||at<x.getValue());
        Long prev=pendingPlates.put(value,at);
        if(prev==null||at-prev<350||at-prev>5000)return false;
        pendingPlates.remove(value);seenPlates.add(value);
        events.add(new Event("plate_candidate",value,"camera","ocr_two_frames_unverified",at,null,fix));return true;
    }
    synchronized void resetPending(){pendingPlates.clear();lastSigns.clear();}
    synchronized List<Event> snapshot(){return new ArrayList<>(events);}
    synchronized int size(){return events.size();}
    synchronized void clear(){events.clear();lastSigns.clear();seenPlates.clear();pendingPlates.clear();}
    synchronized void removePlates(){events.removeIf(e->e.type.equals("plate_candidate"));seenPlates.clear();pendingPlates.clear();}
    static String cell(String v){if(v==null)return "";if(!v.isEmpty()&&"=+-@\t\r".indexOf(v.charAt(0))>=0)v="'"+v;return "\""+v.replace("\"","\"\"")+"\"";}
    static String number(Number n){return n==null?"":n.toString();}
    static String csv(List<Event> rows,boolean includePlates){
        StringBuilder s=new StringBuilder("\uFEFFtimestamp_utc,type,value,confidence,source,method,camera_latitude,camera_longitude,gps_accuracy_m,gps_age_ms,speed_kmh\r\n");
        for(Event e:rows){if(!includePlates&&e.type.equals("plate_candidate"))continue;Fix f=e.fix;
            s.append(cell(Instant.ofEpochMilli(e.time).toString())).append(',').append(cell(e.type)).append(',').append(cell(e.value)).append(',').append(number(e.confidence)).append(',').append(cell(e.source)).append(',').append(cell(e.method)).append(',').append(f==null?"":number(f.lat)).append(',').append(f==null?"":number(f.lon)).append(',').append(f==null?"":number(f.accuracy)).append(',').append(f==null?"":number(f.ageMs)).append(',').append(f==null?"":number(f.speed)).append("\r\n");
        }return s.toString();
    }
}
