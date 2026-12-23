package io.github.materacl.luma;

import java.util.regex.Pattern;

/** Decide from the user's words, never from a model-proposed fact, web page or video. */
final class MemoryScope {
    enum Target { PERSONAL, SHARED, ASK, SKIP }
    private static final String GROUP="(?:для всех|для всей семьи|для нас всех|в общую память|в общей памяти|for everyone|for the whole family|for all of us|in shared memory)";
    private static final String SELF="(?:только для меня|только мне|для меня|в личную память|в мою память|just for me|only for me|for me|in my personal memory)";
    private static final Pattern SAVE_TO=Pattern.compile("(?iu)(?:^| )(?:запомни(?:те)?|запиши в память|сохрани в памяти|remember|memorize) (?:что |that )?("+GROUP+"|"+SELF+")(?: |$)");
    private static final Pattern I=Pattern.compile("(?:^| )(?:я|мне|меня|мо[ийяе]|мою|моим|у меня|лично|i|my|mine|me)(?: |$)");
    private static final Pattern WE=Pattern.compile(
        "^(?:(?:лума|люма|luma|ну|кстати|usually|обычно|всегда|дома) )*"+
        "(?:(?:(?:у нас(?: дома| в семье)?|в нашей семье|мы(?: дома| всей семьей)?|наша семья|все дома|дома у нас) )?"+
        "(?:(?:у нас|все|кино|фильмы|сериалы|музыку|телевизор|мультики|мультфильмы|видео|по вечерам|всегда|обычно|теперь|только|дома|не) )*"+
        "(?:смотрим|слушаем|предпочитаем|используем|выбираем|включаем|читаем|играем|любим|обожаем|пользуемся|ужинаем|завтракаем)|"+
        "(?:у нас(?: дома| в семье)?|в нашей семье|наша семья|все дома) (?:принято|любят|смотрят|используют|любимая|любимый|любимое|любимые|по умолчанию)|"+
        "(?:(?:at home|in our family) )?(?:we|our family|our household|everyone at home) (?:(?:usually|always|now|only|all|don t|do not) )*"+
        "(?:watch|listen|prefer|use|choose|read|play|like|love|enjoy|have|eat|watches|uses|likes|prefers)|our (?:favorite|favourite|default)) .+");
    private static final Pattern MIXED=Pattern.compile(
        "(?:^| )(?:она|он|ее|его|сын|дочь|муж|жена|мама|папа|брат|сестра|he|she|his|her|their|husband|wife|son|daughter|mom|dad|said|сказал[аи]?|просил[аи]?|пишет|цитата|отмени|cancel|stop)(?: |$)");
    private static final Pattern ONCE=Pattern.compile(
        "(?:^| )(?:сейчас|вчера|на этот раз|разок|сегодня|завтра|однажды|временно|в гостях|только сегодня|в этот раз|yesterday|tonight|today|this time|just once|right now|for now|tomorrow)(?: |$)");
    private static final Pattern APP=Pattern.compile(
        "^(?:(?:у нас(?: дома)?|мы|я|дома|обычно|теперь|кино|музыку|фильмы|сериалы|видео) )*(?:смотрим|смотрю|слушаем|слушаю|включаем|используем|использую) (?:.* )?(?:в|через|на|для) .+|"+
        "^(?:we|i) (?:usually |always |now )?(?:use .+ for |watch .+ (?:in|on|using|with) |listen .+ (?:in|on|using|with) ).+");
    static String strip(String fact){
        return fact.replaceFirst("(?iu)^(?:"+GROUP+"|"+SELF+")[, :—–-]+(?:(?:что|that)[, :—–-]+)?","")
            .replaceFirst("(?iu)[, ]+(?:"+GROUP+"|"+SELF+")$","").trim();
    }
    static Target explicit(String words,String fact){
        String q=Recall.norm(words);
        if(fact.isEmpty()||!Recall.validSave(words,fact)||q.matches(".*(?:для другого пользователя|for another user).*"))
            return Target.SKIP;
        java.util.regex.Matcher m=SAVE_TO.matcher(q);
        boolean group=false,self=false;
        if(m.find()){
            group=m.group(1).matches(GROUP);self=!group;
        }
        self|=q.matches(".* (?:только для меня|только мне|only for me|just for me)$");
        group|=q.matches(".* (?:для всех|в общую память|for everyone|for all of us)$");
        if(self&&group)return Target.SKIP;
        if(self)return Target.PERSONAL;
        if(group)return Target.SHARED;
        String body=Recall.norm(fact);
        if(I.matcher(body).find()||!Preferences.extract(fact).isEmpty())return Target.PERSONAL;
        if(automatic(fact))return Target.SHARED;
        return Target.ASK;
    }
    static boolean automatic(String phrase){
        if(!Recall.safe(phrase)||Recall.memoryTalk(phrase)||!Preferences.safeForHousehold(phrase))return false;
        String q=Recall.norm(phrase);
        // Do not share a second clause that might describe someone else.
        String body=phrase.trim().replaceFirst("(?iu)^(?:лума|люма|luma|кстати|ну),\\s*","");
        return !body.contains(",")&&!I.matcher(q).find()&&!ONCE.matcher(q).find()&&!MIXED.matcher(q).find()
            &&WE.matcher(q).matches()&&!q.matches(".* (?:в|на|для|через|это|то|такое|его|ее|in|on|for|it|this|that)$");
    }
    // A later app choice replaces the previous one in the same scope only.
    static int appTopic(String text){
        String q=Recall.norm(text);
        int media=Preferences.topics(q)&3;
        return (media==1||media==2)&&APP.matcher(q).matches()&&!q.matches(".* (?:в выходные|на выходных|в будни|on weekends|at night)$")?media:0;
    }
    // Reserve room for a relevant shared habit even with a full personal ranking.
    // An equivalent personal entry always wins, regardless of its score.
    static java.util.List<String> merge(java.util.List<String> mine,java.util.List<String> common){
        java.util.List<String> merged=new java.util.ArrayList<>();
        java.util.Set<String> keys=new java.util.HashSet<>();
        for(String f:mine)keys.add(Preferences.key(f));
        java.util.List<String> candidates=new java.util.ArrayList<>();
        if(!mine.isEmpty())candidates.add(mine.get(0));
        for(String f:common)if(keys.add(Preferences.key(f))){candidates.add(f);break;}
        candidates.addAll(mine);
        for(String f:common)if(keys.add(Preferences.key(f)))candidates.add(f);
        int used=0;
        for(String f:candidates){
            if(merged.contains(f)||used+f.length()+3>RecallSearch.MAX_CHARS)continue;
            merged.add(f);
            used+=f.length()+3;
            if(merged.size()==RecallSearch.MAX_HITS)break;
        }
        return merged;
    }
    static boolean mediaRequest(String words){
        String q=Recall.norm(words);
        return (Preferences.topics(q)&3)!=0&&!Recall.memoryTalk(words)&&
            q.matches(".*(?:^| )(?:найди|поищи|включи|поставь|посоветуй|покажи|запусти|посмотреть|послушать|play|watch|listen|find|search|show|recommend)(?: |$).*");
    }
    static boolean asksForShared(String phrase){
        return Recall.norm(phrase).matches(".*(?:для всех|для всей семьи|общ(?:ая|ую|ей) памят[ьи]|общие записи|for everyone|for the whole family|household memory|shared memor(?:y|ies)).*");
    }
    static boolean clearShared(String phrase){
        return Recall.norm(phrase).matches("(?:(?:лума|luma|пожалуйста|please) )*(?:очисти (?:всю )?общую память|удали все из общей памяти|забудь все для всех|clear (?:all )?(?:the )?shared memory|forget everything for everyone)");
    }
    static Target answer(String words){
        if(words.contains("?"))return Target.SKIP;
        String q=Recall.norm(words).replaceFirst("^(?:да |yes )","").replaceFirst(" (?:пожалуйста|please)$","");
        if(q.matches(GROUP+"|всем|общая|в общую|всем нам|everyone|shared|share it"))return Target.SHARED;
        if(q.matches(SELF+"|мне|личное|в личную|личная|private|personal|me"))return Target.PERSONAL;
        return Target.SKIP;
    }
    static final class Choice {
        private String request="";
        private int turn;
        private long expires,stamp;
        void offer(String words,int current,long now,long revision){
            request=words;turn=current+1;expires=now+30000;stamp=revision;
        }
        void advance(int next,String words,boolean cancelled){
            if(cancelled||next!=turn||!Recall.norm(words).equals(Recall.norm(request)))clear();
        }
        String take(int current,long now,long revision,String reply){
            if(current!=turn||now>=expires||revision!=stamp||answer(reply)==Target.SKIP)return "";
            String result=request;clear();return result;
        }
        void clear(){request="";}
    }
}
