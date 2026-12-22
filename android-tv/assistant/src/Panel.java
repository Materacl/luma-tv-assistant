package io.github.materacl.luma;

import static io.github.materacl.luma.Luma.tr;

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
    private LumaSheet sheet;
    private boolean profilesOpen;
    private static final int LANGUAGE=6, THEME=7, FORGET=8;
    private int restoreRow=LANGUAGE;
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
    private final Runnable liveTimeout=()->fail(tr(R.string.live_unreachable));
    private boolean cloud() {return prefs.getBoolean("live",false)&&DeviceKey.present(prefs);}
    private String mode(){return cloud()?"GPT-Live":tr(R.string.offline);}

    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        prefs=getSharedPreferences("voice",MODE_PRIVATE);
        prefs.edit().remove("token").apply();
        bindViews();
        getOnBackInvokedDispatcher().registerOnBackInvokedCallback(0,()->{if(sheet.isShown())sheet.back();else finish();});
        tts=new TextToSpeech(this,status->{
            if(status!=TextToSpeech.SUCCESS||tts==null)return;
            if(tts.setLanguage(Luma.locale())>=0 && tts.getVoice()!=null)
                voiceOK=!tts.getVoice().isNetworkConnectionRequired();
        });
        if(saved!=null&&saved.getBoolean("settings"))options(saved.getInt("row",LANGUAGE));
        else if(saved!=null)idle();
        else opened(getIntent());
    }
    private void bindViews(){
        FrameLayout root=new FrameLayout(this);
        bubble=new Bubble(this);
        FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams(Math.min(dp(444),getResources().getDisplayMetrics().widthPixels-dp(64)),
            -2,Gravity.BOTTOM|Gravity.LEFT);
        lp.leftMargin=dp(32);lp.bottomMargin=dp(30);
        root.addView(bubble,lp);
        sheet=new LumaSheet(this);root.addView(sheet,-1,-1);setContentView(root);
    }
    @Override protected void onSaveInstanceState(Bundle state){
        state.putBoolean("settings",sheet.isShown());
        state.putInt("row",restoreRow);
        super.onSaveInstanceState(state);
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
        if(sheet.isShown()||profilesOpen)return;
        stop();
        startWhenVisible=fromRemote && checkSelfPermission(Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED;
        if(fromRemote && !startWhenVisible){
            bubble.say(tr(R.string.allow_remote));
            ui.postDelayed(close,12000);
            return;
        }
        if(!startWhenVisible && i.getBooleanExtra("preview",false)){
            int id=generation;
            bubble.listen(true);
            ui.postDelayed(()->{if(generation==id)bubble.say(tr(R.string.preview));},3800);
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
        sheet.hide();bubble.setVisibility(View.VISIBLE);
        bubble.say("Luma · "+mode()+tr(R.string.idle));
        ui.removeCallbacks(close);ui.postDelayed(close,15000);
    }
    @Override public boolean onKeyDown(int code,KeyEvent e){
        if(sheet.isShown())return super.onKeyDown(code,e);
        if(code==KeyEvent.KEYCODE_DPAD_CENTER||code==KeyEvent.KEYCODE_ENTER){
            if(e.getRepeatCount()==0){if(talking)finish();else begin();}
            return true;
        }
        if(!talking && code==KeyEvent.KEYCODE_DPAD_RIGHT){options();return true;}
        return super.onKeyDown(code,e);
    }
    private void options(){options(0);}
    private void options(int focusRow){
        stop();startWhenVisible=false;
        bubble.setVisibility(View.GONE);
        sheet.page("",tr(R.string.settings),"",this::idle);
        sheet.focus(focusRow);
        sheet.link("mic",tr(R.string.mode),mode(),this::modes);
        sheet.link("screen",tr(R.string.screen_control),Remote.active==null?tr(R.string.off):tr(R.string.on),()->{
            startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));finish();
        });
        sheet.toggle("picture",tr(R.string.frames),prefs.getBoolean("frames",false),this::frames);
        sheet.link("sound",tr(R.string.video_audio),PlayerCapture.enabled()?(PlayerCapture.buffered()?tr(R.string.buffer):tr(R.string.on_request)):tr(R.string.off),this::soundOptions);
        sheet.divider();
        sheet.link("user",tr(R.string.profiles),"",()->{
            profilesOpen=true;
            startActivity(new Intent(this,SpeakerSetup.class));
        });
        sheet.link("memory",tr(R.string.memory),prefs.getBoolean("memory",true)?tr(R.string.on):tr(R.string.off),this::memoryOptions);
        sheet.divider();
        sheet.link("language",tr(R.string.language),Luma.language(),this::languageOptions);
        sheet.link("theme",tr(R.string.theme),tr(Luma.palette().light?R.string.light:R.string.dark),this::themeOptions);
        sheet.danger(tr(R.string.forget),this::forget);
    }
    private void themeOptions(){
        boolean light=Luma.palette().light;
        sheet.page(tr(R.string.settings),tr(R.string.theme),"",()->options(THEME));
        sheet.focus(light?1:0);
        sheet.choice(tr(R.string.dark),!light,()->changeTheme(false));
        sheet.choice(tr(R.string.light),light,()->changeTheme(true));
    }
    private void changeTheme(boolean light){
        if(light==Luma.palette().light){options(THEME);return;}
        restoreRow=THEME;
        Luma.light(this,light);
        bindViews();
        options(THEME);
    }
    private void languageOptions(){
        restoreRow=LANGUAGE;
        sheet.page(tr(R.string.settings),tr(R.string.language),tr(R.string.language_hint),()->options(LANGUAGE));
        sheet.focus(Luma.russian()?1:0);
        sheet.choice("English",!Luma.russian(),()->changeLanguage(false));
        sheet.choice("Русский",Luma.russian(),()->changeLanguage(true));
    }
    private void changeLanguage(boolean russian){
        if(russian!=Luma.russian()){
            Luma.select(this,russian);
            if(tts!=null)voiceOK=tts.setLanguage(Luma.locale())>=0&&tts.getVoice()!=null&&!tts.getVoice().isNetworkConnectionRequired();
        }
        options(LANGUAGE);
    }
    private void modes(){
        sheet.page(tr(R.string.settings),tr(R.string.mode),
            tr(R.string.mode_note),this::options);
        sheet.focus(cloud()?1:0);
        sheet.choice(tr(R.string.local_commands),!cloud(),()->{prefs.edit().putBoolean("live",false).apply();options();});
        sheet.choice("GPT-Live",cloud(),()->{
            if(!DeviceKey.present(prefs)){
                sheet.page(tr(R.string.mode),tr(R.string.key_needed),tr(R.string.setup_hint),this::modes);
                sheet.action(tr(R.string.back),this::modes);
            }else{prefs.edit().putBoolean("live",true).apply();options();}
        });
    }
    private void frames(){
        boolean enabled=prefs.getBoolean("frames",false);
        if(enabled){prefs.edit().putBoolean("frames",false).apply();options(2);return;}
        sheet.page(tr(R.string.settings),tr(R.string.allow_frames),
            tr(R.string.frames_note),()->options(2));
        sheet.action(tr(R.string.allow_on_request),()->{prefs.edit().putBoolean("frames",true).apply();options(2);});
        sheet.action(tr(R.string.cancel),()->options(2));
    }
    private void forget(){
        sheet.page(tr(R.string.settings),tr(R.string.confirm_forget),
            tr(R.string.forget_note),()->options(FORGET));
        sheet.action(tr(R.string.cancel),()->options(FORGET));
        sheet.danger(tr(R.string.delete_data),()->{
            PlayerCapture.end();DeviceKey.forget(prefs);
            boolean ok=Memory.clear(this);ok&=VoiceProfiles.erase(this);
            sheet.page(tr(R.string.settings),ok?tr(R.string.removed):tr(R.string.remove_partial),
                tr(R.string.revoke),this::options);
            sheet.action(tr(R.string.done),this::options);
        });
    }
    private void soundOptions(){
        Runnable back=()->options(3);
        if(PlayerCapture.enabled()){
            sheet.page(tr(R.string.settings),tr(R.string.video_audio),PlayerCapture.buffered()?
                tr(R.string.buffer_note):tr(R.string.audio_note),back);
            sheet.action(tr(R.string.disable),()->{PlayerCapture.end();back.run();});
        }else if(checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){
            sheet.page(tr(R.string.settings),tr(R.string.video_audio),tr(R.string.mic_needed),back);
        }else{
            sheet.page(tr(R.string.settings),tr(R.string.video_audio),
                tr(R.string.audio_window),back);
            sheet.action(tr(R.string.on_request),()->grant(false));
            sheet.action(tr(R.string.buffer),()->grant(true));
        }
        sheet.action(tr(R.string.back),back);
    }
    private void grant(boolean rewind){
        if(AudioConsent.open(this,rewind)!=0)finish();
        else fail(tr(R.string.cannot_prompt));
    }
    private void memoryOptions(){
        boolean enabled=prefs.getBoolean("memory",true);
        Runnable back=()->options(5);
        sheet.page(tr(R.string.settings),tr(R.string.memory),
            tr(R.string.memory_note),back);
        sheet.action(enabled?tr(R.string.pause_memory):tr(R.string.enable),()->{
            Memory.invalidatePending();prefs.edit().putBoolean("memory",!enabled).apply();back.run();
        });
        sheet.danger(tr(R.string.clear_shared),()->{
            sheet.page(tr(R.string.memory),tr(R.string.confirm_clear_shared),tr(R.string.keep_profiles),this::memoryOptions);
            sheet.action(tr(R.string.cancel),this::memoryOptions);
            sheet.danger(tr(R.string.clear),()->{
                sheet.page(tr(R.string.memory),Memory.clear(this)?tr(R.string.shared_cleared):tr(R.string.clear_failed),"",this::memoryOptions);
                sheet.action(tr(R.string.done),this::memoryOptions);
            });
        });
        sheet.action(tr(R.string.back),back);
    }
    @Override public void onRequestPermissionsResult(int code,String[] names,int[] results){
        super.onRequestPermissionsResult(code,names,results);
        asking=false;
        if(results.length>0&&results[0]==PackageManager.PERMISSION_GRANTED){
            startWhenVisible=true;if(hasWindowFocus())activate();
        } else fail(tr(R.string.mic_settings));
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
            bubble.say(tr(R.string.listening));
            ResultReceiver ready=new ResultReceiver(ui){
                @Override protected void onReceiveResult(int result,Bundle extras){
                    if(generation!=id||isFinishing())return;
                    if(result==1)finish();else fail(tr(R.string.panel_failed));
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
            speech.listenForCommands();ui.postDelayed(close,16000);return;
        }
        bubble.say(tr(R.string.connecting));
        ui.postDelayed(liveTimeout,15000);
        live=new Live(this,false,new Live.Listener(){
            public void ready(){safe(id,()->{
                ui.removeCallbacks(liveTimeout);bubble.say(tr(R.string.listening));
            });}
            public void input(String text,boolean fresh,boolean interrupt){safe(id,()->bubble.input(text,fresh));}
            public void playback(float level){safe(id,()->bubble.playback(level));}
            public void transcript(String text){safe(id,()->bubble.output(text));}
            public void progress(String label){safe(id,()->bubble.hint(label));}
            public void setup(String seed){safe(id,()->{stop();SpeakerSetup.open(Panel.this,seed);finish();});}
            public void failed(String reason){safe(id,()->fail(reason));}
        });
        if(!live.start()){fail(tr(R.string.desktop_busy));return;}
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
        if(Remote.active==null){fail(tr(R.string.enable_accessibility));return;}
        finish();
        new Handler(Looper.getMainLooper()).postDelayed(()->Remote.press(key),350);
    }
    private void fail(String reason){
        stop();sheet.hide();bubble.setVisibility(View.VISIBLE);bubble.say(reason);ui.postDelayed(close,4800);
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
        else if(!asking&&!profilesOpen)ui.post(leave);
    }
    @Override protected void onResume(){
        super.onResume();ui.removeCallbacks(leave);
        if(profilesOpen){profilesOpen=false;options(4);}
    }
    @Override protected void onDestroy(){
        ui.removeCallbacks(leave);stop();if(tts!=null){tts.shutdown();tts=null;}super.onDestroy();
    }
}
