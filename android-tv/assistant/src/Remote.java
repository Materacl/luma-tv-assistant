package io.github.materacl.luma;

import android.accessibilityservice.AccessibilityService;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.accessibility.AccessibilityEvent;

// Inspect the active window only when Live invokes an authorized media tool.
public final class Remote extends AccessibilityService {
    static volatile Remote active;
    private static volatile long injectedUntil;
    private int consumed=-1;
    @Override protected void onServiceConnected() { setCacheEnabled(false);active = this; }
    @Override public void onDestroy() {
        if (active == this) {active = null;Handset.cancel();}
        super.onDestroy();
    }
    @Override public void onAccessibilityEvent(AccessibilityEvent event) {}
    @Override public void onInterrupt() {}

    @Override protected boolean onKeyEvent(KeyEvent event) {
        int code = event.getKeyCode();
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
