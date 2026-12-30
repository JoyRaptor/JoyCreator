package com.fadcam.ui.faditor.audio.live;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Random;

/**
 * AUD-live: the preview's sound lanes stay with the film, on a made-up phone: decoders that take a while to start, a film that
 * begins late, stalls and steps at its cuts, places reported 50 ms apart and never quite on time, edits while it plays.
 * Every sample says which moment of the film it belongs to, so what is heard can be compared with where the film is.
 */
public final class LiveLanesTest {
    static final int SR = LaneMixer.RATE;
    static int pass, fail;
    static void check(boolean ok, String what) { System.out.println((ok ? "PASS  " : "FAIL  ") + what); if (ok) pass++; else fail++; }

    static final double UNIT = 1.0 / (1 << 20);

    /** The few milliseconds at a join, as FilePieceSound asks for them, block by block, and as the export's step does. */
    static void joins() {
        long length = SR * 3L;
        double off = 0, step = 0;
        float before = 0;
        boolean asked = true;
        for (long at = 0; at < length + 960; at += 480) {
            boolean t = com.fadcam.ui.faditor.sound.JoinRamp.touches(at, 480, SR, 8, 8, length);
            for (int i = 0; i < 480; i++) {
                float g = com.fadcam.ui.faditor.sound.JoinRamp.at(at + i, SR, 8, 8, length);
                if (!t) asked &= g == 1f;
                if (at + i < length) {
                    off = Math.max(off, Math.abs(g - com.fadcam.ui.faditor.sound.JoinRamp.gain(at + i, SR, 8, 8, 3000)));
                    step = Math.max(step, Math.abs(g - before));
                    before = g;
                }
            }
        }
        check(off < 1e-6 && asked, "the preview's soft joins are the export's, and only the blocks at a join are touched");
        check(step < 0.003 && before < 0.003, "they rise and fall without a step (" + step + ")");
        check(com.fadcam.ui.faditor.sound.JoinRamp.at(0, SR, 0, 0, length) == 1f && com.fadcam.ui.faditor.sound.JoinRamp.at(length - 1, SR, 0, 0, length) == 1f, "a plain split is left alone");
        check(com.fadcam.ui.faditor.sound.JoinRamp.at(length + 5, SR, 8, 8, length) == 1f, "a sound carried on past its end for a moment, while another is opened, is not silenced");
    }

    /** A phone: its time, its decoders, and how many are open. */
    static final class Phone {
        long now;
        int open, most, opened;
        final long startNs, perSecondNs;   // to open a decoder; to decode a second of sound
        final int keeps;                   // frames a reader holds
        /** A lane's next piece carries on where the one before ended, with the reader that has just read that (SourceRun). */
        boolean runsOn;
        final java.util.Set<String> ended = new java.util.HashSet<>();
        Phone(long startMs, long perSecondMs, int keepsMs) { startNs = startMs * 1_000_000; perSecondNs = perSecondMs * 1_000_000; keeps = keepsMs * SR / 1000; }

        class Sound implements PieceSound {
            LanePiece p;
            final long origin;   // where what it is made of begins
            final long from, born = now, startNs;
            long read, taken;
            boolean decoder = true;
            Sound(LanePiece p, long skip) { this.p = p; origin = p.start - p.from; from = skip; opened++; most = Math.max(most, ++open); startNs = runsOn && ended.remove(p.line + p.start) ? 0 : Phone.this.startNs; }
            void run() {   // what has been decoded by now
                long can = now - born < startNs ? 0 : (long) ((now - born - startNs) * (double) SR / perSecondNs);
                read = Math.max(read, Math.min(Math.min(can, taken + keeps), p.end() - origin - from));
                if (decoder && read >= p.end() - origin - from) { decoder = false; open--; ended.add(p.line + p.end()); }
            }
            @Override public int add(float[] into, int at, int frames) {
                run();
                if (taken >= p.end() - origin - from) return -1;
                int n = (int) Math.min(frames, read - taken);
                for (int i = 0; i < n; i++) {
                    float v = (float) ((origin + from + taken + i) * UNIT);
                    into[(at + i) * 2] += v;
                    into[(at + i) * 2 + 1] += (float) UNIT * 1000;   // how many sounds are heard
                }
                taken += n;
                return n;
            }
            @Override public int skip(int frames) { run(); if (taken >= p.end() - origin - from) return -1; int n = (int) Math.min(frames, read - taken); taken += n; return n; }
            @Override public boolean has(int frames) { run(); return read - taken >= Math.min(frames, p.end() - origin - from - taken); }
            @Override public boolean reading() { run(); return decoder; }
            @Override public void belongsTo(LanePiece now) { p = now; }
            @Override public void close() { if (decoder) { decoder = false; open--; } }
        }
    }

    interface Film { double at(double s); }   // where the film is heard at a time, in seconds; NaN: not playing

    static final class Heard {
        double worst, worstLate, lastGap;
        final StringBuilder gaps = new StringBuilder();
        long silent, wrong, blocks;
        int jumps, most, opened;
        long missed, later, laterGood;
        final List<Double> off = new ArrayList<>();
        double within(double ms) { long n = 0; for (double d : off) if (Math.abs(d) <= ms) n++; return off.isEmpty() ? 0 : 100.0 * n / off.size(); }
    }

    interface Edit { void at(double s, LaneMixer m); }

    /** How late a place is told, at most, in ns. */
    static int told = 3_000_000;

    /** Plays {@code pieces} under {@code film} for {@code seconds}; {@code lanes} sounds are always due. */
    static Heard play(List<LanePiece> pieces, int lanes, Film film, double seconds, Phone ph, Edit edit, int seed, double guessMs) { return play(pieces, lanes, film, seconds, ph, edit, seed, guessMs, 1); }

    /** @param rested how long the editor stood open before Play, in seconds */
    static Heard play(List<LanePiece> pieces, int lanes, Film film, double seconds, Phone ph, Edit edit, int seed, double guessMs, int rested) {
        LaneMixer m = new LaneMixer(new PieceSound.Opener() {
            @Override public PieceSound open(LanePiece p, long skip) { return ph.new Sound(p, skip); }
            @Override public int takes(LanePiece before, LanePiece p) { return ph.runsOn && before != null && before.end() == p.start && before.line.equals(p.line) ? 0 : (int) (ph.startNs * SR / 1_000_000_000L); }
        });
        LaneFollower f = new LaneFollower(m);
        FilmClock clock = new FilmClock();
        Heard h = new Heard();
        Random r = new Random(seed);
        m.setPieces(pieces);
        // the playhead has rested here for a second, as in an editor that is looked at; then Play is pressed
        m.seek(Math.round(film.at(0) * SR));
        for (int i = 0; i < 50 * rested; i++) { m.ready(SR / 5); ph.now += 20_000_000; }
        long wait = 0;
        while (!m.ready(SR / 5) && wait < 400) { ph.now += 5_000_000; wait += 5; }
        long t0 = ph.now, latency = 90_000_000;
        clock.expect(t0 + Math.round(guessMs * 1e6), Math.round(film.at(0) * SR));
        long tick = t0 + 30_000_000;
        float[] out = new float[480 * 2];
        for (long b = 0; b * 480 < seconds * SR; b++) {
            ph.now = t0 + b * 10_000_000;
            while (tick <= ph.now) {
                double s = (tick - t0) / 1e9, at = film.at(s);
                if (!Double.isNaN(at)) clock.seen(tick + r.nextInt(told), Math.round(Math.floor(at * 1000) / 1000 * SR));
                tick += 50_000_000 + r.nextInt(6_000_000);
            }
            if (edit != null) edit.at((ph.now - t0) / 1e9, m);
            long heard = ph.now + latency;
            f.next(out, 480, clock.at(heard));
            double s = (heard - t0) / 1e9;
            for (int i = 40; i < 480; i += 80) {
                double at = film.at(s + i / 48000.0);
                if (Double.isNaN(at)) continue;
                double n = out[i * 2 + 1] / (UNIT * 1000);
                if (b == 0) continue;   // the sound comes in over 5 ms
                h.blocks++;
                if (n < lanes - 0.5) { if (n < 0.05 || n < lanes - 0.99) { h.silent++; if (h.gaps.length() < 200 && (h.gaps.length() == 0 || s - h.lastGap > 0.05)) h.gaps.append(String.format(Locale.US, " %.2f", s)); h.lastGap = s; } continue; }
                double mine = out[i * 2] / UNIT / n / SR, off = (mine - at) * 1000;
                h.off.add(off);
                if (s > 2) { h.later++; if (Math.abs(off) <= 20) h.laterGood++; }
                if (Math.abs(off) > Math.abs(h.worst)) { h.worst = off; h.worstLate = s; }
            }
        }
        h.jumps = f.jumps();
        h.most = ph.most;
        h.opened = ph.opened;
        h.missed = m.missed();
        m.close();
        return h;
    }

    /** The sources here all start with the film, so a lane's line is its name. */
    static LanePiece piece(String key, long start, long length, Object what) { return new LanePiece(key, key.replaceAll("p.*", ""), start, length, what); }

    static List<LanePiece> lanes(int lanes, int each, double seconds, boolean together, int seed) {
        List<LanePiece> all = new ArrayList<>();
        Random r = new Random(seed);
        double[] w = null;
        for (int l = 0; l < lanes; l++) {
            if (w == null || !together) { w = new double[each]; double sum = 0; for (int i = 0; i < each; i++) sum += w[i] = 0.6 + 0.8 * r.nextDouble(); for (int i = 0; i < each; i++) w[i] /= sum; }
            double at = 0;
            for (int i = 0; i < each; i++) {
                long a = Math.round(at * seconds * SR), b = Math.round((at += w[i]) * seconds * SR);
                all.add(piece("l" + l + "p" + i, a, b - a, null));
            }
        }
        return all;
    }

    static String say(Heard h) {
        return String.format(Locale.US, "%.1f%% within 20 ms, worst %+.1f at %.1f s, silent %d of %d places%s, %d put right at once, %d decoders at most", h.within(20), h.worst, h.worstLate, h.silent, h.blocks, h.silent > 0 ? " (from" + h.gaps + " s)" : "", h.jumps, h.most);
    }

    static boolean good(Heard h, double silentPart) { return h.within(20) > 99.5 && h.silent <= h.blocks * silentPart; }

    static Film late(double start, double by) { return s -> start + Math.max(0, s - by); }

    /** Preview in step: which way a project is played. */
    static void whichWay() {
        String auto = LaneWay.AUTOMATIC, on = LaneWay.ON, off = LaneWay.OFF;
        check(!LaneWay.inStep(auto, LaneWay.MANY, false, false) && LaneWay.inStep(auto, LaneWay.MANY + 1, false, false),
                "automatic: as it was up to " + LaneWay.MANY + " sounds, in step above");
        check(LaneWay.inStep(auto, 2, true, false), "automatic: in step once the phone refused an output");
        check(LaneWay.inStep(on, 1, false, false) && !LaneWay.inStep(off, LaneWay.MOST, true, false), "on and off mean it");
        check(LaneWay.inStep(off, LaneWay.MOST + 1, false, false), "off, with more pieces than fit in memory one player each: the mix");
        long[][] talk = new long[317][];
        for (int i = 0; i < talk.length; i++) talk[i] = new long[]{i * 3000L, i * 3000L + 2500};
        boolean[] near = LaneWay.near(talk, 300_000);
        int players = 0;
        for (boolean b : near) if (b) players++;
        check(players == LaneWay.MOST && near[99] && near[100] && near[120] && !near[0] && !near[316], "a talk in 317 pieces: a player for the ones around the playhead only");
        near = LaneWay.near(new long[][]{{0, 9}, {500_000, 500_009}}, 0);
        check(near[0] && near[1], "a few pieces: a player for each, however far");
        check(!LaneWay.inStep(auto, 500, true, true) && !LaneWay.inStep(on, 500, false, true), "where it failed, the way it was, whatever is set");
    }

    public static void main(String[] a) {
        whichWay();
        Heard h = play(lanes(2, 1, 60, true, 1), 2, late(0, 0.06), 50, new Phone(60, 40, 500), null, 1, 60);
        check(good(h, 0) && h.jumps == 0, "two whole lanes: " + say(h));
        h = play(lanes(4, 25, 13, true, 2), 4, late(0, 0.06), 12, new Phone(60, 40, 500), null, 2, 60);
        check(good(h, 0) && h.most <= 8, "25 pieces on each of four lanes, all cut at the same places: " + say(h));
        h = play(lanes(4, 25, 13, false, 3), 4, late(0, 0.06), 12, new Phone(60, 40, 500), null, 3, 60);
        check(good(h, 0) && h.most <= 8, "25 pieces on each of four lanes, cut anywhere: " + say(h));
        h = play(lanes(6, 200, 130, false, 4), 6, late(0, 0.06), 120, new Phone(120, 90, 500), null, 4, 60);
        check(good(h, 0.001) && h.most <= 8, "200 pieces on each of six lanes, on a slow phone: " + say(h));
        // the 2 GB emulator of 12-23: 2.4 s to open a file, but a lane cut into touching pieces is one recording, and runs on
        Phone slow = new Phone(2_400, 60, 500);
        slow.runsOn = true;
        h = play(lanes(4, 25, 13, false, 15), 4, late(0, 0.06), 12, slow, null, 15, 60, 8);
        check(h.within(20) > 99 && h.silent < h.blocks * 0.02, "a phone that needs 2.4 s to open a file, four lanes of 25 touching pieces: " + say(h));
        // four lanes of music and talk from deep inside a long MP3, all changing within two seconds: 2.7 s to get there (Note 9, 12-24)
        List<LanePiece> deep = new ArrayList<>();
        for (int l = 0; l < 4; l++) for (int i = 0; i < 5; i++) {
            long from = i == 0 ? 0 : Math.round((i * 12 + l * 0.5) * SR), to = Math.round((i == 4 ? 60 : (i + 1) * 12 + l * 0.5) * SR);
            deep.add(piece("l" + l + "p" + i, from, to - from, null));
        }
        h = play(deep, 4, late(0, 0.06), 55, new Phone(2_700, 40, 1_100), null, 21, 60, 8);
        check(h.within(20) > 99.5 && h.silent == 0 && h.missed == 0 && h.most <= LaneMixer.AT_ONCE, "four lanes that change within two seconds, 2.7 s to open each: " + say(h) + ", missed " + h.missed * 1000 / SR + " ms");
        OpeningTime o = new OpeningTime();
        for (int i = 0; i < 9; i++) o.took("a.m4a", 0, 60);
        o.took("long.mp3", 900_000, 2_700);
        o.took("a.m4a", 900_000, 70);
        check(Math.abs(o.of("long.mp3", 900_000) - 2_700) < 5 && o.of("long.mp3", 0) < 90 && o.of("long.mp3", 300_000) < 1_100 && o.of("a.m4a", 900_000) < 90 && o.of("new.mp3", 900_000) < 90,
                "what a sound takes to open is learnt for each file and how deep it begins");
        o.took("long.mp3", 900_000, 60_000);
        check(o.of("long.mp3", 1_200_000) <= 6_000, "  and a phone that stalls once does not make it wait for ever");
        // a phone that needs half a second to open a file, and pieces hardly longer: two at once, and nothing is lost
        h = play(lanes(3, 25, 13, false, 12), 3, late(0, 0.06), 12, new Phone(450, 60, 500), null, 12, 60);
        check(h.within(20) > 99 && h.silent < h.blocks * 0.02 && h.most <= LaneMixer.AT_ONCE, "a very slow phone, 25 pieces from all over on each of three lanes: " + say(h));
        h = play(lanes(3, 25, 13, false, 5), 3, late(0, 0.21), 12, new Phone(60, 40, 500), null, 5, 60);
        check(h.within(20) > 97 && h.silent < h.blocks * 0.03, "a film that starts 150 ms later than ever before: " + say(h));
        told = 60_000_000;
        h = play(lanes(3, 25, 13, false, 13), 3, late(0, 0.06), 12, new Phone(60, 40, 500), null, 13, 60);
        told = 3_000_000;
        check(h.within(55.5) == 100 && h.laterGood > h.later * 0.99 && h.silent == 0 && h.jumps <= 5, String.format(Locale.US, "a busy editor that tells the film's place up to 60 ms late: %.1f%% within 20 ms after the first two seconds; in all %s", 100.0 * h.laterGood / h.later, say(h)));
        // the film steps up to 20 ms at every cut, as its player does
        double[] step = new double[40];
        Random r = new Random(9);
        for (int i = 1; i < step.length; i++) step[i] = step[i - 1] + (r.nextDouble() - 0.5) * 0.030;
        Film stepping = s -> { double t = Math.max(0, s - 0.06); return t + step[Math.min(39, (int) (t / 0.5))]; };
        h = play(lanes(4, 25, 14, false, 6), 4, stepping, 12, new Phone(60, 40, 500), null, 6, 60);
        check(h.within(20) > 93 && h.within(35) > 99.5 && h.silent == 0, String.format(Locale.US, "a film that steps up to 15 ms at each of its cuts: %s, %.1f%% within 35 ms", say(h), h.within(35)));
        // the film's player stops for 0.15 s at every one of its cuts (Note 9, 12-23): the lanes can only be told of it
        for (double every : new double[]{0.5, 3}) {
            Film stops = s -> { double t = Math.max(0, s - 0.06), round = every + 0.15; long n = (long) (t / round); return n * every + Math.min(every, t - n * round); };
            h = play(lanes(3, 25, 16, false, 14), 3, stops, 14, new Phone(60, 40, 500), null, 14, 60);
            check(h.within(20) > (every > 1 ? 88 : 45) && h.within(200) == 100, String.format(Locale.US, "a film that stops 0.15 s at each cut, every %.1f s: %s", every, say(h)));
        }
        // it stands still for a second in the middle (buffering)
        Film stall = s -> { double t = Math.max(0, s - 0.06); return t < 5 ? t : t < 6 ? 5 : t - 1; };
        h = play(lanes(3, 25, 13, false, 7), 3, stall, 12, new Phone(60, 40, 500), null, 7, 60);
        check(h.off.size() > h.blocks * 0.88 && Math.abs(h.off.get(h.off.size() - 1)) < 5, "the film stands still for a second: the lanes wait and go on with it, " + say(h));
        // someone jumps to another place while it plays
        Film jump = s -> { double t = Math.max(0, s - 0.06); return t < 4 ? t : t + 20; };
        h = play(lanes(3, 60, 60, false, 8), 3, jump, 10, new Phone(60, 40, 500), null, 8, 60);
        check(h.within(20) > 96 && h.silent < h.blocks * 0.05, "a jump of 20 s while playing: " + say(h));
        // edits while playing: one lane is cut at the playhead again and again, the others must not notice
        List<LanePiece> start = lanes(3, 6, 40, false, 9);
        List<LanePiece> now = new ArrayList<>(start);
        int[] cuts = {0};
        Phone ph = new Phone(60, 40, 500);
        h = play(start, 3, late(0, 0.06), 30, ph, (s, m) -> {
            if (cuts[0] >= 12 || s < 2 + cuts[0] * 2) return;
            cuts[0]++;
            long cut = Math.round((s + 0.8) * SR);
            for (LanePiece p : new ArrayList<>(now)) if (p.key.startsWith("l0") && p.start < cut && p.end() > cut) {
                now.remove(p);
                now.add(piece(p.key, p.start, cut - p.start, null));
                now.add(piece(p.key + "b" + cuts[0], cut, p.end() - cut, null));
            }
            m.setPieces(now);
        }, 9, 60);
        check(h.within(20) > 99 && h.silent == 0, "twelve cuts made while it plays, not a moment of silence: " + say(h));
        check(h.opened <= 18 + 12 * 2 + 2, "  only what was cut is read again (" + h.opened + " pieces opened)");
        // cut right at the playhead, as the editor does it: two new clips for the one that sounds, the second must go on at once
        List<LanePiece> two = new ArrayList<>(lanes(2, 2, 30, false, 11));
        int[] at = {0};
        ph = new Phone(120, 90, 500);
        h = play(new ArrayList<>(two), 2, late(0, 0.06), 20, ph, (s, m) -> {
            if (at[0] >= 8 || s < 1.5 + at[0] * 2) return;
            at[0]++;
            long cut = Math.round((s + 0.03) * SR);
            for (LanePiece p : new ArrayList<>(two)) if (p.start < cut && p.end() > cut && p.key.startsWith("l0")) {
                two.remove(p);
                two.add(piece("l0pleft" + at[0], p.start, cut - p.start, "left"));
                two.add(piece("l0pright" + at[0], cut, p.end() - cut, "right"));
            }
            m.setPieces(two);
        }, 11, 60);
        check(h.within(20) == 100 && h.silent == 0, "cut at the playhead eight times while it plays, on a slow phone: " + say(h));
        // a piece that is sounding is trimmed longer, then shorter, then Undo and Undo
        List<LanePiece> shorter = List.of(piece("x", 0, 6L * SR, "short"), piece("y", 0, 20L * SR, null)), longer = List.of(piece("x", 0, 9L * SR, "long"), piece("y", 0, 20L * SR, null));
        int[] step2 = {0};
        ph = new Phone(60, 40, 500);
        h = play(shorter, 1, late(0, 0.06), 8, ph, (s, m) -> {
            if (step2[0] < 4 && s > 1 + step2[0]) m.setPieces(step2[0]++ % 2 == 0 ? longer : shorter);
            if (step2[0] == 4 && s > 5) { m.setPieces(longer); step2[0]++; }
        }, 10, 60);
        check(h.within(20) == 100 && h.silent == 0 && h.opened <= 6, "a sounding piece made longer, shorter, longer: it goes on, " + say(h) + ", " + h.opened + " opened");
        // one piece fails to be read: the rest plays on
        LaneMixer m = new LaneMixer((p, skip) -> p.key.equals("bad") ? new PieceSound() {
            @Override public int add(float[] i, int at, int n) { return -1; }
            @Override public int skip(int n) { return -1; }
            @Override public boolean has(int n) { return true; }
            @Override public boolean reading() { return false; }
            @Override public void close() { }
        } : new Phone(0, 1, 500).new Sound(p, skip) { @Override void run() { read = p.length; decoder = false; } });
        m.setPieces(List.of(piece("bad", 0, SR, null), piece("good", 0, SR, null)));
        float[] out = new float[960];
        m.mix(out, 480);
        check(Math.abs(out[401] / (UNIT * 1000) - 1) < 1e-3 && m.missed() == 0, "a sound that cannot be read leaves the others playing");
        joins();
        System.out.println("LiveLanesTest: " + pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
