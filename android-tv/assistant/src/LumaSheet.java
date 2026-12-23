package io.github.materacl.luma;

import static io.github.materacl.luma.Luma.tr;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.text.InputFilter;
import android.text.InputType;
import android.view.*;
import android.view.animation.DecelerateInterpolator;
import android.view.inputmethod.EditorInfo;
import android.widget.*;

/** All Luma-owned surfaces share the assistant's anchor, animated orb and text palette. */
final class LumaSheet extends FrameLayout {
    private final Palette colors=Luma.palette();
    private static final Typeface MEDIUM=Typeface.create("sans-serif-medium",Typeface.NORMAL);
    private final Bubble.Orb orb;
    private final ScrollView window;
    private final LinearLayout stack;
    private TextView title,body;
    private Runnable back;
    private int index,preferred;
    private View first;

    private int dp(int n){return Math.round(getResources().getDisplayMetrics().density*n);}
    static GradientDrawable surface(Context ctx,int color,int radius){
        GradientDrawable bg=new GradientDrawable();
        bg.setColor(color);bg.setCornerRadius(ctx.getResources().getDisplayMetrics().density*radius);
        return bg;
    }
    LumaSheet(Context ctx){
        super(ctx);
        setBackground(new GradientDrawable(GradientDrawable.Orientation.BL_TR,
            new int[]{0x9900091c,0x51000000,0x24000000}));
        orb=new Bubble.Orb(ctx);
        LayoutParams olp=new LayoutParams(dp(76),dp(76),Gravity.START|Gravity.BOTTOM);
        olp.leftMargin=dp(32);olp.bottomMargin=dp(30);
        addView(orb,olp);
        window=new ScrollView(ctx);
        window.setFocusable(false);
        window.setDescendantFocusability(FOCUS_AFTER_DESCENDANTS);
        window.setVerticalScrollBarEnabled(false);
        window.setOverScrollMode(OVER_SCROLL_NEVER);
        GradientDrawable bg=surface(ctx,colors.surface,18);
        bg.setStroke(dp(1),colors.stroke);
        window.setBackground(bg);window.setClipToOutline(true);
        LayoutParams lp=new LayoutParams(Math.min(dp(422),getResources().getDisplayMetrics().widthPixels-dp(152)),
            -2,Gravity.START|Gravity.BOTTOM);
        lp.setMargins(dp(120),dp(24),dp(32),dp(30));
        addView(window,lp);
        stack=new LinearLayout(ctx);
        stack.setOrientation(LinearLayout.VERTICAL);
        stack.setPadding(dp(10),dp(15),dp(10),dp(10));
        window.addView(stack,-1,-2);
        setVisibility(GONE);
    }
    private TextView text(String value,int sp,int color){
        TextView t=new TextView(getContext());
        t.setText(value);t.setTextColor(color);t.setTextSize(sp);
        t.setIncludeFontPadding(false);t.setLineSpacing(dp(2),1);
        t.setGravity(Gravity.CENTER_VERTICAL|Gravity.START);
        return t;
    }
    void page(String section,String heading,String message,Runnable onBack){
        back=onBack;orb.power=0;index=preferred=0;first=null;
        setVisibility(VISIBLE);
        stack.removeAllViews();window.scrollTo(0,0);
        if(!section.isEmpty()){
            TextView path=text(section,14,colors.accent);
            path.setTypeface(MEDIUM);path.setPadding(dp(12),dp(2),dp(12),dp(5));
            stack.addView(path,-1,-2);
        }
        title=text(heading,22,colors.ink);title.setTypeface(MEDIUM);
        title.setPadding(dp(12),dp(2),dp(12),dp(12));title.setAccessibilityHeading(true);
        stack.addView(title,-1,-2);
        body=text(message,16,colors.muted);body.setPadding(dp(12),0,dp(12),dp(14));
        body.setVisibility(message.isEmpty()?GONE:VISIBLE);
        stack.addView(body,-1,-2);
        stack.animate().cancel();stack.setAlpha(.2f);stack.setTranslationX(-dp(8));
        stack.animate().translationX(0).alpha(1).setDuration(155)
            .setInterpolator(new DecelerateInterpolator()).start();
    }
    void hide(){setVisibility(GONE);back=null;stack.removeAllViews();orb.power=0;}
    void back(){if(back!=null)back.run();}
    void focus(int row){preferred=row;}
    void message(String value){title.setText(value);}
    void power(float value){orb.power=value;}
    void divider(){
        View line=new View(getContext());line.setBackgroundColor(colors.stroke);
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,dp(1));
        p.setMargins(dp(12),dp(6),dp(12),dp(6));stack.addView(line,p);
    }
    void note(String phrase){
        TextView t=text(phrase,19,colors.ink);
        t.setPadding(dp(12),0,dp(12),dp(15));stack.addView(t,-1,-2);
    }
    void error(EditText input,String message){
        body.setText(message);body.setTextColor(colors.danger);body.setVisibility(VISIBLE);
        body.setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_POLITE);
        input.requestFocus();
    }
    EditText field(String hint,String value){return field(hint,value,56);}
    EditText field(String hint,String value,int limit){
        EditText t=new EditText(getContext());
        t.setHint(hint);t.setHintTextColor(colors.muted);t.setTextSize(18);t.setTextColor(colors.ink);
        t.setHighlightColor(colors.stroke);
        GradientDrawable cursor=surface(getContext(),colors.accent,1);
        cursor.setSize(dp(2),dp(22));t.setTextCursorDrawable(cursor);
        t.setSingleLine(true);t.setFilters(new InputFilter[]{new InputFilter.LengthFilter(limit)});
        t.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        t.setImeOptions(EditorInfo.IME_ACTION_DONE|EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        t.setText(value);t.setSelection(t.length());
        t.setPadding(dp(14),dp(10),dp(14),dp(10));
        t.setBackground(surface(getContext(),colors.field,12));
        t.setOnFocusChangeListener((v,on)->{
            GradientDrawable bg=surface(getContext(),colors.field,12);
            if(on)bg.setStroke(dp(2),colors.accent);
            v.setBackground(bg);
        });
        t.setOnEditorActionListener((v,action,event)->{
            if(action!=EditorInfo.IME_ACTION_DONE||first==null)return false;
            first.requestFocus();return false;
        });
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);
        lp.setMargins(dp(2),0,dp(2),dp(10));stack.addView(t,lp);return t;
    }
    ProgressBar progress(){
        ProgressBar bar=new ProgressBar(getContext(),null,android.R.attr.progressBarStyleHorizontal);
        bar.setMax(7000);bar.setProgressTintList(ColorStateList.valueOf(colors.accent));
        bar.setProgressBackgroundTintList(ColorStateList.valueOf(colors.stroke));
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,dp(9));
        lp.setMargins(dp(12),0,dp(12),dp(12));stack.addView(bar,lp);return bar;
    }
    void action(String label,Runnable op){row("",label,"",false,false,op);}
    void danger(String label,Runnable op){row("trash",label,"",false,true,op);}
    void link(String icon,String label,String value,Runnable op){row(icon,label,value,true,false,op);}
    void choice(String label,boolean on,Runnable op){row(on?"check":"empty",label,"",false,false,op);}
    void toggle(String icon,String label,boolean on,Runnable op){row(icon,label,on?tr(R.string.on):tr(R.string.off),false,false,op);}
    private void row(String icon,String label,String value,boolean more,boolean danger,Runnable op){
        LinearLayout line=new LinearLayout(getContext());
        line.setGravity(Gravity.CENTER_VERTICAL);
        line.setFocusable(true);line.setClickable(true);line.setMinimumHeight(dp(46));
        line.setPadding(dp(12),dp(9),dp(12),dp(9));
        line.setContentDescription(value.isEmpty()?label:label+", "+value);
        Glyph mark=new Glyph(getContext(),icon);
        if(!icon.isEmpty()){
            LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(dp(21),dp(21));
            p.rightMargin=dp(13);line.addView(mark,p);
        }
        TextView name=text(label,17,colors.ink);
        line.addView(name,new LinearLayout.LayoutParams(0,-2,1));
        TextView state=text(value,15,colors.accent);
        if(!value.isEmpty()){state.setPadding(dp(8),0,0,0);line.addView(state,-2,-2);}
        Glyph arrow=new Glyph(getContext(),"arrow");
        if(more){
            LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(dp(17),dp(17));
            p.leftMargin=dp(5);line.addView(arrow,p);
        }
        OnFocusChangeListener highlight=(v,on)->{
            int fg=on?colors.focusedText:danger?colors.danger:colors.ink;
            line.setBackground(surface(getContext(),on?colors.focus:Color.TRANSPARENT,12));
            name.setTextColor(fg);state.setTextColor(on?colors.focusedValue:colors.accent);
            mark.tint(on?colors.focusedText:danger?colors.danger:colors.accent);arrow.tint(on?colors.focusedText:colors.muted);
        };
        line.setOnFocusChangeListener(highlight);highlight.onFocusChange(line,false);
        line.setOnClickListener(v->op.run());
        stack.addView(line,-1,-2);
        if(first==null)first=line;
        if(index++==preferred)line.requestFocus();
    }
    private static final class Glyph extends View {
        final String icon;
        final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        Glyph(Context c,String key){
            super(c);icon=key;p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(1.8f);
            p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeJoin(Paint.Join.ROUND);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }
        void tint(int color){p.setColor(color);invalidate();}
        @Override protected void onDraw(Canvas c){
            c.scale(getWidth()/24f,getHeight()/24f);
            switch(icon){
                case "arrow":c.drawLine(9,6,15,12,p);c.drawLine(15,12,9,18,p);break;
                case "mic":
                    c.drawRoundRect(9,2,15,14,3,3,p);c.drawArc(5,4,19,18,0,180,false,p);
                    c.drawLine(12,18,12,22,p);break;
                case "remote":
                    c.drawRoundRect(6,2,18,22,4,4,p);c.drawCircle(12,9,3,p);
                    c.drawLine(10,16,14,16,p);break;
                case "screen":
                    c.drawRoundRect(2,4,22,17,3,3,p);c.drawLine(8,21,16,21,p);break;
                case "picture":
                    c.drawRoundRect(2,3,22,21,4,4,p);c.drawCircle(8,9,1.8f,p);
                    c.drawLine(6,20,15,11,p);c.drawLine(15,11,22,18,p);break;
                case "sound":
                    for(int i=0;i<5;i++){int h=2+3*(2-Math.abs(2-i));c.drawLine(4+i*4,12-h,4+i*4,12+h,p);}break;
                case "user":
                    c.drawCircle(12,7,4,p);c.drawArc(4,14,20,27,180,180,false,p);break;
                case "theme":
                    c.drawCircle(12,12,9,p);
                    p.setStyle(Paint.Style.FILL);c.drawArc(3,3,21,21,90,180,true,p);p.setStyle(Paint.Style.STROKE);break;
                case "language":
                    c.drawCircle(12,12,9,p);c.drawOval(8,3,16,21,p);
                    c.drawLine(3,12,21,12,p);break;
                case "update":
                    c.drawLine(12,3,12,15,p);c.drawLine(7,10,12,15,p);c.drawLine(12,15,17,10,p);
                    c.drawLine(4,16,4,20,p);c.drawLine(4,20,20,20,p);c.drawLine(20,20,20,16,p);break;
                case "memory":
                    c.drawRoundRect(4,3,20,21,3,3,p);c.drawLine(8,3,8,21,p);
                    c.drawLine(12,9,16,9,p);c.drawLine(12,13,15,13,p);break;
                case "trash":
                    c.drawLine(3,6,21,6,p);c.drawLine(9,3,15,3,p);
                    c.drawRoundRect(6,6,18,21,2,2,p);c.drawLine(10,10,10,17,p);c.drawLine(14,10,14,17,p);break;
                case "add":c.drawLine(4,12,20,12,p);c.drawLine(12,4,12,20,p);break;
                case "check":c.drawLine(4,12,10,18,p);c.drawLine(10,18,20,6,p);break;
            }
        }
    }
}
