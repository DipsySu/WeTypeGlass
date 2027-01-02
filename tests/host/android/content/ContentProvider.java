package android.content;

import android.net.Uri;
import android.database.Cursor;

public abstract class ContentProvider {
    public Context context;
    public Context getContext() { return context; }
    public String getCallingPackage() { return "com.tencent.wetype"; }
    public abstract boolean onCreate();
    public abstract Cursor query(Uri uri, String[] projection, String selection, String[] args, String order);
    public abstract String getType(Uri uri);
    public abstract Uri insert(Uri uri, ContentValues values);
    public abstract int update(Uri uri, ContentValues values, String selection, String[] args);
    public abstract int delete(Uri uri, String selection, String[] args);
}
