package sk.skycom.roadvision;

/** Strict numeric OCR gate: no digit substitution, substring extraction or guessed limits. */
final class SpeedSignRules {
    private SpeedSignRules(){}
    static boolean speedKind(SignCatalog.Kind k){return k==SignCatalog.Kind.SPEED||k==SignCatalog.Kind.END_SPEED;}
    static int read(String text,float confidence){
        if(text==null||!Float.isFinite(confidence)||confidence<.85f)return -1;
        String s=text.trim();
        if(!s.matches("[0-9]{1,3}"))return -1;
        int n=Integer.parseInt(s);
        if(!s.equals(Integer.toString(n)))return -1;
        return n>=5&&n<=130&&n%5==0?n:-1;
    }
    static String verifiedLabel(SignCatalog sign,int read,boolean temporal){
        if(!speedKind(sign.kind)||read<5||read>130||read%5!=0)return null;
        // A disagreement may correct the class only in a stream, where the tracker
        // still requires three consecutive strong observations of the corrected label.
        if(read!=sign.speed&&!temporal)return null;
        return (sign.kind==SignCatalog.Kind.END_SPEED?"end_speed_limit_":"speed_limit_")+read;
    }
}
