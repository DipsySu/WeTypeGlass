package android.database;

import android.os.Bundle;

public class MatrixCursor implements Cursor {
    private final String[] names;
    private Object[] row;
    private Bundle extras;

    public MatrixCursor(String[] names, int capacity) { this.names = names; }
    public void addRow(Object[] values) {
        if (names.length != values.length) throw new AssertionError("wrong column count");
        row = values;
    }
    public void setExtras(Bundle data) { extras = data; }
    public int getColumnCount() { return names.length; }
    public boolean moveToFirst() { return row != null; }
    public int getInt(int i) { return (Integer)row[i]; }
    public String getString(int i) { return (String)row[i]; }
    public int getColumnIndex(String name) { return java.util.Arrays.asList(names).indexOf(name); }
    public Bundle getExtras() { return extras; }
    public void close() {}
}
