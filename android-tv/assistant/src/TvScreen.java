package io.github.materacl.luma;

import static io.github.materacl.luma.Luma.tr;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Path;
import android.graphics.Rect;
import android.hardware.HardwareBuffer;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.text.InputType;
import android.util.Base64;
import android.util.Log;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction;
import android.view.accessibility.AccessibilityWindowInfo;
import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import org.json.JSONArray;
import org.json.JSONObject;

/** One instance per conversation. No polling between tool calls, no frame or text on disk. */
final class TvScreen {
    static final Set<String> TOOLS=Set.of("see_screen","search_youtube","screen_key","screen_item","type_text","tap_screen","watch_video","youtube_profile");
    private static String denied(){return tr(R.string.screen_denied);}
    private final Map<Integer,Item> items=new HashMap<>();
    private Remote service;
    private BooleanSupplier alive;
    private int serial,observedWindow=-1,frameId=-1;
    private long observedAt;
    private String observedPackage="";
    private boolean imageAllowed;
    private FrameCheck observedImage;
    private int reads;
    private volatile int requestTurn=-1;
    private final YouTubeProfiles profiles=new YouTubeProfiles();
    private int scenes;
    private final Navigation navigation=new Navigation();
    private String lastLayout="";

    static String activePlayer(){
        Remote remote=Remote.active;
        if(remote==null)return null;
        try{
            AccessibilityNodeInfo root=remote.getRootInActiveWindow();
            if(root==null||root.getPackageName()==null)return null;
            String pkg=root.getPackageName().toString();
            if(!ScreenPolicy.player(pkg))return null;
            Page page=new Page(root,pkg);
            page.scan(root,0);
            return page.blocked||page.count>=550||page.bounds.isEmpty()?null:pkg;
        }catch(RuntimeException e){return null;}
    }

    private static final class Item {
        final AccessibilityNodeInfo node;
        final Rect bounds=new Rect();
        final String text;
        Item(AccessibilityNodeInfo node,String text){
            this.node=node;this.text=text;node.getBoundsInScreen(bounds);
        }
    }
    private static final class Page {
        final AccessibilityNodeInfo root;
        final String pkg;
        final int window;
        final Rect bounds=new Rect();
        final ArrayList<Item> visible=new ArrayList<>();
        int count;
        boolean blocked;
        Page(AccessibilityNodeInfo root,String pkg){
            this.root=root;this.pkg=pkg;window=root.getWindowId();root.getBoundsInScreen(bounds);
        }
        void scan(AccessibilityNodeInfo node,int depth){
            if(node==null||blocked||depth>32||count>=550)return;
            count++;
            if(node.isVisibleToUser()){
                if(secret(node)){blocked=true;return;}
                String raw=name(node);
                if(ScreenPolicy.sensitive(raw)){
                    blocked=true;
                    return;
                }
                String label=ScreenPolicy.label(raw);
                Item item=new Item(node,label);
                Rect rect=item.bounds;
                boolean control=node.isEditable()||node.isClickable()||node.isScrollable()||node.isFocusable();
                if((control||!label.isEmpty())&&Rect.intersects(rect,bounds)
                        &&rect.width()>=18&&rect.height()>=16
                        &&(!label.isEmpty()||node.isEditable()||node.isScrollable()||!rect.equals(bounds))
                        &&!ScreenPolicy.restricted(label)&&node.isEnabled()){
                    if(visible.size()<55||node.isFocused()||node.isEditable())visible.add(item);
                }
            }
            for(int i=0;i<node.getChildCount()&&!blocked&&count<550;i++)scan(node.getChild(i),depth+1);
        }
    }
    private static String name(AccessibilityNodeInfo n){
        String text=n.getText()==null?"":n.getText().toString();
        String desc=n.getContentDescription()==null?"":n.getContentDescription().toString();
        if(text.isEmpty()&&n.getHintText()!=null)text=n.getHintText().toString();
        return text.isEmpty()?desc:desc.isEmpty()||text.equals(desc)?text:text+" · "+desc;
    }
    private static boolean secret(AccessibilityNodeInfo node){
        if(node.isPassword())return true;
        int type=node.getInputType(),v=type&InputType.TYPE_MASK_VARIATION;
        if((type&InputType.TYPE_MASK_CLASS)==InputType.TYPE_CLASS_NUMBER)
            return v==InputType.TYPE_NUMBER_VARIATION_PASSWORD;
        return (type&InputType.TYPE_MASK_CLASS)==InputType.TYPE_CLASS_TEXT &&
            (v==InputType.TYPE_TEXT_VARIATION_PASSWORD||v==InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD||
             v==InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD||v==InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS||
             v==InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS);
    }
    private static long now(){return SystemClock.elapsedRealtime();}
    private void check(){
        if(!alive.getAsBoolean()||service==null||Remote.active!=service||Thread.currentThread().isInterrupted())
            throw new IllegalStateException();
    }
    private Page current(){
        check();
        AccessibilityNodeInfo root=service.getRootInActiveWindow();
        if(root==null||root.getPackageName()==null)return null;
        String pkg=root.getPackageName().toString();
        if(!ScreenPolicy.APPS.contains(pkg))return null;
        Page page=new Page(root,pkg);
        if(page.bounds.isEmpty())return null;
        page.scan(root,0);
        return page.blocked||page.count>=550?null:page;
    }
    private void forget(){
        observedImage=null;
        lastLayout="";
        items.clear();observedWindow=-1;observedPackage="";frameId=-1;observedAt=0;
    }
    private static String layout(Page page){
        StringBuilder out=new StringBuilder();
        for(Item i:page.visible)out.append(i.bounds.flattenToString()).append('|').append(i.text)
            .append('|').append(i.node.isFocused()).append(i.node.isSelected())
            .append('|').append(i.node.isEditable()&&acceptsText(i.node)).append('\n');
        return out.toString();
    }
    private boolean same(Page page){
        return page!=null && page.window==observedWindow && page.pkg.equals(observedPackage) &&
            now()-observedAt<25000;
    }
    private static FrameCheck signature(Bitmap image){
        Bitmap sample=Bitmap.createScaledBitmap(image,96,54,true);
        Bitmap cpu=sample.getConfig()==Bitmap.Config.HARDWARE?sample.copy(Bitmap.Config.ARGB_8888,false):sample;
        try{
            int[] rgb=new int[96*54];
            cpu.getPixels(rgb,0,96,0,0,96,54);
            return new FrameCheck(rgb);
        }finally{
            if(cpu!=sample)cpu.recycle();
            if(sample!=image)sample.recycle();
        }
    }
    private static String jpeg(Bitmap image){
        ByteArrayOutputStream bytes=new ByteArrayOutputStream();
        if(!image.compress(Bitmap.CompressFormat.JPEG,76,bytes)||bytes.size()>490000)return null;
        return "data:image/jpeg;base64,"+Base64.encodeToString(bytes.toByteArray(),Base64.NO_WRAP);
    }
    private String picture(Page page,boolean verify)throws Exception{return picture(page,verify,"");}
    private String picture(Page page,boolean verify,String profileAction) throws Exception {
        if(Build.VERSION.SDK_INT<34||!imageAllowed)return null;
        check();
        CompletableFuture<AccessibilityService.ScreenshotResult> shot=new CompletableFuture<>();
        service.takeScreenshotOfWindow(page.window,service.getMainExecutor(),new AccessibilityService.TakeScreenshotCallback(){
            @Override public void onSuccess(AccessibilityService.ScreenshotResult r){
                if(!shot.complete(r))r.getHardwareBuffer().close();
            }
            @Override public void onFailure(int error){
                Log.i("Luma","Window screenshot unavailable code="+error);
                shot.complete(null);
            }
        });
        AccessibilityService.ScreenshotResult result;
        try{result=shot.get(2200,TimeUnit.MILLISECONDS);}
        catch(Exception e){
            if(!shot.cancel(false)){
                AccessibilityService.ScreenshotResult late=shot.getNow(null);
                if(late!=null)late.getHardwareBuffer().close();
            }
            return null;
        }
        if(result==null)return null;
        try(HardwareBuffer buffer=result.getHardwareBuffer()){
            check();
            Bitmap hw=Bitmap.wrapHardwareBuffer(buffer,result.getColorSpace());
            if(hw==null)return null;
            Bitmap small=null;
            try{
                int w=Math.min(1024,hw.getWidth()),h=Math.max(1,hw.getHeight()*w/hw.getWidth());
                small=Bitmap.createScaledBitmap(hw,w,h,true);
                FrameCheck sig=signature(small);
                if(verify){
                    if(observedImage==null)return null;
                    if("avatar".equals(profileAction))return observedImage.railStill(sig)?"ok":null;
                    return (profileAction.isEmpty()?observedImage.matches(sig):observedImage.still(sig))?"ok":null;
                }
                observedImage=sig;
                return sig.blank?null:jpeg(small);
            }finally{
                if(small!=null&&small!=hw)small.recycle();
                hw.recycle();
            }
        }
    }
    private Object inspect(String status,boolean wantImage,boolean youtubeOnly,boolean video)throws Exception{
        return inspect(status,wantImage,youtubeOnly,video,false);
    }
    private Object inspect(String status,boolean wantImage,boolean youtubeOnly,boolean video,boolean profile)throws Exception{
        forget();
        Page p=current();
        if(p==null || (youtubeOnly&&!p.pkg.equals(ScreenPolicy.YOUTUBE)))return status+" "+denied();
        observedWindow=p.window;observedPackage=p.pkg;observedAt=now();lastLayout=layout(p);
        JSONArray list=new JSONArray();
        for(Item item:p.visible){
            AccessibilityNodeInfo n=item.node;
            int id=++serial;
            items.put(id,item);
            JSONObject o=new JSONObject().put("id",id).put("label",item.text)
                .put("center",new JSONArray().put((item.bounds.centerX()-p.bounds.left)*1000/p.bounds.width())
                .put((item.bounds.centerY()-p.bounds.top)*1000/p.bounds.height()));
            if(n.isFocused())o.put("focused",true);
            if(n.isSelected())o.put("selected",true);
            if(n.isClickable())o.put("click",true);
            if(n.isEditable())o.put("edit",true);
            if(n.isFocusable())o.put("focus",true);
            if(n.isScrollable())o.put("scroll",true);
            list.put(o);
        }
        JSONObject info=new JSONObject().put("status",status).put("app",p.pkg).put("items",list);
        String photo=null;
        boolean youtube=p.pkg.equals(ScreenPolicy.YOUTUBE),videoFrame=false;
        if(wantImage||video||list.length()==0){
            try{photo=picture(p,false);}catch(RuntimeException ignored){}
            boolean blank=observedImage!=null&&observedImage.blank;
            // Only a successful, empty Android window capture can indicate the separate
            // video plane. Never fall back on denied, protected or unavailable windows.
            if(video&&imageAllowed&&youtube&&blank&&same(current())){
                Bitmap frame=VideoFrame.take(service,()->alive.getAsBoolean()&&!Thread.currentThread().isInterrupted());
                if(frame!=null)try{
                    if(!signature(frame).blank){photo=jpeg(frame);videoFrame=photo!=null;}
                }finally{frame.recycle();}
            }
            if(photo==null)info.put("image",!imageAllowed?tr(R.string.frames_off):blank&&youtube?
                tr(R.string.empty_layer):
                tr(R.string.no_frame));
            if(blank&&youtube&&video&&!videoFrame)info.put("video",tr(R.string.no_video));
            if(videoFrame)info.put("video",tr(R.string.single_frame));
        }
        if(!same(current())){forget();return tr(R.string.screen_changed);}
        if(profile){
            int view=++serial;
            profiles.observed(view);
            info.put("view",view);
            if(photo==null&&list.length()==0)info.put("image",imageAllowed&&observedImage!=null&&observedImage.blank?
                tr(R.string.empty_youtube):tr(R.string.no_selection));
        }
        if(youtube)info.put("audioPlaying",service.getSystemService(AudioManager.class).isMusicActive());
        Log.i("Luma","UI items="+list.length()+" frame="+(photo!=null)+" video="+videoFrame);
        if(photo==null)return info.toString();
        if(!videoFrame){frameId=++serial;info.put("frame",frameId);}
        return new JSONArray().put(new JSONObject().put("type","input_text").put("text",info.toString()))
            .put(new JSONObject().put("type","input_image").put("detail","high").put("image_url",photo));
    }

    private Item item(int id,Page page){
        if(!same(page))return null;
        Item old=items.get(id);
        if(old==null)return null;
        for(Item fresh:page.visible){
            if(old.node.equals(fresh.node)&&old.text.equals(fresh.text)&&old.bounds.equals(fresh.bounds))
                return fresh;
        }
        return null;
    }
    private static boolean action(AccessibilityNodeInfo node,int what){
        for(int i=0;i<5 && node!=null;i++,node=node.getParent()){
            if(!node.isEnabled()||!node.isVisibleToUser()||secret(node)||ScreenPolicy.restricted(name(node)))return false;
            if(what==AccessibilityNodeInfo.ACTION_CLICK&&!node.isClickable())continue;
            if(what==AccessibilityNodeInfo.ACTION_FOCUS&&!node.isFocusable())continue;
            if(what==AccessibilityNodeInfo.ACTION_CLICK&&node.isEditable())return node.performAction(AccessibilityNodeInfo.ACTION_FOCUS);
            return node.performAction(what);
        }
        return false;
    }
    private static boolean acceptsText(AccessibilityNodeInfo n){
        return n.getActionList().contains(AccessibilityAction.ACTION_SET_TEXT);
    }
    private static boolean selectToEdit(AccessibilityNodeInfo n){
        return ScreenPolicy.selectToEdit(String.valueOf(n.getClassName()),n.isEditable(),
            n.isFocusable()&&n.isClickable()&&!n.isMultiLine(),acceptsText(n),
            n.getActionList().contains(AccessibilityAction.ACTION_IME_ENTER));
    }
    private boolean keyboardVisible(){
        for(AccessibilityWindowInfo w:service.getWindows())
            if(w.getType()==AccessibilityWindowInfo.TYPE_INPUT_METHOD)return true;
        return false;
    }
    // A TV editor can advertise isEditable before it offers ACTION_SET_TEXT.
    // Revalidate the observed ID, label and bounds after focus and Select.
    private Item readyField(int id,boolean waitForWrite)throws InterruptedException{
        long end=now()+(waitForWrite?1700:700);
        do{
            Item field=item(id,current());
            if(field==null||!field.node.isEditable())return null;
            if(field.node.isFocused()&&(!waitForWrite||acceptsText(field.node)))return field;
            waitUntil(now()+85);
        }while(now()<end);
        return null;
    }
    private String edit(Page page,int id,String text,boolean submit)throws InterruptedException{
        if(!ScreenPolicy.validText(text))return tr(R.string.bad_text);
        Item field=item(id,page);
        if(field==null||!field.node.isEditable())return tr(R.string.find_field);
        if(!navigation.canEnter(text))return tr(R.string.typed_already);
        check();
        if(!field.node.isFocused())field.node.performAction(AccessibilityNodeInfo.ACTION_FOCUS);
        field=readyField(id,false);
        if(field==null)return tr(R.string.screen_changed);
        if(selectToEdit(field.node)){
            if(keyboardVisible())return tr(R.string.input_rejected);
            Page fresh=current();
            field=item(id,fresh);
            if(field==null||!field.node.isFocused()||!field.node.isEditable())
                return tr(R.string.screen_changed);
            if(selectToEdit(field.node)){
                check();
                if(!navigation.activateEditor()||!Remote.press("ok"))return tr(R.string.key_rejected);
                field=readyField(id,true);
                if(field==null)return tr(R.string.input_rejected);
            }
        }
        check();
        AccessibilityNodeInfo n=field.node;
        Bundle bundle=new Bundle();
        bundle.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,text);
        if(!n.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT,bundle))return tr(R.string.input_rejected);
        // UI frameworks may publish the new text a few frames after accepting it.
        long end=now()+1300;
        do{
            Page fresh=current();
            if(!same(fresh))break;
            Item updated=null;
            for(Item i:fresh.visible)if(n.equals(i.node)){updated=i;break;}
            if(updated==null||!updated.node.isEditable())break;
            AccessibilityNodeInfo target=updated.node;
            if(target.getText()!=null&&text.contentEquals(target.getText())){
                navigation.entered(text);
                if(!submit)return tr(R.string.typed);
                if(!target.isFocused())return tr(R.string.sent_text);
                check();
                return target.performAction(AccessibilityAction.ACTION_IME_ENTER.getId())?
                    tr(R.string.search_sent):tr(R.string.find_search);
            }
            waitUntil(now()+85);
        }while(now()<end);
        return tr(R.string.sent_text);
    }
    private String tap(Page page,int frame,int x,int y)throws Exception{
        if(!same(page)||frame!=frameId||frame<=0||x<1||y<1||x>=1000||y>=1000||picture(page,true)==null||!same(current()))
            return tr(R.string.tap_coords);
        int px=page.bounds.left+page.bounds.width()*x/1000;
        int py=page.bounds.top+page.bounds.height()*y/1000;
        for(Item i:page.visible){
            if(i.bounds.contains(px,py)&&!i.text.isEmpty()&&i.node.isClickable()){
                if(action(i.node,AccessibilityNodeInfo.ACTION_CLICK))return tr(R.string.clicked);
            }
        }
        // No blind gesture over a different Android window or native controls.
        if(!page.visible.isEmpty() || !page.pkg.equals(ScreenPolicy.YOUTUBE))return tr(R.string.use_id);
        check();
        Path path=new Path();path.moveTo(px,py);
        GestureDescription g=new GestureDescription.Builder()
            .addStroke(new GestureDescription.StrokeDescription(path,0,65)).build();
        CompletableFuture<Boolean> done=new CompletableFuture<>();
        if(!service.dispatchGesture(g,new AccessibilityService.GestureResultCallback(){
            @Override public void onCompleted(GestureDescription g){done.complete(true);}
            @Override public void onCancelled(GestureDescription g){done.complete(false);}
        },null))return tr(R.string.cannot_tap);
        return done.get(900,TimeUnit.MILLISECONDS)?tr(R.string.tap_sent):tr(R.string.tap_cancelled);
    }
    private void waitUntil(long target)throws InterruptedException{
        while(now()<target){check();Thread.sleep(Math.min(100,Math.max(1,target-now())));}
        check();
    }
    private static JSONObject note(String text)throws Exception{
        return new JSONObject().put("type","input_text").put("text",text);
    }
    private boolean stillHere(){
        if(!alive.getAsBoolean()||service!=Remote.active||Thread.currentThread().isInterrupted())return false;
        try{return same(current());}catch(RuntimeException e){return false;}
    }
    private Object scene(JSONObject args,String spoken)throws Exception{
        String mode=args.optString("mode");
        if(args.length()!=1||!Set.of("scene","sound","both").contains(mode))return denied();
        if(++scenes>1)return tr(R.string.clip_once);
        forget();
        Page page=current();
        if(page==null||!ScreenPolicy.player(page.pkg))return denied();
        observedWindow=page.window;observedPackage=page.pkg;observedAt=now();
        String pkg=page.pkg;
        boolean visuals=!mode.equals("sound")&&imageAllowed;
        boolean requested=!mode.equals("scene")&&Navigation.soundRequested(spoken);
        boolean sound=requested&&PlayerCapture.enabled();
        boolean buffered=sound&&PlayerCapture.buffered();
        boolean past=buffered&&Recall.norm(spoken).matches(".*(?:только что|сказал|прозвучал|предыдущ|что было|just said|just say|just now|previous).*");
        String description=mode.equals("scene")?tr(R.string.audio_not_requested):!requested?tr(R.string.no_explicit_audio):
            !sound?tr(R.string.audio_off):"";
        JSONArray parts=new JSONArray();
        byte[] pcm=past?PlayerCapture.recent(pkg):null;
        long start=now();
        int photos=0;
        // The recorder checks the active player periodically. Never traverse the Android
        // accessibility tree on every non-blocking PCM read.
        try(PlayerCapture.Clip clip=sound&&!buffered?PlayerCapture.start(pkg,alive):null){
            try{
                if(visuals){
                    for(int i=0;i<4;i++){
                        waitUntil(start+i*1800);
                        Page p=current();
                        if(!same(p))return tr(R.string.app_changed);
                        observedImage=null;
                        String photo=picture(p,false);
                        boolean videoPlane=false;
                        if(observedImage==null)break;
                        if(observedImage.blank&&ScreenPolicy.YOUTUBE.equals(pkg)&&stillHere()){
                            Bitmap frame=VideoFrame.take(service,this::stillHere);
                            if(frame!=null)try{
                                if(!signature(frame).blank){photo=jpeg(frame);videoPlane=photo!=null;}
                            }finally{frame.recycle();}
                        }
                        if(!stillHere())return tr(R.string.clip_changed);
                        if(photo!=null){
                            photos++;
                            parts.put(note(tr(R.string.frame)+photos+tr(R.string.after)+(now()-start)+tr(R.string.millis)+(videoPlane?tr(R.string.video_layer):tr(R.string.player_layer))));
                            parts.put(new JSONObject().put("type","input_image").put("detail","high").put("image_url",photo));
                        }
                    }
                }
                if(sound){
                    if(!past){
                        waitUntil(start+6200);
                        pcm=buffered?PlayerCapture.recent(pkg):clip==null?null:clip.snapshot();
                    }
                    if(clip!=null)clip.close();
                    if(!stillHere()||!PlayerCapture.enabled())return tr(R.string.analysis_stopped);
                    int ms=pcm==null?0:pcm.length*1000/PlayerAudio.PER_SEC;
                    description=(past?tr(R.string.before_request):tr(R.string.during_request))+ms+tr(R.string.millis)+
                        SceneAudio.describe(service,pcm,()->PlayerCapture.enabled()&&stillHere());
                }
                if(!stillHere())return tr(R.string.screen_discarded);
                Log.i("Luma","Scene frames="+photos+" audioEnabled="+sound);
                parts.put(note(new JSONObject().put("app",pkg).put("frames",photos)
                    .put("audio",description).put("limit",tr(R.string.clip_guard)).toString()));
                return photos==0?parts.getJSONObject(0).getString("text"):parts;
            }finally{
                if(pcm!=null)java.util.Arrays.fill(pcm,(byte)0);
                forget();
            }
        }
    }

    private static Object evidence(Object data,String check)throws Exception{
        if(data instanceof JSONArray){
            JSONArray parts=(JSONArray)data;
            return parts.put(note(check));
        }
        return data+" "+check;
    }
    /** Re-read on a slow transition without pressing a second time. Return only the latest observation. */
    private Object afterAction(String status,String key,Page before)throws Exception{
        boolean selected="ok".equals(key)||"click".equals(key)||"tap".equals(key);
        boolean youtube=ScreenPolicy.YOUTUBE.equals(before.pkg);
        FrameCheck image=observedImage;
        String old=layout(before);
        long started=now();
        waitUntil(started+(selected?1120:530));
        for(int pass=0;pass<2;pass++){
            Object result=inspect(status,false,false,false);
            if(observedWindow<0){
                if(pass==0&&current()==null){waitUntil(now()+680);continue;}
                return result;
            }
            boolean sameWindow=before.window==observedWindow&&before.pkg.equals(observedPackage);
            boolean blank=observedImage!=null&&observedImage.blank;
            boolean still=sameWindow&&old.equals(lastLayout)&&
                (image!=null?image.still(observedImage):!old.isEmpty()&&observedImage==null);
            boolean emptyPlayer=selected&&youtube&&sameWindow&&blank;
            boolean playing=emptyPlayer&&service.getSystemService(AudioManager.class).isMusicActive();
            if(pass==0&&(still||emptyPlayer)){
                waitUntil(now()+(emptyPlayer?playing?620:1750:730));
                continue;
            }
            navigation.observed(still);
            Log.i("Luma","Verify step="+key+" unchanged="+still+" playerAudio="+playing+" pass="+pass);
            if(still)return evidence(result,tr(R.string.no_change));
            if(emptyPlayer)return evidence(result,playing?
                tr(R.string.playing_blank):
                tr(R.string.player_blank));
            return evidence(result,tr(R.string.verify_state));
        }
        return denied();
    }

    boolean profileVerified(int turn){
        return requestTurn==turn&&profiles.verified();
    }
    private Object profileLook(String status)throws Exception{
        profiles.observed(0);
        return inspect(status,true,true,false,true);
    }
    private Object profile(JSONObject args,String spoken,String automatic)throws Exception{
        if(args.length()!=4)return denied();
        String action=args.getString("action");
        if("look".equals(action)){
            Page p=current();
            if(p==null||!ScreenPolicy.YOUTUBE.equals(p.pkg))
                return tr(R.string.youtube_only);
            return profileLook(tr(R.string.check_yt));
        }
        Page page=current();
        if(page==null||!ScreenPolicy.YOUTUBE.equals(page.pkg))return denied();
        if(!profiles.current(args.getInt("view"))||!same(page)||!lastLayout.equals(layout(page)))
            return tr(R.string.refresh_yt);
        if(profiles.canMove(action)){
            check();
            profiles.observed(0);
            if(!Remote.press(action))return tr(R.string.button_rejected);
            waitUntil(now()+620);
            return profileLook(tr(R.string.check_focus));
        }
        String label=args.getString("label").trim();
        JSONArray labels=args.getJSONArray("profiles");
        if(labels.length()>24)return denied();
        ArrayList<String> names=new ArrayList<>();
        for(int i=0;i<labels.length();i++)names.add(labels.getString(i));
        AccessibilityNodeInfo node=page.root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
        String nativeFocus=node==null||node.equals(page.root)?"":name(node).trim();
        if(node!=null&&(secret(node)||node.isEditable()||ScreenPolicy.restricted(name(node))))return denied();
        boolean active="active".equals(action);
        if(!active&&!profiles.mayConfirm(action,spoken,label,names,nativeFocus,automatic))
            return tr(R.string.unsafe_profile);
        if(frameId>0){
            if(picture(page,true,action)==null)return tr(R.string.image_changed);
        }else if(active?items.values().stream().noneMatch(i->(i.node.isSelected()||i.node.isChecked())
                                &&Recall.norm(i.text).equals(Recall.norm(label))):nativeFocus.isEmpty()){
            return tr(R.string.no_confirmation);
        }
        Page latest=current();
        if(!same(latest)||!lastLayout.equals(layout(latest)))return tr(R.string.focus_changed);
        if(active)return profiles.confirmActive(spoken,label,names,automatic)?
            tr(R.string.profile_verified):tr(R.string.profile_unknown);
        check();
        if(!Remote.press("ok"))return tr(R.string.ok_error);
        profiles.sent(action,label);
        waitUntil(now()+(profiles.hasChosen()?1800:880));
        return profileLook(profiles.hasChosen()?
            tr(R.string.selection_sent):
            tr(R.string.find_profile));
    }

    private Object openYoutube(String query)throws Exception{
        if(!ScreenPolicy.validText(query))return tr(R.string.bad_request);
        check();
        Uri uri=new Uri.Builder().scheme("https").authority("www.youtube.com").path("/results")
            .appendQueryParameter("search_query",query).build();
        Intent search=new Intent(Intent.ACTION_VIEW,uri).setPackage(ScreenPolicy.YOUTUBE)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        forget();
        service.startActivity(search);
        Thread.sleep(1400);
        for(int i=0;i<8;i++){
            Page page=current();
            if(page!=null && page.pkg.equals(ScreenPolicy.YOUTUBE))break;
            Thread.sleep(200);
        }
        Thread.sleep(320);
        return inspect(tr(R.string.youtube_results),true,true,false);
    }
    Object run(String name,JSONObject args,BooleanSupplier valid,boolean allowImage,int turn,String spoken,String automatic)throws Exception{
        service=Remote.active;alive=valid;imageAllowed=allowImage;
        if(requestTurn!=turn){profiles.reset();requestTurn=turn;reads=scenes=0;navigation.newTurn();forget();}
        if(service==null)return tr(R.string.access_needed);
        check();
        if("youtube_profile".equals(name)){
            Object result=profile(args,spoken,automatic);
            return automatic.isEmpty()?result:evidence(result,tr(R.string.profile_target)+JSONObject.quote(automatic));
        }
        if("watch_video".equals(name))return scene(args,spoken);
        if("see_screen".equals(name)&&args.length()==2){
            if(++reads>2)return tr(R.string.stop);
            return inspect(tr(R.string.visible),args.getBoolean("image"),false,args.getBoolean("video"));
        }
        reads=0;
        if("search_youtube".equals(name)&&args.length()==1){
            if(!navigation.allow("submit:"+Recall.norm(args.getString("query"))))return tr(R.string.search_once);
            return openYoutube(args.getString("query"));
        }
        Page p=current();
        if(p==null)return denied();
        String step=name.equals("screen_key")?args.optString("key"):name.equals("screen_item")?
            args.optString("operation"):name.equals("tap_screen")?"tap":name;
        String status;
        if(navigation.stopped())return tr(R.string.goal_unknown);
        switch(name){
            case "screen_key":{
                String key=args.getString("key");
                int repeat=args.getInt("count");
                if(args.length()!=3||!Set.of("left","right","up","down","back","ok").contains(key)
                    ||repeat<1||repeat>5||(repeat!=1&&("back".equals(key)||"ok".equals(key))))return tr(R.string.invalid_key);
                if("ok".equals(key)){
                    if(!same(p)||items.isEmpty()&&frameId<=0)return tr(R.string.focus_first);
                    if(!lastLayout.equals(layout(p))||frameId>0&&(picture(p,true)==null||!same(current())))return tr(R.string.before_ok);
                    AccessibilityNodeInfo focused=p.root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
                    if(focused!=null&&(secret(focused)||ScreenPolicy.restricted(name(focused))))return denied();
                }
                check();
                if(!navigation.allow(key))return tr(R.string.repeated_key);
                for(int i=0;i<repeat;i++){
                    if(i>0){
                        Thread.sleep(230);
                        Page next=current();
                        if(next==null||next.window!=p.window||!p.pkg.equals(next.pkg))return tr(R.string.screen_refresh);
                    }
                    if(!Remote.press(key))return tr(R.string.key_rejected);
                }
                status=tr(R.string.key_sent);break;
            }
            case "screen_item":{
                Item target=item(args.getInt("id"),p);
                if(args.length()!=3||target==null)return tr(R.string.item_changed);
                int what;
                switch(args.getString("operation")){
                    case "click":what=AccessibilityNodeInfo.ACTION_CLICK;break;
                    case "focus":what=AccessibilityNodeInfo.ACTION_FOCUS;break;
                    case "scroll_forward":what=AccessibilityNodeInfo.ACTION_SCROLL_FORWARD;break;
                    case "scroll_back":what=AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD;break;
                    default:return denied();
                }
                check();
                if(!navigation.allow(step+"|"+target.text+"|"+target.bounds.flattenToString()))return tr(R.string.target_same);
                status=action(target.node,what)?tr(R.string.action_done):tr(R.string.try_remote);break;
            }
            case "type_text":
                if(args.length()!=4)return denied();
                status=edit(p,args.getInt("id"),args.getString("text"),args.getBoolean("submit"));break;
            case "tap_screen":
                if(args.length()!=4)return denied();
                if(!navigation.allow("tap:"+args.getInt("x")+":"+args.getInt("y")))return tr(R.string.no_repeat);
                status=tap(p,args.getInt("frame"),args.getInt("x"),args.getInt("y"));break;
            default:return denied();
        }
        return afterAction(status,step,p);
    }
}
