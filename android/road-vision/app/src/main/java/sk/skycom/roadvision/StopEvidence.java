package sk.skycom.roadvision;

/** Conservative STOP color sanity check; not a sign classifier or shape proof. */
final class StopEvidence {
    private StopEvidence(){}
    static boolean supportsStop(int[] argb,int w,int h){
        if(w<10||h<10||w>512||h>512||argb.length!=(long)w*h)return false;
        int center=0,centerRed=0,inner=0,innerRed=0;
        for(int y=0;y<h;y++)for(int x=0;x<w;x++){
            float u=(x+.5f)/w,v=(y+.5f)/h,dx=u-.5f,dy=v-.5f;
            int p=argb[y*w+x],r=(p>>>16)&255,g=(p>>>8)&255,b=p&255;
            boolean red=r>=65&&r>=g*1.30f+8&&r>=b*1.25f+8;
            if(u>=.25f&&u<.75f&&v>=.25f&&v<.75f){center++;if(red)centerRed++;}
            if(dx*dx+dy*dy<.18f){inner++;if(red)innerRed++;}
        }
        // STOP normally has a red field with white letters; speed signs have a red rim
        // and a mostly white center. Ambiguous or tiny crops are not promoted to STOP.
        return center>0&&inner>0&&centerRed>=center*.35f&&innerRed>=inner*.40f;
    }
}
