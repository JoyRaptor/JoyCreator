package cc.joycreator.avatar.emu;

import android.graphics.Bitmap;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.DrawableContainer;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.graphics.drawable.LayerDrawable;
import android.view.View;
import android.view.ViewGroup;
import android.widget.HorizontalScrollView;
import android.widget.TextView;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The room's look measured, not judged by eye (AVA look, 12-05; the owner, 11-28: "blank spots, terrible layout, emoji buttons,
 * off spec round overs ... doesnt look at all like the studio"). Every window the app shows (the room and any sheet over it) is
 * walked and five rules of Studio's look are checked, each against Studio's own numbers ({@code SheetKit}):
 * <ol>
 *   <li><b>described</b>: every control that answers a tap has a content description or a hover label (the owner's rule: it
 *       becomes its hover label for the pen and the mouse);</li>
 *   <li><b>on screen</b>: no view runs past the screen's side unless it sits in a row that scrolls sideways (a cut-off control);</li>
 *   <li><b>no typed glyphs</b>: no emoji, arrow or symbol typed as a button's text (Studio draws icons from its icon font);</li>
 *   <li><b>pills</b>: a fully round control is one of Studio's two pill heights, 32 dp (a chip, {@code SheetKit.chip}) or 36 dp
 *       (a button, {@code SheetKit.pillButton});</li>
 *   <li><b>round overs</b>: every rounded box has one of Studio's corners: 8 dp (a row or card, {@code ROW_RADIUS_DP}), 20 dp
 *       (a sheet), or fully round (a pill, a dot).</li>
 * </ol>
 * And from a picture: <b>no blank half</b>: the right half of the card under the stage shows something.
 * Problems are kept once each (the first card that showed them), so a run lists what is wrong, not the same thing 40 times.
 */
final class LookSweep {
    /** problem -> the first card it was seen on. */
    final Map<String, String> found = new LinkedHashMap<>();
    private final float dp;
    private final int screenW;

    LookSweep(float density, int screenWidth) {
        dp = density;
        screenW = screenWidth;
    }

    /** Walks every window the app shows now. Run on the main thread. */
    void views(String card) {
        List<View> roots = android.view.inspector.WindowInspector.getGlobalWindowViews();
        for (View r : roots) if (r.isAttachedToWindow() && r.getVisibility() == View.VISIBLE) walk(r, card, false);
    }

    private void walk(View v, String card, boolean inSideways) {
        if (v.getVisibility() != View.VISIBLE || v.getAlpha() == 0f) return;
        // (the dialog kit's Joybot flies in from past the screen's edge on purpose, 12-04 picks: not a control, not the room's look)
        if (v.getClass().getSimpleName().equals("DialogJoybot")) return;
        if (v.getWidth() > 0 && v.getHeight() > 0 && v.isShown()) check(v, card, inSideways);
        if (v instanceof ViewGroup) {
            boolean side = inSideways || v instanceof HorizontalScrollView || v.canScrollHorizontally(1) || v.canScrollHorizontally(-1);
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) walk(g.getChildAt(i), card, side);
        }
    }

    private void check(View v, String card, boolean inSideways) {
        String who = name(v);
        if (v.hasOnClickListeners() && v.isEnabled() && empty(v.getContentDescription()) && empty(v.getTooltipText()))
            add("no description on a control: " + who, card);
        if (!inSideways && v.getParent() instanceof View) {
            int[] at = new int[2];
            v.getLocationOnScreen(at);
            Rect vis = new Rect();
            if (v.getGlobalVisibleRect(vis) && (at[0] < -Math.round(2 * dp) || at[0] + v.getWidth() > screenW + Math.round(2 * dp)))
                add("runs past the screen's side (" + at[0] + " to " + (at[0] + v.getWidth()) + " of " + screenW + " px): " + who, card);
        }
        if (v instanceof HorizontalScrollView && ((HorizontalScrollView) v).getChildCount() > 0
                && ((HorizontalScrollView) v).getChildAt(0).getWidth() > v.getWidth() + dp && !v.isHorizontalFadingEdgeEnabled())
            add("a sideways row that cuts its last chip instead of fading at the edge (as Studio's tab strip): " + firstWords(v) + " in "
                    + name((View) v.getParent()), card);
        if (v instanceof TextView) {
            CharSequence t = ((TextView) v).getText();
            String g = glyph(t);
            if (g != null) add("a typed glyph (" + g + ") as text: " + who, card);
            android.text.Layout lay = ((TextView) v).getLayout();
            int room = v.getWidth() - v.getPaddingLeft() - v.getPaddingRight()
                    - (((TextView) v).getCompoundDrawablesRelative()[0] != null ? ((TextView) v).getCompoundDrawablePadding()
                    + ((TextView) v).getCompoundDrawablesRelative()[0].getBounds().width() : 0);
            if (lay != null && t.length() > 0 && lay.getLineCount() == 1 && lay.getEllipsisCount(0) == 0
                    && lay.getLineWidth(0) > room + 2 * dp)
                add("words cut off (" + Math.round(lay.getLineWidth(0) / dp) + " dp of words in " + Math.round(room / dp) + " dp): " + who, card);
            // ...and words ended in dots ("Shoulder sensiti...", look part 3). A layer's own name from the file may be long: the
            // list's rows are the one place dots are right (the name is the user's, not the room's).
            if (lay != null && t.length() > 0 && !inList(v)) {
                for (int ln = 0; ln < lay.getLineCount(); ln++)
                    if (lay.getEllipsisCount(ln) > 0) {
                        add("words end in dots (\"" + t + "\" in " + Math.round(room / dp) + " dp): " + who, card);
                        break;
                    }
            }
        }
        GradientDrawable gd = rounded(v.getBackground());
        if (gd != null && gd.getShape() == GradientDrawable.RECTANGLE) {
            float r = radius(gd);
            float minSide = Math.min(v.getWidth(), v.getHeight());
            boolean pill = r >= minSide / 2f - dp;
            float rdp = r / dp;
            boolean mark = v.getWidth() <= 24 * dp && v.getHeight() <= 24 * dp;      // a tick box or a dot: a mark, not a box
            if (r > 0.5f && !pill && !mark && Math.abs(rdp - 8) > 0.6f && Math.abs(rdp - 20) > 0.6f)
                addOnce("an off-spec round over (" + Math.round(rdp * 10) / 10f + " dp corners on " + v.getClass().getSimpleName() + " "
                        + Math.round(v.getHeight() / dp) + " dp tall; Studio's are 8, 20 or fully round)", who, card);
            float hdp = v.getHeight() / dp;
            if (pill && v.hasOnClickListeners() && v instanceof TextView && v.getWidth() > v.getHeight()
                    && Math.abs(hdp - 32) > 1.2f && Math.abs(hdp - 36) > 1.2f
                    && !(v.getParent() != null && v.getParent().getClass().getSimpleName().equals("KitList")))   // (the app's dialog kit has its own 44 dp list rows, 12-04 picks)
                add("a pill " + Math.round(hdp) + " dp tall (Studio's chip is 32, its pill button 36): " + who, card);
        }
    }

    /**
     * The card under the stage leaves no blank half: in the right half of {@code r} (the panel, on screen), at least one row in
     * ten has a pixel that is not the panel's ground. (A one-column card on a wide panel is the blank half the owner saw.)
     */
    void rightHalf(Bitmap shot, Rect r, int ground, String card) {
        // (a phone's one column of short rows is a list, as Studio's sheets: the blank half is a wide panel, 480 dp and up, holding
        // one narrow column)
        if (r.width() < 480 * dp || r.height() < 40) return;
        int x0 = r.centerX() + Math.round(8 * dp), rows = 0, used = 0, left = 0;
        for (int y = Math.max(0, r.top); y < Math.min(shot.getHeight(), r.bottom); y += 2) {
            rows++;
            if (shows(shot, y, x0, Math.min(shot.getWidth(), r.right - Math.round(4 * dp)), ground)) used++;
            if (shows(shot, y, Math.max(0, r.left + Math.round(4 * dp)), r.centerX() - Math.round(8 * dp), ground)) left++;
        }
        // blank on the right while the left is full: one column on a wide card. (A card with almost nothing on either side, as Set up
        // with no part in hand - its chips row and one line of advice - is an empty card, not a one-column one.)
        if (rows > 0 && used * 10 < rows && left > 3 * used) {
            String what = "the card's right half is blank (" + used + " of " + rows + " rows show anything, the left " + left + ", panel "
                    + Math.round(r.width() / dp) + " dp wide)";
            add(what, card);
        }
    }

    /** One screen row shows something other than the ground between x0 and x1 (every second pixel). */
    private static boolean shows(Bitmap shot, int y, int x0, int x1, int ground) {
        for (int x = x0; x < x1; x += 2) {
            int c = shot.getPixel(x, y);
            int d = Math.abs(((c >> 16) & 255) - ((ground >> 16) & 255)) + Math.abs(((c >> 8) & 255) - ((ground >> 8) & 255))
                    + Math.abs((c & 255) - (ground & 255));
            if (d > 30) return true;
        }
        return false;
    }

    /**
     * Found and not failing the test. Empty since the card's sections stand in two columns on a wide panel (look part 2, 12-05):
     * the blank right half now fails like every other rule. Kept for a rule still being built.
     */
    final Map<String, String> open = new LinkedHashMap<>();

    String openReport() {
        StringBuilder b = new StringBuilder();
        for (Map.Entry<String, String> e : open.entrySet()) b.append("  [").append(e.getValue()).append("] ").append(e.getKey()).append('\n');
        return b.toString();
    }

    private void add(String what, String card) {
        if (!found.containsKey(what)) found.put(what, card);
    }

    /** Kinds seen already (a row of 12 tiles with one wrong corner is one problem, with its first tile as the example). */
    private final java.util.Set<String> kinds = new java.util.HashSet<>();

    private void addOnce(String kind, String example, String card) {
        if (kinds.add(kind)) add(kind + ", e.g. " + example, card);
    }

    String report() {
        StringBuilder b = new StringBuilder();
        for (Map.Entry<String, String> e : found.entrySet()) b.append("  [").append(e.getValue()).append("] ").append(e.getKey()).append('\n');
        return b.toString();
    }

    private static boolean inList(View v) {
        // a part tile's caption is the part's own name from the file, 9 sp under a 46 dp picture: dots are right there when the
        // tile's hover label (its description) carries the whole name
        if (v.getParent() instanceof ViewGroup && v instanceof TextView) {
            ViewGroup p = (ViewGroup) v.getParent();
            boolean pic = false;
            for (int i = 0; i < p.getChildCount(); i++) pic |= p.getChildAt(i) instanceof android.widget.ImageView;
            CharSequence d = p.getContentDescription();
            if (pic && d != null && d.toString().contains(((TextView) v).getText())) return true;
        }
        for (android.view.ViewParent p = v.getParent(); p != null; p = p.getParent())
            if (p instanceof androidx.recyclerview.widget.RecyclerView) return true;
        return false;
    }

    private static boolean empty(CharSequence s) {
        return s == null || s.toString().trim().isEmpty();
    }

    /** The first emoji, arrow or symbol in {@code t}, or a lone + - x typed as a button, else null. Degrees and times signs are words' marks, not icons. */
    static String glyph(CharSequence t) {
        if (t == null || t.length() == 0) return null;
        String s = t.toString().trim();
        if (s.equals("+") || s.equals("-") || s.equals("x") || s.equals("X")) return s;
        for (int i = 0; i < s.length(); ) {
            int cp = s.codePointAt(i);
            boolean afterDigit = i > 0 && Character.isDigit(s.charAt(i - 1));
            i += Character.charCount(cp);
            if (cp == 0x00B0 || cp == 0x00A9) continue;                          // degrees, copyright: marks in words
            if (cp == 0x00D7 && !afterDigit) return "U+00D7";                    // a times sign as a close mark, not "1.5×"
            int type = Character.getType(cp);
            boolean arrow = cp >= 0x2190 && cp <= 0x21FF || cp >= 0x27F0 && cp <= 0x27FF || cp >= 0x2B00 && cp <= 0x2BFF;
            if (type == Character.OTHER_SYMBOL || arrow || cp == 0x2212 || cp >= 0x1F000 || cp >= 0x2600 && cp <= 0x27BF)
                return "U+" + Integer.toHexString(cp).toUpperCase(java.util.Locale.US);
        }
        return null;
    }

    private static GradientDrawable rounded(Drawable d) {
        for (int depth = 0; d != null && depth < 6; depth++) {
            if (d instanceof GradientDrawable) return (GradientDrawable) d;
            if (d instanceof DrawableContainer) d = d.getCurrent();
            else if (d instanceof InsetDrawable) d = ((InsetDrawable) d).getDrawable();
            else if (d instanceof LayerDrawable) {
                LayerDrawable l = (LayerDrawable) d;
                Drawable next = null;
                for (int i = 0; i < l.getNumberOfLayers(); i++)
                    if (l.getId(i) != android.R.id.mask && l.getDrawable(i) != null) {
                        next = l.getDrawable(i);
                        break;
                    }
                d = next;
            } else return null;
        }
        return null;
    }

    private static float radius(GradientDrawable g) {
        float[] radii = null;
        try {
            radii = g.getCornerRadii();
        } catch (RuntimeException ignored) {
        }
        if (radii != null) {
            float m = 0;
            for (float f : radii) m = Math.max(m, f);
            return m;
        }
        return g.getCornerRadius();
    }

    /** The first words inside {@code v}, to say which row it is. */
    private static String firstWords(View v) {
        if (v instanceof TextView && ((TextView) v).getText().length() > 0) return "\"" + ((TextView) v).getText() + "\"";
        if (v instanceof ViewGroup)
            for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) {
                String s = firstWords(((ViewGroup) v).getChildAt(i));
                if (s != null) return s;
            }
        return v instanceof ViewGroup ? null : "(no words)";
    }

    private static String name(View v) {
        StringBuilder b = new StringBuilder(v.getClass().getSimpleName());
        if (v instanceof TextView && ((TextView) v).getText().length() > 0) {
            String t = ((TextView) v).getText().toString().replace('\n', ' ');
            b.append(" \"").append(t.length() > 28 ? t.substring(0, 28) + "..." : t).append('"');
        }
        if (!empty(v.getContentDescription())) {
            String d = v.getContentDescription().toString();
            b.append(" (").append(d.length() > 28 ? d.substring(0, 28) + "..." : d).append(')');
        }
        View p = v.getParent() instanceof View ? (View) v.getParent() : null;
        if (p != null) b.append(" in ").append(p.getClass().getSimpleName());
        return b.toString();
    }
}
