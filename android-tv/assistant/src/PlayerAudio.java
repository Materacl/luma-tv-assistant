package io.github.materacl.luma;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;

/** Bounded PCM16 mono. No files. */
final class PlayerAudio {
    static final int RATE=24000, PER_SEC=RATE*2;
    private final byte[] ring=new byte[PER_SEC*8];
    private int end,size;
    synchronized void clear(){Arrays.fill(ring,(byte)0);end=size=0;}
    synchronized void put(byte[] src,int n){
        if(n<0||n>src.length||n>ring.length||(n&1)!=0)throw new IllegalArgumentException();
        int a=Math.min(n,ring.length-end);
        System.arraycopy(src,0,ring,end,a);
        System.arraycopy(src,a,ring,0,n-a);
        end=(end+n)%ring.length;size=Math.min(ring.length,size+n);
    }
    synchronized byte[] copy(){
        byte[] out=new byte[size];
        int start=(end+ring.length-size)%ring.length;
        int n=Math.min(ring.length-start,size);
        System.arraycopy(ring,start,out,0,n);
        System.arraycopy(ring,0,out,n,size-n);
        return out;
    }
    static boolean audible(byte[] pcm){
        if(pcm==null||pcm.length<PER_SEC)return false;
        int active=0;
        for(int i=1;i<pcm.length;i+=2){
            int s=(pcm[i]<<8)|(pcm[i-1]&255);
            if(Math.abs(s)>64&&++active>RATE/20)return true;
        }
        return false;
    }
    static byte[] wav(byte[] pcm){
        return ByteBuffer.allocate(44+pcm.length).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(0x46464952).putInt(36+pcm.length).putInt(0x45564157).putInt(0x20746d66)
            .putInt(16).putShort((short)1).putShort((short)1).putInt(RATE).putInt(PER_SEC)
            .putShort((short)2).putShort((short)16).putInt(0x61746164).putInt(pcm.length).put(pcm).array();
    }
}
