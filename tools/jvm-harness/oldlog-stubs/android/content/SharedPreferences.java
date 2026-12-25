package android.content;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
public class SharedPreferences {
    private final Map<String, Set<String>> all = new HashMap<>();
    public Set<String> getStringSet(String name, Set<String> none) { return all.getOrDefault(name, none); }
    private final Map<String, Integer> numbers = new HashMap<>();
    public int getInt(String name, int none) { return numbers.getOrDefault(name, none); }
    public Editor edit() { return new Editor(); }
    public class Editor {
        public Editor putStringSet(String name, Set<String> s) { all.put(name, s); return this; }
        public Editor putInt(String name, int n) { numbers.put(name, n); return this; }
        public Editor remove(String name) { numbers.remove(name); return this; }
        public boolean commit() { return true; }
    }
}
