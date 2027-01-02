package android.database;

public interface Cursor extends AutoCloseable {
    int getColumnCount();
    boolean moveToFirst();
    int getInt(int i);
    String getString(int i);
    int getColumnIndex(String name);
    android.os.Bundle getExtras();
    void close();
}
