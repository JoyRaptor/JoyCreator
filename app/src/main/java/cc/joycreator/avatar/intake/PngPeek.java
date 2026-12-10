package cc.joycreator.avatar.intake;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.zip.InflaterInputStream;

/**
 * Looks into a PNG without a bitmap (so the same code is tested on the PC and runs on the phone): its size, whether it can be
 * see-through, and how many of its pixels can be seen at all. Reads one row at a time, so a big picture costs one row of memory.
 * Handles the 8-bit, not interlaced kinds (what the phone and JoyBrush write); anything else says {@link Status#UNSUPPORTED}.
 */
public final class PngPeek {
    public enum Status { OK, NOT_PNG, CORRUPT, UNSUPPORTED, TOO_BIG }

    /** What was found. {@code w} and {@code h} are set whenever the header was read; the rest only when {@code status} is OK. */
    public static final class Info {
        public Status status = Status.NOT_PNG;
        public int w, h;
        /** The picture can hold see-through pixels (an alpha channel, or a transparency chunk). */
        public boolean hasAlpha;
        /** Pixels with an alpha of at least {@link #VISIBLE} (what a person can see). */
        public long visible;
    }

    /** Alpha from which a pixel counts as seen. */
    public static final int VISIBLE = 16;

    private static final byte[] SIGNATURE = {(byte) 137, 80, 78, 71, 13, 10, 26, 10};

    private PngPeek() {}

    /** Just the size from the header, or null when these bytes do not start like a PNG. */
    public static int[] size(byte[] png) {
        if (png == null || png.length < 24 || !startsLikePng(png)) return null;
        int w = int32(png, 16), h = int32(png, 20);
        return w > 0 && h > 0 ? new int[]{w, h} : null;
    }

    private static boolean startsLikePng(byte[] b) {
        for (int i = 0; i < SIGNATURE.length; i++) if (b[i] != SIGNATURE[i]) return false;
        return true;
    }

    private static int int32(byte[] b, int o) {
        return ((b[o] & 255) << 24) | ((b[o + 1] & 255) << 16) | ((b[o + 2] & 255) << 8) | (b[o + 3] & 255);
    }

    /** Reads the PNG; a side longer than {@code maxSide} is reported as TOO_BIG without reading its pixels. */
    public static Info read(byte[] png, int maxSide) {
        Info info = new Info();
        if (png == null || png.length < 33 || !startsLikePng(png)) return info;
        int depth = 0, type = -1, interlace = 0;
        byte[] trns = null;
        ByteArrayOutputStream idat = new ByteArrayOutputStream();
        int p = 8;
        boolean header = false, end = false;
        while (p + 12 <= png.length && !end) {
            int len = int32(png, p);
            if (len < 0 || p + 12L + len > png.length) { info.status = Status.CORRUPT; return info; }
            String kind = new String(png, p + 4, 4, java.nio.charset.StandardCharsets.ISO_8859_1);
            int d = p + 8;
            switch (kind) {
                case "IHDR":
                    if (len < 13) { info.status = Status.CORRUPT; return info; }
                    info.w = int32(png, d);
                    info.h = int32(png, d + 4);
                    depth = png[d + 8] & 255;
                    type = png[d + 9] & 255;
                    interlace = png[d + 12] & 255;
                    header = true;
                    break;
                case "tRNS":
                    trns = java.util.Arrays.copyOfRange(png, d, d + len);
                    break;
                case "IDAT":
                    idat.write(png, d, len);
                    break;
                case "IEND":
                    end = true;
                    break;
                default:
                    break;
            }
            p += 12 + len;
        }
        if (!header || info.w <= 0 || info.h <= 0) { info.status = Status.CORRUPT; return info; }
        if (Math.max(info.w, info.h) > maxSide) { info.status = Status.TOO_BIG; return info; }
        int channels;
        switch (type) {
            case 0: case 3: channels = 1; break;
            case 2: channels = 3; break;
            case 4: channels = 2; break;
            case 6: channels = 4; break;
            default: info.status = Status.UNSUPPORTED; return info;
        }
        if (depth != 8 || interlace != 0) { info.status = Status.UNSUPPORTED; return info; }
        info.hasAlpha = type == 4 || type == 6 || trns != null;
        int row = info.w * channels;
        byte[] prev = new byte[row], cur = new byte[row];
        long visible = 0;
        try (InputStream in = new InflaterInputStream(new ByteArrayInputStream(idat.toByteArray()))) {
            for (int y = 0; y < info.h; y++) {
                int filter = in.read();
                if (filter < 0 || filter > 4) { info.status = Status.CORRUPT; return info; }
                int got = 0;
                while (got < row) {
                    int n = in.read(cur, got, row - got);
                    if (n < 0) { info.status = Status.CORRUPT; return info; }
                    got += n;
                }
                unfilter(filter, cur, prev, channels);
                for (int x = 0; x < info.w; x++) {
                    if (alphaAt(type, cur, x, channels, trns) >= VISIBLE) visible++;
                }
                byte[] t = prev;
                prev = cur;
                cur = t;
            }
        } catch (IOException | RuntimeException e) {
            info.status = Status.CORRUPT;
            return info;
        }
        info.visible = visible;
        info.status = Status.OK;
        return info;
    }

    private static int alphaAt(int type, byte[] row, int x, int ch, byte[] trns) {
        int o = x * ch;
        switch (type) {
            case 6: return row[o + 3] & 255;
            case 4: return row[o + 1] & 255;
            case 3: {                                           // the palette's own alpha list (missing entries are opaque)
                int i = row[o] & 255;
                return trns != null && i < trns.length ? trns[i] & 255 : 255;
            }
            case 0:                                             // one grey that means "clear", if the file says so
                return trns != null && trns.length >= 2 && (row[o] & 255) == (trns[1] & 255) ? 0 : 255;
            default:                                            // 2: one colour that means "clear"
                return trns != null && trns.length >= 6 && (row[o] & 255) == (trns[1] & 255) && (row[o + 1] & 255) == (trns[3] & 255)
                        && (row[o + 2] & 255) == (trns[5] & 255) ? 0 : 255;
        }
    }

    private static void unfilter(int f, byte[] cur, byte[] prev, int bpp) {
        for (int i = 0; i < cur.length; i++) {
            int a = i >= bpp ? cur[i - bpp] & 255 : 0, b = prev[i] & 255, c = i >= bpp ? prev[i - bpp] & 255 : 0;
            int add;
            switch (f) {
                case 1: add = a; break;
                case 2: add = b; break;
                case 3: add = (a + b) / 2; break;
                case 4: {
                    int pa = Math.abs(b - c), pb = Math.abs(a - c), pc = Math.abs(a + b - 2 * c);
                    add = pa <= pb && pa <= pc ? a : pb <= pc ? b : c;
                    break;
                }
                default: add = 0;
            }
            cur[i] = (byte) (cur[i] + add);
        }
    }
}
