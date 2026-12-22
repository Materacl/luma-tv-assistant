package io.github.materacl.luma;

import static io.github.materacl.luma.Luma.tr;

import android.content.Context;
import android.content.Intent;
import android.media.AudioManager;
import android.provider.Settings;
import android.view.KeyEvent;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.Map;
import java.util.function.BooleanSupplier;

final class Actions {
    static final Map<String,Integer> MEDIA = Map.of("play",KeyEvent.KEYCODE_MEDIA_PLAY,
        "pause",KeyEvent.KEYCODE_MEDIA_PAUSE, "next",KeyEvent.KEYCODE_MEDIA_NEXT,
        "previous",KeyEvent.KEYCODE_MEDIA_PREVIOUS);
    static final Map<String,Integer> VOLUME = Map.of("louder",AudioManager.ADJUST_RAISE,
        "quieter",AudioManager.ADJUST_LOWER,"mute",AudioManager.ADJUST_MUTE,
        "unmute",AudioManager.ADJUST_UNMUTE);
    private static String appName(String name){return "kinopoisk".equals(name)?tr(R.string.app_kinopoisk):Commands.NAMES.get(name);}
    static String onBox(Context a,String name,BooleanSupplier valid)throws InterruptedException{
        if(!valid.getAsBoolean())return tr(R.string.cancelled);
        if(Commands.DIRECTION.contains(name))
            return Remote.press(name)?tr(R.string.sent_tv):tr(R.string.key_failed);
        String answer=run(a,name);
        if(Commands.APPS.containsKey(name)&&answer.startsWith(tr(R.string.opening))){
            String pkg=Commands.APPS.get(name);
            for(int i=0;i<12&&valid.getAsBoolean();i++){
                Thread.sleep(200);
                Remote remote=Remote.active;
                if(remote==null)break;
                android.view.accessibility.AccessibilityNodeInfo node=remote.getRootInActiveWindow();
                if(node!=null&&pkg.equals(node.getPackageName()))return tr(R.string.opened)+appName(name);
            }
            return tr(R.string.launch_pending);
        }
        if(MEDIA.containsKey(name)&&!answer.equals(tr(R.string.android_rejected))){
            Thread.sleep(520);
            boolean sound=a.getSystemService(AudioManager.class).isMusicActive();
            return tr(R.string.command)+name+tr(R.string.media_sent)+(sound?tr(R.string.active_audio):tr(R.string.silent_audio))+
                tr(R.string.indirect);
        }
        return answer;
    }
    static String run(Context a,String name) {
        try {
            AudioManager audio=a.getSystemService(AudioManager.class);
            if (MEDIA.containsKey(name)) {
                int code=MEDIA.get(name);
                audio.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN,code));
                audio.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_UP,code));
                return Map.of("pause",tr(R.string.pause),"play",tr(R.string.playing),"next",tr(R.string.next_media),"previous",tr(R.string.previous)).get(name);
            }
            if (VOLUME.containsKey(name)) {
                audio.adjustStreamVolume(AudioManager.STREAM_MUSIC,VOLUME.get(name), AudioManager.FLAG_SHOW_UI);
                int max=audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
                int now=audio.getStreamVolume(AudioManager.STREAM_MUSIC);
                return audio.isStreamMute(AudioManager.STREAM_MUSIC)?tr(R.string.muted):tr(R.string.volume)+Math.round(now*100f/Math.max(1,max))+" %";
            }
            if (Commands.APPS.containsKey(name)) {
                Intent launch=a.getPackageManager().getLeanbackLaunchIntentForPackage(Commands.APPS.get(name));
                if (launch==null) return appName(name)+tr(R.string.not_installed);
                a.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                return tr(R.string.opening_app)+appName(name);
            }
            switch (name) {
                case "home": a.startActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); return tr(R.string.home);
                case "settings": a.startActivity(new Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); return tr(R.string.tv_settings);
                case "time": return new SimpleDateFormat("HH:mm",Luma.locale()).format(new Date());
                case "date": return new SimpleDateFormat(Luma.russian()?"EEEE, d MMMM":"EEEE, MMMM d",Luma.locale()).format(new Date());
                case "help": return tr(R.string.help);
                default: return tr(R.string.unknown);
            }
        } catch (RuntimeException e) { return tr(R.string.android_rejected); }
    }
}
