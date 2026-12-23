package io.github.materacl.luma;

import android.content.*;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import java.io.*;

/** Read-only, non-exported, and granted only to the Android package installer. */
public final class UpdateFile extends ContentProvider {
    static final String MIME="application/vnd.android.package-archive";
    static File apk(Context app){return new File(app.getCacheDir(),"luma-update.apk");}
    static Uri uri(Context app){return Uri.parse("content://"+app.getPackageName()+".updates/luma.apk");}
    private File require(Uri request){
        if(!uri(getContext()).equals(request))throw new SecurityException();
        return apk(getContext());
    }
    @Override public boolean onCreate(){return true;}
    @Override public String getType(Uri uri){require(uri);return MIME;}
    @Override public ParcelFileDescriptor openFile(Uri uri,String mode)throws FileNotFoundException{
        if(!"r".equals(mode))throw new FileNotFoundException();
        return ParcelFileDescriptor.open(require(uri),ParcelFileDescriptor.MODE_READ_ONLY);
    }
    @Override public Cursor query(Uri uri,String[] projection,String sel,String[] args,String order){
        File file=require(uri);
        String[] cols=projection!=null?projection:new String[]{OpenableColumns.DISPLAY_NAME,OpenableColumns.SIZE};
        MatrixCursor out=new MatrixCursor(cols);
        MatrixCursor.RowBuilder row=out.newRow();
        for(String col:cols){
            if(OpenableColumns.DISPLAY_NAME.equals(col))row.add(file.getName());
            else if(OpenableColumns.SIZE.equals(col))row.add(file.length());
            else row.add(null);
        }
        return out;
    }
    @Override public int delete(Uri uri,String selection,String[] args){throw new UnsupportedOperationException();}
    @Override public int update(Uri uri,ContentValues values,String selection,String[] args){throw new UnsupportedOperationException();}
    @Override public Uri insert(Uri uri,ContentValues values){throw new UnsupportedOperationException();}
}
