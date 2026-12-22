package io.github.materacl.luma;

import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.util.Arrays;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.spec.GCMParameterSpec;
import org.json.JSONObject;

/** Separate Android Keystore keys for conversation memory and voluntary voice profiles. */
final class LocalVault {
    private static final String STORE="AndroidKeyStore";
    private final String ALIAS,BLOB;
    LocalVault(String alias,String blob){ALIAS=alias;BLOB=blob;}
    String indexId(){return BLOB;}
    private static KeyStore keys()throws Exception{
        KeyStore ks=KeyStore.getInstance(STORE);
        ks.load(null);return ks;
    }
    /** A disposable SQLite index uses the owner's existing key and a distinct authenticated domain. */
    synchronized byte[] index(SharedPreferences prefs,byte[] bytes,boolean encrypt)throws Exception{
        if(!prefs.contains(BLOB))throw new IllegalStateException();
        Cipher c=Cipher.getInstance("AES/GCM/NoPadding");
        java.security.Key key=keys().getKey(ALIAS,null);
        byte[] aad=("luma.rubert.q8.v1."+BLOB).getBytes(StandardCharsets.UTF_8);
        if(!encrypt){
            if(bytes.length<28)throw new IllegalStateException();
            c.init(Cipher.DECRYPT_MODE,key,new GCMParameterSpec(128,bytes,0,12));
            c.updateAAD(aad);
            return c.doFinal(bytes,12,bytes.length-12);
        }
        c.init(Cipher.ENCRYPT_MODE,key);c.updateAAD(aad);
        byte[] iv=c.getIV();
        if(iv.length!=12)throw new IllegalStateException();
        byte[] out=Arrays.copyOf(iv,iv.length+c.getOutputSize(bytes.length));
        c.doFinal(bytes,0,bytes.length,out,iv.length);
        return out;
    }
    synchronized boolean clear(SharedPreferences prefs){
        boolean ok=prefs.edit().remove(BLOB).commit();
        try{keys().deleteEntry(ALIAS);}catch(Exception ignored){}
        return ok;
    }
    synchronized JSONObject read(SharedPreferences prefs)throws Exception{
        String value=prefs.getString(BLOB,"");
        if(value.isEmpty())return new JSONObject();
        byte[] box=Base64.decode(value,Base64.NO_WRAP);
        if(box.length<28)throw new IllegalStateException();
        Cipher c=Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.DECRYPT_MODE,keys().getKey(ALIAS,null),new GCMParameterSpec(128,box,0,12));
        byte[] raw=c.doFinal(box,12,box.length-12);
        try{return new JSONObject(new String(raw,StandardCharsets.UTF_8));}
        finally{Arrays.fill(raw,(byte)0);}
    }
    synchronized boolean write(SharedPreferences prefs,JSONObject data)throws Exception{
        KeyStore ks=keys();
        if(!ks.containsAlias(ALIAS)){
            KeyGenerator gen=KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,STORE);
            gen.init(new KeyGenParameterSpec.Builder(ALIAS,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setKeySize(256)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());
            gen.generateKey();
        }
        Cipher c=Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.ENCRYPT_MODE,ks.getKey(ALIAS,null));
        byte[] iv=c.getIV();
        if(iv.length!=12)throw new IllegalStateException();
        byte[] raw=data.toString().getBytes(StandardCharsets.UTF_8);
        byte[] box;
        try{box=Arrays.copyOf(iv,iv.length+c.getOutputSize(raw.length));c.doFinal(raw,0,raw.length,box,iv.length);}
        finally{Arrays.fill(raw,(byte)0);}
        return prefs.edit().putString(BLOB,Base64.encodeToString(box,Base64.NO_WRAP)).commit();
    }
}
