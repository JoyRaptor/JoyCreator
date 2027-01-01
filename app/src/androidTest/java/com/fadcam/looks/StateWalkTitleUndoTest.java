package com.fadcam.looks;

import android.graphics.Bitmap;
import android.graphics.Color;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.SystemClock;
import android.view.View;
import android.widget.EditText;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.TextOverlayItem;

import org.junit.Test;
import org.junit.runner.RunWith;

/**
 * STATE walk (STU-longtitle): words typed into a title with its drawer open, then Undo and Redo. The title is on the picture within a second of
 * each, without a touch; and when the drawer closes, the playhead moves, the film plays and is exported.
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkTitleUndoTest {
    private static final long AT = 600;

    /** White on this film is the title alone. Small letters are grey at this size, so light grey counts. */
    private static int letters(Bitmap b) {
        int n = 0;
        for (int y = StateWalkMaskHand.H * 40 / 100; y < StateWalkMaskHand.H * 70 / 100; y++) for (int x = 0; x < StateWalkMaskHand.W; x++) {
            int c = b.getPixel(x, y), low = Math.min(Color.red(c), Math.min(Color.green(c), Color.blue(c)));
            if (low > 170) n++;
        }
        return n;
    }

    private static int seen(StateWalkMaskHand h, String name) throws Exception {
        Bitmap b = h.glance();
        h.save(b, name);
        Object layer = Look.get(h.a, "overlayLayer");
        h.look.info(name + ": " + letters(b) + " light points; the composite draws " + Look.get(h.a, "compositeOverlays") + ", hidden for it " + Look.get(h.a, "hiddenOverlays")
                + ", edited " + Look.get(layer, "editingItemId") + ", keyboard " + Look.get(layer, "imeActive"));
        return letters(b);
    }

    private static void stands(StateWalkMaskHand h, String name, int n) {
        h.look.step(name, () -> { if (n < 30) throw new AssertionError("the title is not on the picture: " + n + " light points"); });
    }

    /** Pressed, and the title looked for one second after Studio has done it; then twice more, which is only told. */
    private static void press(StateWalkMaskHand h, int button, String name) throws Exception {
        View b = h.a.findViewById(button);
        Look.main(b::performClick);
        Look.main(() -> { });
        long done = SystemClock.uptimeMillis();
        Look.sleep(1000);
        int n = seen(h, name + "-1s");
        for (int s : new int[]{3, 8}) {
            while (SystemClock.uptimeMillis() - done < s * 1000L) Look.sleep(50);
            seen(h, name + "-" + s + "s");
        }
        stands(h, name + "-within-a-second", n);
    }

    private static void film(StateWalkMaskHand h, String name) {
        h.look.step(name, () -> {
            String film = h.export();
            MediaMetadataRetriever r = new MediaMetadataRetriever();
            try {
                if (film.startsWith("content:")) r.setDataSource(Look.app(), Uri.parse(film));
                else r.setDataSource(film.startsWith("file:") ? Uri.parse(film).getPath() : film);
                Bitmap f = r.getFrameAtTime(1_500_000, MediaMetadataRetriever.OPTION_CLOSEST);
                f = Bitmap.createScaledBitmap(f.copy(Bitmap.Config.ARGB_8888, false), StateWalkMaskHand.W, StateWalkMaskHand.H, true);
                h.save(f, name);
                if (letters(f) < 30) throw new AssertionError("the title is not in the film: " + letters(f) + " light points");
            } finally { r.release(); }
        });
    }

    private static void walk(String as, boolean long_, boolean filmFirst) throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-title-undo-" + as)) {
            StateWalkTitleHand t = new StateWalkTitleHand(h);
            FaditorProject p = StateWalkTitleHand.films("title undo " + as, 0.86f, 0.18f, 500, 5500);
            t.f.ownFilms();
            h.open(p);
            TextOverlayItem o = t.addTitle(500, "Hill lane");
            if (long_) {
                StringBuilder words = new StringBuilder("Hill lane");
                while (words.length() < 500) words.append(" The Wide River Runs");
                Look.main(() -> {
                    o.setText(words.toString());
                    o.setSizeFraction(0.035f);
                    o.setWrapEm(24f);
                    o.setTextCase(TextOverlayItem.CASE_SMALL_CAPS);
                });
                Look.call(h.a, "refreshOverlayPreview");
                Look.sleep(1500);
            }
            h.playhead(AT);
            t.drawer(o, 0.5f, 0.5f, "Text");
            stands(h, "1-drawer-open", seen(h, "1-drawer-open"));
            h.touchPicture(0.5f, 0.5f);
            Look.sleep(2500);
            Look.main(() -> { EditText e = (EditText) Look.get(Look.get(h.a, "overlayLayer"), "textEditor"); e.setSelection(e.length()); });
            t.type(" My Mill");
            h.look.step("2-typed", () -> { if (!o.getText().endsWith(" My Mill")) throw new AssertionError("NOT TRIED: the title says \"" + o.getText() + "\""); });
            stands(h, "2-typed-seen", seen(h, "2-typed"));
            press(h, R.id.btn_undo, "3-undo");
            h.look.step("3-words-back", () -> { if (o.getText().endsWith("Mill")) throw new AssertionError("NOT TRIED: Undo left the words"); });
            if (filmFirst) {
                film(h, "4-film");
                h.end();
                return;
            }
            press(h, R.id.btn_redo, "4-redo");
            press(h, R.id.btn_undo, "5-undo-again");
            h.letGo();
            Look.sleep(1000);
            stands(h, "6-drawer-closed", seen(h, "6-drawer-closed"));
            press(h, R.id.btn_redo, "6-redo-drawer-closed");
            press(h, R.id.btn_undo, "6-undo-drawer-closed");
            h.playhead(1500);
            Look.sleep(2000);
            stands(h, "7-playhead-moved", seen(h, "7-playhead-moved"));
            View play = h.a.findViewById(R.id.btn_play_pause);
            Look.main(play::performClick);
            Look.sleep(1500);
            int plays = seen(h, "8-playing");
            Look.main(play::performClick);
            stands(h, "8-playing", plays);
            film(h, "9-film");
            h.end();
        }
    }

    /**
     * As it was seen (run 53112554219): small capitals and another font given to the title while its drawer is open, the words typed, Undo
     * touched, and the title not on the screen 2.5 s later. Each step is looked at both ways, as the screen and as the preview alone.
     */
    @Test public void asItWasSeen() throws Exception { seenCase("seen", true); }

    /** The other font alone. */
    @Test public void theFontAlone() throws Exception { seenCase("font", false); }

    private static void seenCase(String as, boolean smallCapitals) throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-title-undo-" + as)) {
            StateWalkTitleHand t = new StateWalkTitleHand(h);
            FaditorProject p = StateWalkTitleHand.films("title undo " + as, 0.86f, 0.18f, 500, 5500);
            t.f.ownFilms();
            h.open(p);
            TextOverlayItem o = t.addTitle(500, "Hill lane");
            h.playhead(AT);
            t.drawer(o, 0.5f, 0.5f, "Text");
            Look.main(() -> { if (smallCapitals) o.setTextCase(TextOverlayItem.CASE_SMALL_CAPS); o.setFontFamily("serif"); });
            Look.call(h.a, "refreshOverlayPreview");
            Look.sleep(1500);
            stands(h, "1-in-its-font", seen(h, "1-in-its-font"));
            h.touchPicture(0.5f, 0.5f);
            Look.sleep(2500);
            Look.main(() -> { EditText e = (EditText) Look.get(Look.get(h.a, "overlayLayer"), "textEditor"); e.setSelection(e.length()); });
            t.type(" My Mill");
            h.look.shot("2-typed-screen");
            stands(h, "2-typed-seen", seen(h, "2-typed"));
            h.look.tap(h.a.findViewById(R.id.btn_undo));
            Look.sleep(2500);
            h.look.shot("3-undone-screen");
            int n = seen(h, "3-undone");
            Look.sleep(6000);
            seen(h, "3-undone-8s");
            for (TextOverlayItem i : h.project().getTimeline().getTextOverlays()) if (i.getText() != null && i.getText().startsWith("Hill"))
                h.look.info("after Undo: \"" + i.getText() + "\", font " + i.getFontFamily() + ", case " + i.getTextCase() + ", size " + i.getSizeFraction()
                        + ", from " + i.getStartMs() + " to " + i.getEndMs() + ", x " + i.getCenterX());
            stands(h, "3-undone-seen", n);
            film(h, "4-film");
            h.end();
        }
    }

    /** Undo, and at once the film. */
    @Test public void theFilmAfterUndo() throws Exception { walk("film", false, true); }

    @Test public void aShortTitle() throws Exception { walk("short", false, false); }

    @Test public void fiveHundredLetters() throws Exception { walk("long", true, false); }
}
