package io.github.materacl.luma;

import java.util.Map;
import static java.util.Map.entry;

/** Match only spare remote keys. Never bind typing, navigation or system controls. */
final class Shortcut {
    // Android KeyEvent IDs are stable. Some TV firmware returns an unrelated label
    // for keyCodeToString(183), even when a red button delivered PROG_RED.
    private static final Map<Integer,String> LABELS=Map.ofEntries(
        entry(183,"Red"),entry(184,"Green"),entry(185,"Yellow"),entry(186,"Blue"),
        entry(172,"Guide"),entry(165,"Info"),entry(82,"Menu"),entry(174,"Bookmark"),
        entry(175,"CC"),entry(173,"DVR"),entry(233,"Teletext"),entry(255,"Zoom"),
        entry(232,"Radio"),entry(256,"TV menu"),entry(166,"CH +"),entry(167,"CH −"),
        entry(229,"Last CH"),entry(84,"Search"),entry(85,"Play / Pause"),entry(126,"Play"),
        entry(127,"Pause"),entry(86,"Stop"),entry(87,"Next"),entry(88,"Previous"),
        entry(89,"Rewind"),entry(90,"Fast forward"),entry(130,"REC"),
        entry(222,"Audio"),entry(226,"Media menu"));
    static String label(int code){
        if(code>=131&&code<=142)return "F"+(code-130);
        if(code>=188&&code<=203)return "#"+(code-187);
        if(code>=289&&code<=296)return "Video "+(code-288);
        if(code>=297&&code<=300)return "App "+(code-296);
        if(code>=301&&code<=304)return "Demo "+(code-300);
        return LABELS.getOrDefault(code,"");
    }
    static boolean allowed(int code){return !label(code).isEmpty();}

    // The overlay outlives its launching Activity. One physical press may send
    // several system intents, even to different Activity instances.
    enum Activation { START, STOP, DUPLICATE }
    static final class AssistantButton {
        private long lastSystem=-1000;
        Activation press(long now,boolean system,boolean active){
            if(system){
                if(now-lastSystem<450)return Activation.DUPLICATE;
                lastSystem=now;
            }
            return active?Activation.STOP:Activation.START;
        }
    }

    enum Result { PASS, CONSUME, PICK, LAUNCH }
    private int held=-1;

    Result event(int code,boolean down,boolean repeat,boolean eligible,boolean picking,int assigned){
        if(!down){
            if(code!=held)return Result.PASS;
            held=-1;
            return Result.CONSUME;
        }
        if(repeat)return code==held?Result.CONSUME:Result.PASS;
        if(!eligible||(!picking&&code!=assigned))return Result.PASS;
        held=code;
        return picking?Result.PICK:Result.LAUNCH;
    }
}
