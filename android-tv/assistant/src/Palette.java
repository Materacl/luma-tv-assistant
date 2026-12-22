package io.github.materacl.luma;

/** Paired colors for conversation, settings, consent and profile surfaces. */
final class Palette {
    static final Palette DARK=new Palette(false), LIGHT=new Palette(true);
    final boolean light;
    final int surface,ink,muted,accent,stroke,field,danger,focus,focusedText,focusedValue;

    private Palette(boolean light){
        this.light=light;
        surface=light?0xfff8faff:0xff000000;
        ink=light?0xff111e36:0xfff9faff;
        muted=light?0xff465779:0xffbbc3d2;
        accent=light?0xff214ba5:0xffaacaff;
        stroke=light?0x30102752:0x38ffffff;
        field=light?0xffe6ecfa:0xff191d25;
        danger=light?0xffa52335:0xffffa7a5;
        focus=light?0xff204cb4:0xffdce9ff;
        focusedText=light?0xffffffff:0xff0a1934;
        focusedValue=light?0xffeaf1ff:0xff30476b;
    }
}
