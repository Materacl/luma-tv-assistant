package io.github.materacl.luma;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;

public final class RemoteAudioTest {
    public static void main(String[] args) {
        int n=RemotePcm.FRAME_BYTES;
        assert n==1280;
        byte[] source=new byte[n*25],out=new byte[48000];
        ByteBuffer samples=ByteBuffer.wrap(source).order(ByteOrder.LITTLE_ENDIAN);
        for(int i=0;i<16000;i++)samples.putShort((short)(24000*Math.sin(i*2*Math.PI*440/16000)));
        new RemotePcm().convert(source,out);
        RemotePcm r=new RemotePcm();
        int crosses=0;
        for(int i=0;i<25;i++){
            byte[] frame=new byte[1920];
            r.convert(Arrays.copyOfRange(source,i*n,(i+1)*n),frame);
            assert Arrays.equals(frame,Arrays.copyOfRange(out,i*1920,(i+1)*1920));
        }
        ByteBuffer result=ByteBuffer.wrap(out).order(ByteOrder.LITTLE_ENDIAN);
        int previous=0;
        for(int i=0;i<24000;i++){
            int current=result.getShort();
            if(previous<=0&&current>0)crosses++;
            previous=current;
        }
        assert crosses==440;
        // Simulate 15 seconds of buffered speech delivered all at once, followed by a stall.
        AudioPacer clock=new AudioPacer();
        long now=1700;
        for(int i=0;i<375;i++){
            now+=clock.waitMs(now);
            assert now==1700+40*i;
            assert !clock.skipQuiet(1920,false,374-i);
            clock.sent(1920,now);
        }
        assert clock.waitMs(now)==40;
        now+=800;
        assert clock.waitMs(now)==0;
        clock.sent(1920,now);
        assert clock.waitMs(now)>=35;
        for(int i=0;i<10;i++)assert !clock.skipQuiet(1920,true,60);
        assert clock.skipQuiet(1920,true,50);
        assert !clock.skipQuiet(1920,true,1);
        assert !clock.skipQuiet(1920,false,50);
        assert !clock.skipQuiet(1920,true,50);
        System.out.println("Remote audio OK: 16 to 24 kHz, continuous 440 Hz, paced startup and stalls");
    }
}
