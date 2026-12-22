package io.github.materacl.luma;

import android.content.Context;
import android.graphics.Bitmap;
import android.hardware.display.DisplayManager;
import android.os.SystemClock;
import android.system.ErrnoException;
import android.system.Os;
import android.system.OsConstants;
import android.util.Log;
import android.view.Display;
import java.io.File;
import java.io.FileDescriptor;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

/** One video-only frame on compatible firmware. No shell, elevated permissions, or regular file for pixels. */
final class VideoFrame {
    private static final String UTILITY="/vendor/bin/screencatch";
    private static final int W=896,H=504;
    static Bitmap take(Context app,BooleanSupplier valid) {
        if(!new File(UTILITY).canExecute()||!valid.getAsBoolean())return null;
        File dir=null,pipe=null;
        FileDescriptor fd=null;
        Process process=null;
        try{
            Display.Mode mode=app.getSystemService(DisplayManager.class).getDisplay(Display.DEFAULT_DISPLAY).getMode();
            dir=Files.createTempDirectory(app.getCacheDir().toPath(),"video-").toFile();
            pipe=new File(dir,"1.bmp");
            Os.mkfifo(pipe.getPath(),0600);
            fd=Os.open(pipe.getPath(),OsConstants.O_RDWR|OsConstants.O_NONBLOCK|OsConstants.O_NOFOLLOW,0);
            if(!OsConstants.S_ISFIFO(Os.fstat(fd).st_mode)||!valid.getAsBoolean())return null;
            process=new ProcessBuilder(UTILITY,"-t","0","-m","-c","1","-p",dir.getPath(),"0","0",
                String.valueOf(mode.getPhysicalWidth()),String.valueOf(mode.getPhysicalHeight()),"896","504")
                .redirectErrorStream(true).start();
            byte[] bmp=new byte[54+W*H*4];
            long deadline=SystemClock.elapsedRealtime()+2100;
            int n=0;
            while(n<bmp.length && valid.getAsBoolean() && SystemClock.elapsedRealtime()<deadline){
                try{
                    int count=Os.read(fd,bmp,n,bmp.length-n);
                    if(count<=0)break;
                    n+=count;
                }catch(ErrnoException e){
                    if(e.errno!=OsConstants.EAGAIN&&e.errno!=OsConstants.EINTR)throw e;
                    if(!process.isAlive())break;
                    Thread.sleep(2);
                }
            }
            if(n!=bmp.length||!valid.getAsBoolean()){
                Log.i("Luma","Video unavailable bytes="+n+" exit="+(process.isAlive()?"timeout":process.exitValue()));
                return null;
            }
            ByteBuffer b=ByteBuffer.wrap(bmp).order(ByteOrder.LITTLE_ENDIAN);
            if(b.getShort(0)!=0x4d42||b.getInt(10)!=54||b.getInt(18)!=W||b.getInt(22)!=-H
                 ||b.getShort(28)!=32||b.getInt(30)!=0)return null;
            int[] pixels=new int[W*H];
            for(int i=0;i<pixels.length;i++)pixels[i]=b.getInt(54+i*4)|0xff000000;
            return Bitmap.createBitmap(pixels,W,H,Bitmap.Config.ARGB_8888);
        }catch(Exception e){
            Log.i("Luma","Video unavailable "+e.getClass().getSimpleName());return null;
        }finally{
            if(process!=null){
                if(process.isAlive())process.destroyForcibly();
                try{process.waitFor(150,TimeUnit.MILLISECONDS);process.getInputStream().close();}catch(Exception ignored){}
            }
            if(fd!=null)try{Os.close(fd);}catch(Exception ignored){}
            if(pipe!=null)pipe.delete();
            if(dir!=null)dir.delete();
        }
    }
}
