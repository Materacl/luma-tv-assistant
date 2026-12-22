package io.github.materacl.luma;

import static io.github.materacl.luma.Luma.tr;

import android.app.*;
import android.content.Intent;
import android.graphics.PixelFormat;
import android.net.LocalServerSocket;
import android.net.LocalSocket;
import android.os.*;
import android.provider.Settings;
import android.view.Gravity;
import android.view.WindowManager;
import java.io.*;
import java.nio.charset.StandardCharsets;
import org.json.JSONObject;

/** ADB-only companion channel. The PC never receives the OpenAI credential. */
public final class Captions extends Service {
    private final Handler ui=new Handler(Looper.getMainLooper());
    private WindowManager windows;
    private Bubble bubble;
    private volatile LocalServerSocket server;
    private volatile LocalSocket peer;
    private volatile int generation;
    private int dp(int value){return Math.round(value*getResources().getDisplayMetrics().density);}
    @Override public IBinder onBind(Intent i){return null;}
    @Override public int onStartCommand(Intent intent,int flags,int startId) {
        String id=intent==null?null:intent.getStringExtra("channel");
        if(id==null||!id.matches("[0-9a-f]{24}")){stopSelf(startId);return START_NOT_STICKY;}
        shutdown();
        int serial=++generation;
        NotificationManager notices=getSystemService(NotificationManager.class);
        notices.createNotificationChannel(new NotificationChannel("captions",tr(R.string.desktop_voice),NotificationManager.IMPORTANCE_LOW));
        startForeground(23,new Notification.Builder(this,"captions")
            .setSmallIcon(android.R.drawable.ic_btn_speak_now).setContentTitle(tr(R.string.desktop_mic))
            .setOngoing(true).setOnlyAlertOnce(true).build());
        String mode=intent.getStringExtra("mode");
        boolean allowed="talk".equals(mode) && Settings.canDrawOverlays(this);
        if(allowed) {
            windows=getSystemService(WindowManager.class);
            WindowManager.LayoutParams lp=new WindowManager.LayoutParams(dp(444),-2,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE|WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE|
                WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,PixelFormat.TRANSLUCENT);
            lp.gravity=Gravity.LEFT|Gravity.BOTTOM;lp.x=dp(32);lp.y=dp(30);lp.setTitle("Luma PC");
            try{
                bubble=new Bubble(this);
                windows.addView(bubble,lp);
                bubble.say(tr(R.string.connecting));
            }catch(RuntimeException exc){bubble=null;allowed=false;}
        }
        try {
            LocalServerSocket channel=new LocalServerSocket("luma_"+id);
            server=channel;
            boolean ok=allowed;
            new Thread(()->read(channel,serial,startId,ok,mode),"luma-captions").start();
            ui.postDelayed(()->{if(generation==serial && peer==null)stopSelf(startId);},5000);
        } catch(IOException e){stopSelf(startId);}
        return START_NOT_STICKY;
    }
    private void read(LocalServerSocket channel,int serial,int startId,boolean ok,String mode) {
        try(LocalSocket socket=channel.accept()){
            if(serial!=generation)return;
            int uid=socket.getPeerCredentials().getUid();
            if(uid!=0&&uid!=2000)return;
            peer=socket;
            socket.setSoTimeout(5500);
            Session session=new Session(socket,serial);
            session.run(mode,ok);
        }catch(Exception ignored){}finally{
            ui.post(()->{if(serial==generation)stopSelf(startId);});
        }
    }

    private final class Session implements Live.Listener {
        final DataOutputStream out;
        final DataInputStream in;
        final int serial;
        final LocalSocket socket;
        Live live;
        Session(LocalSocket conn,int serial)throws IOException{
            this.serial=serial;socket=conn;
            out=new DataOutputStream(conn.getOutputStream());
            in=new DataInputStream(conn.getInputStream());
        }
        void run(String mode,boolean overlay) throws Exception {
            out.writeBytes("LUMA2\n");out.flush();
            try{
                if("key".equals(mode)){
                    socket.setSoTimeout(12000);
                    emit("public",DeviceKey.publicKey());
                    int size=in.readInt();
                    if(size<1||size>1024)return;
                    byte[] data=new byte[size];in.readFully(data);
                    String blob=new JSONObject(new String(data,StandardCharsets.UTF_8)).getString("wrapped");
                    emit("stored",DeviceKey.install(Captions.this,blob));return;
                }
                if("network".equals(mode)||"verify".equals(mode)){
                    okhttp3.OkHttpClient http=Live.http();
                    okhttp3.Request.Builder req=new okhttp3.Request.Builder()
                        .url("https://api.openai.com/v1/models/gpt-live-1.2");
                    if("verify".equals(mode))req.header("Authorization","Bearer "+DeviceKey.read(Captions.this));
                    try(okhttp3.Response r=http.newCall(req.build()).execute()){
                        String code="";
                        if(!r.isSuccessful()){
                            try{
                                JSONObject error=new JSONObject(r.peekBody(4096).string()).optJSONObject("error");
                                if(error!=null)code=error.optString("code");
                            }catch(Exception ignored){code="non_json";}
                        }
                        if(!code.matches("[a-z_]{1,60}"))code="";
                        json(new JSONObject(java.util.Map.of("http",r.code(),"error",code)));
                    }
                    return;
                }
                if(!"talk".equals(mode))return;
                if(!overlay)emit("warning",tr(R.string.captions_overlay));
                if(DeviceKey.state(getSharedPreferences("voice",MODE_PRIVATE))!=ProjectKey.State.READY){
                    emit("error",tr(R.string.setup_first));return;
                }
                live=new Live(Captions.this,true,this);
                if(!live.start()){emit("error",tr(R.string.remote_busy));return;}
                while(serial==generation){
                    int size=in.readInt();
                    if(size==0||size>2048||size < -4800)return;
                    byte[] data=new byte[Math.abs(size)];in.readFully(data);
                    if(size<0){
                        if(!live.audio(data,data.length)){failed(tr(R.string.timeout));return;}
                        double v=Live.rms(data,data.length);
                        draw(()->bubble.level((float)Math.min(1,Math.sqrt(v/2600))));
                    }else return; // Only microphone PCM, all tool decisions and results stay on the TV.
                }
            }catch(java.net.NoRouteToHostException e){emit("error",tr(R.string.offline_error));}
            catch(EOFException e){}
            catch(Exception e){emit("error",e.getClass().getSimpleName());}
            finally{if(live!=null)live.stop();}
        }
        private void draw(Runnable op){ui.post(()->{if(serial==generation&&bubble!=null)op.run();});}
        private synchronized void write(int size,byte[] buf){
            if(serial!=generation)return;
            try{out.writeInt(size);out.write(buf);out.flush();}catch(IOException exc){close();}
        }
        private void close(){try{socket.close();}catch(IOException ignored){}}
        private void json(JSONObject obj){
            byte[] buf=obj.toString().getBytes(StandardCharsets.UTF_8);
            write(buf.length,buf);
        }
        private void emit(String key,Object value){json(new JSONObject(java.util.Map.of(key,value)));}
        public void ready(){emit("ready",true);draw(()->bubble.say(tr(R.string.listening)));}
        public void input(String delta,boolean fresh,boolean interrupt){
            json(new JSONObject(java.util.Map.of("input",delta,"fresh",fresh,"interrupt",interrupt)));
            draw(()->bubble.input(delta,fresh));
        }
        public void transcript(String delta){emit("text",delta);draw(()->bubble.output(delta));}
        public void progress(String label){emit("warning",label);draw(()->bubble.hint(label));}
        public void playback(float level){draw(()->bubble.playback(level));}
        public void pcm(byte[] data){write(-data.length,data);}
        public void quiet(int left){emit("quiet",left);}
        public void failed(String reason){emit("error",reason);close();}
    }
    private void shutdown(){
        ++generation;
        ui.removeCallbacksAndMessages(null);
        if(peer!=null)try{peer.close();}catch(IOException ignored){}
        if(server!=null)try{server.close();}catch(IOException ignored){}
        peer=null;server=null;
        if(bubble!=null)windows.removeViewImmediate(bubble);
        bubble=null;
    }
    @Override public void onDestroy(){shutdown();stopForeground(STOP_FOREGROUND_REMOVE);super.onDestroy();}
}
