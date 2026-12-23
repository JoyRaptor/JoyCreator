package android.util;

import java.util.ArrayList;
import java.util.TreeMap;

/** For SoundCutsTest: android.jar's own throws "Stub!" on the PC. */
public class SparseArray<E> implements Cloneable {
    private final TreeMap<Integer, E> m = new TreeMap<>();

    public SparseArray() { }
    public SparseArray(int capacity) { }
    public E get(int k) { return m.get(k); }
    public E get(int k, E or) { return m.containsKey(k) ? m.get(k) : or; }
    public void put(int k, E v) { m.put(k, v); }
    public void append(int k, E v) { m.put(k, v); }
    public void remove(int k) { m.remove(k); }
    public void delete(int k) { m.remove(k); }
    public int size() { return m.size(); }
    public int keyAt(int i) { return new ArrayList<>(m.keySet()).get(i); }
    public E valueAt(int i) { return new ArrayList<>(m.values()).get(i); }
    public int indexOfKey(int k) { return new ArrayList<>(m.keySet()).indexOf(k); }
    public void removeAt(int i) { m.remove(keyAt(i)); }
    public boolean contains(int k) { return m.containsKey(k); }
    public void clear() { m.clear(); }
}
