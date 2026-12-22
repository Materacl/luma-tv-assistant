package io.github.materacl.luma;

/** Audio timestamps are relative to the session. Deadline uses a monotonic wall clock. */
final class Conversation {
    static final int IDLE_MS=15000;
    private long active, possibleSpeech=-10000, lastEnd=-1, answerAt=-1, firstOutputWall;
    private int voiced;
    private double floor=100;
    private boolean answering,heard;
    boolean fresh,interrupt;
    Conversation(long now){active=now;}
    synchronized void touch(long now){active=now;}
    synchronized void mic(double rms,long now){
        if(rms>Math.max(235,floor*2.9)){
            if(++voiced>=2)possibleSpeech=now;
        }else{
            voiced=0;
            floor=Math.min(750,.965*floor+.035*rms);
        }
    }
    synchronized long remaining(long now){
        // Brief grace for speech starting right at the boundary, never extend indefinitely on room noise.
        long deadline=active+IDLE_MS;
        if(possibleSpeech>=deadline-1500 && possibleSpeech<=deadline+2000)
            deadline=Math.max(deadline,Math.min(deadline+2000, possibleSpeech+1400));
        return Math.max(0,deadline-now);
    }
    synchronized void input(String delta,long start,long end,long now){
        input(delta,start,end,now,false);
    }
    synchronized void input(String delta,long start,long end,long now,boolean identifying){
        boolean words=delta.codePoints().anyMatch(Character::isLetterOrDigit);
        long gap=lastEnd<0||start<0?0:start-lastEnd;
        // Partial captions from the speaker's last word may lag behind Luma's first syllable.
        interrupt=answering && words && (gap>750 || (now-firstOutputWall>=500 &&
                (start<0||answerAt<0||start>=answerAt+120)));
        // Live may say "one moment" in the middle of a question while the TV is
        // identifying the speaker. Duck the reply but retain contiguous words.
        boolean continuation=identifying&&lastEnd>=0&&start>=0&&gap>=-200&&gap<=1000;
        fresh=!heard||interrupt&&!continuation||words&&gap>(identifying?1000:1500);
        if(fresh||interrupt)answering=false;
        heard=true;lastEnd=end;
        if(words)touch(now);
    }
    synchronized void output(long start,long now){
        if(!answering){answerAt=start;firstOutputWall=now;}
        answering=true;touch(now);
    }
}
