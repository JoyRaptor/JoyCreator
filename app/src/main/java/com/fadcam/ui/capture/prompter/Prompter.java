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
 * <p>Modes: Camera only for now. In Screen and Audio it hides ({@link #onMode}); DOC-1g's Screen-mode card plugs in at
 * {@link #screenModeHook}. DOC-1f's top ticker plugs in at {@link #shape}.</p>
 */
public final class Prompter implements PrompterView.Listener, SpeedStrip.Listener, PrompterControls.Host {

    /** The two shapes (owner pick B3: both, column first). Only the column is built; DOC-1f adds the ticker here. */
    public enum Shape { COLUMN, TICKER }

    private static final String TAG = "Prompter";

    private final Fragment host;
    private final PrompterPrefs prefs;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final FrameLayout slot, picture;
    private final TextView toggle;
    private final PrompterView words;
    private final SpeedStrip strip;
    private final PrompterControls controls;
    @Nullable private PrompterPicker picker;
    private Mode mode = Mode.CAMERA;
    private boolean visible;
    @Nullable private String loaded;
    private int loadSerial;

    public Prompter(@NonNull Fragment host, @NonNull View root) {
        this.host = host;
        Context c = root.getContext();
        prefs = new PrompterPrefs(c);
        slot = root.findViewById(R.id.capture_prompter_slot);
        picture = root.findViewById(R.id.capture_picture);
        toggle = root.findViewById(R.id.capture_prompter_toggle);
        FrameLayout controlsSlot = root.findViewById(R.id.capture_prompter_controls);

        words = new PrompterView(c);
        words.setListener(this);
        slot.addView(words, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        strip = new SpeedStrip(c);
        strip.setListener(this);
        strip.setVisibility(View.GONE);
        SheetKit.label(strip, c.getString(R.string.capture_prompter_strip));
        picture.addView(strip, new FrameLayout.LayoutParams(dp(c, 36), dp(c, 150)));

        controls = new PrompterControls(c, this);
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
        paint();
    }

    /** DOC-1f: which shape shows. The column only, for now. */
    @NonNull
    public Shape shape() {
        return Shape.COLUMN;
    }

    // ── the screen's life ─────────────────────────────────────────────────────

    /** Capture's mode changed (or the screen came back): Camera shows the prompter when it is open; the others hide it. */
    public void onMode(@NonNull Mode m, boolean shown) {
        mode = m;
        if (m == Mode.SCREEN) screenModeHook();
        boolean want = shown && m == Mode.CAMERA && prefs.open();
        toggle.setVisibility(m == Mode.CAMERA ? View.VISIBLE : View.GONE);
        setVisible(want);
        paint();
    }

    /**
     * DOC-1g: Screen mode records the screen, words and all. Owner pick H2: a glass card before recording (hide the
     * words, or record them). Until DOC-1g builds it the prompter simply hides in Screen mode (see {@link #onMode}).
     */
    private void screenModeHook() { }

    /** The screen came back (from the editor, another tab): read the script again, it may have been edited. */
    public void onEnter() {
        if (visible) load(prefs.script(), true);
    }

    public void onLeave() {
        savePlace();
        if (words.motion().running) words.play(false);
    }

    public void release() {
        savePlace();
        main.removeCallbacksAndMessages(null);
        if (picker != null) picker.dismiss();
        words.releaseStrips();
    }

    // ── open, close, script ──────────────────────────────────────────────────

    private void setOpen(boolean on) {
        prefs.open(on);
        FLog.i(TAG, on ? "opened" : "closed");
        if (on && prefs.script() == null) {
            setVisible(mode == Mode.CAMERA);
            pickScript();
        } else {
            setVisible(on && mode == Mode.CAMERA);
        }
        paint();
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
            savePlace();
            if (words.motion().running) words.play(false);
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
            setVisible(mode == Mode.CAMERA);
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
            try {
                JoyFolder jf = JoyFolderHome.open(app);
                if (jf != null) {
                    JoyFs.Entry e = jf.fs.stat(rel);
                    if (e != null && e.size <= DocText.MAX_EDIT_BYTES) body = DocText.decode(jf.readAll(rel)).body;
                }
            } catch (Exception ex) {
                FLog.w(TAG, "could not read the script " + rel, ex);
            }
            final String text = body;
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
                words.setText(text, at);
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
        int want = Math.max(dp(c, 140), Math.round(h * 0.42f));
        ViewGroup.LayoutParams lp = slot.getLayoutParams();
        if (lp.height != want) {
            lp.height = want;
            slot.setLayoutParams(lp);
        }
        float[] s = prefs.strip();
        strip.post(() -> strip.placeShare(s[0], s[1]));
        slot.post(() -> words.setLensX(lensX()));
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
        toggle.setBackground(oval(on ? Studio.ARMED : 0x8C111114));                // ON: solid cyan, the icon cut out
        toggle.setTextColor(on ? ContextCompat.getColor(c, R.color.s_on_go) : ContextCompat.getColor(c, R.color.s_ink));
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
        FLog.i(TAG, "strip moved to " + fx + "," + fy);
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
        PrompterTune.show(a, prefs, (look, size, width, mirror) -> {
            prefs.look(look);
            prefs.size(size);
            prefs.width(width);
            prefs.mirror(mirror);
            words.setLook(look, size, width, mirror);
            FLog.i(TAG, "tuned look=" + look + " size=" + size + " width=" + width + " mirror=" + mirror);
        });
    }
}
