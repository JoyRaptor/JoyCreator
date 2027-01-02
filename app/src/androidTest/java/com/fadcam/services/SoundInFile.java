package com.fadcam.services;

import androidx.annotation.NonNull;

import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * What stands in a film written in pieces, read from its own boxes: how many sounds, and the longest stretch without one. Android's
 * reader is asked elsewhere; the two need not agree about a film whose sound has a hole.
 */
final class SoundInFile {
    int sounds, pieces, silentPieces;
    double to, hole;

    private final Map<Integer, Integer> scale = new HashMap<>(), usual = new HashMap<>();
    private int sound = -1, id, rate;
    private boolean isSound;
    private double end = -1;

    static SoundInFile read(File f) throws IOException {
        SoundInFile s = new SoundInFile();
        s.boxes(ByteBuffer.wrap(Files.readAllBytes(f.toPath())));
        return s;
    }

    private void boxes(ByteBuffer b) {
        while (b.remaining() >= 8) {
            int from = b.position();
            long size = b.getInt() & 0xffffffffL;
            int kind = b.getInt();
            if (size == 1) size = b.getLong();
            if (size == 0 || from + size > b.limit()) size = b.limit() - from;
            if (size < 8) return;
            ByteBuffer in = b.duplicate();
            in.limit((int) (from + size));
            box(name(kind), in.slice());
            b.position((int) (from + size));
        }
    }

    private static String name(int k) { return "" + (char) (k >> 24 & 255) + (char) (k >> 16 & 255) + (char) (k >> 8 & 255) + (char) (k & 255); }

    private long base;
    private int each;

    private void box(String name, ByteBuffer b) {
        switch (name) {
            case "moov": case "mdia": case "mvex":
                boxes(b);
                break;
            case "trak":
                isSound = false;
                boxes(b);
                scale.put(id, rate);
                if (isSound) sound = id;
                break;
            case "tkhd": id = b.getInt(b.get(0) == 1 ? 20 : 12); break;
            case "mdhd": rate = b.getInt(b.get(0) == 1 ? 20 : 12); break;
            case "hdlr": isSound = name(b.getInt(8)).equals("soun"); break;
            case "trex": usual.put(b.getInt(4), b.getInt(12)); break;
            case "moof": {
                pieces++;
                int had = sounds;
                boxes(b);
                if (sounds == had) silentPieces++;
                break;
            }
            case "traf":
                base = -1;
                boxes(b);
                break;
            case "tfhd": {
                int flags = b.getInt(0) & 0xffffff, at = 8;
                id = b.getInt(4);
                if ((flags & 1) != 0) at += 8;
                if ((flags & 2) != 0) at += 4;
                Integer u = usual.get(id);
                each = (flags & 8) != 0 ? b.getInt(at) : u == null ? 0 : u;
                break;
            }
            case "tfdt": base = b.get(0) == 1 ? b.getLong(4) : b.getInt(4) & 0xffffffffL; break;
            case "trun": {
                if (id != sound) break;
                int flags = b.getInt(0) & 0xffffff, n = b.getInt(4), at = 8;
                if ((flags & 1) != 0) at += 4;
                if ((flags & 4) != 0) at += 4;
                int step = 4 * Integer.bitCount(flags & 0xf00);
                double r = scale.get(id);
                long t = base;
                for (int i = 0; i < n; i++) {
                    double when = t / r;
                    if (end >= 0) hole = Math.max(hole, when - end);
                    // one sound is 1024 samples long; a piece may call the last one before a hole as long as the hole
                    end = when;
                    to = Math.max(to, when);
                    t += (flags & 0x100) != 0 ? b.getInt(at + i * step) & 0xffffffffL : each;
                }
                sounds += n;
                base = t;
                break;
            }
            default:
        }
    }

    @NonNull @Override public String toString() {
        return String.format(Locale.US, "in the file itself %d sounds to %.1f s (hole %.2f), %d of %d pieces without sound", sounds, to, hole, silentPieces, pieces);
    }
}
