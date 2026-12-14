package sk.skycom.roadvision;

import java.util.Locale;
import java.util.regex.*;

/** Strict label mapping. Never infer a speed or sign type from a bare class ID. */
final class SignCatalog {
    enum Kind { SPEED, END_SPEED, STOP, GIVE_WAY, NO_ENTRY, NO_VEHICLES, PRIORITY, END_PRIORITY, ROUNDABOUT, ROADWORKS, CROSSING, MOTORWAY, END_MOTORWAY, TOWN, END_TOWN, PARKING, NO_PARKING, NO_STOPPING, NO_OVERTAKING, STRAIGHT, LEFT, RIGHT, WARN, TEXT }
    final Kind kind; final int speed; final String label,key;
    private SignCatalog(Kind k,int s,String l,String key){kind=k;speed=s;label=l;this.key=key;}
    private static final Pattern SPEED=Pattern.compile("^(?:forb_speed_over|speed_limit|maximum_speed|max_speed)_(\\d{1,3})(?:_km_?h)?$");
    private static final Pattern END_SPEED=Pattern.compile("^(?:end_speed_limit|forb_end_speed_over|end_of_speed_limit)_(\\d{1,3})(?:_km_?h)?$");
    static SignCatalog of(String raw){
        String n=raw==null?"":raw.trim().toLowerCase(Locale.ROOT).replaceAll("[\\s-]+","_");
        Matcher match=SPEED.matcher(n);if(match.matches()){int v=Integer.parseInt(match.group(1));if(v>=5&&v<=130)return new SignCatalog(Kind.SPEED,v,v+" km/h","speed_"+v);}
        match=END_SPEED.matcher(n);if(match.matches()){int v=Integer.parseInt(match.group(1));if(v>=5&&v<=130)return new SignCatalog(Kind.END_SPEED,v,"Koniec "+v,"end_speed_"+v);}
        switch(n){
            case "stop":case "prio_stop":return item(Kind.STOP,"STOP");
            case "prio_give_way":case "give_way":case "yield":return item(Kind.GIVE_WAY,"Daj prednosť");
            case "forb_no_entry":case "no_entry":case "forb_entry":return item(Kind.NO_ENTRY,"Zákaz vjazdu");
            case "forb_no_vehicles":case "no_vehicles":return item(Kind.NO_VEHICLES,"Zákaz vjazdu vozidiel");
            case "prio_priority_road":case "priority_road":case "prio_main_road":return item(Kind.PRIORITY,"Hlavná cesta");
            case "prio_end_priority_road":case "end_priority_road":return item(Kind.END_PRIORITY,"Koniec hlavnej cesty");
            case "mand_roundabout":case "roundabout":return item(Kind.ROUNDABOUT,"Kruhový objazd");
            case "warn_roadworks":case "warn_road_work":case "roadworks":case "road_work":return item(Kind.ROADWORKS,"Práce na ceste");
            case "info_pedestrian_crossing":case "pedestrian_crossing":return item(Kind.CROSSING,"Priechod chodcov");
            case "info_motorway":case "motorway":return item(Kind.MOTORWAY,"Diaľnica");
            case "info_end_motorway":case "end_motorway":return item(Kind.END_MOTORWAY,"Koniec diaľnice");
            case "info_town":case "town":case "info_built_up_area":return item(Kind.TOWN,"Obec");
            case "info_end_town":case "end_town":case "info_end_built_up_area":return item(Kind.END_TOWN,"Koniec obce");
            case "info_parking":case "parking":return item(Kind.PARKING,"Parkovisko");
            case "forb_no_parking":case "no_parking":return item(Kind.NO_PARKING,"Zákaz státia");
            case "forb_no_stopping":case "no_stopping":return item(Kind.NO_STOPPING,"Zákaz zastavenia");
            case "forb_no_overtaking":case "no_overtaking":return item(Kind.NO_OVERTAKING,"Zákaz predbiehania");
            case "mand_straight":case "mand_straight_ahead":case "straight_ahead":return item(Kind.STRAIGHT,"Priamo");
            case "mand_turn_left":case "turn_left":return item(Kind.LEFT,"Vľavo");
            case "mand_turn_right":case "turn_right":return item(Kind.RIGHT,"Vpravo");
            case "warn_danger":case "warn_other_danger":case "other_danger":return item(Kind.WARN,"Iné nebezpečenstvo");
            default:return new SignCatalog(Kind.TEXT,0,raw==null?"Neznáma značka":raw,"raw:"+n);
        }
    }
    private static SignCatalog item(Kind k,String label){return new SignCatalog(k,0,label,k.name());}
}
