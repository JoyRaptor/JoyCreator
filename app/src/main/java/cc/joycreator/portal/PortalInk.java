package cc.joycreator.portal;

/**
 * Black or white for what lies straight on the computer's picture: Joy Brush's rule (joybrush/core, IconContrast), which
 * looks at nine places behind each sign. Lighter than middle gray it is black, darker it is white, and it keeps its color
 * until the picture is well past the middle, so nothing flickers. One thing more here: on an edge between light and dark it
 * is white with a firm dark rim, as a soft shadow gets lost on white. Beside the picture is the wall, which is dark.
 */
final class PortalInk {
    private static final float MIDDLE = 50, KEEPS = 4, MIXED = 45;
    private static final int WALL = 0xFF05030F;

    private int[] seen;
    private int across, down;
    private float left, top, wide, tall;

    /** The picture, very small, and where on the page it lies. Null: nothing but the wall. */
    void behind(int[] pixels, int across, int down, float left, float top, float wide, float tall) {
        seen = pixels;
        this.across = across;
        this.down = down;
        slid(left, top, wide, tall);
    }

    /** The same picture, lying somewhere else by now. */
    void slid(float left, float top, float wide, float tall) {
        this.left = left;
        this.top = top;
        this.wide = wide;
        this.tall = tall;
    }

    /** One sign's color, which it keeps from one look to the next. */
    static final class Tone {
        private Boolean black;
        /** 0 white to 1 black, and 0 to 1 for the rim: they go there softly, see {@link #ease}. */
        float dark, rim;
        private float wantDark, wantRim;

        /** A step of the way; false once it is there. */
        boolean ease(float step) {
            dark += (wantDark - dark) * step;
            rim += (wantRim - rim) * step;
            if (Math.abs(wantDark - dark) + Math.abs(wantRim - rim) > .02f) return true;
            dark = wantDark;
            rim = wantRim;
            return false;
        }
    }

    void judge(Tone t, float x, float y, float w, float h) {
        float low = 101, high = -1;
        double sum = 0;
        for (int i = -1; i <= 1; i++) {
            for (int j = -1; j <= 1; j++) {
                double light = light(at(x + j * .4f * w, y + i * .4f * h));
                float l = lightness(light);
                low = Math.min(low, l);
                high = Math.max(high, l);
                sum += light;
            }
        }
        boolean mixed = high - low >= MIXED, first = t.black == null;
        float l = lightness(sum / 9);
        t.black = !mixed && (first ? l > MIDDLE : t.black ? l >= MIDDLE - KEEPS : l > MIDDLE + KEEPS);
        t.wantDark = t.black ? 1 : 0;
        t.wantRim = mixed ? 1 : 0;
        if (first) t.ease(1);
    }

    private int at(float x, float y) {
        if (seen == null || wide <= 0 || tall <= 0) return WALL;
        int i = (int) Math.floor((x - left) / wide * across), j = (int) Math.floor((y - top) / tall * down);
        return i < 0 || j < 0 || i >= across || j >= down ? WALL : seen[j * across + i];
    }

    private static double light(int c) {
        return .2126 * line(c >> 16 & 255) + .7152 * line(c >> 8 & 255) + .0722 * line(c & 255);
    }

    private static double line(int v) {
        double s = v / 255.0;
        return s <= .04045 ? s / 12.92 : Math.pow((s + .055) / 1.055, 2.4);
    }

    private static float lightness(double light) {
        return (float) (116 * (light > 216.0 / 24389 ? Math.cbrt(light) : (24389.0 / 27 * light + 16) / 116) - 16);
    }

    /** Between two colors. */
    static int mix(int a, int b, float t) {
        int out = 0;
        for (int s = 0; s <= 24; s += 8) out |= Math.round((a >>> s & 255) + ((b >>> s & 255) - (a >>> s & 255)) * t) << s;
        return out;
    }
}
