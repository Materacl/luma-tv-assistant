package io.github.materacl.luma;

import java.util.Arrays;
import java.util.Map;

/** Relative similarity and absolute confidence both matter. This is not an authentication check. */
final class VoiceMatch {
    static final int SIZE=128,SAMPLES=3;
    static boolean normalize(double[] v){
        double n=0;
        for(double x:v)n+=x*x;
        if(!Double.isFinite(n)||n<1e-10)return false;
        n=Math.sqrt(n);
        for(int i=0;i<v.length;i++)v[i]/=n;
        return true;
    }
    private static double dot(double[] a,double[] b){
        double x=0;
        for(int i=0;i<a.length;i++)x+=a[i]*b[i];
        return x;
    }
    static double[] enroll(double[][] samples){
        if(samples.length!=SAMPLES)return null;
        double[] mean=new double[SIZE];
        for(int i=0;i<samples.length;i++){
            double[] v=samples[i];
            if(v==null||v.length!=SIZE||!normalize(v))return null;
            for(int j=0;j<i;j++)if(dot(v,samples[j])<.38)return null;
            for(int k=0;k<v.length;k++)mean[k]+=v[k];
        }
        return normalize(mean)?mean:null;
    }
    static String pick(double[] query,Map<String,double[]> enrolled){
        return pick(query,enrolled,false);
    }
    static String pick(double[] query,Map<String,double[]> enrolled,boolean brief){
        if(query==null||query.length!=SIZE||!normalize(query))return "";
        String name="";
        double best=-1,second=-1;
        for(Map.Entry<String,double[]> entry:enrolled.entrySet()){
            double[] vector=entry.getValue();
            if(vector.length!=SIZE||!normalize(vector))return "";
            double score=dot(query,vector);
            if(score>best){second=best;best=score;name=entry.getKey();}
            else if(score>second)second=score;
        }
        return best>=(brief?.70:.62)&&best-second>=(brief?.16:.12)?name:"";
    }
    /** Bounded 16 kHz PCM for the current handheld session, indexed by Live's transmitted audio time. */
    static final class Audio {
        private static final int MS=RemotePcm.HZ*2/1000;
        private final byte[] ring=new byte[MS*16000];
        private long cursor,start=-1,end=-1,previousEnd=-1;
        private boolean closed;
        synchronized void add(byte[] data){
            if(closed||data.length>ring.length)return;
            int pos=(int)(cursor%ring.length),n=Math.min(data.length,ring.length-pos);
            System.arraycopy(data,0,ring,pos,n);
            System.arraycopy(data,n,ring,0,data.length-n);
            cursor+=data.length;
        }
        synchronized void transcript(boolean fresh,long from,long until){
            if(fresh){previousEnd=Math.max(previousEnd,end);start=-1;end=-1;}
            if(from<0||until<from||until>cursor/MS+1000)return;
            if(until<=previousEnd)return;
            from=Math.max(previousEnd,from);
            if(start<0)start=from;
            end=Math.max(end,until);
        }
        synchronized byte[] utterance(){
            if(closed||start<0||end-start<600)return null;
            // Timestamps mark recognized words, often several syllables after
            // speech began. Include the onset, without reusing a previous turn.
            long lead=start<=1300&&previousEnd<0?start:180;
            long a=Math.max(Math.max(0,previousEnd),start-lead)*MS,b=Math.min(cursor,(end+200)*MS);
            a=Math.max(a,cursor-ring.length);
            if(b-a<950*MS)return null;
            a=Math.max(a,b-10500*MS);
            byte[] out=new byte[(int)(b-a)];
            int pos=(int)(a%ring.length),n=Math.min(out.length,ring.length-pos);
            System.arraycopy(ring,pos,out,0,n);
            System.arraycopy(ring,0,out,n,out.length-n);
            return out;
        }
        synchronized void close(){closed=true;Arrays.fill(ring,(byte)0);start=end=-1;}
    }
}
