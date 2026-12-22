package io.github.materacl.luma;

import android.content.Context;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.os.SystemClock;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.view.*;
import android.view.animation.DecelerateInterpolator;
import android.widget.*;

final class Bubble extends LinearLayout {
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
        orb=new Orb(ctx); addView(orb,dp(76),dp(76));
        text=new TextView(ctx);
        text.setTextColor(Color.WHITE); text.setTextSize(19);
        text.setPadding(dp(17),dp(11),dp(17),dp(12)); text.setMaxLines(6);
        text.setIncludeFontPadding(false); text.setLineSpacing(dp(2),1);
        text.setTextDirection(View.TEXT_DIRECTION_LTR);text.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
        text.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.BLACK);bg.setCornerRadius(dp(15));
        text.setBackground(bg);
        LayoutParams lp=new LayoutParams(-2,-2);lp.leftMargin=dp(12);
        text.setMaxWidth(dp(345));addView(text,lp);
        text.setVisibility(GONE);
        setAlpha(0f);setTranslationY(dp(10));setScaleX(.91f);setScaleY(.91f);setPivotX(dp(38));
        animate().alpha(1).translationY(0).scaleX(1).scaleY(1).setDuration(250)
            .setInterpolator(new DecelerateInterpolator(1.7f)).start();
    }
    void level(float power){orb.power=power;}
    void listen(boolean preview){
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
            lines.append("Вы · ").append(question);
            lines.setSpan(new ForegroundColorSpan(0xffaacaFF),0,lines.length(),Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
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

    // Two moving cloud layers inside the disc. Only their amplitude follows the microphone.
    private static final String SKY =
        "uniform float diameter; uniform float clock; uniform float voice;"+
        "float hash(float2 p){float3 p3=fract(p.xyx*float3(.1031,.1030,.0973));"+
        "p3+=dot(p3,p3.yzx+33.33);return fract((p3.x+p3.y)*p3.z);}"+
        "float noise(float2 p){float2 i=floor(p);float2 f=fract(p);f=f*f*(3.-2.*f);"+
        "return mix(mix(hash(i),hash(i+float2(1,0)),f.x),mix(hash(i+float2(0,1)),hash(i+float2(1,1)),f.x),f.y);}"+
        "float cloud(float2 p){float a=.51;float v=0.;for(int i=0;i<5;i++){"+
        "v+=a*noise(p);p=float2(1.6*p.x+1.25*p.y,-1.25*p.x+1.6*p.y)+float2(3.2,6.1);a*=.5;}return v;}"+
        "half4 main(float2 pos){float2 u=pos/diameter;float r=length(u-.5)*2.;"+
        "float t=clock;float w=.56+.065*sin(4.4*u.x-1.6+t*.96)+.032*sin(9.*u.x+t*.7)-voice*.15;"+
        "float n=cloud(u*float2(5.,6.)+float2(-t*.28,t*.09));"+
        "float b=cloud(u*float2(9.,10.)+float2(t*.31,-t*.16));"+
        "float y=u.y-w+.21*(n-.48)+.09*(b-.48);"+
        "float3 color=mix(float3(.19,.36,.89),float3(.37,.56,.98),smoothstep(.0,.63,u.y));"+
        "float3 fog=mix(float3(.76,.83,1.),float3(.99,.995,1.),smoothstep(.04,.31,y+.24*(b-.5)));"+
        "color=mix(color,fog,.79*smoothstep(-.17,.23,y)+.21*smoothstep(-.04,.04,y));"+
        "color=mix(color,float3(.77,.83,.98),smoothstep(.69,1.08,u.y)*.86);"+
        "color+=.026*(b-.5)+.045*(1.-r)-.023*r*r;return half4(color,1.);}";
    private final class Orb extends View {
        final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        final long born=SystemClock.uptimeMillis();
        RuntimeShader sky;
        Shader fallback;
        float power,smooth;
        boolean demo;
        Orb(Context ctx){
            super(ctx);
            try {sky=new RuntimeShader(SKY);} catch(IllegalArgumentException ignored){}
        }
        @Override protected void onSizeChanged(int w,int h,int oldW,int oldH){
            fallback=new LinearGradient(0,0,0,h,new int[]{0xFF305DE3,0xFF598BF8,0xFFF9FBFF,0xFFC7D3F9},
                new float[]{0f,.45f,.77f,1f},Shader.TileMode.CLAMP);
        }
        @Override protected void onDraw(Canvas c) {
            float t=(SystemClock.uptimeMillis()-born)/1000f;
            float radius=getWidth()/2f;
            float level=demo?(float)(.36+.27*Math.sin(t*7)+.13*Math.sin(t*15)):power;
            smooth+=(level-smooth)*.22f;
            if(sky!=null&&c.isHardwareAccelerated()){
                sky.setFloatUniform("diameter",getWidth());
                sky.setFloatUniform("clock",t);sky.setFloatUniform("voice",smooth);p.setShader(sky);
            }else p.setShader(fallback);
            c.drawCircle(radius,radius,radius*(.933f+smooth*.058f+.008f*(float)Math.sin(t*2)),p);
            postInvalidateDelayed(32);
        }
    }
}
