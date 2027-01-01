package com.fadcam.services;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.nio.file.Files;

/**
 * CAP-shortlost: which file of a take without a counted picture may go ({@link WhatIsIn}). It was deleted unread, and films
 * went with it. Given films as arguments, it prints what it reads in each instead.
 */
public final class WhatIsInTest {
    static int pass, fail;
    static final int PICTURE = 1, SOUND = 2, RATE = 48_000;

    static void check(boolean ok, String what) {
        System.out.println((ok ? "PASS  " : "FAIL  ") + what);
        if (ok) pass++; else fail++;
    }

    public static void main(String[] files) throws Exception {
        if (files.length > 0) {
            for (String f : files) try (FileInputStream in = new FileInputStream(f)) {
                WhatIsIn w = WhatIsIn.of(in.getChannel());
                System.out.println(new File(f).getName() + ": " + (w.sure ? "read" : "IN DOUBT") + ", picture " + w.picture + ", sound " + w.sound + " s");
            }
            return;
        }
        byte[] open = opening(true, true);
        goes("an empty file", new byte[0]);
        goes("only the opening of a film", open);
        goes("half a second of sound, no picture", open, piece(SOUND, 0, 24));
        goes("a second of sound in all, in two pieces", open, piece(SOUND, 0, 23), piece(SOUND, 23, 23));
        goes("a picture track with nothing in it", open, piece(PICTURE, 0, 0), piece(SOUND, 0, 10));
        goes("no picture track at all", opening(false, true), piece(SOUND, 0, 10));

        stays("one picture", open, piece(PICTURE, 0, 1));
        stays("one picture behind some sound", open, piece(SOUND, 0, 11), piece(PICTURE, 0, 1));
        stays("one picture and no sound track", opening(true, false), piece(PICTURE, 0, 1));
        stays("more than a second of sound", open, piece(SOUND, 0, 24), piece(SOUND, 24, 24));
        stays("a little sound at the beginning and a little far on", open, piece(SOUND, 0, 2), piece(SOUND, 400, 2));
        stays("an ordinary film with a picture", box("ftyp", new byte[8]), box("moov", listed(PICTURE, "vide", 1, 1000)), box("mdat", new byte[9]));
        stays("an ordinary film with long sound", box("ftyp", new byte[8]), box("moov", listed(SOUND, "soun", 60, 1024)), box("mdat", new byte[9]));
        goes("an ordinary film with a little sound", box("ftyp", new byte[8]), box("moov", listed(SOUND, "soun", 20, 1024)), box("mdat", new byte[9]));

        surely(true, "fifteen seconds of sound", open, piece(SOUND, 0, 703));
        surely(true, "an empty file", new byte[0]);
        surely(false, "one picture behind long sound", open, piece(SOUND, 0, 703), piece(PICTURE, 0, 1));
        surely(false, "cut off in the sound", cut(join(open, piece(SOUND, 0, 703)), 20));
        surely(false, "a box nobody knows", open, box("what", new byte[40]));

        // In doubt it stays.
        stays("cut off in a piece's list", cut(join(open, piece(SOUND, 0, 10)), 530));
        stays("cut off in the sound itself", cut(join(open, piece(SOUND, 0, 10)), 20));
        stays("cut off in the opening", cut(open, 30));
        stays("a tail too short to read", open, new byte[]{0, 0, 9});
        stays("a box nobody knows", open, box("what", new byte[40]));
        stays("a piece of a track nobody announced", open, piece(7, 0, 4));
        stays("a piece whose list says nothing", open, box("moof", box("traf")));
        stays("a piece that is all zeros", open, box("moof", new byte[60]));
        stays("a piece with more in its list than there is room for", open, box("moof", box("traf", box("tfhd", i(0), i(SOUND)), box("trun", i(0x100), i(90_000)))));
        stays("a track that is neither picture nor sound", box("moov", track(9, "meta")), piece(9, 0, 2));
        stays("no video at all", "not a video at all, whatever its name says".getBytes());

        System.out.println(pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }

    static void goes(String what, byte[]... film) throws IOException { check(may(film), "goes:  " + what); }

    static void stays(String what, byte[]... film) throws IOException { check(!may(film), "stays: " + what); }

    static void surely(boolean none, String what, byte[]... film) throws IOException {
        check(ask(WhatIsIn::surelyNoPicture, film) == none, (none ? "surely no picture: " : "not sure: ") + what);
    }

    interface Question { boolean of(java.nio.channels.FileChannel in) throws IOException; }

    static boolean may(byte[]... film) throws IOException { return ask(WhatIsIn::nothingWorthKeeping, film); }

    static boolean ask(Question q, byte[]... film) throws IOException {
        File f = File.createTempFile("what-is-in", ".mp4");
        try {
            Files.write(f.toPath(), join(film));
            try (FileInputStream in = new FileInputStream(f)) { return q.of(in.getChannel()); }
        } finally {
            f.delete();
        }
    }

    // ---- films made by hand, written piece by piece as the recorders do

    static byte[] opening(boolean picture, boolean sound) throws IOException {
        byte[] none = {};
        return join(box("ftyp", new byte[20]), box("moov", box("mvhd", new byte[100]),
                picture ? track(PICTURE, "vide") : none, sound ? track(SOUND, "soun") : none,
                box("mvex", picture ? trex(PICTURE) : none, sound ? trex(SOUND) : none)));
    }

    static byte[] track(int id, String kind, byte[]... lists) throws IOException {
        return box("trak", box("tkhd", i(0), i(0), i(0), i(id), new byte[64]),
                box("mdia", box("mdhd", i(0), i(0), i(0), i(RATE), i(0), i(0)), box("hdlr", i(0), i(0), kind.getBytes(), new byte[13]),
                        box("minf", box("stbl", join(lists)))));
    }

    static byte[] listed(int id, String kind, int pieces, int length) throws IOException {
        return track(id, kind, box("stts", i(0), i(1), i(pieces), i(length)), box("stsz", i(0), i(0), i(pieces), new byte[4 * pieces]));
    }

    static byte[] trex(int id) throws IOException { return box("trex", i(0), i(id), i(1), i(0), i(0), i(0)); }

    /** So many pieces of 1024 steps, beginning at the piece of that number. */
    static byte[] piece(int id, int from, int n) throws IOException {
        byte[][] each = new byte[n][];
        for (int k = 0; k < n; k++) each[k] = join(i(1024), i(50));
        return join(box("moof", box("mfhd", i(0), i(1)), box("traf", box("tfhd", i(0x020000), i(id)), box("tfdt", i(0x01000000), i(0), i(from * 1024)),
                box("trun", i(0x301), i(n), i(0), join(each)))), box("mdat", new byte[50 * n]));
    }

    static byte[] cut(byte[] all, int off) { return java.util.Arrays.copyOf(all, all.length - off); }

    static byte[] i(int n) { return new byte[]{(byte) (n >> 24), (byte) (n >> 16), (byte) (n >> 8), (byte) n}; }

    static byte[] box(String type, byte[]... in) throws IOException {
        byte[] inside = join(in);
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        DataOutputStream d = new DataOutputStream(b);
        d.writeInt(8 + inside.length);
        d.writeBytes(type);
        d.write(inside);
        return b.toByteArray();
    }

    static byte[] join(byte[]... all) throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        for (byte[] a : all) b.write(a);
        return b.toByteArray();
    }
}
