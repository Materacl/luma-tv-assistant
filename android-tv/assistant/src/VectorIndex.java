package io.github.materacl.luma;

import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.os.SystemClock;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicLong;

/** SQLite contains only sealed, rebuildable vectors. Profile facts remain in LocalVault.
 * A single low-priority worker bounds inference concurrency across conversations. */
final class VectorIndex {
    private static final String DB="luma-ru-v1.db";
    private static final int WIDTH=32+RecallSearch.DIM;
    private static final ThreadLocal<SentenceEncoder> local=new ThreadLocal<>();
    private static final ThreadPoolExecutor worker=new ThreadPoolExecutor(0,1,180,TimeUnit.SECONDS,
        new ArrayBlockingQueue<>(4),r->new Thread(()->{
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND);
            try{r.run();}finally{
                SentenceEncoder encoder=local.get();local.remove();
                if(encoder!=null)encoder.close();
            }
        },"luma-rubert"));
    private static final AtomicLong epoch=new AtomicLong();
    private static long retryAt;
    private final Context app;
    private final SharedPreferences prefs;
    private final LocalVault vault;
    private final File db;
    private static long now(){return SystemClock.elapsedRealtime();}
    VectorIndex(Context ctx,LocalVault owner){
        app=ctx;prefs=ctx.getSharedPreferences("voice",0);vault=owner;
        db=new File(ctx.getCacheDir(),DB);
    }
    private static SentenceEncoder model(Context app)throws Exception{
        SentenceEncoder encoder=local.get();
        if(encoder!=null)return encoder;
        if(now()<retryAt)throw new IllegalStateException();
        try{
            encoder=new SentenceEncoder(app);
            local.set(encoder);
            return encoder;
        }catch(Exception|LinkageError failure){retryAt=now()+60000;throw failure;}
    }
    private SQLiteDatabase open(){
        SQLiteDatabase conn=SQLiteDatabase.openOrCreateDatabase(db,null);
        try{
            conn.execSQL("CREATE TABLE IF NOT EXISTS embeddings (owner TEXT PRIMARY KEY, payload BLOB NOT NULL)");
            return conn;
        }catch(RuntimeException e){conn.close();throw e;}
    }
    private byte[] load(){
        if(!db.exists())return null;
        try(SQLiteDatabase conn=open();
            Cursor row=conn.rawQuery("SELECT length(payload) FROM embeddings WHERE owner=?",new String[]{vault.indexId()})){
            if(!row.moveToFirst())return null;
            // Keep each CursorWindow small even with many thousands of preferences.
            int len=row.getInt(0);
            if(len<28||len>16*1024*1024)return null;
            byte[] box=new byte[len];
            for(int offset=0;offset<len;){
                try(Cursor part=conn.rawQuery("SELECT substr(payload,?,524288) FROM embeddings WHERE owner=?",
                        new String[]{Integer.toString(offset+1),vault.indexId()})){
                    if(!part.moveToFirst())return null;
                    byte[] data=part.getBlob(0);
                    if(data.length==0||data.length>len-offset)return null;
                    System.arraycopy(data,0,box,offset,data.length);offset+=data.length;
                }
            }
            return vault.index(prefs,box,false);
        }catch(Exception e){return null;} // Unreadable cache can always be regenerated.
    }
    private void save(byte[] snapshot,long stamp)throws Exception{
        byte[] box;
        try{box=vault.index(prefs,snapshot,true);}
        finally{Arrays.fill(snapshot,(byte)0);}
        synchronized(VectorIndex.class){
            if(epoch.get()!=stamp||!prefs.contains(vault.indexId()))return;
            try(SQLiteDatabase conn=open()){
                conn.execSQL("INSERT OR REPLACE INTO embeddings(owner,payload) VALUES(?,?)",new Object[]{vault.indexId(),box});
            }
        }
    }
    static synchronized void discard(Context app,LocalVault vault){
        epoch.incrementAndGet();
        VectorIndex index=new VectorIndex(app,vault);
        if(!index.db.exists())return;
        try(SQLiteDatabase conn=index.open()){
            conn.delete("embeddings","owner=?",new String[]{vault.indexId()});
        }catch(Exception ignored){}
    }
    static synchronized void invalidate(){epoch.incrementAndGet();}
    private List<String> rank(List<String> facts,String question,long stamp)throws Exception{
        if(stamp!=epoch.get())return List.of();
        SentenceEncoder encoder=model(app);
        Map<String,byte[]> cache=new HashMap<>(),vectors=new HashMap<>();
        byte[] raw=load(),query=null;
        try{
            Base64.Encoder keys=Base64.getEncoder();
            if(raw!=null&&raw.length%WIDTH==0){
                for(int i=0;i<raw.length;i+=WIDTH)
                    cache.put(keys.encodeToString(Arrays.copyOfRange(raw,i,i+32)),Arrays.copyOfRange(raw,i+32,i+WIDTH));
            }
            MessageDigest hash=MessageDigest.getInstance("SHA-256");
            List<String> missing=new ArrayList<>();
            for(int i=facts.size()-1;i>=0;i--){
                String fact=facts.get(i);
                byte[] key=hash.digest(fact.getBytes(StandardCharsets.UTF_8));
                byte[] v=cache.get(keys.encodeToString(key));
                if(v!=null)vectors.put(fact,v);
                else missing.add(fact);
            }
            if(question!=null)query=encoder.encode(question);
            // Old profiles may have a large unindexed backlog. Warm them in small slices.
            long deadline=now()+(question==null?1450:300);
            for(String fact:missing){
                if(epoch.get()!=stamp)return List.of();
                if(now()>=deadline)break;
                vectors.put(fact,encoder.encode(fact));
            }
            boolean changed=cache.size()!=vectors.size()||!missing.isEmpty();
            if(changed&&!vectors.isEmpty()&&vectors.size()<=16*1024*1024/WIDTH){
                byte[] packed=new byte[vectors.size()*WIDTH];
                int offset=0;
                for(Map.Entry<String,byte[]> pair:vectors.entrySet()){
                    byte[] key=hash.digest(pair.getKey().getBytes(StandardCharsets.UTF_8));
                    System.arraycopy(key,0,packed,offset,32);
                    System.arraycopy(pair.getValue(),0,packed,offset+32,RecallSearch.DIM);
                    offset+=WIDTH;
                }
                try{save(packed,stamp);}catch(Exception ignored){}
            }
            if(vectors.size()<facts.size()&&stamp==epoch.get()&&question!=null)warm(facts);
            return question==null?List.of():RecallSearch.select(facts,question,query,vectors);
        }finally{
            if(raw!=null)Arrays.fill(raw,(byte)0);
            if(query!=null)Arrays.fill(query,(byte)0);
            for(byte[] v:cache.values())Arrays.fill(v,(byte)0);
            for(byte[] v:vectors.values())Arrays.fill(v,(byte)0);
        }
    }
    void warm(List<String> facts){
        if(facts.isEmpty())return;
        long stamp=epoch.get();
        List<String> copy=List.copyOf(facts);
        try{worker.execute(()->{
            try{rank(copy,null,stamp);}catch(Exception|LinkageError ignored){}
        });}catch(RejectedExecutionException ignored){}
    }
    List<String> lookup(List<String> facts,String question){
        if(facts.isEmpty()||RecallSearch.skip(question))return List.of();
        long stamp=epoch.get();
        try{
            Future<List<String>> result=worker.submit(()->rank(facts,question,stamp));
            return result.get(900,TimeUnit.MILLISECONDS);
        }catch(InterruptedException e){Thread.currentThread().interrupt();return List.of();}
        catch(ExecutionException|RejectedExecutionException|TimeoutException e){
            return RecallSearch.select(facts,question,null,Map.of());
        }
    }
}
