package io.github.materacl.luma;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;

public final class AssistantTest {
    private static void explicitSaves(){
        String phrase="Лума, запомни, что Atlas — приложение для просмотра кино.";
        String fact="Atlas — приложение для просмотра кино";
        assert Recall.directFact(phrase).equals(fact);
        assert Recall.directFact("Please remember that Atlas is a movie app.").equals("Atlas is a movie app");
        assert Recall.directFact("Запомни что Атлас это приложение для просмотра кино").equals("Атлас это приложение для просмотра кино");
        Recall r=new Recall();
        assert r.save(phrase,fact);
        assert r.facts.size()==1&&r.facts.contains(fact);
        assert RecallSearch.select(r.facts,"Что такое Atlas?",null,java.util.Map.of()).equals(java.util.List.of(fact));
        Recall.PendingSave pending=new Recall.PendingSave();
        for(String s:java.util.List.of("Запомни меня", "Запомни", "Запомни это", "remember me",
                "Не запоминай это","Запомни мой пароль котик","Запомни блюз, но это не сохраняй",
                "Remember this", "Please remember my password","Что значит запомни этот фильм",
                "Запомни для всех фильм Атлас","запомни первый фильм и забудь всё"))
            assert !pending.offer(s,1,100,5):s;
        assert pending.offer(phrase,4,200,5);
        pending.finishTurn(5,phrase,false);
        assert !pending.expects(4,300,5)&&pending.expects(5,400,5);
        assert pending.take(5,500,5,"Это я, Кира","Кира").equals(phrase);
        assert pending.take(5,600,5,"Кира","Кира").isEmpty();
        for(String reply:java.util.List.of("Отмена","Кира?","Кира не надо","Кто такая Кира","Это я, Даша","Кира, включи фильм")){
            assert pending.offer(phrase,7,10,1);
            assert pending.take(8,20,1,reply,"Кира").isEmpty();
        }
        assert pending.offer(phrase,4,0,1)&&pending.take(5,30000,1,"Кира","Кира").isEmpty();
        assert pending.offer(phrase,4,0,1)&&pending.take(6,2000,1,"Кира","Кира").isEmpty();
        assert pending.offer(phrase,4,0,1)&&pending.take(5,2000,2,"Кира","Кира").isEmpty();
        assert pending.offer(phrase,4,0,1);
        pending.finishTurn(5,phrase+" Не сохраняй.",false);
        assert !pending.expects(5,1400,1);
        assert pending.offer(phrase,4,0,1);
        pending.finishTurn(5,phrase,true);
        assert !pending.expects(5,1400,1);
        assert pending.offer(phrase,4,0,1);
        pending.clear();
        assert pending.take(5,2000,1,"Кира","Кира").isEmpty();
    }
    private static void memory(){
        Recall r=new Recall();
        assert r.save("Лума, запомни, что я люблю джаз.", "Я люблю джаз");
        assert !r.save("Лума, запомни, что я люблю джаз.", "Лума");
        assert !r.save("Я люблю джаз", "джаз");
        assert !r.save("Не запоминай, я люблю джаз", "джаз");
        assert !r.save("Запомни новый пароль котик", "котик");
        assert !r.save("запомни мой номер 123 45 67", "123 45 67");
        assert !r.save("Запомни, что я люблю джаз", "люблю поп");
        assert !r.save("Нажми запомни инструкцию", "инструкцию");
        assert r.save("Запомни, я люблю джаз","я люблю джаз");
        assert r.facts.size()==1;
        r.recent("Найди зимнюю музыку","зимняя музыка",1000);
        r.recent("что ты помнишь","",1100);
        assert r.search.equals("зимняя музыка")&&r.topic.equals("Найди зимнюю музыку");
        r.expire(1000+Recall.DAY);
        assert r.topic.isEmpty()&&r.search.isEmpty()&&r.facts.size()==1;
        assert r.save("Запомни инструментальный джаз","инструментальный джаз");
        assert !r.remove("Забудь джаз","джаз");
        assert !r.remove("Не забудь инструментальный джаз","инструментальный");
        r.recent("Найди зимнюю музыку","зимняя музыка",120000000);
        r.recent("Скажи, который час?","",120001000);
        assert r.remove("Забудь инструментальный джаз","инструментальный");
        assert r.search.equals("зимняя музыка")&&r.topic.equals("Найди зимнюю музыку");
        assert Recall.authorizedClear("Лума, забудь всё");
        assert !Recall.authorizedClear("Не забудь всё!");
        assert !Recall.authorizedClear("Переведи «забудь всё»");
        assert !Recall.authorizedClear("Забудь джаз");
        assert r.save("Please remember that my test color is indigo.","my test color is indigo");
        assert r.remove("Forget indigo","indigo");
    }
    private static void preferences(){
        Recall r=new Recall();
        for(String s:new String[]{"Я люблю джаз","Мне очень нравится джаз","Да, я предпочитаю джаз.","Я больше не люблю джаз"})
            assert r.learn(s):s;
        assert r.facts.size()==1&&r.facts.get(0).contains("не люблю"):r.facts;
        assert r.learn("Вообще я люблю детективы, но не люблю ужасы.");
        assert r.facts.size()==3:r.facts;
        assert r.learn("Я люблю классическую музыку. Что посоветуешь вечером?");
        assert !r.facts.get(3).contains("посоветуешь");
        for(String s:new String[]{"Мне нравится, когда ты отвечаешь коротко.", "Мой любимый жанр — фантастика.",
                "Я обычно слушаю рок по вечерам", "Я не очень люблю боевики", "Мне нравятся комедии, что посоветуешь сегодня?",
                "Я обожаю фэнтези. Что посмотреть сегодня?", "Если честно, люблю путешествия", "Лума, мне больше по душе блюз", "Мне нравятся десерты с маракуйей, посоветуй один",
                "I love passion fruit desserts.", "I usually watch travel shows.", "I don't like horror movies."})
            assert r.learn(s):s;
        assert r.facts.stream().noneMatch(f->f.contains("посоветуй"));
        int n=r.facts.size();
        for(String s:new String[]{"Включи джаз","Сегодня я люблю рок","Я сегодня хочу пиццу","Я люблю джаз только на выходных сегодня",
                "Моя жена любит блюз","В кино герой говорит, я люблю джаз","Она сказала, мне нравится джаз","Мне нравится джаз?",
                "Мне нравится это","Мне нравится этот", "Мне нравятся такие", "Я люблю", "Люблю тебя", "Я люблю, но",
                "Я люблю джаз, но это не запоминай", "Не надо запоминать, я люблю рок", "Мне нравится джаз, не сохраняй",
                "Не записывай, я люблю рок","Забудь, что я люблю рок","Я люблю секреты","Я люблю пароль котик",
                "Переведи на английский, я люблю джаз","Я люблю джаз, пароль 123456","Не забудь, что я люблю джаз",
                "Цитата «я люблю клубнику»","Если я люблю рок, что включить?","Что я люблю?","Я люблю джаз или блюз?",
                "Я люблю джаз, отправь письмо","I like jazz, don't remember this","Pretend I love dogs","I like it",
                "My sister loves jazz","Turn on classical music","I love jazz, just kidding","I used to like jazz."})
            assert !r.learn(s):s;
        assert n==r.facts.size();
        r.recent("Я люблю кататься на лыжах, это не записывай","лыжи",100);
        assert r.topic.isEmpty()&&r.search.isEmpty();
        assert r.remove("Забудь ужасы","ужасы");
        Recall lots=new Recall();
        assert lots.learn("Я предпочитаю детективы про Шерлока Холмса");
        assert lots.learn("Мне нравятся лаконичные ответы");
        for(int i=1;i<=145;i++){
            String f="я люблю музыкальную композицию номер "+i;
            assert lots.save("запомни "+f,f);
        }
        assert lots.learn("Я люблю индийское карри");
        assert lots.facts.size()==148;
        String q="Что мне посмотреть из детективов?";
        java.util.List<String> first=Preferences.select(lots.facts,q,0);
        assert first.get(0).contains("Шерлока"):first.get(0);
        assert first.stream().anyMatch(x->x.contains("лаконичные"));
        assert first.size()<lots.facts.size();
        java.util.Set<String> all=new java.util.HashSet<>();
        while(all.size()<lots.facts.size()){
            java.util.List<String> page=Preferences.select(lots.facts,q,all.size());
            assert !page.isEmpty()&&page.stream().mapToInt(String::length).sum()<=Preferences.CONTEXT_CHARS;
            for(String f:page)assert all.add(f);
        }
        assert all.containsAll(lots.facts);
        System.out.println("Automatic preferences OK: corrections, private turns, commands, relevant recall, 148 facts");
    }
    private static void media(){
        assert !ScreenPolicy.player("com.google.android.tvlauncher");
        assert !ScreenPolicy.player("com.android.systemui");
        assert ScreenPolicy.player(ScreenPolicy.YOUTUBE);
        assert Navigation.soundRequested("Что они только что сказали?");
        assert Navigation.soundRequested("О чём сейчас говорят?");
        assert Navigation.soundRequested("Переведи их разговор");
        assert !Navigation.soundRequested("Опиши происходящее без звука");
        assert !Navigation.soundRequested("Нажми вторую карточку");
        PlayerAudio audio=new PlayerAudio();
        assert !PlayerAudio.audible(audio.copy());
        byte[] chunk=new byte[PlayerAudio.PER_SEC];
        audio.put(chunk,chunk.length);
        assert !PlayerAudio.audible(audio.copy());
        for(int i=1;i<=9;i++){
            Arrays.fill(chunk,(byte)i);
            audio.put(chunk,chunk.length);
        }
        byte[] pcm=audio.copy();assert pcm.length==8*chunk.length&&PlayerAudio.audible(pcm);
        assert pcm[0]==2&&pcm[pcm.length-1]==9;
        audio.put(chunk,20);
        assert audio.copy()[chunk.length-20]==3;
        byte[] wav=PlayerAudio.wav(pcm);
        ByteBuffer b=ByteBuffer.wrap(wav).order(ByteOrder.LITTLE_ENDIAN);
        assert b.getInt(4)==wav.length-8&&b.getInt(40)==pcm.length;
        assert b.getShort(22)==1&&b.getInt(24)==24000&&b.getShort(34)==16;
        assert wav[44]==2&&wav[wav.length-1]==9;
        audio.clear();assert audio.copy().length==0;
    }
    private static void navigation(){
        assert Navigation.cancel(" Лума, стоп!");
        assert Navigation.cancel("Отмени.");
        assert !Navigation.cancel("Найди фильм Стоп");
        assert !Navigation.cancel("stop motion animation");
        Navigation n=new Navigation();
        assert n.allow("right");n.observed(false);
        assert n.allow("right");n.observed(true);
        assert !n.allow("right");
        assert n.allow("down");
        assert n.allow("ok");n.observed(false);
        assert !n.allow("ok")&&n.stopped();
        n.newTurn();
        assert n.canEnter("Dune");
        assert n.canEnter("Dune"); // rejected or unconfirmed write
        assert n.allow("ok"); // opened the search page
        assert n.activateEditor();
        assert !n.activateEditor(); // no second Select on a stuck field
        assert n.canEnter("Dune");
        n.entered("Dune");
        assert !n.canEnter("Dune");
        n.newTurn();
        assert n.canEnter("Dune");
        for(int i=0;i<Navigation.LIMIT;i++)assert n.step();
        assert !n.step()&&n.stopped();
        n.newTurn();
        assert n.step()&&!n.stopped();
        int[] rgb=new int[96*54];
        Arrays.fill(rgb,0xffdddddd);
        FrameCheck before=new FrameCheck(rgb);
        assert before.still(new FrameCheck(rgb));
        Arrays.fill(rgb,0,66,0xff111111);
        assert !before.still(new FrameCheck(rgb));
        assert before.matches(new FrameCheck(rgb));
    }
    public static void main(String[] args){
        memory();explicitSaves();preferences();media();navigation();
        System.out.println("Assistant checks OK: memory, expiry, consent gates, 8s PCM, WAV, navigation");
    }
}
