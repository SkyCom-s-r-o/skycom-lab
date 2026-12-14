package sk.skycom.roadvision;
import org.junit.Test;
import static org.junit.Assert.*;
public class StreetSignCoverageTest {
    @Test public void allPublishedClassesHavePictograms(){
        String[] names={"prio_give_way","prio_stop","prio_priority_road","forb_speed_over_5","forb_speed_over_10","forb_speed_over_20","forb_speed_over_30","forb_speed_over_40","forb_speed_over_50","forb_speed_over_60","forb_speed_over_70","forb_speed_over_80","forb_speed_over_90","forb_speed_over_100","forb_speed_over_110","forb_speed_over_120","forb_speed_over_130","forb_no_entry","forb_no_parking","forb_no_stopping","info_crosswalk","info_highway","warn_construction","forb_overtake_car","mand_go_straight","mand_go_left","mand_go_right","warn_other_dangers","forb_overtake_trucks","forb_trucks","forb_turn_left","forb_turn_right","forb_u_turn","info_bus_station","info_one_way","info_taxi_parking","warn_children","warn_crosswalk","warn_cyclists","warn_left_curve","warn_right_curve","warn_sharp_left_curve","warn_sharp_right_curve","warn_domestic_animals","warn_wild_animals","warn_poor_road_surface","warn_roundabout","warn_slippery_road","warn_hump","warn_traffic_light","warn_tram","warn_two_way_traffic","mand_bike_lane","mand_go_left_right","mand_go_straight_left","mand_go_straight_right","mand_pass_left","mand_pass_right","mand_pass_left_right","forb_weight_over_3.5t","forb_weight_over_7.5t","info_parking","mand_roundabout"};
        assertEquals(63,names.length);
        for(String name:names)assertNotEquals(name,SignCatalog.Kind.TEXT,SignCatalog.of(name).kind);
    }
    @Test public void directionAliasesAreNotInterchangeable(){
        assertEquals(SignCatalog.Kind.PASS_RIGHT,SignCatalog.of("mand_pass_right").kind);
        assertEquals(SignCatalog.Kind.PASS_LEFT,SignCatalog.of("mand_pass_left").kind);
        assertEquals(SignCatalog.Kind.PASS_EITHER,SignCatalog.of("mand_pass_left_right").kind);
        assertEquals(SignCatalog.Kind.CROSSING,SignCatalog.of("info_crosswalk").kind);
        assertEquals(SignCatalog.Kind.TEXT,SignCatalog.of("arbitrary_unknown").kind);
    }
}
