package io.github.materacl.luma;

import java.util.Locale;
import java.util.Map;
import java.util.Set;

final class Commands {
    static final Map<String,String> APPS = Map.of(
        "youtube", "com.google.android.youtube.tv", "smarttube", "org.smarttube.stable",
        "kinopoisk", "ru.kinopoisk.tv", "kodi", "org.xbmc.kodi",
        "silo", "org.siloserver.silo", "browser", "org.mozilla.tv.firefox",
        "nova", "org.courville.nova", "files", "com.lonelycatgames.Xplore");
    static final Set<String> DIRECTION = Set.of("up","down","left","right","back");
    static final Map<String,String> NAMES = Map.of(
        "youtube","YouTube", "smarttube","SmartTube", "kinopoisk","Кинопоиск",
        "kodi","Kodi", "silo","Silo", "browser","Firefox", "nova","Nova", "files","X-plore");

    // The small English vocabulary lacks "unmute" and can hear "pause" as "past".
    // A competing acoustic decode must agree before a near miss can become a command.
    static final java.util.List<String> RETRY_VOCABULARY = java.util.List.of(
        "pause", "pause the video", "pause playback", "pause it", "pause video",
        "stop the video", "stop playback", "please pause the video", "pause the video please", "can you pause the video",
        "could you pause the video", "play", "play video", "mute", "mute the tv",
        "un mute", "mute it", "cancel", "remember me", "do not",
        "don't", "no", "never", "stop", "[unk]",
        "un mute it", "un mute the tv", "do not pause the video", "don't pause", "do not un mute",
        "nothing", "luma pause the video", "luma pause", "luma un mute", "luma mute",
        "playback", "do not play", "please", "on", "pause the music",
        "pause the movie", "pause the show");
    private static String bare(String words) {
        return words.replaceFirst("^(?:luma |please |(?:can|could|would) you )+", "")
            .replaceFirst(" please$", "");
    }
    static String retryTarget(String first) {
        String q=bare(first);
        if(q.matches("(?:pass|past|post|cause|paws)(?: (?:the )?(?:video|music|movie|show|playback|it))?"))
            return "pause";
        if(q.matches("on mute(?: it| the tv)?"))return "unmute";
        return "";
    }
    static String resolveRetry(String first,String second) {
        String target=retryTarget(first);
        return !target.isEmpty()&&target.equals(parse(second))?second:first;
    }

    static String parse(String phrase) {
        String s = phrase.toLowerCase(Locale.ROOT).replace('ё','е')
            .replaceAll("[.,!?…]","").trim().replaceAll("\\s+"," ")
            .replaceFirst("^(?:luma |please |пожалуйста )+","").replaceFirst(" (?:please|пожалуйста)$","")
            .replaceFirst("^(?:can|could|would) you (?:please )?","");
        switch(s) {
            case "home": case "go home": case "home screen": case "go to the home screen": return "home";
            case "back": case "go back": return "back";
            case "up": case "go up": case "move up": return "up";
            case "down": case "go down": case "move down": return "down";
            case "left": case "go left": case "move left": return "left";
            case "right": case "go right": case "move right": return "right";
            case "pause": case "pause video": case "pause the video": case "pause playback":
            case "pause the music": case "pause the movie": case "pause the show": case "pause it": case "stop the video": case "stop playback": return "pause";
            case "play": case "play video": case "resume": case "resume playback":
            case "resume the video": case "continue": case "continue playing": return "play";
            case "next": case "next video": case "next episode": case "next track": case "skip": return "next";
            case "previous": case "previous video": case "previous episode": case "previous track": return "previous";
            case "louder": case "turn it up": case "volume up": case "turn up the volume":
            case "make it louder": case "increase the volume": return "louder";
            case "quieter": case "turn it down": case "volume down": case "turn down the volume":
            case "make it quieter": case "lower the volume": return "quieter";
            case "mute": case "mute the tv": case "mute it": case "sound off": return "mute";
            case "un mute": case "un mute the tv": case "un mute it": case "unmute": case "unmute the tv": case "unmute it": case "sound on": return "unmute";
            case "time": case "what time is it": case "what's the time": case "what is the time":
            case "what time is it now": case "tell me the time": return "time";
            case "date": case "what day is it": case "what is the date": case "what day is it today":
            case "what's today's date": case "what is today's date": case "what's the date": return "date";
            case "help": case "what can you do": return "help";
            case "cancel": case "close luma": case "never mind": return "cancel";
            case "домой": case "главный экран": case "на главный экран": return "home";
            case "назад": case "вернись назад": return "back";
            case "вверх": return "up";
            case "вниз": return "down";
            case "влево": case "налево": return "left";
            case "вправо": case "направо": return "right";
            case "пауза": case "на паузу": case "поставь на паузу": case "останови видео": return "pause";
            case "играй": case "продолжай": case "продолжить": case "продолжи": case "воспроизведение": return "play";
            case "следующее видео": case "следующая серия": case "следующий трек": return "next";
            case "предыдущее видео": case "предыдущая серия": case "предыдущий трек": return "previous";
            case "громче": case "сделай громче": case "прибавь звук": case "погромче": return "louder";
            case "тише": case "сделай тише": case "убавь звук": case "потише": return "quieter";
            case "выключи звук": case "убери звук": case "без звука": return "mute";
            case "включи звук": case "верни звук": return "unmute";
            case "сколько времени": case "сколько сейчас времени": case "который час": return "time";
            case "какое сегодня число": case "какой сегодня день": return "date";
            case "помощь": case "что ты умеешь": return "help";
            case "отмена": case "закрой помощника": return "cancel";
        }
        switch (s.replaceFirst("^(включи|запусти|открой|покажи|open|start|launch|show) ","")) {
            case "settings": case "tv settings": case "android settings": return "settings";
            case "you tube": return "youtube";
            case "smarttube": case "smart tube": return "smarttube";
            case "kinopoisk": case "kino poisk": return "kinopoisk";
            case "silo": return "silo";
            case "kodi": case "cody": return "kodi";
            case "file manager": case "files": return "files";
            case "firefox": case "browser": return "browser";
            case "nova": return "nova";
            case "настройки": case "настройки телевизора": case "настройки приставки": return "settings";
            case "ютуб": case "ютьюб": case "ютуба": case "ю туб": case "youtube": return "youtube";
            case "смарт туб": case "смарт тюб": case "смарт ютуб": return "smarttube";
            case "кино поиск": case "кинопоиск": return "kinopoisk";
            case "сайло": case "сило": case "силос": return "silo";
            case "коди": case "коды": return "kodi";
            case "файлы": case "файловый менеджер": return "files";
            case "браузер": return "browser";
            case "нова": return "nova";
            default: return "";
        }
    }
}
