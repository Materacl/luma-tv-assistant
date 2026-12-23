package io.github.materacl.luma;

import static io.github.materacl.luma.Luma.tr;

import android.content.Context;
import android.content.SharedPreferences;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicLong;
import org.json.JSONArray;
import org.json.JSONObject;

/** A vault per random user ID. Legacy household context has its own separate key. */
final class Memory {
    // Never expose pre-profile searches or conversation history to new household members.
    private static final LocalVault sharedFacts=new LocalVault("luma.shared.v2","householdFacts");
    private static final LocalVault household=new LocalVault("luma.memory.v1","recall");
    private final LocalVault vault;
    private final SharedPreferences prefs;
    private final Context app;
    private final VoiceProfiles.Person owner;
    private boolean cleared;
    Memory(Context app){this(app,null);}
    static Memory shared(Context app){return new Memory(app,null,true);}
    boolean personal(){return owner!=null;}
    Memory(Context app,VoiceProfiles.Person p){this(app,p,false);}
    private Memory(Context app,VoiceProfiles.Person p,boolean shared){
        this.app=app;owner=p;prefs=app.getSharedPreferences("voice",0);
        vault=shared?sharedFacts:p==null?household:personalVault(p.id);
    }
    private static LocalVault personalVault(String id){
        if(!People.validId(id))throw new IllegalArgumentException();
        return new LocalVault("luma.user.v1."+id,"recall."+id);
    }
    private boolean available(){
        if(vault==sharedFacts)return true;
        if(owner==null)return !VoiceProfiles.personal(app);
        if(!VoiceProfiles.enabled(app))return false;
        try{
            VoiceProfiles.Person present=VoiceProfiles.find(app,owner.name);
            return present!=null&&owner.id.equals(present.id);
        }catch(Exception e){return false;}
    }
    private static final AtomicLong revision=new AtomicLong();
    private static final ThreadPoolExecutor verification=new ThreadPoolExecutor(0,1,15,TimeUnit.SECONDS,
        new ArrayBlockingQueue<>(2),r->new Thread(r,"luma-preferences"));
    static long revision(){return revision.get();}
    static void invalidatePending(){revision.incrementAndGet();VectorIndex.invalidate();}
    private static boolean purge(Context app,LocalVault vault){
        invalidatePending();
        boolean ok=vault.clear(app.getSharedPreferences("voice",0));
        VectorIndex.discard(app,vault);
        return ok;
    }
    static boolean clear(Context app){
        synchronized(Memory.class){return purge(app,household)&purge(app,sharedFacts);}
    }
    static boolean erase(Context app,String id){return purge(app,personalVault(id));}
    // The model can answer a statement without asking for personal_context.
    // In that case verify this turn locally. Never reuse an earlier voice match.
    static void verifyLater(Context app,String phrase,byte[] pcm,String sessionOwner){
        if(pcm==null)return;
        long stamp=revision.get(),until=android.os.SystemClock.elapsedRealtime()+20000;
        java.util.function.BooleanSupplier valid=()->stamp==revision.get()&&android.os.SystemClock.elapsedRealtime()<until
            &&app.getSharedPreferences("voice",0).getBoolean("memory",true)&&VoiceProfiles.enabled(app);
        try{
            verification.execute(()->{
                try{
                    if(!valid.getAsBoolean())return;
                    VoiceProfiles.Person who=VoiceProfiles.recognize(app,pcm,false,valid);
                    if(who==null||!who.personal()||!who.automatic||!sessionOwner.isEmpty()&&!sessionOwner.equals(who.id))return;
                    synchronized(Memory.class){
                        if(valid.getAsBoolean())new Memory(app,who).recent(phrase,"");
                    }
                }finally{Arrays.fill(pcm,(byte)0);}
            });
        }catch(RejectedExecutionException e){Arrays.fill(pcm,(byte)0);}
    }
    private String scope(){return owner==null?tr(R.string.shared_memory):tr(R.string.private_memory)+owner.name;}
    private static JSONObject data(Recall r,List<String> facts)throws Exception{
        JSONObject obj=new JSONObject().put("preferences",new JSONArray(facts));
        if(!r.topic.isEmpty())obj.put("lastUserTopic",r.topic);
        if(!r.search.isEmpty())obj.put("lastYouTubeQuery",r.search);
        return obj;
    }
    private static JSONObject selection(Recall r,String question,int offset)throws Exception{
        List<String> facts=Preferences.select(r.facts,question,offset);
        JSONObject obj=data(r,facts);
        int next=offset+facts.size();
        if(offset>0||next<r.facts.size())obj.put("total",r.facts.size());
        if(next<r.facts.size())obj.put("nextOffset",next);
        return obj;
    }
    private Recall read()throws Exception{
        Recall r=new Recall();
        JSONObject obj=vault.read(prefs);
        if(!obj.has("preferences"))return r;
        JSONArray list=obj.getJSONArray("preferences");
        for(int i=0;i<list.length();i++){
            String f=list.getString(i);
            if(Recall.safe(f))r.facts.add(f);
        }
        r.topic=obj.optString("lastUserTopic");r.topicAt=obj.optLong("topicAt");
        r.search=obj.optString("lastYouTubeQuery");r.searchAt=obj.optLong("searchAt");
        r.expire(System.currentTimeMillis());
        if(obj.has("lastUserTopic")&&r.topic.isEmpty()||obj.has("lastYouTubeQuery")&&r.search.isEmpty())write(r);
        return r;
    }
    private boolean write(Recall r)throws Exception{
        return prefs.getBoolean("memory",true)&&persist(r);
    }
    private boolean persist(Recall r)throws Exception{
        if(!available())return false;
        return vault.write(prefs,data(r,r.facts).put("topicAt",r.topicAt).put("searchAt",r.searchAt));
    }
    // The two indexes are independent. Both share one context budget.
    static String combined(Context app,Memory bank,String question){
        long stamp=revision();
        String mine=bank==null?"":bank.context(question);
        String common=shared(app).context(question);
        if(stamp!=revision()||!app.getSharedPreferences("voice",0).getBoolean("memory",true))return "";
        try{
            JSONObject result=mine.isEmpty()?new JSONObject():new JSONObject(mine);
            if(!common.isEmpty()){
                JSONArray personal=result.optJSONArray("preferences");
                JSONArray all=new JSONObject(common).getJSONArray("preferences");
                List<String> privateList=new java.util.ArrayList<>(),sharedList=new java.util.ArrayList<>();
                if(personal!=null)for(int i=0;i<personal.length();i++)privateList.add(personal.getString(i));
                for(int i=0;i<all.length();i++)sharedList.add(all.getString(i));
                JSONArray included=new JSONArray(),kept=new JSONArray();
                for(String f:MemoryScope.merge(privateList,sharedList)){
                    if(privateList.contains(f))kept.put(f);else included.put(f);
                }
                if(personal!=null)result.put("preferences",kept);
                if(included.length()>0)result.put("household",included);
            }
            return result.length()==0?"":result.toString();
        }catch(Exception e){return "";}
    }
    void learnShared(String phrase,VoiceProfiles.Person speaker){
        synchronized(Memory.class){
            if(vault!=sharedFacts||cleared||!prefs.getBoolean("memory",true)||
                    !prefs.getBoolean("sharedAuto",true)||!MemoryScope.automatic(phrase))return;
            try{
                if(speaker!=null&&speaker.personal()){
                    VoiceProfiles.Person known=VoiceProfiles.find(app,speaker.name);
                    if(known==null||!known.id.equals(speaker.id)||!known.automatic)return;
                }
                Recall r=read();
                if(r.facts.contains(phrase))return;
                r.learn(List.of(phrase));
                if(write(r))new VectorIndex(app,vault).warm(r.facts);
            }catch(Exception ignored){}
        }
    }
    List<String> entries()throws Exception{
        synchronized(Memory.class){
            if(!available())throw new IllegalStateException();
            return List.copyOf(read().facts);
        }
    }
    boolean change(String original,String replacement){
        synchronized(Memory.class){
            try{
                if(!available())return false;
                Recall r=read();
                if(!r.replace(original,replacement))return false;
                invalidatePending();
                if(!persist(r))return false;
                VectorIndex.discard(app,vault);
                new VectorIndex(app,vault).warm(r.facts);
                return true;
            }catch(Exception e){return false;}
        }
    }
    String context(String question){
        if(RecallSearch.skip(question))return "";
        long stamp=revision.get();
        Recall r;
        synchronized(Memory.class){
            if(!available()||!prefs.getBoolean("memory",true))return "";
            try{r=read();}catch(Exception e){return "";}
        }
        // Never hold the memory lock during neural inference or let an old query
        // put back a fact after a deletion. Recent history is opt-in per question.
        boolean follow=RecallSearch.continuation(question);
        String cue=follow&&!r.topic.isEmpty()?question+" "+r.topic:question;
        List<String> hits=new VectorIndex(app,vault).lookup(r.facts,cue);
        if(stamp!=revision.get()||!available()||!prefs.getBoolean("memory",true))return "";
        if(!follow){r.topic="";r.search="";}
        if(hits.isEmpty()&&r.topic.isEmpty()&&r.search.isEmpty())return "";
        try{return data(r,hits).toString();}catch(Exception e){return "";}
    }
    void recent(String phrase,String query){recent(phrase,query,"");}
    void recent(String phrase,String query,String candidate){
        synchronized(Memory.class){
            if(cleared||!available()||!prefs.getBoolean("memory",true)||Preferences.privateTurn(phrase)
                ||Recall.memoryTalk(phrase)||People.memoryQuestion(phrase)||Recall.routine(phrase)||People.sharedRequest(phrase))return;
            try{
                List<String> found=owner==null?List.of():Preferences.extract(phrase,candidate);
                boolean preference=!found.isEmpty();
                if(preference&&(!owner.automatic||!VoiceProfiles.find(app,owner.name).automatic))return;
                if(!preference&&!Recall.safe(phrase))return;
                Recall r=read();
                if(preference)r.learn(found);
                if(!preference||!query.isEmpty())r.recent(phrase,query,System.currentTimeMillis());
                if(write(r)&&preference)new VectorIndex(app,vault).warm(r.facts);
            }catch(Exception ignored){}
        }
    }
    String tool(JSONObject args,String spoken){
        synchronized(Memory.class){
            if(!available())return tr(R.string.unknown_memory);
            if(owner!=null&&People.sharedRequest(spoken))return tr(R.string.no_memory_changes);
            boolean shared=vault==sharedFacts;
            String op=args.optString("operation"),value=args.optString("value").trim();
            if("clear".equals(op)&&(shared?MemoryScope.clearShared(spoken):Recall.authorizedClear(spoken))){
                cleared=true;
                return purge(app,vault)?scope()+tr(R.string.cleared):tr(R.string.memory_error);
            }
            if(!prefs.getBoolean("memory",true))return tr(R.string.disabled);
            try{
                Recall r=read();
                if("read".equals(op)){
                    int offset=value.matches("[0-9]{1,9}")?Integer.parseInt(value):0;
                    return scope()+tr(R.string.memory_data)+selection(r,spoken,offset);
                }
                if("save".equals(op)){
                    String direct=Recall.directFact(spoken);
                    if(!direct.isEmpty())value=direct;
                }
                boolean ok="save".equals(op)?r.save(spoken,value):"remove".equals(op)&&r.remove(spoken,value);
                if(!ok)return tr(R.string.memory_format);
                invalidatePending();
                if(!write(r))return tr(R.string.store_error);
                if("remove".equals(op)){cleared=true;VectorIndex.discard(app,vault);}
                new VectorIndex(app,vault).warm(r.facts);
                return "save".equals(op)?scope()+tr(R.string.saved):scope()+tr(R.string.deleted);
            }catch(Exception e){return tr(R.string.load_error);}
        }
    }
}
