package com.fadcam.vislab.studio;

import com.fadcam.vislab.audio.Features;

/**
 * The numbers a sound gave on its last steps of 1/60 s (loudness, bands, hits, beat; not the curves), newest first.
 * {@link SoundClock} fills it. Plain Java: {@code tools/jvm-harness/run-soundpast.sh}.
 */
final class SoundPast {
    /** Steps kept: 20 s, the longest pre-roll of a look (6 s) on a clip at three times its speed. */
    static final int STEPS = 1200;
    private static final int BASS_ACC = 14, LEVEL_ACC = 15, SHOCKS = 19, ROW = SHOCKS + 8;

    private final float[] rows = new float[STEPS * ROW];
    private final int[] kicks = new int[STEPS];
    private int head = -1, count, settled;

    void clear() {
        head = -1;
        count = 0;
        settled = 0;
    }

    void add(Features f) {
        head = (head + 1) % STEPS;
        if (count < STEPS) count++;
        if (settled < STEPS) settled++;
        int o = head * ROW;
        float[] r = rows;
        r[o++] = f.bass; r[o++] = f.low; r[o++] = f.mid; r[o++] = f.high; r[o++] = f.air;
        r[o++] = f.level; r[o++] = f.voice; r[o++] = f.bright;
        r[o++] = f.kick; r[o++] = f.snare; r[o++] = f.hat; r[o++] = f.beat;
        r[o++] = f.beatPhase; r[o++] = f.barPhase;
        r[o++] = f.bassAcc; r[o++] = f.levelAcc; r[o++] = f.energy;
        r[o++] = f.punch; r[o++] = f.bpm;
        System.arraycopy(f.shocks, 0, r, o, 8);
        kicks[head] = f.shockCount;
    }

    /**
     * Only the newest {@code steps} can be trusted: before them the analysis was finding its feet. {@link #STEPS}:
     * all of them, and the silence before the first (it is the song's start).
     */
    void settle(int steps) {
        settled = Math.min(STEPS, steps);
    }

    /** How many of the newest steps can be trusted. */
    int settled() {
        return settled;
    }

    /** Move the running totals so the newest step's are these: another analysis began counting elsewhere. */
    void endAt(float bassAcc, float levelAcc) {
        if (count == 0) return;
        float b = bassAcc - rows[head * ROW + BASS_ACC], l = levelAcc - rows[head * ROW + LEVEL_ACC];
        for (int i = 0; i < count; i++) {
            int o = Math.floorMod(head - i, STEPS) * ROW;
            rows[o + BASS_ACC] += b;
            rows[o + LEVEL_ACC] += l;
        }
    }

    /** The step {@code back} before the newest into {@code f}; silence before the first one kept. */
    void at(int back, Features f) {
        if (count == 0 || back < 0 || back >= count) {
            f.bass = f.low = f.mid = f.high = f.air = f.level = f.voice = f.bright = 0f;
            f.kick = f.snare = f.hat = f.beat = f.beatPhase = f.barPhase = 0f;
            f.energy = f.punch = 0f;
            int first = count == 0 ? -1 : Math.floorMod(head - count + 1, STEPS) * ROW;
            f.bassAcc = first < 0 ? 0f : rows[first + BASS_ACC];
            f.levelAcc = first < 0 ? 0f : rows[first + LEVEL_ACC];
            f.bpm = 120f;
            f.shockCount = 0;
            return;
        }
        int row = Math.floorMod(head - back, STEPS), o = row * ROW;
        float[] r = rows;
        f.bass = r[o++]; f.low = r[o++]; f.mid = r[o++]; f.high = r[o++]; f.air = r[o++];
        f.level = r[o++]; f.voice = r[o++]; f.bright = r[o++];
        f.kick = r[o++]; f.snare = r[o++]; f.hat = r[o++]; f.beat = r[o++];
        f.beatPhase = r[o++]; f.barPhase = r[o++];
        f.bassAcc = r[o++]; f.levelAcc = r[o++]; f.energy = r[o++];
        f.punch = r[o++]; f.bpm = r[o++];
        System.arraycopy(r, o, f.shocks, 0, 8);
        f.shockCount = kicks[row];
    }
}
