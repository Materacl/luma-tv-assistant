package io.github.materacl.luma;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.security.spec.MGF1ParameterSpec;
import java.util.Arrays;
import javax.crypto.Cipher;
import javax.crypto.spec.OAEPParameterSpec;
import javax.crypto.spec.PSource;

/** Provisioning sends only the public key and OAEP ciphertext across ADB. */
final class DeviceKey {
    private static final String STORE="AndroidKeyStore", ALIAS="luma.voice.v1", BLOB="wrappedKey";
    private static KeyStore store() throws Exception {
        KeyStore keys=KeyStore.getInstance(STORE);
        keys.load(null);
        return keys;
    }
    static synchronized String publicKey() throws Exception {
        KeyStore keys=store();
        if(!keys.containsAlias(ALIAS)){
            KeyPairGenerator gen=KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_RSA,STORE);
            gen.initialize(new KeyGenParameterSpec.Builder(ALIAS,KeyProperties.PURPOSE_DECRYPT)
                .setKeySize(2048).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_RSA_OAEP)
                .setDigests(KeyProperties.DIGEST_SHA256,KeyProperties.DIGEST_SHA1).build());
            gen.generateKeyPair();
        }
        return Base64.encodeToString(keys.getCertificate(ALIAS).getPublicKey().getEncoded(),Base64.NO_WRAP);
    }
    private static String open(String blob) throws Exception {
        Cipher cipher=Cipher.getInstance("RSA/ECB/OAEPWithSHA-256AndMGF1Padding");
        cipher.init(Cipher.DECRYPT_MODE,store().getKey(ALIAS,null),
            new OAEPParameterSpec("SHA-256","MGF1",MGF1ParameterSpec.SHA1,PSource.PSpecified.DEFAULT));
        byte[] raw=cipher.doFinal(Base64.decode(blob,Base64.NO_WRAP));
        try {
            String key=new String(raw,StandardCharsets.US_ASCII);
            if(!key.matches("sk-proj-[a-zA-Z0-9_-]{32,182}"))throw new GeneralSecurityException();
            return key;
        }finally{Arrays.fill(raw,(byte)0);}
    }
    static String read(Context ctx) throws Exception {
        return open(ctx.getSharedPreferences("voice",0).getString(BLOB,""));
    }
    static boolean present(SharedPreferences prefs){return prefs.contains(BLOB);}
    static boolean install(Context ctx,String blob) throws Exception {
        open(blob);
        return ctx.getSharedPreferences("voice",0).edit().putString(BLOB,blob)
            .putBoolean("live",true).remove("token").commit();
    }
    static void forget(SharedPreferences prefs){
        prefs.edit().remove(BLOB).remove("token").putBoolean("live",false).apply();
        try{store().deleteEntry(ALIAS);}catch(Exception ignored){}
    }
}
