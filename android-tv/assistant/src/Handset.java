package io.github.materacl.luma;

import static io.github.materacl.luma.Luma.tr;

import android.app.*;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.graphics.PixelFormat;
import android.media.*;
import android.os.*;
import android.view.Gravity;
import android.view.WindowManager;

/** Visible, user-started microphone session that leaves the media app in focus. */
public final class Handset extends Service {
    private final Handler ui=new Handler(Looper.getMainLooper());
    private static volatile Handset current;
    private WindowManager windows;
    private Bubble bubble;
    private Live live;
    private Speech speech;
    private AudioFocusRequest focus;
    private boolean done;
    private final Runnable timeout=()->end(tr(R.string.live_down));
    private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    static boolean running(){return current!=null;}
    static void cancel(){
        Handset s=current;
        if(s!=null)s.ui.post(()->{if(!s.done)s.end(null);else s.stopSelf();});
    }
    private void post(Runnable r){ui.post(()->{if(!done && current==this)r.run();});}
    @Override public IBinder onBind(Intent intent){return null;}
    @Override public int onStartCommand(Intent intent,int flags,int startId){
        ResultReceiver callback=intent==null?null:intent.getParcelableExtra("started",ResultReceiver.class);
        if(callback==null){stopSelf();return START_NOT_STICKY;}
        if(current!=null){callback.send(1,null);return START_NOT_STICKY;}
        try{
            NotificationManager notices=getSystemService(NotificationManager.class);
            notices.createNotificationChannel(new NotificationChannel("handset",tr(R.string.remote),NotificationManager.IMPORTANCE_LOW));
            startForeground(24,new Notification.Builder(this,"handset")
                .setSmallIcon(android.R.drawable.ic_btn_speak_now).setContentTitle(tr(R.string.mic_on))
                .setOngoing(true).setOnlyAlertOnce(true).build(),ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE);
            windows=getSystemService(WindowManager.class);
            WindowManager.LayoutParams lp=new WindowManager.LayoutParams(dp(444),-2,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE|WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE|
                WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,PixelFormat.TRANSLUCENT);
            lp.gravity=Gravity.LEFT|Gravity.BOTTOM;lp.x=dp(32);lp.y=dp(30);lp.setTitle("Luma");
            Bubble view=new Bubble(this);
            windows.addView(view,lp);bubble=view;
            current=this;
            bubble.say(tr(R.string.connecting));
            begin();
            callback.send(1,null);
        }catch(RuntimeException e){
            callback.send(0,null);stopSelf();
        }
        return START_NOT_STICKY;
    }
    private void begin(){
        live=new Live(this,false,new Live.Listener(){
            public void ready(){post(()->{ui.removeCallbacks(timeout);bubble.say(tr(R.string.listening));});}
            public void input(String s,boolean fresh,boolean cut){post(()->bubble.input(s,fresh));}
            public void playback(float level){post(()->bubble.playback(level));}
            public void transcript(String s){post(()->bubble.output(s));}
            public void progress(String label){post(()->bubble.hint(label));}
            public void setup(String seed){post(()->{
                try{
                    SpeakerSetup.open(Handset.this,seed);
                    end(null);
                }catch(RuntimeException e){end(tr(R.string.open_profiles));}
            });}
            public void failed(String reason){post(()->end(reason));}
        });
        if(!live.start()){end(tr(R.string.desktop_busy));return;}
        focus=new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
            .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANT).build())
            .setOnAudioFocusChangeListener(change->{}).build();
        getSystemService(AudioManager.class).requestAudioFocus(focus);
        speech=new Speech(this,new Speech.Listener(){
            public void level(float power){post(()->bubble.level(power));}
            public void partial(String text){}
            public void heard(String text){}
            public void failed(String reason){post(()->end(reason));}
        });
        ui.postDelayed(timeout,15000);
        speech.listen(live);
    }
    private void release(){
        done=true;ui.removeCallbacksAndMessages(null);
        if(speech!=null){speech.cancel();speech=null;}
        if(live!=null){live.stop();live=null;}
        if(focus!=null){getSystemService(AudioManager.class).abandonAudioFocusRequest(focus);focus=null;}
    }
    private void end(String reason){
        release();
        if(reason==null||reason.startsWith(tr(R.string.timeout_prefix))){stopSelf();return;}
        bubble.level(0);bubble.say(reason);ui.postDelayed(()->stopSelf(),4500);
    }
    @Override public void onDestroy(){
        if(current==this)current=null;
        release();
        if(bubble!=null)windows.removeViewImmediate(bubble);
        bubble=null;
        stopForeground(STOP_FOREGROUND_REMOVE);super.onDestroy();
    }
}
