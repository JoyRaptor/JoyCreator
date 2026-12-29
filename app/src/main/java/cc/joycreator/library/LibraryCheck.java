package cc.joycreator.library;

import androidx.annotation.NonNull;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

/**
 * Looks at what came before anything else touches it. A file is what its first bytes say, never what its name or the
 * website says, and one that is broken, or too large to be drawn, is left out here and not found out by the film.
 */
public final class LibraryCheck {

    /** A phone camera's largest ordinary picture; past it a card can take the phone's memory. */
    static final long MOST_DOTS = 40_000_000L;
    private static final int MOST_DRAWING_BYTES = 2 * 1024 * 1024;
    /** What the card's own timeline moves is where it belongs in every frame, not still on its way there. */
    private static final String AT_ONCE = "\n*,*::before,*::after{transition:none !important}";

    public static final class Good {
        @NonNull public final byte[] body;
        @NonNull public final String ending;
        /** How many things a style wanted from elsewhere. */
        public final int leftOut;

        private Good(@NonNull byte[] body, @NonNull String ending, int leftOut) {
            this.body = body;
            this.ending = ending;
            this.leftOut = leftOut;
        }
    }

    private LibraryCheck() { }

    @NonNull
    public static Good check(@NonNull LibraryItem.Kind kind, @NonNull byte[] b) throws LibraryTrouble {
        if (b.length > kind.mostBytes) throw new LibraryTrouble(LibraryTrouble.Kind.TOO_BIG);
        try {
            switch (kind) {
                case STYLE: return style(b);
                case PICTURE: return new Good(b, picture(b), 0);
                default: return new Good(b, font(b), 0);
            }
        } catch (IndexOutOfBoundsException | java.nio.BufferUnderflowException e) {   // it ends before it should
            throw wrong();
        }
    }

    @NonNull
    private static LibraryTrouble wrong() { return new LibraryTrouble(LibraryTrouble.Kind.NOT_THAT_KIND); }

    @NonNull
    private static Good style(@NonNull byte[] b) throws LibraryTrouble {
        String css = LibraryList.words(b);
        if (css.trim().startsWith("<") || css.indexOf('{') < 0) throw wrong();
        StyleCleaner.Cleaned c = StyleCleaner.clean(css);
        return new Good((c.css + AT_ONCE).getBytes(StandardCharsets.UTF_8), "css", c.leftOut);
    }

    // ── pictures ─────────────────────────────────────────────────────────────

    @NonNull
    private static String picture(@NonNull byte[] b) throws LibraryTrouble {
        ByteBuffer in = ByteBuffer.wrap(b);
        if (starts(b, 0, "\u0089PNG\r\n\u001a\n") && starts(b, 12, "IHDR")) {
            return still(b, sized("png", in.getInt(16), in.getInt(20)));
        }
        if (starts(b, 0, "GIF87a") || starts(b, 0, "GIF89a")) {
            return still(b, sized("gif", low(b, 6, 2), low(b, 8, 2)));
        }
        if (starts(b, 0, "\u00ff\u00d8\u00ff")) return jpeg(b);
        if (starts(b, 0, "RIFF") && starts(b, 8, "WEBP")) return webp(b);
        return drawing(b);
    }

    /** The film draws a card moment by moment, while a moving picture runs by the clock: it would flicker. */
    @NonNull
    private static String still(@NonNull byte[] b, @NonNull String ending) throws LibraryTrouble {
        if (moves(b)) throw new LibraryTrouble(LibraryTrouble.Kind.MOVES);
        return ending;
    }

    /** Whether these are the bytes of a picture that moves by itself. */
    static boolean moves(@NonNull byte[] b) {
        try {
            if (starts(b, 0, "GIF8")) return gifMoves(b);
            if (starts(b, 0, "\u0089PNG")) return pngMoves(b);
            if (starts(b, 0, "RIFF")) return starts(b, 12, "VP8X") && (b[20] & 2) != 0;
        } catch (IndexOutOfBoundsException e) {   // it ends within its first picture
            return false;
        }
        String s = new String(b, StandardCharsets.ISO_8859_1).replace("\0", "").toLowerCase(Locale.ROOT);   // two bytes a letter too
        return s.contains("<svg") && (s.contains("<animate") || s.contains("<set") || s.contains("@keyframes"));
    }

    private static boolean pngMoves(@NonNull byte[] b) {
        long at = 8;
        while (at + 12 <= b.length && !starts(b, (int) at + 4, "IDAT")) {
            if (starts(b, (int) at + 4, "acTL")) return true;
            at += 12 + (ByteBuffer.wrap(b).getInt((int) at) & 0xffffffffL);
        }
        return false;
    }

    /** More than one picture in it. */
    private static boolean gifMoves(@NonNull byte[] b) {
        int at = 13 + colours(b[10]), pictures = 0;
        while (at < b.length && (b[at] == 0x21 || b[at] == 0x2c)) {
            if (b[at] == 0x21) {
                at += 2;
            } else {
                if (++pictures > 1) return true;
                at += 11 + colours(b[at + 9]);
            }
            while (b[at] != 0) at += 1 + (b[at] & 0xff);
            at++;
        }
        return false;
    }

    private static int colours(byte flags) { return (flags & 0x80) == 0 ? 0 : 3 << (flags & 7) + 1; }

    @NonNull
    private static String sized(@NonNull String ending, int w, int h) throws LibraryTrouble {
        if (w < 1 || h < 1) throw wrong();
        if ((long) w * h > MOST_DOTS) throw new LibraryTrouble(LibraryTrouble.Kind.TOO_BIG);
        return ending;
    }

    @NonNull
    private static String jpeg(@NonNull byte[] b) throws LibraryTrouble {
        ByteBuffer in = ByteBuffer.wrap(b);
        int at = 2;
        while (true) {
            if ((b[at] & 0xff) != 0xff) throw wrong();
            int mark = b[at + 1] & 0xff;
            if (mark == 0xff) { at++; continue; }   // filling
            if (mark >= 0xc0 && mark <= 0xcf && mark != 0xc4 && mark != 0xc8 && mark != 0xcc) {
                return sized("jpg", in.getShort(at + 7) & 0xffff, in.getShort(at + 5) & 0xffff);
            }
            int length = in.getShort(at + 2) & 0xffff;
            if (length < 2 || mark == 0xda) throw wrong();
            at += 2 + length;
        }
    }

    @NonNull
    private static String webp(@NonNull byte[] b) throws LibraryTrouble {
        if (starts(b, 12, "VP8X")) return still(b, sized("webp", low(b, 24, 3) + 1, low(b, 27, 3) + 1));
        if (starts(b, 12, "VP8L")) {
            int dims = low(b, 21, 4);
            return sized("webp", (dims & 0x3fff) + 1, (dims >>> 14 & 0x3fff) + 1);
        }
        if (starts(b, 12, "VP8 ")) return sized("webp", low(b, 26, 2) & 0x3fff, low(b, 28, 2) & 0x3fff);
        throw wrong();
    }

    /** An SVG: words that open with its own sign. A card only ever shows it as a picture, where it runs and loads nothing. */
    @NonNull
    private static String drawing(@NonNull byte[] b) throws LibraryTrouble {
        if (b.length > MOST_DRAWING_BYTES) throw new LibraryTrouble(LibraryTrouble.Kind.TOO_BIG);
        String s = LibraryList.words(b).toLowerCase(Locale.ROOT);
        int at = 0;
        while (true) {
            while (at < s.length() && Character.isWhitespace(s.charAt(at))) at++;
            String end = s.startsWith("<?", at) ? "?>" : s.startsWith("<!--", at) ? "-->" : s.startsWith("<!doctype svg", at) ? ">" : null;
            if (end == null) break;
            int to = s.indexOf(end, at);
            if (to < 0) throw wrong();
            at = to + end.length();
        }
        if (!s.startsWith("<svg", at) || s.contains("<!entity")) throw wrong();   // names that unfold into more names never end
        return still(b, "svg");
    }

    // ── fonts ────────────────────────────────────────────────────────────────

    @NonNull
    private static String font(@NonNull byte[] b) throws LibraryTrouble {
        ByteBuffer in = ByteBuffer.wrap(b);
        int sign = in.getInt(0);
        if (starts(b, 0, "wOFF") || starts(b, 0, "wOF2")) {
            if (in.getInt(8) != b.length || in.getShort(12) < 1) throw wrong();
            return starts(b, 0, "wOFF") ? "woff" : "woff2";
        }
        boolean otto = starts(b, 0, "OTTO");
        if (!otto && sign != 0x00010000 && !starts(b, 0, "true")) throw wrong();
        int tables = in.getShort(4) & 0xffff;
        boolean letters = false, head = false;
        for (int i = 0; i < tables; i++) {
            int at = 12 + 16 * i;
            long from = in.getInt(at + 8) & 0xffffffffL, length = in.getInt(at + 12) & 0xffffffffL;
            if (from + length > b.length) throw wrong();
            letters |= starts(b, at, "cmap");
            head |= starts(b, at, "head");
        }
        if (!letters || !head) throw wrong();
        return otto ? "otf" : "ttf";
    }

    private static boolean starts(@NonNull byte[] b, int at, @NonNull String sign) {
        if (b.length < at + sign.length()) return false;
        for (int i = 0; i < sign.length(); i++) if ((b[at + i] & 0xff) != sign.charAt(i)) return false;
        return true;
    }

    /** A number written lowest byte first. */
    private static int low(@NonNull byte[] b, int at, int bytes) {
        int n = 0;
        for (int i = bytes - 1; i >= 0; i--) n = n << 8 | b[at + i] & 0xff;
        return n;
    }
}
