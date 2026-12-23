package io.github.materacl.luma;

import java.util.*;
import java.util.regex.Pattern;

/** Only the explicit memory browser uses pagination. Normal turns can have zero hits. */
final class RecallSearch {
    static final int DIM=312,MAX_HITS=5,MAX_CHARS=420;
    private static final Pattern SIMPLE=Pattern.compile("^(?:(?:лума|luma|пожалуйста|please) )*(?:(?:сколько будет|вычисли|посчитай|столица|какая столица|кто такой|в каком году|какая погода|переведи|what is the capital|calculate).*|"+
        "пауза|стоп|поставь на паузу(?: видео)?|продолжай|громче|тише|сделай (?:громче|тише)|включи звук|выключи звук|назад|домой|влево|вправо|вверх|вниз|привет|спасибо|да|нет|ок|pause(?: the video)?|stop|thanks|hello|resume|mute|unmute|volume up|volume down|go home|go back|yes|no|ok)");
    private static final Pattern FOLLOW=Pattern.compile("(?:^| )(?:еще|похож[а-я]*|в прошлый раз|раньше искали|прошл[а-я]* (?:тема|поиск|запрос|разговор)|продолжим|на чем остановились|то же самое|из прошл[а-я]*|то что мы|мы искали|обсуждали|такое же|такой же|то же|предыдущ[а-я]*|опять|another|similar|last time|more like|what we discussed|where were we|what did we search for|last conversation|what did we discuss)(?: |$)");
    private static final Pattern GENERIC=Pattern.compile("(?:^| )(?:посовет[а-я]*|порекоменду[а-я]*|подбери|мо[ие]м? вкус[а-я]*|что мне понравится|как мне нравится|recommend|suggest|my tastes)(?: |$)");
    private static final Pattern NEG=Pattern.compile("(?:^| )(?:не|без|ненавижу|избегаю|никогда|раздражает|терпеть|not|don t|hate|without|dislike)(?: |$)");
    private static final Set<String> FILLER=Set.of("лума","можешь","еще","сегодня","вечером","пожалуй","какой","какая","какие","какое","почему","где","есть","сейчас","предпочитаю","хочу","обычно","больше","мой","мне","под","подбери","тебя","очень","самый","что","посмотреть","послушать","really","would","which","based","recommend","give","idea","enjoy","tastes","personal","with");
    static boolean skip(String phrase){
        String q=Recall.norm(phrase);
        return q.isEmpty()||Preferences.privateTurn(phrase)||Recall.routine(phrase)||SIMPLE.matcher(q).matches();
    }
    static boolean continuation(String phrase){return FOLLOW.matcher(Recall.norm(phrase)).find();}
    static boolean browse(String phrase){
        String q=Recall.norm(phrase);
        return !Preferences.privateTurn(phrase)&&(People.memoryQuestion(phrase)||
            MemoryScope.asksForShared(phrase)&&q.matches(".*(?:что|список|покажи|прочитай|перечисли|what|show|read|list).*")||
            q.matches(".*(?:помнишь|вспомни|мои вкусы|что я люблю|что ты запомнила|список предпочтений|в памяти|мою память|что мы искали|мы обсуждали|what do i like|what do you know about me|remember about me|my preferences|what did we search for|what did we discuss|list my memories).*"));
    }
    static byte[] compress(float[] v){
        if(v.length!=DIM)throw new IllegalArgumentException();
        float max=0;
        for(float x:v)max=Math.max(max,Math.abs(x));
        if(!Float.isFinite(max)||max<1e-8f)throw new IllegalArgumentException();
        byte[] out=new byte[DIM];
        for(int i=0;i<v.length;i++)out[i]=(byte)Math.round(v[i]/max*127f);
        return out;
    }
    static double similarity(byte[] a,byte[] b){
        if(a==null||b==null||a.length!=DIM||b.length!=DIM)return 0;
        int ab=0,aa=0,bb=0;
        for(int i=0;i<DIM;i++){ab+=a[i]*b[i];aa+=a[i]*a[i];bb+=b[i]*b[i];}
        return aa==0||bb==0?0:ab/Math.sqrt((double)aa*bb);
    }
    private static Set<String> terms(String q){
        Set<String> out=new HashSet<>();
        for(String word:q.split(" "))if(word.length()>=3&&!Preferences.COMMON.contains(word)&&!FILLER.contains(word))
            out.add(Preferences.stem(word));
        return out;
    }
    private static final class Hit {
        final String fact;
        final double score;
        final boolean negative;
        final byte[] embedding;
        Hit(String f,double s,byte[] e){
            fact=f;score=s;embedding=e;negative=NEG.matcher(Recall.norm(f)).find();
        }
    }
    static List<String> select(List<String> facts,String question,byte[] query,Map<String,byte[]> vectors){
        if(facts.isEmpty()||skip(question))return List.of();
        String q=Recall.norm(question);
        int topics=Preferences.topics(q);
        boolean broad=topics==0&&GENERIC.matcher(q).find();
        Set<String> wanted=terms(q);
        List<Hit> hits=new ArrayList<>();
        for(int i=facts.size()-1;i>=0;i--){
            String fact=facts.get(i),normalized=Recall.norm(fact);
            int kind=Preferences.topics(normalized);
            boolean same=(kind&topics)!=0,style=Preferences.STYLE.matcher(normalized).find();
            int matches=0;
            if(!wanted.isEmpty())for(String term:terms(normalized))if(wanted.contains(term))matches++;
            byte[] v=vectors.get(fact);
            double similarity=similarity(query,v);
            // Cosine alone must clear the threshold. Conflicting topics need a lexical match.
            if(topics!=0&&kind!=0&&!same&&matches==0&&!style)continue;
            if(!same&&matches==0&&similarity<.66&&!(broad&&kind!=0)&&!style)continue;
            if(style&&!same&&matches==0&&!broad&&topics==0&&similarity<.66)continue;
            double score=(same?3:0)+Math.min(3,matches)*2+Math.max(0,similarity-.42)*6;
            if(same&&MemoryScope.appTopic(fact)!=0)score+=5;
            if(style&&matches==0&&!same)score=.1;
            hits.add(new Hit(fact,score,v));
        }
        // Stable ordering favors the most recently confirmed facts at equal scores.
        hits.sort((a,b)->Double.compare(b.score,a.score));
        List<Hit> kept=new ArrayList<>();
        List<String> result=new ArrayList<>();
        int used=0;
        outer: for(Hit h:hits){
            if(used+h.fact.length()+3>MAX_CHARS)continue;
            for(Hit previous:kept){
                if(Preferences.key(previous.fact).equals(Preferences.key(h.fact))||
                   previous.negative==h.negative&&similarity(previous.embedding,h.embedding)>.965)continue outer;
            }
            kept.add(h);result.add(h.fact);used+=h.fact.length()+3;
            if(result.size()==MAX_HITS)break;
        }
        return result;
    }
}
