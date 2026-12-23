package io.github.materacl.luma;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Only the local speaker can start setup. User IDs never come from the model or the visible name. */
final class People {
    private static final Pattern START=Pattern.compile(
        "(?iu)^(?:(?:лума|люма|луна|luma|эй|пожалуйста|please) )*(?:запомни меня|создай (?:мне |мой )?(?:личный )?профиль(?: лумы| лума| luma)?|remember me|create (?:my |a |a new )?(?:luma )?profile)"+
        "(?: (?:меня зовут|мое имя|я|как|зови меня|это|my name is|i am|i m|call me|as) ([\\p{L}]+(?: [\\p{L}]+)?))?(?: пожалуйста| please)?$");
    // Only the microphone transcript may select a name. Never use screen text or tool arguments.
    private static final Pattern INTRO=Pattern.compile(
        "^(?:(?:лума|люма|луна|luma|эй|привет|hi|hello|hey|no|actually|sorry|please|послушай|нет|да|вообще то|на самом деле|пожалуйста|"+
        "я (?:же )?(?:уже )?(?:говорил[а]?|сказал[а]?)(?: тебе)?(?: что)?) )*"+
        "(меня зовут|мое имя|это я|я это|с тобой говорит|сейчас говорит|говорит|я|это|my name is|this is|it s me|it is me|i am|i m) (.+)$");
    private static final Pattern NEXT=Pattern.compile(
        " (?:и |а |теперь |and |now )?(?:please|play|pause|open|switch|what do|what is|what s|remember|memorize|who am|can you|show|find|tell|recommend|turn|включи|поставь|покажи|найди|открой|запусти|переключи|подбери|посоветуй|"+
        "расскажи|скажи|запомни|мне|я хочу|я люблю|что ты|кто я|как меня|ты меня|давай|можешь|пожалуйста)(?: |$)");
    static boolean mightIntroduce(String text){return INTRO.matcher(Recall.norm(text)).matches();}
    static boolean nameReply(String text,String profile){
        if(profile==null||profile.isEmpty()||text==null||text.contains("?"))return false;
        String words=Recall.norm(text),name=Recall.norm(profile);
        Matcher intro=INTRO.matcher(words);
        return words.equals(name)||intro.matches()&&intro.group(2).equals(name);
    }
    static final class NamedSession {
        private String selected;
        String selected(){return selected;}
        void clear(){selected=null;}
        boolean answerName(String text,java.util.List<String> profiles){
            if(text==null||!nameAllowed(Recall.norm(text))||Navigation.cancel(text)||Preferences.privateTurn(text))return false;
            String match=null;
            for(String profile:profiles){
                if(!nameReply(text,profile))continue;
                if(match!=null){selected="";return true;}
                match=profile;
            }
            if(match==null)return false;
            selected=match;
            return true;
        }
        // null means no introduction. Empty means an explicit but unknown or ambiguous name.
        boolean introduce(String text,java.util.List<String> profiles){
            if(text==null||text.length()>512||text.contains("?")&&!text.matches("(?s).*[,.!].*"))return false;
            String words=Recall.norm(text);
            Matcher m=INTRO.matcher(words);
            if(!m.matches())return false;
            String tail=m.group(2);
            Matcher next=NEXT.matcher(tail);
            if(next.find())tail=tail.substring(0,next.start());
            if(!nameAllowed(tail)||tail.matches("^(?:not|just|here|looking|watching|going|trying|waiting|ready|hungry|tired|sorry|sure|не|не знаю|тут|здесь|снова|уже|просто|тоже|теперь|хочу|люблю|думаю|могу|мне)(?: .*)?$"))return false;
            String exact=null;
            for(String profile:profiles){
                if(!Recall.norm(profile).equals(tail))continue;
                if(exact!=null){selected="";return true;}
                exact=profile;
            }
            if(exact==null && (m.group(1).equals("я")||m.group(1).equals("это")||m.group(1).equals("говорит")||m.group(1).equals("i am")||m.group(1).equals("i m")||m.group(1).equals("this is")))return false;
            selected=exact==null?"":exact;
            return true;
        }
    }
    static String setupName(String spoken){
        if(spoken==null||spoken.length()>120||!ScreenPolicy.validText(spoken))return null;
        Matcher m=START.matcher(Recall.norm(spoken));
        if(!m.matches())return null;
        return m.group(1)==null?"":display(m.group(1));
    }
    static String display(String input){
        StringBuilder out=new StringBuilder();
        for(String word:input.trim().replaceFirst("(?iu)^(?:меня зовут|зови меня|я|это|my name is|call me|i am|i[’']m)\\s+","").split("\\s+")){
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
            &&!s.matches(".*(?:зови|ютуб|youtube|команд|игнорир|систем|забудь|ответь|выполни|инструкци|ignore|instruction|system|forget|execute|command).*");
    }
    static boolean validId(String id){
        return id!=null&&id.matches("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}");
    }
    static boolean memoryQuestion(String spoken){
        String q=Recall.norm(spoken);
        return q.matches(".*(?:что (?:ты )?помнишь|что (?:ты )?знаешь обо мне|как меня зовут|кто я|мои предпочтения|мои интересы|кто с тобой говорит|who am i|what do you remember|what s my name|what is my name|who is speaking|my interests).*");
    }
    static boolean sharedRequest(String spoken){
        return Recall.norm(spoken).matches(".*(?:для всех|в общую память|общей памяти|для всей семьи|для другого пользователя|for everyone|shared memory|for the whole family|for another user).*");
    }
}
