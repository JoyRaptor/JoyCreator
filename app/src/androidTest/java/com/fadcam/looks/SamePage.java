package com.fadcam.looks;

import android.graphics.Bitmap;
import android.graphics.Color;

/**
 * Is this the same page of words? A film's packing softens the rims of sharp letters: a page of large bold words is 3.8 % apart from its own
 * preview by {@link StateWalkMaskHand#LEVELS}, and two different pages only 3 to 5 %. Counted are only points that turned from paper to
 * letter or back: 0.6 % for the same page in the film, 2.4 to 3.3 % for another one.
 */
final class SamePage {
    private SamePage() { }

    private static final int TURNED = 80;
    static final double SAME = 0.01, OTHER = 0.02;

    static double apart(Bitmap a, Bitmap b) {
        int n = 0;
        for (int y = 0; y < a.getHeight(); y++) for (int x = 0; x < a.getWidth(); x++) {
            int p = a.getPixel(x, y), q = b.getPixel(x, y);
            if (Math.max(Math.abs(Color.red(p) - Color.red(q)), Math.max(Math.abs(Color.green(p) - Color.green(q)), Math.abs(Color.blue(p) - Color.blue(q)))) > TURNED) n++;
        }
        return n / (double) (a.getWidth() * a.getHeight());
    }

    static String pct(double share) { return Math.round(share * 1000) / 10.0 + " %"; }

    /** {@code film} shows the page of {@code preview}. */
    static void must(Look look, String what, Bitmap film, Bitmap preview) {
        double off = apart(film, preview);
        look.info(what + ": letters apart from the preview's page " + pct(off));
        if (off > SAME) throw new AssertionError(what + " shows another page than the preview: " + pct(off) + " apart");
    }

    static void differ(Bitmap a, Bitmap b) {
        double off = apart(a, b);
        if (off < OTHER) throw new AssertionError("NOTHING PROVEN: the two pages are only " + pct(off) + " apart");
    }
}
