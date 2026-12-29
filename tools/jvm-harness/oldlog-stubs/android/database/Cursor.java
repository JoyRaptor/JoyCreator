package android.database;
public class Cursor implements AutoCloseable {
    private final java.util.List<Long> ids;
    private final java.util.List<String[]> words;
    private int at = -1;
    public Cursor(java.util.List<Long> ids, java.util.List<String[]> words) {
        this.ids = ids;
        this.words = words;
    }
    public boolean moveToFirst() { at = 0; return !ids.isEmpty(); }
    public boolean moveToNext() { return ++at < ids.size(); }
    public long getLong(int column) { return ids.get(at); }
    public String getString(int column) { return words.get(at)[column - 1]; }
    @Override public void close() { }
}
