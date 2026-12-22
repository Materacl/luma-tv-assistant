package io.github.materacl.luma;

import static io.github.materacl.luma.Luma.tr;

import android.app.Activity;
import android.os.Bundle;
import android.text.InputFilter;
import android.text.InputType;
import android.text.method.PasswordTransformationMethod;
import android.view.View;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;

/** This window only accepts new keys. It never loads an existing one into the UI. */
public final class KeyEntry extends Activity {
    private LumaSheet sheet;
    private EditText input;
    private boolean saving;

    @Override public void onCreate(Bundle saved){
        super.onCreate(saved);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        setRecentsScreenshotEnabled(false);
        sheet=new LumaSheet(this);
        setContentView(sheet);
        getOnBackInvokedDispatcher().registerOnBackInvokedCallback(0,()->{
            if(!saving)finish();
        });
        form(false);
    }

    private void form(boolean failed){
        boolean replace=DeviceKey.state(getSharedPreferences("voice",MODE_PRIVATE))!=ProjectKey.State.MISSING;
        sheet.page("GPT-Live",tr(replace?R.string.replace_key:R.string.enter_key),
            tr(failed?R.string.key_save_failed:R.string.key_instructions),this::finish);
        sheet.focus(-1);
        input=sheet.field(tr(R.string.key_label),"");
        input.setSaveEnabled(false);
        input.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        input.setImportantForContentCapture(View.IMPORTANT_FOR_CONTENT_CAPTURE_NO_EXCLUDE_DESCENDANTS);
        input.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD|
            InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        input.setTransformationMethod(new PasswordTransformationMethod(){
            // Avoid briefly displaying the most recently typed character on a shared screen.
            @Override public void onTextChanged(CharSequence s,int start,int before,int count){}
        });
        input.setImeOptions(EditorInfo.IME_ACTION_DONE|EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING|
            EditorInfo.IME_FLAG_NO_EXTRACT_UI|EditorInfo.IME_FLAG_NO_FULLSCREEN);
        // The name field normally has a 56-character cap. Validate the entire paste instead.
        input.setFilters(new InputFilter[0]);
        sheet.action(tr(R.string.save_key),this::save);
        sheet.action(tr(R.string.cancel),this::finish);
        input.requestFocus();
    }

    private void save(){
        if(saving)return;
        byte[] raw=ProjectKey.parse(input.getText());
        if(raw==null){
            sheet.error(input,tr(R.string.key_format));
            input.selectAll();
            return;
        }
        saving=true;
        getSystemService(InputMethodManager.class).hideSoftInputFromWindow(input.getWindowToken(),0);
        input.getText().clear();
        sheet.page("GPT-Live",tr(R.string.key_saving),"",()->{});
        new Thread(()->{
            boolean stored;
            try{stored=DeviceKey.save(getApplicationContext(),raw);}
            catch(Exception e){stored=false;}
            final boolean ok=stored;
            runOnUiThread(()->{
                if(isFinishing()||isDestroyed())return;
                saving=false;
                if(ok){setResult(RESULT_OK);finish();}
                else form(true);
            });
        },"luma-key-save").start();
    }

    @Override protected void onStop(){
        if(input!=null)input.getText().clear();
        super.onStop();
    }
}
