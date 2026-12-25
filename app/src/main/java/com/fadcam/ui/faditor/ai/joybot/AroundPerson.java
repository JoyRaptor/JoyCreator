package com.fadcam.ui.faditor.ai.joybot;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Random;

/**
 * Hearts and stars round a person (P110): where each goes, and the drawing as SVG for {@link SvgPicture}. They sit just outside
 * the person's outline, never on the person, never on anyone else's face, never on each other and never over the photo's edge; near ones are bigger, some
 * smaller ones drift further out. The same photo always gets the same drawing. Pure Java, tested on the PC.
 */
public final class AroundPerson {
    private AroundPerson() { }

    /** One shape: its middle and radius in shares of the photo's shorter side, its turn in degrees. */
    public static final class Mark {
        public final double x, y, r, turn;
        public final boolean heart;
        public final int colour;

        Mark(double x, double y, double r, double turn, boolean heart, int colour) {
            this.x = x;
            this.y = y;
            this.r = r;
            this.turn = turn;
            this.heart = heart;
            this.colour = colour;
        }
    }

    private static final int[] HEARTS = {0xFF4D8D, 0xFF7AA8, 0xE8315B}, STARS = {0xFFC53D, 0xFFE08A, 0xFFFFFF};

    /**
     * @param people everyone found, {@code who} among them: the marks keep off the others too, and in a crowd at least off
     *               their faces
     * @param w      the photo's size (the marks are placed in its shape)
     * @param hearts and stars: which shapes; both alternate
     * @param colour 0xRRGGBB for all of them, or null for pinks and golds
     */
    @NonNull
    public static List<Mark> place(@NonNull PersonCut.Person who, @NonNull List<PersonCut.Person> people, int w, int h,
                                   boolean hearts, boolean stars, @Nullable Integer colour) {
        List<PersonCut.Person> others = new ArrayList<>(people);
        others.remove(who);
        List<Mark> clear = place(who, others, false, w, h, hearts, stars, colour);
        return others.isEmpty() || clear.size() >= ENOUGH ? clear : place(who, others, true, w, h, hearts, stars, colour);
    }

    /** Fewer than this look forgotten rather than drawn round someone. */
    private static final int ENOUGH = 14;

    private static List<Mark> place(PersonCut.Person who, List<PersonCut.Person> others, boolean facesOnly, int w, int h,
                                    boolean hearts, boolean stars, @Nullable Integer colour) {
        // A grid of square cells over the photo, 200 on its longer side, with each cell's distance to the person.
        double cell = Math.max(w, h) / 200.0, side = Math.min(w, h) / cell;
        int gw = Math.max(1, (int) Math.round(w / cell)), gh = Math.max(1, (int) Math.round(h / cell));
        float[] far = distances(who, gw, gh), free = new float[gw * gh];
        java.util.Arrays.fill(free, 1e6f);
        for (PersonCut.Person p : others) {
            float[] d = distances(facesOnly ? head(p) : p, gw, gh);
            for (int i = 0; i < d.length; i++) free[i] = Math.min(free[i], d[i]);
        }
        List<Integer> cells = new ArrayList<>();
        for (int i = 0; i < gw * gh; i++) if (far[i] > 0) cells.add(i);
        java.util.Collections.shuffle(cells, new Random(110));
        Random rnd = new Random(110);
        List<Mark> out = new ArrayList<>();
        // Big ones against the outline first, then middle ones, then small ones further out.
        double[] radius = {0.055, 0.038, 0.022}, reach = {0.6, 1.6, 4.5};
        int[] most = {10, 12, 16};
        for (int tier = 0; tier < 3; tier++) {
            double r = radius[tier] * side;
            int placed = 0;
            for (int i : cells) {
                if (placed == most[tier]) break;
                double x = i % gw + 0.5, y = i / gw + 0.5, d = far[i];
                double turnRoom = r * 1.15;   // a turned shape's corners
                if (d < turnRoom || d > turnRoom + reach[tier] * r || free[i] < turnRoom) continue;
                if (x < turnRoom || y < turnRoom || x > gw - turnRoom || y > gh - turnRoom) continue;
                boolean apart = true;
                for (Mark m : out) apart &= Math.hypot(m.x * side - x, m.y * side - y) > m.r * side + r + 0.012 * side;
                if (!apart) continue;
                boolean heart = hearts && (!stars || (out.size() % 2 == 0));
                int[] tones = heart ? HEARTS : STARS;
                out.add(new Mark(x / side, y / side, r / side, rnd.nextInt(41) - 20, heart,
                        colour != null ? colour & 0xFFFFFF : tones[rnd.nextInt(tones.length)]));
                placed++;
            }
        }
        return out;
    }

    /** The person down to the shoulders: the top part of the outline, a little more than a standing one's head. */
    private static PersonCut.Person head(PersonCut.Person p) {
        float[] m = p.mask.clone();
        double tall = (p.bottom - p.top) * p.h, wide = (p.right - p.left) * p.w;
        int end = (int) Math.ceil(p.top * p.h + Math.max(tall * 0.22, Math.min(tall, wide) * 0.4));
        java.util.Arrays.fill(m, Math.min(m.length, Math.max(0, end) * p.w), m.length, 0f);
        return new PersonCut.Person(m, p.w, p.h);
    }

    /** The marks as a see-through picture the photo's size. */
    @NonNull
    public static String svg(@NonNull List<Mark> marks, int w, int h) {
        double side = Math.min(w, h);
        StringBuilder b = new StringBuilder("<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 " + w + " " + h + "\">");
        for (Mark m : marks) {
            b.append(String.format(Locale.US, "<path transform=\"translate(%.2f %.2f) rotate(%.1f) scale(%.3f)\" fill=\"#%06X\""
                    + " stroke=\"#%s\" stroke-width=\"0.12\" d=\"%s\"/>", m.x * side, m.y * side, m.turn, m.r * side, m.colour,
                    m.colour == 0xFFFFFF ? "FFC53D" : "FFFFFF", m.heart ? HEART : STAR));
        }
        return b.append("</svg>").toString();
    }

    /** Both inside a circle of radius 1 with their outline. */
    static final String HEART = "M0,0.88 C-0.35,0.6 -0.88,0.25 -0.88,-0.2 C-0.88,-0.75 -0.2,-0.85 0,-0.35 C0.2,-0.85 0.88,-0.75 0.88,-0.2"
            + " C0.88,0.25 0.35,0.6 0,0.88 Z";
    static final String STAR = star();

    private static String star() {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < 10; i++) {
            double a = Math.PI * (i / 5.0 - 0.5), r = i % 2 == 0 ? 0.92 : 0.42;
            b.append(i == 0 ? "M" : " L").append(String.format(Locale.US, "%.3f,%.3f", r * Math.cos(a), r * Math.sin(a)));
        }
        return b.append(" Z").toString();
    }

    /** Each cell's distance, in cells, to the nearest cell the person covers (0 on the person); two sweeps, near enough. */
    static float[] distances(@NonNull PersonCut.Person who, int gw, int gh) {
        float[] d = new float[gw * gh];
        for (int y = 0; y < gh; y++) {
            for (int x = 0; x < gw; x++) {
                // Any point of the mask in this cell counts, so a thin arm is not stepped over.
                int x0 = x * who.w / gw, x1 = Math.max(x0 + 1, (x + 1) * who.w / gw);
                int y0 = y * who.h / gh, y1 = Math.max(y0 + 1, (y + 1) * who.h / gh);
                boolean on = false;
                for (int my = y0; my < Math.min(y1, who.h) && !on; my++) {
                    for (int mx = x0; mx < Math.min(x1, who.w) && !on; mx++) on = who.mask[my * who.w + mx] >= 0.3f;
                }
                d[y * gw + x] = on ? 0f : 1e6f;
            }
        }
        float s = (float) Math.sqrt(2);
        for (int y = 0; y < gh; y++) {
            for (int x = 0; x < gw; x++) {
                int i = y * gw + x;
                if (x > 0) d[i] = Math.min(d[i], d[i - 1] + 1);
                if (y > 0) d[i] = Math.min(d[i], d[i - gw] + 1);
                if (x > 0 && y > 0) d[i] = Math.min(d[i], d[i - gw - 1] + s);
                if (x < gw - 1 && y > 0) d[i] = Math.min(d[i], d[i - gw + 1] + s);
            }
        }
        for (int y = gh - 1; y >= 0; y--) {
            for (int x = gw - 1; x >= 0; x--) {
                int i = y * gw + x;
                if (x < gw - 1) d[i] = Math.min(d[i], d[i + 1] + 1);
                if (y < gh - 1) d[i] = Math.min(d[i], d[i + gw] + 1);
                if (x < gw - 1 && y < gh - 1) d[i] = Math.min(d[i], d[i + gw + 1] + s);
                if (x > 0 && y < gh - 1) d[i] = Math.min(d[i], d[i + gw - 1] + s);
            }
        }
        return d;
    }
}
