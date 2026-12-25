package cc.joycreator.mash;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.graphics.Bitmap;
import android.graphics.Rect;
import android.os.Build;
import android.os.SystemClock;
import android.util.Log;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.TextView;

import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry;
import androidx.test.runner.lifecycle.Stage;

import java.io.File;
import java.io.FileOutputStream;
import java.io.FileWriter;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * A toddler with the phone: opens a room and for some minutes taps what is there at random (twice at times), holds, drags, types odd
 * words, presses Back, turns the phone, leaves and comes back. The same seed gives the same choices ({@code -e fault <seed>}, the
 * workflow's free slot). Two things come out: a crash or a stuck main thread (the test dies or fails, the log's last lines say what
 * was pressed), and {@code findings.txt}, what each screen showed wrong on the way: a button with no name, words cut off.
 *
 * <p>Emulators only (it presses everything): on a real phone it does nothing. Whatever would open another app (a picker, a share) is
 * stopped at the door and answered "cancelled". Not in the avatar tests' folder, so the runs of "all" leave it out.</p>
 */
final class Mash {
    private static final String TAG = "AvatarEmu";
    private static final String[] WORDS = {"", " ", "0", "-1", "99999999999", "a/b:c*?\"<>|", "\uD83D\uDE00\uD83D\uDC68\u200D\uD83D\uDC69\u200D\uD83D\uDC67", "\u05E9\u05DC\u05D5\u05DD \u0645\u0631\u062D\u0628\u0627",
            "The very long name of a thing somebody made on a Tuesday afternoon and did not want to shorten for any reason at all", "%s %1$d", "..", "1.5", "NaN", "Zip"};

    /** The face camera's engine is an ARM library this x86 emulator cannot run (libndk_translation aborts the app). */
    private static final String FACE_CAMERA = "with your own face";

    private final String room;
    private final Intent open;
    private final Random rnd;
    private final File out;
    private final Map<String, String> found = new LinkedHashMap<>();
    private final Set<String> screens = new LinkedHashSet<>();
    private final StringBuilder steps = new StringBuilder();
    private int slow;

    Mash(String room, Intent open, long seed) {
        this.room = room;
        this.open = open;
        rnd = new Random(seed);
        out = new File(new File(ctx().getFilesDir(), "avatar-emu"), "mash-" + room);
        out.mkdirs();
    }

    static Context ctx() {
        return ins().getTargetContext();
    }

    private static Instrumentation ins() {
        return InstrumentationRegistry.getInstrumentation();
    }

    static long seed(long def) {
        try {
            return Long.parseLong(InstrumentationRegistry.getArguments().getString("fault", ""));
        } catch (NumberFormatException e) {
            return def;
        }
    }

    static boolean emulator() {
        return Build.HARDWARE.contains("ranchu") || Build.HARDWARE.contains("goldfish") || Build.FINGERPRINT.contains("generic") || Build.PRODUCT.startsWith("sdk");
    }

    /** Mashes for {@code minutes}; returns what went wrong enough to fail for (null = nothing). */
    String run(double minutes) throws Exception {
        final String own = ctx().getPackageName();
        final int[] doors = {0};
        Instrumentation.ActivityMonitor wall = new Instrumentation.ActivityMonitor() {
            @Override
            public Instrumentation.ActivityResult onStartActivity(Intent i) {
                String p = i.getComponent() != null ? i.getComponent().getPackageName() : i.getPackage();
                if (own.equals(p)) return null;
                doors[0]++;
                note("  (stopped at the door: " + i.getAction() + ")");
                return new Instrumentation.ActivityResult(Activity.RESULT_CANCELED, null);
            }
        };
        ins().addMonitor(wall);
        // half the pixels, the same layout: the emulator draws in software, and at full size the whole system answered too late (an ANR that is not ours)
        shell("wm size " + half("wm size"));
        shell("wm density " + half("wm density"));
        watch();
        launch();
        long end = SystemClock.uptimeMillis() + (long) (minutes * 60_000);
        int n = 0;
        try {
            while (SystemClock.uptimeMillis() < end) {
                Activity a = resumed();
                if (a == null) {
                    SystemClock.sleep(1200);
                    if (resumed() == null) {
                        note(n + " nothing of ours is showing: opened again");
                        launch();
                    }
                    continue;
                }
                n++;
                if (!answers(n)) return "the main thread did not answer for 20 s after step " + n + "\n" + last();
                look(a);
                step(a, n);
                SystemClock.sleep(rnd.nextInt(5) == 0 ? 1500 : 150 + rnd.nextInt(450));
                if (n % 25 == 0) write(n, doors[0]);
            }
        } finally {
            ins().removeMonitor(wall);
            write(n, doors[0]);
            shell("wm size reset");         // puts back what was there before (ScreenSize)
            shell("wm density reset");
        }
        Log.i(TAG, "mash " + room + ": " + n + " steps, " + found.size() + " findings, " + doors[0] + " doors, " + slow + " slow");
        return null;
    }

    /** Asks the main thread for a sign of life all the time; when it is busy for over 1.5 s, what it is doing goes to the log (an ANR ends the test at 5 s, with no word of why). */
    private void watch() {
        final long[] beat = {SystemClock.uptimeMillis()};
        final android.os.Handler h = new android.os.Handler(android.os.Looper.getMainLooper());
        Thread t = new Thread(() -> {
            while (true) {
                h.post(() -> beat[0] = SystemClock.uptimeMillis());
                SystemClock.sleep(500);
                long quiet = SystemClock.uptimeMillis() - beat[0];
                if (quiet < 1500) continue;
                StringBuilder b = new StringBuilder("mash " + room + " BUSY " + quiet + " ms:");
                StackTraceElement[] st = android.os.Looper.getMainLooper().getThread().getStackTrace();
                for (int i = 0; i < Math.min(28, st.length); i++) b.append("\n    ").append(st[i]);
                Log.w(TAG, b.toString());
            }
        }, "mash-watch");
        t.setDaemon(true);
        t.start();
    }

    /** The screen's own size ("540x1140") or density halved. */
    private static String half(String ask) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("Physical [a-z]+: (\\d+)(?:x(\\d+))?").matcher(shell(ask));
        if (!m.find()) return "reset";
        return Integer.parseInt(m.group(1)) / 2 + (m.group(2) == null ? "" : "x" + Integer.parseInt(m.group(2)) / 2);
    }

    private static String shell(String cmd) {
        cmd = cc.joycreator.ScreenSize.filter(cmd, cc.joycreator.ScreenSize.emulator(), Mash::raw);
        return cmd == null ? "" : raw(cmd);
    }

    private static String raw(String cmd) {
        StringBuilder b = new StringBuilder();
        try (java.io.InputStream in = new android.os.ParcelFileDescriptor.AutoCloseInputStream(ins().getUiAutomation().executeShellCommand(cmd))) {
            for (int c; (c = in.read()) >= 0; ) b.append((char) c);
        } catch (java.io.IOException e) {
            Log.w(TAG, "mash: " + cmd, e);
        }
        return b.toString();
    }

    private void launch() {
        ctx().startActivity(new Intent(open).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        for (int i = 0; i < 60 && resumed() == null; i++) SystemClock.sleep(500);
        SystemClock.sleep(3000);
    }

    // ── one step ──

    private void step(Activity a, int n) {
        int r = rnd.nextInt(1000);
        if (r < 60) {
            note(n + " BACK");
            key(KeyEvent.KEYCODE_BACK);
            return;
        }
        if (r < 72) {
            boolean land = rnd.nextBoolean();
            note(n + " TURN " + (land ? "landscape" : "portrait"));
            ins().runOnMainSync(() -> a.setRequestedOrientation(land ? ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE : ActivityInfo.SCREEN_ORIENTATION_PORTRAIT));
            SystemClock.sleep(1200);
            return;
        }
        if (r < 84) {
            note(n + " LEAVE and come back");
            ins().runOnMainSync(() -> a.moveTaskToBack(true));
            SystemClock.sleep(600 + rnd.nextInt(2500));
            ctx().startActivity(new Intent(ctx(), a.getClass()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT | Intent.FLAG_ACTIVITY_SINGLE_TOP));
            SystemClock.sleep(1500);
            return;
        }
        if (r < 88) {
            note(n + " RECREATE (as after the system took it away)");
            ins().runOnMainSync(a::recreate);
            SystemClock.sleep(2500);
            return;
        }
        List<View> can = pressable();
        if (can.isEmpty()) {
            note(n + " nothing to press on " + a.getClass().getSimpleName() + ": BACK");
            key(KeyEvent.KEYCODE_BACK);
            return;
        }
        View v = can.get(rnd.nextInt(can.size()));
        Rect box = new Rect();
        final boolean[] on = {false};
        ins().runOnMainSync(() -> on[0] = screenBox(v, box));
        if (!on[0]) return;
        float x = box.left + 1 + rnd.nextFloat() * Math.max(1, box.width() - 2), y = box.top + 1 + rnd.nextFloat() * Math.max(1, box.height() - 2);
        String what = name(v) + " @" + (int) x + "," + (int) y;
        if (what.contains(FACE_CAMERA)) return;
        if (v instanceof EditText && r < 700) {
            String w = WORDS[rnd.nextInt(WORDS.length)];
            note(n + " TYPE \"" + w + "\" in " + what);
            tap(x, y);
            ins().runOnMainSync(() -> {
                ((EditText) v).setText(w);
                ((EditText) v).onEditorAction(android.view.inputmethod.EditorInfo.IME_ACTION_DONE);
            });
        } else if (r < 170) {
            note(n + " TWICE " + what);
            tap(x, y);
            tap(x, y);
        } else if (r < 230) {
            note(n + " HOLD " + what);
            long t = SystemClock.uptimeMillis();
            touch(t, MotionEvent.ACTION_DOWN, x, y);
            SystemClock.sleep(700);
            touch(t, MotionEvent.ACTION_UP, x, y);
        } else if (r < 330) {
            android.util.DisplayMetrics m = a.getResources().getDisplayMetrics();
            float x1 = rnd.nextFloat() * m.widthPixels, y1 = m.heightPixels * (0.08f + 0.84f * rnd.nextFloat());
            note(n + " DRAG " + what + " to " + (int) x1 + "," + (int) y1);
            long t = SystemClock.uptimeMillis();
            touch(t, MotionEvent.ACTION_DOWN, x, y);
            for (int i = 1; i <= 10; i++) {
                SystemClock.sleep(16);
                touch(t, MotionEvent.ACTION_MOVE, x + (x1 - x) * i / 10, y + (y1 - y) * i / 10);
            }
            touch(t, MotionEvent.ACTION_UP, x1, y1);
        } else {
            note(n + " TAP " + what);
            tap(x, y);
        }
    }

    private static void tap(float x, float y) {
        long t = SystemClock.uptimeMillis();
        touch(t, MotionEvent.ACTION_DOWN, x, y);
        SystemClock.sleep(40);
        touch(t, MotionEvent.ACTION_UP, x, y);
    }

    private static void touch(long down, int action, float x, float y) {
        MotionEvent e = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, x, y, 0);
        e.setSource(InputDevice.SOURCE_TOUCHSCREEN);
        ins().getUiAutomation().injectInputEvent(e, true);
        e.recycle();
    }

    private static void key(int code) {
        long t = SystemClock.uptimeMillis();
        ins().getUiAutomation().injectInputEvent(new KeyEvent(t, t, KeyEvent.ACTION_DOWN, code, 0), true);
        ins().getUiAutomation().injectInputEvent(new KeyEvent(t, t, KeyEvent.ACTION_UP, code, 0), true);
    }

    // ── looking ──

    /** The windows showing, the top one last (dialogs and sheets are windows of their own). */
    private static List<View> windows() {
        List<View> l = new ArrayList<>();
        try {
            Class<?> g = Class.forName("android.view.WindowManagerGlobal");
            Object wm = g.getMethod("getInstance").invoke(null);
            Method names = g.getMethod("getViewRootNames"), root = g.getMethod("getRootView", String.class);
            for (String s : (String[]) names.invoke(wm)) {
                View v = (View) root.invoke(wm, s);
                if (v != null && v.isShown() && v.getWidth() > 0 && v.getWindowVisibility() == View.VISIBLE) l.add(v);
            }
        } catch (ReflectiveOperationException e) {
            Log.w(TAG, "mash: no windows", e);
        }
        return l;
    }

    /** Everything pressable in the top window that takes touches. */
    private List<View> pressable() {
        final List<View> l = new ArrayList<>();
        ins().runOnMainSync(() -> {
            List<View> w = windows();
            for (int i = w.size() - 1; i >= 0 && l.isEmpty(); i--) {
                ViewGroup.LayoutParams p = w.get(i).getLayoutParams();
                int flags = p instanceof WindowManager.LayoutParams ? ((WindowManager.LayoutParams) p).flags : 0;
                if ((flags & WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE) == 0) gather(w.get(i), l);
            }
        });
        return l;
    }

    private static void gather(View v, List<View> l) {
        if (v.getVisibility() != View.VISIBLE || v.getAlpha() < 0.05f) return;
        String c = v.getClass().getName();
        boolean surface = !c.startsWith("android.") && !(v instanceof ViewGroup) && !(v instanceof TextView);   // (a drawn control or a canvas of ours)
        if (v.isEnabled() && (v.isClickable() || v.isLongClickable() || v instanceof android.widget.SeekBar || surface) && screenBox(v, new Rect())) l.add(v);
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) gather(((ViewGroup) v).getChildAt(i), l);
    }

    private static boolean screenBox(View v, Rect r) {
        if (!v.isShown() || !v.getGlobalVisibleRect(r) || r.width() < 6 || r.height() < 6) return false;
        int[] at = new int[2], in = new int[2];
        v.getRootView().getLocationOnScreen(at);
        r.offset(at[0], at[1]);
        return true;
    }

    private void look(Activity a) {
        final List<String[]> wrong = new ArrayList<>();
        final StringBuilder sig = new StringBuilder(a.getClass().getSimpleName());
        final float dp = a.getResources().getDisplayMetrics().density;
        final int turn = a.getResources().getConfiguration().orientation;
        ins().runOnMainSync(() -> {
            List<View> w = windows();
            sig.append(w.size()).append('/').append(turn);
            if (!w.isEmpty()) lint(w.get(w.size() - 1), dp, wrong, sig);
        });
        boolean fresh = false;
        for (String[] f : wrong) if (!found.containsKey(f[0])) fresh = true;
        boolean newScreen = screens.size() < 90 && screens.add(Integer.toHexString(sig.toString().hashCode()));
        if (!fresh && !newScreen) return;
        String pic = String.format(java.util.Locale.ROOT, "%03d.png", screens.size() + found.size());
        for (String[] f : wrong) if (!found.containsKey(f[0])) found.put(f[0], f[1] + "   [" + pic + "]");
        Bitmap b = ins().getUiAutomation().takeScreenshot();
        if (b == null) return;
        Bitmap s = Bitmap.createScaledBitmap(b, b.getWidth() / 2, b.getHeight() / 2, true);
        try (FileOutputStream o = new FileOutputStream(new File(out, pic))) {
            s.compress(Bitmap.CompressFormat.PNG, 100, o);
        } catch (java.io.IOException e) {
            Log.w(TAG, "mash: no picture", e);
        }
    }

    private static void lint(View v, float dp, List<String[]> wrong, StringBuilder sig) {
        if (v.getVisibility() != View.VISIBLE || v.getAlpha() < 0.05f) return;
        Rect r = new Rect();
        boolean seen = v.getGlobalVisibleRect(r) && r.width() > 6 && r.height() > 6;
        if (seen && v.isClickable() && v.hasOnClickListeners() && says(v).isEmpty())
            wrong.add(new String[]{"unnamed " + path(v), "NO NAME   " + path(v) + " " + r.toShortString()});
        if (seen && v instanceof TextView && !(v instanceof EditText)) {
            TextView t = (TextView) v;
            android.text.Layout l = t.getLayout();
            String s = t.getText().toString();
            if (l != null && !s.trim().isEmpty() && r.width() >= v.getWidth() - 1 && r.height() >= v.getHeight() - 1) {
                int last = l.getLineCount() - 1;
                boolean cut = last >= 0 && l.getEllipsisCount(last) > 0;
                boolean low = l.getHeight() > t.getHeight() - t.getCompoundPaddingTop() - t.getCompoundPaddingBottom() + 3 * dp;
                boolean wide = false;
                for (int i = 0; i <= last; i++) if (l.getLineMax(i) > t.getWidth() - t.getCompoundPaddingLeft() - t.getCompoundPaddingRight() + 3 * dp && t.getEllipsize() == null) wide = true;
                if (cut) wrong.add(new String[]{"cut " + s, "SHORTENED " + quote(s) + " " + path(v) + " " + r.toShortString()});
                else if (low || wide) wrong.add(new String[]{"clip " + s, "CLIPPED   " + quote(s) + (low ? " (too tall)" : " (too wide)") + " " + path(v) + " " + r.toShortString()});
            }
            if (sig.length() < 700) sig.append('|').append(s.length() > 14 ? s.substring(0, 14) : s.replaceAll("[0-9]+", "#"));
        }
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) lint(((ViewGroup) v).getChildAt(i), dp, wrong, sig);
    }

    /** What a screen reader could say for it: its label, its hint, its words, or those inside it. */
    private static String says(View v) {
        if (v.getContentDescription() != null && v.getContentDescription().length() > 0) return v.getContentDescription().toString();
        if (Build.VERSION.SDK_INT >= 26 && v.getTooltipText() != null) return v.getTooltipText().toString();
        if (v instanceof TextView) {
            TextView t = (TextView) v;
            if (t.getText().length() > 0) return t.getText().toString();
            if (t.getHint() != null) return t.getHint().toString();
        }
        StringBuilder b = new StringBuilder();
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount() && b.length() == 0; i++) b.append(says(((ViewGroup) v).getChildAt(i)));
        return b.toString();
    }

    private static String quote(String s) {
        return "\"" + (s.length() > 90 ? s.substring(0, 90) + "..." : s).replace('\n', ' ') + "\"";
    }

    private static String path(View v) {
        StringBuilder b = new StringBuilder();
        View at = v;
        for (int i = 0; i < 4 && at != null; i++) {
            String id = "";
            try {
                if (at.getId() > 0) id = "#" + at.getResources().getResourceEntryName(at.getId());
            } catch (android.content.res.Resources.NotFoundException ignored) {
            }
            b.insert(0, (i == 3 ? "" : "/") + at.getClass().getSimpleName() + id);
            at = at.getParent() instanceof View ? (View) at.getParent() : null;
        }
        return b.toString();
    }

    private String name(View v) {
        final String[] s = {""};
        ins().runOnMainSync(() -> s[0] = v.getClass().getSimpleName() + " " + quote(says(v)));
        return s[0];
    }

    // ── keeping watch ──

    private static Activity resumed() {
        final Activity[] a = {null};
        ins().runOnMainSync(() -> {
            Collection<Activity> r = ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED);
            if (!r.isEmpty()) a[0] = r.iterator().next();
        });
        return a[0];
    }

    private boolean answers(int n) throws InterruptedException {
        CountDownLatch c = new CountDownLatch(1);
        long t = SystemClock.uptimeMillis();
        new android.os.Handler(android.os.Looper.getMainLooper()).post(c::countDown);
        boolean ok = c.await(20, TimeUnit.SECONDS);
        long took = SystemClock.uptimeMillis() - t;
        if (took > 3000) {
            slow++;
            note("  SLOW: the main thread took " + took + " ms at step " + n);
            StringBuilder b = new StringBuilder();
            if (!ok) for (StackTraceElement e : android.os.Looper.getMainLooper().getThread().getStackTrace()) b.append("\n    ").append(e);
            if (!ok) note("  stuck in:" + b);
        }
        return ok;
    }

    private void note(String s) {
        Log.i(TAG, "mash " + room + " " + s);
        steps.append(s).append('\n');
    }

    private String last() {
        return steps.substring(Math.max(0, steps.length() - 2500));
    }

    private void write(int n, int doors) {
        try (FileWriter w = new FileWriter(new File(out, "findings.txt"))) {
            w.write(room + ": " + n + " steps, " + screens.size() + " screens, " + doors + " doors out, " + slow + " slow\n\n");
            for (String f : found.values()) w.write(f + "\n");
            w.write("\n\n" + steps);
        } catch (java.io.IOException e) {
            Log.w(TAG, "mash: not written", e);
        }
    }
}
