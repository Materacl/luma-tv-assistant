package io.github.materacl.luma;

import static io.github.materacl.luma.Luma.tr;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;
import android.os.SystemClock;
import android.util.Base64;
import android.util.Log;
import java.io.*;
import java.util.*;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.WebSocket;
import okhttp3.WebSocketListener;
import okio.ByteString;
import org.json.JSONObject;

/** One TV-side GPT-Live client for the handheld remote and the PC. */
final class Live extends WebSocketListener {
    interface Listener {
        void ready();
        void input(String delta,boolean fresh,boolean interrupt);
        void transcript(String delta);
        void failed(String message);
        default void setup(String name){}
        default void pcm(byte[] data){}
        default void playback(float level){}
        default void quiet(int secondsLeft){}
        default void progress(String label){}
    }
    private static final String URL="wss://api.openai.com/v1/live/sessions";
    private static final Set<String> BASIC=Set.of("home","time","date","settings");
    private static final OkHttpClient BASE=new OkHttpClient.Builder().connectTimeout(6,TimeUnit.SECONDS)
        .pingInterval(18,TimeUnit.SECONDS).followRedirects(false).followSslRedirects(false)
        .retryOnConnectionFailure(false).build();
    private final Context app;
    private final Listener listener;
    private final boolean desktop;
    private final ArrayBlockingQueue<byte[]> audio=new ArrayBlockingQueue<>(64);
    private static final class Frame {
        final ByteString pcm;
        final byte[] source;
        final boolean quiet;
        Frame(byte[] data,int length,double rms,byte[] remote){
            pcm=ByteString.of(data,0,length);
            source=remote==null?null:remote.clone();
            quiet=rms<45;
        }
        void wipe(){if(source!=null)Arrays.fill(source,(byte)0);}
    }
    private final ArrayBlockingQueue<Frame> pending=new ArrayBlockingQueue<>(375);
    private final Set<String> seen=new HashSet<>();
    private final Conversation flow=new Conversation(now());
    private final TvScreen screen=new TvScreen();
    private final ExecutorService uiTasks=Executors.newSingleThreadExecutor();
    private final Navigation steps=new Navigation();
    private Memory memory;
    private final Memory shared;
    private final MemoryScope.Choice choice=new MemoryScope.Choice();
    private final boolean personalMode,youtubeTask,allowNames;
    private VoiceProfiles.Person speaker;
    private String sessionOwner="";
    private boolean skipAuto;
    private volatile boolean openingSetup;
    boolean startingSetup(){return openingSetup;}
    private final android.os.Handler ui=new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable beginSetup=this::beginSetup;
    private final VoiceMatch.Audio voice;
    private boolean checkedVoice,autoTask;
    private volatile boolean identifying;
    private final StringBuilder spoken=new StringBuilder();
    private String lastQuery="",suggestion="";
    private boolean contextSent;
    private boolean memoryAction,cancelled,profileTask,profileReply,truncated;
    private volatile boolean answered;
    private volatile int turn;
    private static Live active;
    private final long openedAt=now();
    private volatile long readyAt, sentBytes;
    private volatile boolean hasInput,hasOutput;
    private volatile WebSocket ws;
    private volatile boolean closed,flush,started;
    private volatile String waiting;
    private volatile long actionDeadline;
    private int retries;
    private String previous="";
    private static long now(){return SystemClock.elapsedRealtime();}
    Live(Context ctx,boolean pc,Listener l){
        app=ctx.getApplicationContext();desktop=pc;listener=l;
        personalMode=VoiceProfiles.personal(app);
        youtubeTask=!pc&&VoiceProfiles.hasYouTube(app);
        memory=personalMode?null:new Memory(app);
        shared=Memory.shared(app);
        voice=!pc&&VoiceProfiles.enabled(app)?new VoiceMatch.Audio():null;
        allowNames=voice!=null&&personalMode&&VoiceProfiles.trustNames(app);
    }
    boolean start(){
        synchronized(Live.class){
            if(active!=null)return false;
            active=this;
        }
        PlayerCapture.startBuffer(()->!closed);
        new Thread(this::connect,"luma-connect").start();
        return true;
    }
    static OkHttpClient http(){return BASE;}
    private void connect(){
        try{
            OkHttpClient client=http();
            String key=DeviceKey.read(app);
            Request req=new Request.Builder().url(URL).header("Authorization","Bearer "+key).build();
            synchronized(this){if(!closed)ws=client.newWebSocket(req,this);}
        }catch(Exception e){fail(tr(R.string.key_error));}
    }
    @Override public void onOpen(WebSocket socket,Response r){
        if(closed){socket.cancel();return;}
        try(InputStream f=app.getResources().openRawResource(
             Luma.russian()?R.raw.live_ru:R.raw.live)){
            JSONObject config=new JSONObject(new String(f.readAllBytes(),StandardCharsets.UTF_8));
            JSONObject session=config.getJSONObject("session");
            JSONObject agent=session.getJSONObject("delegation").getJSONObject("responses");
            if(youtubeTask){
                String rule=tr(R.string.yt_auto)+
                    tr(R.string.yt_name)+
                    tr(R.string.yt_priority)+
                    tr(R.string.yt_boundaries);
                agent.put("instructions",agent.getString("instructions")+rule);
                session.put("instructions",session.getString("instructions")+tr(R.string.yt_delegate));
            }
            String guard=tr(R.string.context_guard)+tr(R.string.save_guard)+tr(R.string.household_guard);
            if(allowNames)guard+=tr(R.string.accept_name)+
                tr(R.string.name_priority)+
                tr(R.string.name_guard);
            String policy=tr(R.string.context_when)+
                    tr(R.string.context_once)+
                    tr(R.string.memory_when)+
                    tr(R.string.memory_skip);
            agent.put("instructions",agent.getString("instructions")+guard+policy);
            session.put("instructions",session.getString("instructions")+guard+
                tr(R.string.delegate_context)+
                (personalMode?tr(R.string.voice_checked):tr(R.string.shared_mode)));
            socket.send(config.toString());
        }catch(Exception e){fail(tr(R.string.live_config_failed));}
    }
    static double rms(byte[] data,int length){
        double sum=0;
        for(int i=1;i<length;i+=2){
            int s=(data[i]<<8)|(data[i-1]&255);
            sum+=(double)s*s;
        }
        return Math.sqrt(sum*2/Math.max(1,length));
    }
    boolean audio(byte[] data,int length){return audio(data,length,null);}
    boolean remoteAudio(byte[] data,byte[] original){
        return audio(data,data.length,voice==null?null:original);
    }
    private boolean audio(byte[] data,int length,byte[] original) {
        if(closed||length<2||length>4800||(length&1)!=0)return false;
        double energy=rms(data,length);
        flow.mic(energy,now());
        return pending.offer(new Frame(data,length,energy,original));
    }
    private void transmit(){
        int last=-1;
        AudioPacer pace=new AudioPacer();
        try{
            while(!closed){
                Frame frame=pending.poll(150,TimeUnit.MILLISECONDS);
                if(closed)return;
                long t=now();
                if(waiting!=null&&t>=actionDeadline)timeout(t);
                long left=waiting!=null?Conversation.IDLE_MS:flow.remaining(t);
                if(left==0){fail(tr(R.string.silence));return;}
                int seconds=(int)((left+999)/1000);
                if(last!=seconds){last=seconds;listener.quiet(seconds);}
                if(frame==null)continue;
                ByteString next=frame.pcm;
                if(pace.skipQuiet(next.size(),frame.quiet,pending.size())){frame.wipe();continue;}
                long delay=pace.waitMs(now());
                if(delay>0)Thread.sleep(delay);
                while(!closed && ws.queueSize()>16000){
                    if(now()-t>3500){fail(tr(R.string.live_slow));return;}
                    Thread.sleep(10);
                }
                if(closed)return;
                if(frame.source!=null){voice.add(frame.source);frame.wipe();}
                if(!ws.send("{\"type\":\"session.input_audio.append\",\"audio\":\""+next.base64()+"\"}")){
                    fail(tr(R.string.live_lost));return;
                }
                pace.sent(next.size(),now());
                sentBytes+=next.size();
            }
        }catch(InterruptedException ignored){Thread.currentThread().interrupt();}
    }
    private synchronized void timeout(long t){
        if(waiting!=null && t>=actionDeadline)
            complete(waiting,tr(R.string.action_timeout));
    }
    private synchronized void complete(String id,Object status) {
        if(closed||id==null||!id.equals(waiting)||ws==null)return;
        flow.touch(now());
        waiting=null;identifying=false;
        JSONObject item=new JSONObject(Map.of("type","function_call_output","call_id",id,"output",status));
        if(!ws.send(new JSONObject(Map.of("type","response.item.create","item",item)).toString())||
            !ws.send("{\"type\":\"response.create\"}"))fail(tr(R.string.live_down));
    }
    private final People.NamedSession named=new People.NamedSession();
    private final Recall.PendingSave pendingSave=new Recall.PendingSave();
    private String introductionChecked="";
    private boolean introduced;
    private void applyIntroduction(String phrase){
        if(!allowNames||truncated||cancelled||phrase.isEmpty()||phrase.equals(introductionChecked))return;
        introductionChecked=phrase;
        boolean reply=pendingSave.expects(turn,now(),Memory.revision());
        if(!VoiceProfiles.enabled(app)||!VoiceProfiles.trustNames(app)||!reply&&!People.mightIntroduce(phrase))return;
        try{
            List<String> names=VoiceProfiles.names(app);
            if(!named.introduce(phrase,names)&&!(reply&&named.answerName(phrase,names)))return;
            introduced=true;checkedVoice=true;
            speaker=null;sessionOwner="";memory=null;
            skipAuto=false;contextSent=false;
            VoiceProfiles.Person p=named.selected().isEmpty()?null:VoiceProfiles.find(app,named.selected());
            if(p!=null&&p.personal()){
                speaker=p;sessionOwner=p.id;memory=new Memory(app,p);
                skipAuto=p.youtube.isEmpty();
                Log.i("Luma","speaker=explicit_name");
                if(!closed)listener.progress("Luma · "+p.name);
            }else Log.i("Luma","speaker=name_not_found");
        }catch(Exception e){
            checkedVoice=true;speaker=null;memory=null;sessionOwner="";named.clear();
            Log.i("Luma","speaker=name_unavailable");
        }
    }
    private void restoreIdentity(){
        if(named.selected()!=null){
            checkedVoice=true;
            if(!VoiceProfiles.trustNames(app)||!VoiceProfiles.enabled(app)){
                named.clear();sessionOwner="";speaker=null;
            }
        }
        if(speaker!=null){
            try{
                VoiceProfiles.Person refreshed=VoiceProfiles.enabled(app)?VoiceProfiles.find(app,speaker.name):null;
                speaker=refreshed!=null&&refreshed.id.equals(speaker.id)?refreshed:null;
            }catch(Exception e){speaker=null;}
        }
        if(personalMode)memory=checkedVoice&&speaker!=null&&speaker.personal()?new Memory(app,speaker):null;
        skipAuto=speaker!=null&&speaker.youtube.isEmpty();
    }
    private synchronized void rememberTurn(){
        // Wait for the full turn, including a possible "это не запоминай" at the end.
        String phrase=spoken.toString().trim();
        applyIntroduction(phrase);
        if(!introduced&&!truncated&&!memoryAction&&!cancelled&&(!profileTask||!lastQuery.isEmpty())&&answered
                &&!phrase.isEmpty()&&!YouTubeProfiles.mentions(phrase)){
            if(MemoryScope.automatic(phrase))shared.learnShared(phrase,speaker);
            else if(memory!=null&&memory.personal())memory.recent(phrase,lastQuery,suggestion);
            else if(personalMode&&voice!=null&&!checkedVoice&&!Preferences.extract(phrase).isEmpty())
                Memory.verifyLater(app,phrase,voice.utterance(),sessionOwner);
        }
        introductionChecked="";introduced=false;
        spoken.setLength(0);lastQuery=suggestion="";memoryAction=answered=truncated=contextSent=false;
    }
    private synchronized void addInput(String delta,boolean fresh){
        boolean abort=(waiting!=null||steps.started()&&!answered)&&Navigation.cancel(delta);
        if(fresh||abort){
            profileReply=!abort&&!cancelled&&!screen.profileVerified(turn)&&
                (profileTask||YouTubeProfiles.request(spoken.toString())&&YouTubeProfiles.safeRequest(spoken.toString(),false));
            turn++;steps.newTurn();previous="";
            pendingSave.finishTurn(turn,spoken.toString(),abort||truncated||cancelled);
            choice.advance(turn,spoken.toString(),abort||truncated||cancelled);
            if(abort){audio.clear();flush=true;}
            if(waiting!=null)complete(waiting,tr(R.string.interrupted));
            if(abort)cancelled=true;
            rememberTurn();
            cancelled=abort;
            profileTask=autoTask=checkedVoice=skipAuto=false;
            restoreIdentity();
        }
        if(spoken.length()+delta.length()>512)truncated=true;
        if(!truncated)spoken.append(delta);
        ui.removeCallbacks(beginSetup);
        if(!desktop&&!cancelled&&People.setupName(spoken.toString().trim())!=null)
            ui.postDelayed(beginSetup,1050);
    }
    private synchronized void beginSetup(){
        if(desktop||closed||cancelled)return;
        String seed=People.setupName(spoken.toString().trim());
        if(seed==null)return;
        memoryAction=true;cancelled=true;openingSetup=true;
        stop();
        listener.setup(seed);
    }
    private synchronized void tool(JSONObject ev)throws Exception{
        if(!"response.output_item.done".equals(ev.optString("type"))||closed)return;
        JSONObject item=ev.optJSONObject("item");
        if(item==null||!"function_call".equals(item.optString("type")))return;
        String call=item.getString("call_id");
        if(!seen.add(call)||waiting!=null)return;
        JSONObject args=new JSONObject(item.optString("arguments","{}"));
        String name=args.optString("action","");
        String fn=item.optString("name","");
        long t=now();
        actionDeadline=t+("watch_video".equals(fn)?27000:11500);flow.touch(t);waiting=call;
        if(!hasInput||spoken.length()==0||cancelled||!steps.step()){
            complete(call,tr(R.string.new_request));return;
        }
        int currentTurn=turn;
        String request=spoken.toString().trim();
        if(People.setupName(request)!=null){
            memoryAction=true;
            complete(call,desktop?tr(R.string.remote_enrollment):tr(R.string.enrollment_intent));
            return;
        }
        applyIntroduction(request);
        boolean allowImage=app.getSharedPreferences("voice",Context.MODE_PRIVATE).getBoolean("frames",false);
        boolean control="control_tv".equals(fn)&&args.length()==1&&
            (BASIC.contains(name)||Actions.APPS.containsKey(name)||Actions.DIRECTION.contains(name)
              ||Actions.VOLUME.containsKey(name)||Actions.MEDIA.containsKey(name));
        boolean recall="memory".equals(fn)&&args.length()==2;
        // A generic memory.read proposed by the model must not expand an ordinary question into a profile dump.
        boolean narrow=recall&&"read".equals(args.optString("operation"))&&!RecallSearch.browse(request);
        boolean contextTool=narrow||"personal_context".equals(fn)&&(args.length()==0||args.length()==1&&args.has("preference"));
        boolean saving=recall&&"save".equals(args.optString("operation"));
        if(saving&&truncated){
            complete(call,tr(R.string.memory_format));return;
        }
        boolean useMemory=app.getSharedPreferences("voice",0).getBoolean("memory",true);
        if((saving||contextTool||recall&&"read".equals(args.optString("operation")))&&!useMemory){
            pendingSave.clear();choice.clear();
            complete(call,tr(R.string.memory_paused));return;
        }
        if(contextTool){
            if(RecallSearch.skip(request)){
                complete(call,tr(R.string.no_context));return;
            }
            String quote=args.optString("preference","").trim();
            if(quote.length()<=180&&!quote.isEmpty())suggestion=quote;
            if(contextSent){
                complete(call,tr(R.string.context_sent));return;
            }
        }
        boolean profile="youtube_profile".equals(fn);
        boolean youtubeAction=profile||"search_youtube".equals(fn);
        boolean needApp=MemoryScope.mediaRequest(request)&&("search_youtube".equals(fn)||
            control&&Actions.APPS.containsKey(name));
        if(useMemory&&!contextTool&&!recall&&!profileTask&&!contextSent&&!RecallSearch.skip(request)&&
                (needApp||personalMode&&voice!=null&&!checkedVoice&&("search_youtube".equals(fn)||"watch_video".equals(fn)))){
            complete(call,tr(R.string.get_context));
            return;
        }
        if(youtubeTask&&!skipAuto&&!profileTask&&(YouTubeProfiles.own(request)||
                YouTubeProfiles.playback(request,youtubeAction)&&(youtubeAction||"see_screen".equals(fn)||control&&"youtube".equals(name))))
            autoTask=true;
        if(!contextTool&&!recall&&!screen.profileVerified(currentTurn)&&(profile||profileTask||autoTask||
                YouTubeProfiles.request(request)||YouTubeProfiles.forbiddenRequest(request))){
            if(!autoTask&&!YouTubeProfiles.safeRequest(request,profileReply)){
                complete(call,tr(R.string.yt_clarify));return;
            }
            profileTask=true;
            if(!profile&&!(control&&"youtube".equals(name))){
                complete(call,tr(R.string.yt_look));return;
            }
        }
        boolean identify=voice!=null&&!checkedVoice&&(profile&&autoTask||personalMode&&(recall||contextTool));
        boolean auto=autoTask;
        boolean forYoutube=auto||youtubeTask&&YouTubeProfiles.playback(request,true);
        if(identify){identifying=true;actionDeadline+=18000;}
        if(!TvScreen.TOOLS.contains(fn)&&!recall&&!control&&!contextTool){complete(call,tr(R.string.unknown_command));return;}
        if(recall&&!contextTool)memoryAction=true;
        Log.i("Luma","UI tool="+fn);
        if(!control)listener.progress(identify&&speaker==null?tr(R.string.identifying):contextTool||recall?tr(R.string.checking_memory):
            profile?tr(R.string.yt_profiles):fn.equals("watch_video")?tr(R.string.analyzing):
            fn.equals("search_youtube")?tr(R.string.searching):fn.equals("see_screen")?tr(R.string.reading_screen):
            fn.equals("type_text")?tr(R.string.typing):tr(R.string.verifying));
        java.util.function.BooleanSupplier valid=()->!closed && call.equals(waiting) && currentTurn==turn && now()<actionDeadline;
        uiTasks.execute(()->{
            try {
                if(!valid.getAsBoolean())return;
                if(identify){
                    VoiceProfiles.Person match=VoiceProfiles.recognize(app,voice.utterance(),forYoutube,valid);
                    synchronized(this){
                        if(!valid.getAsBoolean())return;
                        checkedVoice=true;
                        if(match==null&&speaker!=null&&speaker.personal()&&VoiceProfiles.enabled(app))match=speaker;
                        speaker=match;
                        if(match!=null&&match.personal()){
                            if(!sessionOwner.isEmpty()&&!sessionOwner.equals(match.id)){
                                fail(tr(R.string.speaker_changed));return;
                            }
                            sessionOwner=match.id;
                            memory=new Memory(app,match);
                            listener.progress("Luma · "+match.name);
                        }
                        if(match!=null&&match.youtube.isEmpty())skipAuto=true;
                    }
                }
                VoiceProfiles.Person who;
                Memory bank;
                synchronized(this){
                    if(!valid.getAsBoolean())return;
                    who=speaker;bank=memory;
                }
                Object response;
                if(contextTool||recall){
                    response=memoryReply(bank,who,args,request,contextTool,saving,valid);
                }else if(control)response=Actions.onBox(app,name,valid);
                else if(auto&&profile&&(who==null||!VoiceProfiles.enabled(app)))
                    response=tr(R.string.ask_profile);
                else if(auto&&profile&&who.youtube.isEmpty()){
                    synchronized(this){if(valid.getAsBoolean()){autoTask=profileTask=false;skipAuto=true;}}
                    response=tr(R.string.no_yt_link);
                }else response=screen.run(fn,args,valid,allowImage,currentTurn,request,auto&&who!=null?who.youtube:"");
                synchronized(this){
                    if(!valid.getAsBoolean())return;
                    if(contextTool)contextSent=true;
                    if("search_youtube".equals(fn)&&response instanceof org.json.JSONArray)lastQuery=args.optString("query");
                    complete(call,response);
                }
            }catch(Exception ex){
                Log.i("Luma","UI stopped "+ex.getClass().getSimpleName());
                complete(call,tr(R.string.action_failed));
            }
        });
    }
    private Object memoryReply(Memory bank,VoiceProfiles.Person who,JSONObject args,String request,
                               boolean contextTool,boolean saving,java.util.function.BooleanSupplier valid)throws Exception{
        String op=args.optString("operation");
        String original=request;
        Memory target=bank;
        boolean commit=false;
        synchronized(this){
            if(!valid.getAsBoolean())return tr(R.string.interrupted);
            boolean canName=allowNames&&VoiceProfiles.trustNames(app)&&VoiceProfiles.enabled(app);
            String latest=spoken.toString().trim();
            boolean unchanged=!truncated&&(request.equals(latest)||!latest.contains("?")&&
                Recall.safe(latest)&&Recall.norm(request).equals(Recall.norm(latest)));
            boolean resolving=saving||contextTool||"read".equals(op);
            if(!unchanged&&(saving||!resolving))return tr(R.string.memory_format);
            MemoryScope.Target scope=null;
            if(unchanged&&resolving){
                String previous=choice.take(turn,now(),Memory.revision(),request);
                if(!previous.isEmpty()){
                    original=previous;
                    scope=MemoryScope.answer(request);
                }else if(canName&&introduced&&who!=null&&who.personal()){
                    previous=pendingSave.take(turn,now(),Memory.revision(),request,who.name);
                    if(!previous.isEmpty()){original=previous;scope=MemoryScope.Target.PERSONAL;}
                }
                if(scope==null){
                    String fact=Recall.directFact(request);
                    if(!fact.isEmpty()&&(saving||contextTool))scope=MemoryScope.explicit(request,fact);
                }
            }
            if(scope!=null){
                memoryAction=true;
                if(scope==MemoryScope.Target.SKIP)return tr(R.string.memory_format);
                if(scope==MemoryScope.Target.ASK){
                    choice.offer(request,turn,now(),Memory.revision());
                    return tr(R.string.ask_scope);
                }
                commit=true;
                target=scope==MemoryScope.Target.SHARED?shared:bank;
            }else if(!saving&&MemoryScope.asksForShared(request)){
                if("clear".equals(op)&&!MemoryScope.clearShared(request))return tr(R.string.no_memory_changes);
                target=shared;
            }
            if((commit||saving)&&target!=shared&&(target==null||!target.personal())){
                if(desktop)return tr(R.string.use_remote);
                if(!personalMode)return tr(R.string.create_for_memory);
                if(!VoiceProfiles.enabled(app))return tr(R.string.recognition_paused);
                if(canName&&commit&&pendingSave.offer(original,request,turn,now(),Memory.revision()))
                    return tr(R.string.ask_save_name);
                return tr(R.string.memory_unavailable)+(canName?tr(R.string.suggest_name):tr(R.string.longer));
            }
        }
        if(!valid.getAsBoolean())return tr(R.string.interrupted);
        if(commit){
            JSONObject save=new JSONObject().put("operation","save").put("value",Recall.directFact(original));
            return target.tool(save,original);
        }
        if(!contextTool&&target!=null)return target.tool(args,request);
        if(contextTool){
            if(target==shared){
                String result=shared.context(request);
                return result.isEmpty()?tr(R.string.no_matches):tr(R.string.shared_memory)+tr(R.string.memory_data)+result;
            }
            String selected=Memory.combined(app,bank,request);
            if(!selected.isEmpty()||bank!=null){
                String owner=who!=null&&who.personal()?"Luma · "+JSONObject.quote(who.name):"Android TV";
                return selected.isEmpty()?owner+tr(R.string.no_matches):owner+" "+selected;
            }
            if(!People.memoryQuestion(request)&&!People.mightIntroduce(request))return tr(R.string.no_matches);
        }
        if(desktop)return tr(R.string.use_remote);
        if(!VoiceProfiles.enabled(app))return tr(R.string.recognition_paused);
        if(allowNames&&named.selected()!=null)return tr(R.string.name_unknown);
        return tr(R.string.memory_unavailable)+(allowNames?tr(R.string.suggest_name):tr(R.string.longer));
    }
    private void fail(String msg){
        if(!closed){stop();listener.failed(msg);}
    }
    synchronized void stop(){
        if(closed)return;
        closed=true;pendingSave.clear();choice.clear();ui.removeCallbacks(beginSetup);
        rememberTurn();
        if(voice!=null){voice.close();for(Frame f:pending)f.wipe();}
        pending.clear();audio.clear();
        uiTasks.shutdownNow();
        synchronized(Live.class){if(active==this)active=null;}
        Log.i("Luma",(desktop?"PC":"RCU")+" elapsedMs="+(now()-openedAt)+
            " connectedMs="+(readyAt==0?0:now()-readyAt)+" sentMs="+(sentBytes/AudioPacer.BYTES_PER_MS)+
            " inputText="+hasInput+" outputText="+hasOutput);
        WebSocket current=ws;
        if(current!=null){
            if(started){
                current.send("{\"type\":\"session.close\"}");
                new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(()->current.cancel(),2200);
            }else current.cancel();
        }
    }
    private void playbackLevel(double energy){
        if(energy>95)listener.playback((float)Math.min(1,Math.sqrt(energy/3400)));
    }
    private void play() {
        AudioTrack track=null;
        try {
            track = new AudioTrack.Builder().setAudioAttributes(new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANT).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                .setAudioFormat(new AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setSampleRate(24000).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                .setBufferSizeInBytes(Math.max(4800,AudioTrack.getMinBufferSize(24000,AudioFormat.CHANNEL_OUT_MONO,
                    AudioFormat.ENCODING_PCM_16BIT))).build();
            track.play();
            while (!closed) {
                byte[] b=audio.poll(100,TimeUnit.MILLISECONDS);
                if(flush){flush=false;track.pause();track.flush();track.play();}
                if(b!=null&&!closed){
                    int written=track.write(b,0,b.length);
                    if(written>1&&!closed&&!flush)playbackLevel(rms(b,written));
                }
            }
        } catch (RuntimeException | InterruptedException e) {
            if (!closed) listener.failed(tr(R.string.no_audio));
        } finally { if (track!=null) track.release(); }
    }
    @Override public void onMessage(WebSocket socket,String text) {
        try {
            JSONObject data=new JSONObject(text);
            String kind=data.optString("type");
            if("session.closed".equals(kind)){
                socket.close(1000,null);
                if(!closed)fail(tr(R.string.live_ended));
                return;
            }
            if(closed||socket!=ws)return;
            switch(kind){
                case "session.started":
                    if(started)return;
                    readyAt=now();
                    started=true;
                    listener.ready();
                    new Thread(this::transmit,"voice-uplink").start();
                    if(!desktop)new Thread(this::play,"voice-output").start();
                    break;
                case "session.output_audio.delta":{
                    byte[] pcm=Base64.decode(data.getString("delta"),Base64.DEFAULT);
                    // The service sends silence between turns. Silence must not reset the idle clock.
                    double energy=rms(pcm,pcm.length);
                    if(energy>95)flow.touch(now());
                    if(desktop){
                        listener.pcm(pcm);
                        playbackLevel(energy);
                    }
                    else if(!audio.offer(pcm))fail(tr(R.string.audio_delay));
                    break;
                }
                case "session.input_transcript.delta":{
                    String delta=data.optString("delta");
                    if(delta.isEmpty())return;
                    hasInput=true;
                    flow.input(delta,data.optLong("start_ms",-1),data.optLong("end_ms",-1),now(),identifying);
                    addInput(delta,flow.fresh);
                    if(voice!=null)voice.transcript(flow.fresh,data.optLong("start_ms",-1),data.optLong("end_ms",-1));
                    if(flow.interrupt){audio.clear();flush=true;}
                    listener.input(delta,flow.fresh,flow.interrupt);
                    break;
                }
                case "session.output_transcript.delta":{
                    String delta=data.optString("delta");
                    if(delta.isEmpty())return;
                    hasOutput=answered=true;
                    flow.output(data.optLong("start_ms",-1),now());
                    if((previous.endsWith(".")||previous.endsWith("!")||previous.endsWith("?"))
                        &&Character.isLetter(delta.charAt(0)))delta=" "+delta;
                    previous=delta;listener.transcript(delta);
                    break;
                }
                case "response.event":tool(data.getJSONObject("event"));break;
                case "error":{
                    JSONObject e=data.optJSONObject("error");
                    String code=e==null?"":e.optString("code");
                    if(!code.matches("[a-z0-9_]{1,60}"))code="";
                    Log.w("Luma","Live error code="+code);
                    if(code.contains("audio") && code.contains("rate"))
                        fail(tr(R.string.audio_limit));
                    else if(code.contains("rate_limit")||code.equals("slow_down"))
                        fail(tr(R.string.request_limit));
                    else if(code.equals("insufficient_quota"))
                        fail(tr(R.string.billing));
                    else fail(tr(R.string.live_error)+(code.isEmpty()?"":" · "+code));
                    break;
                }
            }
        } catch(Exception e){fail(tr(R.string.response_error));}
    }
    @Override public void onClosing(WebSocket socket,int code,String reason) {
        socket.close(1000,null);
        if(!closed)fail(tr(R.string.connection_closed)+code);
    }
    @Override public void onFailure(WebSocket socket,Throwable e,Response response) {
        if(closed)return;
        if(!started&&response==null&&retries++==0){
            new Thread(this::connect,"luma-retry").start();return;
        }
        if(response!=null)fail(tr(R.string.http_error)+response.code());
        else fail(tr(R.string.check_internet));
    }
}
