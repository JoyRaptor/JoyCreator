package com.fadcam.media;

import java.io.File;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * CAP-oldsound: a film in parts, read from its own lists and by no reader. Android's own reader found no sound at all in a film whose
 * first two parts had pictures and no sound, though every piece of it was in the file.
 */
public final class FilmParts {
    /** By track, in the order of the file: when each piece is, in microseconds. */
    public final List<List<Long>> times = new ArrayList<>();
    /** So many parts, and so many of the first ones, have pictures and no sound. */
    public int parts, soundless, soundlessFirst;
    /** So many of the first parts have sound and no picture: sound went in before the picture the film begins with. */
    public int picturelessFirst;
    /** How far the sound lies behind the picture where a part ends, in ms: the middle one and the worst. */
    public long usualLate, worstLate;
    private final List<Long> clocks = new ArrayList<>(), late = new ArrayList<>();
    private final StringBuilder said = new StringBuilder();
    private int picture = -1, sound = -1, track;
    private long at, lastPicture = -1, lastSound = -1;
    private int pictures, sounds;

    public static FilmParts of(File f) throws Exception {
        FilmParts p = new FilmParts();
        ByteBuffer in = ByteBuffer.wrap(Files.readAllBytes(f.toPath()));
        p.boxes(in, 0, in.limit());
        Collections.sort(p.late);
        if (!p.late.isEmpty()) {
            p.usualLate = p.late.get(p.late.size() / 2);
            p.worstLate = p.late.get(p.late.size() - 1);
        }
        return p;
    }

    public boolean hasSound() { return sound >= 0; }

    @Override public String toString() {
        return String.format(Locale.US, "%d parts, %d without sound, %d of them first; sound behind its picture usually %d ms, at worst %d ms; sounds+pictures:%s",
                parts, soundless, soundlessFirst, usualLate, worstLate, said);
    }

    private void boxes(ByteBuffer in, int from, int end) {
        for (int i = from; i + 8 <= end; ) {
            int length = in.getInt(i), v = i + 8;
            if (length < 8 || length > end - i) throw new AssertionError("a box of " + length + " bytes at " + i);
            switch (name(in, i + 4)) {
                case "moov": case "mdia": case "traf": boxes(in, v, i + length); break;
                case "trak":
                    track = times.size();
                    times.add(new ArrayList<>());
                    boxes(in, v, i + length);
                    break;
                case "mdhd": clocks.add(in.getInt(v + (in.get(v) == 1 ? 20 : 12)) & 0xFFFFFFFFL); break;
                case "hdlr":
                    if (name(in, v + 8).equals("vide")) picture = track;
                    if (name(in, v + 8).equals("soun")) sound = track;
                    break;
                case "moof":
                    pictures = sounds = 0;
                    boxes(in, v, i + length);
                    part();
                    break;
                case "tfhd": track = in.getInt(v + 4) - 1; break;       // the writer numbers its tracks 1, 2
                case "tfdt": at = in.get(v) == 1 ? in.getLong(v + 4) : in.getInt(v + 4) & 0xFFFFFFFFL; break;
                case "trun": run(in, v); break;
                default:
            }
            i += length;
        }
    }

    private void run(ByteBuffer in, int v) {
        int flags = in.getInt(v) & 0xFFFFFF, n = in.getInt(v + 4), p = v + 8 + ((flags & 1) != 0 ? 4 : 0) + ((flags & 4) != 0 ? 4 : 0);
        if ((flags & 0x100) == 0) throw new AssertionError("a part that does not say how long its pieces are");
        for (int k = 0; k < n; k++, p += 4 * Integer.bitCount(flags & 0xF00)) {
            long us = at * 1_000_000L / clocks.get(track);
            times.get(track).add(us);
            if (track == picture) lastPicture = Math.max(lastPicture, us); else lastSound = Math.max(lastSound, us);
            at += in.getInt(p) & 0xFFFFFFFFL;
        }
        if (track == picture) pictures += n; else sounds += n;
    }

    private void part() {
        parts++;
        said.append(' ').append(sounds).append('+').append(pictures);
        if (pictures == 0 && picturelessFirst == parts - 1) picturelessFirst++;
        if (sound < 0 || pictures == 0) return;
        late.add(Math.max(0, lastPicture - Math.max(0, lastSound)) / 1000);
        if (sounds > 0) return;
        if (soundless++ == parts - 1) soundlessFirst++;
    }

    private static String name(ByteBuffer in, int i) { return "" + (char) in.get(i) + (char) in.get(i + 1) + (char) in.get(i + 2) + (char) in.get(i + 3); }
}