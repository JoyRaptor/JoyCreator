package android.database;
public class Cursor implements AutoCloseable {
    private final java.util.List<Long> ids;
    private int at = -1;
    public Cursor(java.util.List<Long> ids) { this.ids = ids; }
    public boolean moveToFirst() { at = 0; return !ids.isEmpty(); }
    public boolean moveToNext() { return ++at < ids.size(); }
    public long getLong(int column) { return ids.get(at); }
    @Override public void close() { }
}
