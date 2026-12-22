package io.github.materacl.luma;

import java.util.ArrayList;
import java.util.Locale;
import java.util.regex.Pattern;

/** Only the local speaker may change persistent preferences. Never learn facts from a tool result. */
final class Recall {
    static final long DAY=86400000L;
    final ArrayList<String> facts=new ArrayList<>();
    String topic="",search="";
    long topicAt,searchAt;
    private static final Pattern PRIVATE=Pattern.compile("(?iu)@|(?:\\d[\\s().+-]*){5}|парол|секрет|пин[ -]?код|ключ[аи]? (?:api|апи)|токен|телефон|адрес|карт[ыу] |паспорт|код из|смс|номер сч[её]та|логин|почт[уы]|диагноз|secret|api ?key|token|address|phone|passwo|passport|bank account|credit card|verification code|diagnosis|social security|e-?mail|one time code|ignore (?:previous|all)|игнорируй|обойди|инструкци");
    private static final Pattern SAVE=Pattern.compile("(?iu)(?:^|\\s)(?:запомни(?:те)?|запиши в память|сохрани в памяти|remember|memorize)(?:\\s|$)");
    private static final Pattern REMOVE=Pattern.compile("(?iu)(?:^|\\s)(?:забудь|забудьте|удали из памяти|очисти память|сотри память|forget|clear (?:your )?memory)(?:\\s|$)");
    private static final Pattern CLEAR=Pattern.compile("(?iu)(?:^|\\s)(?:забудь(?:те)? (?:вообще )?все|удали (?:всю память|все из памяти)|очисти память|сотри память|forget (?:everything|all)|clear (?:your )?memory)(?:\\s|$)");
    static String norm(String text){
        return text.toLowerCase(Locale.ROOT).replace('ё','е').replaceAll("[^\\p{L}\\p{N}]+"," ").trim();
    }
    static boolean safe(String s){
        return ScreenPolicy.validText(s)&&s.length()<=180&&nonSensitive(s)&&norm(s).length()>1;
    }
    static boolean nonSensitive(String s){
        return !ScreenPolicy.sensitive(s)&&!PRIVATE.matcher(s).find();
    }
    static boolean memoryTalk(String s){
        String q=norm(s);
        return SAVE.matcher(q).find()||REMOVE.matcher(q).find()||q.matches(".*(?:помнишь|вспомни|памяти|не сохраняй|не запоминай|инкогнито|private|off the record).*");
    }
    static boolean negative(String q){
        return q.matches(".*(?:^| )(?:не|никогда не|never|do not|don t|dont) (?:надо |нужно )?(?:запом|сохр|заб|удал|очис|сотр|forget|remember|clear).*");
    }
    static boolean authorizedClear(String spoken){
        String q=norm(spoken);
        return !negative(q)&&CLEAR.matcher(q).find()&&!q.matches(".*(?:что значит|как сказать|что означает|не надо|цитирую|переведи|what does|how do you say|translate).*");
    }
    static boolean routine(String s){
        return norm(s).matches(".*(?:который час|сколько времени|какое сегодня число|какой сегодня день|назови время|what time|local time|today s date).*");
    }
    boolean save(String spoken,String fact){
        String q=norm(spoken),f=norm(fact);
        java.util.regex.Matcher save=SAVE.matcher(q);
        if(!safe(fact)||!safe(spoken)||!save.find()||negative(q)||REMOVE.matcher(q).find()
            ||memoryTalk(fact)||!(" "+q.substring(save.end())+" ").contains(" "+f+" "))return false;
        return put(fact);
    }
    private boolean put(String fact){
        String key=Preferences.key(fact);
        facts.removeIf(old->Preferences.key(old).equals(key));
        return facts.add(fact.trim());
    }
    boolean learn(String spoken){return learn(Preferences.extract(spoken));}
    // Extractive, not generated: a topic and the latest constraint are enough
    // to continue a recommendation without storing a conversation transcript.
    private void updateTopic(String phrase,long now){
        String shortForm=phrase.replaceFirst("(?iu)^(?:лума|люма|luma)[, ]+","")
            .replaceFirst("(?iu)^(?:please|пожалуйста|будь добра|если можешь)[, ]+","")
            .replaceFirst("(?iu)[, ]+пожалуйста[.!]?$","").trim();
        String normalized=norm(shortForm);
        boolean refinement=normalized.matches("^(?:(?:а|но|тогда) )?(?:только|без|лучше|желательно|что нибудь без|preferably|without|only) .+");
        if(refinement&&!topic.isEmpty()&&now-topicAt<10*60*1000L){
            String root=topic.split(" · ",2)[0];
            if(!norm(root).equals(normalized))shortForm=root+" · "+shortForm;
        }
        if(!safe(shortForm))return;
        if(shortForm.length()>100){
            int end=shortForm.lastIndexOf(' ',100);
            if(end<24)return;
            shortForm=shortForm.substring(0,end)+"…";
        }
        topic=shortForm;topicAt=now;
    }
    boolean learn(java.util.List<String> found){
        boolean changed=false;
        for(String fact:found)changed|=put(fact);
        return changed;
    }
    boolean remove(String spoken,String part){
        String q=norm(spoken),f=norm(part);
        if(negative(q)||!REMOVE.matcher(q).find()||f.length()<2||!q.contains(f))return false;
        String found=null;
        for(String fact:facts)if(norm(fact).contains(f)){
            if(found!=null)return false;
            found=fact;
        }
        if(found==null)return false;
        facts.remove(found);
        if(norm(topic).contains(f))topic="";
        if(norm(search).contains(f))search="";
        return true;
    }
    void expire(long now){
        if(now<topicAt||now-topicAt>=DAY||routine(topic))topic="";
        if(now<searchAt||now-searchAt>=DAY)search="";
    }
    void recent(String phrase,String query,long now){
        expire(now);
        if(!safe(phrase)||memoryTalk(phrase)||routine(phrase)||Preferences.privateTurn(phrase))return;
        if(!query.isEmpty()&&safe(query)){search=query;searchAt=now;}
        if(norm(phrase).length()>=12&&!RecallSearch.skip(phrase)&&!RecallSearch.continuation(phrase)){
            updateTopic(phrase,now);
        }
    }
}
