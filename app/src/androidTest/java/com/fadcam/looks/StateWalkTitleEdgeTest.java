package com.fadcam.looks;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.RectF;
import android.widget.EditText;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.compositor.FxLivePreviewController;
import com.fadcam.ui.faditor.compositor.OverlayTextureCache;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.overlay.TextBoxRenderer;
import com.fadcam.ui.faditor.sprite.SpriteOverlayItem;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * STATE walk, three edges of a title (STU-titleedge): below a mixed-in picture a title set to a width or to Fit is drawn anew; a
 * word with a sharp s keeps its last letter in all caps; with the drawer open the cursor stands on the letters that are drawn,
 * small capitals, capitals and other fonts too.
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkTitleEdgeTest {
    private static final String WORDS = "the wide river runs";

    private static TextOverlayItem title(String words, String font, String how) {
        TextOverlayItem o = new TextOverlayItem(words, Color.WHITE, 0.5f, 0.5f, 0.1f, 0f);
        o.setFontFamily(font);
        o.setTextCase(how);
        o.setShadowColorInt(Color.TRANSPARENT);
        o.setTimeRange(0, 4000);
        return o;
    }

    private static Bitmap drawn(String words, String how) {
        TextOverlayItem o = title(words, "default", how);
        float[] size = new float[2];
        TextBoxRenderer.measure(o, words, 100, size);
        Bitmap b = Bitmap.createBitmap((int) Math.ceil(size[0]), (int) Math.ceil(size[1]), Bitmap.Config.ARGB_8888);
        TextBoxRenderer.draw(new Canvas(b), o, words, 0, 0, 100, 0, 4000, false, 1f);
        return b;
    }

    @Test public void theLastLetterStands() {
        List<String> wrong = new ArrayList<>();
        for (String how : new String[]{TextOverlayItem.CASE_ALL_CAPS, TextOverlayItem.CASE_SMALL_CAPS}) {
            if (drawn("a\u00dfe", how).sameAs(drawn("a\u00dfi", how))) wrong.add(how + ": a sharp s and then e is the same picture as a sharp s and then i, the last letter is not drawn");
        }
        if (!wrong.isEmpty()) throw new AssertionError(String.join("; ", wrong));
    }

    private static String belowMark(TextOverlayItem o) throws Exception {
        for (Method m : FxLivePreviewController.class.getDeclaredMethods()) {
            if (!"buildBelowBlendSignature".equals(m.getName())) continue;
            m.setAccessible(true);
            return (String) m.invoke(null, Collections.singletonList(o), Collections.<SpriteOverlayItem>emptyList(), 360, 640, 500L, 4000L);
        }
        throw new AssertionError("no buildBelowBlendSignature");
    }

    @Test public void aNewWidthIsANewPicture() throws Exception {
        List<String> wrong = new ArrayList<>();
        TextOverlayItem o = title(WORDS, "default", TextOverlayItem.CASE_NONE);
        String[] below = new String[3], moved = new String[3];
        for (int i = 0; i < 3; i++) {
            o.setWrapEm(i == 0 ? 0f : 5f);
            o.setFitWidth(i == 2);
            below[i] = belowMark(o);
            moved[i] = OverlayTextureCache.keyForTextAt(o, WORDS, 360, 640, 500);
        }
        if (below[0].equals(below[1])) wrong.add("a standing title: a width keeps the old picture");
        if (below[1].equals(below[2])) wrong.add("a standing title: Fit keeps the old picture");
        if (moved[0].equals(moved[1])) wrong.add("a moving title: a width keeps the old picture");
        if (moved[1].equals(moved[2])) wrong.add("a moving title: Fit keeps the old picture");
        if (!wrong.isEmpty()) throw new AssertionError(String.join("; ", wrong));
    }

    /** The same, seen: two titles under a picture mixed in with Multiply, one standing, one moving, made Fit; then the project opened anew. */
    @Test public void fitIsSeenBelowAMixedPicture() throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-title-width")) {
            StateWalkTitleHand t = new StateWalkTitleHand(h);
            FaditorProject p = StateWalkTitleHand.films("title width", 0.86f, 0.18f, 500, 5300);
            StateWalkTitleHand.title(p, "stands", 0.2f, 0.06f, 500, 5300);
            StateWalkTitleHand.title(p, "moves", 0.5f, 0.06f, 500, 5300);
            for (TextOverlayItem o : p.getTimeline().getTextOverlays()) {
                if ("moves".equals(o.getText())) StateWalkMaskHand.slides(o, StateWalkMaskHand.X, 0.45f, 0.55f);
            }
            t.f.ownFilms();
            h.open(p);
            Bitmap was = t.see(2000, "1-auto");
            Look.main(() -> {
                for (TextOverlayItem o : h.project().getTimeline().getTextOverlays()) {
                    if (!"stands".equals(o.getText()) && !"moves".equals(o.getText())) continue;
                    o.setWrapEm(7f);
                    o.setFitWidth(true);
                }
            });
            Look.call(h.a, "refreshOverlayPreview");
            Look.call(h.a, "scheduleAutoSave");
            t.see(1500, "2-elsewhere");
            Bitmap now = t.see(2000, "2-fit");
            h.leaveAndReopen();
            Bitmap again = t.see(2000, "3-opened-anew");
            float[][] at = {{0.05f, 0.35f}, {0.36f, 0.65f}};
            String[] who = {"the standing title", "the moving title"};
            for (int i = 0; i < 2; i++) {
                RectF a = StateWalkTitleHand.words(was, at[i][0], at[i][1]), b = StateWalkTitleHand.words(now, at[i][0], at[i][1]), c = StateWalkTitleHand.words(again, at[i][0], at[i][1]);
                h.look.info(who[i] + ": before " + a + ", Fit " + b + ", opened anew " + c);
                int k = i;
                h.look.step((i + 1) + "-" + who[i].replace(' ', '-'), () -> {
                    if (a == null || b == null || c == null) throw new AssertionError(who[k] + " is not there");
                    if (c.width() < 1.3f * a.width()) throw new AssertionError("opened anew it is no wider than before Fit, nothing was tried");
                    if (Math.abs(b.width() - c.width()) > 0.03f) throw new AssertionError(who[k] + " is " + b.width() + " wide after Fit, opened anew " + c.width());
                });
            }
            h.end();
        }
    }

    /** How wide the first n letters are drawn. */
    private static float wide(TextOverlayItem o, String words, int n, float px) {
        TextOverlayItem c = title(words.substring(0, n), o.getFontFamily(), o.getTextCase());
        c.setBold(o.isBold());
        c.setItalic(o.isItalic());
        float[] size = new float[2];
        TextBoxRenderer.measure(c, words.substring(0, n), px, size);
        return size[0] - 2 * TextBoxRenderer.padEm() * px;
    }

    private static String caretOff(StateWalkMaskHand h, TextOverlayItem o) {
        String[] wrong = {null};
        Look.main(() -> {
            EditText e = (EditText) Look.get(Look.get(h.a, "overlayLayer"), "textEditor");
            if (e == null || e.getLayout() == null) { wrong[0] = "no editor on the words"; return; }
            String words = e.getText().toString();
            if (!words.equals(o.getText())) { wrong[0] = "the editor holds \"" + words + "\", the title \"" + o.getText() + "\""; return; }
            float px = e.getTextSize(), worst = 0;
            StringBuilder said = new StringBuilder();
            for (int n = 1; n <= words.length(); n++) {
                float is = e.getLayout().getPrimaryHorizontal(n) - e.getLayout().getPrimaryHorizontal(0), should = wide(o, words, n, px);
                said.append(Math.round(is)).append('/').append(Math.round(should)).append(' ');
                worst = Math.max(worst, Math.abs(is - should));
            }
            // A tenth of a letter's height is less than half the narrowest letter.
            if (worst > Math.max(2f, 0.1f * px)) wrong[0] = "the cursor is up to " + worst + " px off at " + px + " px letters; cursor/drawn after each letter: " + said;
        });
        return wrong[0];
    }

    /** The editor that lies over a title, by itself: as it was before it measured the drawn letters ({@code drawn} false), or as it is. */
    private static final class Typing {
        final EditText e = new EditText(Look.app());
        final TextOverlayItem o;
        final Object letters;
        final Method follow;

        Typing(TextOverlayItem o, boolean drawn) throws Exception { this(o, drawn, "DrawnLetters"); }

        Typing(TextOverlayItem o, boolean drawn, String by) throws Exception {
            this.o = o;
            Class<?> kind = Class.forName("com.fadcam.ui.faditor.overlay." + by);
            java.lang.reflect.Constructor<?> make = kind.getDeclaredConstructor();
            make.setAccessible(true);
            follow = kind.getDeclaredMethod("follow", EditText.class, TextOverlayItem.class);
            follow.setAccessible(true);
            letters = drawn ? make.newInstance() : null;
            e.setSingleLine(false);
            e.setLayoutParams(new android.view.ViewGroup.LayoutParams(900, 1200));
            e.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, 40);
            if (drawn) e.setTransformationMethod((android.text.method.TransformationMethod) letters);
            e.setText(o.getText());
            stand();
        }

        /** As the drawer does it: the styled parts first, then the words, then the title is followed and laid out. */
        void put(int from, int to, String words) throws Exception {
            com.fadcam.ui.faditor.model.TextStyleResolver.adjustForEdit(o.getOrCreateStyleSpans(), from, to - from, words.length());
            e.getText().replace(from, to, words);
            o.setText(e.getText().toString());
            stand();
        }

        private void stand() throws Exception {
            if (letters != null) follow.invoke(letters, e, o);
            e.measure(android.view.View.MeasureSpec.makeMeasureSpec(900, android.view.View.MeasureSpec.EXACTLY), android.view.View.MeasureSpec.makeMeasureSpec(1200, android.view.View.MeasureSpec.EXACTLY));
            e.layout(0, 0, 900, 1200);
            e.getLayout().getPrimaryHorizontal(Math.min(e.length(), e.length() / 2 + 1));
        }

        /** Where the cursor stands at every letter, and the letters drawn: the same as in an editor opened anew on this title, or what is not. */
        String unlikeNew() throws Exception {
            Typing anew = new Typing(o.copyWithNewId("anew"), true);
            if (!e.getLayout().getText().toString().equals(anew.e.getLayout().getText().toString())) return "its letters are " + e.getLayout().getText() + ", opened anew " + anew.e.getLayout().getText();
            for (int i = 0; i <= e.length(); i++) {
                float is = e.getLayout().getPrimaryHorizontal(i), should = anew.e.getLayout().getPrimaryHorizontal(i);
                if (Math.abs(is - should) > 0.5f || e.getLayout().getLineForOffset(i) != anew.e.getLayout().getLineForOffset(i)) return "after letter " + i + " of \"" + e.getText() + "\" the cursor is at " + is + " in line " + e.getLayout().getLineForOffset(i) + ", opened anew at " + should + " in line " + anew.e.getLayout().getLineForOffset(i);
            }
            return null;
        }
    }

    /** One font for all, or five beside each other. */
    private static TextOverlayItem styled(String words, String how, boolean five) {
        TextOverlayItem o = title(words, "default", how);
        if (!five) return o;
        String[] fonts = {"serif", "mono_bold", null, null, "serif"};
        for (int k = 0; k < 5; k++) {
            com.fadcam.ui.faditor.model.StyleSpan s = new com.fadcam.ui.faditor.model.StyleSpan(words.length() * k / 5, words.length() * (k + 1) / 5);
            s.fontFamily = fonts[k];
            if (k == 2 || k == 4) s.bold = true;
            if (k == 3) s.italic = true;
            o.getOrCreateStyleSpans().add(s);
        }
        return o;
    }

    /** So many letters, with a line break after every 400 or none at all. */
    private static String words(int n, boolean broken) {
        StringBuilder b = new StringBuilder();
        for (int line = 0; b.length() < n; ) {
            b.append(WORDS).append(' ');
            if (broken && b.length() - line >= 400) { b.append('\n'); line = b.length(); }
        }
        return b.substring(0, n);
    }

    private interface Hand { void run() throws Exception; }

    private static void onMain(Hand h) {
        Throwable[] wrong = {null};
        Look.main(() -> { try { h.run(); } catch (Throwable t) { wrong[0] = t; } });
        if (wrong[0] != null) throw new AssertionError(wrong[0]);
    }

    /**
     * One letter typed into the middle of 50, 500 and 5,000, in capitals, in one font and in five: how long the editor over the title takes,
     * as it was before it measured the drawn letters and as it is. Afterwards the cursor stands where it does in an editor opened anew.
     * A frame's time, 16 ms, is all it may take more. Not so for 5,000 without one line break: Android lays out the whole line at each
     * letter, so 50 ms there. That limit was set after the mended editor had been measured at 19.3 ms; the one before the mend took 221.
     */
    @Test public void aLetterInALongTitle() throws Exception {
        List<String> wrong = new ArrayList<>();
        for (int[] is : new int[][]{{50, 1, 16}, {500, 1, 16}, {5000, 1, 16}, {5000, 0, 50}}) for (boolean five : new boolean[]{false, true}) {
            int long_ = is[0];
            String words = words(long_, is[1] == 1), name = long_ + (is[1] == 1 ? "" : " without a line break") + (five ? ", five fonts" : ", one font");
            double[] took = new double[2];
            for (int round = 0; round < 2; round++) for (int as = 0; as < 2; as++) {
                boolean drawn = as == 1, last = drawn && round == 1;
                List<Double> ms = new ArrayList<>();
                String[] off = {null};
                onMain(() -> {
                    Typing t = new Typing(styled(words, TextOverlayItem.CASE_ALL_CAPS, five), drawn);
                    for (int i = -3; i < 20; i++) {
                        long from = System.nanoTime();
                        t.put(long_ / 2, long_ / 2, "a");
                        if (i >= 0) ms.add((System.nanoTime() - from) / 1e6);
                    }
                    if (last) off[0] = t.unlikeNew();
                });
                Collections.sort(ms);
                took[as] = ms.get(ms.size() / 2);
                android.util.Log.i("OwedLook", String.format(java.util.Locale.ROOT, "INFO  title-edge: a letter in %s, %s, round %d: middle %.1f ms, longest %.1f", name, drawn ? "as it is" : "before", round, took[as], ms.get(ms.size() - 1)));
                if (off[0] != null) wrong.add(name + ": " + off[0]);
            }
            if (took[1] - took[0] > is[2]) wrong.add("a letter typed into " + name + " takes " + took[1] + " ms, before " + took[0]);
        }
        if (!wrong.isEmpty()) throw new AssertionError(String.join("; ", wrong));
    }

    /**
     * MEASURE, not to land: today's way and the mended one in one process, turn about (today, mended, mended, today), 50 and 500 letters, one
     * font and five. Two turns to warm up are not counted.
     */
    @Test public void todayAgainstMended() throws Exception {
        String[] by = {"DrawnLettersToday", "DrawnLetters"};
        for (int pass = 1; pass <= 2; pass++) for (int long_ : new int[]{50, 500}) for (String as : new String[]{"one font", "five fonts", "small capitals with capital initials"}) {
            List<List<Double>> all = java.util.Arrays.asList(new ArrayList<>(), new ArrayList<>());
            StringBuilder turns = new StringBuilder();
            int mendedQuicker = 0, pairs = 0;
            double[] last = new double[2];
            for (int turn = -2; turn < 24; turn++) {
                for (int k = 0; k < 2; k++) {
                    int which = (turn & 1) == 0 ? k : 1 - k;
                    List<Double> ms = new ArrayList<>();
                    onMain(() -> {
                        boolean small = as.startsWith("small");
                        String words = words(long_, true);
                        if (small) words = words.replace("the", "The").replace("wide", "Wide").replace("river", "River").replace("runs", "Runs");
                        Typing t = new Typing(styled(words, small ? TextOverlayItem.CASE_SMALL_CAPS : TextOverlayItem.CASE_ALL_CAPS, as.startsWith("five")), true, by[which]);
                        for (int i = -3; i < 20; i++) {
                            long from = System.nanoTime();
                            t.put(long_ / 2, long_ / 2, "a");
                            if (i >= 0) ms.add((System.nanoTime() - from) / 1e6);
                        }
                    });
                    if (turn >= 0) all.get(which).addAll(ms);
                    Collections.sort(ms);
                    last[which] = ms.get(ms.size() / 2);
                    Look.sleep(30);
                }
                if (turn < 0) continue;
                pairs++;
                if (last[1] < last[0]) mendedQuicker++;
                turns.append(String.format(java.util.Locale.ROOT, " %.2f/%.2f", last[0], last[1]));
            }
            for (int w = 0; w < 2; w++) {
                List<Double> ms = all.get(w);
                Collections.sort(ms);
                int n = ms.size();
                android.util.Log.i("OwedLook", String.format(java.util.Locale.ROOT, "INFO  title-speed: pass %d, %d letters, %s, %s: middle %.2f ms, quarter %.2f, three quarters %.2f, 95 of 100 under %.2f, longest %.1f (%d letters)",
                        pass, long_, as, w == 0 ? "today" : "mended", ms.get(n / 2), ms.get(n / 4), ms.get(n * 3 / 4), ms.get(n * 95 / 100), ms.get(n - 1), n));
            }
            android.util.Log.i("OwedLook", "INFO  title-speed: pass " + pass + ", " + long_ + ", " + as + ": mended quicker in " + mendedQuicker + " of " + pairs + " turns; today/mended:" + turns);
        }
    }

    /** Words that change without growing, each then put back as Undo does, and some that grow and shrink at the edge of a style. */
    @Test public void changedWordsAreMeasuredAnew() throws Exception {
        List<String> wrong = new ArrayList<>();
        String words = "a mass and a ma\u00df iffy, will\nwide am";
        Object[][] edits = {{0, 1, "\u00df"}, {15, 16, "s"}, {2, 4, "am"}, {5, 6, "S"}, {1, 2, "a"}, {12, 13, " "}, {6, 7, ""}, {7, 7, "W"}, {0, 0, "ij"}, {13, 14, "\n"}, {28, 29, " "}, {20, 27, "MMM mmm"}};
        for (String how : new String[]{TextOverlayItem.CASE_NONE, TextOverlayItem.CASE_ALL_CAPS, TextOverlayItem.CASE_SMALL_CAPS, TextOverlayItem.CASE_CAPITALIZE_FIRST}) for (boolean five : new boolean[]{false, true}) onMain(() -> {
            Typing t = new Typing(styled(words, how, five), true);
            for (Object[] x : edits) {
                int from = (Integer) x[0], to = (Integer) x[1];
                String put = (String) x[2], had = t.o.getText().substring(from, to);
                TextOverlayItem before = t.o.copyWithNewId("anew");
                t.put(from, to, put);
                String off = t.unlikeNew();
                if (off != null) wrong.add(how + (five ? ", five fonts" : "") + ", \"" + had + "\" to \"" + put + "\": " + off);
                t.put(from, from + put.length(), had);
                t.o.setStyleSpans(before.getStyleSpans());      // Undo brings the styled parts back as they were
                t.stand();
                off = t.unlikeNew();
                if (off != null) wrong.add(how + (five ? ", five fonts" : "") + ", \"" + put + "\" put back to \"" + had + "\": " + off);
            }
        });
        if (!wrong.isEmpty()) throw new AssertionError(wrong.size() + ": " + String.join("; ", wrong));
    }

    @Test public void theCursorStandsOnTheDrawnLetters() throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-title-cursor")) {
            StateWalkTitleHand t = new StateWalkTitleHand(h);
            FaditorProject p = StateWalkTitleHand.films("title cursor", 0.86f, 0.18f, 500, 5500);
            t.f.ownFilms();
            h.open(p);
            TextOverlayItem o = t.addTitle(500, "Hill lane");
            h.playhead(600);
            t.drawer(o, 0.5f, 0.5f, "Text");
            String[][] ways = {{TextOverlayItem.CASE_NONE, "default"}, {TextOverlayItem.CASE_ALL_CAPS, "default"}, {TextOverlayItem.CASE_SMALL_CAPS, "default"},
                    {TextOverlayItem.CASE_NONE, "serif"}, {TextOverlayItem.CASE_SMALL_CAPS, "mono_bold"}};
            for (String[] w : ways) {
                Look.main(() -> { o.setTextCase(w[0]); o.setFontFamily(w[1]); });
                Look.call(h.a, "refreshOverlayPreview");
                Look.sleep(2500);
                h.look.step(w[0] + "-" + w[1], () -> { String off = caretOff(h, o); if (off != null) throw new AssertionError(off); });
            }
            // Fit: the letters are drawn larger than the title's size, the cursor's as large.
            Look.main(() -> { o.setTextCase(TextOverlayItem.CASE_NONE); o.setFontFamily("default"); o.setWrapEm(7f); o.setFitWidth(true); });
            Look.call(h.a, "refreshOverlayPreview");
            Look.sleep(2500);
            h.look.shot("fit");
            h.look.step("fit", () -> {
                float[] wide = new float[2];
                Look.main(() -> {
                    EditText e = (EditText) Look.get(Look.get(h.a, "overlayLayer"), "textEditor");
                    wide[0] = e.getLayout().getPrimaryHorizontal(e.length()) - e.getLayout().getPrimaryHorizontal(0);
                    wide[1] = 7f * (Float) Look.get(e.getParent(), "fontPx");
                });
                if (Math.abs(wide[0] - wide[1]) > 0.03f * wide[1]) throw new AssertionError("the cursor's line is " + wide[0] + " px wide, the drawn one " + wide[1]);
            });
            Look.main(() -> { o.setWrapEm(0f); o.setFitWidth(false); });
            // Typed on, in small capitals: the new letters too.
            Look.main(() -> { o.setTextCase(TextOverlayItem.CASE_SMALL_CAPS); o.setFontFamily("default"); });
            Look.call(h.a, "refreshOverlayPreview");
            h.touchPicture(0.5f, 0.5f);
            Look.sleep(2500);
            Look.main(() -> { EditText e = (EditText) Look.get(Look.get(h.a, "overlayLayer"), "textEditor"); e.setSelection(e.length()); });
            t.type(" My mill");
            h.look.shot("typed-on");
            h.look.step("typed-on", () -> {
                if (!"Hill lane My mill".equals(o.getText())) throw new AssertionError("the title says \"" + o.getText() + "\"");
                String off = caretOff(h, o);
                if (off != null) throw new AssertionError(off);
            });
            h.end();
        }
    }
}