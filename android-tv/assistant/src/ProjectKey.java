package io.github.materacl.luma;

import java.security.GeneralSecurityException;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.spec.MGF1ParameterSpec;
import java.util.Arrays;
import java.nio.CharBuffer;
import java.util.regex.Pattern;
import javax.crypto.Cipher;
import javax.crypto.spec.OAEPParameterSpec;
import javax.crypto.spec.PSource;

/** Project key format and envelope shared with the optional computer setup. */
final class ProjectKey {
    enum State { MISSING, NEEDS_CONSENT, READY }

    static State state(boolean stored,boolean enabled){
        // A previous release allowed people to turn off cloud use while keeping a key.
        if(!stored)return State.MISSING;
        return enabled?State.READY:State.NEEDS_CONSENT;
    }

    private static final Pattern INPUT=Pattern.compile("sk-proj-[a-zA-Z0-9_-]{32,182}");
    private static final OAEPParameterSpec OAEP=new OAEPParameterSpec(
        "SHA-256","MGF1",MGF1ParameterSpec.SHA1,PSource.PSpecified.DEFAULT);

    static byte[] parse(CharSequence input){
        int start=0,end=input.length();
        while(start<end&&Character.isWhitespace(input.charAt(start)))start++;
        while(end>start&&Character.isWhitespace(input.charAt(end-1)))end--;
        if(!INPUT.matcher(input).region(start,end).matches())return null;
        byte[] bytes=new byte[end-start];
        for(int i=0;i<bytes.length;i++)bytes[i]=(byte)input.charAt(i+start);
        return bytes;
    }

    static byte[] wrap(PublicKey key,byte[] raw) throws GeneralSecurityException {
        Cipher cipher=Cipher.getInstance("RSA/ECB/OAEPWithSHA-256AndMGF1Padding");
        cipher.init(Cipher.ENCRYPT_MODE,key,OAEP);
        return cipher.doFinal(raw);
    }

    static byte[] unwrap(PrivateKey key,byte[] wrapped) throws GeneralSecurityException {
        Cipher cipher=Cipher.getInstance("RSA/ECB/OAEPWithSHA-256AndMGF1Padding");
        cipher.init(Cipher.DECRYPT_MODE,key,OAEP);
        byte[] raw=cipher.doFinal(wrapped);
        char[] chars=new char[raw.length];
        for(int i=0;i<raw.length;i++)chars[i]=(char)raw[i];
        try {
            if(INPUT.matcher(CharBuffer.wrap(chars)).matches())return raw;
            Arrays.fill(raw,(byte)0);
            throw new GeneralSecurityException();
        }finally{Arrays.fill(chars,'\0');}
    }
}
