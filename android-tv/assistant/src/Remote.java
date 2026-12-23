package io.github.materacl.luma;

import android.accessibilityservice.AccessibilityService;
import android.app.KeyguardManager;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.PowerManager;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.accessibility.AccessibilityEvent;
import java.util.function.IntConsumer;

// Inspect the active window only when Live invokes an authorized media tool.
public final class Remote extends AccessibilityService {
    static volatile Remote active;
    private static volatile long injectedUntil;
    private int consumed=-1;
    private final Shortcut shortcut=new Shortcut();
    private int assigned;
    IntConsumer picking;
    static int button(SharedPreferences prefs){
        int code=prefs.getInt("shortcut",0);
        return Shortcut.allowed(code)?code:0;
    }
    static void assign(SharedPreferences prefs,int code){
        if(code!=0&&!Shortcut.allowed(code))return;
        prefs.edit().putInt("shortcut",code).apply();
        if(active!=null)active.assigned=code;
    }
    @Override protected void onServiceConnected() {
        setCacheEnabled(false);
        assigned=button(getSharedPreferences("voice",MODE_PRIVATE));
        active=this;
    }
    @Override public void onDestroy() {
        picking=null;
        if (active == this) {active = null;Handset.cancel();}
        super.onDestroy();
    }
    @Override public void onAccessibilityEvent(AccessibilityEvent event) {}
    @Override public void onInterrupt() {}

    private boolean handleShortcut(KeyEvent event){
        int code=event.getKeyCode();
        boolean down=event.getAction()==KeyEvent.ACTION_DOWN;
        if(!down&&event.getAction()!=KeyEvent.ACTION_UP)return false;
        boolean pick=picking!=null;
        boolean eligible=down&&event.getRepeatCount()==0&&!event.isCanceled()&&event.hasNoModifiers()
            &&(pick?Shortcut.allowed(code):
                assigned!=0&&code==assigned&&!Panel.settingsOpen())
            &&!AudioConsent.visible()&&SystemClock.elapsedRealtime()>=injectedUntil
            &&getSystemService(PowerManager.class).isInteractive()
            &&!getSystemService(KeyguardManager.class).isKeyguardLocked();
        switch(shortcut.event(code,down,event.getRepeatCount()>0,eligible,pick,assigned)){
            case PICK:picking.accept(code);return true;
            case LAUNCH:
                if(Handset.running()){Handset.cancel();return true;}
                try{
                    startActivity(new Intent(this,Panel.class).setAction(Intent.ACTION_ASSIST)
                        .putExtra("lumaShortcut",true)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                }catch(RuntimeException denied){return false;}
                return true;
            case CONSUME:return true;
            default:return false;
        }
    }

    @Override protected boolean onKeyEvent(KeyEvent event) {
        int code = event.getKeyCode();
        if(handleShortcut(event))return true;
        if(code==consumed && event.getAction()==KeyEvent.ACTION_UP){consumed=-1;return true;}
        if(!Handset.running()||AudioConsent.visible()||SystemClock.elapsedRealtime()<injectedUntil)return false;
        if(code!=KeyEvent.KEYCODE_BACK && code!=KeyEvent.KEYCODE_DPAD_CENTER && code!=KeyEvent.KEYCODE_ENTER)
            return false;
        if(event.getAction()==KeyEvent.ACTION_DOWN&&event.getRepeatCount()==0){
            consumed=code;Handset.cancel();
        }
        return true;
    }

    static boolean press(String key) {
        Remote remote=active;
        if (remote == null) return false;
        int action;
        switch (key) {
            case "back": action = GLOBAL_ACTION_BACK; break;
            case "up": action = GLOBAL_ACTION_DPAD_UP; break;
            case "down": action = GLOBAL_ACTION_DPAD_DOWN; break;
            case "left": action = GLOBAL_ACTION_DPAD_LEFT; break;
            case "right": action = GLOBAL_ACTION_DPAD_RIGHT; break;
            case "ok": action = GLOBAL_ACTION_DPAD_CENTER; break;
            default: return false;
        }
        if("ok".equals(key)||"back".equals(key))injectedUntil=SystemClock.elapsedRealtime()+280;
        return remote.performGlobalAction(action);
    }
}
