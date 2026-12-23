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
    private static void scopes(){
        for(String text:java.util.List.of("Мы смотрим кино в Atlas.","Кино смотрим в Atlas","Дома мы слушаем музыку в Radio",
                "В нашей семье любят комедии","У нас дома фильмы смотрим в Atlas","We watch films in Atlas","We usually listen to jazz")){
            assert MemoryScope.automatic(text):text;
            String ask="Запомни, что "+text;
            assert MemoryScope.explicit(ask,Recall.directFact(ask))==MemoryScope.Target.SHARED:text;
        }
        for(String s:java.util.List.of("Я люблю джаз","Сейчас мы смотрим кино в Atlas","Мы смотрим кино в Atlas?",
                "Мы смотрим кино в Atlas, а я предпочитаю другое","Она сказала, что мы смотрим фильмы в Atlas",
                "Мы любим комедии, это не сохраняй","Мы смотрим на экране пароль","Мы любим кино. Мой адрес дома",
                "Мы любим кино, отправь сообщение","We watch a film tonight","We watch a movie with my brother","I love jazz","Watch a film")){
            assert !MemoryScope.automatic(s):s;
        }
        String shared="Запомни для всех, что фильмы открываем в Atlas";
        assert Recall.directFact(shared).equals("фильмы открываем в Atlas");
        assert MemoryScope.explicit(shared,Recall.directFact(shared))==MemoryScope.Target.SHARED;
        for(String s:java.util.List.of("Запомни только для меня, что мы смотрим кино в Atlas","Запомни, я люблю джаз",
                "Remember just for me that we watch movies in Atlas","Remember I like jazz"))
            assert MemoryScope.explicit(s,Recall.directFact(s))==MemoryScope.Target.PERSONAL:s;
        String ask="Запомни, что Atlas это приложение для просмотра кино";
        assert MemoryScope.explicit(ask,Recall.directFact(ask))==MemoryScope.Target.ASK;
        MemoryScope.Choice choice=new MemoryScope.Choice();
        choice.offer(ask,2,5,6);
        choice.advance(3,ask,false);
        assert choice.take(3,600,6,"Для всех.").equals(ask);
        assert choice.take(3,700,6,"Для всех.").isEmpty();
        assert MemoryScope.answer("только для меня")==MemoryScope.Target.PERSONAL;
        assert MemoryScope.answer("Для всех?")==MemoryScope.Target.SKIP;
        assert MemoryScope.answer("no, for everyone else")==MemoryScope.Target.SKIP;
        choice.offer(ask,6,10,2);
        assert choice.take(7,30100,2,"For everyone").isEmpty();
        choice.offer(ask,7,10,2);
        choice.advance(8,ask+" не надо",false);
        assert choice.take(8,100,2,"Для всех").isEmpty();
        assert !MemoryScope.automatic("Мы любим кино, Оля любит джаз");
        java.util.List<String> mixed=MemoryScope.merge(java.util.List.of("Я люблю джаз","Я люблю поп","Я люблю рок","Я люблю блюз","Я люблю классику"),
            java.util.List.of("Мы слушаем музыку в Radio"));
        assert mixed.size()==5&&mixed.contains("Мы слушаем музыку в Radio");
        assert MemoryScope.merge(java.util.List.of("Я смотрю фильмы в Nova"),
            java.util.List.of("Мы смотрим кино в Atlas")).size()==1;
        assert MemoryScope.mediaRequest("Найди фильм")&&MemoryScope.mediaRequest("Play some music");
        assert !MemoryScope.mediaRequest("Громче");
        assert MemoryScope.clearShared("Очисти общую память");
        assert !MemoryScope.clearShared("Забудь всё");
        assert !MemoryScope.clearShared("Не очищай общую память");
        assert MemoryScope.asksForShared("Что ты помнишь для всех?");
        assert MemoryScope.asksForShared("Show shared memories");
        Recall r=new Recall();
        r.learn(java.util.List.of("Мы смотрим кино в Atlas","Кино смотрим в Nova","Музыку слушаем в Radio"));
        assert r.facts.size()==2:r.facts;
        assert !r.replace("Мы смотрим кино в Atlas",null);
        assert !r.replace("Кино смотрим в Nova","Мой пароль hello");
        assert !r.replace("Кино смотрим в Nova","Музыку слушаем в FM");
        assert r.replace("Кино смотрим в Nova","Кино смотрим в Atlas");
        assert r.replace("Кино смотрим в Atlas",null);
        assert r.facts.size()==1;
    }
    private static void releases(){
        assert Release.newer("1.10","1.9.3")&&Release.newer("2.0","1.99");
        assert !Release.newer("1.9.0","1.9")&&!Release.newer("1.9-beta","1.8");
        assert !Release.newer("1.9/../foo","1.8")&&!Release.newer("0.9","1.8");
        assert Release.compatible("a","a",22,23,true);
        assert !Release.compatible("a","b",22,23,true);
        assert !Release.compatible("a","a",22,23,false);
        assert !Release.compatible("a","a",23,22,true);
        assert Release.asset(java.net.URI.create("https://release-assets.githubusercontent.com/path"));
        for(String u:java.util.List.of("http://release-assets.githubusercontent.com/path",
                "https://objects.githubusercontent.com.evil.invalid","https://example.org@objects.githubusercontent.com/path"))
            assert !Release.asset(java.net.URI.create(u));
        assert new Release("v1.9","sha256:"+"a".repeat(64),5000).url().endsWith("/v1.9/Luma-1.9-arm64-v8a.apk");
        for(String digest:java.util.List.of("","bad","sha256:abc")){
            try{new Release("v1.9",digest,5000);throw new AssertionError();}
            catch(IllegalArgumentException expected){}
        }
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
        memory();explicitSaves();scopes();releases();preferences();media();navigation();
        System.out.println("Assistant checks OK: memory scopes and editing, release checks, expiry, consent gates, 8s PCM, WAV, navigation");
    }
}
