package io.github.materacl.luma;

import java.net.URI;
import java.util.Set;

/** Only stable, numerically newer releases from this repository can be offered. */
final class Release {
    static final String REPO="Materacl/luma-tv-assistant";
    static final String LATEST="https://api.github.com/repos/"+REPO+"/releases/latest";
    static final long MAX=256L*1024*1024;
    final String version,digest;
    final long bytes;
    Release(String tag,String sha,long size){
        if(!tag.startsWith("v")||!valid(tag.substring(1))||!sha.matches("sha256:[0-9a-f]{64}")||
                size<1024||size>MAX)throw new IllegalArgumentException();
        version=tag.substring(1);digest=sha.substring(7);bytes=size;
    }
    static boolean valid(String s){return s!=null&&s.matches("(?:0|[1-9][0-9]{0,5})(?:\\.(?:0|[1-9][0-9]{0,5})){1,2}");}
    static boolean newer(String version,String installed){
        if(!valid(version)||!valid(installed))return false;
        String[] left=version.split("\\."),right=installed.split("\\.");
        for(int i=0;i<3;i++){
            int a=i<left.length?Integer.parseInt(left[i]):0;
            int b=i<right.length?Integer.parseInt(right[i]):0;
            if(a!=b)return a>b;
        }
        return false;
    }
    static String file(String version){return "Luma-"+version+"-arm64-v8a.apk";}
    String url(){return "https://github.com/"+REPO+"/releases/download/v"+version+"/"+file(version);}
    static boolean asset(URI uri){
        return "https".equals(uri.getScheme())&&uri.getUserInfo()==null&&uri.getPort()==-1&&uri.getHost()!=null&&
            Set.of("release-assets.githubusercontent.com","objects.githubusercontent.com").contains(uri.getHost());
    }
    static boolean compatible(String app,String candidate,long installed,long next,boolean signedByApp){
        return signedByApp&&app.equals(candidate)&&next>installed;
    }
}
