package android.util;

/** Stand-in, as MediaCodec beside it: Media3's channel mixer keeps its tables in one. */
public class SparseArray<E> {
    private final java.util.TreeMap<Integer, E> m = new java.util.TreeMap<>();
    public E get(int key) { return m.get(key); }
    public E get(int key, E none) { return m.getOrDefault(key, none); }
    public void put(int key, E value) { m.put(key, value); }
    public int size() { return m.size(); }
    public void clear() { m.clear(); }
}