package io.github.wetypeglass;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Short-lived, read-only theme files for Android's standard share sheet.
 *
 * <p>The manifest owns access control. It must declare this provider as not
 * exported and grant URI permissions. The on-disk filename is deliberately
 * unrelated to the display name supplied by the user.</p>
 */
public final class ThemeShareProvider extends ContentProvider {
    static final String THEME = "application/vnd.wetypeglass.wtg";
    private static final String ROOT = "theme-share";
    private static final String PATH = "files";
    static final long MAX_AGE_MILLIS = 20L * 60L * 1000L;
    private static final int MAX_BYTES = 10 * 1024 * 1024;
    private static final Pattern ID = Pattern.compile("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\\.(wtg|png)");

    /** Stages one immutable file and returns a URI suitable for ACTION_SEND. */
    static synchronized Uri stage(Context context, String fileName, byte[] data) throws IOException {
        if (context == null || data == null || data.length == 0 || data.length > MAX_BYTES)
            throw new IOException("Invalid shared theme file");
        String display = displayName(fileName);
        File directory = directory(context);
        clean(directory, System.currentTimeMillis());
        String extension = display.substring(display.lastIndexOf('.')).toLowerCase(Locale.ROOT);
        if (extension.equals(".wtg") && data.length > 4096) throw new IOException("Theme too large");
        String id = UUID.randomUUID().toString() + extension;
        File target = new File(directory, id);
        File temporary = File.createTempFile("write-", ".tmp", directory);
        try {
            try (FileOutputStream stream = new FileOutputStream(temporary)) {
                stream.write(data);
                stream.getFD().sync();
            }
            if (!temporary.renameTo(target)) throw new IOException("Could not stage shared theme file");
        } finally {
            if (temporary.exists()) temporary.delete();
        }
        return new Uri.Builder().scheme("content")
                .authority(context.getPackageName() + ".share")
                .appendPath(PATH).appendPath(id).appendQueryParameter("name", display).build();
    }

    @Override public boolean onCreate() { return true; }

    @Override public String getType(Uri uri) {
        File file = checked(uri);
        return file.getName().endsWith(".png") ? "image/png" : THEME;
    }

    @Override public Cursor query(Uri uri, String[] projection, String selection, String[] selectionArgs,
                                  String sortOrder) {
        File file = checked(uri);
        String[] columns = projection == null ? new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE} : projection;
        MatrixCursor cursor = new MatrixCursor(columns, 1);
        MatrixCursor.RowBuilder row = cursor.newRow();
        for (String column : columns) {
            if (OpenableColumns.DISPLAY_NAME.equals(column)) row.add(displayFor(uri, file));
            else if (OpenableColumns.SIZE.equals(column)) row.add(file.length());
            else row.add(null);
        }
        return cursor;
    }

    @Override public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        if (!"r".equals(mode)) throw new FileNotFoundException("Shared themes are read-only");
        return ParcelFileDescriptor.open(checked(uri), ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override public Uri insert(Uri uri, ContentValues values) { throw new UnsupportedOperationException(); }
    @Override public int update(Uri uri, ContentValues values, String selection, String[] selectionArgs) {
        throw new UnsupportedOperationException();
    }
    @Override public int delete(Uri uri, String selection, String[] selectionArgs) { throw new UnsupportedOperationException(); }

    private File checked(Uri uri) {
        Context context = getContext();
        if (context == null || uri == null || !"content".equals(uri.getScheme())
                || !(context.getPackageName() + ".share").equals(uri.getAuthority()))
            throw new SecurityException("Unknown shared theme URI");
        List<String> segments = uri.getPathSegments();
        if (segments.size() != 2 || !PATH.equals(segments.get(0)) || !ID.matcher(segments.get(1)).matches())
            throw new SecurityException("Malformed shared theme URI");
        File file;
        try {
            file = new File(directory(context), segments.get(1)).getCanonicalFile();
            File root = directory(context).getCanonicalFile();
            if (!file.getParentFile().equals(root) || !file.isFile() || expired(file, System.currentTimeMillis()))
                throw new FileNotFoundException("Shared theme is unavailable");
        } catch (IOException exception) {
            throw new SecurityException("Shared theme is unavailable", exception);
        }
        return file;
    }

    private static File directory(Context context) throws IOException {
        File root = new File(context.getCacheDir(), ROOT);
        if ((!root.exists() && !root.mkdirs()) || !root.isDirectory())
            throw new IOException("Could not create shared theme cache");
        return root;
    }

    private static void clean(File directory, long now) {
        File[] files = directory.listFiles();
        if (files == null) return;
        for (File file : files) if (expired(file, now) || !ID.matcher(file.getName()).matches()) file.delete();
    }

    private static boolean expired(File file, long now) {
        return now - file.lastModified() > MAX_AGE_MILLIS || file.length() > MAX_BYTES;
    }

    private static String displayFor(Uri uri, File file) {
        String supplied = uri.getQueryParameter("name");
        try { return displayName(supplied); }
        catch (IOException ignored) { return "雾光主题" + extension(file); }
    }

    private static String displayName(String value) throws IOException {
        if (value == null || value.isEmpty() || value.length() > 96 || value.indexOf('/') >= 0
                || value.indexOf('\\') >= 0 || value.indexOf('\u0000') >= 0)
            throw new IOException("Invalid shared theme filename");
        for (int offset = 0; offset < value.length();) {
            int point = value.codePointAt(offset);
            if (Character.isISOControl(point) || point == 0x202a || point == 0x202b || point == 0x202d
                    || point == 0x202e || point == 0x2066 || point == 0x2067 || point == 0x2068 || point == 0x2069)
                throw new IOException("Invalid shared theme filename");
            offset += Character.charCount(point);
        }
        String lower = value.toLowerCase(Locale.ROOT);
        if (!lower.endsWith(".wtg") && !lower.endsWith(".png")) throw new IOException("Unsupported shared file type");
        return value;
    }

    private static String extension(File file) { return file.getName().endsWith(".png") ? ".png" : ".wtg"; }
}
