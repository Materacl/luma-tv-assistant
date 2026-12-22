package io.github.materacl.luma;

import java.util.Locale;
import java.util.regex.Pattern;

/** Per-request limits, including steps proposed by the model while recovering from a failed action. */
final class Navigation {
    static final int LIMIT=18;
    private static final Pattern AUDIO=Pattern.compile("(?iu)звук|слыш|говор|сказа|сказал|произн|прозвуч|обсуж|разговор|поют|играет|звучит|музык|песн|послуш|прослуш|переве|перевод|реч[ьи]|аудио|реплик|язык|диалог|о ч[её]м|что происходит|что там происходит|sound|listen|hear|speak|said|saying|audio|translate|song|music|what.s happening|what is happening|what did (?:they|he|she|you) (?:just )?say|dialogue|what are they talking about");
    static boolean soundRequested(String q){
        String s=q.toLowerCase(Locale.ROOT);
        return AUDIO.matcher(s).find()&&!s.matches(".*(?:без звука|не слушай|не передавай|не отправляй|только картин|только изображ|только кадр|no audio|no sound|(?:don.t|do not) (?:listen|send|use|capture)|without (?:audio|sound)|picture only|images only).*");
    }
    static boolean cancel(String delta){
        String s=Recall.norm(delta);
        return s.matches("(?:(?:лума|luma|пожалуйста|please) )?(?:стоп|стой|отмени|отмена|перестань|хватит|отбой|не надо|stop|cancel|never mind)(?: пожалуйста| please)?");
    }
    private int total,blocked,repeats;
    private String previous="";
    private boolean unchanged;
    boolean step(){return ++total<=LIMIT;}
    boolean started(){return total!=0;}
    void newTurn(){total=blocked=repeats=0;previous="";unchanged=false;}
    boolean allow(String action){
        if(blocked>=2)return false;
        if(!action.equals(previous)){previous=action;repeats=1;unchanged=false;return true;}
        if(unchanged||action.equals("ok")||action.equals("activate_editor")||action.startsWith("submit")||repeats>=3){blocked++;return false;}
        repeats++;return true;
    }
    // OK may just have opened the search page. Activating its editor is a different step.
    boolean activateEditor(){return allow("activate_editor");}
    // A rejected write must not consume the query for the rest of the turn.
    boolean canEnter(String text){
        if(!previous.equals("submit:"+text))return !stopped();
        blocked++;
        return false;
    }
    void entered(String text){allow("submit:"+text);}
    void observed(boolean noChange){unchanged=noChange;}
    boolean stopped(){return blocked>=2||total>LIMIT;}
}
