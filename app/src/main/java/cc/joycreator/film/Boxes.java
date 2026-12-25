package cc.joycreator.film;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;

/**
 * The boxes an MP4 is made of, read where they lie: a size, four letters, and what is inside. Read through one window of
 * 8 KB, so the many small boxes that open a piece of film cost one read of the file. Past the file's end everything is 0.
 */
final class Boxes {

    static final class Box {
        final int name;
        final long at, body, end;

        private Box(int name, long at, long body, long end) {
            this.name = name;
            this.at = at;
            this.body = body;
            this.end = end;
        }

        long size() { return end - at; }
        boolean is(String letters) { return name == name(letters); }
    }

    final long length;
    private final FileChannel file;
    private final ByteBuffer window;
    private long from;
    private int held;

    Boxes(@NonNull FileChannel file) throws IOException { this(file, 8192); }

    /** {@code window}: how much is read at once; little is enough to look at a few boxes that lie far apart. */
    Boxes(@NonNull FileChannel file, int window) throws IOException {
        this.file = file;
        this.length = file.size();
        this.window = ByteBuffer.allocate(window);
    }

    static int name(String letters) {
        return letters.charAt(0) << 24 | letters.charAt(1) << 16 | letters.charAt(2) << 8 | letters.charAt(3);
    }

    /** The box that starts here, inside one that ends at {@code limit}; null when there is none, or it makes no sense. */
    @Nullable
    Box at(long place, long limit) throws IOException {
        if (place >= limit || !has(place, 8)) return null;
        long size = u32(place), body = place + 8;
        if (size == 1) {                                   // too long for four bytes
            if (!has(body, 8)) return null;
            size = i64(body);
            body += 8;
        } else if (size == 0 && limit == length) {         // the last one: to the end of the file
            size = length - place;
        }
        if (size < body - place) return null;
        long end = place + size;
        return new Box(i32(place + 4), place, body, end < 0 ? Long.MAX_VALUE : end);
    }

    boolean has(long place, int bytes) { return place >= 0 && place <= length - bytes; }

    long u32(long place) throws IOException { return i32(place) & 0xFFFFFFFFL; }

    int i32(long place) throws IOException {
        if (!has(place, 4)) return 0;
        if (place < from || place + 4 > from + held) load(place);
        return window.getInt((int) (place - from));
    }

    long i64(long place) throws IOException { return u32(place) << 32 | u32(place + 4); }

    private void load(long place) throws IOException {
        window.clear();
        held = 0;
        from = place;
        while (window.hasRemaining() && file.read(window, place + window.position()) >= 0) { /* fill it */ }
        held = window.position();
        if (held < 4) throw new IOException("the file ends sooner than it did a moment ago");
    }
}
