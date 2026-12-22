package io.github.materacl.luma;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Only the local speaker can start setup. User IDs never come from the model or the visible name. */
final class People {
    private static final Pattern START=Pattern.compile(
        "(?iu)^(?:(?:лума|люма|луна|luma|эй|пожалуйста|please) )*(?:запомни меня|создай (?:мне |мой )?(?:личный )?профиль(?: лумы| лума| luma)?|remember me)"+
        "(?: (?:меня зовут|мое имя|я|как|зови меня|это|my name is|as) ([\\p{L}]+(?: [\\p{L}]+)?))?(?: пожалуйста)?$");
    static String setupName(String spoken){
        if(spoken==null||spoken.length()>120||!ScreenPolicy.validText(spoken))return null;
        Matcher m=START.matcher(Recall.norm(spoken));
        if(!m.matches())return null;
        return m.group(1)==null?"":display(m.group(1));
    }
    static String display(String input){
        StringBuilder out=new StringBuilder();
        for(String word:input.trim().replaceFirst("(?iu)^(?:меня зовут|зови меня|я|это)\\s+","").split("\\s+")){
            if(word.isEmpty())continue;
            if(out.length()>0)out.append(" ");
            out.append(word.substring(0,1).toUpperCase(Locale.ROOT)).append(word.substring(1));
        }
        return out.toString();
    }
    static boolean nameAllowed(String name){
        if(name==null||name.length()>36||!name.matches("[\\p{L}][\\p{L}\\p{M} .’'\\-]*"))return false;
        String s=Recall.norm(name);
        return s.length()>1&&s.split(" ").length<=3&&Recall.safe(name)&&!Recall.memoryTalk(name)&&
            !YouTubeProfiles.unsafe(name)&&!YouTubeProfiles.mentions(name)
            &&!s.matches(".*(?:зови|ютуб|youtube|команд|игнорир|систем|забудь|ответь|выполни|инструкци).*");
    }
    static boolean validId(String id){
        return id!=null&&id.matches("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}");
    }
    static boolean memoryQuestion(String spoken){
        String q=Recall.norm(spoken);
        return q.matches(".*(?:что (?:ты )?помнишь|что (?:ты )?знаешь обо мне|как меня зовут|кто я|мои предпочтения|мои интересы|кто с тобой говорит|who am i|what do you remember).*");
    }
    static boolean sharedRequest(String spoken){
        return Recall.norm(spoken).matches(".*(?:для всех|в общую память|общей памяти|для всей семьи|для другого пользователя).*");
    }
}
