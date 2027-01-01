package com.fadcam.services;

import androidx.annotation.NonNull;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * What a closed film really holds, read from the file itself: whether there is a picture in it, and how much sound. A
 * recorder's own count is not asked. Whatever cannot be understood to the last byte leaves {@link #sure} false, and such a
 * file is never taken for an empty one. Plain Java (JVM harness {@code tools/jvm-harness/run-recording-room.sh}).
 */
final class WhatIsIn {
    /** A take without a picture whose sound is longer than this stays. */
    static final double SOUND_WORTH_KEEPING_S = 1;
    private static final int MOST_HEAD = 8 << 20;       // the lists of an hour are far smaller

    /** The whole file was read and understood. */
    boolean sure;
    boolean picture;
    double sound;

    private static final class Track {
        int id;
        long clock = 1;         // steps in a second
        boolean pictures, sounds;
        long usual;             // the length of one piece where a piece says nothing of its own
        long from = -1, to, sum, pieces;

        /** The longest of what its pieces add up to, where they lie, and the shortest that so many pieces can be. */
        double seconds() {
            return Math.max(Math.max(sum, from < 0 ? 0 : to - from) / (double) clock, pieces * 1024 / 96_000d);
        }
    }

    private final List<Track> tracks = new ArrayList<>();
    private boolean doubt;

    private WhatIsIn() { }

    /** No picture, and at most a second of sound: nothing of the take is lost with this file. */
    static boolean nothingWorthKeeping(@NonNull FileChannel in) throws IOException {
        WhatIsIn w = of(in);
        return w.sure && !w.picture && w.sound <= SOUND_WORTH_KEEPING_S;
    }

    /** Read to its last byte, and not one picture in it. However much sound there is. */
    static boolean surelyNoPicture(@NonNull FileChannel in) throws IOException {
        WhatIsIn w = of(in);
        return w.sure && !w.picture;
    }

    @NonNull static WhatIsIn of(@NonNull FileChannel in) throws IOException {
        WhatIsIn w = new WhatIsIn();
        try {
            w.read(in);
        } catch (RuntimeException e) {      // a number in it leads nowhere
            w.doubt = true;
        }
        for (Track t : w.tracks) {
            if (t.pictures && t.pieces > 0) w.picture = true;
            if (t.sounds) w.sound = Math.max(w.sound, t.seconds());
            if (!t.pictures && !t.sounds && t.pieces > 0) w.doubt = true;
        }
        w.sure = !w.doubt;
        return w;
    }

    private void read(FileChannel in) throws IOException {
        long size = in.size(), at = 0;
        while (at < size && !doubt) {
            ByteBuffer head = part(in, at, (int) Math.min(16, size - at));
            if (head.remaining() < 8) { doubt = true; return; }
            long length = head.getInt(0) & 0xFFFFFFFFL;
            String type = name(head, 4);
            int inside = 8;
            if (length == 1) {
                if (head.remaining() < 16) { doubt = true; return; }
                length = head.getLong(8);
                inside = 16;
            }
            if (length < inside || length > size - at) { doubt = true; return; }       // cut off, or no video at all
            switch (type) {
                case "moov": case "moof":
                    if (length > MOST_HEAD) { doubt = true; return; }
                    ByteBuffer box = part(in, at + inside, (int) (length - inside));
                    if (box.remaining() < length - inside) { doubt = true; return; }
                    if (type.equals("moov")) moov(box); else moof(box);
                    break;
                case "ftyp": case "styp": case "free": case "skip": case "mdat": case "sidx": case "mfra":
                    break;
                default:
                    doubt = true;
            }
            at += length;
        }
    }

    private interface Box { void is(String type, ByteBuffer in); }

    /** Each box in this one, in turn. */
    private void each(ByteBuffer in, Box does) {
        for (int at = 0, end = in.limit(); at < end && !doubt; ) {
            long length = end - at < 8 ? 0 : in.getInt(at) & 0xFFFFFFFFL;
            if (length < 8 || length > end - at) { doubt = true; return; }
            ByteBuffer inside = in.duplicate();
            inside.limit(at + (int) length).position(at + 8);
            does.is(name(in, at + 4), inside.slice());
            at += (int) length;
        }
    }

    private void moov(ByteBuffer moov) {
        each(moov, (type, in) -> {
            if (!type.equals("trak")) return;
            Track t = new Track();
            tracks.add(t);
            trak(t, in);
            if (t.clock <= 0) doubt = true;
        });
        each(moov, (type, in) -> {
            if (type.equals("mvex")) each(in, (kind, trex) -> {
                Track t = kind.equals("trex") ? track(trex.getInt(4)) : null;
                if (t != null) t.usual = trex.getInt(12) & 0xFFFFFFFFL;
            });
        });
    }

    private void trak(Track t, ByteBuffer trak) {
        each(trak, (type, in) -> {
            switch (type) {
                case "tkhd": t.id = in.getInt(in.get(0) == 1 ? 20 : 12); break;
                case "mdhd": t.clock = in.getInt(in.get(0) == 1 ? 20 : 12) & 0xFFFFFFFFL; break;
                case "hdlr":
                    t.pictures = name(in, 8).equals("vide");
                    t.sounds = name(in, 8).equals("soun");
                    break;
                case "mdia": case "minf": case "stbl": trak(t, in); break;
                case "stsz": case "stz2": t.pieces += in.getInt(8) & 0xFFFFFFFFL; break;
                case "stts":        // an ordinary film lists here how long its pieces are
                    for (int i = 0, n = in.getInt(4); i < n; i++) {
                        t.sum += (in.getInt(8 + 8 * i) & 0xFFFFFFFFL) * (in.getInt(12 + 8 * i) & 0xFFFFFFFFL);
                    }
                    break;
                default:
            }
        });
    }

    private void moof(ByteBuffer moof) {
        each(moof, (type, in) -> {
            if (!type.equals("traf")) return;
            Track[] of = {null};
            long[] now = {-1, 0};       // where this run begins, how long one of its pieces usually is
            each(in, (kind, box) -> {
                if (kind.equals("tfhd")) {
                    Track t = of[0] = track(box.getInt(4));
                    if (t == null) { doubt = true; return; }
                    int flags = box.getInt(0) & 0xFFFFFF, p = 8 + ((flags & 1) != 0 ? 8 : 0) + ((flags & 2) != 0 ? 4 : 0);
                    now[1] = (flags & 8) != 0 ? box.getInt(p) & 0xFFFFFFFFL : t.usual;
                } else if (kind.equals("tfdt")) {
                    now[0] = box.get(0) == 1 ? box.getLong(4) : box.getInt(4) & 0xFFFFFFFFL;
                } else if (kind.equals("trun")) {
                    if (of[0] == null) doubt = true; else trun(of[0], now, box);
                }
            });
            if (of[0] == null) doubt = true;
        });
    }

    private void trun(Track t, long[] now, ByteBuffer box) {
        int flags = box.getInt(0) & 0xFFFFFF, n = box.getInt(4), p = 8 + ((flags & 1) != 0 ? 4 : 0) + ((flags & 4) != 0 ? 4 : 0);
        int each = 4 * Integer.bitCount(flags & 0xF00);
        if (n < 0 || p + (long) n * each > box.limit()) { doubt = true; return; }
        long length = 0;
        for (int i = 0; i < n; i++) length += (flags & 0x100) != 0 ? box.getInt(p + i * each) & 0xFFFFFFFFL : now[1];
        t.pieces += n;
        t.sum += length;
        if (now[0] < 0) return;
        if (t.from < 0) t.from = now[0];
        now[0] += length;
        t.to = Math.max(t.to, now[0]);
    }

    private Track track(int id) {
        for (Track t : tracks) if (t.id == id) return t;
        return null;
    }

    private static ByteBuffer part(FileChannel in, long at, int length) throws IOException {
        ByteBuffer b = ByteBuffer.allocate(length);
        while (b.hasRemaining()) if (in.read(b, at + b.position()) < 0) break;
        b.flip();
        return b;
    }

    private static String name(ByteBuffer in, int at) {
        byte[] four = new byte[4];
        for (int i = 0; i < 4; i++) four[i] = in.get(at + i);
        return new String(four, StandardCharsets.ISO_8859_1);
    }
}
