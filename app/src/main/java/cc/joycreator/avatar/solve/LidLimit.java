package cc.joycreator.avatar.solve;

import org.json.JSONObject;

/**
 * An upper and a lower lid that add up never close an eye by accident (the owner, 12-22: "the only risk is the eyes looking closed
 * with extreme expressions"). Happy lifts the lower lid, and Laugh, a squint or your face on the camera bring the upper one down on
 * top of it: past {@link #MOST} of the eye covered, the upper lid gives way first, so Happy's curve from below stays as he likes it.
 * What is meant to close still closes: a blink or a wink (from half shut on, the limit lets go), and the upper lid by
 * itself (Sleepy). The pilot's {@code AL.lidLimit} (al-solve.js), number for number.
 */
final class LidLimit {
    private LidLimit() {}

    /** The most of the eye's height two lids cover together, once the lower one is as high as Happy's ({@link #HAPPY}). */
    static final double MOST = 0.55;
    /** The same while the lower lid is no higher than Wary's ({@link #WARY}): that mood uses both, covers 0.67, and stays as it is. */
    static final double MOST_WARY = 0.68;
    /** How much of the eye the lower lid covers in those two moods (0.55 and 0.45 of its travel). */
    static final double HAPPY = 0.287, WARY = 0.213;

    /**
     * How far this lid moves (0..1 of its travel). {@code up}, {@code low}: how far each lid wants to go, the blink counted in;
     * {@code shut}: the blink the lids themselves make, 0..1. {@code upper}, {@code lower}: the eye's two lid nodes (null: no such lid).
     */
    static double of(boolean isUpper, double up, double low, double shut, JSONObject upper, JSONObject lower) {
        double want = isUpper ? up : low;
        if (low <= 0 || lower == null) return want;
        double lt = J.z(J.o(lower, "lid"), "travel"), ut = upper == null ? 0 : J.z(J.o(upper, "lid"), "travel");
        // A made lid (Lids) starts a gap outside the eye and its edge sags, so it travels further than the eye is high; a painted one starts at the eye.
        boolean made = upper != null && J.t(upper, "made");
        double h = ut / (made ? 1.494 : 0.85);
        if (!(h > 0) || !(lt > 0)) return want;
        double ua = ut / h, uo = made ? 0.139 : 0, la = lt / h, lo = made ? 0.12 : 0;
        double cu = Math.max(0, up * ua - uo), cl = Math.max(0, low * la - lo), sum = cu + cl;
        if (cl <= 0 || sum <= MOST) return want;
        double most = MOST_WARY + (MOST - MOST_WARY) * Math.max(0, Math.min(1, (cl - WARY) / (HAPPY - WARY)));
        double room = most + Math.max(0, cu - most) * (1 - Math.min(1, cl / 0.2));      // (an upper lid far down by itself gives way as the lower one comes up, not at once)
        double f = Math.max(0, Math.min(1, (shut - 0.5) / 0.4));
        f = f * f * (3 - 2 * f);
        room += (sum - room) * f;
        if (room >= sum) return want;
        double l = Math.min(cl, Math.max(HAPPY, room - cu)), u = Math.min(cu, room - l);
        return isUpper ? (cu > 0 ? (u + uo) / ua : up) : (l + lo) / la;
    }
}
