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

    static String parse(String phrase) {
        String s = phrase.toLowerCase(Locale.ROOT).replace('ё','е')
            .replaceAll("[.,!?…]","").trim().replaceAll("\\s+"," ")
            .replaceFirst("^пожалуйста ","").replaceFirst(" пожалуйста$","");
        switch(s) {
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
        switch (s.replaceFirst("^(включи|запусти|открой|покажи) ","")) {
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
