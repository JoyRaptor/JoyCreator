package com.fadcam.ui.capture.prompter;

import android.app.Activity;
import android.content.Context;
import android.graphics.Rect;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.view.DisplayCutout;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.FrameLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;

import com.fadcam.FLog;
import com.fadcam.R;
import com.fadcam.joyfolder.DocText;
import com.fadcam.joyfolder.JoyFolder;
import com.fadcam.joyfolder.JoyFs;
import com.fadcam.joyfolder.android.JoyFolderHome;
import com.fadcam.ui.capture.CaptureRule.Mode;
import com.fadcam.ui.faditor.SheetKit;
import com.fadcam.ui.faditor.Studio;
import com.fadcam.ui.library.DocEditActivity;

import java.util.Locale;

/**
 * DOC-1d/e/q: Capture's teleprompter, put together. A button on the camera picture opens it; the words sit near the top
 * centre of the picture (toward the lens), the speed strip at the right edge, the few controls under the picture.
 * Everything here is ordinary views over the camera's TextureView: the recording engine is not touched and never sees
 * the words (the emulator check reads a recorded take's frames for them).
 *
 * <p>Modes: Camera and (owner pick H2) Screen; Audio hides it ({@link #onMode}). In Screen mode the record press asks
 * first ({@link #guardScreenRecord}): the words would be in the recording. DOC-1f: the column or the top ticker
 * ({@link #showTicker}); DOC-1g: a 3-2-1 before the words roll on a take, and Rehearse ({@link PrompterTake}). The speed
 * strip lives on the whole Capture frame, so it can be dragged anywhere on screen (owner 12-10).</p>
 */
public final class Prompter implements PrompterView.Listener, SpeedStrip.Listener, PrompterControls.Host {

    /** The two shapes (owner pick B3: both, column first). */
    public enum Shape { COLUMN, TICKER }

    private static final String TAG = "Prompter";

    private final Fragment host;
    private final PrompterPrefs prefs;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final FrameLayout slot, picture, frame;
    private final View content;
    private final TextView toggle;
    private final PrompterView words;
    private final SpeedStrip strip;
    private final PrompterControls controls;
    private final PrompterTake take = new PrompterTake();
    @Nullable private PrompterPicker picker;
    private Mode mode = Mode.CAMERA;
    private boolean shown, visible;
    @Nullable private String loaded;
    private int loadSerial;
    private final PrompterCues cues;
    /** The script changed in another app while it shows: the new words come in under the reader's eyes. */
    private final com.fadcam.doc.DocWatch watch;

    public Prompter(@NonNull Fragment host, @NonNull View root) {
        this.host = host;
        Context c = root.getContext();
        prefs = new PrompterPrefs(c);
        watch = new com.fadcam.doc.DocWatch(c, new com.fadcam.doc.DocWatch.Room() {
            @NonNull @Override public java.util.Collection<String> documents() {
                return visible && loaded != null ? java.util.Collections.singletonList(loaded) : java.util.Collections.emptyList();
            }

            @Override public void changed(@NonNull String rel) {
                if (rel.equals(loaded)) load(rel, true);
            }
        });
        slot = root.findViewById(R.id.capture_prompter_slot);
        picture = root.findViewById(R.id.capture_picture);
        frame = root.findViewById(R.id.capture_frame);
        content = root.findViewById(R.id.capture_content);
        toggle = root.findViewById(R.id.capture_prompter_toggle);
        FrameLayout controlsSlot = root.findViewById(R.id.capture_prompter_controls);

        words = new PrompterView(c);
        words.setListener(this);
        slot.addView(words, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        strip = new SpeedStrip(c);
        strip.setListener(this);
        strip.setVisibility(View.GONE);
        SheetKit.label(strip, c.getString(R.string.capture_prompter_strip));
        frame.addView(strip, new FrameLayout.LayoutParams(dp(c, 200), dp(c, 40)));    // on top of the whole screen

        controls = new PrompterControls(c, this);
        cues = new PrompterCues(words, controls, prefs, take, main, this::paint);
        controlsSlot.addView(controls.view, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        toggle.setClickable(true);
        toggle.setFocusable(true);
        SheetKit.press(toggle);
        toggle.setOnClickListener(v -> setOpen(!prefs.open()));
        picture.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (r - l != or - ol || b - t != ob - ot) v.post(this::fit);
        });
        words.motion().lps = prefs.speed();
        words.setLook(prefs.look(), prefs.size(), prefs.width(), prefs.mirror());
        words.setBacking(prefs.backing());
        words.setShape(prefs.ticker() ? Shape.TICKER : Shape.COLUMN);
        controls.setShape(prefs.ticker());
        paint();
    }

    /** DOC-1f: which shape shows. */
    @NonNull
    public Shape shape() {
        return words.shape();
    }

    // ── the screen's life ─────────────────────────────────────────────────────

    /** Capture's mode changed (or the screen came back): Camera and Screen show the prompter when it is open; Audio hides it. */
    public void onMode(@NonNull Mode m, boolean shownNow) {
        if (m != mode && !take.live()) take.hideThisTake(false);       // "hide the words" never outlives its take
        mode = m;
        shown = shownNow;
        toggle.setVisibility(PrompterTake.offered(m) ? View.VISIBLE : View.GONE);
        setVisible(want());
        paint();
    }

    private boolean want() {
        return shown && PrompterTake.offered(mode) && prefs.open() && !take.hiddenThisTake();
    }

    // ── DOC-1g: takes, the countdown, rehearsing, Screen mode ──────────────────

    /**
     * Owner pick H2: the record press in Screen mode with the words showing. Shows the glass card and returns true (the
     * card then starts the take through {@code start}, words hidden or not); false when there is nothing to ask.
     */
    public boolean guardScreenRecord(@NonNull Runnable start) {
        Activity a = host.getActivity();
        if (a == null || !PrompterTake.warnBeforeScreen(mode, visible, take.live())) return false;
        PrompterScreenCard.show(a, new PrompterScreenCard.Answer() {
            @Override public void hide() {
                take.hideThisTake(true);
                setVisible(false);
                paint();
                start.run();
            }

            @Override public void record() {
                start.run();
            }
        });
        return true;
    }

    /**
     * DOC-1v, "Film this": the next time Capture shows, its teleprompter is open on this document, where it was last read,
     * or at the top when it had been read to the end.
     */
    public static void ready(@NonNull Context c, @NonNull String rel) {
        PrompterPrefs p = new PrompterPrefs(c);
        p.script(rel);
        p.open(true);
        if (p.place(rel) > 0.97f) p.place(rel, 0f);
        FLog.i(TAG, "ready " + rel);
    }

    /** The next words are read in afresh, at the place kept for them. */
    public void forget() {
        loaded = null;
    }

    /** The screen take never started (Android's consent was refused): the words come back. */
    public void onTakeAbandoned() {
        if (take.live() || !take.hiddenThisTake()) return;
        take.hideThisTake(false);
        setVisible(want());
        paint();
    }

    /** The recorder's state, every tick of the Capture clock: a take that begins rolls the words (after the 3-2-1). */
    public void onTake(boolean live) {
        PrompterTake.Edge e = take.take(live);
        if (e == PrompterTake.Edge.BEGAN) {
            FLog.i(TAG, "take began, shown=" + visible);
            if (take.rehearsing()) cues.endRehearsal();
            if (visible && words.hasScript()) cues.roll();
        } else if (e == PrompterTake.Edge.ENDED) {
            FLog.i(TAG, "take ended");
            cues.stopCount();
            if (words.motion().running) words.play(false);
            setVisible(want());                                          // a hidden take's words come back
            paint();
        }
    }

    @Override
    public void rehearse() {
        cues.toggleRehearse();
    }

    // ── DOC-1f: the shape ──────────────────────────────────────────────────────

    @Override
    public void showTicker(boolean ticker) {
        if (ticker == (words.shape() == Shape.TICKER)) return;
        prefs.ticker(ticker);
        words.setShape(ticker ? Shape.TICKER : Shape.COLUMN);
        controls.setShape(ticker);
        fit();
    }

    /** What is kept was changed elsewhere (Joybot): the look, the speed, the shape, the script, shown or not. */
    public void again() {
        words.setBacking(prefs.backing());
        words.setLook(prefs.look(), prefs.size(), prefs.width(), prefs.mirror());
        if (words.motion().lps != prefs.speed()) {
            if (words.motion().running) words.setSpeed(prefs.speed());
            else words.motion().lps = prefs.speed();
        }
        showTicker(prefs.ticker());
        setVisible(want());
        if (visible && toTop) {
            if (loaded != null && loaded.equals(prefs.script())) words.toTop();
            toTop = false;
        }
        paint();
        rollWhenReady();
    }

    /** Joybot was asked to: the words go back to the top, or roll, as soon as they are here. */
    static boolean toTop;
    /** Until when (uptime); 0: not asked. */
    static long rollBefore;

    private void rollWhenReady() {
        if (rollBefore < android.os.SystemClock.uptimeMillis() || !visible || !words.hasScript() || prefs.script() == null || !prefs.script().equals(loaded)) return;
        rollBefore = 0;
        if (words.motion().lps <= 0f) words.motion().lps = PrompterSpeed.START_LPS;
        cues.roll();
    }

    /** The screen came back (from the editor, another tab): read the script again, it may have been edited. */
    public void onEnter() {
        live = new java.lang.ref.WeakReference<>(this);
        reread();
        watch.start();
    }

    private void reread() {
        again();
        if (visible) load(prefs.script(), true);
    }

    /** The one on screen now, if any. */
    @Nullable private static java.lang.ref.WeakReference<Prompter> live;

    /** Joybot set something: the one on screen takes it at once. False: none is, it takes it when it comes up. */
    static boolean refresh() {
        java.lang.ref.WeakReference<Prompter> l = live;
        Prompter p = l == null ? null : l.get();
        if (p == null) return false;
        new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> { if (live == l) p.reread(); });
        return true;
    }

    public void onLeave() {
        if (live != null && live.get() == this) live = null;   // a new Capture may be up already
        watch.stop();
        cues.stopRunning();
        savePlace();
    }

    public void release() {
        watch.stop();
        savePlace();
        main.removeCallbacksAndMessages(null);
        if (picker != null) picker.dismiss();
        words.releaseStrips();
    }

    // ── open, close, script ──────────────────────────────────────────────────

    /** Where its door stands: on a picture that fills the screen, or in the line of words. */
    public void setOnPicture(boolean on) {
        onPicture = on;
        paint();
    }

    private boolean onPicture;

    /** Opens it, on the choice of a script when none was chosen yet, or puts it away. */
    public void setOpen(boolean on) {
        prefs.open(on);
        FLog.i(TAG, on ? "opened" : "closed");
        if (on && prefs.script() == null) {
            setVisible(PrompterTake.offered(mode) && !take.hiddenThisTake());
            pickScript();
        } else {
            setVisible(on && PrompterTake.offered(mode) && !take.hiddenThisTake());
        }
        paint();
    }

    /** Whether the words and their controls stand on the page now. */
    public boolean showing() {
        return visible;
    }

    private void setVisible(boolean on) {
        if (on == visible) {
            if (on) load(prefs.script(), false);
            return;
        }
        visible = on;
        int v = on ? View.VISIBLE : View.GONE;
        slot.setVisibility(v);
        strip.setVisibility(on ? View.VISIBLE : View.GONE);
        ((View) controls.view.getParent()).setVisibility(v);
        if (on) {
            fit();
            load(prefs.script(), false);
            words.requestFocus();
        } else {
            cues.stopRunning();
            savePlace();
        }
    }

    @Override
    public void pickScript() {
        Activity a = host.getActivity();
        if (a == null || PrompterPicker.showing(picker)) return;
        picker = new PrompterPicker(a, (rel, isNew) -> {
            savePlace();
            prefs.script(rel);
            loaded = null;
            FLog.i(TAG, "script chosen " + rel + (isNew ? " (new)" : ""));
            if (!prefs.open()) prefs.open(true);
            setVisible(PrompterTake.offered(mode) && !take.hiddenThisTake());
            load(rel, true);
            paint();
            if (isNew) a.startActivity(DocEditActivity.intent(a, rel));
        });
        picker.show(prefs.script());
    }

    /** Read the script off the main thread; {@code again} reloads it even when it is the one showing. */
    private void load(@Nullable String rel, boolean again) {
        if (rel == null) {
            controls.setScript(null);
            words.setText(null, 0f);
            return;
        }
        if (!again && rel.equals(loaded)) return;
        final int serial = ++loadSerial;
        final Context app = slot.getContext().getApplicationContext();
        JoyFolderHome.io().execute(() -> {
            String body = null;
            com.fadcam.doc.DocPictures pics = com.fadcam.doc.DocPictures.NONE;
            try {
                JoyFolder jf = JoyFolderHome.open(app);
                if (jf != null) {
                    JoyFs.Entry e = jf.fs.stat(rel);
                    if (e != null && e.size <= DocText.MAX_EDIT_BYTES) body = DocText.decode(jf.readAll(rel)).body;
                    if (body != null) pics = com.fadcam.doc.DocPictures.read(app, rel, com.fadcam.markdoc.MdParser.parse(body));
                }
            } catch (Exception ex) {
                FLog.w(TAG, "could not read the script " + rel, ex);
            }
            final String text = body;
            final com.fadcam.doc.DocPictures pictures = pics;
            main.post(() -> {
                if (serial != loadSerial) return;
                if (text == null) {
                    controls.setScript(null);
                    words.setText(null, 0f);
                    loaded = null;
                    FLog.i(TAG, "script missing " + rel);
                    return;
                }
                boolean same = rel.equals(loaded);
                float at = same ? words.progress() : prefs.place(rel);
                loaded = rel;
                controls.setScript(rel);
                if (same) words.changeText(text, pictures);
                else words.setText(text, at, pictures);
                if (words.shape() == Shape.TICKER) fit();             // the ticker's height follows the words' size
                rollWhenReady();
                FLog.i(TAG, "script " + rel + " chars=" + text.length() + " place=" + at + " first="
                        + firstWords(text));
            });
        });
    }

    private static String firstWords(String text) {
        String t = text.trim().replace('\n', ' ');
        return t.length() > 60 ? t.substring(0, 60) : t;
    }

    private void savePlace() {
        if (loaded != null) prefs.place(loaded, words.progress());
    }

    // ── fitting it to the picture ───────────────────────────────────────────

    private void fit() {
        int h = picture.getHeight();
        if (h <= 0) return;
        Context c = picture.getContext();
        int want = words.shape() == Shape.TICKER ? words.tickerHeight()       // DOC-1f: one line under the lens
                : Math.max(dp(c, 140), Math.round(h * 0.46f));
        ViewGroup.LayoutParams lp = slot.getLayoutParams();
        if (lp.height != want) {
            lp.height = want;
            slot.setLayoutParams(lp);
            FLog.i(TAG, "fit shape=" + words.shape() + " height=" + want);
        }
        int across = Math.min(picture.getWidth() - dp(c, 24), dp(c, 480));
        ViewGroup.LayoutParams sl = strip.getLayoutParams();
        if (across > 0 && sl.width != across) {
            sl.width = across;
            strip.setLayoutParams(sl);
        }
        strip.post(this::placeStrip);
        slot.post(() -> words.setLensX(lensX()));
    }

    /** The strip where he left it on the screen, or (never moved) along the picture's bottom, below the face; clear of the dock. */
    private void placeStrip() {
        if (frame.getWidth() <= 0) return;
        int[] f = new int[2], p = new int[2];
        frame.getLocationInWindow(f);
        picture.getLocationInWindow(p);
        float dx = p[0] - f[0], dy = p[1] - f[1];
        ViewGroup.LayoutParams cl = content.getLayoutParams();
        float dock = cl instanceof ViewGroup.MarginLayoutParams ? ((ViewGroup.MarginLayoutParams) cl).bottomMargin : 0;
        strip.setBottomInset(dock);
        float[] s = prefs.strip();
        boolean full = picture.getHeight() > frame.getHeight() * 0.9f;
        strip.placeShare(s[0], s[1], dx + picture.getWidth() / 2f, dy + (full
                ? picture.getHeight() * 0.64f                                     // the record row stands on a full picture's bottom
                : picture.getHeight() - strip.getHeight() / 2f - dp(picture.getContext(), 4)));
    }

    /** Where the lens is across the words' view: the cutout on the top edge, when the phone says (API 28+). */
    private float lensX() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return -1f;
        WindowInsets in = slot.getRootWindowInsets();
        DisplayCutout dc = in == null ? null : in.getDisplayCutout();
        if (dc == null) return -1f;
        int[] at = new int[2];
        slot.getLocationInWindow(at);
        for (Rect r : dc.getBoundingRects()) {
            if (r.top <= 0 && r.width() < slot.getRootView().getWidth() / 2) return r.centerX() - at[0];
        }
        return -1f;
    }

    // ── looks of the controls ────────────────────────────────────────────────

    private void paint() {
        Context c = toggle.getContext();
        boolean on = prefs.open();
        com.fadcam.ui.capture.PrompterDoor.paint(toggle, on, onPicture);
        SheetKit.label(toggle, c.getString(on ? R.string.capture_prompter_hide : R.string.capture_prompter_show));
        toggle.setSelected(on);
        controls.setSpeed(words.motion().lps, words.motion().running);
        strip.setSpeed(words.motion().lps);
    }

    private static android.graphics.drawable.GradientDrawable oval(int colour) {
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        g.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        g.setColor(colour);
        return g;
    }

    private static int dp(Context c, int v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }

    // ── what the words, the strip and the controls say ──────────────────────────

    @Override
    public void onSpeedChanged(float lps, boolean running) {
        prefs.speed(lps);
        controls.setSpeed(lps, running);
        strip.setSpeed(lps);
        if (!running) savePlace();
    }

    @Override
    public void onKeyAct(@NonNull PrompterKeys.Act act, int keyCode) {
        Context c = words.getContext();
        String name = KeyEvent.keyCodeToString(keyCode).replace("KEYCODE_", "").replace('_', ' ').toLowerCase(Locale.ROOT);
        if (!name.isEmpty()) name = Character.toUpperCase(name.charAt(0)) + name.substring(1);
        int what;
        switch (act) {
            case FASTER: what = R.string.capture_prompter_faster; break;
            case SLOWER: what = R.string.capture_prompter_slower; break;
            case AHEAD: what = R.string.capture_prompter_ahead; break;
            case BACK: what = R.string.capture_prompter_back; break;
            case TOP: what = R.string.capture_prompter_top; break;
            default: what = words.motion().running ? R.string.capture_prompter_play : R.string.capture_prompter_pause; break;
        }
        words.flash(c.getString(R.string.capture_prompter_key_did, name, c.getString(what)));
    }

    @Override
    public void onSettled(float progress) {
        if (loaded != null) prefs.place(loaded, progress);
    }

    @Override
    public void onStripSpeed(float lps) {
        words.requestFocus();
        words.setSpeed(lps);
    }

    @Override
    public void onStripMoved(float fx, float fy) {
        prefs.strip(fx, fy);
        int[] s = new int[2], p = new int[2];
        strip.getLocationInWindow(s);
        picture.getLocationInWindow(p);
        int cx = s[0] + strip.getWidth() / 2, cy = s[1] + strip.getHeight() / 2;
        boolean inPicture = cx >= p[0] && cx <= p[0] + picture.getWidth() && cy >= p[1] && cy <= p[1] + picture.getHeight();
        FLog.i(TAG, "strip moved to " + fx + "," + fy + " centre=" + cx + "," + cy + " inPicture=" + inPicture
                + " picture=" + p[0] + "," + p[1]);
    }

    @Override
    public void playPause() {
        words.requestFocus();
        words.playPause();
    }

    @Override
    public void step(int dir) {
        words.requestFocus();
        words.step(dir);
    }

    @Override
    public void toTop() {
        words.requestFocus();
        words.toTop();
    }

    @Override
    public void tune() {
        Activity a = host.getActivity();
        if (a == null) return;
        PrompterTune.show(a, prefs, (look, size, width, mirror, backing) -> {
            prefs.look(look);
            prefs.size(size);
            prefs.width(width);
            prefs.mirror(mirror);
            prefs.backing(backing);
            words.setBacking(backing);
            words.setLook(look, size, width, mirror);
            if (words.shape() == Shape.TICKER) fit();
            FLog.i(TAG, "tuned look=" + look + " size=" + size + " width=" + width + " mirror=" + mirror);
        });
    }
}
