package io.github.materacl.luma;

import static io.github.materacl.luma.Luma.tr;

import android.content.Context;
import android.util.Base64;
import android.util.Log;
import java.io.IOException;
import java.util.Arrays;
import java.util.concurrent.*;
import java.util.function.BooleanSupplier;
import okhttp3.*;
import org.json.JSONArray;
import org.json.JSONObject;

/** Independent audio input, never mixed into the speaker's microphone stream or routed to action tools. */
final class SceneAudio {
    static String describe(Context app,byte[] pcm,BooleanSupplier valid)throws InterruptedException{
        Call call=null;
        try{
            if(!PlayerAudio.audible(pcm))return tr(R.string.no_player_audio);
            if(!valid.getAsBoolean())return tr(R.string.analysis_cancelled);
            byte[] wave=PlayerAudio.wav(pcm);
            String encoded=Base64.encodeToString(wave,Base64.NO_WRAP);
            Arrays.fill(wave,(byte)0);
            JSONObject input=new JSONObject().put("type","input_audio").put("input_audio",
                new JSONObject().put("format","wav").put("data",encoded));
            JSONArray messages=new JSONArray().put(new JSONObject().put("role","system").put("content",
                tr(R.string.audio_guard)+
                tr(R.string.audio_describe)))
                .put(new JSONObject().put("role","user").put("content",new JSONArray().put(input)));
            String body=new JSONObject().put("model","gpt-audio-mini").put("modalities",new JSONArray().put("text"))
                .put("messages",messages).put("max_completion_tokens",280).toString();
            Request req=new Request.Builder().url("https://api.openai.com/v1/chat/completions")
                .header("Authorization","Bearer "+DeviceKey.read(app))
                .post(RequestBody.create(body,MediaType.get("application/json; charset=utf-8"))).build();
            call=Live.http().newBuilder().callTimeout(13,TimeUnit.SECONDS).readTimeout(12,TimeUnit.SECONDS).build().newCall(req);
            if(!valid.getAsBoolean())return tr(R.string.analysis_cancelled);
            CompletableFuture<String> result=new CompletableFuture<>();
            call.enqueue(new Callback(){
                @Override public void onFailure(Call c,IOException e){result.complete(tr(R.string.audio_failed));}
                @Override public void onResponse(Call c,Response r){
                    try(Response response=r){
                        if(!response.isSuccessful()){
                            Log.w("Luma","Player audio HTTP "+response.code());
                            result.complete(tr(R.string.audio_http)+response.code());return;
                        }
                        String s=new JSONObject(response.body().string()).getJSONArray("choices").getJSONObject(0)
                            .getJSONObject("message").getString("content").trim();
                        result.complete(s.isEmpty()?tr(R.string.unclear_audio):s.substring(0,Math.min(1100,s.length())));
                    }catch(Exception e){result.complete(tr(R.string.parse_audio));}
                }
            });
            while(valid.getAsBoolean()){
                try{return result.get(200,TimeUnit.MILLISECONDS);}
                catch(TimeoutException ignored){}
            }
            return tr(R.string.analysis_cancelled);
        }catch(InterruptedException e){throw e;}
        catch(Exception e){return tr(R.string.analysis_failed);}
        finally{
            if(call!=null)call.cancel();
            if(pcm!=null)Arrays.fill(pcm,(byte)0);
        }
    }
}
