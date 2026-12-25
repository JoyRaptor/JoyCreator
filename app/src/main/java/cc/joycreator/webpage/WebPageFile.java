package cc.joycreator.webpage;

import java.io.ByteArrayOutputStream;
import java.io.Closeable;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.zip.CRC32;

/**
 * A saved web page: one file in the project ({@code .joypage}) that needs no network. The page's picture in strips from top
 * to bottom, then its words and their places, its title and its link.
 *
 * <p>It may come from a stranger (a project someone shared), so it is read as one: every size and count is judged against
 * what may be and what is really there before room is made for it, each part carries a checksum, and anything else is
 * {@link Unreadable}. The link may hold a secret: it is never logged or put in a message.</p>
 *
 * <pre>  "JOYPAGE" version | strip ... strip | head | head length, head checksum, "JOYPAGE" version </pre>
 */
public final class WebPageFile {

    public static final String ENDING = ".joypage";
    /** The picture's width, and one strip's height, in px. */
    public static final int WIDTH = 1080, STRIP = 1024;
    /** The tallest page kept: the rest is cut off, and {@link #cut} says so. */
    public static final int MOST_STRIPS = 44;
    static final int MOST_STRIP_BYTES = 6 << 20, MOST_HEAD = 12 << 20, MOST_LINK = 8000;
    private static final int VERSION = 1, MARK = 8, TAIL = 4 + 4 + MARK;

    public enum Why { GONE, DAMAGED, NEWER }

    /** It cannot be shown. Says why, and nothing of what is in it. */
    public static final class Unreadable extends IOException {
        public final Why why;

        Unreadable(Why why) {
            super("Saved web page: " + why);
            this.why = why;
        }
    }

    /** Writes a page strip by strip; it is there only once {@link #finish} has run. */
    static final class Writer implements Closeable {
        private final File to, part;
        private final FileOutputStream out;
        private final List<int[]> strips = new ArrayList<>();

        Writer(File to) throws IOException {
            this.to = to;
            part = new File(to.getPath() + ".part");
            out = new FileOutputStream(part);
            out.write(mark());
        }

        void strip(byte[] b) throws IOException {
            if (b.length == 0 || b.length > MOST_STRIP_BYTES || strips.size() >= MOST_STRIPS) throw new IOException("strip does not fit");
            out.write(b);
            strips.add(new int[]{b.length, sum(b)});
        }

        void finish(int height, boolean cut, long savedAt, String title, String link, List<WebPageText.Passage> passages) throws IOException {
            if (count(height) != strips.size()) throw new IOException("strips missing");
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            DataOutputStream o = new DataOutputStream(bytes);
            o.writeInt(height);
            o.writeInt(cut ? 1 : 0);
            o.writeLong(savedAt);
            for (int[] s : strips) {
                o.writeInt(s[0]);
                o.writeInt(s[1]);
            }
            text(o, title);
            text(o, link.length() > MOST_LINK ? "" : link);
            o.writeInt(passages.size());
            for (WebPageText.Passage p : passages) {
                o.writeInt(p.level);
                text(o, p.text);
                o.writeInt(p.sentences.size());
                for (WebPageText.Sentence s : p.sentences) {
                    o.writeInt(s.from);
                    o.writeInt(s.to);
                    o.writeInt(s.boxes.size());
                    for (int[] b : s.boxes) for (int v : b) o.writeInt(v);
                }
            }
            byte[] head = bytes.toByteArray();
            if (head.length > MOST_HEAD) throw new IOException("too many words");
            ByteBuffer tail = ByteBuffer.allocate(TAIL);
            tail.putInt(head.length).putInt(sum(head)).put(mark());
            out.write(head);
            out.write(tail.array());
            out.getFD().sync();
            out.close();
            if (!part.renameTo(to)) throw new IOException("not put in place");
        }

        /** Without {@link #finish} nothing is left behind. */
        @Override public void close() throws IOException {
            out.close();
            part.delete();
        }
    }

    /** The picture's height in px. */
    public final int height;
    /** The page went on below this. */
    public final boolean cut;
    public final long savedAt;
    public final String title;
    /** Where it was. It may hold a secret: show {@link #site}, never log this. */
    public final String link;
    public final List<WebPageText.Passage> passages;

    private final File file;
    private final long[] at;
    private final int[] bytes, sums;

    private final List<int[]> order = new ArrayList<>();

    /** Reads and checks everything but the strips' own bytes; those are checked as each is read. Keeps nothing open. */
    public WebPageFile(File f) throws Unreadable {
        if (!f.isFile()) throw new Unreadable(Why.GONE);
        Head h;
        try (RandomAccessFile in = new RandomAccessFile(f, "r")) {
            h = head(in);
        } catch (IOException | RuntimeException e) {                         // cut short, or numbers that make no sense
            throw e instanceof Unreadable ? (Unreadable) e : new Unreadable(Why.DAMAGED);
        }
        file = f;
        height = h.height;
        cut = h.cut;
        savedAt = h.savedAt;
        title = h.title;
        link = h.link;
        passages = Collections.unmodifiableList(h.passages);
        at = h.at;
        bytes = h.bytes;
        sums = h.sums;
        for (int p = 0; p < passages.size(); p++) for (int s = 0; s < passages.get(p).sentences.size(); s++) order.add(new int[]{p, s});
    }

    /** How many sentences the page has, counted from the top. */
    public int sentences() { return order.size(); }

    /** The passage sentence {@code n} is in, or null when the page has no such sentence. */
    public WebPageText.Passage passage(int n) { return n < 0 || n >= order.size() ? null : passages.get(order.get(n)[0]); }

    public WebPageText.Sentence sentence(int n) { return n < 0 || n >= order.size() ? null : passage(n).sentences.get(order.get(n)[1]); }

    /** What sentence {@code n} says. */
    public String words(int n) { return passage(n).words(sentence(n)); }

    private static final class Head {
        int height;
        boolean cut;
        long savedAt;
        String title, link;
        List<WebPageText.Passage> passages;
        long[] at;
        int[] bytes, sums;
    }

    private static Head head(RandomAccessFile f) throws IOException {
        long size = f.length();
        if (size < MARK + TAIL) throw new Unreadable(Why.DAMAGED);
        byte[] mark = new byte[MARK], tail = new byte[TAIL];
        f.readFully(mark);
        version(mark, 0);
        f.seek(size - TAIL);
        f.readFully(tail);
        version(tail, TAIL - MARK);
        ByteBuffer t = ByteBuffer.wrap(tail);
        int length = in(t.getInt(), 1, MOST_HEAD), sum = t.getInt();
        if (length > size - MARK - TAIL) throw new Unreadable(Why.DAMAGED);
        byte[] head = new byte[length];
        f.seek(size - TAIL - length);
        f.readFully(head);
        if (sum(head) != sum) throw new Unreadable(Why.DAMAGED);

        ByteBuffer b = ByteBuffer.wrap(head);
        Head h = new Head();
        h.height = in(b.getInt(), 1, MOST_STRIPS * STRIP);
        h.cut = b.getInt() != 0;
        h.savedAt = b.getLong();
        int n = count(h.height);
        h.at = new long[n];
        h.bytes = new int[n];
        h.sums = new int[n];
        long next = MARK;
        for (int i = 0; i < n; i++) {
            h.at[i] = next;
            h.bytes[i] = in(b.getInt(), 1, MOST_STRIP_BYTES);
            h.sums[i] = b.getInt();
            next += h.bytes[i];
        }
        if (next != size - TAIL - length) throw new Unreadable(Why.DAMAGED);
        h.title = text(b, 400);
        h.link = text(b, MOST_LINK);
        int many = many(b, WebPageText.MOST_PASSAGES, 12);
        h.passages = new ArrayList<>(many);
        for (int i = 0; i < many; i++) h.passages.add(passage(b, h.height));
        if (b.hasRemaining()) throw new Unreadable(Why.DAMAGED);
        return h;
    }

    private static WebPageText.Passage passage(ByteBuffer b, int height) throws Unreadable {
        int level = in(b.getInt(), 0, 6);
        String text = text(b, WebPageText.MOST_LETTERS);
        int n = many(b, WebPageText.MOST_SENTENCES, 12);
        if (n == 0) throw new Unreadable(Why.DAMAGED);
        List<WebPageText.Sentence> out = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            int from = in(b.getInt(), 0, text.length()), to = in(b.getInt(), from, text.length());
            int k = many(b, WebPageText.MOST_BOXES, 16);
            if (k == 0) throw new Unreadable(Why.DAMAGED);
            List<int[]> boxes = new ArrayList<>(k);
            for (int j = 0; j < k; j++) {
                int x = in(b.getInt(), 0, WIDTH - 1), y = in(b.getInt(), 0, height - 1);
                boxes.add(new int[]{x, y, in(b.getInt(), 1, WIDTH - x), in(b.getInt(), 1, height - y)});
            }
            out.add(new WebPageText.Sentence(from, to, boxes));
        }
        return new WebPageText.Passage(level, text, out);
    }

    public int strips() { return at.length; }

    /** How tall strip {@code i} must be: all {@link #STRIP} but the last. */
    public int stripHeight(int i) { return Math.min(STRIP, height - i * STRIP); }

    /** Strip {@code i} as it was packed. Any thread. Whoever unpacks it must first ask the picture for its size. */
    public byte[] strip(int i) throws Unreadable {
        byte[] b = new byte[bytes[i]];
        try (RandomAccessFile in = new RandomAccessFile(file, "r")) {
            in.seek(at[i]);
            in.readFully(b);
        } catch (IOException e) {
            throw new Unreadable(Why.DAMAGED);
        }
        if (sum(b) != sums[i]) throw new Unreadable(Why.DAMAGED);
        return b;
    }

    /** The site's name alone, for the credit: "example.com". */
    public String site() { return siteOf(link); }

    static String siteOf(String link) {
        try {
            String h = new java.net.URI(link.replaceAll("(?s)[?#].*", "")).getHost();
            return h == null ? "" : h.startsWith("www.") ? h.substring(4) : h;
        } catch (java.net.URISyntaxException e) {
            return "";
        }
    }

    @Override public String toString() { return "WebPageFile " + strips() + " strips"; }

    static int count(int height) { return (height + STRIP - 1) / STRIP; }

    private static byte[] mark() {
        byte[] m = "JOYPAGE ".getBytes(StandardCharsets.US_ASCII);
        m[7] = VERSION;
        return m;
    }

    private static void version(byte[] b, int from) throws Unreadable {
        byte[] m = mark();
        for (int i = 0; i < 7; i++) if (b[from + i] != m[i]) throw new Unreadable(Why.DAMAGED);
        if (b[from + 7] < 1) throw new Unreadable(Why.DAMAGED);
        if (b[from + 7] > VERSION) throw new Unreadable(Why.NEWER);
    }

    private static int in(int v, int least, int most) throws Unreadable {
        if (v < least || v > most) throw new Unreadable(Why.DAMAGED);
        return v;
    }

    /** A count of things that take at least {@code each} bytes: no more than there can be. */
    private static int many(ByteBuffer b, int most, int each) throws Unreadable {
        int n = in(b.getInt(), 0, most);
        if ((long) n * each > b.remaining()) throw new Unreadable(Why.DAMAGED);
        return n;
    }

    private static String text(ByteBuffer b, int letters) throws Unreadable {
        byte[] s = new byte[many(b, letters * 3, 1)];
        b.get(s);
        String t = new String(s, StandardCharsets.UTF_8);
        if (t.length() > letters) throw new Unreadable(Why.DAMAGED);
        return t;
    }

    private static void text(DataOutputStream o, String s) throws IOException {
        byte[] b = s.getBytes(StandardCharsets.UTF_8);
        o.writeInt(b.length);
        o.write(b);
    }

    private static int sum(byte[] b) {
        CRC32 c = new CRC32();
        c.update(b, 0, b.length);
        return (int) c.getValue();
    }
}
