package com.fadcam.ui.faditor.model;

/**
 * ONE set of cut and trim maths for a thing that sits on the timeline and shows a stretch of a source file: a
 * picture-in-picture, a sound clip (STU-8 C-1, owner 12-13).
 *
 * <p>Each kind of object used to work these sums out again at every handle, button and cut, and three of the copies
 * were wrong: cutting a picture-in-picture threw away everything after the playhead, dragging its front handle took
 * footage off its END, and a sound clip's handles stored a distance as a place in the file, so a trim slid the sound
 * and a second trim jumped. Every caller now asks here.</p>
 *
 * <p>The rules, the same for every kind:</p>
 * <ul>
 *   <li><b>Front handle:</b> the END stays where it is on the timeline. The start moves, and the source moves with it,
 *       so what you see or hear at any moment that is still inside the object does not change.</li>
 *   <li><b>End handle:</b> the START and the source's first moment stay. Only the last moment changes.</li>
 *   <li><b>Cut:</b> two pieces that meet exactly, together as long as the whole, each showing what the whole showed at
 *       that moment.</li>
 *   <li>Speed counts everywhere: a length on the timeline is the source length divided by the speed, cut off to whole
 *       milliseconds exactly as {@link Clip#getTrimmedDurationMs} does it.</li>
 *   <li>A neighbour in the same lane can stop an edge from growing into it, but never pushes an edge inward.</li>
 * </ul>
 *
 * <p>Plain Java: no Android, no model classes. {@link ItemOpsBind} reads and writes the real objects.</p>
 */
public final class ItemOps {
    private ItemOps() {}

    /** Where an object sits and what it shows. Never changed after it is made. */
    public static final class Window {
        /** Its first moment on the timeline. */
        public final long startMs;
        /** The source stretch it shows. */
        public final long inMs, outMs;
        /** Source milliseconds per timeline millisecond (a film clip's or a sound clip's speed). */
        public final float speed;
        /** The source's length; 0 or less when it is not known (then nothing stops the end handle). */
        public final long sourceMs;
        /** A still picture: it has a length but no place in its source, so the front handle only changes the length. */
        public final boolean still;

        public Window(long startMs, long inMs, long outMs, float speed, long sourceMs, boolean still) {
            this.startMs = startMs;
            this.inMs = inMs;
            this.outMs = outMs;
            this.speed = speed > 0f ? speed : 1f;
            this.sourceMs = sourceMs;
            this.still = still;
        }

        /** Its length on the timeline, worked out exactly as {@link Clip#getTrimmedDurationMs} does. */
        public long lengthMs() { return SplitPoint.timelineMs(inMs, outMs, speed); }

        /** The first moment after it on the timeline. */
        public long endMs() { return startMs + lengthMs(); }

        /** The same object with a new place and source stretch. */
        public Window at(long startMs, long inMs, long outMs) {
            return new Window(startMs, inMs, outMs, speed, sourceMs, still);
        }

        @Override public String toString() {
            return "start " + startMs + " in " + inMs + " out " + outMs + " x" + speed + " (" + lengthMs() + " ms)";
        }
    }

    /**
     * Drag the FRONT handle to {@code targetStartMs}. The end stays exactly where it is; at speeds other than 1 the
     * front lands within a frame of the finger, because lengths are whole milliseconds.
     *
     * @param floorMs  the nearest neighbour's end before this object in its lane (0 when none): the front may not
     *                 grow past it. A floor later than the present start is ignored (it never pushes inward).
     * @param minLenMs the shortest the object may become, in timeline milliseconds
     */
    public static Window trimLeftTo(Window w, long targetStartMs, long floorMs, long minLenMs) {
        final long end = w.endMs();
        final long min = Math.max(1L, minLenMs);
        // How far the front can grow: to the timeline's start, to the neighbour, and to what the source still holds.
        final long reach = w.still
                ? (w.sourceMs > 0 ? Math.max(0L, SplitPoint.timelineMs(w.outMs, w.sourceMs, w.speed)) : Long.MAX_VALUE)
                : (long) Math.floor(w.inMs / (double) w.speed);
        long earliest = Math.max(0L, Math.min(floorMs, w.startMs));
        if (reach != Long.MAX_VALUE) earliest = Math.max(earliest, w.startMs - reach);
        final long latest = end - min;
        if (latest < earliest) return w;   // already at or under the shortest length: nothing legal to do
        final long s = Math.max(earliest, Math.min(targetStartMs, latest));
        if (s == w.startMs) return w;
        if (w.still) {
            // No place in the source to keep: the length follows the front.
            long out = outFor(w, end - s);
            long start = end - SplitPoint.timelineMs(w.inMs, out, w.speed);
            for (int i = 0; i < 64 && start < earliest && out > w.inMs + 1; i++) {
                out--;
                start = end - SplitPoint.timelineMs(w.inMs, out, w.speed);
            }
            return w.at(start, w.inMs, out);
        }
        long in = w.inMs + Math.round((s - w.startMs) * (double) w.speed);
        in = Math.max(0L, Math.min(in, w.outMs - 1));
        long start = end - SplitPoint.timelineMs(in, w.outMs, w.speed);
        for (int i = 0; i < 64 && start < earliest && in < w.outMs - 1; i++) {
            in++;
            start = end - SplitPoint.timelineMs(in, w.outMs, w.speed);
        }
        return w.at(start, in, w.outMs);
    }

    /**
     * Drag the END handle to {@code targetEndMs}. The start and the source's first moment stay put.
     *
     * @param ceilMs   the nearest neighbour's start after this object in its lane ({@link Long#MAX_VALUE} when
     *                 none): the end may not grow past it. A ceiling before the present end is ignored.
     * @param minLenMs the shortest the object may become, in timeline milliseconds
     */
    public static Window trimRightTo(Window w, long targetEndMs, long ceilMs, long minLenMs) {
        final long end = w.endMs();
        final long min = Math.max(1L, minLenMs);
        long latest = Math.max(ceilMs, end);
        if (w.sourceMs > 0) {
            latest = Math.min(latest, w.startMs + Math.max(0L, SplitPoint.timelineMs(w.inMs, w.sourceMs, w.speed)));
        }
        final long earliest = w.startMs + min;
        if (latest < earliest) return w;
        final long e = Math.max(earliest, Math.min(targetEndMs, latest));
        if (e == end) return w;
        long out = outFor(w, e - w.startMs);
        for (int i = 0; i < 64 && w.startMs + SplitPoint.timelineMs(w.inMs, out, w.speed) > latest && out > w.inMs + 1; i++) {
            out--;
        }
        return w.at(w.startMs, w.inMs, out);
    }

    /** The out-point at which the object lasts {@code lenMs} on the timeline (to the nearest source millisecond). */
    private static long outFor(Window w, long lenMs) {
        final long top = w.sourceMs > 0 ? w.sourceMs : Long.MAX_VALUE;
        final long out = w.inMs + Math.round(lenMs * (double) w.speed);
        return Math.max(w.inMs + 1, Math.min(out, top));
    }

    /**
     * Cut at {@code cutMs} on the timeline.
     *
     * @param minLenMs the shortest either piece may be, in timeline milliseconds
     * @return the left piece and the right piece, or {@code null} when the cut is not inside the object or would
     *         leave a piece shorter than {@code minLenMs}
     */
    public static Window[] splitAt(Window w, long cutMs, long minLenMs) {
        final long len = w.lengthMs();
        final long local = cutMs - w.startMs;
        final long min = Math.max(1L, minLenMs);
        if (local < min || len - local < min) return null;
        long m = w.inMs + Math.round(local * (double) w.speed);
        final long lo = w.inMs + 1, hi = w.outMs - 1;
        if (m < lo || m > hi) return null;   // slow motion so extreme that a piece would hold no source at all
        // Nudge by under a frame so the two pieces together are exactly as long as the whole (STU-5c, D9).
        m = SplitPoint.balanced(w.inMs, w.outMs, m, w.speed, lo, hi);
        final Window left = w.at(w.startMs, w.inMs, m);
        final Window right = w.at(left.endMs(), m, w.outMs);
        if (left.lengthMs() < 1 || right.lengthMs() < 1) return null;
        return new Window[] {left, right};
    }

    // ── keys timed from the object's own start (a sound clip's volume curve) ────────────────────────────────────────

    /** A curve's keys: times counted from the object's start, and their values. Same length, in time order. */
    public static final class Keys {
        public final long[] timeMs;
        public final float[] value;

        public Keys(long[] timeMs, float[] value) {
            this.timeMs = timeMs;
            this.value = value;
        }
    }

    /**
     * A fade-in as the fade handle writes it: the curve starts (0, silent) and reaches full at the next key. Returns
     * its length, or 0 when the curve does not start that way (a hand-drawn curve that merely starts low is not a fade
     * and must not be rewritten as one).
     */
    public static long fadeInMs(Keys k) {
        if (k.timeMs.length < 2 || k.timeMs[0] != 0 || k.value[0] > 0f || k.value[1] < 0.999f) return 0;
        return Math.max(0L, k.timeMs[1]);
    }

    /** The mirror at the end: (length - fade, full) then (length, silent). */
    public static long fadeOutMs(Keys k, long lenMs) {
        final int n = k.timeMs.length;
        if (lenMs <= 0 || n < 2 || k.timeMs[n - 1] != lenMs || k.value[n - 1] > 0f || k.value[n - 2] < 0.999f) return 0;
        return Math.max(0L, lenMs - k.timeMs[n - 2]);
    }

    /**
     * The keys after a trim. Every key keeps its place against the SOUND (so a dip stays on the word it was drawn
     * for), except a fade-in and a fade-out, which stay on the object's edges at their own length (at most half the
     * new length each, the fade handle's own limit).
     *
     * <p>A key the trim leaves past the END stays stored, so trimming back out brings it back and the curve still
     * reaches the end at the right height. Keys cannot be stored before the object's start (the project file holds
     * times from 0), so keys the trim leaves before the FRONT are replaced by one key at the front holding the
     * curve's height there: the sound is unchanged, and trimming back out holds that height. An edge that carries a
     * fade drops the keys beyond it: the fade owns that edge.</p>
     *
     * @param oldLenMs the object's length before the trim
     * @param frontMs  how far the front moved on the timeline (later is positive; 0 for an end trim)
     * @param newLenMs its length after the trim
     */
    public static Keys keysAfterTrim(Keys k, long oldLenMs, long frontMs, long newLenMs) {
        final int n = k.timeMs.length;
        if (n == 0 || (frontMs == 0 && oldLenMs == newLenMs)) return k;
        final long fadeIn = fadeInMs(k), fadeOut = fadeOutMs(k, oldLenMs);
        final int lo = fadeIn > 0 ? 2 : 0;
        final int hi = Math.max(lo, fadeOut > 0 ? n - 2 : n);
        final long fi = Math.min(fadeIn, Math.max(0L, newLenMs / 2));
        final long fo = Math.min(fadeOut, Math.max(0L, newLenMs / 2));
        final Keys body = moved(k, lo, hi, frontMs);
        final long[] t = new long[body.timeMs.length + 4];
        final float[] v = new float[t.length];
        int m = 0;
        if (fi > 0) { t[m] = 0; v[m++] = 0f; t[m] = fi; v[m++] = 1f; }
        for (int i = 0; i < body.timeMs.length; i++) {
            final long at = body.timeMs[i];
            if (fi > 0 && at <= fi) continue;                 // the fade-in owns the front
            if (fo > 0 && at >= newLenMs - fo) continue;      // the fade-out owns the end
            t[m] = at; v[m++] = body.value[i];
        }
        if (fo > 0) { t[m] = newLenMs - fo; v[m++] = 1f; t[m] = newLenMs; v[m++] = 0f; }
        return new Keys(java.util.Arrays.copyOf(t, m), java.util.Arrays.copyOf(v, m));
    }

    /**
     * The keys of the RIGHT piece after a cut: every key moves earlier by the left piece's length, and the keys that
     * fall before the piece's start become one key at its start holding the curve's height there, so the two pieces
     * together sound exactly as the whole did. The left piece keeps its keys as they are.
     */
    public static Keys keysAfterCut(Keys k, long leftLenMs) {
        return keysMoved(k, leftLenMs);
    }

    /**
     * Keys after the object's front moved by {@code frontMs} on the timeline (later is positive) with nothing else
     * re-timed: each key keeps its place against the footage. Keys that land before the start become one key at the
     * start holding the curve's height there.
     */
    public static Keys keysMoved(Keys k, long frontMs) {
        if (k.timeMs.length == 0 || frontMs == 0) return k;
        return moved(k, 0, k.timeMs.length, frontMs);
    }

    /** Keys after the object's speed changed: a moment that was at {@code t} is at {@code t * ratio} (old speed / new speed). */
    public static Keys keysScaled(Keys k, double ratio) {
        if (k.timeMs.length == 0 || ratio == 1d) return k;
        long[] t = new long[k.timeMs.length];
        for (int i = 0; i < t.length; i++) t[i] = Math.round(k.timeMs[i] * ratio);
        return new Keys(t, k.value.clone());
    }

    /**
     * A split healed: the left piece's keys up to the cut, then the right piece's. The key at the right piece's start is
     * kept only when the curve would not pass through it anyway (a cut puts one there), or when it was changed there.
     */
    public static Keys keysJoined(Keys left, Keys right, long cutAtMs) {
        if (right.timeMs.length == 0) return left;
        final int most = left.timeMs.length + right.timeMs.length;
        long[] t = new long[most];
        float[] v = new float[most];
        int n = 0;
        for (int i = 0; i < left.timeMs.length && left.timeMs[i] <= cutAtMs; i++) { t[n] = left.timeMs[i]; v[n++] = left.value[i]; }
        final int seam = n;
        for (int i = 0; i < right.timeMs.length; i++) {
            if (right.timeMs[i] <= 0 && seam > 0) continue;
            t[n] = right.timeMs[i] + cutAtMs; v[n++] = right.value[i];
        }
        if (seam == 0 || right.timeMs[0] > 0) return new Keys(java.util.Arrays.copyOf(t, n), java.util.Arrays.copyOf(v, n));
        final Keys without = new Keys(java.util.Arrays.copyOf(t, n), java.util.Arrays.copyOf(v, n));
        if (Math.abs(valueAt(without, cutAtMs) - right.value[0]) < 0.002f) return without;
        final int at = t[seam - 1] == cutAtMs ? seam - 1 : seam;       // the same moment holds one key: the right piece's
        if (at == seam) {
            System.arraycopy(t, seam, t, seam + 1, n - seam);
            System.arraycopy(v, seam, v, seam + 1, n - seam);
            n++;
        }
        t[at] = cutAtMs;
        v[at] = right.value[0];
        return new Keys(java.util.Arrays.copyOf(t, n), java.util.Arrays.copyOf(v, n));
    }

    /**
     * Keys {@code from..to} moved earlier by {@code byMs}. Those that land before 0 are replaced by one key at 0
     * holding the curve's height there.
     */
    private static Keys moved(Keys k, int from, int to, long byMs) {
        final int n = Math.max(0, to - from);
        final long[] at = new long[n];
        final float[] val = new float[n];
        for (int i = 0; i < n; i++) { at[i] = k.timeMs[from + i] - byMs; val[i] = k.value[from + i]; }
        int before = 0;
        while (before < n && at[before] < 0) before++;
        if (before == 0) return new Keys(at, val);
        final float atFront = valueAt(new Keys(at, val), 0L);
        final boolean keyAtFront = before < n && at[before] == 0;
        final int keep = n - before;
        final int extra = keyAtFront ? 0 : 1;
        final long[] t = new long[keep + extra];
        final float[] v = new float[keep + extra];
        if (!keyAtFront) { t[0] = 0; v[0] = atFront; }
        System.arraycopy(at, before, t, extra, keep);
        System.arraycopy(val, before, v, extra, keep);
        return new Keys(t, v);
    }

    /** The curve's height at {@code atMs} from the object's start, as {@code AudioClip} reads it (straight lines, held ends). */
    public static float valueAt(Keys k, long atMs) {
        final int n = k.timeMs.length;
        if (n == 0) return 1f;
        if (atMs <= k.timeMs[0]) return k.value[0];
        if (atMs >= k.timeMs[n - 1]) return k.value[n - 1];
        for (int i = 0; i < n - 1; i++) {
            if (atMs >= k.timeMs[i] && atMs <= k.timeMs[i + 1]) {
                final long span = k.timeMs[i + 1] - k.timeMs[i];
                if (span <= 0) return k.value[i + 1];
                return k.value[i] + (k.value[i + 1] - k.value[i]) * ((atMs - k.timeMs[i]) / (float) span);
            }
        }
        return k.value[n - 1];
    }
}
