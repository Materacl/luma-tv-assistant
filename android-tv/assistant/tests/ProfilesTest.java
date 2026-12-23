package io.github.materacl.luma;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

public final class ProfilesTest {
    private static double[] sample(double a,double b){
        double[] x=new double[VoiceMatch.SIZE];x[0]=a;x[1]=b;return x;
    }
    private static void voice(){
        double[] alice=VoiceMatch.enroll(new double[][]{sample(1,0),sample(1,.08),sample(1,-.03)});
        assert alice!=null;
        assert VoiceMatch.enroll(new double[][]{sample(1,0),sample(1,.1),sample(0,1)})==null;
        assert VoiceMatch.pick(sample(1,.02),Map.of("Ира",alice,"Юра",sample(.03,1))).equals("Ира");
        assert VoiceMatch.pick(sample(1,1),Map.of("Ира",alice,"Юра",sample(.03,1))).isEmpty();
        assert VoiceMatch.pick(sample(0,1),Map.of("Ира",alice)).isEmpty();
        assert VoiceMatch.pick(sample(Double.NaN,1),Map.of("Ира",alice)).isEmpty();
        assert VoiceMatch.pick(null,Map.of("Ира",alice)).isEmpty();
        // A short sample needs higher similarity. Don't lower confidence just because it is short.
        assert VoiceMatch.pick(sample(.66,.75),Map.of("Ира",alice),true).isEmpty();
        assert VoiceMatch.pick(sample(1,.02),Map.of("Ира",alice),true).equals("Ира");
        VoiceMatch.Audio shortClip=new VoiceMatch.Audio();
        shortClip.add(new byte[32*3000]);
        shortClip.transcript(true,350,1200);
        assert shortClip.utterance().length==1400*32;
        shortClip.transcript(true,1150,2400);
        assert shortClip.utterance().length==1400*32;
        shortClip.close();
        VoiceMatch.Audio a=new VoiceMatch.Audio();
        for(int i=0;i<460;i++){
            byte[] pcm=new byte[1280];Arrays.fill(pcm,(byte)i);a.add(pcm);
        }
        a.transcript(true,15000,15400);assert a.utterance()==null;
        a.transcript(false,15500,18000);
        byte[] pcm=a.utterance();
        assert pcm.length==3380*32&&pcm[0]==(byte)370&&pcm[pcm.length-1]==(byte)454;
        a.transcript(true,0,3200);assert a.utterance()==null;
        a.close();assert a.utterance()==null;
        VoiceMatch.Audio first=new VoiceMatch.Audio();
        first.add(new byte[32*6400]);
        first.transcript(true,1000,1200);
        first.transcript(false,3000,3200);
        assert first.utterance().length==3400*32;
        first.transcript(true,3300,4900);
        assert first.utterance().length==1900*32;
        first.close();
    }
    private static void commands(){
        for(String s:List.of("Поменяй профиль в Ютубе на второй","Лума переключи на аккаунт Мама",
                "Смени пользователя","Выбери профиль Папа","Открой список профилей YouTube","Switch YouTube account to Sam"))
            assert YouTubeProfiles.safeRequest(s,false):s;
        for(String s:List.of("Не переключай профиль","Добавь аккаунт","удали пользователя","Выйди из аккаунта",
                "Поменяй профиль Android","Смени профиль и введи PIN","Переключи на гостя","Выбери профиль с паролем",
                "Switch profile and sign out","Что за фильм?","открой настройки аккаунта"))
            assert !YouTubeProfiles.safeRequest(s,false):s;
        assert YouTubeProfiles.safeRequest("Второй",true);
        assert !YouTubeProfiles.safeRequest("Второй",false);
        assert YouTubeProfiles.own("Лума, переключи Ютуб на мой профиль");
        assert !YouTubeProfiles.own("Не переключай на мой профиль");
        assert !YouTubeProfiles.request("Включи видео на текущем профиле");
        assert YouTubeProfiles.playback("Поставь Вивальди",true);
        assert !YouTubeProfiles.playback("Поставь на паузу",true);
        for(String s:List.of("Поставь на паузу видео","Открой Кинопоиск","Найди видео про котов",
                "Включи видео на профиле Дмитрий","Не включай ролик","Включи звук","Включи музыку без смены профиля"))
            assert !YouTubeProfiles.playback(s):s;
        for(String s:List.of("Включи рождественскую музыку","Включи видео на YouTube","Запусти второй ролик","Play a music video"))
            assert YouTubeProfiles.playback(s):s;
    }
    private static void picker(){
        List<String> list=List.of("Папа","Мама","Ирина");
        String q="Переключи профиль YouTube на второй";
        YouTubeProfiles p=new YouTubeProfiles();
        p.reset();p.observed(7);
        assert p.current(7)&&!p.current(6);
        assert p.mayConfirm("avatar",q,"Аватар",List.of(),"","");
        p.sent("avatar","Аватар");assert !p.current(7);
        p.observed(8);
        assert !p.mayConfirm("avatar",q,"Аватар",List.of(),"","");
        assert p.mayConfirm("picker",q,"Сменить аккаунт",List.of(),"Сменить аккаунт","");
        p.sent("picker","Сменить аккаунт");p.observed(9);
        for(String label:List.of("Выйти из аккаунта","Добавить аккаунт","Войти","Управление аккаунтами","Гость",
                "Удалить","PIN-код","🔒 Мама","Add account","Remove account","Sign out","familу@example.org","Настройки")){
            assert YouTubeProfiles.unsafe(label):label;
            assert !p.mayConfirm("choose",q,label,List.of("Папа",label),"",""):label;
            assert !p.mayConfirm("choose",q,"Мама",list,label,""):label;
        }
        assert !p.mayConfirm("choose",q,"Папа",list,"","");
        assert !p.mayConfirm("choose",q,"Мама",list,"Папа","");
        assert p.mayConfirm("choose",q,"Мама",list,"Мама","");
        p.sent("choose","Мама");p.observed(10);
        assert !p.mayConfirm("choose",q,"Мама",list,"Мама","");
        assert !p.canMove("back")&&p.canMove("left");
        assert !p.confirmActive(q,"Папа",list,"")&&!p.verified();
        assert p.confirmActive(q,"Мама",list,"")&&p.verified();
        p.reset();p.observed(11);
        assert p.mayConfirm("choose","Включи музыку","Мама",list,"","Мама");
        assert !p.mayConfirm("choose","Включи музыку","Ирина",list,"","Мама");
        assert !p.mayConfirm("choose","Включи музыку","Мама",list,"","");
        assert !YouTubeProfiles.matches("Выбери профиль Ира","Ира",List.of("Ира","Ира"));
        assert !YouTubeProfiles.matches("Выбери профиль Ира","Ира",List.of("Ира","Ира Петрова"));
        assert YouTubeProfiles.matches("Выбери профиль Ира","Ира Петрова",List.of("Ира Петрова","Иван"));
        assert !YouTubeProfiles.matches("Выбери любой профиль","Мама",list);
        assert YouTubeProfiles.matches("Смени аккаунт на Маму","Мама",list);
        assert YouTubeProfiles.matches("Переключи на профиль Папы","Папа",list);
        assert YouTubeProfiles.matches("Переключи на профиль номер 3","Ирина",list);
        assert !YouTubeProfiles.matches("Переключи на второй профиль Ирина","Ирина",list);
        int[] pixels=new int[96*54];Arrays.fill(pixels,0xff444444);FrameCheck before=new FrameCheck(pixels);
        Arrays.fill(pixels,200,270,0xffffffff);
        assert !before.still(new FrameCheck(pixels));
        assert !before.railStill(new FrameCheck(pixels));
        Arrays.fill(pixels,0xff444444);
        for(int i=0;i<pixels.length;i++)if(i%96>25)pixels[i]=0xffffffff;
        assert before.railStill(new FrameCheck(pixels));
        assert !before.still(new FrameCheck(pixels));
    }
    private static void people(){
        assert "".equals(People.setupName("Лума, запомни меня!"));
        assert "Саша".equals(People.setupName("Запомни меня, я Саша."));
        assert "Аня".equals(People.setupName("Запомни меня. Меня зовут Аня"));
        assert "".equals(People.setupName("Создай мне профиль Luma"));
        assert "Иван".equals(People.display("меня зовут иван"));
        for(String text:List.of("не запомни меня", "что значит запомни меня", "запомни что я люблю джаз",
                "добавь аккаунт", "создай профиль YouTube", "запомни меня в этом видео", "создай другой аккаунт"))
            assert People.setupName(text)==null:text;
        assert People.nameAllowed("Анна-Мария");
        for(String n:List.of("12", "пин код", "Забудь всё", "a@b.ru", "Удалить", "Иван\nАккаунт"))
            assert !People.nameAllowed(n):n;
        assert !People.validId("Саша")&&People.validId(java.util.UUID.randomUUID().toString());
        People.NamedSession session=new People.NamedSession();
        List<String> users=List.of("Саша","Лена","Анна-Мария","Пётр");
        assert session.selected()==null;
        for(String q:List.of("Это я, Саша!","Лума, меня зовут Саша","Нет, я Саша.","Это Саша",
                "С тобой говорит Саша", "Я же сказал, что я Саша", "Это я, Саша, включи музыку")){
            assert session.introduce(q,users):q;
            assert "Саша".equals(session.selected()):q;
        }
        for(String q:List.of("Как меня зовут?", "Я люблю джаз", "Кто я?", "Я не Лена", "Это Лена?",
                "Найди видео «Я Лена»","Переключи YouTube на профиль Лена", "Запомни меня, я Лена",
                "Лена", "Лума, включи джаз", "Как сказать это я Лена")){
            assert !session.introduce(q,users):q;
            assert "Саша".equals(session.selected()):q;
        }
        assert session.introduce("Это я, Лена", users)&&"Лена".equals(session.selected());
        assert session.introduce("Меня зовут Анна Мария",users)&&"Анна-Мария".equals(session.selected());
        assert session.introduce("Меня зовут Петр",users)&&"Пётр".equals(session.selected());
        assert session.introduce("Меня зовут Иван",users)&&session.selected().isEmpty();
        assert session.introduce("Это я, Пётр",List.of("Пётр","Петр"))&&session.selected().isEmpty();
        session.clear();assert session.selected()==null;
        assert session.answerName("Саша.",users)&&session.selected().equals("Саша");
        assert !session.answerName("Саша?",users)&&!session.answerName("Я не Лена",users);
        assert !session.answerName("Неизвестный",users);
        assert session.answerName("Петр",List.of("Пётр","Петр"))&&session.selected().isEmpty();
        assert session.introduce("I am Alex, remember that I like jazz",List.of("Alex"));
        assert session.selected().equals("Alex");
        Recall alice=new Recall(),bob=new Recall();
        assert alice.save("Запомни, что я люблю джаз", "я люблю джаз");
        assert bob.save("Запомни, что я люблю классику", "я люблю классику");
        alice.recent("Найди зимний джаз","зимний джаз",100);
        assert bob.search.isEmpty()&&!bob.remove("Забудь джаз","джаз");
        assert alice.remove("Забудь джаз","джаз");
        assert bob.facts.size()==1&&bob.facts.get(0).equals("я люблю классику");
    }
    public static void main(String[] args){
        voice();commands();picker();people();
        System.out.println("YouTube and voice profiles OK: selection, focus, stale screen, lockout, ambiguity, voice matching");
    }
}
