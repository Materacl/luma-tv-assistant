package io.github.materacl.luma;

public final class PaletteTest {
    private static double channel(int value) {
        double s=(value & 255)/255.0;
        return s<=0.04045?s/12.92:Math.pow((s+0.055)/1.055,2.4);
    }
    private static double luminance(int color) {
        assert color>>>24==255;
        return .2126*channel(color>>16)+.7152*channel(color>>8)+.0722*channel(color);
    }
    private static void contrast(int a,int b,double minimum) {
        double x=luminance(a)+.05,y=luminance(b)+.05;
        assert Math.max(x,y)/Math.min(x,y)>=minimum:Integer.toHexString(a)+" on "+Integer.toHexString(b);
    }
    public static void main(String[] args) {
        assert !Palette.DARK.light && Palette.LIGHT.light;
        for(Palette p:new Palette[]{Palette.DARK,Palette.LIGHT}){
            for(int color:new int[]{p.ink,p.muted,p.accent,p.danger})contrast(color,p.surface,4.5);
            contrast(p.ink,p.field,4.5);
            contrast(p.muted,p.field,4.5);
            contrast(p.accent,p.field,3);
            contrast(p.focus,p.surface,3);
            contrast(p.focusedText,p.focus,4.5);
            contrast(p.focusedValue,p.focus,4.5);
        }
        System.out.println("Light and dark panel contrast OK");
    }
}
