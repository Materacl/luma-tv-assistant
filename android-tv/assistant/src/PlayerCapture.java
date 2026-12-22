package io.github.materacl.luma;

import static io.github.materacl.luma.Luma.tr;

import android.app.*;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.media.*;
import android.media.projection.*;
import android.os.*;
import android.widget.Toast;
import java.util.Arrays;
import java.util.function.BooleanSupplier;

/** One projection grant on this TV. Audio only, never creates a virtual display. */
public final class PlayerCapture extends Service {
    private static volatile PlayerCapture current;
    private static final Handler ui=new Handler(Looper.getMainLooper());
    private final Runnable expire=this::stopSelf;
    private MediaProjection projection;
    private final MediaProjection.Callback onStop=new MediaProjection.Callback(){
        @Override public void onStop(){stopSelf();}
    };
    private boolean rewind;
    private volatile Clip buffer;
    static boolean enabled(){return current!=null;}
    static void end(){PlayerCapture s=current;if(s!=null)s.stopSelf();}
    @Override public IBinder onBind(Intent intent){return null;}
    @Override public int onStartCommand(Intent intent,int flags,int startId){
        int request=intent==null?0:intent.getIntExtra("request",0);
        try{
            if("stop".equals(intent==null?null:intent.getAction())){stopSelf();return START_NOT_STICKY;}
            if(!AudioConsent.wanted(request)||projection!=null){if(projection==null)stopSelf();return START_NOT_STICKY;}
            rewind=intent.getBooleanExtra("rewind",false);
            NotificationManager notices=getSystemService(NotificationManager.class);
            notices.createNotificationChannel(new NotificationChannel("player",tr(R.string.player_audio),NotificationManager.IMPORTANCE_LOW));
            PendingIntent stop=PendingIntent.getService(this,0,new Intent(this,PlayerCapture.class).setAction("stop"),
                PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
            startForeground(25,new Notification.Builder(this,"player").setSmallIcon(android.R.drawable.ic_media_play)
                .setContentTitle(tr(R.string.player_access))
                .setContentText(rewind?tr(R.string.buffer_active):tr(R.string.voice_only))
                .setOngoing(true).addAction(new Notification.Action.Builder(null,tr(R.string.disable),stop).build())
                .build(),ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION);
            projection=getSystemService(MediaProjectionManager.class).getMediaProjection(Activity.RESULT_OK,
                    intent.getParcelableExtra("consent",Intent.class));
            if(projection==null)throw new IllegalStateException();
            projection.registerCallback(onStop,ui);
            current=this;
            ui.postDelayed(expire,30*60*1000L);
            Toast.makeText(this,tr(R.string.player_allowed),Toast.LENGTH_LONG).show();
        }catch(Exception e){
            Toast.makeText(this,tr(R.string.capture_denied),Toast.LENGTH_LONG).show();stopSelf();
        }finally{AudioConsent.done(request);}
        return START_NOT_STICKY;
    }
    @Override public void onDestroy(){
        if(current==this)current=null;
        ui.removeCallbacks(expire);
        Clip live=buffer;if(live!=null)live.close();
        if(projection!=null){
            try{projection.unregisterCallback(onStop);projection.stop();}catch(RuntimeException ignored){}
        }
        stopForeground(STOP_FOREGROUND_REMOVE);
        super.onDestroy();
    }
    /** Optional pre-roll starts only with a visible conversation, never before it. */
    static void startBuffer(BooleanSupplier live){
        PlayerCapture s=current;
        if(s==null||!s.rewind)return;
        new Thread(()->{
            while(live.getAsBoolean()&&s==current){
                try{
                    String pkg=TvScreen.activePlayer();
                    if(pkg!=null){
                        try(Clip c=new Clip(s,pkg,live)){
                            s.buffer=c;
                            try{c.run();}finally{if(s.buffer==c)s.buffer=null;}
                            if(c.failed)return;
                        }
                    }
                    Thread.sleep(340);
                }catch(Exception e){return;}
            }
        },"player-preroll").start();
    }
    static Clip start(String pkg,BooleanSupplier valid){
        PlayerCapture s=current;
        if(s==null||s.rewind||!ScreenPolicy.player(pkg))return null;
        Clip clip=new Clip(s,pkg,valid);
        new Thread(clip,"player-audio").start();
        return clip;
    }
    static boolean buffered(){PlayerCapture s=current;return s!=null&&s.rewind;}
    static byte[] recent(String pkg){
        PlayerCapture s=current;Clip c=s==null?null:s.buffer;
        return c==null||!pkg.equals(c.pkg)?null:c.snapshot();
    }
    static final class Clip implements AutoCloseable,Runnable{
        private final PlayerCapture owner;
        private final String pkg;
        private final BooleanSupplier live;
        private final PlayerAudio samples=new PlayerAudio();
        private volatile boolean closed,failed;
        Clip(PlayerCapture s,String p,BooleanSupplier valid){owner=s;pkg=p;live=valid;}
        private boolean valid(){return !closed&&owner==current&&live.getAsBoolean()&&!Thread.currentThread().isInterrupted();}
        byte[] snapshot(){
            if(!valid()||failed||!pkg.equals(TvScreen.activePlayer()))return null;
            return samples.copy();
        }
        public void close(){closed=true;samples.clear();}
        public void run(){
            AudioRecord recorder=null;
            byte[] data=new byte[PlayerAudio.PER_SEC/20];
            try{
                if(!valid()||!pkg.equals(TvScreen.activePlayer()))return;
                int uid=owner.getPackageManager().getPackageUid(pkg,0);
                if(uid==android.os.Process.myUid()||uid<10000)throw new IllegalStateException();
                AudioPlaybackCaptureConfiguration config=new AudioPlaybackCaptureConfiguration.Builder(owner.projection)
                    .addMatchingUid(uid).addMatchingUsage(AudioAttributes.USAGE_MEDIA)
                    .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN).build();
                AudioFormat format=new AudioFormat.Builder().setSampleRate(PlayerAudio.RATE)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_IN_MONO).build();
                int min=AudioRecord.getMinBufferSize(PlayerAudio.RATE,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT);
                recorder=new AudioRecord.Builder().setAudioPlaybackCaptureConfig(config).setAudioFormat(format)
                    .setBufferSizeInBytes(Math.max(4*data.length,2*min)).build();
                recorder.startRecording();
                if(recorder.getRecordingState()!=AudioRecord.RECORDSTATE_RECORDING)throw new IllegalStateException();
                long next=0;
                while(valid()){
                    long now=SystemClock.elapsedRealtime();
                    if(now>=next){
                        if(!pkg.equals(TvScreen.activePlayer()))return;
                        next=now+320;
                    }
                    int n=recorder.read(data,0,data.length,AudioRecord.READ_NON_BLOCKING);
                    if(n<0)throw new IllegalStateException();
                    if(n==0){Thread.sleep(14);continue;}
                    if(valid())samples.put(data,n);
                }
            }catch(Exception e){failed=true;}
            finally{
                close();Arrays.fill(data,(byte)0);
                if(recorder!=null){
                    try{recorder.stop();}catch(RuntimeException ignored){}
                    recorder.release();
                }
            }
        }
    }
}
