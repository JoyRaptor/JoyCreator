package cc.joycreator.handoff;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * The light of what Joybot carries in the Beat Ball and the Banner Tow (FX1-c), laid into the show's
 * half-size light buffer by {@link HandoffRenderer}: the ball's glow, its short rays pulsing on the beat,
 * the motes of the room's light streaming into it; the banner's rope and the glow round each letter.
 * All in the leaving room's own colours. Only says WHAT light goes where: the renderer draws it.
 */
final class HandoffLoadsPaint {

    private HandoffLoadsPaint() {}

    private static final float TAU = (float) (Math.PI * 2.0);
    private static final int MOTES = 40;

    /** The renderer's light batch (light.frag): a glow (kind 0) or a spark (kind 1), dp, straight-alpha colours. */
    interface Light {
        void light(float x, float y, float hx, float hy, float rot,
                   float r1, float g1, float b1, float a1, float r2, float g2, float b2, float a2, float stop, float kind);
    }

    static void lights(int mode, @NonNull HandoffScript.Frame f, @NonNull HandoffMoves.Stage s, @NonNull float[] c1, @NonNull float[] c2,
                       @Nullable HandoffGlyphs glyphs, @NonNull float[] mote, @NonNull Light out) {
        HandoffLoads.Load l = f.load;
        if (mode == HandoffMoves.BALL) ball(l, f.t, s, c1, c2, mote, out);
        else if (mode == HandoffMoves.BANNER && l.n > 0) banner(l, s, c1, c2, glyphs, out);
    }

    private static void ball(HandoffLoads.Load l, float t, HandoffMoves.Stage s, float[] c1, float[] c2, float[] mote, Light out) {
        if (!l.ball) return;
        if (l.stream > 0f) {
            for (int i = 0; i < MOTES; i++) {
                HandoffLoads.mote(i, t, s, l.bx, l.by, l.stream, mote);
                if (mote[3] <= .01f) continue;
                float k = mote[4];
                out.light(s.mx(mote[0]), mote[1], mote[2], mote[2], 0f,
                        lerp(c1[0], c2[0], k), lerp(c1[1], c2[1], k), lerp(c1[2], c2[2], k), mote[3], 0f, 0f, 0f, 0f, 0f, 1f);
            }
        }
        float bx = s.mx(l.bx), r = Math.max(l.br, (l.bhx + l.bhy) * .25f);
        float pour = (1f - l.ba) / .35f;                        // 0 in his fists, 1 spread over the item
        float glowA = (.55f + .35f * l.beat) * Math.max(l.ba, .6f);
        out.light(bx, l.by, l.bhx * 1.25f + l.br * 1.3f + 6f, l.bhy * 1.25f + l.br * 1.3f + 6f, 0f,
                1f, .96f, .85f, glowA, c2[0], c2[1], c2[2], .55f * glowA, .3f, 0f);
        // short rays, longer on the beat, turning slowly; gone as it pours into the item
        float ra = (1f - pour) * l.gather;
        if (ra <= .02f) return;
        for (int q = 0; q < 10; q++) {
            float an = q / 10f * TAU + t * 3f * (s.mirror ? -1f : 1f);
            float len = r * (.35f + .35f * Math.abs((float) Math.sin(t * 6f + q))) * (1f + .6f * l.beat);
            float at = r * 1.15f + len * .5f;
            float[] c = (q & 1) == 0 ? c1 : c2;
            out.light(bx + (float) Math.cos(an) * at, l.by + (float) Math.sin(an) * at, len * .5f + 1f, 1.6f, an,
                    c[0], c[1], c[2], .9f * ra, c[0], c[1], c[2], .5f * ra, .5f, 0f);
        }
    }

    private static void banner(HandoffLoads.Load l, HandoffMoves.Stage s, float[] c1, float[] c2, @Nullable HandoffGlyphs glyphs, Light out) {
        if (l.lead >= 0 && l.la[l.lead] > 0f) rope(s.mx(l.ropeX), l.ropeY, s.mx(l.lx[l.lead]), l.ly[l.lead], l.la[l.lead], c1, c2, out);
        for (int j = 0; j + 1 < l.n; j++) {
            float a = Math.min(l.la[j], l.la[j + 1]) * (1f - Math.max(l.lay[j], l.lay[j + 1]));
            if (a > .01f) rope(s.mx(l.lx[j]), l.ly[j], s.mx(l.lx[j + 1]), l.ly[j + 1], a, c1, c2, out);
        }
        for (int j = 0; j < l.n; j++) {
            if (l.la[j] <= .01f || glyphs == null || j >= glyphs.aspect.length || glyphs.aspect[j] <= 0f) continue;
            float g = l.ls[j] * .75f;
            out.light(s.mx(l.lx[j]), l.ly[j], g, g, 0f, c2[0], c2[1], c2[2], .35f * l.la[j], c1[0], c1[1], c1[2], .12f * l.la[j], .4f, 0f);
        }
    }

    /** A thread of light from one point to another: the banner's rope. */
    private static void rope(float x0, float y0, float x1, float y1, float a, float[] c1, float[] c2, Light out) {
        float dx = x1 - x0, dy = y1 - y0, len = (float) Math.hypot(dx, dy);
        if (len < 1f) return;
        out.light((x0 + x1) * .5f, (y0 + y1) * .5f, len * .5f, 1.4f, (float) Math.atan2(dy, dx),
                c2[0], c2[1], c2[2], .7f * a, c1[0], c1[1], c1[2], .35f * a, .5f, 0f);
    }

    private static float lerp(float a, float b, float u) { return a + (b - a) * u; }
}
