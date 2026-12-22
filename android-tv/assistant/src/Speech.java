package io.github.materacl.luma;

import static io.github.materacl.luma.Luma.tr;

import android.content.Context;
import android.media.AudioDeviceInfo;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.os.SystemClock;
import android.util.Log;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.concurrent.FutureTask;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import org.json.JSONObject;
import org.vosk.Model;
import org.vosk.Recognizer;

final class Speech {
    interface Listener {
        void level(float power);
        void partial(String text);
        void heard(String text);
        void failed(String reason);
    }

    private static Model english,russian;
    static synchronized Model model(Context ctx) throws IOException {
        if(Luma.russian()){
            if(russian==null)russian=new Model(unpack(ctx,"ru-0.22","ru.zip"));
            return russian;
        }
        if(english==null)english=new Model(unpack(ctx,"en-us-0.15","en.zip"));
        return english;
    }
    static synchronized String unpack(Context ctx,String directory,String asset)throws IOException{
        File root = new File(ctx.getFilesDir(),directory);
        File done = new File(root, ".ready");
        if (!done.exists()) {
            try (ZipInputStream zip = new ZipInputStream(ctx.getAssets().open(asset))) {
                ZipEntry entry;
                byte[] buffer = new byte[65536];
                while ((entry = zip.getNextEntry()) != null) {
                    if (entry.isDirectory()) continue;
                    String path = entry.getName();
                    File out = new File(root, path.substring(path.indexOf('/')+1));
                    if (!out.getCanonicalPath().startsWith(root.getCanonicalPath()+"/"))
                        throw new IOException("Unexpected asset path");
                    if (!out.getParentFile().isDirectory() && !out.getParentFile().mkdirs())
                        throw new IOException("Cannot unpack model");
                    try (FileOutputStream stream = new FileOutputStream(out)) {
                        int n;
                        while ((n = zip.read(buffer)) != -1) stream.write(buffer,0,n);
                    }
                }
            }
            if (!done.createNewFile()) throw new IOException("Cannot finish unpacking");
        }
        return root.getAbsolutePath();
    }

    private final Context ctx;
    private final Listener listener;
    private volatile boolean cancelled;
    Speech(Context context, Listener l) {
        ctx = context.getApplicationContext();
        listener = l;
    }
    void cancel() { cancelled = true; }

    private AudioDeviceInfo remoteInput(){
        AudioManager audio=ctx.getSystemService(AudioManager.class);
        AudioDeviceInfo named=null, bluetooth=null;
        // Some TV audio policies expose the remote as a separate rear microphone.
        boolean rcu=new File("/vendor/etc/rcu_audio_policy_configuration.xml").isFile();
        for(AudioDeviceInfo d:audio.getDevices(AudioManager.GET_DEVICES_INPUTS)){
            if(rcu && "back".equals(d.getAddress()))return d;
            String name=String.valueOf(d.getProductName()).toLowerCase(java.util.Locale.ROOT);
            if(name.contains("remote")||name.contains("пульт")||name.startsWith("rcu"))named=d;
            if(d.getType()==AudioDeviceInfo.TYPE_BLE_HEADSET || d.getType()==AudioDeviceInfo.TYPE_BLUETOOTH_SCO)
                bluetooth=d;
        }
        return named!=null?named:bluetooth;
    }

    AudioRecord open(int hz) throws IOException {
        return open(hz,false);
    }
    AudioRecord enrollmentMic() throws IOException {
        return open(RemotePcm.HZ,true);
    }
    private AudioRecord open(int hz,boolean requireRemote) throws IOException {
        int buffer = AudioRecord.getMinBufferSize(hz, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
        if (buffer < 0) throw new IOException("Sample rate");
        AudioDeviceInfo remote=remoteInput();
        if(requireRemote&&remote==null)throw new IOException("No remote");
        for (int source : new int[]{MediaRecorder.AudioSource.VOICE_RECOGNITION, MediaRecorder.AudioSource.MIC}) {
            AudioRecord mic = null;
            try {
                mic = new AudioRecord(source,hz,AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT, Math.max(hz*6, buffer*2));
                boolean preferred=remote!=null && mic.setPreferredDevice(remote);
                if(requireRemote&&!preferred){mic.release();continue;}
                mic.startRecording();
                if(requireRemote&&mic.getRoutedDevice()!=null&&mic.getRoutedDevice().getId()!=remote.getId()){
                    mic.release();continue;
                }
                if (mic.getRecordingState()==AudioRecord.RECORDSTATE_RECORDING) {
                    Log.i("Luma","RCU hz="+mic.getSampleRate()+" preferredPort="+(preferred?remote.getId():0));
                    return mic;
                }
            } catch (IllegalArgumentException | IllegalStateException ignored) {}
            if (mic != null) mic.release();
        }
        throw new IOException("No microphone");
    }

    void listen(Live live){listen(live,false);}
    void listenForCommands(){listen(null,!Luma.russian());}

    private void deliver(String text, Model model, byte[] audio, int size){
        if(!cancelled && audio!=null && size>0 && !Commands.retryTarget(text).isEmpty()){
            String words=new org.json.JSONArray(Commands.RETRY_VOCABULARY).toString();
            try(Recognizer second=new Recognizer(model,RemotePcm.HZ,words)){
                second.acceptWaveForm(audio,size);
                String candidate=new JSONObject(second.getFinalResult()).optString("text","").trim();
                text=Commands.resolveRetry(text,candidate);
            }catch(Exception|LinkageError ignored){
                // Keep the original transcript if constrained decoding isn't available.
            }
        }
        if(!cancelled)listener.heard(text);
    }

    private void listen(Live live,boolean englishCommands) {
        new Thread(() -> {
            boolean local = live == null;
            int hz = RemotePcm.HZ;
            AudioRecord mic = null;
            Recognizer rec = null;
            // Command mode only. No extra buffer for names, speaker enrollment or cloud conversations.
            byte[] retry = englishCommands ? new byte[4*hz*2] : null;
            int used=0;
            try {
                FutureTask<Model> init = new FutureTask<>(() -> model(ctx));
                if (local) new Thread(init,"vosk-init").start();
                if (cancelled) return;
                mic = open(hz);
                if (local) rec = new Recognizer(init.get(), hz);
                byte[] chunk = new byte[RemotePcm.FRAME_BYTES];
                byte[] liveChunk = new byte[chunk.length*3/2];
                RemotePcm converter = new RemotePcm();
                long until = local ? SystemClock.elapsedRealtime() + 10000 : Long.MAX_VALUE;
                int signal = 0;
                String partial = "";
                while (!cancelled && SystemClock.elapsedRealtime() < until) {
                    int n=0;
                    while(n<chunk.length){
                        int count=mic.read(chunk,n,chunk.length-n);
                        if(cancelled)return;
                        if(count<=0)throw new IOException("Read failed");
                        n+=count;
                    }
                    double energy = 0;
                    for (int j=1; j<n; j+=2) {
                        int value = (chunk[j]<<8) | (chunk[j-1]&255);
                        energy += (double)value*value;
                    }
                    float rms = (float)Math.sqrt(energy*2/n);
                    if (rms>70) signal++;
                    listener.level(Math.min(1,rms/2400));
                    if(retry!=null && used>=0){
                        if(used+n>retry.length)used=-1;
                        else{System.arraycopy(chunk,0,retry,used,n);used+=n;}
                    }
                    if (!local) {
                        converter.convert(chunk,liveChunk);
                        if(!live.remoteAudio(liveChunk,chunk)){
                            if(!cancelled&&!live.startingSetup())listener.failed(tr(R.string.send_audio_failed));
                            return;
                        }
                    } else if (rec.acceptWaveForm(chunk,n)) {
                        String text = new JSONObject(rec.getResult()).optString("text","").trim();
                        if (!text.isEmpty()) { deliver(text,init.get(),retry,used); return; }
                        used=0;
                    } else {
                        String p = new JSONObject(rec.getPartialResult()).optString("partial","");
                        if (!partial.equals(p)) { partial=p; listener.partial(p); }
                    }
                }
                if (!cancelled && local) {
                    String text = new JSONObject(rec.getFinalResult()).optString("text","").trim();
                    if (!text.isEmpty()) deliver(text,init.get(),retry,used);
                    else listener.failed(signal<3 ? tr(R.string.silent_remote) :
                        tr(R.string.retry));
                }
            } catch (Exception | LinkageError e) {
                if (!cancelled) listener.failed(tr(R.string.speech_unavailable));
            } finally {
                if(retry!=null)java.util.Arrays.fill(retry,(byte)0);
                if (mic != null) mic.release();
                if (rec != null) rec.close();
            }
        }, "voice-input").start();
    }
}
