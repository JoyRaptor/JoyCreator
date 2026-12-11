package com.fadcam.ui.faditor.puppet;

import android.app.Activity;
import android.app.Application;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.FLog;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.project.ProjectStorage;
import com.fadcam.ui.faditor.timeline.EditorTimelineView;
import com.fadcam.ui.faditor.transform.mesh.MeshPoseTrack;
import com.fadcam.ui.faditor.transform.mesh.MeshWarpSpec;

import java.io.File;
import java.io.FileOutputStream;
import java.lang.ref.WeakReference;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * DEBUG BUILDS ONLY. The scripted-finger queue entry for ANI-1 (tools/phone-queue/entries/ani-a-scripted-finger.ps1):
 * a TEST puppet project of its own, and readouts of where things are on the screen, because uiautomator cannot read
 * Studio (Joybot always animates). The gestures themselves are adb input (DOWN/MOVE/UP), never this receiver; it only
 * sets up, reports, and flips the one switch a finger would reach through the drawer (record on touch). One exception,
 * {@code stream}: a take made through the app's own touch path at a steady pace, because adb's input runs one command
 * per point (about half a second each on the Note 9), which spreads a take's keys too far apart to form a tape bar.
 *
 * <pre>
 * adb shell am broadcast -n com.fadcam.beta/com.fadcam.ui.faditor.puppet.PuppetFingerProbe -e do seed
 *     a new project "TEST scripted finger puppet (agent)": one figure picture (20 s) with a rig of three pins
 *     (Hip pinned, Chest, Hand) and two bones Hip-Chest-Hand. Open it with
 *     am start -n com.fadcam.beta/com.fadcam.ui.RoomDoorActivity -e room studio -e project_id <id>
 * ... -e do state     where the picture, the badge, every pin and bone, the helper strip, the play button and the
 *                     puppet tape's marks are on screen; the pose track's key count and span
 * ... -e do record -e on true|false      the rig's "record when I touch a pin"
 * ... -e do seek -e ms N                 put the playhead at N ms, as a bookmark tap does
 * ... -e do sample -e pin K -e n N -e every MS   N readings of pin K's place on screen and the playhead
 * ... -e do hit -e pts X,Y_X,Y_...       which view a finger landing at each screen point would reach first
 *                     (topmost visible view there that can take a touch); overlay=true only when that is the pin
 *                     surface AND the point is below the drawer (the surface refuses a DOWN above drawerBottom)
 * ... -e do fold      fold an open drawer to its header (as a tap on its open tab does), for when no tab is reachable
 * ... -e do seed -e rot DEG   the same project with the picture turned DEG degrees (clockwise), for the rotated-picture check
 * ... -e do mark -e pts UX,UY_UX,UY_...   for each point in the picture's unit space (0..1): where the pin surface's own
 *                     map puts it (PuppetOverlayView.px/py, the map pins are drawn and touched through) and where the
 *                     picture view's real on-screen transform puts it (every View matrix up to the window), and the gap
 * ... -e do stream -e pts X,Y_X,Y_... -e every MS   one touch through Studio's window: DOWN at the first screen point,
 *                     MOVE at each next one every MS ms, UP at the last (to build a take with a tape bar)
 * ... -e do bar        every visualiser's bar on the timeline, in screen px: "PF bar waveform id=... rect=L,T,R,B" (so a
 *                     script can long-press it with 'stream', the app's own touch path; adb gestures there were not
 *                     reliable on the cloud emulator, 12-11). Send any broadcast BEFORE Studio opens, so 'front' is set.
 * ... -e do find -e text WORDS   ANY front activity (not only Studio): every shown view whose label (content
 *                     description, or a TextView's text) holds WORDS, case ignored, in screen px: "PF find rect=L,T,R,B
 *                     label=...", then "PF find done n=N". For screens uiautomator cannot read because they never go idle
 *                     (the lobby: Joybot always animates). Wake the probe before the activity opens, as above.
 * ... -e do relink -e index N -e uri URI   Studio in front: hand URI to the editor as if the system picker had just
 *                     returned it for the missing clip N (FaditorEditorActivity.handleRelinkPick), so the app's own
 *                     Replace question, the relink and the same-folder search run as for a person. Agents never tap the
 *                     system's "Open with" chooser (it can change the phone's default apps), so a script cannot reach
 *                     the picker itself on a phone with a second file manager (Note 9). "PF relink handed index=N".
 * </pre>
 * Results: {@code adb logcat -s PuppetFinger}, every line starts "PF ".
 */
public final class PuppetFingerProbe extends BroadcastReceiver {

    private static final String TAG = "PuppetFinger";
    static final String NAME = "TEST scripted finger puppet (agent)";

    private static volatile WeakReference<Activity> front = new WeakReference<>(null);
    private static boolean watching;

    @Override
    public void onReceive(Context context, Intent intent) {
        final Context app = context.getApplicationContext();
        watch(app);
        final String what = intent.getStringExtra("do");
        final PendingResult done = goAsync();
        new Thread(() -> {
            try {
                if ("seed".equals(what)) seed(app, intent.getStringExtra("rot"));
                else if ("mark".equals(what)) {
                    final String pts = intent.getStringExtra("pts");
                    onMain(() -> mark(pts));
                }
                else if ("state".equals(what)) onMain(PuppetFingerProbe::state);
                else if ("record".equals(what)) {
                    final boolean on = Boolean.parseBoolean(intent.getStringExtra("on"));
                    onMain(() -> record(on));
                } else if ("bar".equals(what)) {
                    onMain(PuppetFingerProbe::bars);
                } else if ("seek".equals(what)) {
                    final long ms = parse(intent.getStringExtra("ms"), 0L);
                    onMain(() -> seek(ms));
                } else if ("sample".equals(what)) {
                    sample((int) parse(intent.getStringExtra("pin"), 0L), (int) parse(intent.getStringExtra("n"), 10L),
                            parse(intent.getStringExtra("every"), 150L));
                } else if ("hit".equals(what)) {
                    final String pts = intent.getStringExtra("pts");
                    onMain(() -> hit(pts));
                } else if ("fold".equals(what)) onMain(PuppetFingerProbe::fold);
                else if ("find".equals(what)) {
                    final String text = intent.getStringExtra("text");
                    onMain(() -> findLabel(text));
                }
                else if ("relink".equals(what)) {
                    final int index = (int) parse(intent.getStringExtra("index"), -1L);
                    final String uri = intent.getStringExtra("uri");
                    onMain(() -> relink(index, uri));
                }
                else if ("stream".equals(what)) stream(intent.getStringExtra("pts"), parse(intent.getStringExtra("every"), 60L));
                else FLog.w(TAG, "PF unknown do=" + what);
            } catch (Throwable t) {
                FLog.e(TAG, "PF failed: " + what, t);
            } finally {
                done.finish();
            }
        }, "puppet-finger-probe").start();
    }

    private static long parse(@Nullable String s, long fallback) {
        try { return s == null ? fallback : Long.parseLong(s.trim()); } catch (NumberFormatException e) { return fallback; }
    }

    private static synchronized void watch(Context app) {
        if (watching || !(app instanceof Application)) return;
        watching = true;
        ((Application) app).registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
            @Override public void onActivityResumed(@NonNull Activity a) { front = new WeakReference<>(a); }
            @Override public void onActivityCreated(@NonNull Activity a, @Nullable Bundle b) { }
            @Override public void onActivityStarted(@NonNull Activity a) { }
            @Override public void onActivityPaused(@NonNull Activity a) { }
            @Override public void onActivityStopped(@NonNull Activity a) { }
            @Override public void onActivitySaveInstanceState(@NonNull Activity a, @NonNull Bundle b) { }
            @Override public void onActivityDestroyed(@NonNull Activity a) { }
        });
    }

    private static void onMain(Runnable r) throws InterruptedException {
        CountDownLatch latch = new CountDownLatch(1);
        new Handler(Looper.getMainLooper()).post(() -> { try { r.run(); } finally { latch.countDown(); } });
        if (!latch.await(30, TimeUnit.SECONDS)) FLog.w(TAG, "PF main thread did not answer in 30 s");
    }

    // ------------------------------------------------------------------ seed

    private static void seed(Context app, @Nullable String rot) throws Exception {
        ProjectStorage storage = new ProjectStorage(app);
        FaditorProject p = new FaditorProject(storage.uniqueName(NAME));
        File assets = new File(storage.projectDir(p.getId()), "assets");
        if (!assets.exists() && !assets.mkdirs()) FLog.w(TAG, "PF could not make " + assets);
        File png = new File(assets, "finger-figure.png");
        Bitmap b = figure();
        try (FileOutputStream out = new FileOutputStream(png)) {
            b.compress(Bitmap.CompressFormat.PNG, 100, out);
        }
        b.recycle();

        TextOverlayItem pic = TextOverlayItem.createImage(Uri.fromFile(png).toString(), 0.5f, 0.5f, 0.7f);
        pic.setLayerId("text");
        // 20 s: the scripted live take (about 17 s of adb input) ends before the picture does, so
        // the tape test can slide and stretch its bar without running off the picture's end.
        pic.setTimeRange(0L, 20_000L);
        float turn = rot == null ? 0f : Float.parseFloat(rot.trim());
        if (turn != 0f) pic.setRotationDeg(turn);
        PuppetRig rig = new PuppetRig();
        int hip = rig.addPin(PuppetPin.Type.PIN, 0.50f, 0.66f);
        int chest = rig.addPin(PuppetPin.Type.FREE, 0.50f, 0.36f);
        int hand = rig.addPin(PuppetPin.Type.FREE, 0.84f, 0.40f);
        rig.renamePin(hip, "Hip");
        rig.renamePin(chest, "Chest");
        rig.renamePin(hand, "Hand");
        rig.addBone(hip, chest, dist(rig, hip, chest));
        rig.addBone(chest, hand, dist(rig, chest, hand));
        rig.recordOnTouch = true;
        pic.setPuppet(rig);
        p.getTimeline().addTextOverlay(pic);
        boolean ok = storage.save(p);
        FLog.i(TAG, "PF seeded ok=" + ok + " project=" + p.getId() + " item=" + pic.getId() + " name=" + p.getName()
                + " rot=" + pic.getRotationDeg());
        // NOT opened from here: Android 10+ blocks an activity start from a receiver whose app has nothing on screen
        // ("Background activity launch blocked", seen on the Tab S8, SDK 36). The entry opens Studio itself with
        // am start -n com.fadcam.beta/com.fadcam.ui.RoomDoorActivity -e room studio -e project_id <id>.
    }

    private static float dist(PuppetRig rig, int a, int z) {
        return (float) Math.hypot(rig.pin(z).restX - rig.pin(a).restX, rig.pin(z).restY - rig.pin(a).restY);
    }

    /** One connected figure (head, body, legs, an arm out to the right, a tail): a single opaque island. */
    private static Bitmap figure() {
        int w = 600, h = 800;
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStyle(Paint.Style.STROKE);
        p.setColor(Color.rgb(255, 140, 40));            // tail, orange
        p.setStrokeWidth(36f);
        c.drawLine(300f, 530f, 120f, 700f, p);
        p.setColor(Color.rgb(60, 200, 255));            // legs, cyan
        p.setStrokeWidth(60f);
        c.drawLine(270f, 520f, 230f, 770f, p);
        c.drawLine(330f, 520f, 370f, 770f, p);
        p.setColor(Color.rgb(255, 60, 160));            // arm, magenta, out to the Hand pin
        p.setStrokeWidth(56f);
        c.drawLine(300f, 290f, 504f, 320f, p);
        p.setStyle(Paint.Style.FILL);
        p.setColor(Color.rgb(120, 230, 90));            // body, green
        c.drawRoundRect(new RectF(220f, 200f, 380f, 560f), 50f, 50f, p);
        p.setColor(Color.rgb(250, 220, 70));            // head, yellow
        c.drawCircle(300f, 140f, 82f, p);
        return b;
    }

    // ------------------------------------------------------------------ readouts

    /** The system picker's answer for missing clip {@code index}, handed to the editor (see the class note). */
    private static void relink(int index, @Nullable String uri) {
        Activity a = editor();
        if (a == null || index < 0 || uri == null) {
            FLog.i(TAG, "PF relink: Studio is not in front, or no index/uri");
            return;
        }
        try {
            java.lang.reflect.Method m = a.getClass().getDeclaredMethod("handleRelinkPick", int.class, android.net.Uri.class);
            m.setAccessible(true);
            m.invoke(a, index, android.net.Uri.parse(uri));
            FLog.i(TAG, "PF relink handed index=" + index + " uri=" + uri);
        } catch (ReflectiveOperationException e) {
            FLog.e(TAG, "PF relink failed", e);
        }
    }

    @Nullable
    private static Activity editor() {
        Activity a = front.get();
        if (a == null || a.isFinishing() || a.getWindow() == null) return null;
        return a.getClass().getSimpleName().equals("FaditorEditorActivity") ? a : null;
    }

    @Nullable
    private static <T extends View> T find(@NonNull View v, @NonNull Class<T> type) {
        if (type.isInstance(v)) return type.cast(v);
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                T hit = find(g.getChildAt(i), type);
                if (hit != null) return hit;
            }
        }
        return null;
    }

    /** The view drawing the rigged test picture (the overlay layers tag each child with its item). */
    @Nullable
    private static View pictureView(@NonNull View v) {
        Object tag = v.getTag();
        if (tag instanceof TextOverlayItem && ((TextOverlayItem) tag).isImage()
                && ((TextOverlayItem) tag).getPuppet() != null) return v;
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                View hit = pictureView(g.getChildAt(i));
                if (hit != null) return hit;
            }
        }
        return null;
    }

    private static String rect(@Nullable View v) {
        if (v == null) return "none";
        int[] at = new int[2];
        v.getLocationOnScreen(at);
        return "[" + at[0] + "," + at[1] + "," + (at[0] + v.getWidth()) + "," + (at[1] + v.getHeight()) + "]";
    }

    private static final float[] SCRATCH = new float[2];

    /** Pin {@code i}'s place on the screen, posed, the way PuppetOverlayView draws it; null when it cannot say. */
    @Nullable
    private static float[] pinOnScreen(@NonNull Activity a, int i) {
        View decor = a.getWindow().getDecorView();
        PuppetOverlayView ov = find(decor, PuppetOverlayView.class);
        RectF r = new RectF();
        float ox, oy, rot = 0f;
        PuppetRig rig;
        float dx = 0f, dy = 0f;
        if (ov != null && ov.getVisibility() == View.VISIBLE && ov.host() != null && ov.host().readRect(r)) {
            PuppetOverlayView.Host h = ov.host();
            rig = h.rig();
            int[] at = new int[2];
            ov.getLocationOnScreen(at);
            ox = at[0]; oy = at[1];
            rot = h.itemRotationDeg();
            if (h.readOffset(i, SCRATCH)) { dx = SCRATCH[0]; dy = SCRATCH[1]; }
        } else {
            View pv = pictureView(decor);
            if (pv == null) return null;
            rig = ((TextOverlayItem) pv.getTag()).getPuppet();
            int[] at = new int[2];
            pv.getLocationOnScreen(at);
            ox = 0f; oy = 0f;
            r.set(at[0], at[1], at[0] + pv.getWidth(), at[1] + pv.getHeight());
        }
        if (rig == null || i < 0 || i >= rig.pinCount()) return null;
        PuppetPin p = rig.pin(i);
        float ux = p.restX + dx, uy = p.restY + dy;
        float x = r.left + ux * r.width(), y = r.top + uy * r.height();
        if (rot != 0f) {
            double rr = Math.toRadians(rot);
            float cx = r.centerX(), cy = r.centerY();
            float nx = cx + (float) ((x - cx) * Math.cos(rr) - (y - cy) * Math.sin(rr));
            float ny = cy + (float) ((x - cx) * Math.sin(rr) + (y - cy) * Math.cos(rr));
            x = nx; y = ny;
        }
        return new float[]{ox + x, oy + y, dx, dy};
    }

    /**
     * HYG5-a, rotated picture: each unit point through the pin surface's OWN map (its private px/py, so this is the
     * code that draws and hit-tests pins, not a copy of it) and through the picture view's real transform (every
     * View matrix from the picture up to the window, the way the picture itself is drawn). On a turned picture the
     * two agree only if the pin surface measures the picture and not its axis-aligned bounds (the 09-16 bug).
     */
    private static void mark(@Nullable String pts) {
        Activity a = editor();
        View decor = a == null ? null : a.getWindow().getDecorView();
        PuppetOverlayView ov = decor == null ? null : find(decor, PuppetOverlayView.class);
        View pv = decor == null ? null : pictureView(decor);
        if (ov == null || pv == null || ov.getVisibility() != View.VISIBLE) {
            FLog.i(TAG, "PF mark: pins are not up (overlay=" + (ov != null) + " picture=" + (pv != null) + ")");
            FLog.i(TAG, "PF mark done");
            return;
        }
        ov.invalidate();
        float rot = ov.host() == null ? 0f : ov.host().itemRotationDeg();
        FLog.i(TAG, "PF mark rot=" + rot + " viewRot=" + pv.getRotation() + " picture=" + pv.getWidth() + "x" + pv.getHeight());
        try {
            java.lang.reflect.Method px = PuppetOverlayView.class.getDeclaredMethod("px", float.class, float.class);
            java.lang.reflect.Method py = PuppetOverlayView.class.getDeclaredMethod("py", float.class, float.class);
            px.setAccessible(true);
            py.setAccessible(true);
            int[] oat = new int[2];
            ov.getLocationOnScreen(oat);
            int[] dScreen = new int[2], dWin = new int[2];
            decor.getLocationOnScreen(dScreen);
            decor.getLocationInWindow(dWin);
            for (String one : (pts == null ? "" : pts).split("_")) {
                String[] xy = one.split(",");
                if (xy.length != 2) continue;
                float ux = Float.parseFloat(xy[0]), uy = Float.parseFloat(xy[1]);
                float ox = oat[0] + (Float) px.invoke(ov, ux, uy);
                float oy = oat[1] + (Float) py.invoke(ov, ux, uy);
                float[] t = {ux * pv.getWidth(), uy * pv.getHeight()};
                View v = pv;
                while (true) {
                    v.getMatrix().mapPoints(t);
                    t[0] += v.getLeft();
                    t[1] += v.getTop();
                    if (!(v.getParent() instanceof View)) break;
                    v = (View) v.getParent();
                    t[0] -= v.getScrollX();
                    t[1] -= v.getScrollY();
                }
                float vx = t[0] + dScreen[0] - dWin[0], vy = t[1] + dScreen[1] - dWin[1];
                FLog.i(TAG, String.format(java.util.Locale.US, "PF mark %.3f,%.3f overlay=%.0f,%.0f view=%.0f,%.0f gap=%.1f",
                        ux, uy, ox, oy, vx, vy, Math.hypot(ox - vx, oy - vy)));
            }
        } catch (ReflectiveOperationException e) {
            FLog.e(TAG, "PF mark: could not read the pin surface's map", e);
        }
        FLog.i(TAG, "PF mark done");
    }

    private static long playhead(@NonNull Activity a) {
        EditorTimelineView tl = find(a.getWindow().getDecorView(), EditorTimelineView.class);
        return tl == null ? -1L : tl.getPlayheadPositionMs();
    }

    private static void state() {
        Activity a = editor();
        if (a == null) {
            Activity f = front.get();
            FLog.i(TAG, "PF state: Studio is not in front (front=" + (f == null ? "nothing" : f.getClass().getSimpleName()) + ")");
            FLog.i(TAG, "PF state done");
            return;
        }
        View decor = a.getWindow().getDecorView();
        View pv = pictureView(decor);
        TextOverlayItem item = pv == null ? null : (TextOverlayItem) pv.getTag();
        PuppetOverlayView ov = find(decor, PuppetOverlayView.class);
        PuppetBadgeView badge = find(decor, PuppetBadgeView.class);
        PuppetHelperView helper = find(decor, PuppetHelperView.class);
        PuppetOverlayView.Host h = ov == null ? null : ov.host();
        boolean up = ov != null && ov.getVisibility() == View.VISIBLE;
        PuppetRig rig = item == null ? null : item.getPuppet();
        FLog.i(TAG, "PF front=" + a.getClass().getSimpleName() + " window=" + decor.getWidth() + "x" + decor.getHeight()
                + " pinsUp=" + up + " playing=" + (h != null && h.isPlaying()) + " playhead=" + playhead(a)
                + " record=" + (rig != null && rig.recordOnTouch) + " locked=" + (rig != null && rig.locked)
                + " selPin=" + (h == null ? -9 : h.selectedPin()) + " selBone=" + (h == null ? -9 : h.selectedBone())
                + " tool=" + (h == null ? "none" : h.tool().name())
                + " pins=" + (rig == null ? 0 : rig.pinCount()) + " bones=" + (rig == null ? 0 : rig.boneCount()));
        FLog.i(TAG, "PF picture " + rect(pv) + " item=" + (item == null ? "none" : item.getId()));
        FLog.i(TAG, "PF badge " + rect(badge) + " shown=" + (badge != null && badge.isShown()));
        if (up) {
            // the pin surface's own badge (top right of the surface): taps there put the pins away
            int[] at = new int[2];
            ov.getLocationOnScreen(at);
            float d = a.getResources().getDisplayMetrics().density;
            FLog.i(TAG, "PF overlaybadge [" + Math.round(at[0] + ov.getWidth() - 47f * d) + "," + Math.round(at[1] + 9f * d)
                    + "," + Math.round(at[0] + ov.getWidth() - 9f * d) + "," + Math.round(at[1] + 47f * d) + "]"
                    + " drawerBottom=" + Math.round(drawerEdgeOverPicture(a, pv)));
        }
        drawerLine(decor);
        FLog.i(TAG, "PF helper " + (helper != null && helper.isShown() ? rect(helper) : "none"));
        FLog.i(TAG, "PF play " + rect(a.findViewById(com.fadcam.R.id.btn_play_pause)));
        float density = a.getResources().getDisplayMetrics().density;
        FLog.i(TAG, "PF density " + density);
        if (rig != null) {
            float[][] at = new float[rig.pinCount()][];
            for (int i = 0; i < rig.pinCount(); i++) {
                at[i] = pinOnScreen(a, i);
                PuppetPin p = rig.pin(i);
                FLog.i(TAG, "PF pin " + i + " name=" + p.name + " type=" + p.type.name()
                        + (at[i] == null ? " x=? y=?" : String.format(java.util.Locale.US, " x=%.0f y=%.0f off=%.4f,%.4f",
                        at[i][0], at[i][1], at[i][2], at[i][3])));
            }
            for (int i = 0; i < rig.boneCount(); i++) {
                PuppetRig.Bone bn = rig.bone(i);
                float[] ra = bn.rootPin < at.length ? at[bn.rootPin] : null;
                float[] ta = bn.tipPin < at.length ? at[bn.tipPin] : null;
                FLog.i(TAG, "PF bone " + i + " root=" + bn.rootPin + " tip=" + bn.tipPin
                        + (ra == null || ta == null ? " mid=?" : String.format(java.util.Locale.US, " mid=%.0f,%.0f",
                        (ra[0] + ta[0]) / 2f, (ra[1] + ta[1]) / 2f)));
            }
        }
        MeshWarpSpec spec = item == null ? null : item.getMesh();
        MeshPoseTrack track = spec == null ? null : spec.track();
        long[] times = track == null ? null : track.times();
        StringBuilder pk = new StringBuilder();
        if (track != null && rig != null) {
            for (int i = 0; i < rig.pinCount() && i * 2 + 1 < track.arity(); i++) {
                long[] ct = track.componentTimes(new int[]{i * 2, i * 2 + 1}, 1e-4f);
                pk.append(" pin").append(i).append("keys=").append(ct == null ? 0 : ct.length);
                StringBuilder list = new StringBuilder();
                for (int k = 0; ct != null && k < ct.length && k < 80; k++) list.append(k == 0 ? "" : ",").append(ct[k]);
                FLog.i(TAG, "PF pinkeys " + i + ": " + list);
            }
        }
        FLog.i(TAG, "PF mesh=" + (spec != null) + " track keys=" + (times == null ? 0 : times.length)
                + " first=" + (times == null || times.length == 0 ? -1 : times[0])
                + " last=" + (times == null || times.length == 0 ? -1 : times[times.length - 1]) + pk);
        tape(a, decor, item, times, density);
        FLog.i(TAG, "PF state done");
    }

    /** The puppet tape's marks on screen: what LayerRowRenderer.hitTestPuppetMark would grab, and where. */
    private static void tape(@NonNull Activity a, @NonNull View decor, @Nullable TextOverlayItem item,
                             @Nullable long[] times, float density) {
        EditorTimelineView tl = find(decor, EditorTimelineView.class);
        if (tl == null || item == null) { FLog.i(TAG, "PF tape none (no timeline or item)"); return; }
        RectF body = tl.layerItemRectInView(item.getId());
        if (body == null) { FLog.i(TAG, "PF tape row not on screen"); return; }
        int[] at = new int[2];
        tl.getLocationOnScreen(at);
        float rowTop = body.top - 3f * density, rowBottom = body.bottom + 3f * density;
        float centerY = (rowTop + rowBottom) / 2f;
        float markY = Math.max(rowTop + 5f * density, centerY - 5f * density);
        FLog.i(TAG, String.format(java.util.Locale.US, "PF tape row [%.0f,%.0f,%.0f,%.0f] markY=%.0f lowY=%.0f",
                at[0] + body.left, at[1] + body.top, at[0] + body.right, at[1] + body.bottom,
                at[1] + markY, at[1] + centerY + (rowBottom - centerY) * 0.5f));
        if (times == null || times.length == 0) return;
        PuppetTapeMarks.Mark[] marks = PuppetTapeMarks.group(times);
        long base = item.getStartMs();   // a picture's keys are item-local (LayerRowRenderer.keyTimeToTimelineMs)
        float onePx = tl.getViewXForTimelineMs(base + 1000L) - tl.getViewXForTimelineMs(base);
        FLog.i(TAG, String.format(java.util.Locale.US, "PF tape pxPerSecond=%.2f", onePx));
        for (int i = 0; i < marks.length; i++) {
            PuppetTapeMarks.Mark m = marks[i];
            float x0 = tl.getViewXForTimelineMs(base + m.fromMs) + at[0];
            float x1 = tl.getViewXForTimelineMs(base + m.toMs) + at[0];
            // A BODY grab must land clear of the caps (11 dp) and be a spot the renderer gives the body rather than
            // a kept key (PuppetTapeMarks.insideKeyAt, the renderer's own rule): the one nearest the bar's middle,
            // and how far it is from the nearest kept key.
            float bodyX = -1f, clear = -1f;
            if (m.bar) {
                long[] inside = PuppetTapeMarks.insideOf(times, m);
                float[] xs = new float[inside.length + 2];
                xs[0] = x0;
                xs[xs.length - 1] = x1;
                for (int k = 0; k < inside.length; k++) xs[k + 1] = tl.getViewXForTimelineMs(base + inside[k]) + at[0];
                // ...and on the timeline as it is scrolled now: a long take's middle may be off screen.
                float lo = Math.max(x0 + 11f * density + 2f, at[0] + 12f * density);
                float hi = Math.min(x1 - 11f * density - 2f, at[0] + tl.getWidth() - 12f * density);
                float mid = (Math.max(x0, at[0]) + Math.min(x1, at[0] + tl.getWidth())) / 2f;
                for (float x = lo; x <= hi; x += 1f) {
                    if (PuppetTapeMarks.insideKeyAt(xs, x, 9f * density) >= 0) continue;
                    if (bodyX < 0f || Math.abs(x - mid) < Math.abs(bodyX - mid)) bodyX = x;
                }
                if (bodyX >= 0f) {
                    clear = 9999f;
                    for (int k = 1; k < xs.length - 1; k++) clear = Math.min(clear, Math.abs(xs[k] - bodyX));
                }
            }
            FLog.i(TAG, String.format(java.util.Locale.US,
                    "PF mark %d bar=%b from=%d to=%d count=%d x0=%.0f x1=%.0f y=%.0f bodyX=%.0f bodyClear=%.0f",
                    i, m.bar, m.fromMs, m.toMs, m.count, x0, x1, at[1] + markY, bodyX, clear));
        }
    }

    // ------------------------------------------------------------------ the drawer and hit tests

    @Nullable
    private static com.fadcam.ui.faditor.tools.ObjectDrawer shownDrawer(@NonNull View v) {
        if (v.getVisibility() != View.VISIBLE) return null;
        if (v instanceof com.fadcam.ui.faditor.tools.ObjectDrawer
                && ((com.fadcam.ui.faditor.tools.ObjectDrawer) v).isShowing()) return (com.fadcam.ui.faditor.tools.ObjectDrawer) v;
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                com.fadcam.ui.faditor.tools.ObjectDrawer d = shownDrawer(g.getChildAt(i));
                if (d != null) return d;
            }
        }
        return null;
    }

    @Nullable
    private static Object field(@NonNull Object o, @NonNull String name) {
        try {
            java.lang.reflect.Field f = o.getClass().getDeclaredField(name);
            f.setAccessible(true);
            return f.get(o);
        } catch (ReflectiveOperationException | RuntimeException e) {
            return null;
        }
    }

    /**
     * "PF drawer [rect] shown= collapsed= tab=[rect]|none tabHit=": the object drawer over the picture, whether it is
     * folded to its header, and its open tab's pill (a tap there folds it) with whether a finger at the pill's middle
     * would reach the pill itself (the tab row scrolls, so the open pill can sit off screen or under a toggle).
     */
    private static void drawerLine(@NonNull View decor) {
        com.fadcam.ui.faditor.tools.ObjectDrawer d = shownDrawer(decor);
        if (d == null) { FLog.i(TAG, "PF drawer none shown=false collapsed=false tab=none tabHit=false"); return; }
        Object collapsed = field(d, "collapsed");
        Object active = field(d, "activeTab");
        Object views = field(d, "tabViews");
        View tab = null;
        if (active instanceof Integer && views instanceof java.util.List) {
            java.util.List<?> l = (java.util.List<?>) views;
            int i = (Integer) active;
            if (i >= 0 && i < l.size() && l.get(i) instanceof View) tab = (View) l.get(i);
        }
        boolean tabHit = false;
        if (tab != null && tab.isShown()) {
            int[] at = new int[2];
            tab.getLocationOnScreen(at);
            View top = topAt(decor, at[0] + tab.getWidth() / 2f, at[1] + tab.getHeight() / 2f);
            tabHit = top == tab;
        }
        FLog.i(TAG, "PF drawer " + rect(d) + " shown=true collapsed=" + collapsed + " tab=" + (tab != null && tab.isShown() ? rect(tab) : "none")
                + " tabHit=" + tabHit);
    }

    /**
     * The open drawer's bottom edge on screen where it lies over the picture's columns, or 0 when it does not (a wide
     * window's drawer stands beside the picture). The entry keeps its arcs below this; the per-point hit test is the gate.
     */
    private static float drawerEdgeOverPicture(@NonNull Activity a, @Nullable View pv) {
        com.fadcam.ui.faditor.tools.ObjectDrawer d = shownDrawer(a.getWindow().getDecorView());
        if (d == null || pv == null) return 0f;
        int[] dl = new int[2], pl = new int[2];
        d.getLocationOnScreen(dl);
        pv.getLocationOnScreen(pl);
        boolean over = dl[0] < pl[0] + pv.getWidth() && pl[0] < dl[0] + d.getWidth();
        return over ? dl[1] + d.getHeight() : 0f;
    }

    private static void fold() {
        Activity a = editor();
        com.fadcam.ui.faditor.tools.ObjectDrawer d = a == null ? null : shownDrawer(a.getWindow().getDecorView());
        if (d != null) d.foldIfOpen();
        FLog.i(TAG, "PF fold drawer=" + (d != null) + " collapsed=" + (d == null ? "?" : field(d, "collapsed")));
    }

    /**
     * Which view a finger at screen (x, y) reaches first: the topmost VISIBLE view containing the point that could take
     * a touch, walking children in touch-dispatch order (highest Z first, then the last drawn). It is a static reading,
     * so nothing is touched; a view that would let the touch fall through (a plain layout with no listener) is skipped.
     */
    @Nullable
    private static View topAt(@NonNull View v, float x, float y) {
        if (v.getVisibility() != View.VISIBLE || v.getAlpha() <= 0f) return null;
        int[] at = new int[2];
        v.getLocationOnScreen(at);
        if (x < at[0] || y < at[1] || x >= at[0] + v.getWidth() || y >= at[1] + v.getHeight()) return null;
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            java.util.List<View> kids = new java.util.ArrayList<>();
            for (int i = 0; i < g.getChildCount(); i++) kids.add(g.getChildAt(i));
            java.util.Collections.sort(kids, (p, q) -> Float.compare(p.getZ(), q.getZ()));   // stable: ties keep order
            for (int i = kids.size() - 1; i >= 0; i--) {
                View hit = topAt(kids.get(i), x, y);
                if (hit != null) return hit;
            }
        }
        return mayTakeTouch(v) ? v : null;
    }

    private static final java.util.Set<String> PASSIVE = new java.util.HashSet<>(java.util.Arrays.asList(
            "android.view.View", "android.view.ViewGroup", "android.widget.FrameLayout", "android.widget.LinearLayout",
            "android.widget.RelativeLayout", "android.widget.TextView", "android.widget.ImageView", "android.widget.Space",
            "android.view.ViewStub", "androidx.appcompat.widget.AppCompatTextView", "androidx.appcompat.widget.AppCompatImageView",
            "androidx.constraintlayout.widget.ConstraintLayout", "androidx.cardview.widget.CardView",
            "com.google.android.material.card.MaterialCardView", "androidx.coordinatorlayout.widget.CoordinatorLayout",
            "com.android.internal.policy.DecorView", "androidx.appcompat.widget.ContentFrameLayout",
            "androidx.appcompat.widget.FitWindowsLinearLayout", "androidx.appcompat.widget.ActionBarOverlayLayout"));

    /** Clickable, a touch listener, or a class of its own (or a framework widget) that handles touches itself. */
    private static boolean mayTakeTouch(@NonNull View v) {
        if (v.isClickable() || v.isLongClickable() || v.hasOnClickListeners()) return true;
        Object info = field2(v, View.class, "mListenerInfo");
        if (info != null && field2(info, info.getClass(), "mOnTouchListener") != null) return true;
        for (Class<?> c = v.getClass(); c != null; c = c.getSuperclass()) {
            String n = c.getName();
            boolean framework = n.startsWith("android.") || n.startsWith("androidx.") || n.startsWith("com.google.android.")
                    || n.startsWith("com.android.");
            if (framework) return !PASSIVE.contains(n);
            for (String m : new String[]{"onTouchEvent", "dispatchTouchEvent"}) {
                try {
                    c.getDeclaredMethod(m, android.view.MotionEvent.class);
                    return true;
                } catch (NoSuchMethodException ignored) { }
            }
        }
        return false;
    }

    @Nullable
    private static Object field2(@NonNull Object o, @NonNull Class<?> owner, @NonNull String name) {
        try {
            java.lang.reflect.Field f = owner.getDeclaredField(name);
            f.setAccessible(true);
            return f.get(o);
        } catch (ReflectiveOperationException | RuntimeException e) {
            return null;   // hidden-API refusal on newer Android: fall back to the class test
        }
    }

    /** A view's class for a log line, never empty (an anonymous class has no simple name), never with spaces. */
    private static String name(@NonNull View v) {
        String n = v.getClass().getSimpleName();
        if (n.isEmpty()) n = v.getClass().getName();
        CharSequence d = v.getContentDescription();
        if (d == null || d.length() == 0) return n;
        String s = d.toString().replaceAll("[^A-Za-z0-9]+", "-");
        return n + "(" + (s.length() > 40 ? s.substring(0, 40) : s) + ")";
    }

    /** "PF hit i x= y= top=<class> overlay=<b>" for each point of "X,Y_X,Y_...", then "PF hit done". */
    private static void hit(@Nullable String pts) {
        Activity a = editor();
        if (a == null || pts == null) { FLog.i(TAG, "PF hit: Studio is not in front or no points"); FLog.i(TAG, "PF hit done"); return; }
        View decor = a.getWindow().getDecorView();
        PuppetOverlayView ov = find(decor, PuppetOverlayView.class);
        int[] at = new int[2];
        if (ov != null) ov.getLocationOnScreen(at);
        String[] list = pts.split("_");
        for (int i = 0; i < list.length; i++) {
            String[] xy = list[i].split(",");
            if (xy.length != 2) continue;
            float x, y;
            try { x = Float.parseFloat(xy[0]); y = Float.parseFloat(xy[1]); } catch (NumberFormatException e) { continue; }
            View top = topAt(decor, x, y);
            boolean onOverlay = top != null && top == ov && ov.host() != null
                    && !ov.host().drawerCovers(x - at[0], y - at[1]);
            FLog.i(TAG, String.format(java.util.Locale.US, "PF hit %d x=%.0f y=%.0f top=%s overlay=%b", i, x, y,
                    top == null ? "nothing" : name(top), onOverlay));
        }
        FLog.i(TAG, "PF hit done");
    }

    private static void record(boolean on) {
        Activity a = editor();
        View pv = a == null ? null : pictureView(a.getWindow().getDecorView());
        if (pv == null) { FLog.i(TAG, "PF record: no rigged picture in front"); return; }
        TextOverlayItem item = (TextOverlayItem) pv.getTag();
        item.getPuppet().recordOnTouch = on;
        FLog.i(TAG, "PF record=" + on);
    }

    /** One touch through Studio's own window, point by point at a steady pace (see the class note on {@code stream}). */
    private static void stream(@Nullable String pts, long every) throws InterruptedException {
        if (pts == null || pts.isEmpty()) { FLog.i(TAG, "PF stream: no points"); return; }
        String[] parts = pts.split("_");
        final float[][] at = new float[parts.length][];
        for (int i = 0; i < parts.length; i++) {
            String[] xy = parts[i].split(",");
            at[i] = new float[]{Float.parseFloat(xy[0]), Float.parseFloat(xy[1])};
        }
        if (at.length < 2) { FLog.i(TAG, "PF stream: needs two points or more"); return; }
        final long down = android.os.SystemClock.uptimeMillis();
        final long t0 = down;
        final int[] sent = {0};
        for (int i = 0; i < at.length; i++) {
            final int k = i;
            final int action = k == 0 ? android.view.MotionEvent.ACTION_DOWN
                    : (k == at.length - 1 ? android.view.MotionEvent.ACTION_UP : android.view.MotionEvent.ACTION_MOVE);
            onMain(() -> {
                Activity a = editor();
                if (a == null) return;
                int[] win = new int[2];
                a.getWindow().getDecorView().getLocationOnScreen(win);
                android.view.MotionEvent ev = android.view.MotionEvent.obtain(down, android.os.SystemClock.uptimeMillis(),
                        action, at[k][0] - win[0], at[k][1] - win[1], 0);
                ev.setSource(android.view.InputDevice.SOURCE_TOUCHSCREEN);
                a.dispatchTouchEvent(ev);
                ev.recycle();
                sent[0]++;
            });
            if (k < at.length - 1) Thread.sleep(Math.max(10L, every));
        }
        FLog.i(TAG, "PF stream sent=" + sent[0] + " of " + at.length + " ms=" + (android.os.SystemClock.uptimeMillis() - t0));
    }

    /** Every shown view in the front activity whose label holds {@code text}: its rectangle on screen. */
    private static void findLabel(@Nullable String text) {
        Activity a = front.get();
        if (a == null || text == null || text.trim().isEmpty()) {
            FLog.i(TAG, "PF find: " + (a == null ? "nothing in front (wake the probe first)" : "no text"));
            FLog.i(TAG, "PF find done n=0");
            return;
        }
        final String want = text.trim().toLowerCase(java.util.Locale.ROOT);
        final int[] n = {0};
        java.util.ArrayDeque<View> todo = new java.util.ArrayDeque<>();
        todo.add(a.getWindow().getDecorView());
        while (!todo.isEmpty() && n[0] < 20) {
            View v = todo.poll();
            if (!v.isShown() || v.getWidth() == 0 || v.getHeight() == 0) continue;
            CharSequence label = v.getContentDescription();
            if ((label == null || label.length() == 0) && v instanceof android.widget.TextView) label = ((android.widget.TextView) v).getText();
            if (label != null && label.toString().toLowerCase(java.util.Locale.ROOT).contains(want)) {
                int[] at = new int[2];
                v.getLocationOnScreen(at);
                FLog.i(TAG, String.format(java.util.Locale.US, "PF find rect=%d,%d,%d,%d label=%s", at[0], at[1],
                        at[0] + v.getWidth(), at[1] + v.getHeight(), label.toString().replace('\n', ' ')));
                n[0]++;
            }
            if (v instanceof android.view.ViewGroup) {
                android.view.ViewGroup g = (android.view.ViewGroup) v;
                for (int i = 0; i < g.getChildCount(); i++) todo.add(g.getChildAt(i));
            }
        }
        FLog.i(TAG, "PF find done n=" + n[0] + " front=" + a.getClass().getSimpleName());
    }

    private static void bars() {
        Activity a = editor();
        if (a == null) { FLog.i(TAG, "PF bar: Studio is not in front"); FLog.i(TAG, "PF bar done"); return; }
        try {
            java.lang.reflect.Field f = a.getClass().getDeclaredField("project");
            f.setAccessible(true);
            com.fadcam.ui.faditor.model.FaditorProject p = (com.fadcam.ui.faditor.model.FaditorProject) f.get(a);
            EditorTimelineView tl = find(a.getWindow().getDecorView(), EditorTimelineView.class);
            if (p == null || tl == null) { FLog.i(TAG, "PF bar: no project or timeline"); FLog.i(TAG, "PF bar done"); return; }
            int[] at = new int[2];
            tl.getLocationOnScreen(at);
            for (com.fadcam.ui.faditor.model.WaveformOverlayInstance w : p.getTimeline().getWaveformOverlays()) {
                android.graphics.RectF r = tl.layerItemRectInView(w.getId());
                FLog.i(TAG, r == null ? "PF bar waveform id=" + w.getId() + " off screen"
                        : String.format(java.util.Locale.US, "PF bar waveform id=%s rect=%.0f,%.0f,%.0f,%.0f", w.getId(),
                        at[0] + r.left, at[1] + r.top, at[0] + r.right, at[1] + r.bottom));
            }
        } catch (ReflectiveOperationException e) {
            FLog.w(TAG, "PF bar failed: " + e);
        }
        FLog.i(TAG, "PF bar done");
    }

    private static void seek(long ms) {
        Activity a = editor();
        if (a == null) { FLog.i(TAG, "PF seek: Studio is not in front"); return; }
        try {
            java.lang.reflect.Method m = a.getClass().getDeclaredMethod("seekMarkerPosition", long.class);
            m.setAccessible(true);
            m.invoke(a, ms);
            FLog.i(TAG, "PF seek ms=" + ms + " playhead=" + playhead(a));
        } catch (ReflectiveOperationException e) {
            FLog.w(TAG, "PF seek failed: " + e);
        }
    }

    private static void sample(int pin, int n, long every) throws InterruptedException {
        for (int i = 0; i < n; i++) {
            final int k = i;
            onMain(() -> {
                Activity a = editor();
                if (a == null) { FLog.i(TAG, "PF sample " + k + " Studio not in front"); return; }
                float[] at = pinOnScreen(a, pin);
                PuppetOverlayView ov = find(a.getWindow().getDecorView(), PuppetOverlayView.class);
                boolean playing = ov != null && ov.host() != null && ov.host().isPlaying();
                FLog.i(TAG, "PF sample " + k + " t=" + playhead(a) + " playing=" + playing
                        + (at == null ? " x=? y=?" : String.format(java.util.Locale.US, " x=%.0f y=%.0f", at[0], at[1])));
            });
            Thread.sleep(Math.max(20L, every));
        }
        FLog.i(TAG, "PF sample done");
    }
}
