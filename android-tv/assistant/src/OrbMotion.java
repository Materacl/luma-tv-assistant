package io.github.materacl.luma;

/** Time-based motion shared by the conversation and the settings orb. */
final class OrbMotion {
    static final int SIZE=256;
    private static final long PERIOD=6000;
    private long previous=-1, lastReply=-1;
    private float envelope, reply;

    static float phase(long elapsedMillis){
        return (elapsedMillis%PERIOD)/(float)PERIOD;
    }

    // Only the level reaches the UI. Let it decay even when the stream stops.
    void playback(float level,long now){
        reply=level;
        lastReply=now;
    }
    void interrupt(){
        lastReply=-1;
        reply=envelope=0;
    }
    float advance(long now,float mic){
        long dt=previous<0?16:Math.max(0,now-previous);
        previous=now;
        if(lastReply>=0 && now-lastReply>115)reply=0;
        float target=Math.min(1,Math.max(0,Math.max(mic,reply)));
        // A quick attack catches syllables. A softer release bridges the gaps.
        float tau=target>envelope?85:290;
        envelope+=(target-envelope)*(float)(1-Math.exp(-dt/tau));
        return envelope;
    }

    // Bake a periodic field once. The shader needs two texture samples per pixel.
    static int[] texture(){
        float[] field=new float[SIZE*SIZE];
        int seed=41;
        float weight=.55f;
        for(int cells=4;cells<=128;cells*=2,weight*=.56f){
            float[] grid=new float[cells*cells];
            for(int i=0;i<grid.length;i++){
                seed=seed*1664525+1013904223;
                grid[i]=(float)((seed & 0xffffffffL)/4294967296.0-.5);
            }
            for(int j=0;j<SIZE;j++){
                float y=j*cells/(float)SIZE;
                int b=(int)y, row=b*cells, next=(b+1)%cells*cells;
                float fy=ease(y-b);
                for(int i=0;i<SIZE;i++){
                    float x=i*cells/(float)SIZE;
                    int a=(int)x, right=(a+1)%cells;
                    float fx=ease(x-a);
                    float top=mix(grid[row+a],grid[row+right],fx);
                    float bottom=mix(grid[next+a],grid[next+right],fx);
                    field[j*SIZE+i]+=weight*mix(top,bottom,fy);
                }
            }
        }
        // Store noise in alpha so color management cannot change its values.
        int[] pixels=new int[field.length];
        for(int i=0;i<pixels.length;i++){
            int alpha=Math.round(255*(field[i]+.5f));
            pixels[i]=Math.max(0,Math.min(255,alpha))<<24;
        }
        return pixels;
    }
    private static float mix(float a,float b,float t){return a+(b-a)*t;}
    private static float ease(float t){return t*t*(3-2*t);}
}
