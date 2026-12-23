package io.github.materacl.luma;

import android.content.Context;
import android.content.SharedPreferences;
import java.io.IOException;
import java.util.*;
import java.util.function.BooleanSupplier;
import org.json.JSONArray;
import org.json.JSONObject;
import org.vosk.Recognizer;
import org.vosk.SpeakerModel;

/** Only the dedicated local setup UI enrolls people. No network, voice files or sample transcripts. */
final class VoiceProfiles {
    private static final String ENABLED="voicePick",DATA="localSpeakers";
    private static final LocalVault vault=new LocalVault("luma.speakers.v1",DATA);
    private static SpeakerModel shared;
    private static SharedPreferences prefs(Context app){return app.getSharedPreferences("voice",0);}
    static boolean enabled(Context app){return prefs(app).getBoolean(ENABLED,false)&&prefs(app).contains(DATA);}
    private static final boolean NAME_DEFAULT=false;
    static boolean trustNames(Context app){return prefs(app).getBoolean("allowSpokenName",NAME_DEFAULT);}
    static void trustNames(Context app,boolean allow){
        Memory.invalidatePending();
        prefs(app).edit().putBoolean("allowSpokenName",allow).apply();
    }
    static boolean enable(Context app,boolean use){
        Memory.invalidatePending();
        return (!use||prefs(app).contains(DATA))&&prefs(app).edit().putBoolean(ENABLED,use).commit();
    }
    /** Old 1.1 arrays are for YouTube only until their owner opts into personal memory. */
    static final class Person {
        final String id,name,youtube;
        final boolean automatic;
        Person(String id,String name,String youtube,boolean auto){
            this.id=id;this.name=name;this.youtube=youtube;automatic=auto;
        }
        boolean personal(){return People.validId(id);}
    }
    private static Person person(JSONObject db,String name)throws Exception{
        if(db.optJSONArray(name)!=null)return new Person("",name,name,false);
        JSONObject row=db.getJSONObject(name);
        String id=row.getString("id"),yt=row.optString("youtube");
        if(!People.validId(id)||(!yt.isEmpty()&&!validName(yt)))throw new IOException("Profile");
        return new Person(id,name,yt,row.optBoolean("autoLearn",true));
    }
    static synchronized boolean personal(Context app){
        if(!prefs(app).contains(DATA))return false;
        try{
            JSONObject db=vault.read(prefs(app));
            for(Iterator<String> it=db.keys();it.hasNext();)if(person(db,it.next()).personal())return true;
            return false;
        }catch(Exception e){return true;} // Never fall back to household data on a keystore failure.
    }
    static synchronized boolean hasYouTube(Context app){
        if(!enabled(app))return false;
        try{
            JSONObject db=vault.read(prefs(app));
            for(Iterator<String> it=db.keys();it.hasNext();)if(!person(db,it.next()).youtube.isEmpty())return true;
        }catch(Exception ignored){}
        return false;
    }
    static synchronized Person byId(Context app,String id)throws Exception{
        if(!People.validId(id))return null;
        JSONObject db=vault.read(prefs(app));
        for(Iterator<String> it=db.keys();it.hasNext();){
            Person p=person(db,it.next());
            if(id.equals(p.id))return p;
        }
        return null;
    }
    static synchronized Person find(Context app,String name)throws Exception{
        JSONObject db=vault.read(prefs(app));
        return db.has(name)?person(db,name):null;
    }
    static synchronized boolean erase(Context app){
        enable(app,false);
        boolean ok=true;
        try{
            JSONObject db=vault.read(prefs(app));
            for(Iterator<String> it=db.keys();it.hasNext();){
                Person p=person(db,it.next());
                if(p.personal())ok&=Memory.erase(app,p.id);
            }
        }catch(Exception e){ok=false;}
        return vault.clear(prefs(app))&&ok;
    }
    static boolean validName(String s){
        return s!=null&&s.length()<=56&&s.matches("[\\p{L}\\p{M}\\p{N} _.'’()\\-]+")
            &&!Recall.norm(s).isEmpty()&&!YouTubeProfiles.unsafe(s)&&!YouTubeProfiles.mentions(s)
            &&!s.matches(".*\\d{5,}.*");
    }
    static synchronized List<String> names(Context app)throws Exception{
        List<String> names=new ArrayList<>();
        vault.read(prefs(app)).keys().forEachRemaining(names::add);
        return names;
    }
    static synchronized boolean remove(Context app,String name)throws Exception{
        JSONObject obj=vault.read(prefs(app));
        if(!obj.has(name))return false;
        Person p=person(obj,name);
        if(p.personal()&&!Memory.erase(app,p.id))return false;
        obj.remove(name);
        if(obj.length()==0){enable(app,false);return vault.clear(prefs(app));}
        return vault.write(prefs(app),obj);
    }
    private static JSONObject row(String yt,JSONArray vector)throws Exception{
        return new JSONObject().put("id",UUID.randomUUID().toString()).put("youtube",yt).put("voice",vector);
    }
    static synchronized boolean link(Context app,String name,String youtube)throws Exception{
        JSONObject obj=vault.read(prefs(app));
        if(!obj.has(name)||!person(obj,name).personal()||!youtube.isEmpty()&&!validName(youtube))return false;
        obj.getJSONObject(name).put("youtube",youtube);
        return vault.write(prefs(app),obj);
    }
    static synchronized boolean automatic(Context app,Person who,boolean on)throws Exception{
        JSONObject obj=vault.read(prefs(app));
        if(!who.personal()||!obj.has(who.name)||!who.id.equals(person(obj,who.name).id))return false;
        Memory.invalidatePending();
        obj.getJSONObject(who.name).put("autoLearn",on);
        return vault.write(prefs(app),obj);
    }
    static synchronized boolean upgrade(Context app,String legacy,String name)throws Exception{
        JSONObject obj=vault.read(prefs(app));
        if(!People.nameAllowed(name)||obj.optJSONArray(legacy)==null)return false;
        for(Iterator<String> it=obj.keys();it.hasNext();){
            String key=it.next();
            if(!legacy.equals(key)&&Recall.norm(key).equals(Recall.norm(name)))return false;
        }
        JSONArray vector=obj.getJSONArray(legacy);
        obj.remove(legacy);
        return vault.write(prefs(app),obj.put(name,row(legacy,vector)))&&enable(app,true);
    }
    static synchronized boolean save(Context app,String name,String youtube,double[] voice)throws Exception{
        if(!People.nameAllowed(name)||!youtube.isEmpty()&&!validName(youtube)
            ||voice.length!=VoiceMatch.SIZE||!VoiceMatch.normalize(voice))return false;
        JSONObject obj=vault.read(prefs(app));
        for(Iterator<String> it=obj.keys();it.hasNext();)if(Recall.norm(it.next()).equals(Recall.norm(name)))return false;
        if(obj.length()>=12)return false;
        JSONArray vector=new JSONArray();
        for(double x:voice)vector.put(x);
        return vault.write(prefs(app),obj.put(name,row(youtube,vector)))&&enable(app,true);
    }
    static synchronized SpeakerModel engine(Context app)throws IOException{
        if(shared==null)shared=new SpeakerModel(Speech.unpack(app,"spk-0.4","spk.zip"));
        return shared;
    }
    static void warmup(Context app)throws IOException{Speech.model(app);engine(app);}
    static double[] analyze(Context app,byte[] pcm,int minimum,BooleanSupplier valid)throws Exception{
        return analyze(app,pcm,minimum,valid,null);
    }
    private static double[] analyze(Context app,byte[] pcm,int minimum,BooleanSupplier valid,int[] frames)throws Exception{
        if(pcm==null||!valid.getAsBoolean())return null;
        try(Recognizer rec=new Recognizer(Speech.model(app),RemotePcm.HZ,engine(app))){
            if(!valid.getAsBoolean())return null;
            rec.acceptWaveForm(pcm,pcm.length);
            JSONObject result=new JSONObject(rec.getFinalResult());
            JSONArray vector=result.optJSONArray("spk");
            if(frames!=null)frames[0]=result.optInt("spk_frames");
            if(!valid.getAsBoolean()||vector==null||vector.length()!=VoiceMatch.SIZE
                    ||result.optInt("spk_frames")<minimum)return null;
            double[] out=new double[VoiceMatch.SIZE];
            for(int i=0;i<out.length;i++)out[i]=vector.getDouble(i);
            return VoiceMatch.normalize(out)?out:null;
        }finally{Arrays.fill(pcm,(byte)0);}
    }
    static Person recognize(Context app,byte[] pcm,boolean youtubeRequest,BooleanSupplier valid){
        Map<String,double[]> known=new HashMap<>();
        double[] query=null;
        try{
            if(!enabled(app))return null;
            if(pcm==null){android.util.Log.i("Luma","speaker=short_or_missing_timing");return null;}
            int[] frames=new int[1];
            query=analyze(app,pcm,70,valid,frames);
            if(!valid.getAsBoolean())return null;
            if(query==null){
                android.util.Log.i("Luma","speaker=insufficient_speech frames="+frames[0]);
                return null;
            }
            JSONObject obj=vault.read(prefs(app));
            for(Iterator<String> it=obj.keys();it.hasNext();){
                String name=it.next();
                if(!validName(name))return null;
                Person owner=person(obj,name);
                if(!owner.personal()&&!youtubeRequest)continue;
                JSONArray vec=owner.personal()?obj.getJSONObject(name).getJSONArray("voice"):obj.getJSONArray(name);
                if(vec.length()!=VoiceMatch.SIZE)return null;
                double[] v=new double[vec.length()];
                for(int i=0;i<v.length;i++)v[i]=vec.getDouble(i);
                known.put(name,v);
            }
            String match=VoiceMatch.pick(query,known,frames[0]<105);
            android.util.Log.i("Luma","speaker="+(match.isEmpty()?"uncertain":"matched")+" frames="+frames[0]);
            return enabled(app)&&valid.getAsBoolean()&&!match.isEmpty()?person(obj,match):null;
        }catch(Exception|LinkageError e){android.util.Log.i("Luma","speaker=unavailable");return null;}
        finally{
            if(pcm!=null)Arrays.fill(pcm,(byte)0);
            if(query!=null)Arrays.fill(query,0);
            for(double[] v:known.values())Arrays.fill(v,0);
        }
    }
}
