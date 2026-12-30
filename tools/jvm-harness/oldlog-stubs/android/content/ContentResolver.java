package android.content;
import android.database.Cursor;
import android.net.Uri;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;
/** The phone's list of downloads, as far as the debug log asks it: a file belongs to the app that made it. */
public class ContentResolver {
    public static final String SCHEME_FILE = "file";
    public static class Row {
        public final long id;
        public final String name, owner;
        public byte[] holds;
        public Row(long id, String name, String owner, String holds) {
            this.id = id;
            this.name = name;
            this.owner = owner;
            this.holds = holds.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        }
        public String text() { return new String(holds, java.nio.charset.StandardCharsets.UTF_8); }
    }
    public final List<Row> rows = new ArrayList<>();
    public boolean full;
    /** The app is killed after this many bytes. */
    public int dieAfter = -1;
    public int rewritten, asked;
    public Row row(Uri u) throws IOException {
        for (Row r : rows) if (u.getPath().equals("/downloads/" + r.id)) return r;
        throw new IOException("gone");
    }
    public Cursor query(Uri all, String[] what, String where, String[] with, String order) {
        List<Long> ids = new ArrayList<>();
        List<String[]> words = new ArrayList<>();       // name and folder
        for (Row r : rows) if (r.name.matches(with[0].replace(".", "\\.").replace("%", ".*").replace("_", ".")) && (with.length < 2 || with[1].equals(r.owner))) {
            ids.add(0, r.id);
            words.add(0, new String[]{r.name, "Download/Joy Creator/"});
        }
        return new Cursor(ids, words);
    }
    public Uri insert(Uri all, ContentValues v) {
        Row r = new Row(rows.isEmpty() ? 1 : rows.get(rows.size() - 1).id + 1, v.of.get("_display_name"), "app.test", "");
        rows.add(r);
        return ContentUris.withAppendedId(all, r.id);
    }
    public InputStream openInputStream(Uri u) throws IOException { return new ByteArrayInputStream(row(u).holds); }
    public OutputStream openOutputStream(Uri u, String mode) throws IOException {
        Row r = row(u);
        asked++;
        if (full) throw new IOException("no space left on device");
        ByteArrayOutputStream out = new ByteArrayOutputStream() {
            @Override public void close() { r.holds = toByteArray(); }

            @Override public void write(byte[] b) throws IOException {
                if (dieAfter < 0) super.write(b);
                else {
                    super.write(b, 0, Math.min(dieAfter, b.length));
                    throw new IOException("killed");
                }
            }
        };
        if (mode.equals("wa")) out.write(r.holds, 0, r.holds.length);
        else rewritten++;
        return out;
    }
    public int delete(Uri u, String where, String[] with) { return rows.removeIf(r -> u.getPath().equals("/downloads/" + r.id)) ? 1 : 0; }
}
