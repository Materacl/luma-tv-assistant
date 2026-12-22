package io.github.materacl.luma;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.Arrays;

/** The TV form and the ADB helper store the same encrypted value. */
final class DeviceKey {
    private static final String STORE="AndroidKeyStore", ALIAS="luma.voice.v1", BLOB="wrappedKey";
    private static KeyStore store() throws Exception {
        KeyStore keys=KeyStore.getInstance(STORE);
        keys.load(null);
        return keys;
    }
    private static synchronized PublicKey publicKeyForWrapping() throws Exception {
        KeyStore keys=store();
        if(!keys.containsAlias(ALIAS)){
            KeyPairGenerator gen=KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_RSA,STORE);
            gen.initialize(new KeyGenParameterSpec.Builder(ALIAS,KeyProperties.PURPOSE_DECRYPT)
                .setKeySize(2048).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_RSA_OAEP)
                .setDigests(KeyProperties.DIGEST_SHA256,KeyProperties.DIGEST_SHA1).build());
            gen.generateKeyPair();
        }
        return keys.getCertificate(ALIAS).getPublicKey();
    }
    static String publicKey() throws Exception {
        return Base64.encodeToString(publicKeyForWrapping().getEncoded(),Base64.NO_WRAP);
    }
    private static byte[] open(String blob) throws Exception {
        return ProjectKey.unwrap((PrivateKey)store().getKey(ALIAS,null),Base64.decode(blob,Base64.NO_WRAP));
    }
    static String read(Context ctx) throws Exception {
        SharedPreferences prefs=ctx.getSharedPreferences("voice",0);
        if(state(prefs)!=ProjectKey.State.READY)throw new GeneralSecurityException();
        byte[] raw=open(prefs.getString(BLOB,""));
        try{return new String(raw,StandardCharsets.US_ASCII);}
        finally{Arrays.fill(raw,(byte)0);}
    }
    static ProjectKey.State state(SharedPreferences prefs){
        return ProjectKey.state(prefs.contains(BLOB),prefs.getBoolean("live",false));
    }
    static synchronized boolean save(Context ctx,byte[] raw) throws Exception {
        try{
            byte[] wrapped=ProjectKey.wrap(publicKeyForWrapping(),raw);
            return install(ctx,Base64.encodeToString(wrapped,Base64.NO_WRAP));
        }finally{Arrays.fill(raw,(byte)0);}
    }
    static synchronized boolean install(Context ctx,String blob) throws Exception {
        // Verify that this device can decrypt the new value before replacing a stored key.
        Arrays.fill(open(blob),(byte)0);
        return ctx.getSharedPreferences("voice",0).edit().putString(BLOB,blob)
            .putBoolean("live",true).remove("token").commit();
    }
    static synchronized void forget(SharedPreferences prefs){
        prefs.edit().remove(BLOB).remove("token").putBoolean("live",false).apply();
        try{store().deleteEntry(ALIAS);}catch(Exception ignored){}
    }
}
