package io.github.materacl.luma;

/** Compare coarse luminance, allowing a moving thumbnail on an otherwise unchanged screen. */
final class FrameCheck {
    private final int[] levels;
    final boolean blank;
    FrameCheck(int[] rgb){
        levels=new int[rgb.length];
        int lit=0;
        for(int i=0;i<rgb.length;i++){
            int c=rgb[i],r=c>>16&255,g=c>>8&255,b=c&255;
            levels[i]=(r+2*g+b)/4;
            if(levels[i]>47)lit++;
        }
        blank=lit<Math.max(3,rgb.length/500);
    }
    boolean matches(FrameCheck next){
        return similar(next,170);
    }
    boolean still(FrameCheck next){return similar(next,4);}
    // The avatar is in the left rail. Ignore autoplay previews to its right.
    boolean railStill(FrameCheck next){
        if(next==null||blank||next.blank||levels.length!=96*54||next.levels.length!=levels.length)return false;
        int changed=0;
        for(int i=0;i<levels.length;i++)if(i%96<24&&Math.abs(levels[i]-next.levels[i])>36&&++changed>=7)return false;
        return true;
    }
    private boolean similar(FrameCheck next,int perThousand){
        if(next==null||blank||next.blank||next.levels.length!=levels.length)return false;
        int changed=0;
        for(int i=0;i<levels.length;i++)if(Math.abs(levels[i]-next.levels[i])>36)changed++;
        return (long)changed*1000<levels.length*perThousand;
    }
}
