package io.github.materacl.luma;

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
    static String onBox(Context a,String name,BooleanSupplier valid)throws InterruptedException{
        if(!valid.getAsBoolean())return "Отменено.";
        if(Commands.DIRECTION.contains(name))
            return Remote.press(name)?"Команда передана телевизору.":"Не удалось нажать кнопку.";
        String answer=run(a,name);
        if(Commands.APPS.containsKey(name)&&answer.startsWith("Открываю")){
            String pkg=Commands.APPS.get(name);
            for(int i=0;i<12&&valid.getAsBoolean();i++){
                Thread.sleep(200);
                Remote remote=Remote.active;
                if(remote==null)break;
                android.view.accessibility.AccessibilityNodeInfo node=remote.getRootInActiveWindow();
                if(node!=null&&pkg.equals(node.getPackageName()))return "Открыто "+Commands.NAMES.get(name);
            }
            return "Запуск запрошен, открытие ещё не подтверждено.";
        }
        if(MEDIA.containsKey(name)&&!answer.contains("отклонила")){
            Thread.sleep(520);
            boolean sound=a.getSystemService(AudioManager.class).isMusicActive();
            return "Команда "+name+" передана проигрывателю. "+(sound?"Есть активный медиазвук.":"Активного медиазвука нет.")+
                " Это косвенный признак. Не повторяй нажатие.";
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
                return Map.of("pause","Пауза","play","Продолжаю","next","Следующее","previous","Предыдущее").get(name);
            }
            if (VOLUME.containsKey(name)) {
                audio.adjustStreamVolume(AudioManager.STREAM_MUSIC,VOLUME.get(name), AudioManager.FLAG_SHOW_UI);
                int max=audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
                int now=audio.getStreamVolume(AudioManager.STREAM_MUSIC);
                return audio.isStreamMute(AudioManager.STREAM_MUSIC)?"Звук выключен":"Громкость "+Math.round(now*100f/Math.max(1,max))+" %";
            }
            if (Commands.APPS.containsKey(name)) {
                Intent launch=a.getPackageManager().getLeanbackLaunchIntentForPackage(Commands.APPS.get(name));
                if (launch==null) return Commands.NAMES.get(name)+" не установлен";
                a.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                return "Открываю "+Commands.NAMES.get(name);
            }
            switch (name) {
                case "home": a.startActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); return "Главный экран";
                case "settings": a.startActivity(new Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); return "Настройки";
                case "time": return new SimpleDateFormat("HH:mm",new Locale("ru")).format(new Date());
                case "date": return new SimpleDateFormat("EEEE, d MMMM",new Locale("ru")).format(new Date());
                case "help": return "Скажите «пауза», «тише», «открой Кинопоиск», «домой» или «который час».";
                default: return "Пока понимаю команды Android TV. Скажите «помощь».";
            }
        } catch (RuntimeException e) { return "Android TV отклонил команду"; }
    }
}
