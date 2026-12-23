package io.github.materacl.luma;

import static io.github.materacl.luma.Luma.tr;

import android.app.Activity;
import android.content.*;
import android.content.pm.*;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.widget.ProgressBar;
import java.io.*;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.concurrent.TimeUnit;
import okhttp3.*;
import org.json.*;

/** Check on demand or when opening Luma. No service, credentials or automatic installation. */
public final class Updates extends Activity {
    private static final String PUBLIC_ID="io.github.materacl.luma";
    private static final int PICK=14,ALLOW=15;
    private static final OkHttpClient HTTP=new OkHttpClient.Builder().followRedirects(false)
        .connectTimeout(10,TimeUnit.SECONDS).readTimeout(24,TimeUnit.SECONDS).build();
    private LumaSheet sheet;
    private volatile int generation;
    private volatile Call download;
    private String staged;
    private Release current;
    private static SharedPreferences prefs(Context c){return c.getSharedPreferences("updates",MODE_PRIVATE);}
    static String version(Context c){
        try{return c.getPackageManager().getPackageInfo(c.getPackageName(),0).versionName;}
        catch(Exception e){return "";}
    }
    static String label(Context c){
        String old=version(c),tag=prefs(c).getString("latest","");
        return Release.newer(tag,old)?tr(R.string.available_version)+tag:old;
    }
    static String notice(Context c){
        String tag=prefs(c).getString("latest","");
        return Release.newer(tag,version(c))?tr(R.string.release_hint)+tag:"";
    }
    private static boolean due(Context app){
        SharedPreferences p=prefs(app);
        long age=System.currentTimeMillis()-p.getLong("checked",0);
        return p.getBoolean("auto",true)&&(age<0||age>=86400000);
    }
    static void checkWhenDue(Context c){
        Context app=c.getApplicationContext();
        if(!due(app))return;
        long last=prefs(app).getLong("attempt",0),now=System.currentTimeMillis();
        if(now>=last&&now-last<3600000)return;
        prefs(app).edit().putLong("attempt",now).apply();
        new Thread(()->{
            try{latest(app);}catch(Exception ignored){}
        },"luma-release").start();
    }
    private static Request request(String url){
        return new Request.Builder().url(url).header("User-Agent","Luma-TV-Updates").build();
    }
    static Release parse(JSONObject json)throws Exception{
        if(json.getBoolean("draft")||json.getBoolean("prerelease"))throw new IOException();
        String tag=json.getString("tag_name");
        if(!tag.startsWith("v")||!Release.valid(tag.substring(1)))throw new IOException();
        JSONArray assets=json.getJSONArray("assets");
        for(int i=0;i<assets.length();i++){
            JSONObject a=assets.getJSONObject(i);
            if(!a.getString("name").equals(Release.file(tag.substring(1))))continue;
            Release r=new Release(tag,a.getString("digest"),a.getLong("size"));
            if(r.url().equals(a.getString("browser_download_url"))&&"uploaded".equals(a.getString("state")))return r;
        }
        throw new IOException();
    }
    private static synchronized Release latest(Context c)throws Exception{
        try(Response res=HTTP.newCall(request(Release.LATEST)).execute()){
            if(!res.isSuccessful()||res.body()==null)throw new IOException();
            byte[] b=res.body().byteStream().readNBytes(1048577);
            if(b.length>1048576)throw new IOException();
            Release r=parse(new JSONObject(new String(b,StandardCharsets.UTF_8)));
            prefs(c).edit().putString("latest",r.version).putLong("checked",System.currentTimeMillis()).apply();
            return r;
        }
    }
    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        sheet=new LumaSheet(this);setContentView(sheet);
        getOnBackInvokedDispatcher().registerOnBackInvokedCallback(0,sheet::back);
        menu("");
    }
    private void cancel(){
        generation++;
        if(download!=null)download.cancel();
    }
    @Override public void onDestroy(){cancel();super.onDestroy();}
    private boolean alive(int id){return generation==id&&!isFinishing()&&!isDestroyed();}
    private void menu(String note){
        cancel();
        boolean official=PUBLIC_ID.equals(getPackageName());
        String installed=version(this),tag=prefs(this).getString("latest","");
        boolean newer=Release.newer(tag,installed);
        if(note.isEmpty()&&prefs(this).contains("latest"))
            note=newer?tr(R.string.available_version)+tag:tr(R.string.up_to_date);
        String info=note+(note.isEmpty()?"":"\n")+(official?tr(R.string.update_info):tr(R.string.update_edition));
        sheet.page(tr(R.string.updates),"Luma "+installed,info,this::finish);
        if(official&&newer)sheet.action(tr(R.string.download_update)+tag,()->check(true));
        sheet.action(tr(R.string.check_now),()->check(false));
        sheet.action(tr(R.string.local_apk),this::pick);
        boolean auto=prefs(this).getBoolean("auto",true);
        sheet.toggle("update",tr(R.string.auto_updates),auto,()->{
            prefs(this).edit().putBoolean("auto",!auto).apply();menu("");
        });
        sheet.action(tr(R.string.back),this::finish);
    }
    private void check(boolean fetch){
        String expected=prefs(this).getString("latest","");
        int id=++generation;
        sheet.page(tr(R.string.updates),tr(R.string.checking_updates),"",()->menu(""));
        sheet.action(tr(R.string.cancel),()->menu(""));
        new Thread(()->{
            try{
                Release result=latest(getApplicationContext());
                runOnUiThread(()->{
                    if(!alive(id))return;
                    if(fetch&&PUBLIC_ID.equals(getPackageName())&&expected.equals(result.version)
                            &&Release.newer(result.version,version(this)))stage(result,null);
                    else menu("");
                });
            }catch(Exception e){runOnUiThread(()->{if(alive(id))menu(tr(R.string.update_error));});}
        },"luma-check").start();
    }
    private void pick(){
        Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType(UpdateFile.MIME);
        try{startActivityForResult(i,PICK);}
        catch(ActivityNotFoundException e){menu(tr(R.string.no_picker));}
    }
    @Override protected void onActivityResult(int code,int result,Intent data){
        super.onActivityResult(code,result,data);
        if(code==PICK&&result==RESULT_OK&&data!=null&&data.getData()!=null){
            Uri uri=data.getData();
            if("content".equals(uri.getScheme())&&!UpdateFile.uri(this).equals(uri))stage(null,uri);
            else menu(tr(R.string.invalid_apk));
        }else if(code==ALLOW&&staged!=null)confirm();
    }
    private void stage(Release remote,Uri local){
        int id=++generation;
        staged=null;current=remote;
        sheet.page(tr(R.string.updates),tr(remote==null?R.string.checking_apk:R.string.downloading),
            tr(R.string.verify_apk),()->menu(""));
        ProgressBar progress=sheet.progress();
        progress.setMax(100);progress.setIndeterminate(remote==null);
        sheet.action(tr(R.string.cancel),()->menu(""));
        new Thread(()->{
            File tmp=null;
            try{
                tmp=File.createTempFile("luma-",".apk",getCacheDir());
                if(remote==null){
                    try(InputStream input=getContentResolver().openInputStream(local)){
                        if(input==null)throw new IOException();
                        copy(input,tmp,null,id,progress);
                    }
                }else{
                    String url=remote.url();
                    for(int hop=0;hop<3;hop++){
                        if(!alive(id))return;
                        Call call=HTTP.newCall(request(url));
                        download=call;
                        try(Response res=call.execute()){
                            if(res.isRedirect()){
                                URI next=URI.create(res.header("Location",""));
                                if(!Release.asset(next))throw new IOException();
                                url=next.toString();continue;
                            }
                            if(res.code()!=200||res.body()==null)throw new IOException();
                            copy(res.body().byteStream(),tmp,remote,id,progress);
                            break;
                        }
                    }
                }
                if(!alive(id))return;
                String verified=verify(this,tmp,remote);
                File ready=tmp;
                runOnUiThread(()->{
                    if(!alive(id)){ready.delete();return;}
                    if(!ready.renameTo(UpdateFile.apk(this))){ready.delete();menu(tr(R.string.invalid_apk));return;}
                    staged=verified;confirm();
                });
                tmp=null;
            }catch(Exception e){
                int reason=remote!=null&&e instanceof IOException?R.string.download_failed:R.string.invalid_apk;
                runOnUiThread(()->{if(alive(id))menu(tr(reason));});
            }finally{if(tmp!=null)tmp.delete();}
        },"luma-apk").start();
    }
    private void copy(InputStream input,File file,Release remote,int id,ProgressBar bar)throws Exception{
        byte[] buf=new byte[65536];
        MessageDigest hash=MessageDigest.getInstance("SHA-256");
        long size=0;
        int last=-1;
        try(OutputStream out=new BufferedOutputStream(new FileOutputStream(file))){
            for(int n;(n=input.read(buf))!=-1;){
                if(!alive(id)||(size+=n)>Release.MAX||remote!=null&&size>remote.bytes)throw new IOException();
                hash.update(buf,0,n);out.write(buf,0,n);
                if(remote!=null){
                    int percent=(int)(size*100/remote.bytes);
                    if(percent>last){
                        last=percent;
                        runOnUiThread(()->{if(alive(id))bar.setProgress(percent);});
                    }
                }
            }
        }
        if(remote!=null){
            StringBuilder hex=new StringBuilder();
            for(byte b:hash.digest())hex.append(String.format(java.util.Locale.ROOT,"%02x",b&255));
            if(size!=remote.bytes||!remote.digest.contentEquals(hex))throw new SecurityException();
        }
    }
    static String verify(Context c,File file,Release remote)throws Exception{
        PackageManager pm=c.getPackageManager();
        PackageInfo old=pm.getPackageInfo(c.getPackageName(),PackageManager.GET_SIGNING_CERTIFICATES);
        PackageInfo next=pm.getPackageArchiveInfo(file.getAbsolutePath(),PackageManager.GET_SIGNING_CERTIFICATES);
        if(next==null||next.signingInfo==null||old.signingInfo==null)throw new SecurityException();
        Signature[] a=old.signingInfo.getApkContentsSigners(),b=next.signingInfo.getApkContentsSigners();
        if(!Release.compatible(old.packageName,next.packageName,old.getLongVersionCode(),next.getLongVersionCode(),
                a.length==1&&b.length==1&&a[0].equals(b[0]))||!Release.newer(next.versionName,old.versionName)
                ||remote!=null&&!remote.version.equals(next.versionName))throw new SecurityException();
        return next.versionName;
    }
    private void confirm(){
        boolean allowed=getPackageManager().canRequestPackageInstalls();
        sheet.page(tr(R.string.updates),"Luma "+version(this)+" → "+staged,
            tr(allowed?R.string.install_note:R.string.install_permission),()->menu(""));
        sheet.action(tr(allowed?R.string.install_update:R.string.open_installer_settings),()->{
            if(allowed){install();return;}
            try{startActivityForResult(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:"+getPackageName())),ALLOW);}
            catch(ActivityNotFoundException e){menu(tr(R.string.no_installer));}
        });
        sheet.action(tr(R.string.cancel),()->menu(""));
    }
    private void install(){
        try{
            File apk=UpdateFile.apk(this);
            if(!verify(this,apk,current).equals(staged))throw new SecurityException();
            Intent launch=new Intent(Intent.ACTION_VIEW).setDataAndType(UpdateFile.uri(this),UpdateFile.MIME)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            ResolveInfo target=getPackageManager().resolveActivity(launch,PackageManager.MATCH_SYSTEM_ONLY|PackageManager.MATCH_DEFAULT_ONLY);
            if(target==null||target.activityInfo==null)throw new ActivityNotFoundException();
            launch.setClassName(target.activityInfo.packageName,target.activityInfo.name);
            startActivity(launch);
        }catch(Exception e){menu(tr(R.string.no_installer));}
    }
}
