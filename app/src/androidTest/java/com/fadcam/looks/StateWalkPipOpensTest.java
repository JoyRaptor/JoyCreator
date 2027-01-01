package com.fadcam.looks;

import android.accessibilityservice.AccessibilityService;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.net.Uri;
import android.view.View;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.ui.faditor.FaditorEditorActivity;
import com.fadcam.ui.faditor.fx.FxGradeMigration;
import com.fadcam.ui.faditor.keyframe.Easing;
import com.fadcam.ui.faditor.keyframe.KeyframeSet;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.project.ProjectStorage;
import com.fadcam.ui.faditor.transform.mesh.MeshWarpSpec;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/**
 * STATE walk (STU-openlook): a project opens, paused, on a small picture or a small film over a blue one, with a title above it. Nothing is
 * touched. The picture has its effect card, the film its bend (a picture on this lane cannot be bent) as soon as the GL preview runs, not only after the next touch; neither it nor the title is gone
 * for a moment while that preview takes over; the same after leaving the app and coming back, after turning the screen, for a project
 * left while it opened, and played across. A preview that cannot draw leaves the picture where it is.
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkPipOpensTest {
    private static final int W = StateWalkMaskHand.W, H = StateWalkMaskHand.H;
    private static final String[] CASES = {"plain", "card", "film", "film-bent"};

    private interface Does { void run() throws Exception; }

    // ── the project ──────────────────────────────────────────────────────

    /** Left half grey-red, right half green. */
    private static Clip picture() throws Exception {
        File f = new File(Look.app().getCacheDir(), "TEST-walk-opens.png");
        Bitmap b = Bitmap.createBitmap(640, 360, Bitmap.Config.ARGB_8888);
        b.eraseColor(0xFF20C040);
        Paint red = new Paint();
        red.setColor(0xFFA07878);
        new Canvas(b).drawRect(0, 0, 320, 360, red);
        try (FileOutputStream o = new FileOutputStream(f)) { b.compress(Bitmap.CompressFormat.PNG, 100, o); }
        Clip c = new Clip(Uri.fromFile(f), 3_600_000);
        c.setImageClip(true);
        return c;
    }

    /** The small one, from here to there. */
    private static Clip small(String as, long from, long to) throws Exception {
        boolean film = as.startsWith("film");
        long own = film ? Math.min(to - from, 4000) : to - from;      // the test's film has 4 s: slower, if it must last longer
        Clip c = film ? StateWalkShapeHand.clip('A', (int) own) : picture();
        c.setAudioMuted(true);
        c.setOutPointMs(own);
        c.setSpeedMultiplier(own / (float) (to - from));
        c.setLayerId("small");
        c.setOverlayStartMs(from);
        KeyframeSet at = new KeyframeSet();
        at.getOrCreate(KeyframeSet.X).put(from, 0.5f, Easing.LINEAR);
        at.getOrCreate(KeyframeSet.Y).put(from, 0.55f, Easing.LINEAR);
        at.getOrCreate(KeyframeSet.SCALE).put(from, 0.6f, Easing.LINEAR);
        c.setOverlayTransform(at);
        if (as.equals("card")) {
            c.getEffectStack().setSaturation(0);
            if (!FxGradeMigration.migrate(c.getEffectStack(), c.getOrCreateFx())) throw new AssertionError("no card was made");
        } else if (as.equals("film-bent")) {
            MeshWarpSpec bend = MeshWarpSpec.lattice(1);
            bend.handles()[0] = 0.25f;
            bend.handles()[1] = 0.25f;
            c.setMesh(bend);
        }
        return c;
    }

    private static FaditorProject project(String as, long film, long from, long to) throws Exception {
        FaditorProject p = StateWalkMaskHand.film("opens " + as, film);
        p.getTimeline().addOverlayClip(small(as, from, to));
        p.getTimeline().getOrCreateTrackFlags("small").zIndex = 3;
        StateWalkTitleHand.title(p, "Sea", 0.12f, 0.12f, 0, film);
        return p;
    }

    // ── the eye ──────────────────────────────────────────────────────────

    /** The screen, as often as the device gives it, from before {@code does} until {@code ms} after it began. A quarter of its size. */
    private static List<Bitmap> during(long ms, Does does) throws Exception {
        List<Bitmap> shots = new ArrayList<>();
        java.util.concurrent.atomic.AtomicBoolean end = new java.util.concurrent.atomic.AtomicBoolean();
        Thread eye = new Thread(() -> {
            while (!end.get()) {
                Bitmap s = null;
                try { s = Look.ins().getUiAutomation().takeScreenshot(); } catch (RuntimeException ignored) { }
                if (s != null) {
                    Bitmap soft = s.copy(Bitmap.Config.ARGB_8888, false);
                    shots.add(Bitmap.createScaledBitmap(soft, soft.getWidth() / 4, soft.getHeight() / 4, true));
                }
                Look.sleep(20);
            }
        });
        long from = System.currentTimeMillis();
        eye.start();
        try {
            does.run();
            while (System.currentTimeMillis() - from < ms) Look.sleep(200);
        } finally {
            end.set(true);
            eye.join(10_000);
        }
        return shots;
    }

    private static int far(int a, int b) {
        return Math.max(Math.abs(Color.red(a) - Color.red(b)), Math.max(Math.abs(Color.green(a) - Color.green(b)), Math.abs(Color.blue(a) - Color.blue(b))));
    }

    /** Neither the film's blue nor the black of a screen without a film. */
    private static boolean pictureIn(Bitmap quarter, Rect c) {
        int at = quarter.getPixel((c.left + (int) (c.width() * 0.42)) / 4, (c.top + (int) (c.height() * 0.6)) / 4);
        return far(at, StateWalkMaskHand.BLUE) > 40 && far(at, Color.BLACK) > 40;
    }

    private static boolean titleIn(Bitmap quarter, Rect c) {
        int n = 0;
        for (int y = c.top / 4 + 1; y < (c.top + c.height() * 0.24) / 4; y++) for (int x = (int) (c.left + c.width() * 0.35) / 4; x < (c.left + c.width() * 0.65) / 4; x++) if (StateWalkTitleHand.isWhite(quarter.getPixel(x, y))) n++;
        return n >= 4;
    }

    /** The film underneath, at its left edge: not so while the test's own empty screen or a starting Studio is up. */
    private static boolean filmIn(Bitmap quarter, Rect c) {
        return far(quarter.getPixel((c.left + (int) (c.width() * 0.04)) / 4, (c.top + (int) (c.height() * 0.6)) / 4), StateWalkMaskHand.BLUE) < 30;
    }

    /** Studio as it opens: from the first screen with the film after the last one without it at the start. */
    private static List<Bitmap> opened(List<Bitmap> shots, Rect c) {
        int from = 0;
        for (int i = 0; i < shots.size() / 2; i++) if (!filmIn(shots.get(i), c)) from = i + 1;
        return shots.subList(from, shots.size());
    }

    /** Once there it stays, or ({@code goes}) goes once and does not come again. Where it came is kept as a picture. */
    private static void once(StateWalkMaskHand h, String name, List<Bitmap> shots, Predicate<Bitmap> there, boolean goes) throws Exception {
        StringBuilder line = new StringBuilder();
        int came = -1, gone = -1, again = -1;
        for (int i = 0; i < shots.size(); i++) {
            boolean is = there.test(shots.get(i));
            line.append(is ? '#' : '.');
            if (is && came < 0) came = i;
            if (!is && came >= 0 && gone < 0) gone = i;
            if (is && gone >= 0 && again < 0) again = i;
        }
        h.look.info(name + " on " + shots.size() + " screens one after another: " + line);
        int wrong = goes ? again : gone;
        if (wrong >= 0) for (int i = Math.max(0, gone - 1); i <= Math.min(shots.size() - 1, gone + 1); i++) h.save(shots.get(i), name.replace(' ', '-') + "-gone-" + i);
        if (came < 0) throw new AssertionError(name + " never came");
        if (goes) h.save(shots.get(came), name.replace(' ', '-') + "-came-" + came);
        if (goes && gone < 0) throw new AssertionError(name + " came on screen " + came + " and was still there at the end");
        if (wrong >= 0) throw new AssertionError(name + " was gone on screen " + gone + " of " + shots.size() + (again >= 0 ? " and there again on " + again : ""));
    }

    private static Object composite(StateWalkMaskHand h) { return h.a.findViewById(R.id.fx_preview_view); }

    private static long plans(StateWalkMaskHand h) { return ((Number) Look.get(composite(h), "plansSet")).longValue(); }

    /** That the picture is what it should be: told against the plain one. */
    private static void is(StateWalkMaskHand h, String as, Bitmap b, Bitmap plain) {
        if (as.equals("card")) {
            int worst = 0;
            for (int y = (int) (H * 0.4); y < H * 0.7; y += 4) for (int x = (int) (W * 0.3); x < W * 0.7; x += 4) {
                int p = b.getPixel(x, y);
                worst = Math.max(worst, Math.max(Math.abs(Color.red(p) - Color.green(p)), Math.abs(Color.blue(p) - Color.green(p))));
            }
            h.look.info(as + ": the furthest from grey is " + worst + " of 255");
            if (worst > 12) throw new AssertionError("the card is not on it: " + worst + " of 255 from grey");
        } else if (as.equals("film-bent")) {
            double off = StateWalkMaskHand.off(b, plain);
            h.look.info(as + ": another than the plain one on " + off + " of the points");
            if (off < 0.02) throw new AssertionError("it is not bent");
        }
    }

    // ── the walks ────────────────────────────────────────────────────────

    @Test public void openedUntouchedLeftAndTurned() throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-small-opens")) {
            StateWalkEditHand e = new StateWalkEditHand(h);
            e.s.ownFilms();
            Bitmap[] plain = {null};
            for (String as : CASES) {
                h.open(StateWalkMaskHand.film("nothing small", 1000));   // so that every screen before it shows the film alone
                FaditorProject p = project(as, 1000, 0, 1000);
                List<Bitmap> opening = during(14_000, () -> h.open(p));
                Bitmap untouched = h.glance();
                h.save(untouched, as + "-untouched");
                long had = plans(h);
                Look.sleep(3000);
                long has = plans(h);
                Rect c = h.canvas();
                h.look.step(as + "-comes-once", () -> once(h, as + " picture", opened(opening, c), b -> pictureIn(b, c), false));
                h.look.step(as + "-title-comes-once", () -> once(h, as + " title", opened(opening, c), b -> titleIn(b, c), false));
                h.look.step(as + "-no-more-plans", () -> {
                    h.look.info(as + ": " + had + " plans after opening, " + has + " three seconds later");
                    if (has != had) throw new AssertionError("the paused preview is planned again and again: " + had + ", then " + has);
                });
                List<Bitmap> away = during(16_000, () -> {
                    Look.ins().getUiAutomation().performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME);
                    Look.sleep(7000);       // Android refuses another app's screen for five seconds after Home
                    Look.app().startActivity(new Intent(h.a.getIntent()).setFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                });
                if (Look.resumed() != h.a) throw new AssertionError("Studio did not come back from Home");
                Bitmap back = h.glance();
                h.save(back, as + "-back");
                h.look.info(as + ": " + away.size() + " screens while away and back");
                Look.main(() -> h.a.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE));
                Look.sleep(5000);
                h.look.shot(as + "-turned");
                Bitmap turned = h.glance();
                Look.main(() -> h.a.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT));
                Look.sleep(5000);
                Bitmap upright = h.glance();
                h.save(turned, as + "-turned-now");
                h.save(upright, as + "-upright");
                Bitmap touched = e.see(400, as + "-touched");
                if (as.equals("plain") || as.equals("film")) plain[0] = touched;
                h.look.step(as + "-touched-is-right", () -> is(h, as, touched, plain[0]));
                h.look.step(as + "-untouched-is-right", () -> { is(h, as, untouched, plain[0]); h.same(as + ", untouched", untouched, touched); });
                h.look.step(as + "-back-is-right", () -> h.same(as + ", away and back", back, touched));
                h.look.step(as + "-turned-is-right", () -> { is(h, as, turned, plain[0]); h.same(as + ", turned and back", upright, touched); });
            }
            h.end();
        }
    }

    /** The brightest point where the title stands: half see-through on blue, and brighter where it lies there twice. */
    private static int brightest(Bitmap quarter, Rect c) {
        int top = 0;
        for (int y = c.top / 4 + 1; y < (c.top + c.height() * 0.24) / 4; y++) for (int x = (int) (c.left + c.width() * 0.35) / 4; x < (c.left + c.width() * 0.65) / 4; x++) top = Math.max(top, Color.red(quarter.getPixel(x, y)));
        return top;
    }

    /** A half see-through title over a small film: there on every screen as the project opens. On how many it lies there twice is told. */
    @Test public void aHalfSeenTitleStays() throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-small-half-title")) {
            new StateWalkEditHand(h).s.ownFilms();
            halfTitle(h, "film", "half title", () -> { });
            h.end();
        }
    }

    /**
     * The same where the preview draws slowly, as on a small phone: each new plan is drawn 700 ms late, so a title that is
     * nowhere until the next one is seen missing every time, not by luck.
     */
    @Test public void aHalfSeenTitleStaysWhereThePreviewIsSlow() throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-small-slow")) {
            new StateWalkEditHand(h).s.ownFilms();
            for (String as : new String[]{"film", "film-bent", "card"}) {
                java.util.concurrent.atomic.AtomicBoolean end = new java.util.concurrent.atomic.AtomicBoolean();
                java.util.concurrent.atomic.AtomicInteger held = new java.util.concurrent.atomic.AtomicInteger();
                try {
                    halfTitle(h, as, "slow " + as + " title", () -> slow(h.a, end, held));
                } finally {
                    end.set(true);
                }
                h.look.info("slow " + as + ": the preview's drawing thread was held " + held.get() + " times");
                if (held.get() < 1) throw new AssertionError("NOT TRIED: the preview was not slowed");
                Look.sleep(1000);
            }
            h.end();
        }
    }

    /** From the next Studio's first moment on its preview's drawing thread rests 700 ms each time it is given a new plan, before it draws that. */
    private static void slow(FaditorEditorActivity before, java.util.concurrent.atomic.AtomicBoolean end, java.util.concurrent.atomic.AtomicInteger held) {
        new Thread(() -> {
            View v = null;
            long had = 0;
            while (!end.get()) {
                if (v == null) {
                    android.app.Activity now = Look.resumed();
                    v = now == null || now == before ? null : now.findViewById(R.id.fx_preview_view);
                }
                android.os.Handler gl = v == null ? null : (android.os.Handler) Look.get(v, "glHandler");
                long has = gl == null ? had : ((Number) Look.get(v, "plansSet")).longValue();
                if (has != had) {
                    had = has;
                    held.incrementAndGet();
                    gl.postAtFrontOfQueue(() -> { if (!end.get()) Look.sleep(700); });
                }
                Look.sleep(1);
            }
        }).start();
    }

    private static void halfTitle(StateWalkMaskHand h, String as, String name, Runnable first) throws Exception {
        h.open(StateWalkMaskHand.film("nothing small", 1000));
        FaditorProject p = project(as, 1000, 0, 1000);
        for (com.fadcam.ui.faditor.model.TextOverlayItem o : p.getTimeline().getTextOverlays()) o.setColorInt(0x80FFFFFF);
        first.run();
        List<Bitmap> all = during(14_000, () -> h.open(p));
        Rect c = h.canvas();
        List<Bitmap> shots = opened(all, c);
        int rest = brightest(shots.get(shots.size() - 1), c), twice = 0, most = 0;
        StringBuilder line = new StringBuilder();
        for (Bitmap b : shots) {
            int is = brightest(b, c);
            if (is > rest + 12) twice++;
            most = Math.max(most, is);
            line.append(is).append(' ');
        }
        h.look.info(name + ": at rest " + rest + " of 255, denser on " + twice + " of " + shots.size() + " screens, " + most + " at the most: " + line);
        if (rest < 60) throw new AssertionError("NOT TRIED: the title is not seen at rest, " + rest);
        h.look.step(name.replace(' ', '-') + "-stays", () -> once(h, name, shots, b -> brightest(b, c) > rest * 2 / 3, false));
    }

    @Test public void leftWhileItOpenedAndPlayedAcross() throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-small-played")) {
            StateWalkEditHand e = new StateWalkEditHand(h);
            e.s.ownFilms();
            FaditorProject p = project("card", 1000, 0, 1000);
            if (!new ProjectStorage(Look.app()).save(p)) throw new AssertionError("the TEST project did not save");
            ActivityScenario.launch(new Intent(Look.app(), FaditorEditorActivity.class).putExtra(FaditorEditorActivity.EXTRA_PROJECT_ID, p.getId())).close();
            h.open(p);
            Look.sleep(5000);
            Bitmap opened = h.glance();
            h.save(opened, "left-and-opened");
            Bitmap touched = e.see(400, "left-and-opened-touched");
            h.look.step("left-and-opened", () -> { is(h, "card", opened, null); h.same("left and opened again", opened, touched); });
            for (String as : CASES) {
                // A small film's first picture takes this emulator some 5 s, in the app without this row's mend too: it lasts longer.
                boolean slow = as.startsWith("film");
                h.open(slow ? project(as, 13_000, 1000, 12_000) : project(as, 5000, 1000, 4000));
                h.letGo();
                h.playhead(0);
                Look.sleep(2000);
                View play = h.a.findViewById(R.id.btn_play_pause);
                List<Bitmap> played = during(slow ? 20_000 : 16_000, () -> Look.main(play::performClick));
                Rect c = h.canvas();
                h.look.step(as + "-played-across", () -> once(h, as + " played", played, b -> pictureIn(b, c), true));
                h.look.step(as + "-title-stays", () -> once(h, as + " title played", played, b -> titleIn(b, c), false));
            }
            h.end();
        }
    }

    private static final String REFUSED = "s--m1c0:color_grade";

    /** The preview's drawing programs are refused, as on a device that cannot build them: the picture stays as the editor paints it itself. */
    @Test public void aPreviewThatCannotDrawLeavesIt() throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-small-never-drawn")) {
            h.open(StateWalkMaskHand.film("small never drawn", 1000));
            FaditorEditorActivity before = h.a;
            java.util.concurrent.atomic.AtomicBoolean end = new java.util.concurrent.atomic.AtomicBoolean(), drew = new java.util.concurrent.atomic.AtomicBoolean();
            // Noted as FxPreviewTextureView.pipProgramFor notes a refused program, from Studio's first moment on: the composite forgets it as it starts.
            Thread refuses = new Thread(() -> {
                java.util.Map<String, Integer> programs = null;
                while (!end.get()) {
                    if (programs == null) {
                        android.app.Activity now = Look.resumed();
                        View v = now == null || now == before ? null : now.findViewById(R.id.fx_preview_view);
                        if (v == null) { Look.sleep(5); continue; }
                        programs = programs(v);
                    }
                    Integer is = programs.get(REFUSED);
                    if (is == null) programs.put(REFUSED, 0); else if (is != 0) drew.set(true);
                    Look.sleep(1);
                }
            });
            refuses.start();
            try {
                h.open(project("card", 1000, 0, 1000));
                Look.sleep(4000);
                boolean atOnce = Look.get(Look.get(h.a, "overlayVideoLayer"), "fxSurface") != null;
                if (!atOnce) {
                    h.playhead(250);
                    Look.sleep(1500);
                }
                boolean taken = Look.get(Look.get(h.a, "overlayVideoLayer"), "fxSurface") != null;
                h.look.info("never drawn: the composite took the picture " + (atOnce ? "as the project opened" : "after the playhead was moved"));
                h.look.info("never drawn: the composite has the picture: " + taken + ", it was quicker than the refusal: " + drew.get() + ", programs " + programs((View) composite(h)));
                if (!taken || drew.get()) throw new AssertionError("NOT TRIED: the composite did not take the picture, or drew it before it was refused");
                for (int i = 0; i < 2; i++) {
                    if (i == 1) h.playhead(500);
                    Look.sleep(1500);
                    Bitmap b = h.glance();
                    h.save(b, "never-drawn-" + i);
                    int at = b.getPixel((int) (W * 0.42), (int) (H * 0.6));
                    h.look.step("never-drawn-" + i, () -> { if (far(at, StateWalkMaskHand.BLUE) < 40) throw new AssertionError("the picture is gone"); });
                }
            } finally {
                end.set(true);
                refuses.join(5000);
            }
            h.end();
        }
    }

    @SuppressWarnings("unchecked")
    private static java.util.Map<String, Integer> programs(View composite) { return (java.util.Map<String, Integer>) Look.get(composite, "pipPrograms"); }
}
