package android.util;

import java.util.ArrayList;
import java.util.TreeMap;

/** For SoundCutsTest: android.jar's own throws "Stub!" on the PC. */
public class SparseLongArray {
    private final TreeMap<Integer, Long> m = new TreeMap<>();

    public long get(int k) { return get(k, 0); }
    public long get(int k, long or) { return m.containsKey(k) ? m.get(k) : or; }
    public void put(int k, long v) { m.put(k, v); }
    public int size() { return m.size(); }
    public int keyAt(int i) { return new ArrayList<>(m.keySet()).get(i); }
    public long valueAt(int i) { return new ArrayList<>(m.values()).get(i); }
}
