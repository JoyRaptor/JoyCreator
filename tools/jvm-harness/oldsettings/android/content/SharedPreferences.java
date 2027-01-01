package android.content;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/** A store that really keeps, for OldSettingsTest. */
public class SharedPreferences {
    public final Map<String, Object> all = new HashMap<>();

    public Map<String, ?> getAll() { return new HashMap<>(all); }
    public Editor edit() { return new Editor(); }

    public class Editor {
        private final Map<String, Object> next = new HashMap<>(all);

        public Editor putString(String k, String v) { next.put(k, v); return this; }
        public Editor putBoolean(String k, boolean v) { next.put(k, v); return this; }
        public Editor putInt(String k, int v) { next.put(k, v); return this; }
        public Editor putLong(String k, long v) { next.put(k, v); return this; }
        public Editor putFloat(String k, float v) { next.put(k, v); return this; }
        public Editor putStringSet(String k, Set<String> v) { next.put(k, v); return this; }
        public Editor remove(String k) { next.remove(k); return this; }
        public boolean commit() { all.clear(); all.putAll(next); return true; }
        public void apply() { commit(); }
    }
}
