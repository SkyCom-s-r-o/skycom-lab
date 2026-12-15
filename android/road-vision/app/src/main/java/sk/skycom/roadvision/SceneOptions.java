package sk.skycom.roadvision;
/** Immutable per-inference options; exclusion zones are normalized image coordinates. */
final class SceneOptions {
    final float pedestrian,bike;final boolean strict,ignoreLeft,ignoreRight,ignoreBottom,scene;
    SceneOptions(float pedestrian,float bike,boolean strict,boolean left,boolean right,boolean bottom,boolean scene){
        this.pedestrian=pedestrian;this.bike=bike;this.strict=strict;ignoreLeft=left;ignoreRight=right;ignoreBottom=bottom;this.scene=scene;
    }
    boolean excluded(float x,float y){return (ignoreLeft&&x<.25f&&y>.56f)||(ignoreRight&&x>.75f&&y>.56f)||(ignoreBottom&&y>.83f);}
    float threshold(String name,float general){return name.equals("Chodec")?pedestrian:name.equals("Motocykel")||name.equals("Bicykel")?bike:general;}
    boolean plausiblePerson(float w,float h){return !strict||h>=12&&w/h>=.16f&&w/h<=1.05f;}
}
