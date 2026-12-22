package io.github.materacl.luma;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** BasicTokenizer + greedy WordPiece for case-sensitive RuBERT-tiny2 short sentences. */
final class WordPiece {
    private static final Pattern PIECES=Pattern.compile("[!-/:-@\\[-\u0060{-~\\p{P}]|[^!-/:-@\\[-\u0060{-~\\p{P}\\p{Z}\\s\\p{C}]+");
    private final Map<String,Integer> ids=new HashMap<>(115000);
    WordPiece(InputStream stream)throws IOException{
        try(BufferedReader reader=new BufferedReader(new InputStreamReader(stream,StandardCharsets.UTF_8))){
            String line;int i=0;
            while((line=reader.readLine())!=null)ids.put(line,i++);
            if(i!=83828||ids.getOrDefault("[CLS]",-1)!=2||ids.getOrDefault("[SEP]",-1)!=3)throw new IOException("Unexpected vocabulary");
        }
    }
    long[] encode(String text){
        long[] out=new long[64];int n=0;
        out[n++]=2;
        Matcher words=PIECES.matcher(text);
        while(n<out.length-1&&words.find()){
            String word=words.group();
            if(word.length()>100){out[n++]=1;continue;}
            int start=n;
            for(int i=0;i<word.length()&&n<out.length-1;){
                Integer id=null;
                int j=word.length();
                for(;j>i;j--){
                    id=ids.get((i==0?"":"##")+word.substring(i,j));
                    if(id!=null)break;
                }
                if(id==null){n=start;out[n++]=1;break;}
                out[n++]=id;i=j;
            }
        }
        out[n++]=3;
        return Arrays.copyOf(out,n);
    }
}
