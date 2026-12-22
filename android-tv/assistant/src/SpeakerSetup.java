package io.github.materacl.luma;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioRecord;
import android.os.*;
import android.speech.tts.TextToSpeech;
import android.text.InputFilter;
import android.text.InputType;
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
    private AlertDialog dialog;
    private boolean running,direct;
    private Speech dictation;
    private TextToSpeech prompts;
    private boolean voiceReady;
    private String pendingPrompt="";
    private FrameLayout stage;
    private Bubble bubble;
    private LinearLayout card,actions;
    private TextView detail;
    private ProgressBar progress;
    private int dp(int value){return Math.round(value*getResources().getDisplayMetrics().density);}
    static void open(Context ctx,String seed){
        Intent i=new Intent(ctx,SpeakerSetup.class).putExtra("create",true).putExtra("name",seed);
        if(!(ctx instanceof Activity))i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        ctx.startActivity(i);
    }
    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        stage=new FrameLayout(this);
        stage.setBackgroundColor(0x53000000);setContentView(stage);
        direct=getIntent().getBooleanExtra("create",false);
        String preset=getIntent().getStringExtra("name");
        if(People.nameAllowed(preset))seed=preset;
        getOnBackInvokedDispatcher().registerOnBackInvokedCallback(0,this::exit);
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
    private GradientDrawable box(int color,int radius){
        GradientDrawable bg=new GradientDrawable();bg.setCornerRadius(dp(radius));bg.setColor(color);return bg;
    }
    private TextView label(String value,int sp,int color){
        TextView view=new TextView(this);view.setText(value);view.setTextSize(sp);view.setTextColor(color);
        view.setLineSpacing(dp(2),1);view.setIncludeFontPadding(false);return view;
    }
    private void page(String title,String message,String body){
        speak(message);
        if(dialog!=null){dialog.dismiss();dialog=null;}
        stage.removeAllViews();
        LinearLayout stack=new LinearLayout(this);
        stack.setOrientation(LinearLayout.VERTICAL);
        FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams(Math.min(dp(566),getResources().getDisplayMetrics().widthPixels-dp(56)),-2,Gravity.BOTTOM|Gravity.LEFT);
        lp.leftMargin=dp(28);lp.bottomMargin=dp(22);
        stage.addView(stack,lp);
        bubble=new Bubble(this);stack.addView(bubble,-1,-2);bubble.say(message);
        card=new LinearLayout(this);card.setOrientation(LinearLayout.VERTICAL);card.setPadding(dp(20),dp(15),dp(20),dp(14));
        card.setBackground(box(0xfa12151c,18));
        LinearLayout.LayoutParams cp=new LinearLayout.LayoutParams(-1,-2);cp.setMargins(dp(10),dp(8),0,0);
        stack.addView(card,cp);
        TextView header=label("LUMA    /    "+title,13,0xffa8c6ff);
        header.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));header.setLetterSpacing(.035f);
        card.addView(header);
        detail=label(body,16,0xffe6ebf5);detail.setPadding(0,dp(9),0,dp(9));card.addView(detail,-1,-2);
        actions=new LinearLayout(this);actions.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
        actions.setOrientation(LinearLayout.HORIZONTAL);actions.setPadding(0,dp(7),0,0);card.addView(actions,-1,-2);
    }
    private void button(String text,Runnable op){
        TextView v=label(text,15,Color.WHITE);
        v.setGravity(Gravity.CENTER);v.setFocusable(true);v.setClickable(true);
        v.setPadding(dp(14),dp(10),dp(14),dp(10));v.setBackground(box(0xff2a303d,11));
        v.setOnFocusChangeListener((w,on)->{
            v.setBackground(box(on?0xffdeebff:0xff2a303d,11));
            v.setTextColor(on?0xff101929:Color.WHITE);
        });
        v.setOnClickListener(w->op.run());
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-2,-2);p.rightMargin=dp(9);actions.addView(v,p);
        if(actions.getChildCount()==1)v.requestFocus();
    }
    private EditText field(String hint,String value){
        EditText input=new EditText(this);
        input.setHint(hint);input.setHintTextColor(0xff9caac2);input.setTextSize(18);input.setTextColor(Color.WHITE);
        input.setSingleLine(true);input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(56)});
        input.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        input.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_DONE|android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        input.setText(value);input.setSelection(value.length());card.addView(input,2,new LinearLayout.LayoutParams(-1,dp(49)));
        return input;
    }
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
    private void menu(){
        clear();name="";seed="";legacy=null;
        if(dialog!=null)dialog.dismiss();stage.removeAllViews();
        List<String> list;
        try{list=VoiceProfiles.names(this);}
        catch(Exception e){direct=true;notice("Хранилище голосов недоступно.");return;}
        boolean enabled=VoiceProfiles.enabled(this);
        ArrayList<String> items=new ArrayList<>();
        items.add("Создать профиль");
        if(!list.isEmpty()){
            items.add(enabled?"Приостановить распознавание":"Включить распознавание");
            items.addAll(list);items.add("Удалить все профили…");
        }
        items.add("Закрыть");
        dialog=new AlertDialog.Builder(this).setTitle("Пользователи Luma").setItems(items.toArray(new String[0]),(d,n)->{
            if(n==0){consent();return;}
            if(n==items.size()-1){finish();return;}
            if(n==1){VoiceProfiles.enable(this,!enabled);menu();return;}
            if(n-2<list.size())manage(list.get(n-2));else remove(null);
        }).setOnCancelListener(d->finish()).create();
        dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);dialog.show();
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
        page("Память   ·   "+p.name,p.automatic?"Автозапоминание включено":"Только по просьбе",
            (enabled?"":"Память всех профилей приостановлена в настройках Luma. ")+
            "Я могу узнавать твои вкусы из разговора. Чтобы пропустить фразу, скажи «Это не запоминай». Выключение сохраняет прежние записи.");
        button(p.automatic?"Отключить авто":"Включить авто",()->{
            try{
                if(VoiceProfiles.automatic(this,p,!p.automatic))personalMemory(VoiceProfiles.find(this,p.name));
                else notice("Не удалось обновить настройки.");
            }catch(Exception e){notice("Не удалось открыть профиль.");}
        });
        button("Очистить память",()->{
            page("Личная память","Удалить записи «"+p.name+"»?","Голос и привязка YouTube сохранятся.");
            button("Назад",()->personalMemory(p));
            button("Очистить",()->notice(Memory.erase(this,p.id)?"Память очищена.":"Не удалось очистить память."));
        });
        button("Назад",()->manage(p.name));
    }
    private void remove(String profile){
        page("Удаление",profile==null?"Удалить всех пользователей Luma?":"Удалить «"+profile+"»?",
            "Голосовые признаки и личная память будут удалены с устройства. Аккаунты YouTube сохранятся.");
        button("Назад",this::menu);
        button("Удалить",()->{
            try{if(profile==null?VoiceProfiles.erase(this):VoiceProfiles.remove(this,profile))menu();
                else notice("Не удалось удалить профиль.");}
            catch(Exception e){notice("Не удалось удалить профиль.");}
        });
    }
    private void youtube(String user,String current){
        page("Сервисы","Как подписан твой профиль в YouTube?",
            "Укажи имя из списка «Кто смотрит?». Для отключения привязки оставь поле пустым.");
        EditText value=field("Имя профиля YouTube",current);
        button("Сохранить",()->{
            try{
                if(VoiceProfiles.link(this,user,value.getText().toString().trim()))notice("Привязка обновлена.");
                else value.setError("Нужно имя без почты и PIN.");
            }catch(Exception e){notice("Не удалось сохранить привязку.");}
        });
        button("Пропустить",this::exit);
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
            if(!People.nameAllowed(value)){input.setError("Нужно короткое имя без цифр или кодов.");return;}
            try{
                List<String> list=VoiceProfiles.names(this);
                if(legacy==null&&list.size()>=12){notice("В Luma уже 12 профилей.");return;}
                for(String s:list)if(!s.equals(legacy)&&Recall.norm(s).equals(Recall.norm(value))){
                    input.setError("Это имя уже есть. Выбери другое или открой «Пользователи Luma».");return;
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
            public void level(float power){runOnUiThread(()->{if(id==generation)bubble.level(power);});}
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
        page("Голос   ·   "+(i+1)+" из "+samples.length,i==0?"Приятно познакомиться, "+name+"!":"Теперь следующая фраза.",
            hint+"Приглуши телевизор. Нажми «Записать» и прочти фразу после сигнала на экране.\n\n«"+PHRASES[i]+"»");
        button("Записать",()->record(i));button("Отмена",this::exit);
    }
    private void status(int id,String text){
        runOnUiThread(()->{if(generation==id&&running)bubble.say(text);});
    }
    private void record(int i){
        final int id=++generation;running=true;
        page("Голос   ·   "+(i+1)+" из "+samples.length,"Готовлю микрофон…","«"+PHRASES[i]+"»");
        progress=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);
        progress.setMax(7000);progress.setProgressTintList(android.content.res.ColorStateList.valueOf(0xff90b6ff));
        card.addView(progress,2,new LinearLayout.LayoutParams(-1,dp(9)));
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
                            runOnUiThread(()->{if(id==generation)progress.setProgress(elapsed);});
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
        clear();if(dialog!=null)dialog.dismiss();super.onDestroy();
    }
}
