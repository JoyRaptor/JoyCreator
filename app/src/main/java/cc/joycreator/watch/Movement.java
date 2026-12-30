package cc.joycreator.watch;

import java.nio.ByteBuffer;
import java.util.Arrays;

/**
 * What moves in front of a camera that stands still. The picture is looked at in patches; each patch knows how bright it usually
 * is and how much it usually wavers (the camera's own noise, a leaf in the wind), and only what goes beyond that, next to others
 * that do, and is changing now, is movement. The light growing or fading is taken off first; when nearly everything changes at
 * once, the camera was moved or the light switched, and that is not movement either; nor is it when the camera was moved only
 * a little, so that the whole picture slid by a point or two. Plain Java; one thread.
 */
public final class Movement {

    /** Patches across and down. */
    public static final int ACROSS = 80, DOWN = 45;
    private static final int N = ACROSS * DOWN;
    /** Points of the picture in a patch, each way. */
    private static final int POINTS = 4;

    /** Steps of brightness (of 255) a patch may waver before anything is known about it, and never less than. */
    private static final float WAVER_AT_FIRST = 1.5f, WAVER_LEAST = 0.7f;
    /** Beyond the usual by this much, and this many times its wavering. */
    private static final float BEYOND = 3f, BEYOND_WAVERS = 3.5f;
    /** How long, in seconds, a patch takes to learn: its brightness, a stronger wavering, a weaker one, and a thing that came to stay. */
    private static final float LEARN_S = 6f, WILDER_S = 60f, CALMER_S = 15f, STAYS_S = 4f;
    /** So much of the picture at once is no longer something in it. */
    private static final float ALL = 0.6f;
    /** The picture in fields, across and down; in so many of them something changes when the camera itself was moved, a little of each. */
    private static final int FIELDS_X = 5, FIELDS_Y = 5;
    private static final float ALL_FIELDS = 0.7f, OF_A_FIELD = 0.1f;
    /**
     * The camera moved a little, see {@link #slid}: at least so many patches stand out, in so many fields; the picture slid at
     * least so far (a part of one patch; less is the fitting's own noise); slid back, the pictures are closer by at least this
     * share of what the patches that stand out differ by, and at most one in so many of them still stands out; and on an edge
     * this share of its steepness is forgiven for a slide of a whole patch (of half a patch at most: a picture that hardly slid
     * is forgiven hardly anything). Patches at the rim are left out, where a moved camera sees something new.
     */
    private static final int SLID_LEAST = 6, SLID_FIELDS = 2, SLID_GONE = 4, RIM = 4;
    private static final float SLID_HARDLY = 0.03f, SLID_BETTER = 0.25f, SLID_EDGE = 0.8f;
    /** After that the picture is learned anew for this long; a new place is looked at a little longer, to know what always sways in it. */
    private static final long SETTLE_MS = 1000, FIRST_MS = 3000;

    /** What one look found. */
    public static final class Look {
        /** 0 nothing, 1 a great deal: how big what moves is, and how clearly it stands out. */
        public float level;
        /** The share of the picture that moves; how far it stands out on average and at most, 0 to 1. */
        public float share, change, most;
        /** Where, 0 to 1. */
        public float x = 0.5f, y = 0.5f;
        /** The whole picture moved, much or a little, or the light was switched. */
        public boolean all;
        /** The patches that move: how far they stand out, 0 to 255, {@link Movement#ACROSS} by {@link Movement#DOWN}. */
        public final byte[] where = new byte[N];
    }

    private final float[] now = new float[N], before = new float[N], usual = new float[N], waver = new float[N], off = new float[N], slidden = new float[N];
    private final boolean[] beyond = new boolean[N], changing = new boolean[N], done = new boolean[N];
    private final int[] group = new int[N], fields = new int[FIELDS_X * FIELDS_Y];
    private volatile boolean known;
    private long last, settleTo;

    /** Forgets the place: the next look is the first of another one. */
    public void forget() {
        known = false;
    }

    /** @param luma the picture's brightness, as cameras give it */
    public Look look(ByteBuffer luma, int width, int height, int rowStride, int pixelStride, long atMs) {
        patches(luma, width, height, rowStride, pixelStride);
        Look look = new Look();
        float s = Math.max(0.02f, Math.min(1f, (atMs - last) / 1000f));
        last = atMs;
        if (!known) {
            System.arraycopy(now, 0, usual, 0, N);
            System.arraycopy(now, 0, before, 0, N);
            Arrays.fill(waver, WAVER_AT_FIRST);
            settleTo = atMs + FIRST_MS;
            known = true;
            return look;
        }
        float light = middle(usual), flicker = middle(before);
        int many = 0, moving = 0;
        Arrays.fill(fields, 0);
        for (int i = 0; i < N; i++) {
            float limit = BEYOND + BEYOND_WAVERS * waver[i];
            off[i] = Math.abs(now[i] - usual[i] - light);
            beyond[i] = off[i] > limit;
            changing[i] = Math.abs(now[i] - before[i] - flicker) > limit * 0.6f;
            if (beyond[i]) many++;
            if (!changing[i]) continue;
            moving++;
            fields[i / ACROSS * FIELDS_Y / DOWN * FIELDS_X + i % ACROSS * FIELDS_X / ACROSS]++;
        }
        look.all = moving > ALL * N || many > ALL * N || everywhere() || slid(light);
        if (look.all) settleTo = Math.max(settleTo, atMs + SETTLE_MS);       // never shorter than the first look round a new place
        boolean settling = atMs < settleTo;
        Arrays.fill(done, false);
        if (!settling) gather(look);
        learn(s, light, settling);
        System.arraycopy(now, 0, before, 0, N);
        return look;
    }

    private boolean everywhere() {
        int touched = 0;
        for (int f : fields) if (f > OF_A_FIELD * N / fields.length) touched++;
        return touched >= ALL_FIELDS * fields.length;
    }

    /**
     * Whether the camera itself was moved a little: a tap on the table, a shaking shelf, a slow push. Then only the edges in the
     * picture change (the window's frame, the line of the floor), far too few patches for "everything at once", and they hang
     * together like a thing. But they all went the same way. So: by how much, across and down, would the usual picture have to
     * slide to become this one? Slide it that far and look again. If the two are then much more alike, and nearly all that stood
     * out is gone, the picture slid and nothing in it moved. Somebody walking through a room that stands still is not explained by any slide: the window and the
     * floor are where they were.
     *
     * <p>The slide is found the way one lines up two transparencies: where the picture gets brighter towards the right and is
     * now brighter than usual, it went left, and so on, summed over all patches and solved for the one slide that fits them
     * best; three times, each from where the last one ended. Large knocks need none of this, they change everything at once.</p>
     */
    private boolean slid(float light) {
        int stood = 0, touched = 0;
        Arrays.fill(fields, 0);
        for (int y = RIM; y < DOWN - RIM; y++) {
            for (int x = RIM; x < ACROSS - RIM; x++) {
                if (!beyond[y * ACROSS + x]) continue;
                stood++;
                if (fields[y * FIELDS_Y / DOWN * FIELDS_X + x * FIELDS_X / ACROSS]++ == 0) touched++;
            }
        }
        // A few patches in one corner of the picture tell nothing about the whole of it.
        if (stood < SLID_LEAST || touched < SLID_FIELDS) return false;
        float sx = 0, sy = 0;
        for (int turn = 0; turn < 3; turn++) {
            slide(sx, sy);
            double xx = N * 0.001, yy = xx, xy = 0, xd = 0, yd = 0;        // never nothing, so that a picture of lines one way has an answer too
            for (int y = RIM; y < DOWN - RIM; y++) {
                for (int i = y * ACROSS + RIM, end = (y + 1) * ACROSS - RIM; i < end; i++) {
                    float gx = (slidden[i + 1] - slidden[i - 1]) / 2, gy = (slidden[i + ACROSS] - slidden[i - ACROSS]) / 2;
                    float d = now[i] - light - slidden[i];
                    xx += gx * gx;
                    xy += gx * gy;
                    yy += gy * gy;
                    xd += gx * d;
                    yd += gy * d;
                }
            }
            double all = xx * yy - xy * xy;
            sx += (float) ((yy * xd - xy * yd) / all);
            sy += (float) ((xx * yd - xy * xd) / all);
            if (Math.abs(sx) > RIM - 1 || Math.abs(sy) > RIM - 1) return false;       // so far is not a little; the other rules see that
        }
        if (sx * sx + sy * sy < SLID_HARDLY * SLID_HARDLY) return false;
        slide(sx, sy);
        // Two things are asked of the slide. It must be real: slid, the two pictures differ by much less all over, edges and
        // even ground alike (a person who stood still and is half learned has an outline that a slide "explains", but the room
        // around them gets no better for it). And nothing sizeable may be left standing out: what is left is a thing.
        int left = 0;
        double was = 0, is = 0, out = 0;
        float forgive = SLID_EDGE * Math.min(0.5f, Math.max(Math.abs(sx), Math.abs(sy)));
        for (int y = RIM; y < DOWN - RIM; y++) {
            for (int i = y * ACROSS + RIM, end = (y + 1) * ACROSS - RIM; i < end; i++) {
                float before = now[i] - light - usual[i], after = now[i] - light - slidden[i];
                was += before * before;
                is += after * after;
                if (beyond[i]) out += before * before;
                // On an edge a patch is a mix of both sides, and how much of each is not known to the point: so much is forgiven there.
                float steep = Math.max(Math.abs(slidden[i + 1] - slidden[i - 1]), Math.abs(slidden[i + ACROSS] - slidden[i - ACROSS]));
                if (Math.abs(after) > BEYOND + BEYOND_WAVERS * waver[i] + forgive * steep) left++;
            }
        }
        return was - is >= SLID_BETTER * out && left * SLID_GONE <= stood;
    }

    /** The usual picture as it looks from {@code sx} patches further across and {@code sy} down, into {@link #slidden}. */
    private void slide(float sx, float sy) {
        int wx = (int) Math.floor(sx), wy = (int) Math.floor(sy);
        float fx = sx - wx, fy = sy - wy;
        for (int y = 0; y < DOWN; y++) {
            int y0 = Math.max(0, Math.min(DOWN - 1, y + wy)) * ACROSS, y1 = Math.max(0, Math.min(DOWN - 1, y + wy + 1)) * ACROSS;
            for (int x = 0; x < ACROSS; x++) {
                int x0 = Math.max(0, Math.min(ACROSS - 1, x + wx)), x1 = Math.max(0, Math.min(ACROSS - 1, x + wx + 1));
                slidden[y * ACROSS + x] = (usual[y0 + x0] * (1 - fx) + usual[y0 + x1] * fx) * (1 - fy) + (usual[y1 + x0] * (1 - fx) + usual[y1 + x1] * fx) * fy;
            }
        }
    }

    /** The groups of patches beyond their usual, where something in the group is changing now. */
    private void gather(Look look) {
        int count = 0;
        double sum = 0, sx = 0, sy = 0;
        for (int start = 0; start < N; start++) {
            if (!beyond[start] || done[start]) continue;
            int size = walk(start), alive = 0;
            for (int k = 0; k < size; k++) if (changing[group[k]]) alive++;
            // One or two patches are noise; a group that only stands there is something that was put down.
            boolean moves = size >= 3 && alive >= Math.max(1, size / 12);
            for (int k = 0; k < size; k++) {
                int at = group[k];
                if (!moves) {
                    beyond[at] = done[at] = false;
                    continue;
                }
                count++;
                sum += off[at];
                sx += off[at] * (at % ACROSS + 0.5);
                sy += off[at] * (at / ACROSS + 0.5);
                look.most = Math.max(look.most, off[at] / 255f);
                look.where[at] = (byte) Math.min(255, Math.round(off[at] * 4));
            }
        }
        if (count == 0) return;
        look.share = count / (float) N;
        look.change = (float) (sum / count / 255);
        look.x = (float) (sx / sum / ACROSS);
        look.y = (float) (sy / sum / DOWN);
        float size = (float) Math.cbrt(Math.min(1f, look.share * 4f));       // a quarter of the picture is as much as it gets
        float clear = 0.4f + 0.6f * (float) Math.min(1, sum / count / 24);
        look.level = Math.min(1f, (0.08f + 0.92f * size) * clear);
    }

    /** Every patch beyond its usual that hangs together with this one, into {@link #group}; how many. */
    private int walk(int start) {
        int size = 0;
        group[size++] = start;
        done[start] = true;
        for (int k = 0; k < size; k++) {
            int cx = group[k] % ACROSS, cy = group[k] / ACROSS;
            for (int y = Math.max(0, cy - 1); y <= Math.min(DOWN - 1, cy + 1); y++) {
                for (int x = Math.max(0, cx - 1); x <= Math.min(ACROSS - 1, cx + 1); x++) {
                    int n = y * ACROSS + x;
                    if (!beyond[n] || done[n]) continue;
                    done[n] = true;
                    group[size++] = n;
                }
            }
        }
        return size;
    }

    private void learn(float s, float light, boolean settling) {
        for (int i = 0; i < N; i++) {
            float d = now[i] - usual[i], a = Math.abs(d - light);
            if (settling) {
                usual[i] += d * share(s, 0.6f);
                if (a > waver[i]) waver[i] += (a - waver[i]) * share(s, 1.5f);
                continue;
            }
            boolean moves = done[i];
            usual[i] += d * share(s, moves ? LEARN_S * 3 : a > BEYOND ? STAYS_S : LEARN_S);
            waver[i] = Math.max(WAVER_LEAST, waver[i] + (a - waver[i]) * share(s, a <= waver[i] ? CALMER_S : moves ? WILDER_S : LEARN_S));
        }
    }

    private static float share(float s, float whole) {
        return 1f - (float) Math.exp(-s / whole);
    }

    /** By how much the picture as a whole is brighter than that one: the middle of all differences, which a thing in it does not shift. */
    private float middle(float[] than) {
        int[] steps = new int[1021];
        for (int i = 0; i < N; i++) steps[Math.round((now[i] - than[i]) * 2f) + 510]++;
        int seen = 0, k = 0;
        while (seen + steps[k] <= N / 2) seen += steps[k++];
        return (k - 510) / 2f;
    }

    private void patches(ByteBuffer luma, int width, int height, int rowStride, int pixelStride) {
        int end = luma.limit(), nx = ACROSS * POINTS, ny = DOWN * POINTS;
        Arrays.fill(now, 0f);
        for (int j = 0; j < ny; j++) {
            int row = (int) ((j + 0.5f) * height / ny) * rowStride, line = j / POINTS * ACROSS;
            for (int i = 0; i < nx; i++) {
                int at = row + (int) ((i + 0.5f) * width / nx) * pixelStride;
                if (at < end) now[line + i / POINTS] += luma.get(at) & 0xFF;
            }
        }
        for (int i = 0; i < N; i++) now[i] /= POINTS * POINTS;
    }
}
