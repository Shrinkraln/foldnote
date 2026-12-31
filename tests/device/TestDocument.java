package io.qyh.wxbook;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.Binder;
import android.os.ParcelFileDescriptor;
import java.io.File;
import java.io.FileNotFoundException;

/** A single temporary test document in the check APK. No filesystem paths from callers. */
public final class TestDocument extends ContentProvider {
    static final Uri URI=Uri.parse("content://io.qyh.wxbook.checks.document/fixture.fnb");
    public boolean onCreate(){return true;}
    @Override public ParcelFileDescriptor openFile(Uri uri,String mode)throws FileNotFoundException{
        int uid=Binder.getCallingUid();
        PackageManager pm=getContext().getPackageManager();
        if(!URI.equals(uri)||!"io.qyh.wxbook".equals(getCallingPackage())||
            pm.checkSignatures(uid,android.os.Process.myUid())!=PackageManager.SIGNATURE_MATCH)
            throw new SecurityException();
        if(!mode.equals("r")&&!mode.equals("wt"))throw new FileNotFoundException();
        File file=new File(getContext().getCacheDir(),"fixture.fnb");
        return ParcelFileDescriptor.open(file,ParcelFileDescriptor.parseMode(mode));
    }
    public String getType(Uri uri){return "application/octet-stream";}
    public Cursor query(Uri u,String[] p,String s,String[] a,String o){throw new UnsupportedOperationException();}
    public Uri insert(Uri u,ContentValues v){throw new UnsupportedOperationException();}
    public int update(Uri u,ContentValues v,String s,String[] a){throw new UnsupportedOperationException();}
    public int delete(Uri u,String s,String[] a){throw new UnsupportedOperationException();}
}
