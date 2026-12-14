package sk.skycom.roadvision;

/** Experimental color evidence from a real YOLOX traffic-light crop, not a trained network.
 * Ambiguous, dark, small, or conflicting crops are UNKNOWN. No lane relevance or driving advice. */
final class TrafficLightClassifier {
    enum State {
        UNKNOWN("neistý",0xffa3b4c8), RED("červená",0xffff5252),
        AMBER("oranžová",0xffffb74d), GREEN("zelená",0xff45e28a);
        final String label; final int color;
        State(String label,int color){this.label=label;this.color=color;}
    }
    private TrafficLightClassifier(){}
    static State classify(int[] pixels,int w,int h){
        if(w<6||h<6||Math.max(w,h)<9||pixels.length!=(long)w*h)return State.UNKNOWN;
        int left=Math.max(1,w/8),right=Math.min(w-1,w-w/8);
        int top=Math.max(1,h/16),bottom=Math.min(h-1,h-h/16);
        int[] votes=new int[4];
        for(int y=top;y<bottom;y++)for(int x=left;x<right;x++){
            int i=y*w+x,c=color(pixels[i]);if(c==0)continue;
            if(color(pixels[i-1])==c||color(pixels[i+1])==c||
                color(pixels[i-w])==c||color(pixels[i+w])==c)votes[c]++;
        }
        int best=1,second=0;
        for(int c=2;c<=3;c++){if(votes[c]>votes[best]){second=Math.max(second,votes[best]);best=c;}else second=Math.max(second,votes[c]);}
        int area=(right-left)*(bottom-top);
        if(votes[best]<Math.max(3,(int)Math.ceil(area*.008))||second>=votes[best]*.35f)return State.UNKNOWN;
        return State.values()[best];
    }
    private static int color(int p){
        int r=(p>>>16)&255,g=(p>>>8)&255,b=p&255,max=Math.max(r,Math.max(g,b)),min=Math.min(r,Math.min(g,b));
        if(max<145||(max-min)*100<max*40)return 0;
        if(r>=155&&r>g*1.55f&&r>b*1.55f)return 1;
        if(r>=155&&g>=r*.40f&&g<=r*1.08f&&b<g*.60f)return 2;
        if(g>=145&&g>r*1.15f&&g>b*1.12f)return 3;
        return 0;
    }
    /** A contradictory color is withheld until independently observed twice.
     * Unknown evidence never displays the previous color. */
    static final class Stability {
        private State last=State.UNKNOWN,pending=State.UNKNOWN;
        State observe(State observed){
            if(observed==State.UNKNOWN){last=State.UNKNOWN;pending=State.UNKNOWN;return State.UNKNOWN;}
            if(last==State.UNKNOWN||last==observed){last=observed;pending=State.UNKNOWN;return observed;}
            if(pending==observed){last=observed;pending=State.UNKNOWN;return observed;}
            pending=observed;return State.UNKNOWN;
        }
    }
}
