package com.fadcam.services;

import android.Manifest;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.pm.PackageManager;
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.os.Handler;
import android.os.Process;
import android.os.SystemClock;
import android.util.Log;

import com.fadcam.fadrec.services.ScreenRecordingService;

import java.lang.reflect.Field;
import java.nio.ByteOrder;
import java.nio.ShortBuffer;
import java.util.List;

/** CAP-micrefused: one take of the screen to which Android does not give the microphone, in the ways it can happen. */
public final class NoMicrophone {
    static final String TAG = "NoMicrophone";
    final TakeTrouble t = new TakeTrouble();
    private final boolean old;
    /** What the service said it uses when the film was there; -1 = not seen. */
    volatile int uses = -1;
    /** The film was to be made, and had to wait for this many milliseconds; 0 = it was not caught in time. */
    private volatile long held;
    private volatile boolean looking = true;
    private Thread eye;
    private String said = "nothing";
    /** From the recorder's own start to Stop, in seconds. */
    private static volatile double lasted;

    public NoMicrophone(boolean old) {
        this.old = old;
        t.rig.recorder.want(old);
    }

    public void back() {
        looking = false;
        try {
            typeRefused(false);
            if (eye != null) eye.join();
        } catch (Exception e) {
            Log.w(TAG, "not put back", e);
        }
        t.back();
    }

    /**
     * Watches the take that begins next. @param wait the film is made only after so many milliseconds, as on a phone that is busy: by
     * then our see-through page is long gone, and Android no longer counts the app as in front; @param permission whether the
     * recorder has the person's permission to hear (Android ends the app when it is taken away for real)
     */
    public void watch(long wait, boolean permission) {
        eye = new Thread(() -> {
            Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO);
            boolean put = wait <= 0 && permission;
            while (looking && uses == -1) {
                try {
                    ScreenRecordingService s = TakeTrouble.service(ScreenRecordingService.class);
                    Object work = TakeTrouble.field(s, "work");
                    if (work == null) continue;
                    if (!put) {
                        Handler h = (Handler) TakeTrouble.field(work, old ? "backgroundHandler" : "h");
                        if (h == null) continue;
                        if (!permission) deaf(s);
                        h.postAtFrontOfQueue(() -> {
                            try {
                                if (TakeTrouble.film(false) != null) return;
                                held = Math.max(1, wait);
                            } catch (Exception e) {
                                Log.w(TAG, "cannot be held", e);
                            }
                            SystemClock.sleep(wait);
                        });
                        put = true;
                    }
                    if (TakeTrouble.film(false) != null) uses = s.getForegroundServiceType();
                } catch (AssertionError | Exception notYet) { /* soon */ }
                if (put) SystemClock.sleep(2);
            }
        });
        eye.start();
    }

    private static void deaf(ScreenRecordingService s) throws Exception {
        Field base = ContextWrapper.class.getDeclaredField("mBase");
        base.setAccessible(true);
        base.set(s, new ContextWrapper((Context) base.get(s)) {
            @Override public int checkPermission(String what, int pid, int uid) {
                return Manifest.permission.RECORD_AUDIO.equals(what) ? PackageManager.PERMISSION_DENIED : super.checkPermission(what, pid, uid);
            }
        });
    }

    /** Newer Android throws when a service that is not in front asks for the microphone's kind. False: this app does not ask by itself. */
    static boolean typeRefused(boolean yes) throws Exception {
        try {
            Field f = Class.forName("com.fadcam.fadrec.services.OldScreenWork").getDeclaredField("typeRefusedForTest");
            f.setAccessible(true);
            f.setBoolean(null, yes);
            return true;
        } catch (NoSuchFieldException e) {
            return false;
        }
    }

    public boolean wasHeld() throws Exception { return t.until(5, () -> held > 0); }

    public boolean filming() throws Exception { return t.until(25, () -> t.rig.take() != null && t.rig.take().length() > 5000); }

    /** Within the time the reader takes to open it twice more. */
    boolean told() throws Exception {
        boolean yes = t.until(15, () -> t.heard("mic_gives_nothing") || t.heard("mic_switched_off"));
        said = t.rig.heard();
        return yes;
    }

    boolean soundIsBack() throws Exception { return t.until(20, () -> t.heard("mic_is_back")); }

    public String heard() { return t.rig.heard(); }

    /** Stops the take, and what there is of it. Empty when there was none. */
    public List<TakeTrouble.Piece> end() throws Exception {
        long began = t.rig.prefs.sharedPreferences.getLong("screen_recording_start_time", 0);
        lasted = began == 0 ? 0 : (SystemClock.elapsedRealtime() - began) / 1000.0;
        t.go(false, false);
        if (!t.until(30, () -> !t.rig.prefs.isScreenRecordingInProgress())) throw new AssertionError("the take does not end");
        SystemClock.sleep(4000);
        List<TakeTrouble.Piece> all = t.kept();
        Log.i(TAG, (old ? "old" : "ours") + ": " + all + ", the service used " + uses + " when the film was made; said " + said + ", at the end " + t.rig.heard());
        return all;
    }

    /** The loudest sample of the newest film, 0 to 32768. Zeros are what Android gives to an app that may not hear. */
    int loudest() throws Exception {
        MediaExtractor x = new MediaExtractor();
        MediaCodec c = null;
        int most = 0;
        try {
            x.setDataSource(t.rig.take().getAbsolutePath());
            for (int i = 0; i < x.getTrackCount() && c == null; i++) {
                MediaFormat f = x.getTrackFormat(i);
                String mime = f.getString(MediaFormat.KEY_MIME);
                if (mime == null || !mime.startsWith("audio/")) continue;
                x.selectTrack(i);
                c = MediaCodec.createDecoderByType(mime);
                c.configure(f, null, null, 0);
                c.start();
            }
            if (c == null) return 0;
            MediaCodec.BufferInfo b = new MediaCodec.BufferInfo();
            boolean all = false;
            long end = SystemClock.elapsedRealtime() + 30_000;
            while ((b.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) == 0 && SystemClock.elapsedRealtime() < end) {
                int in = all ? -1 : c.dequeueInputBuffer(10_000);
                if (in >= 0) {
                    int n = x.readSampleData(c.getInputBuffer(in), 0);
                    all = n < 0;
                    c.queueInputBuffer(in, 0, Math.max(0, n), Math.max(0, x.getSampleTime()), all ? MediaCodec.BUFFER_FLAG_END_OF_STREAM : 0);
                    x.advance();
                }
                int out = c.dequeueOutputBuffer(b, 10_000);
                if (out < 0) continue;
                ShortBuffer s = c.getOutputBuffer(out).order(ByteOrder.nativeOrder()).asShortBuffer();
                for (int i = b.offset / 2; i < (b.offset + b.size) / 2; i++) most = Math.max(most, Math.abs((int) s.get(i)));
                c.releaseOutputBuffer(out, false);
            }
        } finally {
            if (c != null) c.release();
            x.release();
        }
        Log.i(TAG, "the loudest sample of " + t.rig.take().getName() + ": " + most);
        return most;
    }

    /** What is wrong with a take that films on without a microphone; null for nothing. */
    public static String wrong(List<TakeTrouble.Piece> all, boolean sound) {
        if (all.isEmpty()) return "THE TAKE WAS LOST";
        TakeTrouble.Piece p = all.get(0);
        if (all.size() != 1) return "not one film: " + all;
        if (lasted == 0) return "the recorder has no start to measure from: " + p;
        // The emulator draws one picture in up to 4 s, so the last one may be well before the end; the sound says how long it filmed.
        if (p.pictures <= 3 || p.pictureTo < 5 || Math.max(p.pictureTo, p.soundTo) < lasted - 1.5) return "LOST, of " + lasted + " s: " + p;
        if (sound ? p.soundTo < p.pictureTo - 3 : p.sounds > 0) return "the sound is not as it should be: " + p;
        return null;
    }

    /** A still screen sends no pictures. */
    public void move() {
        t.rig.ins.getUiAutomation().performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS);
        SystemClock.sleep(1500);
        t.rig.ins.getUiAutomation().performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME);
        SystemClock.sleep(1000);
    }
}
