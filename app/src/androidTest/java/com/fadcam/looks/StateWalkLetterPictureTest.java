package com.fadcam.looks;

import android.os.Handler;
import android.os.HandlerThread;
import android.view.FrameMetrics;
import android.view.Window;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.widget.EditText;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.model.TextOverlayItem;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * MEASURE (STU-longtitle): from a letter to the picture that shows it, in the whole app: a title of 500 small capitals with the cursor in
 * its middle and at its end, and a short title. The letter comes as a keyboard on the screen sends it; the keyboard's own time and the
 * screen's are not in it. Numbers only; meant for a phone, run on the app before the mend and after it.
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkLetterPictureTest {
    private static final int WARM = 5, LETTERS = 30;

    /** One picture of the window: when its making began and when it was handed to the screen, in ns. */
    private static final class Picture {
        final long began, done;
        Picture(FrameMetrics m) {
            long due = m.getMetric(FrameMetrics.INTENDED_VSYNC_TIMESTAMP);
            began = due + m.getMetric(FrameMetrics.UNKNOWN_DELAY_DURATION);
            done = due + m.getMetric(FrameMetrics.TOTAL_DURATION);
        }
    }

    private final List<Picture> pictures = new ArrayList<>();
    private int lost;

    /** The first picture begun after {@code from}: it shows all that was changed by then. Null: none within 3 s. */
    private Picture first(long from) {
        for (int i = 0; i < 300; i++, Look.sleep(10)) synchronized (pictures) {
            for (Picture p : pictures) if (p.began >= from) return p;
        }
        return null;
    }

    private void type(StateWalkMaskHand h, String name, EditText e, int at) throws Exception {
        InputConnection[] keys = new InputConnection[1];
        Look.main(() -> {
            keys[0] = e.onCreateInputConnection(new EditorInfo());
            e.setSelection(at < 0 ? e.length() : at);
        });
        Look.sleep(3000);
        int had = e.length(), none = 0;
        List<Double> own = new ArrayList<>(), all = new ArrayList<>();
        for (int i = 0; i < WARM + LETTERS; i++) {
            long[] t = new long[2];
            synchronized (pictures) { pictures.clear(); }
            // In one turn: between two, the keyboard marks the word again, and the letter would take its place.
            Look.main(() -> {
                keys[0].finishComposingText();
                t[0] = System.nanoTime();
                keys[0].commitText("a", 1);
                t[1] = System.nanoTime();
            });
            Picture p = first(t[1]);
            if (p == null) none++;
            else if (i >= WARM) {
                own.add((t[1] - t[0]) / 1e6);
                all.add((p.done - t[0]) / 1e6);
            }
            Look.sleep(500);
        }
        int missing = none;
        h.look.shot(name);
        h.look.step(name, () -> {
            if (e.length() != had + WARM + LETTERS) throw new AssertionError("NOT TRIED: " + (e.length() - had) + " letters came in");
            if (missing > 0) throw new AssertionError("NOT TRIED: no picture was told for " + missing + " letters");
            Collections.sort(own);
            Collections.sort(all);
            h.look.info(String.format(Locale.ROOT, "letter to picture, %s: middle %.1f ms, nine of ten within %.1f, longest %.1f, of %d; until the letter is set %.1f; pictures not told of %d",
                    name, all.get(all.size() / 2), all.get(all.size() * 9 / 10), all.get(all.size() - 1), all.size(), own.get(own.size() / 2), lost));
        });
    }

    private void title(String words, String walk, int... places) throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand(walk)) {
            StateWalkTitleHand t = new StateWalkTitleHand(h);
            h.open(StateWalkTitleHand.films(walk, 0.86f, 0.18f, 500, 5500));
            Look.sleep(2000);
            TextOverlayItem o = t.addTitle(500, "Hill lane");
            Look.main(() -> {
                o.setText(words);
                if (words.length() > 100) o.setSizeFraction(0.035f);
                o.setWrapEm(24f);
                o.setTextCase(TextOverlayItem.CASE_SMALL_CAPS);
            });
            Look.call(h.a, "refreshOverlayPreview");
            Look.sleep(1500);
            h.playhead(600);
            t.drawer(o, 0.5f, 0.5f, "Text");
            Look.sleep(1500);
            h.touchPicture(0.5f, 0.5f);
            Look.sleep(8000);
            EditText e = (EditText) Look.get(Look.get(h.a, "overlayLayer"), "textEditor");
            if (e == null) throw new AssertionError("NOT TRIED: no words to type in");
            HandlerThread beside = new HandlerThread("letter-picture");
            beside.start();
            Window.OnFrameMetricsAvailableListener ear = (w, m, dropped) -> {
                synchronized (pictures) {
                    pictures.add(new Picture(m));
                    lost += dropped;
                }
            };
            Look.main(() -> h.a.getWindow().addOnFrameMetricsAvailableListener(ear, new Handler(beside.getLooper())));
            try {
                for (int at : places) type(h, words.length() > 100 ? at < 0 ? "long-at-the-end" : "long-in-the-middle" : "short-at-the-end", e, at);
            } finally {
                Look.main(() -> h.a.getWindow().removeOnFrameMetricsAvailableListener(ear));
                beside.quitSafely();
            }
            h.end();
        }
    }

    @Test public void fiveHundredLetters() throws Exception {
        StringBuilder b = new StringBuilder("Hill lane");
        while (b.length() < 500) b.append(" The Wide River Runs");
        title(b.toString(), "walk-letter-picture-long", 250, -1);
    }

    @Test public void aShortTitle() throws Exception { title("Hill lane", "walk-letter-picture-short", -1); }
}
