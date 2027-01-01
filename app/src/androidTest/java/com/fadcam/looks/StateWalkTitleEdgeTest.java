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

    /** One letter typed into the middle of 5,000, in capitals: how long the editor over the title takes, without and with its drawn letters. */
    @Test public void aLetterInALongTitle() throws Exception {
        StringBuilder b = new StringBuilder();
        while (b.length() < 5000) b.append(b.length() % 400 > 390 ? "\n" : WORDS + " ");
        String words = b.substring(0, 5000);
        TextOverlayItem o = title(words, "default", TextOverlayItem.CASE_ALL_CAPS);
        double[] took = new double[2];
        Class<?> kind = Class.forName("com.fadcam.ui.faditor.overlay.DrawnLetters");
        java.lang.reflect.Constructor<?> make = kind.getDeclaredConstructor();
        make.setAccessible(true);
        Method follow = kind.getDeclaredMethod("follow", EditText.class, TextOverlayItem.class);
        follow.setAccessible(true);
        for (int round = 0; round < 2; round++) for (int as = 0; as < 2; as++) {
            boolean drawn = as == 1;
            List<Double> ms = new ArrayList<>();
            Throwable[] wrong = {null};
            Look.main(() -> {
                try {
                    EditText e = new EditText(Look.app());
                    e.setSingleLine(false);
                    e.setLayoutParams(new android.view.ViewGroup.LayoutParams(900, 1200));
                    e.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, 40);
                    Object letters = drawn ? make.newInstance() : null;
                    if (drawn) e.setTransformationMethod((android.text.method.TransformationMethod) letters);
                    e.setText(words);
                    for (int i = -3; i < 30; i++) {
                        long from = System.nanoTime();
                        if (i > -3) e.getText().insert(2500, "a");
                        o.setText(e.getText().toString());
                        if (drawn) follow.invoke(letters, e, o);
                        e.measure(android.view.View.MeasureSpec.makeMeasureSpec(900, android.view.View.MeasureSpec.EXACTLY), android.view.View.MeasureSpec.makeMeasureSpec(1200, android.view.View.MeasureSpec.EXACTLY));
                        e.layout(0, 0, 900, 1200);
                        e.getLayout().getPrimaryHorizontal(2501);
                        if (i >= 0) ms.add((System.nanoTime() - from) / 1e6);
                    }
                    o.setText(words);
                } catch (Throwable t) { wrong[0] = t; }
            });
            if (wrong[0] != null) throw new AssertionError(wrong[0]);
            Collections.sort(ms);
            took[as] = ms.get(ms.size() / 2);
            android.util.Log.i("OwedLook", "INFO  title-edge: a letter in 5000, " + (drawn ? "with the drawn letters" : "as before") + ", round " + round + ": middle " + took[as] + " ms, longest " + ms.get(ms.size() - 1) + " ms of " + ms.size());
        }
        if (took[1] - took[0] > 16) throw new AssertionError("a letter typed into 5000 takes " + took[1] + " ms, as before " + took[0]);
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