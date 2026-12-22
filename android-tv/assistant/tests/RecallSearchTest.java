package io.github.materacl.luma;

import java.nio.file.*;
import java.util.*;

public final class RecallSearchTest {
    private static int size(List<String> strings){
        return strings.isEmpty()?2:1+strings.stream().mapToInt(s->s.length()+3).sum();
    }
    public static void main(String[] args)throws Exception{
        WordPiece tok=new WordPiece(Files.newInputStream(Path.of(args[0])));
        assert Arrays.equals(tok.encode("Лума, я люблю джаз!"),new long[]{2,36038,1175,16,343,32988,63538,5,3});
        assert tok.encode("Я люблю музыку. ".repeat(100)).length==64;
        String q="Какой фильм мне посмотреть вечером?";
        List<String> facts=new ArrayList<>(List.of("Я люблю детективы со сложным сюжетом","Не люблю фильмы ужасов"));
        for(int i=1;i<=98;i++)facts.add("Мне нравится музыкальная композиция номер "+i);
        List<String> page=Preferences.select(facts,q,0);
        List<String> hits=RecallSearch.select(facts,q,null,Map.of());
        assert hits.size()==2&&hits.containsAll(facts.subList(0,2)):hits;
        System.out.printf("Recall fixture (100 entries): %d/%d chars -> %d/%d chars%n",page.size(),size(page),hits.size(),size(hits));
        for(String text:List.of("Сколько будет семь умножить на восемь?","Который час?","поставь на паузу","Привет","Как устроен реактивный двигатель?","Лума, это не запоминай, я люблю музыку"))
            assert RecallSearch.select(facts,text,null,Map.of()).isEmpty():text;
        List<String> music=RecallSearch.select(facts,"Посоветуй музыку",null,Map.of());
        assert music.size()==5&&size(music)<=RecallSearch.MAX_CHARS;
        Recall r=new Recall();
        assert r.learn("Я люблю джаз");
        assert r.learn("Джаз я больше не люблю");
        assert r.facts.size()==1&&r.facts.get(0).contains("не люблю"):r.facts;
        assert r.learn("Под джаз мне всегда лучше работается.");
        String hint="Громкие звуки меня раздражают";
        assert Preferences.extract(hint,hint).size()==1;
        assert Preferences.extract("Включи на кухне музыку",hint).isEmpty();
        assert Preferences.extract("Она говорит, громкие звуки меня раздражают",hint).isEmpty();
        assert Preferences.extract(hint+", но это не запоминай",hint).isEmpty();
        assert Preferences.extract("Включи мне джаз","Включи мне джаз").isEmpty();
        float[] x=new float[312];x[0]=1;
        byte[] v=RecallSearch.compress(x);
        assert RecallSearch.similarity(v,v)>.999;
        String a="Я предпочитаю прохладу",b="Люблю прохладную погоду",c="Не люблю жару";
        List<String> climate=List.of(a,b,c);
        Map<String,byte[]> cache=Map.of(a,v,b,v,c,v);
        assert RecallSearch.select(climate,"Как мне одеться?",null,cache).isEmpty();
        assert RecallSearch.select(climate,"Как мне одеться?",v,cache).equals(List.of(c,b));
        assert RecallSearch.browse("Что ты обо мне помнишь?");
        assert !RecallSearch.browse("Посоветуй триллер");
        assert !RecallSearch.browse("Это не запоминай, что ты помнишь?");
        r.recent("Лума, подбери детектив на вечер","",500);
        r.recent("Только без жестокости","",5000);
        assert r.topic.equals("подбери детектив на вечер · Только без жестокости"):r.topic;
        r.recent("Найди ещё похожее","",5100);
        assert r.topic.contains("детектив");
        r.expire(Recall.DAY+6000);assert r.topic.isEmpty();
        assert RecallSearch.continuation("Найди ещё похожее");
        assert !RecallSearch.continuation("Посоветуй музыку");
        assert RecallSearch.select(climate,"Сколько будет два плюс два?",v,cache).isEmpty();
        assert RecallSearch.select(climate,"Это не запоминай",v,cache).isEmpty();
    }
}
