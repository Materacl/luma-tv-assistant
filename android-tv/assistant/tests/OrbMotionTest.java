package io.github.materacl.luma;

import java.util.Arrays;

public final class OrbMotionTest {
    private static float after(int dt){
        OrbMotion motion=new OrbMotion();
        motion.advance(0,0);
        for(int t=dt;t<=240;t+=dt)motion.advance(t,.8f);
        return motion.advance(240,.8f);
    }

    public static void main(String[] args){
        assert OrbMotion.phase(0)==0 && OrbMotion.phase(3000)==.5f;
        assert OrbMotion.phase(6000)==0 && OrbMotion.phase(6099)==OrbMotion.phase(99);
        assert Math.abs(after(16)-after(40))<.00001f;
        OrbMotion motion=new OrbMotion();
        assert motion.advance(0,0)==0;
        motion.playback(.9f,8);
        float start=motion.advance(24,0), peak=motion.advance(90,0);
        assert start>0 && start<peak && peak<.9f;
        float tail=motion.advance(150,0);
        assert tail>0 && tail<peak;
        assert motion.advance(2000,0)<.01f;
        motion.playback(1,2020);
        assert motion.advance(2050,.1f)>.1f;
        motion.interrupt();
        assert motion.advance(2060,0)==0;
        assert motion.advance(2090,.8f)>0;
        assert motion.advance(6000,2)<=1;

        int[] pixels=OrbMotion.texture();
        assert pixels.length==256*256;
        assert Arrays.equals(pixels,OrbMotion.texture());
        int min=255,max=0;
        for(int p:pixels){
            int alpha=p>>>24;
            min=Math.min(min,alpha);
            max=Math.max(max,alpha);
            assert (p&0xffffff)==0;
        }
        assert min<100 && max>155;
        System.out.println("Orb loop, frame timing, microphone, reply decay and interruption OK");
    }
}
