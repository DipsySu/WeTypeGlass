package android.content;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Model the immediate in-memory commit and count writes. No disk I/O. */
public class SharedPreferences {
    public interface OnSharedPreferenceChangeListener {
        void onSharedPreferenceChanged(SharedPreferences prefs, String key);
    }

    public final Map<String,Object> memory = new HashMap<>();
    private final List<OnSharedPreferenceChangeListener> listeners = new ArrayList<>();
    public int applies;

    public boolean contains(String k) { return memory.containsKey(k); }
    public int getInt(String k, int d) { return (Integer)memory.getOrDefault(k,d); }
    public String getString(String k, String d) { return (String)memory.getOrDefault(k,d); }
    public boolean getBoolean(String k, boolean d) { return (Boolean)memory.getOrDefault(k,d); }
    public long getLong(String k, long d) { return (Long)memory.getOrDefault(k,d); }
    public void registerOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener l) {
        if (l != null && !listeners.contains(l)) listeners.add(l);
    }
    public void unregisterOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener l) {
        listeners.remove(l);
    }
    public Editor edit() { return new Editor(); }

    public class Editor {
        private final Map<String,Object> changes = new HashMap<>();
        public Editor putInt(String k, int i) { changes.put(k,i); return this; }
        public Editor putString(String k, String s) { changes.put(k,s); return this; }
        public Editor remove(String k) { changes.put(k,null); return this; }
        public Editor putLong(String k, long i) { changes.put(k,i); return this; }
        public Editor putBoolean(String k, boolean b) { changes.put(k,b); return this; }
        public boolean commit() { apply(); return true; }
        public void apply() {
            applies++;
            changes.forEach((k,v) -> {
                if (v == null) memory.remove(k);
                else memory.put(k,v);
            });
            for (OnSharedPreferenceChangeListener l : new ArrayList<>(listeners)) {
                for (String k : changes.keySet()) l.onSharedPreferenceChanged(SharedPreferences.this, k);
            }
        }
    }
}
