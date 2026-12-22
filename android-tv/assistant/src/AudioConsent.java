package io.github.materacl.luma;

import static io.github.materacl.luma.Luma.tr;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.media.projection.MediaProjectionConfig;
import android.media.projection.MediaProjectionManager;
import android.os.Build;
import android.os.Bundle;
import android.widget.Toast;

/** The user makes the system choice with the remote. No synthetic interaction with this dialog. */
public final class AudioConsent extends Activity {
    private static volatile int pending;
    private static int seq;
    private int request;
    static boolean visible(){return pending!=0;}
    static synchronized int open(Context ctx,boolean rewind){
        if(pending!=0||PlayerCapture.enabled())return 0;
        int id=++seq;pending=id;
        try{
            ctx.startActivity(new Intent(ctx,AudioConsent.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                .putExtra("request",id).putExtra("rewind",rewind));
            return id;
        }catch(RuntimeException e){pending=0;return 0;}
    }
    static synchronized void done(int id){if(pending==id)pending=0;}
    static synchronized boolean wanted(int id){return id!=0&&pending==id;}
    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        request=getIntent().getIntExtra("request",0);
        if(!wanted(request)){finish();return;}
        if(state!=null)return;
        try{
            MediaProjectionManager manager=getSystemService(MediaProjectionManager.class);
            Intent consent=Build.VERSION.SDK_INT>=34?
                manager.createScreenCaptureIntent(MediaProjectionConfig.createConfigForDefaultDisplay()):
                manager.createScreenCaptureIntent();
            startActivityForResult(consent,1);
        }catch(RuntimeException e){
            done(request);
            Toast.makeText(this,tr(R.string.audio_denied),Toast.LENGTH_LONG).show();
            finish();
        }
    }
    @Override protected void onActivityResult(int code,int result,Intent data){
        super.onActivityResult(code,result,data);
        try{
            if(wanted(request)&&code==1&&result==RESULT_OK&&data!=null){
                startForegroundService(new Intent(this,PlayerCapture.class).putExtra("consent",data)
                    .putExtra("request",request).putExtra("rewind",getIntent().getBooleanExtra("rewind",false)));
            }else done(request);
        }catch(RuntimeException e){done(request);}
        finish();
    }
}
