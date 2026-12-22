package io.github.materacl.luma;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.util.Arrays;

final class ProjectKeyTest {
    public static void main(String[] args) throws Exception {
        assert ProjectKey.state(false,false)==ProjectKey.State.MISSING;
        assert ProjectKey.state(false,true)==ProjectKey.State.MISSING;
        assert ProjectKey.state(true,false)==ProjectKey.State.NEEDS_CONSENT;
        assert ProjectKey.state(true,true)==ProjectKey.State.READY;

        String prefix="sk-proj-";
        String shortest=prefix+"a".repeat(32);
        String longest=prefix+"Z_-09eA".repeat(26);
        assert longest.length()==190;
        assert ProjectKey.parse(shortest)!=null;
        assert ProjectKey.parse("")==null;
        assert ProjectKey.parse("  ")==null;
        assert ProjectKey.parse(shortest.substring(1))==null;
        assert ProjectKey.parse(shortest.substring(0,shortest.length()-1))==null;
        assert ProjectKey.parse(shortest+"!")==null;
        assert ProjectKey.parse(shortest+" é")==null;
        assert ProjectKey.parse(longest+"x")==null;
        byte[] raw=ProjectKey.parse(new StringBuilder("  "+longest+"\n"));
        assert Arrays.equals(raw,longest.getBytes(StandardCharsets.US_ASCII));

        KeyPairGenerator gen=KeyPairGenerator.getInstance("RSA");
        gen.initialize(2048);
        KeyPair keys=gen.generateKeyPair();
        byte[] sealed=ProjectKey.wrap(keys.getPublic(),raw);
        assert Arrays.equals(raw,ProjectKey.unwrap(keys.getPrivate(),sealed));
        byte[] invalid=ProjectKey.wrap(keys.getPublic(),new byte[44]);
        try{
            ProjectKey.unwrap(keys.getPrivate(),invalid);
            throw new AssertionError("Invalid project key accepted");
        }catch(GeneralSecurityException expected){}
        System.out.println("Project key input, storage format and cloud consent OK");
    }
}
