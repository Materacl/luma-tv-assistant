package io.github.materacl.luma;

import static io.github.materacl.luma.Luma.tr;

import android.app.Activity;
import android.os.Bundle;
import android.view.*;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import java.util.List;

/** Local, non-exported editor. A profile is looked up again by ID before every change. */
public final class MemoryEditor extends Activity {
    private static final int PAGE=6;
    private LumaSheet sheet;
    private Memory memory;
    private String label;
    private boolean personal;
    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        setRecentsScreenshotEnabled(false);
        sheet=new LumaSheet(this);setContentView(sheet);
        sheet.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        sheet.setImportantForContentCapture(View.IMPORTANT_FOR_CONTENT_CAPTURE_NO_EXCLUDE_DESCENDANTS);
        getOnBackInvokedDispatcher().registerOnBackInvokedCallback(0,sheet::back);
        String id=getIntent().getStringExtra("owner");
        personal=id!=null;
        if(!allowed()){error(tr(R.string.editor_locked));return;}
        try{
            if(personal){
                VoiceProfiles.Person p=VoiceProfiles.byId(this,id);
                if(p==null){finish();return;}
                label=tr(R.string.memory_for)+p.name;
                memory=new Memory(this,p);
            }else if(getIntent().getBooleanExtra("legacy",false)){
                label=tr(R.string.old_entries);
                memory=new Memory(this);
            }else{
                label=tr(R.string.shared_entries);
                memory=Memory.shared(this);
            }
            list(0);
        }catch(Exception e){error(tr(R.string.load_error));}
    }
    private boolean allowed(){
        return !personal||VoiceProfiles.enabled(this)&&VoiceProfiles.trustNames(this);
    }
    private void error(String text){
        sheet.page(tr(R.string.memory),text,"",this::finish);
        sheet.action(tr(R.string.back),this::finish);
    }
    private void list(int index){
        if(!allowed()){finish();return;}
        try{
            List<String> facts=new java.util.ArrayList<>(memory.entries());
            java.util.Collections.reverse(facts);
            int count=facts.size();
            int pos=Math.min(index,Math.max(0,count-1)),first=pos/PAGE*PAGE,last=Math.min(count,first+PAGE);
            String range=count==0?tr(R.string.no_entries):(first+1)+"–"+last+" / "+count;
            sheet.page(tr(R.string.memory),label,range,this::finish);
            sheet.focus(pos-first);
            for(int i=first;i<last;i++){
                int row=i;
                String text=facts.get(i);
                String preview=text.codePointCount(0,text.length())>76?text.substring(0,text.offsetByCodePoints(0,74))+"…":text;
                sheet.link("memory",preview,"",()->detail(row,text));
            }
            if(last<count)sheet.action(tr(R.string.next_page),()->list(last));
            if(first>0)sheet.action(tr(R.string.prev_page),()->list(first-PAGE));
            sheet.action(tr(R.string.back),this::finish);
        }catch(Exception e){error(tr(R.string.load_error));}
    }
    private void detail(int index,String text){
        if(!allowed()){finish();return;}
        hideKeyboard();
        Runnable back=()->list(index);
        sheet.page(label,tr(R.string.entry),text,back);
        sheet.action(tr(R.string.edit_entry),()->edit(index,text));
        sheet.danger(tr(R.string.delete),()->{
            Runnable cancel=()->detail(index,text);
            sheet.page(label,tr(R.string.delete_entry),text,cancel);
            sheet.action(tr(R.string.cancel),cancel);
            sheet.danger(tr(R.string.delete),()->{
                if(allowed()&&memory.change(text,null))list(index);
                else error(tr(R.string.entry_failed));
            });
        });
        sheet.action(tr(R.string.back),back);
    }
    private void hideKeyboard(){
        getSystemService(InputMethodManager.class).hideSoftInputFromWindow(sheet.getWindowToken(),0);
    }
    private void edit(int index,String text){
        if(!allowed()){finish();return;}
        Runnable cancel=()->detail(index,text);
        sheet.page(label,tr(R.string.edit_entry),tr(R.string.edit_hint),cancel);
        sheet.focus(-1);
        EditText input=sheet.field(tr(R.string.entry),text,180);
        input.setSaveEnabled(false);
        sheet.action(tr(R.string.save),()->{
            String value=input.getText().toString().trim();
            if(!Recall.safe(value)||Recall.memoryTalk(value)){sheet.error(input,tr(R.string.invalid_entry));return;}
            if(!allowed()||!memory.change(text,value)){sheet.error(input,tr(R.string.entry_failed));return;}
            hideKeyboard();list(index);
        });
        sheet.action(tr(R.string.cancel),cancel);
        input.requestFocus();
    }
    @Override protected void onStop(){
        sheet.hide();
        if(!isFinishing())finish();
        super.onStop();
    }
}
