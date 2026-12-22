package io.github.materacl.luma;

import static io.github.materacl.luma.Luma.tr;

import android.content.Context;
import android.graphics.*;
import android.os.SystemClock;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.view.*;
import android.view.animation.DecelerateInterpolator;
import android.widget.*;

final class Bubble extends LinearLayout {
    private final Palette colors=Luma.palette();
    private final TextView text;
    private final Orb orb;
    private String target="";
    private String question="";
    private boolean answering;
    private int shown;
    private final Runnable write = new Runnable() {
        public void run() {
            if (shown>=target.length()) return;
            int count=target.length()-shown;
            shown=target.offsetByCodePoints(shown,Math.min(count>72?4:count>28?2:1,target.codePointCount(shown,target.length())));
            render();
            if (shown<target.length()) postDelayed(this,16);
        }
    };
    private int dp(int n){return Math.round(getResources().getDisplayMetrics().density*n);}
    Bubble(Context ctx) {
        super(ctx);
        setOrientation(HORIZONTAL); setGravity(Gravity.CENTER_VERTICAL|Gravity.START);
        setClipToPadding(false); setClipChildren(false);
        orb=new Orb(ctx);
        LayoutParams disc=new LayoutParams(dp(76),dp(76));
        disc.gravity=Gravity.BOTTOM;addView(orb,disc);
        text=new TextView(ctx);
        text.setTextColor(colors.ink); text.setTextSize(19);
        text.setPadding(dp(17),dp(11),dp(17),dp(12)); text.setMaxLines(6);
        text.setIncludeFontPadding(false); text.setLineSpacing(dp(2),1);
        text.setTextDirection(View.TEXT_DIRECTION_LTR);text.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
        text.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        text.setBackground(LumaSheet.surface(ctx,colors.surface,15));
        LayoutParams lp=new LayoutParams(-2,-2);lp.leftMargin=dp(12);
        text.setMaxWidth(dp(345));addView(text,lp);
        text.setVisibility(GONE);
        setAlpha(0f);setTranslationY(dp(10));setScaleX(.91f);setScaleY(.91f);setPivotX(dp(38));
        animate().alpha(1).translationY(0).scaleX(1).scaleY(1).setDuration(250)
            .setInterpolator(new DecelerateInterpolator(1.7f)).start();
    }
    void level(float power){orb.power=power;}
    void playback(float level){orb.motion.playback(level,SystemClock.uptimeMillis());}
    void listen(boolean preview){
        orb.motion.interrupt();
        removeCallbacks(write);text.animate().cancel();text.setVisibility(GONE);
        target="";question="";answering=false;shown=0;text.setText("");orb.demo=preview;
    }
    void say(String line){
        listen(false);append(line);
    }
    void hint(String line){
        removeCallbacks(write);shown=0;target="";answering=false;append(line);
    }
    private void render(){
        SpannableStringBuilder lines=new SpannableStringBuilder();
        if(!question.isEmpty()){
            lines.append(tr(R.string.you)).append(question);
            lines.setSpan(new ForegroundColorSpan(colors.accent),0,lines.length(),Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            if(shown>0)lines.append("\n");
        }
        lines.append(target.substring(0,shown));
        text.setText(lines);
    }
    void input(String delta,boolean fresh){
        if(fresh||question.isEmpty()){
            listen(false);text.setAlpha(1f);text.setTranslationX(0);text.setVisibility(VISIBLE);
        }
        question=(question+delta).stripLeading();
        if(question.length()>56) question="…"+question.substring(question.offsetByCodePoints(question.length(),
                -Math.min(47,question.codePointCount(0,question.length()))));
        render();
    }
    void output(String delta){
        if(!answering){
            removeCallbacks(write);shown=0;target="";answering=true;
        }
        append(delta);
    }
    void append(String delta) {
        target+=delta;
        if(text.getVisibility()!=VISIBLE && !target.isEmpty()){
            text.setVisibility(VISIBLE);text.setAlpha(0);text.setTranslationX(-dp(6));
            text.animate().alpha(1).translationX(0).setDuration(180).start();
        }
        // Keep the most recent lines readable on the TV.
        if (target.length()>(question.isEmpty()?98:74)) {
            int cut=target.indexOf(' ',target.length()-(question.isEmpty()?74:54));
            if(cut<0||cut>=target.length()-10) cut=target.offsetByCodePoints(0,Math.min(40,target.codePointCount(0,target.length())))-1;
            target=target.substring(cut+1);
            shown=Math.max(0,shown-cut-1);
        }
        removeCallbacks(write); post(write);
    }
    @Override protected void onDetachedFromWindow(){removeCallbacks(write);super.onDetachedFromWindow();}

    // The disc stays still. Voice moves the mist rather than the view bounds.
    private static final String SKY =
        "uniform float diameter;\n"+
        "uniform float turn;\n"+
        "uniform float voice;\n"+
        "uniform shader field;\n"+
        "float fog(float x,float y){return float(field.eval(float2(x+.5,y+.5)).a)-.5;}\n"+
        "half4 main(float2 pos){\n"+
        "    float2 uv=pos/diameter;\n"+
        "    float u=uv.x, v=uv.y;\n"+
        "    float phase=turn*6.2831853, drift=turn*256.;\n"+
        "    float swell=sin(4.65*u-1.32-phase);\n"+
        "    float curl=sin(7.*u+.45+2.*phase);\n"+
        "    float crest=.569+.052*swell+.014*curl-voice*(.104-.057*curl);\n"+
        "    float trough=.722+.05*sin(5.8*u+.33+phase)+.027*cos(8.15*u-1.-2.*phase)-voice*.045;\n"+
        "    float light=4.*cos(3.2*u-.75+phase);\n"+
        "    float rim=.5+.5*cos(7.5*u-3.9+phase);\n"+
        "    float h=v-crest;\n"+
        "    float a=fog(352.*u-drift+15.*curl+v*55.,328.*v+29.*swell+drift);\n"+
        "    float b=fog(534.*u+drift-16.*swell+28.*a,432.*v+36.*a-22.*curl);\n"+
        "    float soft=smoothstep(0.,.383,h+.176+.034*a);\n"+
        "    float plume=smoothstep(0.,.217,h+.111+.267*a+.134*b);\n"+
        "    float veil=.1+.26*smoothstep(0.,1.,.48-.65*swell+1.4*a);\n"+
        "    float cloud=mix(soft,plume,veil);\n"+
        "    float shade=smoothstep(0.,.236,v-trough+.132*a+.06*b)*(.58+.53*rim);\n"+
        "    float3 blue=float3(48.,96.,229.)+float3(85.,82.,24.)*v+float3(1.,1.,.33)*light;\n"+
        "    float3 white=float3(232.,239.,253.)-float3(34.,28.,3.)*shade;\n"+
        "    return half4(mix(blue,white,cloud)/255.,1.);\n"+
        "}\n";

    private static final class Clouds {
        static final Bitmap TILE=Bitmap.createBitmap(OrbMotion.texture(),OrbMotion.SIZE,OrbMotion.SIZE,
            Bitmap.Config.ARGB_8888);
    }

    static final class Orb extends View {
        final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.DITHER_FLAG);
        final OrbMotion motion=new OrbMotion();
        final Matrix transform=new Matrix();
        RuntimeShader sky;
        Shader fallback;
        float power;
        boolean demo;
        Orb(Context ctx){
            super(ctx);
            try {
                BitmapShader field=new BitmapShader(Clouds.TILE,Shader.TileMode.REPEAT,Shader.TileMode.REPEAT);
                field.setFilterMode(BitmapShader.FILTER_MODE_LINEAR);
                RuntimeShader shader=new RuntimeShader(SKY);
                shader.setInputShader("field",field);
                sky=shader;
            }catch(IllegalArgumentException ignored){}
        }
        @Override protected void onSizeChanged(int w,int h,int oldW,int oldH){
            fallback=new LinearGradient(0,0,0,h,new int[]{0xff3262e6,0xff5584ef,0xffb3c9fa,0xffe6edfd,0xffc6d4fb},
                new float[]{0f,.4f,.63f,.78f,1f},Shader.TileMode.CLAMP);
            if(sky!=null)sky.setFloatUniform("diameter",w);
        }
        @Override protected void onDraw(Canvas c) {
            long now=SystemClock.uptimeMillis();
            boolean moving=android.animation.ValueAnimator.areAnimatorsEnabled();
            float turn=moving?OrbMotion.phase(now):0f;
            float radius=getWidth()/2f;
            float level=demo?(float)(.36+.19*Math.sin(turn*31.416)+.1*Math.sin(turn*69.115)):power;
            float voice=moving?motion.advance(now,level):0f;
            if(sky!=null&&c.isHardwareAccelerated()){
                sky.setFloatUniform("turn",turn);
                sky.setFloatUniform("voice",voice);
                p.setShader(sky);
            }else{
                transform.setRotate((float)Math.sin(turn*2*Math.PI)*9,radius,radius);
                transform.postTranslate(0,-radius*.2f*voice);
                fallback.setLocalMatrix(transform);
                p.setShader(fallback);
            }
            c.drawCircle(radius,radius,radius*.95f,p);
            if(moving&&isShown())postInvalidateOnAnimation();
        }
    }
}
