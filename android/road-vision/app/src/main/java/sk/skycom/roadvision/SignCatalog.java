package sk.skycom.roadvision;

import java.util.Locale;
import java.util.regex.*;

/** Strict label mapping. Never infer a speed or sign type from a bare class ID. */
final class SignCatalog {
    enum Kind { SPEED, END_SPEED, STOP, GIVE_WAY, NO_ENTRY, NO_VEHICLES, PRIORITY, END_PRIORITY, ROUNDABOUT, ROADWORKS, CROSSING, MOTORWAY, END_MOTORWAY, TOWN, END_TOWN, PARKING, NO_PARKING, NO_STOPPING, NO_OVERTAKING, STRAIGHT, LEFT, RIGHT, WARN, NO_TRUCK_OVERTAKING, NO_TRUCKS, NO_LEFT, NO_RIGHT, NO_U_TURN, BUS_STOP, ONE_WAY, TAXI, CHILDREN, WARN_CROSSING, CYCLISTS, CURVE_LEFT, CURVE_RIGHT, SHARP_LEFT, SHARP_RIGHT, DOMESTIC_ANIMALS, WILD_ANIMALS, ROUGH_ROAD, WARN_ROUNDABOUT, SLIPPERY, HUMP, WARN_SIGNAL, TRAM, TWO_WAY, BIKE_LANE, LEFT_RIGHT, STRAIGHT_LEFT, STRAIGHT_RIGHT, PASS_LEFT, PASS_RIGHT, PASS_EITHER, WEIGHT_35, WEIGHT_75, TEXT }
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
            case "warn_construction":case "warn_roadworks":case "warn_road_work":case "roadworks":case "road_work":return item(Kind.ROADWORKS,"Práce na ceste");
            case "info_crosswalk":case "info_pedestrian_crossing":case "pedestrian_crossing":return item(Kind.CROSSING,"Priechod chodcov");
            case "info_highway":case "info_motorway":case "motorway":return item(Kind.MOTORWAY,"Diaľnica");
            case "info_end_motorway":case "end_motorway":return item(Kind.END_MOTORWAY,"Koniec diaľnice");
            case "info_town":case "town":case "info_built_up_area":return item(Kind.TOWN,"Obec");
            case "info_end_town":case "end_town":case "info_end_built_up_area":return item(Kind.END_TOWN,"Koniec obce");
            case "info_parking":case "parking":return item(Kind.PARKING,"Parkovisko");
            case "forb_no_parking":case "no_parking":return item(Kind.NO_PARKING,"Zákaz státia");
            case "forb_no_stopping":case "no_stopping":return item(Kind.NO_STOPPING,"Zákaz zastavenia");
            case "forb_overtake_car":case "forb_no_overtaking":case "no_overtaking":return item(Kind.NO_OVERTAKING,"Zákaz predbiehania");
            case "mand_go_straight":case "mand_straight":case "mand_straight_ahead":case "straight_ahead":return item(Kind.STRAIGHT,"Priamo");
            case "mand_go_left":case "mand_turn_left":case "turn_left":return item(Kind.LEFT,"Vľavo");
            case "mand_go_right":case "mand_turn_right":case "turn_right":return item(Kind.RIGHT,"Vpravo");
            case "warn_other_dangers":case "warn_danger":case "warn_other_danger":case "other_danger":return item(Kind.WARN,"Iné nebezpečenstvo");
            case "forb_overtake_trucks":return item(Kind.NO_TRUCK_OVERTAKING,"Zákaz predbiehania nákladných vozidiel");
            case "forb_trucks":return item(Kind.NO_TRUCKS,"Zákaz vjazdu nákladných vozidiel");
            case "forb_turn_left":return item(Kind.NO_LEFT,"Zákaz odbočenia vľavo");
            case "forb_turn_right":return item(Kind.NO_RIGHT,"Zákaz odbočenia vpravo");
            case "forb_u_turn":return item(Kind.NO_U_TURN,"Zákaz otáčania");
            case "info_bus_station":return item(Kind.BUS_STOP,"Autobusová zastávka");
            case "info_one_way":return item(Kind.ONE_WAY,"Jednosmerná cesta");
            case "info_taxi_parking":return item(Kind.TAXI,"Stanovište taxi");
            case "warn_children":return item(Kind.CHILDREN,"Deti");
            case "warn_crosswalk":return item(Kind.WARN_CROSSING,"Pozor, priechod chodcov");
            case "warn_cyclists":return item(Kind.CYCLISTS,"Cyklisti");
            case "warn_left_curve":return item(Kind.CURVE_LEFT,"Zákruta vľavo");
            case "warn_right_curve":return item(Kind.CURVE_RIGHT,"Zákruta vpravo");
            case "warn_sharp_left_curve":return item(Kind.SHARP_LEFT,"Ostrá zákruta vľavo");
            case "warn_sharp_right_curve":return item(Kind.SHARP_RIGHT,"Ostrá zákruta vpravo");
            case "warn_domestic_animals":return item(Kind.DOMESTIC_ANIMALS,"Domáce zvieratá");
            case "warn_wild_animals":return item(Kind.WILD_ANIMALS,"Divá zver");
            case "warn_poor_road_surface":return item(Kind.ROUGH_ROAD,"Nerovnosť vozovky");
            case "warn_roundabout":return item(Kind.WARN_ROUNDABOUT,"Pozor, kruhový objazd");
            case "warn_slippery_road":return item(Kind.SLIPPERY,"Klzká vozovka");
            case "warn_hump":return item(Kind.HUMP,"Spomaľovací prah");
            case "warn_traffic_light":return item(Kind.WARN_SIGNAL,"Pozor, svetelná signalizácia");
            case "warn_tram":return item(Kind.TRAM,"Električka");
            case "warn_two_way_traffic":return item(Kind.TWO_WAY,"Obojsmerná premávka");
            case "mand_bike_lane":return item(Kind.BIKE_LANE,"Cestička pre cyklistov");
            case "mand_go_left_right":return item(Kind.LEFT_RIGHT,"Prikázaný smer vľavo alebo vpravo");
            case "mand_go_straight_left":return item(Kind.STRAIGHT_LEFT,"Prikázaný smer priamo alebo vľavo");
            case "mand_go_straight_right":return item(Kind.STRAIGHT_RIGHT,"Prikázaný smer priamo alebo vpravo");
            case "mand_pass_left":return item(Kind.PASS_LEFT,"Obchádzanie vľavo");
            case "mand_pass_right":return item(Kind.PASS_RIGHT,"Obchádzanie vpravo");
            case "mand_pass_left_right":return item(Kind.PASS_EITHER,"Obchádzanie z oboch strán");
            case "forb_weight_over_3.5t":return item(Kind.WEIGHT_35,"Najväčšia hmotnosť 3,5 t");
            case "forb_weight_over_7.5t":return item(Kind.WEIGHT_75,"Najväčšia hmotnosť 7,5 t");
            default:return new SignCatalog(Kind.TEXT,0,raw==null?"Neznáma značka":raw,"raw:"+n);
        }
    }
    private static SignCatalog item(Kind k,String label){return new SignCatalog(k,0,label,k.name());}
}
