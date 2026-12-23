package com.fadcam.ui.faditor.audio.fx;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.faditor.model.SpeedSpan;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * W1-P014 (pick F3): a recording of one or more people, as the turns they take. Each turn's loudness is measured once, over
 * the whole file, so a quiet one is brought up as a whole and nothing pumps; a person with a name has a volume of their own.
 * Times are the recording's, so a cut, a trim or a move changes nothing here.
 */
public final class VoiceTurns {
    private VoiceTurns() {}

    /** One loudness is read for so many milliseconds. */
    public static final int STEP_MS = 50;
    /** A quiet moment comes up by so much and no more: beyond that it is the room that comes up. */
    static final float MOST_UP_DB = 12f;
    private static final float NOTHING_DB = -90f;

    /** Somebody talks from {@code from} to {@code to}; {@code who} = their name, null = nobody said. */
    public static final class Turn {
        public final long from, to;
        public final float db;
        @Nullable public final String who;

        public Turn(long from, long to, float db, @Nullable String who) {
            this.from = from;
            this.to = to;
            this.db = db;
            this.who = who;
        }

        @Override public boolean equals(Object o) {
            if (!(o instanceof Turn)) return false;
            Turn t = (Turn) o;
            return from == t.from && to == t.to && db == t.db && Objects.equals(who, t.who);
        }

        @Override public int hashCode() { return Objects.hash(from, to, db, who); }
    }

    /** The loudness of samples whose mean square is {@code power}, full scale being 1. */
    public static float db(double power) { return power <= 1e-9 ? NOTHING_DB : (float) (10 * Math.log10(power)); }

    private static double power(float db) { return Math.pow(10, db / 10.0); }

    // ── who talks when, and how loud ──

    /**
     * @param level  the file's loudness, one for each {@link #STEP_MS}
     * @param people who has which part, in order; their {@code db} means nothing. Empty when there are no names
     */
    @NonNull
    public static List<Turn> listen(@NonNull float[] level, @NonNull List<Turn> people) {
        float gate = gate(level);
        List<int[]> runs = new ArrayList<>();   // [from, to) in steps
        for (int i = 0; i < level.length; i++) {
            if (level[i] < gate) continue;
            int[] last = runs.isEmpty() ? null : runs.get(runs.size() - 1);
            if (last != null && i - last[1] <= 350 / STEP_MS) last[1] = i + 1;
            else runs.add(new int[]{i, i + 1});
        }
        List<Turn> out = new ArrayList<>();
        for (int[] r : runs) {
            if ((r[1] - r[0]) * STEP_MS < 150) continue;   // a click
            int a = r[0];
            while (a < r[1]) {
                String who = whoAt(people, (a + 0.5) * STEP_MS);
                int b = a + 1;
                while (b < r[1] && Objects.equals(whoAt(people, (b + 0.5) * STEP_MS), who)) b++;
                part(level, gate, a, b, who, out);
                a = b;
            }
        }
        return join(out, level, gate);
    }

    /** What is louder than this is somebody talking: well over the room, and not far under the loudest. */
    private static float gate(@NonNull float[] level) {
        float[] s = level.clone();
        Arrays.sort(s);
        int from = 0;
        while (from < s.length && s[from] <= -70) from++;   // digital silence says nothing about the room
        if (from == s.length) return 0;
        int n = s.length - from;
        float room = s[from + n / 10], loud = s[from + Math.min(n - 1, n * 95 / 100)];
        return Math.max(-58, Math.max(loud - 30, Math.min(room + 8, loud - 18)));
    }

    @Nullable
    private static String whoAt(@NonNull List<Turn> people, double ms) {
        for (Turn p : people) if (ms >= p.from && ms < p.to) return p.who;
        return null;
    }

    /** Where one takes over from another without a pause: a second on either side of it is not nearly as loud. */
    private static void part(@NonNull float[] level, float gate, int a, int b, @Nullable String who, @NonNull List<Turn> out) {
        int side = 1000 / STEP_MS, least = 600 / STEP_MS, cut = -1;
        float most = 6;
        for (int i = a + least; i <= b - least; i++) {
            float off = Math.abs(loudness(level, gate, Math.max(a, i - side), i) - loudness(level, gate, i, Math.min(b, i + side)));
            if (off > most) { most = off; cut = i; }
        }
        if (cut < 0) { split(level, gate, a, b, who, out); return; }
        for (int i = cut, d = -150 / STEP_MS; d <= 150 / STEP_MS; d++) {
            if (i + d > a && i + d < b && level[i + d] < level[cut]) cut = i + d;
        }
        part(level, gate, a, cut, who, out);
        part(level, gate, cut, b, who, out);
    }

    /** Somebody who goes on and on wanders off from the microphone: six seconds at most, parted where it is quietest. */
    private static void split(@NonNull float[] level, float gate, int a, int b, @Nullable String who, @NonNull List<Turn> out) {
        while ((b - a) * STEP_MS > 6000) {
            int cut = a + 3000 / STEP_MS;
            for (int i = cut; i < Math.min(b - 1000 / STEP_MS, a + 6000 / STEP_MS); i++) if (level[i] < level[cut]) cut = i;
            out.add(turn(level, gate, a, cut, who));
            a = cut;
        }
        out.add(turn(level, gate, a, b, who));
    }

    @NonNull
    private static Turn turn(@NonNull float[] level, float gate, int a, int b, @Nullable String who) {
        return new Turn((long) a * STEP_MS, (long) b * STEP_MS, loudness(level, gate, a, b), who);
    }

    /** As loud as its louder parts: the breaths between the words do not count. */
    private static float loudness(@NonNull float[] level, float gate, int a, int b) {
        double sum = 0;
        int n = 0;
        for (int i = a; i < b; i++) if (level[i] >= gate) { sum += power(level[i]); n++; }
        if (n == 0) return gate;
        double least = sum / n / 10;
        sum = 0;
        n = 0;
        for (int i = a; i < b; i++) if (level[i] >= gate && power(level[i]) >= least) { sum += power(level[i]); n++; }
        return Math.round(db(sum / n) * 10) / 10f;
    }

    /** A word on its own says little about how loud somebody talks: it belongs to what the same person says beside it. */
    @NonNull
    private static List<Turn> join(@NonNull List<Turn> in, @NonNull float[] level, float gate) {
        List<Turn> out = new ArrayList<>();
        for (Turn t : in) {
            Turn l = out.isEmpty() ? null : out.get(out.size() - 1);
            boolean one = l != null && Objects.equals(l.who, t.who) && t.from - l.to <= 800 && Math.abs(l.db - t.db) <= 6
                    && Math.min(l.to - l.from, t.to - t.from) < 700;
            if (!one) { out.add(t); continue; }
            out.set(out.size() - 1, turn(level, gate, (int) (l.from / STEP_MS), (int) (t.to / STEP_MS), t.who));
        }
        return out;
    }

    // ── how much each comes up ──

    /** How loud most of the talk is: what the quiet moments come up to. */
    static float target(@NonNull List<Turn> turns) { return part(turns, 0.8); }

    /** So much of the talk is at most this loud. */
    private static float part(@NonNull List<Turn> turns, double share) {
        List<Turn> s = new ArrayList<>(turns);
        s.sort((a, b) -> Float.compare(a.db, b.db));
        long all = 0, sum = 0;
        for (Turn t : s) all += t.to - t.from;
        for (Turn t : s) if ((sum += t.to - t.from) >= all * share) return t.db;
        return 0;
    }

    /** What a turn is turned up or down by, in dB. */
    public static float gain(@NonNull Turn t, float target, boolean even, @NonNull Map<String, Float> own) {
        float g = 0, under = target - t.db;
        if (even && under > 1) g = Math.min(MOST_UP_DB, under) * Math.max(0, Math.min(1, (30 - under) / 10));   // far below it is no talk
        Float o = t.who == null ? null : own.get(t.who);
        return o == null ? g : g + o;
    }

    /** Who is quieter than whom: the quietest named person and by how much, or no name for the quiet moments of everybody. */
    public static final class Quieter {
        @Nullable public final String who;
        public final float byDb;

        Quieter(@Nullable String who, float byDb) {
            this.who = who;
            this.byDb = byDb;
        }
    }

    @NonNull
    public static Quieter quieter(@NonNull List<Turn> turns) {
        Map<String, double[]> each = new LinkedHashMap<>();
        for (Turn t : turns) {
            if (t.who == null) continue;
            double[] e = each.computeIfAbsent(t.who, k -> new double[2]);
            e[0] += power(t.db) * (t.to - t.from);
            e[1] += t.to - t.from;
        }
        if (each.size() < 2) return new Quieter(null, turns.isEmpty() ? 0 : target(turns) - part(turns, 0.15));
        String least = null;
        float low = 0, high = NOTHING_DB;
        for (Map.Entry<String, double[]> e : each.entrySet()) {
            float d = db(e.getValue()[0] / e.getValue()[1]);
            if (least == null || d < low) { least = e.getKey(); low = d; }
            high = Math.max(high, d);
        }
        return new Quieter(least, high - low);
    }

    // ── as a curve on the clip ──

    /** From one turn to the next in so many milliseconds. */
    private static final int RAMP = 150;

    /** Works out the card's curve for a clip that begins at {@code inMs} of the recording; none when nothing changes. */
    static void curve(@NonNull AudioFxCard c, long inMs, float speed) {
        c.curveMs = null;
        c.curveGain = null;
        List<Turn> turns = c.turns;
        if (turns == null || turns.isEmpty()) return;
        boolean even = c.get("even") >= 0.5f;
        float target = target(turns);
        float[] g = new float[turns.size()];
        boolean any = false;
        for (int i = 0; i < g.length; i++) {
            g[i] = (float) Math.pow(10, gain(turns.get(i), target, even, c.own()) / 20);
            any |= g[i] != 1;
        }
        if (!any) return;
        List<double[]> p = new ArrayList<>();
        p.add(new double[]{turns.get(0).from - RAMP, Math.min(1, g[0])});
        for (int i = 0; i < g.length; i++) {
            Turn t = turns.get(i), n = i + 1 < g.length ? turns.get(i + 1) : null;
            double a = Math.max(t.from, p.get(p.size() - 1)[0]);
            p.add(new double[]{a, g[i]});
            if (n == null) {
                p.add(new double[]{t.to, g[i]});
                p.add(new double[]{t.to + RAMP, Math.min(1, g[i])});
                continue;
            }
            long gap = n.from - t.to;
            if (gap >= 500) {   // a pause waits at the lower of the two, so no more of the room is heard than need be
                double low = Math.min(g[i], g[i + 1]);
                p.add(new double[]{t.to, g[i]});
                p.add(new double[]{t.to + RAMP, low});
                p.add(new double[]{n.from - RAMP, low});
            } else {
                double half = Math.min(40, Math.min(t.to - t.from, n.to - n.from) / 4.0);
                p.add(new double[]{gap >= 2 * half ? Math.max(t.to, n.from - RAMP) : t.to - half, g[i]});
                if (gap < 2 * half) p.add(new double[]{n.from + half, g[i + 1]});
            }
        }
        c.curveMs = new long[p.size()];
        c.curveGain = new float[p.size()];
        for (int i = 0; i < p.size(); i++) {
            c.curveMs[i] = SpeedSpan.editorRound(speed, Math.round(p.get(i)[0]) - inMs);
            c.curveGain[i] = (float) p.get(i)[1];
        }
    }
}
