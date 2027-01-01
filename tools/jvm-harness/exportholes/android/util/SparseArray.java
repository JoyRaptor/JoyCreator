package android.util;

/** Stand-in, as MediaCodec beside it: Media3's mixers keep their tables and their sources in one. */
public class SparseArray<E> {
    private final java.util.TreeMap<Integer, E> m = new java.util.TreeMap<>();
    public E get(int key) { return m.get(key); }
    public E get(int key, E none) { return m.getOrDefault(key, none); }
    public void put(int key, E value) { m.put(key, value); }
    public void append(int key, E value) { m.put(key, value); }
    public void delete(int key) { m.remove(key); }
    public void remove(int key) { m.remove(key); }
    public boolean contains(int key) { return m.containsKey(key); }
    public int indexOfKey(int key) { return m.containsKey(key) ? m.headMap(key).size() : ~m.headMap(key).size(); }
    public int keyAt(int i) { return new java.util.ArrayList<>(m.keySet()).get(i); }
    public E valueAt(int i) { return new java.util.ArrayList<>(m.values()).get(i); }
    public int size() { return m.size(); }
    public void clear() { m.clear(); }
}