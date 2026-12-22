package io.github.materacl.luma;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.media.AudioRecord;
import android.os.*;
import android.speech.tts.TextToSpeech;
import android.view.*;
import android.widget.*;
import java.util.*;

/** A local conversation with the same orb as the assistant. No Live client is active for enrollment. */
public final class SpeakerSetup extends Activity {
    private static final String[] PHRASES={
        "Сегодня вечером я хочу посмотреть новое видео о путешествиях по нашей стране.",
        "Пожалуйста, найди спокойную музыку для семейного ужина в выходной день.",
        "После работы мы любим смотреть интересные фильмы и слушать любимые песни вместе."
    };
    private final double[][] samples=new double[VoiceMatch.SAMPLES][];
    private String name="",seed="",legacy;
    private volatile int generation;
    private boolean running,direct;
    private Speech dictation;
    private TextToSpeech prompts;
    private boolean voiceReady;
    private String pendingPrompt="";
    private LumaSheet sheet;
    private ProgressBar progress;
    static void open(Context ctx,String seed){
        Intent i=new Intent(ctx,SpeakerSetup.class).putExtra("create",true).putExtra("name",seed);
        if(!(ctx instanceof Activity))i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        ctx.startActivity(i);
    }
    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        sheet=new LumaSheet(this);setContentView(sheet);
        direct=getIntent().getBooleanExtra("create",false);
        String preset=getIntent().getStringExtra("name");
        if(People.nameAllowed(preset))seed=preset;
        getOnBackInvokedDispatcher().registerOnBackInvokedCallback(0,sheet::back);
        if(direct)prompts=new TextToSpeech(this,status->{
            if(status!=TextToSpeech.SUCCESS||prompts==null||isFinishing())return;
            if(prompts.setLanguage(new Locale("ru"))>=0&&prompts.getVoice()!=null
                    &&!prompts.getVoice().isNetworkConnectionRequired()){
                voiceReady=true;
                if(!running&&!pendingPrompt.isEmpty()&&hasWindowFocus())speak(pendingPrompt);
            }
        });
        if(direct)consent();else menu();
    }
    private void speak(String sentence){
        pendingPrompt=running?"":sentence;
        if(prompts==null)return;
        prompts.stop();
        if(!running&&voiceReady)prompts.speak(sentence,TextToSpeech.QUEUE_FLUSH,null,"step");
    }
    private void exit(){
        clear();
        if(direct||isFinishing())finish();else menu();
    }
    private void page(String title,String message,String body){
        page(title,message,body,this::exit);
    }
    private void page(String title,String message,String body,Runnable back){
        speak(message);sheet.page(title,message,body,back);
    }
    private void button(String text,Runnable op){
        if(text.equals("Удалить")||text.startsWith("Очистить"))sheet.danger(text,op);
        else sheet.action(text,op);
    }
    private EditText field(String hint,String value){return sheet.field(hint,value);}
    private void clear(){
        generation++;running=false;
        if(dictation!=null){dictation.cancel();dictation=null;}
        for(int i=0;i<samples.length;i++){
            if(samples[i]!=null)Arrays.fill(samples[i],0);
            samples[i]=null;
        }
    }
    private void notice(String message){
        clear();page("Профиль",message,"Изменить настройки можно в разделе «Пользователи Luma».");
        button("Готово",this::exit);
    }
    private void menu(){menu(0);}
    private void menu(int focus){
        clear();name="";seed="";legacy=null;
        List<String> list;
        try{list=VoiceProfiles.names(this);}
        catch(Exception e){direct=true;notice("Хранилище голосов недоступно.");return;}
        boolean enabled=VoiceProfiles.enabled(this);
        sheet.page("Настройки Luma","Пользователи Luma",list.isEmpty()?
            "Создай профиль, чтобы я узнавала твой голос, помнила предпочтения и выбирала твой профиль YouTube.":"",this::finish);
        sheet.focus(focus);
        sheet.link("add","Создать профиль","",this::consent);
        if(!list.isEmpty()){
            sheet.toggle("mic","Распознавание голоса",enabled,()->{VoiceProfiles.enable(this,!enabled);menu(1);});
            sheet.link("user","Выбор по имени",VoiceProfiles.trustNames(this)?"Вкл.":"Выкл.",this::nameOptions);
            sheet.divider();
            for(String user:list)sheet.link("user",user,"",()->manage(user));
            sheet.divider();
            sheet.danger("Удалить все профили",()->remove(null));
        }
        button("Назад",this::finish);
    }
    private void nameOptions(){
        boolean enabled=VoiceProfiles.trustNames(this);
        Runnable back=()->menu(2);
        sheet.page("Пользователи Luma","Выбор по имени",
            "Если включить, любой с пультом сможет сказать «Это я, Саша» и получить доступ к памяти и YouTube указанного профиля до конца разговора. Выбор доступен при включённом распознавании.",back);
        sheet.action(enabled?"Выключить":"Разрешить выбор по имени",()->{
            VoiceProfiles.trustNames(this,!enabled);back.run();
        });
        sheet.action("Назад",back);
    }
    private void manage(String user){
        try{
            VoiceProfiles.Person p=VoiceProfiles.find(this,user);
            if(p==null){menu();return;}
            if(!p.personal()){
                page("Привязка YouTube",user,"Этот голос пока используется только в YouTube. Владелец может создать личный профиль из существующего образца.");
                button("Подключить память",()->{legacy=user;seed=People.nameAllowed(user)?user:"";consent();});
            }else{
                page("Пользователь",user,p.youtube.isEmpty()?"YouTube не привязан.":"Профиль YouTube · "+p.youtube);
                button("YouTube",()->youtube(user,p.youtube));
                button("Память",()->personalMemory(p));
            }
            button("Удалить",()->remove(user));button("Назад",this::menu);
        }catch(Exception e){notice("Не удалось открыть профиль.");}
    }
    private void personalMemory(VoiceProfiles.Person p){
        boolean enabled=getSharedPreferences("voice",0).getBoolean("memory",true);
        page("Память  ·  "+p.name,p.automatic?"Автозапоминание включено":"Только по просьбе",
            (enabled?"":"Память всех профилей приостановлена в настройках Luma. ")+
            "Я могу узнавать твои вкусы из разговора. Чтобы пропустить фразу, скажи «Это не запоминай». Выключение сохраняет прежние записи.",()->manage(p.name));
        button(p.automatic?"Отключить авто":"Включить авто",()->{
            try{
                if(VoiceProfiles.automatic(this,p,!p.automatic))personalMemory(VoiceProfiles.find(this,p.name));
                else notice("Не удалось обновить настройки.");
            }catch(Exception e){notice("Не удалось открыть профиль.");}
        });
        button("Очистить память",()->{
            page("Личная память","Удалить записи «"+p.name+"»?","Голос и привязка YouTube сохранятся.",()->personalMemory(p));
            button("Назад",()->personalMemory(p));
            button("Очистить",()->notice(Memory.erase(this,p.id)?"Память очищена.":"Не удалось очистить память."));
        });
        button("Назад",()->manage(p.name));
    }
    private void remove(String profile){
        Runnable back=profile==null?this::menu:()->manage(profile);
        page("Удаление",profile==null?"Удалить всех пользователей Luma?":"Удалить «"+profile+"»?",
            "Голосовые признаки и личная память будут удалены с устройства. Аккаунты YouTube сохранятся.",back);
        button("Отмена",back);
        button("Удалить",()->{
            try{if(profile==null?VoiceProfiles.erase(this):VoiceProfiles.remove(this,profile))menu();
                else notice("Не удалось удалить профиль.");}
            catch(Exception e){notice("Не удалось удалить профиль.");}
        });
    }
    private void youtube(String user,String current){
        page("Сервисы","Как называется твой профиль YouTube?",
            "Укажи имя из списка «Кто смотрит?». Для отключения привязки оставь поле пустым.",direct?this::exit:()->manage(user));
        EditText value=field("Имя профиля YouTube",current);
        button("Сохранить",()->{
            try{
                if(VoiceProfiles.link(this,user,value.getText().toString().trim()))notice("Привязка обновлена.");
                else sheet.error(value,"Нужно имя без почты и PIN.");
            }catch(Exception e){notice("Не удалось сохранить привязку.");}
        });
        button("Назад",sheet::back);
    }
    private void consent(){
        page("Личный профиль","Буду узнавать твой голос и помнить, что тебе нравится.",
            (legacy==null?"После согласия запишем три короткие фразы с пульта. ":"Будет использован твой голос из профиля YouTube «"+legacy+"». ")+
            "Luma шифрует признаки голоса, имя и недавнюю тему. Предпочтения из разговора запоминаются автоматически. Это можно отключить. "+
            "В разговоре GPT-Live получает речь и личный контекст. Сравнение голосов может ошибаться. Регистрируй только себя.");
        button("Согласен, продолжить",()->{
            if(checkSelfPermission(Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED)enterName("");
            else requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO},1);
        });
        button("Отмена",this::exit);
    }
    @Override public void onRequestPermissionsResult(int code,String[] permissions,int[] results){
        super.onRequestPermissionsResult(code,permissions,results);
        if(code==1&&results.length>0&&results[0]==PackageManager.PERMISSION_GRANTED)enterName("");else exit();
    }
    private void enterName(String hint){
        page("Знакомство","Как тебя называть?",hint+"Можешь сказать имя в пульт или ввести его с клавиатуры. YouTube подключим по желанию.");
        EditText input=field("Твоё имя",seed);
        if(seed.isEmpty())button("Сказать имя",this::dictate);
        button("Далее",()->{
            String value=input.getText().toString().trim();
            if(!People.nameAllowed(value)){sheet.error(input,"Нужно короткое имя без цифр или кодов.");return;}
            try{
                List<String> list=VoiceProfiles.names(this);
                if(legacy==null&&list.size()>=12){notice("В Luma уже 12 профилей.");return;}
                for(String s:list)if(!s.equals(legacy)&&Recall.norm(s).equals(Recall.norm(value))){
                    sheet.error(input,"Это имя уже есть. Выбери другое или открой «Пользователи Luma».");return;
                }
            }catch(Exception e){notice("Не удалось открыть список пользователей.");return;}
            name=value;
            if(legacy==null)prompt(0,"");else confirm();
        });
        if(!seed.isEmpty())button("Сказать заново",this::dictate);
        button("Отмена",this::exit);
    }
    private void dictate(){
        int id=++generation;running=true;
        page("Знакомство","Слушаю. Скажи, как тебя зовут.","Микрофон пульта включён. Имя распознаётся на устройстве.");
        button("Ввести вручную",()->{clear();enterName("");});
        dictation=new Speech(this,new Speech.Listener(){
            public void level(float power){runOnUiThread(()->{if(id==generation)sheet.power(power);});}
            public void partial(String text){}
            public void heard(String text){finishName(People.display(text));}
            public void failed(String reason){finishName("");}
            private void finishName(String value){
                runOnUiThread(()->{
                    if(id!=generation)return;
                    clear();seed=People.nameAllowed(value)?value:"";
                    enterName(seed.isEmpty()?"Не разобрала имя. ":"Проверь, правильно ли я услышала. ");
                });
            }
        });
        dictation.listen(null);
    }
    private void prompt(int i,String hint){
        page("Голос  ·  Фраза "+(i+1)+" из "+samples.length,i==0?"Приятно познакомиться, "+name+"!":"Теперь следующая фраза.",
            hint+"Приглуши телевизор. Нажми «Записать» и прочти фразу после сигнала на экране.");
        sheet.note("«"+PHRASES[i]+"»");
        button("Записать",()->record(i));button("Отмена",this::exit);
    }
    private void status(int id,String text){
        runOnUiThread(()->{if(generation==id&&running){sheet.power(0);sheet.message(text);speak("");}});
    }
    private void record(int i){
        final int id=++generation;running=true;
        page("Голос  ·  Фраза "+(i+1)+" из "+samples.length,"Готовлю микрофон…","");
        sheet.note("«"+PHRASES[i]+"»");
        progress=sheet.progress();
        button("Отмена",this::exit);
        new Thread(()->{
            byte[] pcm=new byte[RemotePcm.HZ*2*7];
            try{
                VoiceProfiles.warmup(getApplicationContext());
                if(generation!=id)return;
                AudioRecord mic=new Speech(this,null).enrollmentMic();
                try{
                    int pos=0,display=0;
                    long until=SystemClock.elapsedRealtime()+9500;
                    status(id,"Говори сейчас. У тебя 7 секунд.");
                    while(pos<pcm.length&&id==generation&&SystemClock.elapsedRealtime()<until){
                        int n=mic.read(pcm,pos,Math.min(pcm.length-pos,RemotePcm.FRAME_BYTES),AudioRecord.READ_NON_BLOCKING);
                        if(n<0)throw new IllegalStateException();
                        if(n==0){Thread.sleep(12);continue;}
                        pos+=n;
                        if(pos>=display){
                            display=pos+3200;
                            int elapsed=pos/32;
                            int count=Math.min(pos/2,1600);
                            double energy=0;
                            for(int k=pos-count*2;k<pos;k+=2){
                                int s=(pcm[k]&255)|(pcm[k+1]<<8);energy+=(double)s*s;
                            }
                            float level=(float)Math.min(1,Math.sqrt(energy/Math.max(1,count))/2400);
                            runOnUiThread(()->{if(id==generation&&running){
                                progress.setProgress(elapsed);sheet.power(level);
                            }});
                        }
                    }
                    if(pos<pcm.length&&id==generation)throw new IllegalStateException();
                }finally{mic.release();}
                if(id!=generation)return;
                status(id,"Микрофон выключен. Проверяю фразу…");
                double[] vector=VoiceProfiles.analyze(getApplicationContext(),pcm,190,()->id==generation);
                runOnUiThread(()->{
                    if(id!=generation){if(vector!=null)Arrays.fill(vector,0);return;}
                    running=false;
                    if(vector==null){prompt(i,"Не хватило чистой речи. Попробуй ещё раз. ");return;}
                    samples[i]=vector;
                    if(i+1<samples.length)prompt(i+1,"");else confirm();
                });
            }catch(Exception|LinkageError e){
                runOnUiThread(()->{if(id==generation){running=false;prompt(i,"Не удалось получить голос с пульта. ");}});
            }finally{Arrays.fill(pcm,(byte)0);}
        },"luma-enroll").start();
    }
    private void confirm(){
        if(legacy==null){
            double[] mean=VoiceMatch.enroll(samples);
            if(mean==null){clear();prompt(0,"Фразы сильно отличаются. Попробуй в тишине. ");return;}
            Arrays.fill(mean,0);
        }
        page("Личный профиль","Запомнить тебя как «"+name+"»?",
            "После сохранения я буду узнавать твой голос в разговорах с пульта. Достаточно сказать «Я люблю джаз». В разделе «Память» профиля можно отключить автозапоминание. "+
            (legacy==null?"YouTube можно привязать отдельно.":"Сохраню привязку YouTube «"+legacy+"»."));
        button("Запомнить меня",()->{
            double[] v=legacy==null?VoiceMatch.enroll(samples):null;
            try{
                boolean ok=legacy==null?v!=null&&VoiceProfiles.save(this,name,"",v):VoiceProfiles.upgrade(this,legacy,name);
                if(!ok){notice("Не удалось сохранить профиль.");return;}
                clear();
                boolean memory=getSharedPreferences("voice",0).getBoolean("memory",true);
                page("Профиль готов","Я тебя запомнила, "+name+".",
                    memory?"Нажми кнопку микрофона и скажи, что тебе нравится. Можно спросить «Лума, что ты помнишь обо мне?»":
                    "Память приостановлена. Её можно включить в настройках Luma.");
                button("Готово",this::exit);
                if(legacy==null)button("Привязать YouTube",()->youtube(name,""));
            }catch(Exception e){notice("Не удалось открыть защищённое хранилище.");}
            finally{if(v!=null)Arrays.fill(v,0);}
        });
        button("Не сохранять",this::exit);
    }
    @Override protected void onPause(){
        super.onPause();
        if(prompts!=null)prompts.stop();
        if(running){clear();finish();}
    }
    @Override protected void onDestroy(){
        if(prompts!=null){prompts.shutdown();prompts=null;}
        clear();super.onDestroy();
    }
}
