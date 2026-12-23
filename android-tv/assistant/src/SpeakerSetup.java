package io.github.materacl.luma;

import static io.github.materacl.luma.Luma.tr;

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
    private final String[] PHRASES={
        tr(R.string.phrase_one),
        tr(R.string.phrase_two),
        tr(R.string.phrase_three)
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
            if(prompts.setLanguage(Luma.locale())>=0&&prompts.getVoice()!=null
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
        if(text.equals(tr(R.string.delete))||text.startsWith(tr(R.string.clear)))sheet.danger(text,op);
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
        clear();page(tr(R.string.profile),message,tr(R.string.profile_settings));
        button(tr(R.string.done),this::exit);
    }
    private void menu(){menu(0);}
    private void menu(int focus){
        clear();name="";seed="";legacy=null;
        List<String> list;
        try{list=VoiceProfiles.names(this);}
        catch(Exception e){direct=true;notice(tr(R.string.voice_store_unavailable));return;}
        boolean enabled=VoiceProfiles.enabled(this);
        sheet.page(tr(R.string.settings),tr(R.string.profiles),list.isEmpty()?
            tr(R.string.new_profile_note):"",this::finish);
        sheet.focus(focus);
        sheet.link("add",tr(R.string.create_profile),"",this::consent);
        if(!list.isEmpty()){
            sheet.toggle("mic",tr(R.string.voice_match),enabled,()->{VoiceProfiles.enable(this,!enabled);menu(1);});
            sheet.link("user",tr(R.string.spoken_name),VoiceProfiles.trustNames(this)?tr(R.string.on):tr(R.string.off),this::nameOptions);
            sheet.divider();
            for(String user:list)sheet.link("user",user,"",()->manage(user));
            sheet.divider();
            sheet.danger(tr(R.string.delete_all),()->remove(null));
        }
        button(tr(R.string.back),this::finish);
    }
    private void nameOptions(){
        boolean enabled=VoiceProfiles.trustNames(this);
        Runnable back=()->menu(2);
        sheet.page(tr(R.string.profiles),tr(R.string.spoken_name),
            tr(R.string.spoken_name_note),back);
        sheet.action(enabled?tr(R.string.disable):tr(R.string.allow_names),()->{
            VoiceProfiles.trustNames(this,!enabled);back.run();
        });
        sheet.action(tr(R.string.back),back);
    }
    private void manage(String user){
        try{
            VoiceProfiles.Person p=VoiceProfiles.find(this,user);
            if(p==null){menu();return;}
            if(!p.personal()){
                page(tr(R.string.youtube_link),user,tr(R.string.legacy_voice));
                button(tr(R.string.enable_memory),()->{legacy=user;seed=People.nameAllowed(user)?user:"";consent();});
            }else{
                page(tr(R.string.user),user,p.youtube.isEmpty()?tr(R.string.unlinked):tr(R.string.youtube_profile)+p.youtube);
                button("YouTube",()->youtube(user,p.youtube));
                button(tr(R.string.memory),()->personalMemory(p));
            }
            button(tr(R.string.delete),()->remove(user));button(tr(R.string.back),this::menu);
        }catch(Exception e){notice(tr(R.string.profile_error));}
    }
    private void personalMemory(VoiceProfiles.Person p){
        boolean enabled=getSharedPreferences("voice",0).getBoolean("memory",true);
        page(tr(R.string.memory_for)+p.name,p.automatic?tr(R.string.auto_on):tr(R.string.only_asked),
            (enabled?"":tr(R.string.all_paused))+
            tr(R.string.auto_note),()->manage(p.name));
        sheet.link("memory",tr(R.string.manage_entries),"",()->{
            if(VoiceProfiles.enabled(this)&&VoiceProfiles.trustNames(this)){
                startActivity(new Intent(this,MemoryEditor.class).putExtra("owner",p.id));
                return;
            }
            Runnable back=()->personalMemory(p);
            page(tr(R.string.memory),tr(R.string.manage_entries),tr(R.string.editor_locked),back);
            button(tr(R.string.back),back);
        });
        button(p.automatic?tr(R.string.auto_disable):tr(R.string.auto_enable),()->{
            try{
                if(VoiceProfiles.automatic(this,p,!p.automatic))personalMemory(VoiceProfiles.find(this,p.name));
                else notice(tr(R.string.settings_error));
            }catch(Exception e){notice(tr(R.string.profile_error));}
        });
        button(tr(R.string.clear_memory),()->{
            page(tr(R.string.personal_memory),tr(R.string.remove_entries)+p.name+tr(R.string.close_question),tr(R.string.keep_voice),()->personalMemory(p));
            button(tr(R.string.back),()->personalMemory(p));
            button(tr(R.string.clear),()->notice(Memory.erase(this,p.id)?tr(R.string.memory_cleared):tr(R.string.memory_error)));
        });
        button(tr(R.string.back),()->manage(p.name));
    }
    private void remove(String profile){
        Runnable back=profile==null?this::menu:()->manage(profile);
        page(tr(R.string.deletion),profile==null?tr(R.string.delete_profiles):tr(R.string.delete_named)+profile+tr(R.string.close_question),
            tr(R.string.delete_note),back);
        button(tr(R.string.cancel),back);
        button(tr(R.string.delete),()->{
            try{if(profile==null?VoiceProfiles.erase(this):VoiceProfiles.remove(this,profile))menu();
                else notice(tr(R.string.delete_error));}
            catch(Exception e){notice(tr(R.string.delete_error));}
        });
    }
    private void youtube(String user,String current){
        page(tr(R.string.services),tr(R.string.youtube_name),
            tr(R.string.youtube_hint),direct?this::exit:()->manage(user));
        EditText value=field(tr(R.string.youtube_field),current);
        button(tr(R.string.save),()->{
            try{
                if(VoiceProfiles.link(this,user,value.getText().toString().trim()))notice(tr(R.string.link_updated));
                else sheet.error(value,tr(R.string.name_only));
            }catch(Exception e){notice(tr(R.string.link_error));}
        });
        button(tr(R.string.back),sheet::back);
    }
    private void consent(){
        page(tr(R.string.personal_profile),tr(R.string.consent_title),
            (legacy==null?tr(R.string.consent_samples):tr(R.string.use_sample)+legacy+tr(R.string.close_space))+
            tr(R.string.consent_privacy)+
            tr(R.string.consent_cloud));
        button(tr(R.string.agree),()->{
            if(checkSelfPermission(Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED)enterName("");
            else requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO},1);
        });
        button(tr(R.string.cancel),this::exit);
    }
    @Override public void onRequestPermissionsResult(int code,String[] permissions,int[] results){
        super.onRequestPermissionsResult(code,permissions,results);
        if(code==1&&results.length>0&&results[0]==PackageManager.PERMISSION_GRANTED)enterName("");else exit();
    }
    private void enterName(String hint){
        page(tr(R.string.intro),tr(R.string.ask_name),hint+tr(R.string.name_hint));
        EditText input=field(tr(R.string.your_name),seed);
        if(seed.isEmpty())button(tr(R.string.say_name),this::dictate);
        button(tr(R.string.next),()->{
            String value=input.getText().toString().trim();
            if(!People.nameAllowed(value)){sheet.error(input,tr(R.string.invalid_name));return;}
            try{
                List<String> list=VoiceProfiles.names(this);
                if(legacy==null&&list.size()>=12){notice(tr(R.string.profile_limit));return;}
                for(String s:list)if(!s.equals(legacy)&&Recall.norm(s).equals(Recall.norm(value))){
                    sheet.error(input,tr(R.string.duplicate_name));return;
                }
            }catch(Exception e){notice(tr(R.string.list_error));return;}
            name=value;
            if(legacy==null)prompt(0,"");else confirm();
        });
        if(!seed.isEmpty())button(tr(R.string.repeat_name),this::dictate);
        button(tr(R.string.cancel),this::exit);
    }
    private void dictate(){
        int id=++generation;running=true;
        page(tr(R.string.intro),tr(R.string.name_listen),tr(R.string.name_privacy));
        button(tr(R.string.manual_name),()->{clear();enterName("");});
        dictation=new Speech(this,new Speech.Listener(){
            public void level(float power){runOnUiThread(()->{if(id==generation)sheet.power(power);});}
            public void partial(String text){}
            public void heard(String text){finishName(People.display(text));}
            public void failed(String reason){finishName("");}
            private void finishName(String value){
                runOnUiThread(()->{
                    if(id!=generation)return;
                    clear();seed=People.nameAllowed(value)?value:"";
                    enterName(seed.isEmpty()?tr(R.string.name_unclear):tr(R.string.check_name));
                });
            }
        });
        dictation.listen(null);
    }
    private void prompt(int i,String hint){
        page(tr(R.string.sample_count)+(i+1)+tr(R.string.of)+samples.length,i==0?tr(R.string.nice_to_meet)+name+"!":tr(R.string.next_phrase),
            hint+tr(R.string.record_hint));
        sheet.note(tr(R.string.open_quote)+PHRASES[i]+tr(R.string.close_quote));
        button(tr(R.string.record),()->record(i));button(tr(R.string.cancel),this::exit);
    }
    private void status(int id,String text){
        runOnUiThread(()->{if(generation==id&&running){sheet.power(0);sheet.message(text);speak("");}});
    }
    private void record(int i){
        final int id=++generation;running=true;
        page(tr(R.string.sample_count)+(i+1)+tr(R.string.of)+samples.length,tr(R.string.mic_ready),"");
        sheet.note(tr(R.string.open_quote)+PHRASES[i]+tr(R.string.close_quote));
        progress=sheet.progress();
        button(tr(R.string.cancel),this::exit);
        new Thread(()->{
            byte[] pcm=new byte[RemotePcm.HZ*2*7];
            try{
                VoiceProfiles.warmup(getApplicationContext());
                if(generation!=id)return;
                AudioRecord mic=new Speech(this,null).enrollmentMic();
                try{
                    int pos=0,display=0;
                    long until=SystemClock.elapsedRealtime()+9500;
                    status(id,tr(R.string.speak_now));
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
                status(id,tr(R.string.check_sample));
                double[] vector=VoiceProfiles.analyze(getApplicationContext(),pcm,190,()->id==generation);
                runOnUiThread(()->{
                    if(id!=generation){if(vector!=null)Arrays.fill(vector,0);return;}
                    running=false;
                    if(vector==null){prompt(i,tr(R.string.too_short));return;}
                    samples[i]=vector;
                    if(i+1<samples.length)prompt(i+1,"");else confirm();
                });
            }catch(Exception|LinkageError e){
                runOnUiThread(()->{if(id==generation){running=false;prompt(i,tr(R.string.remote_failed));}});
            }finally{Arrays.fill(pcm,(byte)0);}
        },"luma-enroll").start();
    }
    private void confirm(){
        if(legacy==null){
            double[] mean=VoiceMatch.enroll(samples);
            if(mean==null){clear();prompt(0,tr(R.string.mismatch));return;}
            Arrays.fill(mean,0);
        }
        page(tr(R.string.personal_profile),tr(R.string.remember_as)+name+tr(R.string.close_question),
            tr(R.string.profile_consent)+
            (legacy==null?tr(R.string.optional_youtube):tr(R.string.keep_youtube)+legacy+tr(R.string.close_sentence)));
        button(tr(R.string.remember_me),()->{
            double[] v=legacy==null?VoiceMatch.enroll(samples):null;
            try{
                boolean ok=legacy==null?v!=null&&VoiceProfiles.save(this,name,"",v):VoiceProfiles.upgrade(this,legacy,name);
                if(!ok){notice(tr(R.string.save_error));return;}
                clear();
                boolean memory=getSharedPreferences("voice",0).getBoolean("memory",true);
                page(tr(R.string.profile_ready),tr(R.string.welcome)+name+".",
                    memory?tr(R.string.try_memory):
                    tr(R.string.memory_paused));
                button(tr(R.string.done),this::exit);
                if(legacy==null)button(tr(R.string.link_youtube),()->youtube(name,""));
            }catch(Exception e){notice(tr(R.string.vault_error));}
            finally{if(v!=null)Arrays.fill(v,0);}
        });
        button(tr(R.string.dont_save),this::exit);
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
