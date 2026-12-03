package com.fadcam.ui.faditor.gif;

import java.io.ByteArrayOutputStream;
import java.util.HashMap;
import java.util.List;

/**
 * Small pure-Java animated GIF encoder written for Joy Creator. Each frame gets its own palette: the exact colours
 * when there are 255 or fewer, otherwise a fixed 6x6x6 colour cube. Alpha under 128 becomes the transparent index.
 */
public final class GifEncoder {
    private GifEncoder() {}

    /** @param loopCount 0 = loop forever, -1 = play once (no loop extension) */
    public static byte[] encode(List<int[]> frames, List<Integer> delaysMs, int w, int h, int loopCount) {
        if (frames.isEmpty() || w <= 0 || h <= 0) throw new IllegalArgumentException("nothing to encode");
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        w(o, "GIF89a"); le(o, w); le(o, h); o.write(0x70); o.write(0); o.write(0);
        if (loopCount >= 0) {
            o.write(0x21); o.write(0xFF); o.write(11); w(o, "NETSCAPE2.0"); o.write(3); o.write(1); le(o, loopCount); o.write(0);
        }
        for (int f = 0; f < frames.size(); f++) {
            int[] px = frames.get(f);
            int[] pal = new int[256]; byte[] idx = new byte[w * h];
            quantise(px, pal, idx);
            int delayMs = f < delaysMs.size() ? delaysMs.get(f) : 100;
            o.write(0x21); o.write(0xF9); o.write(4); o.write(0x09 | (2 << 2) /* transparent + restore to bg */);
            le(o, Math.max(2, Math.round(delayMs / 10f))); o.write(255); o.write(0);
            o.write(0x2C); le(o, 0); le(o, 0); le(o, w); le(o, h); o.write(0x80 | 7);
            for (int i = 0; i < 256; i++) { o.write(pal[i] >> 16); o.write(pal[i] >> 8); o.write(pal[i]); }
            o.write(8);
            byte[] lz = lzw(idx);
            for (int p = 0; p < lz.length; p += 255) { int n = Math.min(255, lz.length - p); o.write(n); o.write(lz, p, n); }
            o.write(0);
        }
        o.write(0x3B);
        return o.toByteArray();
    }

    private static void quantise(int[] px, int[] pal, byte[] idx) {
        HashMap<Integer, Integer> map = new HashMap<>();
        boolean exact = true;
        for (int c : px) {
            if ((c >>> 24) < 128) continue;
            int rgb = c & 0xFFFFFF;
            if (!map.containsKey(rgb)) { if (map.size() >= 255) { exact = false; break; } map.put(rgb, map.size()); }
        }
        if (exact) {
            for (java.util.Map.Entry<Integer, Integer> e : map.entrySet()) pal[e.getValue()] = e.getKey();
            for (int i = 0; i < px.length; i++) idx[i] = (byte) ((px[i] >>> 24) < 128 ? 255 : map.get(px[i] & 0xFFFFFF));
        } else {
            for (int i = 0; i < 216; i++) pal[i] = ((i / 36) * 51 << 16) | (((i / 6) % 6) * 51 << 8) | ((i % 6) * 51);
            for (int i = 0; i < px.length; i++) {
                int c = px[i];
                if ((c >>> 24) < 128) { idx[i] = (byte) 255; continue; }
                int r = Math.round(((c >> 16) & 255) / 51f), g = Math.round(((c >> 8) & 255) / 51f), b = Math.round((c & 255) / 51f);
                idx[i] = (byte) (r * 36 + g * 6 + b);
            }
        }
    }

    private static byte[] lzw(byte[] idx) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        int[] st = {0, 0}; // acc, bits
        int minCode = 8, clear = 256, eoi = 257, next = 258, size = 9;
        HashMap<Integer, Integer> dict = new HashMap<>();
        emit(out, st, clear, size);
        int cur = idx[0] & 0xFF;
        for (int i = 1; i < idx.length; i++) {
            int k = idx[i] & 0xFF, key = (cur << 8) | k;
            Integer hit = dict.get(key);
            if (hit != null) { cur = hit; continue; }
            emit(out, st, cur, size);
            if (next < 4096) {
                dict.put(key, next++);
                if (next - 1 == (1 << size) && size < 12) size++;
            } else { emit(out, st, clear, size); dict.clear(); next = 258; size = 9; }
            cur = k;
        }
        emit(out, st, cur, size);
        emit(out, st, eoi, size);
        if (st[1] > 0) out.write(st[0] & 0xFF);
        return out.toByteArray();
    }

    private static void emit(ByteArrayOutputStream out, int[] st, int code, int size) {
        st[0] |= code << st[1]; st[1] += size;
        while (st[1] >= 8) { out.write(st[0] & 0xFF); st[0] >>>= 8; st[1] -= 8; }
    }

    private static void w(ByteArrayOutputStream o, String s) { for (char c : s.toCharArray()) o.write(c); }
    private static void le(ByteArrayOutputStream o, int v) { o.write(v & 255); o.write((v >> 8) & 255); }
}
