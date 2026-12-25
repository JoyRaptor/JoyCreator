package android.util;

/** Android's list by number, for Media3's own mixer off the device (MixSoundTest runs it beside ours). */
public class SparseArray<E> {
    private final java.util.TreeMap<Integer, E> map = new java.util.TreeMap<>();
    public void append(int key, E value) { map.put(key, value); }
    public void put(int key, E value) { map.put(key, value); }
    public E get(int key) { return map.get(key); }
    public void delete(int key) { map.remove(key); }
    public void remove(int key) { map.remove(key); }
    public int size() { return map.size(); }
    public E valueAt(int i) { return new java.util.ArrayList<>(map.values()).get(i); }
    public int keyAt(int i) { return new java.util.ArrayList<>(map.keySet()).get(i); }
    public int indexOfKey(int key) { return new java.util.ArrayList<>(map.keySet()).indexOf(key); }
    public void clear() { map.clear(); }
}
