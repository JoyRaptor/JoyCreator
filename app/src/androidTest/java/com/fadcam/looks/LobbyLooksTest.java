package com.fadcam.looks;

import android.accessibilityservice.AccessibilityService;
import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.drawable.InsetDrawable;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Build;
import android.os.ParcelFileDescriptor;
import android.os.SystemClock;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.fragment.app.FragmentActivity;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.Constants;
import com.fadcam.MainActivity;
import com.fadcam.R;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.ui.faditor.slides.SlideCaptureEngine;
import com.fadcam.ui.faditor.slides.SlideDesigns;
import com.fadcam.ui.faditor.slides.SlideEncoder;
import com.fadcam.ui.faditor.transcript.Transcript;
import com.fadcam.ui.faditor.transcript.TranscriptionEngine;
import com.fadcam.ui.settingshub.SettingsHubFragment;
import com.fadcam.ui.settingshub.SettingsKey;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import cc.joycreator.joybrush.android.library.DrawingLibrary;

/**
 * Owed looks from the lobby: ICON-b, DR2-e (palette, fan, "Reading the words"), REC-phone (JoyBrush earlier versions)
 * and one HYG5 row (a built-in generated slide rendered to a film). Makes only TEST things, plays nothing, picks
 * nothing through the system, and changes settings only on an emulator (put back afterwards).
 *
 * <p>Not here: REC-phone's "folder removed" (a TEST folder cannot be made the Joy Creator folder without the system
 * picker, and the owner's folder is not to be touched). The relaunch is close-and-reopen, not a force-stop.</p>
 */
@RunWith(AndroidJUnit4.class)
public class LobbyLooksTest {

    private static final String VERSION_ROW = "Go back to the drawing as it was";

    private final Look look = new Look("lobby");

    @Test
    public void owedLooks() {
        boolean emulator = Build.HARDWARE.contains("ranchu") || Build.HARDWARE.contains("goldfish");
        SharedPreferences prefs = SharedPreferencesManager.getInstance(Look.app()).sharedPreferences;
        boolean hadFirst = prefs.contains(Constants.FIRST_INSTALL_CHECKED_KEY);
        boolean hadDone = prefs.contains(Constants.COMPLETED_ONBOARDING_KEY);
        boolean first = prefs.getBoolean(Constants.FIRST_INSTALL_CHECKED_KEY, false);
        boolean done = prefs.getBoolean(Constants.COMPLETED_ONBOARDING_KEY, false);
        try {
            if (emulator) {
                // A fresh emulator would show the intro and the folder step instead of the lobby.
                prefs.edit().putBoolean(Constants.FIRST_INSTALL_CHECKED_KEY, true)
                        .putBoolean(Constants.COMPLETED_ONBOARDING_KEY, true).commit();
                picker(false);
            }
            look.step("lobby-opens", this::lobby);
            look.step("icon-b-floor", this::floorIcons);
            look.step("cap-ovl-pill", this::overlayPill);
            look.step("dr2e-fan-bits", () -> fan(R.string.lobby_floor_bits, R.string.nav_fan_torch, "fan-bits"));
            look.step("dr2e-fan-setup", () -> fan(R.string.lobby_floor_setup, R.string.nav_fan_folder, "fan-setup"));
            look.step("dr2e-palette", this::palette);
            look.step("icon-b-settings-space", () -> hubRow(SettingsKey.SPACE, R.string.settingshub_space, "hub-space"));
            look.step("icon-b-settings-recently-deleted",
                    () -> hubRow(SettingsKey.RECENTLY_DELETED, R.string.settingshub_recently_deleted, "hub-recently-deleted"));
            // (the slide's renderer is ARM code the cloud emulator's translation dies on: SIGILL, 12-24)
            if (emulator) look.info("generated slide NOT CHECKED on an emulator");
            else look.step("hyg5-generated-slide", this::slide);
            look.step("rec-phone-earlier-versions", this::earlierVersions);
            // Last: the speech run cannot be stopped part way and would slow whatever came after it.
            look.step("dr2e-reading-the-words", this::readingTheWords);
        } finally {
            if (emulator) {
                SharedPreferences.Editor e = prefs.edit();
                if (hadFirst) e.putBoolean(Constants.FIRST_INSTALL_CHECKED_KEY, first);
                else e.remove(Constants.FIRST_INSTALL_CHECKED_KEY);
                if (hadDone) e.putBoolean(Constants.COMPLETED_ONBOARDING_KEY, done);
                else e.remove(Constants.COMPLETED_ONBOARDING_KEY);
                e.commit();
                picker(true);
            }
        }
    }

    private static void picker(boolean on) {
        for (String p : new String[]{"com.google.android.documentsui", "com.android.documentsui"}) {
            try (ParcelFileDescriptor out = Look.ins().getUiAutomation()
                    .executeShellCommand("pm " + (on ? "enable" : "disable-user") + " --user 0 " + p);
                 FileInputStream in = new FileInputStream(out.getFileDescriptor())) {
                byte[] b = new byte[512];
                while (in.read(b) > 0) { /* wait for the command to finish */ }
            } catch (Exception ignored) {
            }
        }
    }

    private static String words(int id) {
        return Look.app().getString(id);
    }

    private void lobby() throws Exception {
        Look.app().startActivity(new Intent(Look.app(), MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
        look.waitFor("the lobby's magnifier", v -> v.getId() == R.id.lobby_search, 30_000);
        Look.sleep(3500);
        look.shot("lobby");
        look.tree("lobby");
    }

    // ── ICON-b ──────────────────────────────────────────────────────────

    /** CAP-OVL: the first touch, Capture's Overlay pill. Starts and stops the floating recorder; records nothing. */
    private void overlayPill() throws Exception {
        if (!android.provider.Settings.canDrawOverlays(Look.app())) {
            look.info("CAP-OVL NOT CHECKED: 'Display over other apps' is not allowed here, and a system page is never tapped");
            return;
        }
        View[] pill = new View[1];
        Look.main(() -> pill[0] = Look.first(v -> v.getId() == R.id.lobby_hero_overlay));
        if (pill[0] == null) {
            // the room's own name in the row under the banner
            look.tap(look.waitFor("CAPTURE in the room row", v -> {
                if (!(v instanceof TextView) || !((TextView) v).getText().toString().equalsIgnoreCase("Capture")) return false;
                android.graphics.Rect r = new android.graphics.Rect();
                return v.getGlobalVisibleRect(r)
                        && r.top < Look.app().getResources().getDisplayMetrics().heightPixels / 3;
            }, 8000));
            Look.sleep(2000);
            pill[0] = look.waitFor("Capture's Overlay pill", v -> v.getId() == R.id.lobby_hero_overlay, 8000);
        }
        look.shot("cap-ovl-before");
        boolean was = com.fadcam.fadrec.ui.OverlayLauncher.isRunning();
        look.tap(pill[0]);
        Look.sleep(3000);
        look.shot("cap-ovl-started");
        boolean now = com.fadcam.fadrec.ui.OverlayLauncher.isRunning();
        if (now == was) throw new AssertionError("the pill did not change the overlay (running " + was + ")");
        look.tap(pill[0]);
        Look.sleep(3000);
        look.shot("cap-ovl-stopped");
        if (com.fadcam.fadrec.ui.OverlayLauncher.isRunning() != was) throw new AssertionError("the second touch did not put it back");
    }

    private void floorIcons() throws Exception {
        List<String> bare = new ArrayList<>();
        for (int id : new int[]{R.string.lobby_floor_finder, R.string.lobby_floor_remote, R.string.lobby_floor_setup}) {
            View word = look.want(words(id), 8000);
            boolean[] art = new boolean[1];
            Look.main(() -> {
                View icon = ((ViewGroup) word.getParent()).getChildAt(0);
                art[0] = icon.getForeground() != null;
            });
            if (!art[0]) bare.add(words(id));
        }
        look.shot("floor-icons");
        if (!bare.isEmpty()) throw new AssertionError("still a font glyph, no drawing: " + bare);
    }

    private void hubRow(SettingsKey key, int title, String name) throws Exception {
        lobby();
        Activity a = Look.resumed();
        Look.main(() -> SettingsHubFragment.openAt((FragmentActivity) a, key));
        try {
            View t = look.want(words(title), 10_000);
            Look.sleep(1500);
            boolean[] art = new boolean[1];
            Look.main(() -> {
                View row = t;
                for (int up = 0; up < 3 && !art[0] && row.getParent() instanceof View; up++) {
                    row = (View) row.getParent();
                    art[0] = Look.firstIn(row, v -> v.getBackground() instanceof InsetDrawable) != null;
                }
            });
            look.shot(name);
            if (!art[0]) throw new AssertionError("the row has no drawing of its own");
        } finally {
            Look.back();
        }
    }

    // ── DR2-e ───────────────────────────────────────────────────────────

    private void fan(int word, int child, String name) throws Exception {
        lobby();
        View w = look.want(words(word), 8000);
        look.hold(w, 1500, () -> {
            look.want(words(child), 3000);
            look.shot(name);
        });
        Look.sleep(800);
    }

    private void palette() throws Exception {
        lobby();
        look.tap(look.waitFor("the magnifier", v -> v.getId() == R.id.lobby_search, 5000));
        String hint = words(R.string.nav_palette_hint);
        View field = look.waitFor("the palette's field",
                v -> v instanceof EditText && hint.contentEquals(String.valueOf(v.getContentDescription())), 8000);
        try {
            Look.sleep(1500);
            look.shot("palette-open");
            Look.ins().sendStringSync("torch");
            Look.sleep(1500);
            String[] typed = new String[1];
            Look.main(() -> typed[0] = String.valueOf(((EditText) field).getText()));
            look.shot("palette-typed");
            look.tree("palette-typed");
            if (!"torch".equalsIgnoreCase(typed[0])) throw new AssertionError("the field reads '" + typed[0] + "'");
            look.waitFor("a result about the torch",
                    v -> !(v instanceof EditText) && v instanceof TextView
                            && String.valueOf(((TextView) v).getText()).startsWith("Torch"), 4000);
        } finally {
            for (int i = 0; i < 3 && shown(field); i++) Look.back();
        }
    }

    private static boolean shown(View v) {
        boolean[] s = new boolean[1];
        Look.main(() -> s[0] = v.isAttachedToWindow() && v.isShown());
        return s[0];
    }

    private void readingTheWords() throws Exception {
        TranscriptionEngine engine = new TranscriptionEngine(Look.app());
        // Only a model already on the phone (never a download); the slower ones first, so the pill lasts.
        TranscriptionEngine.ModelType model = null;
        for (TranscriptionEngine.ModelType t : new TranscriptionEngine.ModelType[]{
                TranscriptionEngine.ModelType.ACCURATE, TranscriptionEngine.ModelType.WHISPER_BASE_EN,
                TranscriptionEngine.ModelType.FAST}) {
            if (model == null && engine.isModelReady(t)) model = t;
        }
        if (model == null) {
            look.info("Reading the words NOT CHECKED: no speech model on this device");
            return;
        }
        File wav = new File(Look.app().getCacheDir(), "TEST-words.wav");
        StudioSoundLooksTest.speech(wav, 8 * 60_000L);   // a plain hiss is skipped as silence and read at once
        lobby();
        engine.transcribe(Uri.fromFile(wav), 0, 8 * 60_000L, model, new TranscriptionEngine.Callback() {
            @Override public void onProgress(@NonNull String status, float fraction) { }
            @Override public void onResult(@NonNull Transcript transcript) { look.info("transcript finished"); }
            @Override public void onError(@NonNull String message) { look.info("transcript error: " + message); }
        });
        try {
            View pill = look.wantPart(words(R.string.livestrip_transcribe), 30_000);
            boolean[] seen = new boolean[1];
            for (int i = 0; i < 3; i++) {
                Look.sleep(1500);
                Look.main(() -> seen[0] |= pill.isShown() && pill.getGlobalVisibleRect(new android.graphics.Rect()));
                look.shot("reading-the-words-" + i);
            }
            if (!seen[0]) throw new AssertionError("the words are there but not on the screen");
        } finally {
            Look.sleep(3000);
            engine.shutdown();
            wav.delete();
        }
    }

    // ── HYG5: a generated slide still renders ──────────────────────────

    private void slide() throws Exception {
        lobby();   // the renderer opens its own see-through screen, so the app has to be in front
        File dir = new File(Look.app().getCacheDir(), "TEST-slide");
        File frames = new File(dir, "frames");
        frames.mkdirs();
        File html = new File(dir, "TEST.html");
        File film = new File(dir, "TEST.mp4");
        try {
            try (OutputStream o = new FileOutputStream(html)) {
                o.write(SlideDesigns.build(540, 960, "title", "bold", "TEST SLIDE", 2000)
                        .getBytes(StandardCharsets.UTF_8));
            }
            SlideCaptureEngine.Result r = new SlideCaptureEngine().capturePngSequence(
                    Look.app(), html.getAbsolutePath(), 540, 960, 30, 2000, frames);
            if (!r.ok) throw new AssertionError("capture: " + r.error);
            if (!new SlideEncoder().encodePngSequenceToMp4(frames, film, 30)) throw new AssertionError("encode failed");
            MediaMetadataRetriever m = new MediaMetadataRetriever();
            try {
                m.setDataSource(film.getAbsolutePath());
                long ms = Long.parseLong(m.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION));
                look.info("slide film " + ms + " ms from " + r.frameCount + " frames");
                Bitmap b = m.getFrameAtTime(1_500_000L, MediaMetadataRetriever.OPTION_CLOSEST);
                if (b == null) throw new AssertionError("no frame in the film");
                try (OutputStream o = new FileOutputStream(new File(look.dir, "slide-frame.png"))) {
                    b.compress(Bitmap.CompressFormat.PNG, 100, o);
                }
                look.say("LOOK  lobby slide-frame: slide-frame.png");
                if (Math.abs(ms - 2000) > 300) throw new AssertionError("film is " + ms + " ms, asked 2000");
                if (differing(b, null, 0, 0, b.getWidth(), b.getHeight()) < 20) throw new AssertionError("frame is blank");
            } finally {
                m.release();
            }
        } finally {
            wipe(dir);
        }
    }

    private static void wipe(File f) {
        File[] in = f.listFiles();
        if (in != null) for (File c : in) wipe(c);
        f.delete();
    }

    // ── REC-phone: JoyBrush earlier versions ───────────────────────────

    private void earlierVersions() throws Exception {
        String before = DrawingLibrary.lastOpened(Look.app());
        String file = DrawingLibrary.create(Look.app());
        if (file == null) throw new AssertionError("no new drawing");
        String name = "TEST looks " + System.currentTimeMillis();
        try {
            if (!DrawingLibrary.rename(Look.app(), file, name)) throw new AssertionError("could not name it TEST");
            Activity room = openDrawing(file);
            paint(room, 0.38f, "first strokes");
            Look.sleep(1500);
            look.shot("versions-first-strokes");
            leave(room);

            room = openDrawing(file);
            look.shot("versions-reopened");
            paint(room, 0.55f, "more strokes");
            Look.sleep(40_000);
            look.shot("versions-more-strokes");

            int own = ownVersions(file);
            look.info("versions of the TEST drawing on disk: " + own);
            if (own < 1) throw new AssertionError("no earlier version was kept");
            List<View> rows = openVersions();
            look.shot("versions-list");
            look.tree("versions-list");
            if (rows.size() < own) throw new AssertionError(rows.size() + " rows for " + own + " versions");
            boolean[] pictured = {true};
            Look.main(() -> {
                for (int i = 0; i < own; i++) pictured[0] &= ((TextView) rows.get(i)).getCompoundDrawablesRelative()[0] != null;
            });
            if (!pictured[0]) throw new AssertionError("a version row has no picture");

            // Newest first and this drawing's own come first: the last of its own is its oldest.
            look.tap(rows.get(own - 1));
            Look.sleep(8000);
            look.shot("versions-went-back");
            openVersions();
            look.shot("versions-after-going-back");
            Look.back();
        } finally {
            Activity a = Look.resumed();
            if (a != null && a.getClass().getName().endsWith("JoyBrushActivity")) leave(a);
            String why = DrawingLibrary.delete(Look.app(), file);
            if (why != null) look.info("TEST drawing '" + name + "' left in the list: " + why);
            // Put "Carry on" back to the drawing it offered before.
            if (before != null) DrawingLibrary.fileToOpen(Look.app(), DrawingLibrary.openIntent(Look.app(), before));
        }
    }

    private Activity openDrawing(String file) throws Exception {
        Look.app().startActivity(DrawingLibrary.openIntent(Look.app(), file).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        look.wantPart("Joybot — ask it", 30_000);
        Look.sleep(5000);
        Activity a = Look.resumed();
        if (a == null || !a.getClass().getName().endsWith("JoyBrushActivity")) throw new AssertionError("not in JoyBrush");
        return a;
    }

    /** Home (so it saves), then the screen is closed. A test cannot force-stop its own app. */
    private void leave(Activity room) {
        Look.ins().getUiAutomation().performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME);
        Look.sleep(3000);
        Look.main(room::finish);
        Look.sleep(3000);
    }

    /** Three pen strokes (a pen draws in every finger mode); fails when the screen did not change. */
    private void paint(Activity room, float top, String what) throws Exception {
        android.graphics.Rect r = Look.placeNow((View) Look.get(room, "canvas"));
        int x0 = r.left + (int) (r.width() * 0.3f), x1 = r.left + (int) (r.width() * 0.72f);
        int y = r.top + (int) (r.height() * top);
        int step = r.height() / 30;
        // Pictured before and after: a phone brings its own tool in hand and open panels.
        look.shot("before-" + what.replace(' ', '-'));
        Bitmap before = Look.ins().getUiAutomation().takeScreenshot();
        for (int i = 0; i < 3; i++) {
            pen(x0, y + i * step, x1, y + i * step + step);
            Look.sleep(500);
        }
        Look.sleep(1500);
        // A phone may not take the built pen: the system's own stylus, then a finger, draw the same lines. Said which.
        for (String source : new String[]{"stylus", "touchscreen"}) {
            Bitmap now = Look.ins().getUiAutomation().takeScreenshot();
            if (differing(now, before, x0, y - step, x1, y + 4 * step) >= 20) break;
            look.info(what + ": nothing yet, trying input " + source);
            for (int i = 0; i < 3; i++) {
                shell("input " + source + " swipe " + x0 + " " + (y + i * step) + " " + x1 + " " + (y + i * step + step) + " 500");
                Look.sleep(500);
            }
            Look.sleep(1500);
        }
        look.shot("after-" + what.replace(' ', '-'));
        look.tree("after-" + what.replace(' ', '-'));
        Bitmap after = Look.ins().getUiAutomation().takeScreenshot();
        if (differing(after, before, x0, y - step, x1, y + 4 * step) < 20) {
            throw new AssertionError(what + " did not show (is the tool in hand a brush?)");
        }
    }

    private static void shell(String command) throws Exception {
        try (ParcelFileDescriptor out = Look.ins().getUiAutomation().executeShellCommand(command);
             FileInputStream in = new FileInputStream(out.getFileDescriptor())) {
            byte[] b = new byte[512];
            while (in.read(b) > 0) { /* wait for the command to finish */ }
        }
    }

    /** Sampled pixels in the box that differ from {@code other}, or from the box's first pixel when null. */
    private static int differing(Bitmap a, Bitmap other, int x0, int y0, int x1, int y1) {
        Bitmap s = a.getConfig() == Bitmap.Config.HARDWARE ? a.copy(Bitmap.Config.ARGB_8888, false) : a;
        Bitmap o = other != null && other.getConfig() == Bitmap.Config.HARDWARE
                ? other.copy(Bitmap.Config.ARGB_8888, false) : other;
        int n = 0;
        int first = s.getPixel(x0, y0);
        for (int y = y0; y < y1; y += 4) {
            for (int x = x0; x < x1; x += 4) {
                int was = o == null ? first : o.getPixel(x, y);
                int now = s.getPixel(x, y);
                if (Math.abs((now >> 16 & 255) - (was >> 16 & 255)) + Math.abs((now >> 8 & 255) - (was >> 8 & 255))
                        + Math.abs((now & 255) - (was & 255)) > 30) n++;
            }
        }
        return n;
    }

    private static void pen(float x0, float y0, float x1, float y1) {
        long t = SystemClock.uptimeMillis();
        penEvent(t, MotionEvent.ACTION_DOWN, x0, y0);
        for (int i = 1; i <= 30; i++) {
            Look.sleep(12);
            penEvent(t, MotionEvent.ACTION_MOVE, x0 + (x1 - x0) * i / 30, y0 + (y1 - y0) * i / 30);
        }
        penEvent(t, MotionEvent.ACTION_UP, x1, y1);
    }

    private static void penEvent(long downAt, int action, float x, float y) {
        MotionEvent.PointerProperties[] p = {new MotionEvent.PointerProperties()};
        p[0].toolType = MotionEvent.TOOL_TYPE_STYLUS;
        MotionEvent.PointerCoords[] c = {new MotionEvent.PointerCoords()};
        c[0].x = x;
        c[0].y = y;
        c[0].pressure = 0.8f;
        c[0].size = 1;
        MotionEvent e = MotionEvent.obtain(downAt, SystemClock.uptimeMillis(), action, 1, p, c, 0, 0, 1, 1, 0, 0,
                InputDevice.SOURCE_STYLUS, 0);
        Look.ins().getUiAutomation().injectInputEvent(e, true);
        e.recycle();
    }

    private static int ownVersions(String file) {
        File drawing = new File(DrawingLibrary.dir(Look.app()), file);
        String stem = file.substring(0, file.lastIndexOf('.'));
        File[] in = new File(new File(drawing.getParentFile(), "recent"), stem).listFiles();
        int n = 0;
        if (in != null) for (File f : in) if (f.getName().endsWith(".joybrush")) n++;
        return n;
    }

    /** Joybot, then "Earlier versions…": the version rows, newest first. */
    private List<View> openVersions() {
        look.tap(look.wantPart("Joybot — ask it", 8000));
        look.tap(look.wantPart("Go back to how this drawing looked", 8000));
        look.wantPart(VERSION_ROW, 8000);
        Look.sleep(1000);
        List<View> rows = new ArrayList<>();
        Look.main(() -> {
            for (View root : Look.roots()) collect(root, rows);
        });
        return rows;
    }

    private static void collect(View v, List<View> out) {
        if (v.getVisibility() != View.VISIBLE) return;
        if (v instanceof TextView && Look.says(v, VERSION_ROW, false)) out.add(v);
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) collect(g.getChildAt(i), out);
        }
    }
}
