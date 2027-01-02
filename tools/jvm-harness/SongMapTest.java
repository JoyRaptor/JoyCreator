package com.fadcam.vislab.audio;

import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.HashMap;
import java.util.Map;

/** The map of a song and its picture (Northern Highway): the same on the phone as in the pilot, live as in Studio. */
public final class SongMapTest {
    private static int bad;
    private static final Map<String, double[]> want = new HashMap<>();

    private static void check(String what, boolean ok) {
        System.out.println((ok ? "ok   " : "FAIL ") + what);
        if (!ok) bad++;
    }

    private static final int[][] PASSAGE = {{0, 0}, {30, 1}, {60, 0}, {85, 2}, {120, 1}};

    /** songmap_parity.mjs's at(n). */
    private static Features at(int n) {
        double t = n / 60.0;
        int kind = 0;
        for (int[] p : PASSAGE) if (t >= p[0]) kind = p[1];
        int beat = n % 30;
        double big = kind == 2 ? 1 : kind == 1 ? 0.7 : 0.25;
        Features f = new Features();
        for (int k = 0; k < 128; k++) {
            double v = 0.1 * big * (1 + Math.sin(k * 0.3 + Math.floor(t * 2) * 0.7));
            if (k < 32) v += (kind == 0 ? 0.05 : 0.6 * big) * Math.exp(-beat / 6.0);
            double tune = 62 + 12 * Math.sin(Math.floor(t * 4) * 1.3), d = k - tune;
            v += 0.6 * Math.exp(-d * d / 8) * Math.exp(-(n % 15) / 20.0);
            if (kind > 0 && k > 110 && n % 15 < 3) v += 0.3;
            if (n >= 4200 && n < 4206 && k > 84 && k < 100) v += 0.9;
            f.raw[k] = (float) Math.min(1, v);
        }
        f.punch = (float) (kind > 0 && beat == 0 ? 0.6 + 0.4 * big : 0);
        f.snareHit = (float) (kind > 0 && n % 60 == 30 ? 0.8 : 0);
        f.hatHit = (float) (kind > 0 && n % 15 == 0 ? 0.55 : 0);
        f.level = (float) big;
        f.mid = (float) (0.3 * big);
        f.high = (float) (0.2 * big);
        f.bright = (float) (0.3 + 0.2 * big);
        f.barPhase = (float) ((n % 120) / 120.0);
        f.loudDb = (float) (-40 + 30 * big);
        f.deepDb = (float) (-60 + 40 * big);
        return f;
    }

    private static void same(String name, double[] got) {
        double[] w = want.get(name);
        double off = w == null || w.length != got.length ? Double.NaN : 0;
        int at = -1;
        if (off == 0) {
            for (int i = 0; i < w.length; i++) {
                double d = Math.abs(w[i] - got[i]);
                if (d > off) {
                    off = d;
                    at = i;
                }
            }
        }
        check(name + ": " + got.length + " numbers as in the pilot (worst " + off + (at >= 0 ? " at " + at : "") + ")", off < 1e-4);
    }

    private static double[] of(SongMap.Nums a) {
        return java.util.Arrays.copyOf(a.a, a.n);
    }

    private static void picture(String name, Score s) {
        double[] a = new double[(s.rows.length + 52) / 53];
        for (int i = 0; i < a.length; i++) a[i] = s.rows[i * 53];
        same(name, a);
    }

    private static double worst(float[] a, float[] b) {
        double w = 0;
        for (int i = 0; i < a.length; i++) w = Math.max(w, Math.abs(a[i] - b[i]));
        return w;
    }

    public static void main(String[] args) throws Exception {
        for (String line : Files.readAllLines(Paths.get("tools/jvm-harness/fixtures/vislab_songmap.txt"))) {
            String[] p = line.trim().split(" ");
            double[] v = new double[p.length - 1];
            for (int i = 0; i < v.length; i++) v[i] = Double.parseDouble(p[i + 1]);
            want.put(p[0], v);
        }
        SongMap map = new SongMap(true), heard = new SongMap(false);
        Score s = new Score();
        for (int n = 1; n <= 150 * 60; n++) {
            Features f = at(n);
            map.hear(f, 1 / 60.0);
            if (n <= 47 * 60) heard.hear(f, 1 / 60.0);
            if (n == 47 * 60) {
                s.stand(heard, heard.seconds(), 0, null, 1);
                picture("live", s);
            }
        }
        for (int l = 0; l < SongMap.LANES; l++) {
            SongMap.Lane a = map.lanes[l];
            int k = Math.min(9, a.t.n);
            double[] o = new double[1 + k * 4];
            o[0] = a.t.n;
            SongMap.Nums[] parts = {a.t, a.what, a.pitch, a.seed};
            for (int j = 0; j < 4; j++) System.arraycopy(parts[j].a, a.t.n - k, o, 1 + j * k, k);
            same("lane" + l, o);
        }
        map.finish();
        double[] poles = new double[21];
        poles[0] = map.poles.n;
        System.arraycopy(map.poles.a, 0, poles, 1, 20);
        same("poles", poles);
        double[] tune = new double[(map.tune.n + 6) / 7];
        for (int i = 0; i < tune.length; i++) tune[i] = map.tune.a[i * 7];
        same("tune", tune);
        same("loud", of(map.loud));
        same("deep", of(map.deep));
        same("midd", of(map.midd));
        same("keen", of(map.keen));
        same("lift", of(map.lift));
        same("mood", of(map.mood));
        same("gust", of(map.gust));
        same("seed", of(map.seed));
        same("into", of(map.into));
        same("left", of(map.left));
        s.stand(map, 0, 0, null, 1);
        picture("start", s);
        s.stand(map, 71.37, 0, null, 1);
        picture("inside", s);
        s.stand(map, 149.9, 0, null, 1);
        picture("end", s);
        s.stand(map, 149.9, 150, null, 1);
        picture("round", s);
        s.stand(map, 450.23, 150, null, 1);
        picture("round3", s);
        s.stand(map, 47, 150, heard, 0.35);
        picture("over", s);
        same("half", new double[]{s.half(Score.PART, 0, 0), s.half(Score.MOOD, 0, 0), s.half(Score.PART, 0, 1.37)});

        // What the passages are.
        check("the same passage has the same land (30 s and 120 s), and not the others'",
                map.seed.a[80] == map.seed.a[260] && map.seed.a[80] != map.seed.a[20] && map.seed.a[200] != map.seed.a[260]);
        check("the biggest passage is the highest, the quiet one the lowest",
                map.lift.a[200] > map.lift.a[90] && map.lift.a[90] > map.lift.a[30]);

        // A moment is one picture, however it was reached.
        Score jumped = new Score(), straight = new Score();
        jumped.stand(map, 139, 0, null, 1);
        jumped.stand(map, 3.2, 0, null, 1);
        jumped.stand(map, 71.37, 0, null, 1);
        straight.stand(map, 71.37, 0, null, 1);
        check("any moment has one picture, however it was reached", worst(jumped.rows, straight.rows) == 0);
        check("sent once when it changed", straight.takeFresh() && !straight.takeFresh());
        straight.stand(map, 71.39, 0, null, 1);
        check("... and not again within the same tenth of a second", !straight.takeFresh() && Math.abs(straight.intoSlot() - 0.09) < 1e-6);

        // A kick stands where it sounds: at its own moment nothing is between now and it.
        int mid = Score.COLS / 2;
        straight.stand(map, 90.01, 0, null, 1);
        double nearest = 99;
        for (int l = 1; l <= 3; l++) {
            int x = (l * 2 * Score.COLS + mid) * 4, y = ((l * 2 + 1) * Score.COLS + mid) * 4;
            for (int o : new int[]{x, y}) if ((int) straight.rows[o + 1] == SongMap.KICK) nearest = Math.min(nearest, Math.abs(straight.rows[o] - straight.intoSlot() + 0.01));
        }
        check("a kick stands beside the car as it sounds (off by " + nearest + " s)", nearest < 0.03);

        // A song that goes round meets itself without a step.
        double step = 0, most = 0;
        for (double t = 149; t < 151; t += 0.5) {
            straight.stand(map, t, 150, null, 1);
            for (int c = mid - 20; c < mid + 20; c++) {
                int o = (Score.PART * Score.COLS + c) * 4;
                step = Math.max(step, Math.abs(straight.rows[o + 4] - straight.rows[o]));
            }
        }
        for (int i = 1; i < map.lift.n; i++) most = Math.max(most, Math.abs(map.lift.a[i] - map.lift.a[i - 1]));
        check("round its end the land goes on without a cliff (steepest " + step + ", in the song " + most + ")", step <= most * 1.5 + 0.02);

        // No sound at all.
        Score none = new Score();
        none.stand(SongMap.silence(), 12.3, 0, null, 1);
        check("silence has no trees, no land, and still a line of poles", none.half(Score.PART, 0, 0) == 0f && none.rows[mid * 4 + 1] == 0f
                && none.rows[(Score.LAND * Score.COLS + mid) * 4] == 0f && none.rows[(Score.TUNE * Score.COLS + mid) * 4 + 2] <= 0f
                && none.rows[(Score.TUNE * Score.COLS + mid) * 4 + 3] > 0f);
        none.stand(new SongMap(false), 0, 0, null, 1);
        none.stand(map, 5000, 0, null, 1);
        check("far past its end: flat", none.half(Score.PART, 0, 0) == 0f);

        // A real scan carries its map.
        int rate = 22050, frames = rate * 12;
        HitCounts song = HitCounts.scan(i -> (float) (0.6 * Math.sin(2 * Math.PI * 70 * i / rate) * Math.exp(-7 * ((i / (double) rate) % 0.5))), frames, rate, 2048, 1 / 60.0, () -> false);
        int kicks = 0;
        for (int l = 1; l <= 3; l++) for (int i = 0; i < song.map().lanes[l].t.n; i++) if ((int) song.map().lanes[l].what.a[i] == SongMap.KICK) kicks++;
        check("a scanned song's kicks are its trees (" + kicks + " of " + song.kicksAt(12) + ")", kicks > 15 && kicks == song.kicksAt(12));

        // Heard as it is decoded (the room), it is the map Studio's scan makes; and at twice the samples a second, nearly so.
        MapMaker same = new MapMaker(), fine = new MapMaker();
        fine.sourceRate(rate * 2);
        for (int i = 0; i < frames; i++) same.add((float) (0.6 * Math.sin(2 * Math.PI * 70 * i / rate) * Math.exp(-7 * ((i / (double) rate) % 0.5))));
        for (int i = 0; i < frames * 2; i++) fine.add((float) (0.6 * Math.sin(Math.PI * 70 * i / rate) * Math.exp(-7 * ((i / 2.0 / rate) % 0.5))));
        Score a = new Score(), b = new Score(), c = new Score();
        a.stand(song.map(), 6.3, 0, null, 1);
        b.stand(same.done(), 6.3, 0, null, 1);
        SongMap two = fine.done();
        c.stand(two, 6.3, 0, null, 1);
        check("the room's map is Studio's (worst " + worst(a.rows, b.rows) + ")", worst(a.rows, b.rows) == 0);
        int fineKicks = 0;
        for (int l = 1; l <= 3; l++) for (int i = 0; i < two.lanes[l].t.n; i++) if ((int) two.lanes[l].what.a[i] == SongMap.KICK) fineKicks++;
        check("... from a file at 44100 too (" + fineKicks + " kicks, " + two.seconds() + " s)", fineKicks == kicks && Math.abs(two.seconds() - song.map().seconds()) < 0.05);

        System.out.println(bad == 0 ? "PASS" : "FAILED " + bad);
        System.exit(bad == 0 ? 0 : 1);
    }
}
