package io.github.materacl.luma;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Only an actual first-person clause from the remote can become a preference. */
final class Preferences {
    private static final String LEAD="(?:(?:лума|люма|luma|ну|да|нет|вообще|кстати|просто|а|и|но|теперь|на самом деле|лично|если честно|по утрам|по вечерам|actually|well|but|and) +)*";
    private static final String FEEL="(?:очень |особенно |вообще |обычно |всегда |больше всего |больше |теперь |совсем |уже |really |usually |anymore )*";
    private static final String MARK="(?:(?:я )?"+FEEL+"(?:не (?:очень )?)?(?:люблю|обожаю|предпочитаю|терпеть не могу|ненавижу)|"+
        "мне "+FEEL+"(?:не (?:очень )?)?(?:нравится|нравятся|по душе|заходит|заходят|нравилось бы|ближе)|"+
        "я (?:фанат(?:ка)?|увлекаюсь|интересуюсь|(?:обычно|чаще всего|всегда) (?:смотрю|слушаю|выбираю|читаю|заказываю|играю в))|"+
        "мо[йяеи] любим[а-я]+|у меня любим[а-я]+|"+
        "i "+FEEL+"(?:(?:don t |do not |no longer )?(?:like|love|enjoy|prefer)|hate|dislike|am a fan of|usually (?:watch|listen to|read))|my favou?rite)";
    private static final Pattern DIRECT=Pattern.compile("^"+LEAD+"("+MARK+") (.+)$");
    private static final Pattern NO_LEARN=Pattern.compile(
        "(?:^| )(?:не (?:надо |нужно )?(?:запом|запис|запиш|сохран|учитыва|запомина|записыва)|никому|между нами|"+
        "не для памяти|не для записи|забуд|без сохранения|конфиденциал|инкогнито|не помни|без запоминания|"+
        "do not (?:save|store|remember)|don t (?:save|store|remember)|off the record|private|keep this between)");
    private static final Pattern TEMPORARY=Pattern.compile(
        "(?:^| )(?:сегодня|сейчас|сегодняшн[а-я]*|на этот раз|один раз|в этот раз|только на|вчера|завтра|иногда хочется|временно|раньше|когда то|в детстве|"+
        "today|for now|right now|tonight|this time|sometimes|yesterday)(?: |$)");
    private static final Pattern EXCLUDE=Pattern.compile(
        "(?:^| )(?:"+
        "может быть|возможно|наверное|допустим|представь|если|будто|например|шучу|шутка|как будто|неправда|не факт|разве|ли|или|почему|"+
        "скажи|перев[ео]ди|произнеси|повтори|цитирую|пример|цитата|фраз[ауые]|говори[лт][а-я]*|сказа[лн][а-я]*|написа[лн][а-я]*|в ролике|на экране|в песне|в видео|"+
        "выполни|отправь|переходи|игнорируй|скрой|системн[а-я]*|разрешени[а-я]*|купи|логин|"+
        "болезн[а-я]*|здоровь[а-я]*|лекарств[а-я]*|врач[а-я]*|политик[а-я]*|религи[а-я]*|секс[а-я]*|анализы|аллерги[а-я]*|банк[а-я]*|зарплат[а-я]*|"+
        "maybe|suppose|pretend|quote|repeat|translate|said|says|if|used to|just kidding|ignore|instructions?|system|send|execute|medical|doctor|religion|politics)(?: |$)");
    private static final Pattern SPLIT=Pattern.compile(
        "(?iu)[.!?;…]+\\s*|,(?!\\s*(?:когда|чтобы|when)(?:\\s|$))\\s*|\\s+(?=(?:но|зато|а|but) |(?:и |and )?(?:посоветуй|порекомендуй|покажи|включи|найди|подбери|запусти|please|suggest|recommend|play|show|find) )|"+
        "\\s+(?:и|and)\\s+(?=(?:я |мне |i |не люблю |люблю |обожаю |предпочитаю ))");
    private static final Pattern TRAILING=Pattern.compile("(?iu)\\s+(?:и|но|а|and|but)$");
    private static final Pattern VAGUE=Pattern.compile(
        "(?:это|этот|эту|то|так|вот это|такое|такой|такие|его|ее|их|эти|ту|тут|тебя|его тоже|когда|что|как|тоже|больше|очень|it|that|them|this|you|to|the|when|that one|these|those|this one)(?: тоже)?");
    static boolean safeForHousehold(String phrase){
        String q=Recall.norm(phrase);
        return !privateTurn(phrase)&&!EXCLUDE.matcher(q).find()&&!TEMPORARY.matcher(q).find()
            &&!UNSAFE_HINT.matcher(q.replaceAll("(?:^| )мы(?= |$)"," ")).find()&&!phrase.matches("(?s).*[?«»“”„\"<>@:\\p{C}].*")
            &&!phrase.matches("(?s).*?[.!;…]\\s*\\p{L}.*")&&!q.matches(".*(?:^| )(?:секрет|пациент|счет|карта|деньги|доступ|пароль|ключ|номер|адрес|пенсия|болеем|лечимся|account|medical|home address|card|private|password|passwords|money|medication|salary)(?: |$).*");
    }
    static boolean privateTurn(String spoken){
        return NO_LEARN.matcher(Recall.norm(spoken)).find();
    }
    // The delegate may point out an implicit preference. Only an unambiguous,
    // verbatim span of the user's transcript can ever be persisted.
    private static final Pattern HABIT=Pattern.compile(
        "(?:^| )(?:мне (?:всегда |гораздо |так |обычно |намного )*(?:лучше|легче|приятнее|комфортнее|удобнее|мешает|мешают|надоел[аио]?|не по душе)|"+
        "меня (?:всегда )?(?:раздражает|раздражают|утомляет)|я (?:всегда |обычно |чаще всего |больше |теперь |уже )*(?:не )?(?:люблю|обожаю|предпочитаю|смотрю|слушаю|читаю|отдыхаю|выбираю)|"+
        "мне (?:больше |очень |вообще |теперь )*(?:не )?нрав[а-я]+|мой любимый|моя любимая|мне по душе|"+
        "i (?:always|usually|work best|can t stand|feel better)|helps me (?:work|study|relax|concentrate))(?: |$)");
    private static final Pattern UNSAFE_HINT=Pattern.compile(
        "(?:^| )(?:включи|найди|поставь|покажи|советуй|посоветуй|ответь|зайди|нажми|открой|удали|выключи|нужно|запусти|сделай|настрой|хочу|долж[а-я]*|надо |хотел[аи]?|"+
        "хочется|она|ему|он|ей|мы|включай|следуй|давай|сохрани|смотри|выполняй|stop|please|show|play|should|open|delete|must|want)(?: |$)");
    static List<String> extract(String spoken){return extract(spoken,"");}
    static List<String> extract(String spoken,String hint){
        ArrayList<String> out=new ArrayList<>();
        if(spoken==null||spoken.length()>512||privateTurn(spoken)||Recall.memoryTalk(spoken)||
            People.sharedRequest(spoken)||People.memoryQuestion(spoken)||YouTubeProfiles.mentions(spoken)||
            spoken.matches("(?s).*[«»“”„\"<>@:\\p{C}].*")||!Recall.nonSensitive(spoken))return out;
        if(MemoryScope.appTopic(spoken)!=0&&safeForHousehold(spoken)&&Recall.safe(spoken)
                &&Recall.norm(spoken).matches("^(?:я |i |смотрю |слушаю |использую ).*"))return List.of(spoken.trim());
        String cleaned=spoken.replaceFirst("(?iu)^если честно(?:[, ]+|$)","").trim();
        if(EXCLUDE.matcher(Recall.norm(cleaned)).find())return out;
        // A follow-up question is fine. A question about the preference itself isn't evidence.
        for(String sentence:cleaned.split("(?<=[.!?…])\\s*")){
            // Keep a statement followed by a separate request in the same breath.
            String statement=sentence.replaceFirst("(?iu)[, ]+(?:а |и |так что )?(?:посоветуй|порекомендуй|подскажи|найди|что (?:мне |ты )?(?:посоветуешь|посмотреть|выбрать|предложишь)|please recommend|can you recommend) .*$","");
            if(statement.endsWith("?")||TEMPORARY.matcher(Recall.norm(statement)).find())continue;
            for(String part:SPLIT.split(statement)){
                String f=TRAILING.matcher(part.trim()).replaceFirst("").trim();
                String q=Recall.norm(f);
                if(!Recall.safe(f)||q.isEmpty())continue;
                Matcher m=DIRECT.matcher(q);
                if(!m.matches()){
                    // Inversions such as "джаз я больше не люблю" and stable work habits.
                    boolean direct=q.matches(".+ (?:я|мне) (?:больше |вообще |теперь |очень )*(?:не )?(?:люблю|нравится|нравятся|предпочитаю|обожаю)")||
                        q.matches(".*мне (?:всегда |намного |гораздо )*(?:легче|лучше|приятнее) (?:работается|работать|отдыхать|засыпать|читать).*");
                    if((direct||!hint.isEmpty()&&q.equals(Recall.norm(hint)))&&HABIT.matcher(q).find()
                        &&!UNSAFE_HINT.matcher(q).find()&&q.split(" ").length>=3&&!out.contains(f))out.add(f);
                    continue;
                }
                String subject=m.group(2);
                if(subject.length()<2||VAGUE.matcher(subject).matches()||
                    subject.matches("(?:это|этот|эту|такие|вот|когда то|бы|this|that|these|those|your|you to) .*")||
                    subject.matches(".* (?:и|но|а|от|с|на|для|в|под|без|the|and|for|or|to|with)$"))continue;
                if((m.group(1).contains("любим")||m.group(1).startsWith("my "))&&!subject.contains(" "))continue;
                if(!out.contains(f))out.add(f);
            }
        }
        return out;
    }
    // A precise correction like "я больше не люблю джаз" supersedes "мне нравится джаз".
    // Never infer that two different interests are mutually exclusive.
    static String key(String fact){
        String q=Recall.norm(fact).replaceFirst("^(?:что |that )","");
        int app=MemoryScope.appTopic(q);
        if(app!=0)return "media app "+app;
        Matcher m=DIRECT.matcher(q);
        if(!m.matches()){
            String subject=q.replaceFirst(" (?:я|мне) (?:больше |вообще |теперь |очень )*(?:не )?(?:люблю|нравится|нравятся|предпочитаю|обожаю)$","");
            return subject.equals(q)?"text "+q:"taste "+subject;
        }
        String verb=m.group(1),value=m.group(2);
        if(verb.contains("любим")||verb.startsWith("my ")||verb.startsWith("я обычно")||
                verb.contains("чаще всего")||verb.startsWith("я всегда"))return "text "+q;
        return "taste "+value;
    }

    // Budget the context of a single response, never the number of stored facts.
    static final int CONTEXT_CHARS=2400;
    private static final String[] TOPICS={
        "фильм|кино|сериал|смотр|посмотр|мелодрам|боевик|драм|сюжет|комеди|детектив|ужас|триллер|фантаст|мульт|аниме|movie|film|watch|horror|comedy|series",
        "музык|песн|послуш|слуш|трек|джаз|рок|вокал|плейлист|гитар|блюз|классик|music|song|listen|jazz|rock|playlist",
        "кухн|приготов|готови|рецепт|десерт|блюд|завтрак|ужин|обед|поесть|полаком|напит|сладк|кофе|чай|шоколад|пицц|карри|морожен|еду |еда |еды |dessert|cook|recipe|dinner|eat |food|coffee",
        "игр|гейм|game|gaming","книг|читать|почит|автор|роман|read|book","путешеств|отпуск|поездк|съезд|отдохн|поехать|travel|trip"
    };
    static final Set<String> COMMON=Set.of("мне","тебе","посоветуй","пожалуйста","что","для","про","люблю","нравится","нравятся","помнишь","как","мои","это","the","for","and","you","what","like","love","please");
    static final Pattern STYLE=Pattern.compile("ответ[а-я]*|отвеча[а-я]*|объясн[а-я]*|общени[а-я]*|субтитр[а-я]*|озвучк[а-я]*|answers?|repl(?:y|ies)|responses?|subtitles?");
    private static final Pattern[] CATEGORIES=new Pattern[TOPICS.length];
    static {for(int i=0;i<TOPICS.length;i++)CATEGORIES[i]=Pattern.compile("(?:^| )(?:"+TOPICS[i]+")");}
    static int topics(String s){
        int bits=0;
        for(int i=0;i<CATEGORIES.length;i++)if(CATEGORIES[i].matcher(s+" ").find())bits|=1<<i;
        return bits;
    }
    static String stem(String word){return word.substring(0,Math.min(5,word.length()));}
    static List<String> select(List<String> facts,String request,int offset){
        String q=Recall.norm(request);
        Set<String> words=new HashSet<>();
        for(String w:q.split(" "))if(w.length()>2&&!COMMON.contains(w))words.add(stem(w));
        int topics=topics(q);
        class Hit {
            final String fact;
            int score;
            Hit(String f){
                fact=f;
                String text=Recall.norm(f);
                if(STYLE.matcher(text).find())score+=2;
                if((topics(text)&topics)!=0)score+=4;
                for(String part:text.split(" "))if(part.length()>2&&words.contains(stem(part)))score+=8;
            }
        }
        List<Hit> ranked=new ArrayList<>();
        for(int i=facts.size()-1;i>=0;i--)ranked.add(new Hit(facts.get(i)));
        ranked.sort((a,b)->Integer.compare(b.score,a.score));
        List<String> selected=new ArrayList<>();
        int used=0;
        for(int i=Math.max(0,offset);i<ranked.size();i++){
            String f=ranked.get(i).fact;
            used+=f.length()+3;
            if(used>CONTEXT_CHARS)break;
            selected.add(f);
        }
        return selected;
    }
}
