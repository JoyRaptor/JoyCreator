package cc.joycreator.avatar.emu;

import android.accessibilityservice.AccessibilityService;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;

import com.fadcam.joyfolder.FileKind;
import com.fadcam.joyfolder.JoyFolder;
import com.fadcam.joyfolder.JoyFs;
import com.fadcam.joyfolder.Placement;
import com.fadcam.joyfolder.android.JoyFolderHome;

import java.io.File;
import java.io.FileOutputStream;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

/**
 * What {@link TitleScreenEdgeTest} and {@link MusicScapeEdgeTest} share: one PASS or FAIL line per check, going on after
 * a failure; the rooms' own fields and methods by name, so the tests build against older code (a missing one is a FAIL);
 * and a Joy Creator folder that answers late, as a phone's does.
 */
abstract class EdgeChecks {
    final StringBuilder log = new StringBuilder();
    final Context app = Emu.ins().getTargetContext();
    int fails;
    File out;

    interface Step { void run() throws Throwable; }

    void check(boolean ok, String what) {
        String line = (ok ? "PASS  " : "FAIL  ") + what;
        Log.i(Emu.TAG, line);
        log.append(line).append('\n');
        if (!ok) fails++;
        try (FileOutputStream o = new FileOutputStream(new File(out, "log.txt"))) {
            o.write(log.toString().getBytes(StandardCharsets.UTF_8));   // after every line: kept even if the app dies
        } catch (Exception ignored) {
        }
    }

    /** Runs one part; whatever goes wrong in it is one FAIL line, and the test goes on. */
    void step(String what, Step s) {
        Log.i(Emu.TAG, "-- " + what);
        try {
            s.run();
        } catch (Throwable t) {
            while (t instanceof InvocationTargetException && t.getCause() != null) t = t.getCause();
            Log.w(Emu.TAG, what, t);
            check(false, what + " (" + t + ")");
        }
    }

    /** Half the pixels, the same layout: the cloud emulator draws these rooms in software, and at full size nothing answered in time. */
    static void half() {
        if (!emulator()) return;   // a phone's own size is its owner's setting: never touched
        shell("wm size " + halfOf("wm size"));
        shell("wm density " + halfOf("wm density"));
        Emu.sleep(3000);
    }

    @org.junit.After
    public void full() {
        if (!emulator()) return;
        shell("wm size reset");
        shell("wm density reset");
    }

    private static String halfOf(String ask) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("Physical [a-z]+: (\\d+)(?:x(\\d+))?").matcher(shell(ask));
        if (!m.find()) return "reset";
        return Integer.parseInt(m.group(1)) / 2 + (m.group(2) == null ? "" : "x" + Integer.parseInt(m.group(2)) / 2);
    }

    private static String shell(String cmd) {
        cmd = cc.joycreator.ScreenSize.filter(cmd, cc.joycreator.ScreenSize.emulator(), EdgeChecks::raw);
        return cmd == null ? "" : raw(cmd);
    }

    private static String raw(String cmd) {
        StringBuilder b = new StringBuilder();
        try (java.io.InputStream in = new android.os.ParcelFileDescriptor.AutoCloseInputStream(Emu.ins().getUiAutomation().executeShellCommand(cmd))) {
            for (int c; (c = in.read()) >= 0; ) b.append((char) c);
        } catch (java.io.IOException e) {
            Log.w(Emu.TAG, cmd, e);
        }
        return b.toString();
    }

    /** Pictures a full phone had no room for: kept until the test is over. */
    private final java.util.Map<File, android.graphics.Bitmap> owed = new java.util.LinkedHashMap<>();

    void shot(String name) throws Exception {
        File f = new File(out, name + ".png");
        android.graphics.Bitmap b = Emu.screen(), copy = b.copy(android.graphics.Bitmap.Config.ARGB_8888, false);
        try { Emu.save(b, f); } catch (java.io.IOException full) { Log.w(Emu.TAG, "no room for " + name + " yet", full); }
        if (f.length() == 0 || out.getUsableSpace() < 4L << 20) owed.put(f, copy);
        else copy.recycle();
    }

    @org.junit.After
    public void owedPictures() throws Exception {
        for (java.util.Map.Entry<File, android.graphics.Bitmap> e : owed.entrySet()) Emu.save(e.getValue(), e.getKey());
    }

    static void back() { Emu.ins().getUiAutomation().performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK); }

    static boolean until(long ms, BooleanSupplier s) {
        long end = System.currentTimeMillis() + ms;
        while (!s.getAsBoolean()) {
            if (System.currentTimeMillis() > end) return false;
            Emu.sleep(150);
        }
        return true;
    }

    /** On the main thread; what it throws comes back here instead of closing the app. */
    static <T> T ui(Callable<T> c) throws Exception {
        Object[] got = new Object[1];
        Exception[] bad = new Exception[1];
        Emu.ins().runOnMainSync(() -> {
            try {
                got[0] = c.call();
            } catch (Exception e) {
                bad[0] = e;
            }
        });
        if (bad[0] != null) throw bad[0];
        @SuppressWarnings("unchecked") T t = (T) got[0];
        return t;
    }

    // ---- by name -----------------------------------------------------------------------------------

    static Field field(Class<?> c, String name) throws NoSuchFieldException {
        for (Class<?> k = c; k != null; k = k.getSuperclass()) {
            try {
                Field f = k.getDeclaredField(name);
                f.setAccessible(true);
                return f;
            } catch (NoSuchFieldException ignored) {
            }
        }
        throw new NoSuchFieldException(c.getSimpleName() + "." + name);
    }

    static Object get(Object o, String name) throws Exception { return field(o.getClass(), name).get(o); }

    static double num(Object o, String name) throws Exception { return ((Number) get(o, name)).doubleValue(); }

    /** The method {@code name} taking this many arguments. */
    static Object call(Object o, String name, Object... args) throws Exception {
        for (Class<?> k = o.getClass(); k != null; k = k.getSuperclass()) {
            for (Method m : k.getDeclaredMethods()) {
                if (!m.getName().equals(name) || m.getParameterTypes().length != args.length || m.isSynthetic()) continue;
                m.setAccessible(true);
                return m.invoke(o, args);
            }
        }
        throw new NoSuchMethodException(o.getClass().getSimpleName() + "." + name + "/" + args.length);
    }

    static boolean has(Object o, String field) {
        try {
            field(o.getClass(), field);
            return true;
        } catch (NoSuchFieldException e) {
            return false;
        }
    }

    // ---- views -------------------------------------------------------------------------------------

    static View find(View v, java.util.function.Predicate<View> p) {
        if (p.test(v)) return v;
        if (v instanceof ViewGroup) {
            for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) {
                View hit = find(((ViewGroup) v).getChildAt(i), p);
                if (hit != null) return hit;
            }
        }
        return null;
    }

    static View byDesc(View root, java.util.function.Predicate<String> p) {
        return find(root, v -> v.getContentDescription() != null && p.test(v.getContentDescription().toString()));
    }

    private static Activity onScreen(Class<?> type) {
        Activity[] f = new Activity[1];
        Emu.ins().runOnMainSync(() -> {
            for (Activity x : androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(androidx.test.runner.lifecycle.Stage.RESUMED))
                if (type.isInstance(x)) f[0] = x;
        });
        return f[0];
    }

    <A extends Activity> A open(Class<A> type, Intent i) {
        if (rests && type.getSimpleName().equals("TextLabActivity")) restShelf();
        watch();
        Activity was = onScreen(type);
        app.startActivity(i.setClass(app, type).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
        if (was != null) until(60_000, () -> onScreen(type) != was);   // (the one that was there stays on screen for seconds here, and was taken for the new one)
        A a = Emu.resumed(type, 60_000);
        Emu.sleep(1500);
        return a;
    }

    private static boolean watching;

    /** Where the main thread is whenever it has not answered for 1.5 s (Android closes the app at 5). */
    static void watch() {
        if (watching) return;
        watching = true;
        android.os.Handler main = new android.os.Handler(android.os.Looper.getMainLooper());
        Thread on = android.os.Looper.getMainLooper().getThread();
        Thread w = new Thread(() -> {
            while (true) {
                boolean[] ran = {false};
                long t = System.currentTimeMillis();
                main.post(() -> ran[0] = true);
                Emu.sleep(1500);
                while (!ran[0]) {
                    StringBuilder b = new StringBuilder("main thread busy for " + (System.currentTimeMillis() - t) + " ms:");
                    StackTraceElement[] st = on.getStackTrace();
                    for (int i = 0; i < Math.min(st.length, 22); i++) b.append("\n    at ").append(st[i]);
                    Log.w(Emu.TAG, b.toString());
                    Emu.sleep(1200);
                }
            }
        }, "watch-main");
        w.setDaemon(true);
        w.start();
    }

    static boolean emulator() {
        return android.os.Build.HARDWARE.contains("ranchu") || android.os.Build.HARDWARE.contains("goldfish");
    }

    private static boolean shelfRests;
    /** False in a test that saves looks: a saved look's picture is drawn where the shelf's are. */
    boolean rests = true;

    /**
     * TitleScreen's little pictures wait on the cloud emulator: it draws them in software, minutes each, and the whole
     * system waits for them there (its first view shows eight, 12-23). Nothing here looks at them.
     */
    static void restShelf() {
        if (shelfRests || !emulator()) return;
        shelfRests = true;
        try {
            Method m = Class.forName("cc.joycreator.textlab.TextLabPreviews").getDeclaredMethod("get", Context.class);
            m.setAccessible(true);
            ((android.os.Handler) call(m.invoke(null, Emu.ins().getTargetContext()), "glThread")).post(() -> Emu.sleep(850_000));
        } catch (Exception e) {
            Log.w(Emu.TAG, "the shelf goes on drawing", e);
        }
    }

    // ---- the Joy Creator folder --------------------------------------------------------------------

    /** While open, the folder answers nobody: every read and write of it waits. */
    static final class Slow implements AutoCloseable {
        private final CountDownLatch go = new CountDownLatch(1);

        Slow() throws Exception {
            CountDownLatch on = new CountDownLatch(1);
            JoyFolderHome.io().execute(() -> {
                on.countDown();
                try {
                    go.await(120, TimeUnit.SECONDS);
                } catch (InterruptedException ignored) {
                }
            });
            if (!on.await(120, TimeUnit.SECONDS)) throw new AssertionError("the folder thread never came free");
        }

        @Override
        public void close() { go.countDown(); }
    }

    /** Everything asked of the folder so far is done, and the rooms have heard. */
    static void folderDone() throws Exception {
        for (int i = 0; i < 2; i++) {   // a job may ask for another
            CountDownLatch l = new CountDownLatch(1);
            JoyFolderHome.io().execute(l::countDown);
            if (!l.await(400, TimeUnit.SECONDS)) throw new AssertionError("the folder thread is stuck");   // (one save took 93 s on a busy emulator, with four waiting)
            Emu.sleep(700);
        }
    }

    JoyFolder folder() {
        JoyFolder f = JoyFolderHome.open(app);
        if (f == null) throw new AssertionError("no Joy Creator folder");
        return f;
    }

    String looksDir() throws Exception { return folder().prepareDir(Placement.What.SUPPLY, null, null, FileKind.LOOK); }

    /** Writes {@code text} as {@code Supplies/Looks/<file>}; its path in the folder. */
    String put(String file, String text) throws Exception {
        String rel = Placement.join(looksDir(), file);
        folder().writeAtomic(rel, text.getBytes(StandardCharsets.UTF_8));
        return rel;
    }

    String read(String rel) throws Exception { return new String(folder().readAll(rel), StandardCharsets.UTF_8); }

    /** The look files whose name starts and ends so, whatever their capitals. */
    List<String> files(String start, String ending) throws Exception {
        List<String> l = new ArrayList<>();
        String dir = looksDir();
        for (JoyFs.Entry e : folder().fs.list(dir)) {
            String n = e.name.toLowerCase(java.util.Locale.ROOT);
            if (!e.dir && n.startsWith(start.toLowerCase(java.util.Locale.ROOT)) && n.endsWith(ending)) l.add(Placement.join(dir, e.name));
        }
        return l;
    }

    /** This test's own files go to the folder's Trash. */
    void bin(List<String> rels) throws Exception {
        for (String r : rels) folder().trash(r, System.currentTimeMillis());
    }
}
