package com.fadcam.ui.faditor.export;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;

/**
 * The first hundredth of a second of a film, heard whole (AUD-first). An AAC packet is only half of its moment: the other
 * half is in the packet before it. {@link OnTimeAudioEncoder} drops the encoder's run-up, so a film's first packet had nothing
 * before it and its sound came up from nothing.
 *
 * <p>Here the last packet of the run-up goes back in front of a finished MP4, with the usual note (an edit list, as in every
 * iPhone's film) that tells players to use it and not to play it. Nothing else moves. The packet and the film's new index are
 * written behind everything there is, and only then is the old index marked unused, in one write of four bytes: until that
 * moment, and whenever anything about the file is not as expected, the film stays exactly as it was.</p>
 */
final class LeadPacket {
    private static final int FREE = 0x66726565, MOOV = 0x6d6f6f76, MDAT = 0x6d646174, TRAK = 0x7472616b;
    private static final int KEEP = 60;

    private LeadPacket() {}

    // ── the packets, kept by the packet they belong in front of ──

    /** Remember {@code lead} as what comes before {@code first}, for this export or for a later one that uses its parts again. */
    static void keep(File folder, byte[] first, byte[] lead) throws IOException {
        if (!folder.isDirectory() && !folder.mkdirs()) throw new IOException("no folder for the run-up packet");
        File[] all = folder.listFiles();
        if (all != null && all.length >= KEEP) {
            java.util.Arrays.sort(all, (a, b) -> Long.compare(a.lastModified(), b.lastModified()));
            for (int i = 0; i <= all.length - KEEP; i++) all[i].delete();
        }
        File f = new File(folder, name(first)), part = new File(folder, f.getName() + ".part");
        try (FileOutputStream out = new FileOutputStream(part)) { out.write(lead); }
        if (!part.renameTo(f)) part.delete();
    }

    private static byte[] kept(File folder, byte[] first) throws IOException {
        File f = new File(folder, name(first));
        return f.isFile() ? Files.readAllBytes(f.toPath()) : null;
    }

    private static String name(byte[] b) throws IOException {
        try {
            StringBuilder s = new StringBuilder();
            for (byte x : MessageDigest.getInstance("SHA-256").digest(b)) s.append(Character.forDigit(x >> 4 & 15, 16)).append(Character.forDigit(x & 15, 16));
            return s.toString();
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IOException(e);
        }
    }

    // ── the film ──

    private static final class Box {
        final int type, at, body, end;   // in the index's own bytes
        Box(int type, int at, int body, int end) { this.type = type; this.at = at; this.body = body; this.end = end; }
    }

    /** Thrown for a film this does not know how to change: it is left alone. */
    private static final class Unusual extends IOException {
        Unusual(String why) { super(why); }
    }

    /**
     * Put the kept packet in front of the film's sound.
     *
     * @param in  the finished file, for reading at any place
     * @param out the same file, for writing at any place
     * @return null when done, else why the film was left as it was
     */
    static String putBack(FileChannel in, FileChannel out, File folder) throws IOException {
        long length = in.size(), moovAt = -1;
        int moovSize = 0;
        for (long at = 0; at < length; ) {
            ByteBuffer h = read(in, at, 16, true);
            long size = h.getInt(0) & 0xffffffffL;
            int type = h.getInt(4);
            if (size == 1) size = h.getLong(8);
            if (size < 8 || size > length - at) return "a box at " + at + " that does not fit";
            if (type == 0x6d6f6f66) return "in fragments";   // moof
            if (type == MOOV) {
                if (moovAt >= 0) return "two indexes";
                if (size > 64 << 20) return "an index of " + size + " bytes";
                moovAt = at;
                moovSize = (int) size;
            }
            at += size;
        }
        if (moovAt < 0) return "no index";
        byte[] moov = read(in, moovAt, moovSize, false).array(), lead, fresh;
        try {
            Sound s = new Sound(moov);
            byte[] first = read(in, s.firstAt, s.firstSize, false).array();
            lead = kept(folder, first);
            if (lead == null) return "no run-up packet kept for this sound";
            fresh = s.with(lead.length, length + 8);
        } catch (Unusual | IndexOutOfBoundsException | java.nio.BufferUnderflowException e) {
            return String.valueOf(e.getMessage());
        }
        ByteBuffer add = ByteBuffer.allocate(8 + lead.length + fresh.length);
        add.putInt(8 + lead.length).putInt(MDAT).put(lead).put(fresh).flip();
        try {
            write(out, length, add);
            out.force(true);
        } catch (IOException e) {
            out.truncate(length);
            throw e;
        }
        ByteBuffer free = ByteBuffer.allocate(4);
        free.putInt(FREE).flip();
        write(out, moovAt + 4, free);
        return null;
    }

    private static ByteBuffer read(FileChannel c, long at, int n, boolean less) throws IOException {
        ByteBuffer b = ByteBuffer.allocate(n);
        while (b.hasRemaining()) {
            int got = c.read(b, at + b.position());
            if (got < 0) {
                if (less) break;
                throw new IOException("the film ends at " + (at + b.position()));
            }
        }
        b.clear();
        return b;
    }

    private static void write(FileChannel c, long at, ByteBuffer b) throws IOException {
        while (b.hasRemaining()) at += c.write(b, at);
    }

    /** The film's one AAC track, and its index with a packet more in front. */
    private static final class Sound {
        final byte[] m;
        final ByteBuffer b;
        final Box moov, trak, tkhd, mdia, mdhd, minf, stbl, stts, stsz, stsc, stco;
        Box edts, sbgp;
        final long firstAt;
        final int firstSize, delta;
        final long movieScale, scale, mediaLong;

        Sound(byte[] moovBytes) throws IOException {
            m = moovBytes;
            b = ByteBuffer.wrap(m);
            moov = new Box(MOOV, 0, 8, m.length);
            if (b.getInt(0) == 1) throw new Unusual("a long index");
            Box found = null;
            for (Box t : in(moov)) if (t.type == TRAK && b.getInt(need(need(t, "mdia"), "hdlr").body + 8) == 0x736f756e) {
                if (found != null) throw new Unusual("two sounds");
                found = t;
            }
            if (found == null) throw new Unusual("no sound");
            trak = found;
            tkhd = need(trak, "tkhd");
            mdia = need(trak, "mdia");
            mdhd = need(mdia, "mdhd");
            minf = need(mdia, "minf");
            stbl = need(minf, "stbl");
            Box so = null, st = null, si = null, sc = null, sd = null;
            for (Box x : in(stbl)) {
                switch (name(x.type)) {
                    case "stsd": sd = x; break;
                    case "stts": st = x; break;
                    case "stsz": si = x; break;
                    case "stsc": sc = x; break;
                    case "stco": case "co64": so = x; break;
                    case "sbgp": if (sbgp != null) throw new Unusual("two sample groups"); sbgp = x; break;
                    case "sgpd": case "free": break;
                    default: throw new Unusual("a sound index with " + name(x.type));
                }
            }
            if (so == null || st == null || si == null || sc == null || sd == null) throw new Unusual("a sound index with parts missing");
            stts = st; stsz = si; stsc = sc; stco = so;
            int entry = sd.body + 8;   // version and flags, count
            if (b.getInt(sd.body + 4) != 1 || b.getInt(entry + 4) != 0x6d703461) throw new Unusual("a sound that is not AAC");
            int rate = b.getInt(entry + 8 + 24) >>> 16;
            Box mvhd = need(moov, "mvhd");
            movieScale = b.getInt(mvhd.body + (m[mvhd.body] == 1 ? 20 : 12)) & 0xffffffffL;
            boolean v1 = m[mdhd.body] == 1;
            scale = b.getInt(mdhd.body + (v1 ? 20 : 12)) & 0xffffffffL;
            mediaLong = v1 ? b.getLong(mdhd.body + 24) : b.getInt(mdhd.body + 16) & 0xffffffffL;
            if (rate <= 0 || movieScale <= 0 || scale <= 0 || OnTimeAudioEncoder.PACKET * scale % rate != 0) throw new Unusual("sound times of " + scale + " a second at " + rate + " Hz");
            delta = (int) (OnTimeAudioEncoder.PACKET * scale / rate);
            if (b.getInt(stsz.body + 4) != 0 || b.getInt(stsz.body + 8) < 1 || b.getInt(stco.body + 4) < 1 || b.getInt(stsc.body + 4) < 1 || b.getInt(stts.body + 4) < 1) throw new Unusual("an empty sound");
            // The note says how long to play: packets behind the sound's own length would no longer be heard.
            if (mediaLong < (b.getInt(stsz.body + 8) - 1L) * delta) throw new Unusual("last packets without a time of their own");
            firstSize = b.getInt(stsz.body + 12);
            firstAt = wide() ? b.getLong(stco.body + 8) : b.getInt(stco.body + 8) & 0xffffffffL;
            if (firstSize < 1 || firstSize > 1 << 16) throw new Unusual("a first packet of " + firstSize);
            for (Box x : in(trak)) if (x.type == type("edts")) edts = x;
            if (edts != null) {
                Box e = need(edts, "elst");
                boolean long_ = m[e.body] == 1;
                if (b.getInt(e.body + 4) != 1 || (long_ ? b.getLong(e.body + 16) : b.getInt(e.body + 12)) != 0) throw new Unusual("a sound that is already cut or moved");
            }
        }

        boolean wide() { return stco.type == type("co64"); }

        /** The whole index again, with a packet of {@code size} bytes at {@code at} as the sound's first. */
        byte[] with(int size, long at) throws IOException {
            if (!wide() && at > 0xffffffffL) throw new Unusual("a film too long for its index");
            ByteArrayOutputStream mv = new ByteArrayOutputStream(m.length + 128);
            for (Box x : in(moov)) if (x.at == trak.at) mv.write(trak(size, at)); else copy(mv, x);
            return box(MOOV, mv.toByteArray());
        }

        private byte[] trak(int size, long at) throws IOException {
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            // How long the sound is, in the film's own clock; rounded down, so the note never runs past the last packet.
            ByteBuffer e = ByteBuffer.allocate(8 + 28);
            e.putInt(28 + 8).putInt(type("elst")).putInt(0x01000000).putInt(1).putLong(mediaLong * movieScale / scale).putLong(delta).putInt(0x00010000);
            for (Box x : in(trak)) {
                if (x.type == type("edts")) continue;
                if (x.at == mdia.at) o.write(mdia(size, at)); else copy(o, x);
                if (x.at == tkhd.at) o.write(box(type("edts"), e.array()));
            }
            return box(TRAK, o.toByteArray());
        }

        private byte[] mdia(int size, long at) throws IOException {
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            for (Box x : in(mdia)) {
                if (x.at == mdhd.at) {
                    ByteBuffer h = piece(x);
                    if (m[mdhd.body] == 1) h.putLong(8 + 24, mediaLong + delta); else h.putInt(8 + 16, (int) (mediaLong + delta));
                    o.write(h.array());
                } else if (x.at == minf.at) {
                    ByteArrayOutputStream n = new ByteArrayOutputStream();
                    for (Box y : in(minf)) if (y.at == stbl.at) n.write(stbl(size, at)); else copy(n, y);
                    o.write(box(minf.type, n.toByteArray()));
                } else copy(o, x);
            }
            return box(mdia.type, o.toByteArray());
        }

        private byte[] stbl(int size, long at) throws IOException {
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            for (Box x : in(stbl)) {
                if (x.at == stts.at) {
                    boolean same = b.getInt(x.body + 12) == delta;
                    ByteBuffer n = table(x, 8, same ? 0 : 8, same ? 0 : 1);
                    if (same) n.putInt(16, n.getInt(16) + 1); else n.putInt(16, 1).putInt(20, delta);
                    o.write(n.array());
                } else if (x.at == stsz.at) {
                    ByteBuffer n = ByteBuffer.allocate(x.end - x.at + 4);
                    n.putInt(n.capacity()).put(m, x.at + 4, 12).putInt(b.getInt(x.body + 8) + 1).putInt(size).put(m, x.body + 12, x.end - x.body - 12);
                    o.write(n.array());
                } else if (x.at == stsc.at) {
                    ByteBuffer n = table(x, 8, 12, 1);
                    n.putInt(16, 1).putInt(20, 1).putInt(24, b.getInt(x.body + 16));
                    for (int i = 28; i + 12 <= n.capacity(); i += 12) n.putInt(i, n.getInt(i) + 1);
                    o.write(n.array());
                } else if (x.at == stco.at) {
                    ByteBuffer n = table(x, 8, wide() ? 8 : 4, 1);
                    if (wide()) n.putLong(16, at); else n.putInt(16, (int) at);
                    o.write(n.array());
                } else if (sbgp != null && x.at == sbgp.at) {
                    ByteBuffer n = piece(x);
                    int count = 8 + 4 + 4 + (m[x.body] == 1 ? 4 : 0);
                    if (n.getInt(count) < 1) throw new Unusual("an empty sample group");
                    n.putInt(count + 4, n.getInt(count + 4) + 1);
                    o.write(n.array());
                } else copy(o, x);
            }
            return box(stbl.type, o.toByteArray());
        }

        /** A counted table with {@code room} free bytes before its first entry and {@code more} entries more. */
        private ByteBuffer table(Box x, int head, int room, int more) {
            ByteBuffer n = ByteBuffer.allocate(x.end - x.at + room);
            n.putInt(n.capacity()).put(m, x.at + 4, 4 + head);
            n.putInt(12, b.getInt(x.body + 4) + more);
            n.position(8 + head + room);
            n.put(m, x.body + head, x.end - x.body - head);
            return n;
        }

        private ByteBuffer piece(Box x) { return ByteBuffer.wrap(java.util.Arrays.copyOfRange(m, x.at, x.end)); }

        private void copy(ByteArrayOutputStream o, Box x) { o.write(m, x.at, x.end - x.at); }

        private Box need(Box in, String name) throws IOException {
            for (Box x : in(in)) if (x.type == type(name)) return x;
            throw new Unusual("no " + name);
        }

        private List<Box> in(Box p) throws IOException {
            List<Box> l = new ArrayList<>();
            for (int at = p.body; at + 8 <= p.end; ) {
                int size = b.getInt(at);
                if (size < 8 || size > p.end - at) throw new Unusual("a box that does not fit in " + name(p.type));
                l.add(new Box(b.getInt(at + 4), at, at + 8, at + size));
                at += size;
            }
            return l;
        }
    }

    private static byte[] box(int type, byte[] body) {
        return ByteBuffer.allocate(8 + body.length).putInt(8 + body.length).putInt(type).put(body).array();
    }

    private static int type(String s) { return ByteBuffer.wrap(s.getBytes(StandardCharsets.ISO_8859_1)).getInt(); }

    private static String name(int type) { return new String(ByteBuffer.allocate(4).putInt(type).array(), StandardCharsets.ISO_8859_1); }
}
