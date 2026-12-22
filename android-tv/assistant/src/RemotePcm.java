package io.github.materacl.luma;

/** Remote audio uses mono PCM16LE at 16 kHz. Live expects the same duration at 24 kHz. */
final class RemotePcm {
    static final int HZ=16000, FRAME_BYTES=HZ*2/25; // 40 ms
    private int previous;
    private boolean started;

    private static int sample(byte[] in,int i){
        return (in[i]&255)|(in[i+1]<<8);
    }
    private static void put(byte[] out,int i,int value){
        out[i]=(byte)value;
        out[i+1]=(byte)(value>>8);
    }
    void convert(byte[] in,byte[] out){
        if(in.length==0 || in.length%4!=0 || out.length!=in.length*3/2)
            throw new IllegalArgumentException("Expected two input samples per three output samples");
        // Keep one sample across calls so interpolation also spans packet boundaries.
        if(!started){previous=sample(in,0);started=true;}
        for(int i=0,j=0;i<in.length;i+=4,j+=6){
            int a=sample(in,i),b=sample(in,i+2);
            put(out,j,previous);
            put(out,j+2,(previous+2*a)/3);
            put(out,j+4,(2*a+b)/3);
            previous=b;
        }
    }
}
