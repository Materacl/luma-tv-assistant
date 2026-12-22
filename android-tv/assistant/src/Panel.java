package io.github.materacl.luma;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.media.*;
import android.os.*;
import android.provider.Settings;
import android.speech.tts.TextToSpeech;
import android.view.*;
import android.widget.*;
import java.util.Locale;

public final class Panel extends Activity {
    private final Handler ui=new Handler(Looper.getMainLooper());
    private Bubble bubble;
    private TextToSpeech tts;
    private boolean voiceOK, asking, talking, startWhenVisible;
    private long lastAssist=-1000;
    private Speech speech;
    private Live live;
    private AudioFocusRequest focus;
    private int generation;
    private SharedPreferences prefs;
    private int dp(int x) { return Math.round(x*getResources().getDisplayMetrics().density); }
    private final Runnable close=this::finish;
    private final Runnable leave=()->{if(!asking){stop();if(!isFinishing())finish();}};
    private final Runnable liveTimeout=()->fail("Нет связи с GPT-Live");
    private boolean cloud() {return prefs.getBoolean("live",false)&&DeviceKey.present(prefs);}
    private String mode(){return cloud()?"GPT-Live":"Локально";}

    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        prefs=getSharedPreferences("voice",MODE_PRIVATE);
        prefs.edit().remove("token").apply();
        FrameLayout root=new FrameLayout(this);
        bubble=new Bubble(this);
        FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams(Math.min(dp(444),getResources().getDisplayMetrics().widthPixels-dp(64)),
            -2,Gravity.BOTTOM|Gravity.LEFT);
        lp.leftMargin=dp(32);lp.bottomMargin=dp(30);
        root.addView(bubble,lp);setContentView(root);
        getOnBackInvokedDispatcher().registerOnBackInvokedCallback(0,this::finish);
        tts=new TextToSpeech(this,status->{
            if(status!=TextToSpeech.SUCCESS||tts==null)return;
            if(tts.setLanguage(new Locale("ru"))>=0 && tts.getVoice()!=null)
                voiceOK=!tts.getVoice().isNetworkConnectionRequired();
        });
        opened(getIntent());
    }
    private boolean remote(Intent i){
        return !getPackageName().concat(".Launcher").equals(i.getComponent().getClassName())
            && (Intent.ACTION_ASSIST.equals(i.getAction())||"android.intent.action.VOICE_ASSIST".equals(i.getAction())
                ||android.speech.RecognizerIntent.ACTION_WEB_SEARCH.equals(i.getAction()));
    }
    private void opened(Intent i) {
        boolean fromRemote=remote(i);
        // Some devices deliver WEB_SEARCH twice for a single physical press.
        if(fromRemote){
            long now=SystemClock.elapsedRealtime();
            if(now-lastAssist<750 || talking || asking)return;
            lastAssist=now;
        }
        stop();
        startWhenVisible=fromRemote && checkSelfPermission(Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED;
        if(fromRemote && !startWhenVisible){
            bubble.say("Luma. Нажмите ОК, чтобы разрешить доступ к микрофону пульта.");
            ui.postDelayed(close,12000);
            return;
        }
        if(!startWhenVisible && i.getBooleanExtra("preview",false)){
            int id=generation;
            bubble.listen(true);
            ui.postDelayed(()->{if(generation==id)bubble.say("Я Luma. Могу открыть приложение, поставить видео на паузу или изменить громкость.");},3800);
            ui.postDelayed(close,20000);
        } else if(!startWhenVisible)idle();
    }
    @Override protected void onNewIntent(Intent i){
        super.onNewIntent(i);
        if(isFinishing()||isDestroyed())return;
        setIntent(i);opened(i);if(hasWindowFocus())activate();
    }
    @Override public void onWindowFocusChanged(boolean gain){super.onWindowFocusChanged(gain);if(gain) activate();}
    private void activate(){
        if(startWhenVisible&&!asking&&!isFinishing()&&!isDestroyed()){startWhenVisible=false;begin();}
    }
    private void idle(){
        bubble.say("Luma · "+mode()+". Нажмите ОК и скажите команду. Вправо — настройки.");
        ui.removeCallbacks(close);ui.postDelayed(close,15000);
    }
    @Override public boolean onKeyDown(int code,KeyEvent e){
        if(code==KeyEvent.KEYCODE_DPAD_CENTER||code==KeyEvent.KEYCODE_ENTER){
            if(e.getRepeatCount()==0){if(talking)finish();else begin();}
            return true;
        }
        if(!talking && code==KeyEvent.KEYCODE_DPAD_RIGHT){options();return true;}
        return super.onKeyDown(code,e);
    }
    private void options(){
        stop();
        new AlertDialog.Builder(this).setTitle("Luma · Android TV").setItems(
            new String[]{"Локальные команды","GPT-Live · голос передаётся OpenAI","Управление экраном",
                prefs.getBoolean("frames",false)?"Отключить кадры для OpenAI":"Разрешить кадры для OpenAI по запросу",
                PlayerCapture.enabled()?"Звук видео · выключить":"Звук видео · выключен",
                prefs.getBoolean("memory",true)?"Память · включена":"Память · выключена",
                "Пользователи Luma","Забыть подключение"},
            (dialog,index)->{
                if(index==2){startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));finish();return;}
                if(index==1&&!DeviceKey.present(prefs)){fail("Настройте ключ на Android TV через компьютер.");return;}
                if(index==3){
                    boolean enabled=!prefs.getBoolean("frames",false);
                    prefs.edit().putBoolean("frames",enabled).apply();
                    bubble.say(enabled?"Кадры по запросу включены":"Передача кадров выключена");
                    ui.postDelayed(close,3400);return;
                }
                if(index==4){soundOptions();return;}
                if(index==5){memoryOptions();return;}
                if(index==6){startActivity(new Intent(this,SpeakerSetup.class));finish();return;}
                if(index==7){PlayerCapture.end();DeviceKey.forget(prefs);Memory.clear(this);VoiceProfiles.erase(this);}
                else prefs.edit().putBoolean("live",index==1).apply();
                idle();
            }).setOnCancelListener(d->idle()).show();
    }
    private void soundOptions(){
        if(PlayerCapture.enabled()){PlayerCapture.end();bubble.say("Доступ к звуку плеера выключен.");ui.postDelayed(close,3400);return;}
        if(checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){
            fail("Сначала дайте Luma разрешение на микрофон.");return;
        }
        new AlertDialog.Builder(this).setTitle("Звук видео · 30 минут").setMessage(
            "Разрешите в окне Android. Luma передаёт фрагмент звука открытого плеера в OpenAI только по вашей просьбе. "+
            "Можно брать следующие 6 секунд или держать последние 8 секунд в памяти во время разговора. Выключить можно здесь.")
            .setPositiveButton("По запросу",(d,w)->grant(false))
            .setNeutralButton("Буфер 8 с",(d,w)->grant(true))
            .setNegativeButton("Отмена",(d,w)->idle()).setOnCancelListener(d->idle()).show();
    }
    private void grant(boolean rewind){
        if(AudioConsent.open(this,rewind)!=0)finish();
        else fail("Не удалось открыть запрос Android.");
    }
    private void memoryOptions(){
        boolean enabled=prefs.getBoolean("memory",true);
        new AlertDialog.Builder(this).setTitle("Память Luma").setMessage(
            "Luma запоминает вкусы из разговора. В каждом профиле можно отключить автозапоминание. Последняя короткая реплика и поиск доступны сутки. "+
            "При наличии личных профилей общая память не используется. Выключение приостанавливает память, сохраняя записи. "+
            "Для удаления личных данных откройте «Пользователи Luma».")
            .setPositiveButton(enabled?"Приостановить":"Включить",(d,w)->{
                Memory.invalidatePending();
                prefs.edit().putBoolean("memory",!enabled).apply();
                idle();
            }).setNeutralButton("Очистить общую",(d,w)->{
                bubble.say(Memory.clear(this)?"Общая память очищена":"Не удалось очистить память");ui.postDelayed(close,3400);
            }).setNegativeButton("Назад",(d,w)->options()).setOnCancelListener(d->idle()).show();
    }
    @Override public void onRequestPermissionsResult(int code,String[] names,int[] results){
        super.onRequestPermissionsResult(code,names,results);
        asking=false;
        if(results.length>0&&results[0]==PackageManager.PERMISSION_GRANTED){
            startWhenVisible=true;if(hasWindowFocus())activate();
        } else fail("Разрешите микрофон в настройках приложения");
    }
    private void safe(int id,Runnable r){
        ui.post(()->{if(generation==id&&!isFinishing()&&!isDestroyed())r.run();});
    }
    private void begin(){
        stop();
        if(checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){
            asking=true;requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO},1);return;
        }
        talking=true;
        int id=generation;
        if(cloud()&&Remote.active!=null&&Settings.canDrawOverlays(this)){
            if(Handset.running()){finish();return;}
            bubble.say("Слушаю…");
            ResultReceiver ready=new ResultReceiver(ui){
                @Override protected void onReceiveResult(int result,Bundle extras){
                    if(generation!=id||isFinishing())return;
                    if(result==1)finish();else fail("Не удалось открыть панель Luma.");
                }
            };
            try{
                startForegroundService(new Intent(this,Handset.class).putExtra("started",ready));
                ui.postDelayed(close,4500);
                return;
            }catch(RuntimeException ignored){}
        }
        focus=new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
            .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANT).build())
            .setOnAudioFocusChangeListener(change->{if(change==AudioManager.AUDIOFOCUS_LOSS)safe(id,this::finish);}).build();
        getSystemService(AudioManager.class).requestAudioFocus(focus);
        speech=new Speech(this,new Speech.Listener(){
            public void level(float power){safe(id,()->bubble.level(power));}
            public void partial(String text){safe(id,()->bubble.level(.12f));}
            public void heard(String text){safe(id,()->local(text));}
            public void failed(String reason){safe(id,()->fail(reason));}
        });
        if(!cloud()){
            bubble.listen(false);
            speech.listen(null);ui.postDelayed(close,16000);return;
        }
        bubble.say("Слушаю · подключаюсь…");
        ui.postDelayed(liveTimeout,15000);
        live=new Live(this,false,new Live.Listener(){
            public void ready(){safe(id,()->{
                ui.removeCallbacks(liveTimeout);bubble.say("Слушаю…");
            });}
            public void input(String text,boolean fresh,boolean interrupt){safe(id,()->bubble.input(text,fresh));}
            public void transcript(String text){safe(id,()->bubble.output(text));}
            public void progress(String label){safe(id,()->bubble.hint(label));}
            public void setup(String seed){safe(id,()->{stop();SpeakerSetup.open(Panel.this,seed);finish();});}
            public void failed(String reason){safe(id,()->fail(reason));}
        });
        if(!live.start()){fail("Luma уже слушает компьютер. Завершите разговор на ПК.");return;}
        speech.listen(live);

    }
    private void local(String text){
        stop();
        String seed=People.setupName(text);
        if(seed!=null){SpeakerSetup.open(this,seed);finish();return;}
        String action=Commands.parse(text);
        if("cancel".equals(action)){finish();return;}
        if(Commands.DIRECTION.contains(action)){arrow(action);return;}
        String result=Actions.run(this,action);
        bubble.say(result);
        boolean read=action.equals("time")||action.equals("date")||action.equals("help");
        if(read&&voiceOK)tts.speak(result,TextToSpeech.QUEUE_FLUSH,null,"local");
        ui.postDelayed(close,read?6500:action.isEmpty()?4300:2000);
    }
    private void arrow(String key){
        if(Remote.active==null){fail("Включите «Luma · управление экраном» в специальных возможностях");return;}
        finish();
        new Handler(Looper.getMainLooper()).postDelayed(()->Remote.press(key),350);
    }
    private void fail(String reason){
        stop();bubble.say(reason);ui.postDelayed(close,4800);
    }
    private void stop(){
        generation++;talking=false;ui.removeCallbacks(close);ui.removeCallbacks(liveTimeout);
        if(speech!=null){speech.cancel();speech=null;}
        if(live!=null){live.stop();live=null;}
        if(focus!=null){getSystemService(AudioManager.class).abandonAudioFocusRequest(focus);focus=null;}
        if(tts!=null)tts.stop();
        if(bubble!=null)bubble.level(0);
    }
    // A singleTask intent can synchronously pause and resume this same panel.
    @Override protected void onPause(){
        super.onPause();
        if(isFinishing())stop();
        else if(!asking)ui.post(leave);
    }
    @Override protected void onResume(){super.onResume();ui.removeCallbacks(leave);}
    @Override protected void onDestroy(){
        ui.removeCallbacks(leave);stop();if(tts!=null){tts.shutdown();tts=null;}super.onDestroy();
    }
}
