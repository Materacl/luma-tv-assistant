package io.github.materacl.luma;

import java.util.Set;
import java.util.regex.Pattern;

/** Only media and the local TV launcher. Do not follow links or inspect arbitrary packages. */
final class ScreenPolicy {
    static final String YOUTUBE="com.google.android.youtube.tv";
    static boolean player(String pkg){
        return pkg!=null&&APPS.contains(pkg)&&!pkg.contains("launcher");
    }
    static final Set<String> APPS=Set.of(YOUTUBE,"org.smarttube.stable","ru.kinopoisk.tv",
        "org.xbmc.kodi","org.siloserver.silo","org.courville.nova","com.hisight.mslauncher",
        "com.google.android.tvlauncher","com.google.android.apps.tv.launcherx",
        "com.netflix.mediaclient","ru.rutube.app.androidtv","com.vk.tv");
    private static final Pattern PROTECTED=Pattern.compile(
        "(?iu)(?:^|[^\\p{L}\\p{N}])(?:парол[ьяеи]|код подтверждения|пин(?:-код)?|введите код|код входа|"+
        "войти в аккаунт|оплат\\p{L}*|банковск\\p{L}* карт\\p{L}*|оформить подписку|купить|разрешить доступ|"+
        "password|passcode|sign in to continue|pin|otp|payment|credit card|checkout|purchase|buy|rent|"+
        "one.time code|allow access|подтвердить покупку)(?:$|[^\\p{L}\\p{N}])");
    private static final Pattern PRIVATE=Pattern.compile(
        "(?i)[^\\s@]+@[^\\s@]+\\.[^\\s@]+|(?:\\d[ -]?){13,19}|(?:sk-|https?://)\\S+");
    private static final Pattern UNSAFE_ACTION=Pattern.compile(
        "(?iu)^(?:войти|регистрация|удалить|разрешить|установить|подписаться|отписаться|добавить аккаунт|"+
        "настройки|опубликовать|отправить|принять|пожаловаться|выйти|выход из аккаунта|добавить профиль|создать аккаунт|"+
        "управление аккаунтами|сменить пароль|sign in|sign out|log in|log out|add account|add profile|remove account|manage accounts|delete|install|"+
        "allow|settings|subscribe|unsubscribe|accept|send|post|report)(?:$|\\s)");
    static boolean sensitive(String value){
        return PROTECTED.matcher(value).find()||PRIVATE.matcher(value).find();
    }
    static boolean restricted(String value){
        return sensitive(value)||UNSAFE_ACTION.matcher(value.trim()).find();
    }
    static boolean selectToEdit(String widget,boolean editable,boolean singleLineControl,
                                boolean canWrite,boolean hasImeAction){
        return editable&&singleLineControl&&!canWrite&&hasImeAction&&"android.widget.EditText".equals(widget);
    }
    static boolean validText(String s){
        return s!=null && s.length()<=240 && !s.trim().isEmpty() && !sensitive(s)
            && s.codePoints().noneMatch(c->Character.isISOControl(c)||Character.getType(c)==Character.FORMAT);
    }
    static String label(String s){
        s=s.replaceAll("[\\p{C}\\s]+"," ").trim();
        if(sensitive(s))return "";
        return s.length()>144?s.substring(0,s.offsetByCodePoints(0,Math.min(140,s.codePointCount(0,s.length()))))+"…":s;
    }
}
