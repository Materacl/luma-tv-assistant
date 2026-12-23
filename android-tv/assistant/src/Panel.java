package io.github.materacl.luma;

import static io.github.materacl.luma.Luma.tr;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.media.*;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.widget.*;

public final class Panel extends Activity {
    private final Handler ui=new Handler(Looper.getMainLooper());
    private Bubble bubble;
    private LumaSheet sheet;
    private boolean profilesOpen,memoryOpen,updatesOpen;
    private static final int BUTTON=1, FRAMES=3, AUDIO=4, PROFILES=5, MEMORY=6, LANGUAGE=7, THEME=8, UPDATES=9, FORGET=10;
    private static java.lang.ref.WeakReference<Panel> current=new java.lang.ref.WeakReference<>(null);
    static boolean settingsOpen(){
        Panel p=current.get();
        return p!=null&&!p.isFinishing()&&p.sheet!=null&&p.sheet.getVisibility()==View.VISIBLE;
    }
    private Remote picker;
    private final Runnable pickerTimeout=()->buttonOptions(true);
    private int restoreRow=LANGUAGE;
    private static final int KEY_ENTRY=41;
    private boolean asking,talking,startWhenVisible,enteringKey,welcome;
    private static final Shortcut.AssistantButton assistantButton=new Shortcut.AssistantButton();
    private boolean startingOverlay;
    private Speech speech;
    private Live live;
    private AudioFocusRequest focus;
    private int generation;
    private SharedPreferences prefs;
    private int dp(int x) { return Math.round(x*getResources().getDisplayMetrics().density); }
    private final Runnable close=this::finish;
    private final Runnable leave=()->{if(!asking){stop();if(!isFinishing())finish();}};
    private final Runnable liveTimeout=()->fail(tr(R.string.live_unreachable));
    private boolean ready(){return DeviceKey.state(prefs)==ProjectKey.State.READY;}

    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        current=new java.lang.ref.WeakReference<>(this);
        prefs=getSharedPreferences("voice",MODE_PRIVATE);
        prefs.edit().remove("token").apply();
        bindViews();
        getOnBackInvokedDispatcher().registerOnBackInvokedCallback(0,()->{if(sheet.isShown())sheet.back();else finish();});
        enteringKey=saved!=null&&saved.getBoolean("enteringKey");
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
        state.putBoolean("enteringKey",enteringKey);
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
        if(sheet.isShown()||profilesOpen||enteringKey||asking)return;
        if(fromRemote){
            boolean system=!i.getBooleanExtra("lumaShortcut",false);
            Shortcut.Activation action=assistantButton.press(SystemClock.elapsedRealtime(),system,
                talking||startWhenVisible||Handset.running());
            if(action==Shortcut.Activation.DUPLICATE){
                if(!talking&&!startWhenVisible)finish();
                return;
            }
            if(action==Shortcut.Activation.STOP){
                startWhenVisible=false;
                if(Handset.running())Handset.cancel();
                else if(startingOverlay)stopService(new Intent(this,Handset.class));
                stop();
                finish();
                return;
            }
        }
        stop();
        startWhenVisible=false;
        if(!fromRemote&&!i.getBooleanExtra("preview",false))Updates.checkWhenDue(this);
        if(!fromRemote && i.getBooleanExtra("preview",false)){
            int id=generation;
            bubble.listen(true);
            ui.postDelayed(()->{if(generation==id)bubble.say(tr(R.string.preview));},3800);
            ui.postDelayed(close,20000);
            return;
        }
        if(!ready()){connection(true);return;}
        if(!fromRemote){idle();return;}
        if(checkSelfPermission(Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED){
            startWhenVisible=true;
        }else{
            bubble.say(tr(R.string.allow_remote));
            ui.postDelayed(close,12000);
        }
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
    private void idle(){idle("Luma · GPT-Live");}
    private void idle(String label){
        if(!ready()){connection(true);return;}
        welcome=false;
        sheet.hide();bubble.setVisibility(View.VISIBLE);
        bubble.say(label+tr(R.string.idle)+Updates.notice(this));
        ui.removeCallbacks(close);ui.postDelayed(close,15000);
    }
    @Override public boolean onKeyDown(int code,KeyEvent e){
        if(welcome&&code==KeyEvent.KEYCODE_DPAD_RIGHT){options();return true;}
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
        stop();startWhenVisible=false;welcome=false;
        bubble.setVisibility(View.GONE);
        sheet.page("",tr(R.string.settings),"",this::idle);
        sheet.focus(focusRow);
        sheet.link("mic","GPT-Live",tr(ready()?R.string.key_saved:R.string.set_up),()->connection(false));
        sheet.link("remote",tr(R.string.shortcut),buttonName(Remote.button(prefs)),()->buttonOptions(false));
        sheet.link("screen",tr(R.string.screen_control),Remote.active==null?tr(R.string.off):tr(R.string.on),this::accessibility);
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
        sheet.link("update",tr(R.string.updates),Updates.label(this),()->{
            updatesOpen=true;
            startActivity(new Intent(this,Updates.class));
        });
        Updates.checkWhenDue(this);
        sheet.danger(tr(R.string.forget),this::forget);
    }
    private void accessibility(){
        try{startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));finish();}
        catch(ActivityNotFoundException e){fail(tr(R.string.enable_accessibility));}
    }
    private String buttonName(int code){
        switch(code){
            case 0:return tr(R.string.default_button);
            case KeyEvent.KEYCODE_PROG_RED:return tr(R.string.red_button);
            case KeyEvent.KEYCODE_PROG_GREEN:return tr(R.string.green_button);
            case KeyEvent.KEYCODE_PROG_YELLOW:return tr(R.string.yellow_button);
            case KeyEvent.KEYCODE_PROG_BLUE:return tr(R.string.blue_button);
            default:return Shortcut.label(code);
        }
    }
    private void buttonOptions(boolean timeout){
        stopPicking();
        int code=Remote.button(prefs);
        Runnable back=()->options(BUTTON);
        boolean connected=Remote.active!=null;
        sheet.page(tr(R.string.settings),tr(R.string.shortcut),
            tr(!connected?R.string.button_access:timeout?R.string.button_timeout:R.string.button_note),back);
        if(connected)sheet.action(tr(R.string.choose_button),this::pickButton);
        else sheet.action(tr(R.string.open_access),this::accessibility);
        if(code!=0)sheet.action(tr(R.string.reset_button),()->{Remote.assign(prefs,0);back.run();});
        sheet.action(tr(R.string.back),back);
    }
    private void pickButton(){
        picker=Remote.active;
        Runnable back=()->buttonOptions(false);
        if(picker==null){back.run();return;}
        sheet.page(tr(R.string.shortcut),tr(R.string.press_button),tr(R.string.button_hint),back);
        sheet.action(tr(R.string.cancel),back);
        picker.picking=code->{
            if(!hasWindowFocus()||isFinishing())return;
            stopPicking();
            sheet.page(tr(R.string.shortcut),buttonName(code),tr(R.string.button_confirm),back);
            sheet.action(tr(R.string.assign_button),()->{Remote.assign(prefs,code);options(BUTTON);});
            sheet.action(tr(R.string.cancel),back);
        };
        ui.postDelayed(pickerTimeout,20000);
    }
    private void stopPicking(){
        ui.removeCallbacks(pickerTimeout);
        if(picker!=null){picker.picking=null;picker=null;}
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
        welcome=false;
        sheet.page(tr(R.string.settings),tr(R.string.language),tr(R.string.language_hint),()->options(LANGUAGE));
        sheet.focus(Luma.russian()?1:0);
        sheet.choice("English",!Luma.russian(),()->changeLanguage(false));
        sheet.choice("Русский",Luma.russian(),()->changeLanguage(true));
    }
    private void changeLanguage(boolean russian){
        if(russian!=Luma.russian())Luma.select(this,russian);
        options(LANGUAGE);
    }

    private void connection(boolean firstRun){
        stop();startWhenVisible=false;welcome=firstRun;
        bubble.setVisibility(View.GONE);
        ProjectKey.State state=DeviceKey.state(prefs);
        Runnable back=firstRun?this::finish:this::options;
        sheet.page(firstRun?"Luma":tr(R.string.settings),ready()?"GPT-Live":tr(R.string.setup_live),
            tr(R.string.cloud_note),back);
        if(state==ProjectKey.State.NEEDS_CONSENT){
            sheet.action(tr(R.string.use_saved_key),()->{
                prefs.edit().putBoolean("live",true).apply();
                idle();
            });
        }
        boolean stored=state!=ProjectKey.State.MISSING;
        sheet.action(tr(stored?R.string.replace_key:R.string.enter_key),()->{
            enteringKey=true;
            startActivityForResult(new Intent(this,KeyEntry.class),KEY_ENTRY);
        });
        if(firstRun){
            sheet.link("language",tr(R.string.language),Luma.language(),this::languageOptions);
            sheet.action(tr(R.string.settings),this::options);
        }
        if(stored)sheet.danger(tr(R.string.remove_key),this::removeKey);
        if(!firstRun)sheet.action(tr(R.string.back),back);
    }
    private void removeKey(){
        welcome=false;
        Runnable back=()->connection(false);
        sheet.page("GPT-Live",tr(R.string.confirm_remove_key),tr(R.string.keep_data),back);
        sheet.action(tr(R.string.cancel),back);
        sheet.danger(tr(R.string.remove_key),()->{
            DeviceKey.forget(prefs);
            connection(true);
        });
    }
    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
        if(request!=KEY_ENTRY)return;
        enteringKey=false;
        if(result==RESULT_OK)idle(tr(R.string.key_saved));
        else connection(welcome);
    }
    private void frames(){
        boolean enabled=prefs.getBoolean("frames",false);
        if(enabled){prefs.edit().putBoolean("frames",false).apply();options(FRAMES);return;}
        sheet.page(tr(R.string.settings),tr(R.string.allow_frames),
            tr(R.string.frames_note),()->options(FRAMES));
        sheet.action(tr(R.string.allow_on_request),()->{prefs.edit().putBoolean("frames",true).apply();options(FRAMES);});
        sheet.action(tr(R.string.cancel),()->options(FRAMES));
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
        Runnable back=()->options(AUDIO);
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
        Runnable back=()->options(MEMORY);
        sheet.page(tr(R.string.settings),tr(R.string.memory),
            tr(R.string.memory_note),back);
        sheet.link("memory",tr(R.string.shared_entries),"",()->{
            memoryOpen=true;startActivity(new Intent(this,MemoryEditor.class));
        });
        if(prefs.contains("recall")&&!VoiceProfiles.personal(this))
            sheet.link("memory",tr(R.string.old_entries),"",()->{
                memoryOpen=true;startActivity(new Intent(this,MemoryEditor.class).putExtra("legacy",true));
            });
        sheet.link("user",tr(R.string.personal_entries),"",()->{
            memoryOpen=true;startActivity(new Intent(this,SpeakerSetup.class));
        });
        boolean automatic=prefs.getBoolean("sharedAuto",true);
        sheet.toggle("memory",tr(R.string.auto_shared),automatic,()->{
            Memory.invalidatePending();prefs.edit().putBoolean("sharedAuto",!automatic).apply();memoryOptions();
        });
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
        if(!ready()){connection(true);return;}
        if(checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){
            asking=true;requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO},1);return;
        }
        talking=true;
        int id=generation;
        if(Remote.active!=null&&Settings.canDrawOverlays(this)){
            if(Handset.running()){Handset.cancel();finish();return;}
            bubble.say(tr(R.string.listening));
            ResultReceiver ready=new ResultReceiver(ui){
                @Override protected void onReceiveResult(int result,Bundle extras){
                    if(generation!=id||isFinishing())return;
                    startingOverlay=false;
                    if(result==1)finish();else fail(tr(R.string.panel_failed));
                }
            };
            try{
                startForegroundService(new Intent(this,Handset.class).putExtra("started",ready));
                startingOverlay=true;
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
            public void heard(String text){}
            public void failed(String reason){safe(id,()->fail(reason));}
        });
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
    private void fail(String reason){
        stop();sheet.hide();bubble.setVisibility(View.VISIBLE);bubble.say(reason);ui.postDelayed(close,4800);
    }
    private void stop(){
        stopPicking();generation++;talking=startingOverlay=false;ui.removeCallbacks(close);ui.removeCallbacks(liveTimeout);
        if(speech!=null){speech.cancel();speech=null;}
        if(live!=null){live.stop();live=null;}
        if(focus!=null){getSystemService(AudioManager.class).abandonAudioFocusRequest(focus);focus=null;}
        if(bubble!=null)bubble.level(0);
    }
    // A singleTask intent can synchronously pause and resume this same panel.
    @Override protected void onPause(){
        super.onPause();
        stopPicking();
        if(isFinishing())stop();
        else if(!asking&&!profilesOpen&&!enteringKey&&!memoryOpen&&!updatesOpen)ui.post(leave);
    }
    @Override protected void onResume(){
        super.onResume();ui.removeCallbacks(leave);
        if(profilesOpen){profilesOpen=false;options(PROFILES);}
        if(memoryOpen){memoryOpen=false;memoryOptions();}
        if(updatesOpen){updatesOpen=false;options(UPDATES);}
    }
    @Override protected void onDestroy(){
        stopPicking();if(current.get()==this)current.clear();
        ui.removeCallbacks(leave);stop();super.onDestroy();
    }
}
