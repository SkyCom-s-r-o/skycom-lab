package sk.skycom.roadvision;

/** Converts ARGB pixels to planar float tensors without per-element direct buffer access. */
final class PixelTensor {
    enum Layout { BGR_255, RGB_01, RGB_IMAGENET }
    private static final float[] UNIT=new float[256], RED=new float[256], GREEN=new float[256], BLUE=new float[256];
    static {
        for(int i=0;i<256;i++){
            float v=i/255f;
            UNIT[i]=v;
            RED[i]=(v-.485f)/.229f;
            GREEN[i]=(v-.456f)/.224f;
            BLUE[i]=(v-.406f)/.225f;
        }
    }
    private PixelTensor(){}
    static void pack(int[] argb,float[] out,Layout layout){
        int n=argb.length;
        if(out.length!=3*n)throw new IllegalArgumentException("Invalid tensor size");
        if(layout==Layout.BGR_255){
            for(int i=0;i<n;i++){
                int p=argb[i];
                out[i]=p&255;
                out[n+i]=(p>>>8)&255;
                out[2*n+i]=(p>>>16)&255;
            }
        }else{
            float[] rt=layout==Layout.RGB_IMAGENET?RED:UNIT;
            float[] gt=layout==Layout.RGB_IMAGENET?GREEN:UNIT;
            float[] bt=layout==Layout.RGB_IMAGENET?BLUE:UNIT;
            for(int i=0;i<n;i++){
                int p=argb[i];
                out[i]=rt[(p>>>16)&255];
                out[n+i]=gt[(p>>>8)&255];
                out[2*n+i]=bt[p&255];
            }
        }
    }
}
