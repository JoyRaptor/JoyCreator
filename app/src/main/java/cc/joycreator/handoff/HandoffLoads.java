package cc.joycreator.handoff;

import static cc.joycreator.handoff.HandoffMoves.CHEST_X;
import static cc.joycreator.handoff.HandoffMoves.CHEST_Y;
import static cc.joycreator.handoff.HandoffMoves.FIST_X;
import static cc.joycreator.handoff.HandoffMoves.FIST_Y;
import static cc.joycreator.handoff.HandoffMoves.PI;
import static cc.joycreator.handoff.HandoffMoves.PULL_CELL;
import static cc.joycreator.handoff.HandoffMoves.TAU;
import static cc.joycreator.handoff.HandoffMoves.cl;
import static cc.joycreator.handoff.HandoffMoves.env;
import static cc.joycreator.handoff.HandoffMoves.io;
import static cc.joycreator.handoff.HandoffMoves.lerp;
import static cc.joycreator.handoff.HandoffMoves.ss;

/**
 * What Joybot carries in the two moves the owner picked on 10 Dec for FX1-c (options page
 * {@code UI-Joybot-pairing-flight-sends-options.html}, section C), and where he flies with it. Pure
 * maths, no Android: checked on the PC by {@code tools/jvm-harness/HandoffMovesTest}.
 *
 * <ul>
 *   <li><b>Beat Ball</b> (VisLab to Studio): the leaving room's own light streams in from the whole
 *       screen into a ball at his fists, which pulses on a steady beat with short rays; he carries it
 *       round a big loop into the next room, and it pours into the new item's rectangle.</li>
 *   <li><b>Banner Tow</b> (TextLab to Studio): the title's letters peel off the room one by one, string
 *       out behind his fists and follow his path, each a little later than the one before, swaying;
 *       at the landing they lie down in a line on the new item.</li>
 * </ul>
 *
 * <p>Both are made of the leaving room's own stuff (its gradient, its picture, its words), never stickers.
 * Everything here is in the move's own space, as in {@link HandoffMoves}; the drawing mirrors it.</p>
 */
final class HandoffLoads {

    private HandoffLoads() {}

    /** At most this many letters fly: a long title keeps its first twelve. */
    static final int MAX_LETTERS = 12;
    /** An empty title flies as this word. */
    static final String FALLBACK = "TITLE";
    /** The ball's beat: a steady 1.6 a second (the show has no sound to follow). */
    static final float BEAT_HZ = 1.6f;
    /** Shares of the move: the ball gathers until here; the last letter has peeled by here. He can wait at either. */
    static final float GATHER = .40f, PEEL_END = .36f;
    /** One beat of his waiting loop, s: two pulses of the ball; a slow swing of the banner. */
    static final float BALL_BEAT_S = 2f / BEAT_HZ, BANNER_BEAT_S = 1.2f;
    /** Shares of the landing before the slap: the ball leaves his fists for the item; he lets go of the banner. */
    static final float BALL_GO = .70f, LET_GO = .62f;
    /** Where the title sits in the leaving room, a share of the screen down (TextLab's preview, as on the page). */
    static final float ROW_Y = .47f;

    private static float sin(float a) { return (float) Math.sin(a); }
    private static float cos(float a) { return (float) Math.cos(a); }

    /** The letters that fly: the title's own characters, spaces kept as gaps, at most {@link #MAX_LETTERS}. */
    static String[] letters(String word) {
        String w = word == null ? "" : word.trim().replaceAll("\\s+", " ");
        if (w.isEmpty()) w = FALLBACK;
        int n = Math.min(MAX_LETTERS, w.codePointCount(0, w.length()));
        String[] out = new String[n];
        for (int k = 0, i = 0; k < n; k++) {
            int cp = w.codePointAt(i);
            out[k] = new String(Character.toChars(cp));
            i += Character.charCount(cp);
        }
        return out;
    }

    /**
     * The beat, 0..1: a quick swell and a slower fall each beat. Continuous (it starts and ends each beat
     * at nothing), so the ball throbs and never jumps.
     */
    static float beat(float t) {
        float f = t * BEAT_HZ;
        f -= (float) Math.floor(f);
        return f < .12f ? ss(0f, .12f, f) : (float) Math.exp(-6.0 * (f - .12f)) * (1f - ss(.9f, 1f, f));
    }

    // ── his path ────────────────────────────────────────────────────────────

    private static final float[][] P = new float[6][3];

    private static void pt(HandoffMoves.Stage s, int i, float x, float y, float sc) { P[i][0] = s.x(x); P[i][1] = s.y(y); P[i][2] = sc; }

    /** His waiting loop: a swing out and back that is exactly home at the end of every beat (he leaves only there). */
    private static void loop(HandoffMoves.Stage s, float ht, float beatS, float rx, float ry, HandoffMoves.Pose o) {
        float k = env(ht), a = TAU * ht / beatS;
        o.x += s.x(rx) * k * sin(a);
        o.y -= s.y(ry) * k * .5f * (1f - cos(a));
    }

    /** The move itself for the ball and the banner ({@link HandoffMoves#mainPose}). */
    static void mainPose(HandoffMoves.Stage s, int m, float u, boolean hold, float ht, HandoffMoves.Pose o) {
        o.reset();
        if (m == HandoffMoves.BALL) {
            if (u <= GATHER || hold) {               // the light streams in to his fists: he holds still enough to catch it, curling a little
                float a = cl(u / GATHER), sa = sin(PI * a);
                o.set(s.x(180f) + s.x(22f) * sa * sa, s.y(300f) + s.y(14f) * sin(TAU * a) * sa, 2.4f);
                if (hold) loop(s, ht, BALL_BEAT_S, 24f, 18f, o);
                o.fx = HandoffMoves.FX_HOVER;
            } else {                           // and round a big loop with it, toward where the next room comes from
                float a = io((u - GATHER) / (1f - GATHER));
                pt(s, 0, 180f, 300f, 2.4f); pt(s, 1, 262f, 450f, 2.6f); pt(s, 2, 196f, 600f, 2.5f);
                pt(s, 3, 74f, 540f, 2.4f); pt(s, 4, 70f, 380f, 2.2f); pt(s, 5, 140f, 300f, 2.1f);
                HandoffMoves.curve(P, 6, a, o);
                o.rot = -.3f * sin(PI * a);
            }
            o.act = HandoffMoves.ACT_OOPS;
            o.carry = true;
            return;
        }
        float bx, by, sc, rot = 0f;
        if (u <= PEEL_END || hold) {                 // above the row's end, drifting along it as the letters peel off into his train
            float a = cl(u / PEEL_END);
            o.set(lerp(s.x(300f), s.x(240f), ss(0f, 1f, a)), s.y(270f) - s.y(22f) * sin(PI * a), 2.3f);
            if (hold) loop(s, ht, BANNER_BEAT_S, 28f, 18f, o);
            bx = o.x; by = o.y; sc = 2.3f;
        } else {                               // the tow: a big S across the screen, the banner snaking behind
            float a = io((u - PEEL_END) / (1f - PEEL_END));
            pt(s, 0, 240f, 270f, 2.3f); pt(s, 1, 100f, 300f, 2.6f); pt(s, 2, 70f, 500f, 2.5f);
            pt(s, 3, 210f, 610f, 2.4f); pt(s, 4, 300f, 470f, 2.2f);
            HandoffMoves.curve(P, 5, a, o);
            bx = o.x; by = o.y; sc = o.sc;
            rot = .22f * sin(PI * a);
        }
        tow(o, s, bx, by, rot, sc);
    }

    /** He tows with his fists behind him: his body at {@code bx, by}, the banner's rope in his fists. */
    static void tow(HandoffMoves.Pose o, HandoffMoves.Stage s, float bx, float by, float rot, float sc) {
        float size = s.cell * PULL_CELL * sc;
        float dx = -FIST_X * size, dy = -FIST_Y * size;      // as grab() with no flip: the body sits this far from the fists
        float c = cos(rot), sn = sin(rot);
        HandoffMoves.grab(o, s, bx - (dx * c - dy * sn), by - (dx * sn + dy * c), rot, false, sc);
        o.fx = HandoffMoves.FX_FLY;
    }

    // ── what he carries ─────────────────────────────────────────────────────

    /** The load this frame, in the move's space (dp). */
    static final class Load {
        /** The ball: its centre, radius, and (as it pours into the item) its half width and height; how bright. */
        boolean ball;
        float bx, by, br, bhx, bhy, ba = 1f;
        /** 0..1 how much light has gathered; 0..1 how strongly it is still streaming in; the beat, 0..1. */
        float gather, stream, beat;
        /** The letters, in reading order: centre, height, turn, opacity. */
        int n;
        final float[] lx = new float[MAX_LETTERS], ly = new float[MAX_LETTERS], ls = new float[MAX_LETTERS],
                lr = new float[MAX_LETTERS], la = new float[MAX_LETTERS];
        /** The rope runs from his fists ({@code ropeX, ropeY}) to the first letter of the train ({@code lead}); -1: no rope. */
        float ropeX, ropeY;
        int lead = -1;
        /** How far each letter lies in the line on the item, 0..1 (the rope between letters fades with it). */
        final float[] lay = new float[MAX_LETTERS];

        void clear() { ball = false; stream = 0f; gather = 0f; n = 0; lead = -1; }
    }

    /** Where the ball sits: in his fists at his chest (as the Vacuum's ball). */
    static float chestX(HandoffMoves.Pose o, HandoffMoves.Stage s) {
        float size = s.cell * o.sc, lx = CHEST_X * size * (o.flip ? -1f : 1f), ly = CHEST_Y * size + .02f * size;
        return o.x + lx * cos(o.rot) - ly * sin(o.rot);
    }

    static float chestY(HandoffMoves.Pose o, HandoffMoves.Stage s) {
        float size = s.cell * o.sc, lx = CHEST_X * size * (o.flip ? -1f : 1f), ly = CHEST_Y * size + .02f * size;
        return o.y + lx * sin(o.rot) + ly * cos(o.rot);
    }

    /**
     * The Beat Ball this frame. {@code u}: through the move; {@code landA}: through the landing, 1 at the
     * slap. Before the move and after the slap there is no ball (the item glows in its place).
     */
    static void ball(HandoffMoves.Stage s, HandoffScript.Phase ph, float u, boolean hold, float landA, float t,
                     HandoffMoves.Pose o, Load l) {
        l.clear();
        l.beat = beat(t);
        if (ph != HandoffScript.Phase.MAIN && (ph != HandoffScript.Phase.LAND || landA >= 1f)) return;
        boolean main = ph == HandoffScript.Phase.MAIN;
        float g = main ? ss(0f, GATHER, u) : 1f, appear = main ? ss(0f, .1f, u) : 1f;
        l.gather = g;
        // it keeps streaming while he waits (never a freeze), and tails off as he carries it away
        l.stream = main ? (hold ? 1f : 1f - ss(GATHER * .85f, GATHER * 1.2f, u)) : 0f;
        float r = .17f * s.cell * o.sc * (.3f + .7f * g) * appear * (1f + .18f * l.beat);
        float cx = chestX(o, s), cy = chestY(o, s);
        float k = main ? 0f : ss(BALL_GO, 1f, landA);         // into the item: it leaves his fists and spreads to the item's shape
        l.ball = r > .01f;
        l.bx = lerp(cx, s.itemCx(), k);
        l.by = lerp(cy, s.itemCy(), k);
        l.br = r * (1f - .85f * k);
        l.bhx = lerp(r, (s.itemR - s.itemL) * .5f, k);
        l.bhy = lerp(r, (s.itemB - s.itemT) * .5f, k);
        l.ba = 1f - .35f * k;
    }

    /**
     * The Banner Tow's train. It has a memory (each letter follows the one before it on a rope, so the
     * train traces his path a little later letter by letter), so it is stepped by the script's clock.
     */
    static final class Banner {
        String[] text = letters(null);
        private final float[] px = new float[MAX_LETTERS], py = new float[MAX_LETTERS];
        private final boolean[] off = new boolean[MAX_LETTERS], joined = new boolean[MAX_LETTERS];
        private float last = -1f;

        void setWord(String w) {
            text = letters(w);
            for (int i = 0; i < MAX_LETTERS; i++) { off[i] = false; joined[i] = false; }
        }

        int count() { return text.length; }

        /** When the letter {@code c}-th in the train peels, a share of the move. */
        static float peelAt(int c, int n) { return .03f + .27f * c / Math.max(1, n - 1); }

        /** Letter heights, dp: in the room, in the train, lying on the item. */
        static float rowAdvance(HandoffMoves.Stage s, int n) { return Math.min(Math.min(.8f * s.w / n, .14f * s.w), 54f); }
        static float trainSize(HandoffMoves.Stage s) { return 34f * HandoffMoves.clamp(s.w / 360f, 1f, 1.4f); }
        /** The rope between letters: long enough that the banner strings out well clear of him at twice his size. */
        static float gap(HandoffMoves.Stage s) { return 1.25f * trainSize(s); }
        static float lineSize(HandoffMoves.Stage s, int n) {
            float wd = s.itemR - s.itemL, ht = s.itemB - s.itemT;
            return HandoffMoves.clamp(Math.min(ht * .8f, 1.25f * wd / n), 10f, 44f);
        }

        /** Reading letter {@code j} in the room's title, centre (move space). */
        static float rowX(HandoffMoves.Stage s, int j, int n) {
            return s.mx(.5f * s.w + (j - (n - 1) * .5f) * rowAdvance(s, n));
        }

        /** Reading letter {@code j} lying on the item: left to right as read, whichever way the move is mirrored. */
        static float lineX(HandoffMoves.Stage s, int j, int n) {
            float step = (s.itemR - s.itemL) / n;
            return s.mirror ? s.itemR - (j + .5f) * step : s.itemL + (j + .5f) * step;
        }

        /**
         * One frame of the banner. {@code u}: through the move; {@code landA}: through the landing (1 at the slap);
         * {@code since}: seconds since the slap; {@code clock}: the show's seconds (the train's own step).
         */
        void step(HandoffMoves.Stage s, HandoffScript.Phase ph, float u, float landA, float since, float clock,
                  HandoffMoves.Pose o, Load l) {
            float dt = last < 0f ? 0f : Math.max(0f, clock - last);
            last = clock;
            int n = text.length;
            l.clear();
            l.n = n;
            l.beat = beat(clock);
            boolean before = ph == HandoffScript.Phase.ASK || ph == HandoffScript.Phase.LAUNCH || ph == HandoffScript.Phase.RETREAT;
            boolean main = ph == HandoffScript.Phase.MAIN, land = ph == HandoffScript.Phase.LAND;
            boolean after = !before && !main && !land;               // HOME, DONE: lying on the item, fading as the real title takes over
            float rowY = ROW_Y * s.h, gap = gap(s), ts = trainSize(s), rs = rowAdvance(s, n) * 1.2f, ls = lineSize(s, n);
            float k0 = 1f - (float) Math.exp(-dt * 9.0), k1 = 1f - (float) Math.exp(-dt * 3.0);
            boolean held = o.hand && (main || land);
            if (held) { l.ropeX = o.hx; l.ropeY = o.hy; }
            for (int c = 0; c < n; c++) {
                // the reading letter c-th in the train: the end of the title nearest him (the right, in the move's space) peels first
                int j = s.mirror ? c : n - 1 - c;
                float rx = rowX(s, j, n);
                float st = peelAt(c, n);
                if (before || (main && u < st)) {                   // still in the room's title: not drawn (the room shows it)
                    px[c] = rx; py[c] = rowY; off[c] = false; joined[c] = false;
                    l.lx[j] = rx; l.ly[j] = rowY; l.ls[j] = rs; l.lr[j] = 0f; l.la[j] = 0f; l.lay[j] = 0f;
                    continue;
                }
                if (!off[c]) { off[c] = true; px[c] = rx; py[c] = rowY; }
                // the rope: the first letter hangs from his fists, every other from the letter before it
                boolean lead = c == 0 ? held : true;
                if (lead) {
                    float qx = c == 0 ? o.hx : px[c - 1], qy = c == 0 ? o.hy : py[c - 1];
                    float dx = px[c] - qx, dy = py[c] - qy, len = (float) Math.hypot(dx, dy);
                    if (len > 1e-3f) {
                        float tx = qx + dx / len * gap, ty = qy + dy / len * gap;
                        if (!joined[c]) {                           // flying up from the title to its place in the train
                            px[c] += (tx - px[c]) * k0; py[c] += (ty - py[c]) * k0;
                            if (Math.hypot(px[c] - qx, py[c] - qy) <= gap * 1.05f) joined[c] = true;
                        } else if (len > gap) {                     // taut: it is pulled along exactly a rope's length behind
                            px[c] = tx; py[c] = ty;
                        } else if (len < .55f * gap) {              // slack: the rope sags where it is, but letters never pile up
                            float nx = qx + dx / len * .55f * gap, ny = qy + dy / len * .55f * gap;
                            px[c] += (nx - px[c]) * k1; py[c] += (ny - py[c]) * k1;
                        }
                    }
                }
                float kk = main ? ss(st, st + .15f, u) : 1f;        // from title size to train size
                float a0 = .40f + .30f * c / Math.max(1, n - 1);
                float lay = after ? 1f : land ? ss(a0, a0 + .30f, landA) : 0f;
                // a sway across the rope, growing down the train
                float qx = c == 0 ? (held ? o.hx : px[c]) : px[c - 1], qy = c == 0 ? (held ? o.hy : py[c] - 1f) : py[c - 1];
                float dx = px[c] - qx, dy = py[c] - qy, len = Math.max(1e-3f, (float) Math.hypot(dx, dy));
                float sway = sin(clock * 5f - c * .8f) * (3f + 4f * c / Math.max(1, n - 1)) * kk * (1f - lay);
                float sx = px[c] - dy / len * sway, sy = py[c] + dx / len * sway;
                l.lx[j] = lerp(sx, lineX(s, j, n), lay);
                l.ly[j] = lerp(sy, s.itemCy(), lay);
                l.ls[j] = lerp(lerp(rs, ts, kk), ls, lay);
                l.lr[j] = .22f * sin(clock * 5f - c * .8f + 1.2f) * kk * (1f - lay);
                l.la[j] = after ? 1f - ss(0f, .35f, since) : main ? ss(st, st + .04f, u) : 1f;
                l.lay[j] = lay;
            }
            l.lead = held && n > 0 ? (s.mirror ? 0 : n - 1) : -1;
        }
    }

    /** The share of the title that has peeled off the room this frame (the room dims its row by it). */
    static float lifted(HandoffScript.Phase ph, float u) {
        return ph == HandoffScript.Phase.MAIN ? cl(u / PEEL_END) : 0f;
    }

    /**
     * One mote of the room's light streaming into the ball: {x, y, size, opacity, colour 0..1 along the
     * room's gradient}. Each mote comes from somewhere else on the screen every time round, so the whole
     * room drains into the ball, not a ring of the same few.
     */
    static void mote(int i, float t, HandoffMoves.Stage s, float toX, float toY, float strength, float[] out) {
        float period = .75f, f = t / period + hash(i * 1.37f);
        float cycle = (float) Math.floor(f), a = f - cycle;
        float sx = hash(i * 7.1f + cycle * 13.3f) * s.w, sy = hash(i * 3.3f + cycle * 5.9f + 2f) * s.h;
        float e = a * a * (3f - 2f * a);
        float dx = toX - sx, dy = toY - sy, len = Math.max(1f, (float) Math.hypot(dx, dy));
        float swirl = sin(PI * a) * Math.min(40f, .18f * len);     // a curl on the way in, not a straight line
        out[0] = lerp(sx, toX, e) - dy / len * swirl;
        out[1] = lerp(sy, toY, e) + dx / len * swirl;
        out[2] = 2.2f + 2.6f * hash(i * 1.9f) * (1f - .5f * a);
        out[3] = strength * sin(PI * a) * (.55f + .45f * hash(i * 4.1f + cycle));
        out[4] = sy / s.h;
    }

    static float hash(float n) { float v = (float) Math.sin(n * 12.9898f) * 43758.547f; return v - (float) Math.floor(v); }
}
