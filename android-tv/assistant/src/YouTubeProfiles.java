package io.github.materacl.luma;

import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/** A single voice turn may open the YouTube picker and choose at most one saved profile. */
final class YouTubeProfiles {
    private static final Pattern SUBJECT=Pattern.compile(
        "(?:^| )(?:профил[а-я]*|аккаунт[а-я]*|пользовател[а-я]*|учетн[а-я]* запис[а-я]*|profiles?|accounts?|users?)(?: |$)");
    private static final Pattern CHANGE=Pattern.compile(
        "(?:^| )(?:переключ[а-я]*|смени[а-я]*|поменя[а-я]*|выб[ео][а-я]*|выбрать|покаж[а-я]*|откро[а-я]*|перей[а-я]*|включ[а-я]*|постав[а-я]*|запусти[а-я]*|зайди|switch|change|choose|select|open|show|use)(?: |$)");
    private static final Pattern FORBIDDEN=Pattern.compile(
        "(?:^| )(?:войти|войти в аккаунт|вход[а-я]*|авториз[а-я]*|вый[а-я]*|выход[а-я]*|отключ[а-я]*|удал[а-я]*|"+
        "добав[а-я]*|созда[а-я]*|регист[а-я]*|зарегистр[а-я]*|редакт[а-я]*|управлен[а-я]*|настрой[а-я]*|измен[а-я]*|"+
        "сброс[а-я]*|отвя[а-я]*|подключ[а-я]*|гост[а-я]*|без аккаунта|родительск[а-я]*|код[а-я]*|парол[а-я]*|пин[а-я]*|"+
        "куп[иь][а-я]*|оплат[а-я]*|подпис[а-я]*|разреш[а-я]*|подтверд[а-я]*|продолж[а-я]*|отмен[а-я]*|заблокир[а-я]*|"+
        "sign in|sign out|log in|log out|login|logout|remove|delete|add|create|manage|edit|settings|guest|without an account|"+
        "locked|password|pin|passcode|parental|code|confirm|continue|cancel|subscribe|purchase|buy|register)(?: |$)");
    private static final Pattern OTHER=Pattern.compile(
        "(?:^| )(?:android|андроид[а-я]*|google|гугл[а-я]*|системн[а-я]*|кинопоиск[а-я]*|netflix|smarttube|рутуб[а-я]*|rutube)(?: |$)");
    private static final Pattern NEGATIVE=Pattern.compile(
        "(?:^| )(?:не|нет|хватит|отбой|стоп|stop|no|don t|do not|never mind)(?: |$)");
    private static final String[] ORDINAL={
        "", "перв|один|first|one", "втор|два|second|two", "трет|три|third|three", "четверт|четыре|fourth|four",
        "пят|пять|fifth|five","шест|шесть|sixth|six","седьм|семь|seventh|seven","восьм|восемь|eighth|eight",
        "девят|девять|ninth|nine","десят|десять|tenth|ten"
    };
    static final Set<String> MOVES=Set.of("up","down","left","right","back");
    private boolean avatar,picker,chosen;
    private volatile boolean verified;
    private String selected="";
    private int view;

    static boolean mentions(String phrase){return SUBJECT.matcher(Recall.norm(phrase)).find();}
    static boolean request(String phrase){
        String q=Recall.norm(phrase);
        return SUBJECT.matcher(q).find()&&CHANGE.matcher(q).find()&&!keepCurrent(q);
    }
    static boolean keepCurrent(String q){
        return q.matches(".*(?:без смены профиля|не меняй профиль|не переключай профиль|оставь текущий профиль|на текущем профиле|keep (?:this|the current) profile|on (?:this|the current) profile|without switching profiles).*");
    }
    static boolean own(String phrase){
        String s=Recall.norm(phrase);
        return safeRequest(phrase,false)&&s.matches(".*(?:^| )(?:мой профиль|мой аккаунт|на моем профиле|my profile|my account)(?: |$).*");
    }
    static boolean forbiddenRequest(String phrase){
        String q=Recall.norm(phrase);
        return SUBJECT.matcher(q).find()&&FORBIDDEN.matcher(q).find();
    }
    static boolean playback(String phrase){return playback(phrase,false);}
    static boolean playback(String phrase,boolean youtubeAction){
        String s=Recall.norm(phrase);
        if(mentions(s)||NEGATIVE.matcher(s).find()||OTHER.matcher(s).find()
            ||s.matches(".*(?:пауз|громк|тише|звук|субтитр|продолж|перемот|профил|коди|silo|сил[оа] |телевизор|без смены|не меняй|на текущем|без переключения|pause|resume|volume|subtitles|rewind|without switching).*"))return false;
        if(!s.matches(".*(?:^| )(?:включ[а-я]*|запусти[а-я]*|постав[а-я]*|откро[а-я]*|play|start)(?: |$).*"))return false;
        return s.matches(".*(?:ютуб|ютьюб|youtube|you tube|видео|ролик|музык|клип|песн|трек|плейлист|сказк|мульт|концерт|video|music|song|playlist).*")
            ||youtubeAction&&s.matches(".*(?:^| )(?:включи|поставь|запусти|play) .+");
    }
    static boolean safeRequest(String phrase,boolean followUp){
        String q=Recall.norm(phrase);
        if(!ScreenPolicy.validText(phrase)||NEGATIVE.matcher(q).find()||OTHER.matcher(q).find()||FORBIDDEN.matcher(q).find())return false;
        return request(phrase)||followUp&&q.length()<=60&&!q.isEmpty()&&!Navigation.cancel(q);
    }
    static boolean unsafe(String text){
        return text==null||!ScreenPolicy.validText(text)||ScreenPolicy.restricted(text)
            ||FORBIDDEN.matcher(Recall.norm(text)).find()||text.contains("@")||text.contains("🔒");
    }
    private static boolean pickerLabel(String s){
        String q=Recall.norm(s);
        return SUBJECT.matcher(q).find()||q.equals("кто смотрит")||q.equals("who s watching");
    }
    private static boolean contains(String haystack,String needle){
        return !needle.isEmpty()&&(" "+haystack+" ").contains(" "+needle+" ");
    }
    private static boolean named(String q,String word){
        if(contains(q,word))return true;
        if(word.length()<3)return false;
        String stem=word.substring(0,word.length()-1);
        if(word.endsWith("а"))return contains(q,stem+"у")||contains(q,stem+"ы");
        if(word.endsWith("я"))return contains(q,stem+"ю")||contains(q,stem+"и");
        return word.matches(".*[бвгджзклмнпрстфхцчшщ]")&&contains(q,word+"а");
    }
    private static int ordinal(String q){
        int found=0;
        for(String word:q.split(" ")){
            for(int i=1;i<ORDINAL.length;i++){
                if(word.equals(Integer.toString(i))||word.matches("(?:"+ORDINAL[i]+")(?:ый|ой|ий|ю|ую|ая|ого|его|ому|ему|е|ое|ее|я)?")){
                    if(found!=0&&found!=i)return -1;
                    found=i;
                }
            }
        }
        return found;
    }
    /** The model reads the focus ring. The box checks that it matches a unique spoken choice. */
    static boolean matches(String spoken,String focus,List<String> names){
        if(names.isEmpty()||names.size()>24||unsafe(focus))return false;
        String q=Recall.norm(spoken),f=Recall.norm(focus);
        if(f.isEmpty()||pickerLabel(f))return false;
        int target=0,byName=0,byNumber=ordinal(q);
        for(int i=0;i<names.size();i++){
            String label=names.get(i);
            if(unsafe(label))return false;
            String name=Recall.norm(label);
            if(name.isEmpty()||pickerLabel(name))return false;
            if(name.equals(f)){
                if(target!=0)return false;
                target=i+1;
            }
            boolean hit=contains(q,name);
            if(!hit)for(String word:name.split(" ")){
                if(word.length()>2&&named(q,word)){hit=true;break;}
            }
            if(hit){
                if(byName!=0)return false;
                byName=i+1;
            }
        }
        return target>0&&(byName==target||byNumber==target)&&(byName==0||byName==target)
            &&(byNumber==0||byNumber==target);
    }
    static boolean target(String spoken,String focus,List<String> names,String automatic){
        if(automatic.isEmpty())return matches(spoken,focus,names);
        if(unsafe(focus)||!Recall.norm(automatic).equals(Recall.norm(focus)))return false;
        int count=0;
        for(String name:names){
            if(unsafe(name))return false;
            if(Recall.norm(name).equals(Recall.norm(focus)))count++;
        }
        return count==1;
    }
    void reset(){avatar=picker=chosen=verified=false;view=0;selected="";}
    void observed(int id){view=id;}
    boolean current(int id){return id>0&&id==view;}
    boolean canMove(String key){return !verified&&MOVES.contains(key)&&(!chosen||key.equals("left"));}
    boolean hasChosen(){return chosen;}
    boolean verified(){return verified;}
    boolean confirmActive(String spoken,String focus,List<String> names,String automatic){
        if(view==0||unsafe(focus)||!target(spoken,focus,names,automatic))return false;
        if(chosen&&!Recall.norm(focus).equals(selected))return false;
        verified=true;view=0;return true;
    }
    boolean mayConfirm(String action,String spoken,String focus,List<String> names,String nativeFocus,String automatic){
        if(chosen||verified||unsafe(focus)||view==0)return false;
        if(!nativeFocus.isEmpty()&&(unsafe(nativeFocus)||!contains(Recall.norm(nativeFocus),Recall.norm(focus))))return false;
        switch(action){
            case "avatar":return !avatar&&!picker&&names.isEmpty();
            case "picker":return !picker&&pickerLabel(focus)&&names.isEmpty();
            case "choose":return target(spoken,focus,names,automatic);
            default:return false;
        }
    }
    void sent(String action,String focus){
        view=0;
        if(action.equals("avatar"))avatar=true;
        if(action.equals("picker"))picker=true;
        if(action.equals("choose")){chosen=true;selected=Recall.norm(focus);}
    }
}
