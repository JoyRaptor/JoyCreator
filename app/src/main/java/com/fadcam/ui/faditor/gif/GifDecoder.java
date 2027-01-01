package com.fadcam.ui.faditor.gif;

import java.util.ArrayList;
import java.util.List;

/**
 * Small pure-Java GIF89a decoder written for Joy Creator (no third-party code): all frames, per-frame delays,
 * disposal methods 0-3, transparency, interlace and the Netscape loop flag. Each frame is returned composed.
 */
public final class GifDecoder {
    private GifDecoder() {}

    public static final int MIN_DELAY_MS = 20;      // browsers treat 0/10ms delays as 100ms; we use a floor
    public static final int DEFAULT_DELAY_MS = 100;

    /** One picture after another, so a long GIF need not stand in memory whole. */
    public interface Each {
        /** {@code argb} is drawn on again for the next picture: copy what is to be kept. */
        void picture(int[] argb, int delayMs);
    }

    public static GifData decode(byte[] d) {
        List<int[]> frames = new ArrayList<>();
        List<Integer> delays = new ArrayList<>();
        GifData out = decode(d, (argb, ms) -> { frames.add(argb.clone()); delays.add(ms); });
        out.frames.addAll(frames);
        out.delaysMs.addAll(delays);
        return out;
    }

    /** As {@link #decode(byte[])}, its pictures handed to {@code each} and not kept: the answer has its size and its loops alone. */
    public static GifData decode(byte[] d, Each each) {
        int count = 0;
        if (d == null || d.length < 13 || d[0] != 'G' || d[1] != 'I' || d[2] != 'F')
            throw new IllegalArgumentException("not a GIF");
        GifData out = new GifData();
        int p = 6;
        out.width = u16(d, p); out.height = u16(d, p + 2);
        int flags = d[p + 4] & 0xFF;
        p += 7;
        if (out.width <= 0 || out.height <= 0 || (long) out.width * out.height > 16_000_000L)
            throw new IllegalArgumentException("bad GIF size");
        int[] gct = null;
        if ((flags & 0x80) != 0) {
            int n = 1 << ((flags & 7) + 1);
            gct = palette(d, p, n); p += n * 3;
        }
        int w = out.width, h = out.height;
        int[] canvas = new int[w * h];
        int[] prev = null;
        int dispose = 0, transIdx = -1, delay = DEFAULT_DELAY_MS;
        int lastX = 0, lastY = 0, lastW = 0, lastH = 0, lastDispose = 0;
        while (p < d.length) {
            int b = d[p++] & 0xFF;
            if (b == 0x3B) break;
            if (b == 0x21) {
                int label = d[p++] & 0xFF;
                if (label == 0xF9 && p + 5 < d.length) {
                    int pf = d[p + 1] & 0xFF;
                    dispose = (pf >> 2) & 7;
                    transIdx = (pf & 1) != 0 ? (d[p + 4] & 0xFF) : -1;
                    int cs = u16(d, p + 2);
                    delay = cs <= 1 ? DEFAULT_DELAY_MS : Math.max(MIN_DELAY_MS, cs * 10);
                } else if (label == 0xFF && p + 15 < d.length && d[p] == 11
                        && new String(d, p + 1, 11, java.nio.charset.StandardCharsets.US_ASCII).startsWith("NETSCAPE")
                        && (d[p + 12] & 0xFF) == 3 && d[p + 13] == 1) {
                    out.loopCount = u16(d, p + 14);
                }
                while (p < d.length) { int s = d[p++] & 0xFF; if (s == 0) break; p += s; }
            } else if (b == 0x2C) {
                int ix = u16(d, p), iy = u16(d, p + 2), iw = u16(d, p + 4), ih = u16(d, p + 6);
                int lf = d[p + 8] & 0xFF; p += 9;
                int[] pal = gct;
                if ((lf & 0x80) != 0) { int n = 1 << ((lf & 7) + 1); pal = palette(d, p, n); p += n * 3; }
                boolean interlace = (lf & 0x40) != 0;
                int minCode = d[p++] & 0xFF;
                // gather sub-blocks
                int start = p, len = 0;
                while (p < d.length) { int s = d[p++] & 0xFF; if (s == 0) break; len += s; p += s; }
                byte[] data = new byte[len];
                int q = start, o = 0;
                while (true) { int s = d[q++] & 0xFF; if (s == 0) break; System.arraycopy(d, q, data, o, s); o += s; q += s; }
                byte[] px = lzw(data, minCode, iw * ih);
                // apply previous frame's disposal
                if (count > 0) {
                    if (lastDispose == 2) clear(canvas, w, h, lastX, lastY, lastW, lastH);
                    else if (lastDispose == 3 && prev != null) System.arraycopy(prev, 0, canvas, 0, canvas.length);
                }
                if (dispose == 3) prev = canvas.clone();
                int[] rowOrder = rows(ih, interlace);
                for (int r = 0; r < ih; r++) {
                    int y = iy + rowOrder[r];
                    if (y < 0 || y >= h) continue;
                    for (int c = 0; c < iw; c++) {
                        int x = ix + c;
                        if (x < 0 || x >= w) continue;
                        int idx = px[r * iw + c] & 0xFF;
                        if (idx == transIdx || pal == null || idx >= pal.length) continue;
                        canvas[y * w + x] = pal[idx];
                    }
                }
                each.picture(canvas, delay);
                count++;
                lastX = ix; lastY = iy; lastW = iw; lastH = ih; lastDispose = dispose;
                dispose = 0; transIdx = -1; delay = DEFAULT_DELAY_MS;
            } else {
                break; // junk: stop with what we have
            }
        }
        if (count == 0) throw new IllegalArgumentException("GIF has no frames");
        return out;
    }

    private static void clear(int[] c, int w, int h, int x0, int y0, int fw, int fh) {
        for (int y = Math.max(0, y0); y < Math.min(h, y0 + fh); y++)
            for (int x = Math.max(0, x0); x < Math.min(w, x0 + fw); x++) c[y * w + x] = 0;
    }

    private static int[] rows(int ih, boolean interlace) {
        int[] r = new int[ih];
        if (!interlace) { for (int i = 0; i < ih; i++) r[i] = i; return r; }
        int k = 0;
        int[][] passes = {{0, 8}, {4, 8}, {2, 4}, {1, 2}};
        for (int[] ps : passes) for (int y = ps[0]; y < ih; y += ps[1]) if (k < ih) r[k++] = y;
        return r;
    }

    private static int[] palette(byte[] d, int p, int n) {
        int[] pal = new int[n];
        for (int i = 0; i < n && p + i * 3 + 2 < d.length; i++)
            pal[i] = 0xFF000000 | ((d[p + i * 3] & 0xFF) << 16) | ((d[p + i * 3 + 1] & 0xFF) << 8) | (d[p + i * 3 + 2] & 0xFF);
        return pal;
    }

    private static int u16(byte[] d, int p) { return (d[p] & 0xFF) | ((d[p + 1] & 0xFF) << 8); }

    static byte[] lzw(byte[] in, int minCode, int pixels) {
        byte[] out = new byte[pixels];
        if (minCode < 1 || minCode > 11) return out;
        int clear = 1 << minCode, eoi = clear + 1, next = clear + 2, size = minCode + 1;
        short[] prefix = new short[4096]; byte[] suffix = new byte[4096]; byte[] stack = new byte[4097];
        for (int i = 0; i < clear; i++) suffix[i] = (byte) i;
        int bits = 0, acc = 0, ip = 0, op = 0, old = -1; byte first = 0;
        while (op < pixels) {
            while (bits < size) { if (ip >= in.length) return out; acc |= (in[ip++] & 0xFF) << bits; bits += 8; }
            int code = acc & ((1 << size) - 1); acc >>= size; bits -= size;
            if (code == clear) { size = minCode + 1; next = clear + 2; old = -1; continue; }
            if (code == eoi) break;
            if (old == -1) { out[op++] = suffix[code]; old = code; first = suffix[code]; continue; }
            int cur = code, sp = 0;
            if (code >= next) { stack[sp++] = first; cur = old; }
            while (cur >= clear) { stack[sp++] = suffix[cur]; cur = prefix[cur]; }
            first = suffix[cur]; stack[sp++] = first;
            if (next < 4096) {
                prefix[next] = (short) old; suffix[next] = first; next++;
                if (next == (1 << size) && size < 12) size++;
            }
            old = code;
            while (sp > 0 && op < pixels) out[op++] = stack[--sp];
        }
        return out;
    }
}
