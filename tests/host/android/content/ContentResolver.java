package android.content;

import android.database.ContentObserver;
import android.database.Cursor;
import android.net.Uri;
import java.util.ArrayList;
import java.util.List;

/** A synchronous, permission-checked bridge between two separate contexts. */
public class ContentResolver {
    public int takes, flags;
    public boolean fail;
    public String target;
    public Uri uri;
    public ContentProvider provider;
    private final List<UriPermission> outgoing = new ArrayList<>();

    public List<UriPermission> getOutgoingPersistedUriPermissions() { return outgoing; }
    public void takePersistableUriPermission(Uri u, int mode) {
        takes++;
        if (mode != Intent.FLAG_GRANT_READ_URI_PERMISSION
                || (flags & Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION) == 0
                || !u.equals(uri)) throw new SecurityException();
        outgoing.add(new UriPermission(u,true));
    }

    public void registerContentObserver(Uri uri, boolean descendants, ContentObserver observer) {}
    public void unregisterContentObserver(ContentObserver observer) {}
    public void notifyChange(Uri uri, ContentObserver observer, int flags) {}

    public Cursor query(Uri u, String[] projection, String selection, String[] args, String order) {
        if (fail || (flags & Intent.FLAG_GRANT_READ_URI_PERMISSION) == 0 || !u.equals(uri))
            throw new SecurityException();
        return provider.query(u,projection,selection,args,order);
    }
}
