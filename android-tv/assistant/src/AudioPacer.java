package io.github.materacl.luma;

/** One clock at the network boundary for both the RCU and desktop. */
final class AudioPacer {
    static final int BYTES_PER_MS=24000*2/1000;
    private long due=-1;
    private int quietBytes;

    long waitMs(long now){
        return Math.max(0,(due-now*BYTES_PER_MS+BYTES_PER_MS-1)/BYTES_PER_MS);
    }
    void sent(int bytes,long now){
        // Absorb scheduler jitter, but never bank time across a stall to send a burst.
        long clock=now*BYTES_PER_MS;
        due=(due<0 ? clock : Math.max(due,clock-5*BYTES_PER_MS))+bytes;
    }
    boolean skipQuiet(int bytes,boolean quiet,int queued){
        if(!quiet){quietBytes=0;return false;}
        // Shorten only sustained near-silence when catching up. Keep word boundaries
        // and a few frames of lookahead, and stream all real-time silence as usual.
        if(quietBytes>=400*BYTES_PER_MS && queued>=4)return true;
        quietBytes=Math.min(400*BYTES_PER_MS,quietBytes+bytes);
        return false;
    }
}
