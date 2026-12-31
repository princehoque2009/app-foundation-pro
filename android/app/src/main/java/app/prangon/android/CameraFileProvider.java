package app.prangon.android;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import java.io.File;
import java.io.FileNotFoundException;

/** Only grants explicitly shared capture files in the app's private cache. */
public final class CameraFileProvider extends ContentProvider {
    private static final String AUTHORITY = "app.prangon.android.camera";
    @Override public boolean onCreate() { return true; }

    private File resolve(Uri uri) throws FileNotFoundException {
        String name=uri.getLastPathSegment();
        if (!AUTHORITY.equals(uri.getAuthority()) || uri.getPathSegments().size()!=1 ||
            name==null || !name.matches("capture_[a-f0-9-]+\\.(jpg|mp4)")) throw new FileNotFoundException("Invalid capture file");
        File dir=new File(getContext().getCacheDir(),"captures");
        File file=new File(dir,name);
        try { if (!file.getCanonicalPath().startsWith(dir.getCanonicalPath()+File.separator)) throw new FileNotFoundException(); }
        catch(java.io.IOException ex){throw new FileNotFoundException();}
        return file;
    }

    @Override public ParcelFileDescriptor openFile(Uri uri,String mode) throws FileNotFoundException {
        File f=resolve(uri);
        int flags;
        if ("r".equals(mode)) flags=ParcelFileDescriptor.MODE_READ_ONLY;
        else if ("w".equals(mode)||"wt".equals(mode)||"rwt".equals(mode))
            flags=ParcelFileDescriptor.MODE_READ_WRITE|ParcelFileDescriptor.MODE_CREATE|ParcelFileDescriptor.MODE_TRUNCATE;
        else if ("rw".equals(mode))flags=ParcelFileDescriptor.MODE_READ_WRITE|ParcelFileDescriptor.MODE_CREATE;
        else throw new FileNotFoundException("Unsupported mode");
        return ParcelFileDescriptor.open(f,flags);
    }
    @Override public String getType(Uri uri) { try{return resolve(uri).getName().endsWith(".mp4")?"video/mp4":"image/jpeg";}catch(Exception ex){return null;} }
    @Override public Cursor query(Uri uri,String[] projection,String selection,String[] selectionArgs,String sortOrder) {
        try{
            File f=resolve(uri);
            String[] cols=projection==null?new String[]{OpenableColumns.DISPLAY_NAME,OpenableColumns.SIZE}:projection;
            MatrixCursor c=new MatrixCursor(cols);
            Object[] row=new Object[cols.length];
            for(int i=0;i<cols.length;i++){
                if(OpenableColumns.DISPLAY_NAME.equals(cols[i]))row[i]=f.getName();
                else if(OpenableColumns.SIZE.equals(cols[i]))row[i]=f.length();
            }
            c.addRow(row);return c;
        }catch(Exception ex){return null;}
    }
    @Override public Uri insert(Uri u,ContentValues v){throw new UnsupportedOperationException();}
    @Override public int update(Uri u,ContentValues v,String s,String[] a){throw new UnsupportedOperationException();}
    @Override public int delete(Uri u,String s,String[] a){throw new UnsupportedOperationException();}
}
