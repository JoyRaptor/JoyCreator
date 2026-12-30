package com.fadcam.fadrec.ui;

import static com.fadcam.fadrec.ui.HoverRig.byId;
import static com.fadcam.fadrec.ui.HoverRig.main;
import static com.fadcam.fadrec.ui.HoverRig.shown;
import static com.fadcam.fadrec.ui.HoverRig.sleep;
import static com.fadcam.fadrec.ui.HoverRig.tap;
import static com.fadcam.fadrec.ui.HoverRig.until;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Bitmap;
import android.graphics.Rect;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.net.Uri;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.camera.view.PreviewView;
import androidx.core.content.ContextCompat;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.Constants;
import com.fadcam.R;
import com.fadcam.RecordingState;
import com.fadcam.dualcam.service.DualCameraRecordingService;
import com.fadcam.services.RecordingService;
import com.fadcam.ui.miniapps.QRScannerActivity;
import com.fadcam.utils.RecordingStoragePaths;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.MultiFormatWriter;
import com.google.zxing.common.BitMatrix;

import org.junit.After;
import org.junit.FixMethodOrder;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.MethodSorters;

import java.io.File;
import java.io.FileOutputStream;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import cc.joycreator.scan.ScanKeep;

/** The scanner leaves the camera to a take, with the real recorders, and no scan is lost without a word. */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
@RunWith(AndroidJUnit4.class)
public class ScanTakeTest extends CameraRoomCase {

    private Activity open;
    private File picture;
    private Instrumentation.ActivityMonitor gallery;
    private final Set<File> scansBefore = new HashSet<>();

    @org.junit.Before public void scansNow() {
        picture = new File(rig.app.getFilesDir(), "test-scan.png");
        scansBefore.addAll(Arrays.asList(scans()));
    }

    @After public void close() {
        if (gallery != null) rig.ins().removeMonitor(gallery);
        if (open != null) main(() -> { open.finish(); return null; });
        if (picture != null) picture.delete();
        for (File d : scans()) if (!scansBefore.contains(d)) {
            File[] in = d.listFiles();
            if (in != null) for (File f : in) f.delete();
            d.delete();
        }
        sleep(500);
    }

    // ---- the scanner

    private void scanner() {
        open = rig.ins().startActivitySync(new Intent(rig.app, QRScannerActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        until("the scanner", 15_000, () -> open.hasWindowFocus());
        sleep(1000);
    }

    private View part(String name) {
        int id = rig.app.getResources().getIdentifier(name, "id", rig.app.getPackageName());
        return id == 0 ? null : byId(id);
    }

    private String said(String name) {
        View v = part(name);
        return !shown(v) ? null : main(() -> ((TextView) v).getText().toString());
    }

    /** By name: the words are new. */
    private String words(String name) {
        int id = rig.app.getResources().getIdentifier(name, "string", rig.app.getPackageName());
        return id == 0 ? "(no words for it)" : rig.app.getString(id);
    }

    private boolean looks() throws Exception {
        PreviewView v = (PreviewView) part("qr_preview");
        return shown(v) && main(() -> v.getPreviewStreamState().getValue()) == PreviewView.StreamState.STREAMING;
    }

    private boolean leavesIt() { return words("scan_camera_filming").equals(said("qr_hint_text")) && !shown(part("qr_torch")); }

    private void pick(String words) throws Exception {
        BitMatrix m = new MultiFormatWriter().encode(words, BarcodeFormat.QR_CODE, 500, 500);
        Bitmap b = Bitmap.createBitmap(500, 500, Bitmap.Config.ARGB_8888);
        for (int y = 0; y < 500; y++) for (int x = 0; x < 500; x++) b.setPixel(x, y, m.get(x, y) ? 0xFF000000 : 0xFFFFFFFF);
        try (FileOutputStream o = new FileOutputStream(picture)) { b.compress(Bitmap.CompressFormat.PNG, 100, o); }
        if (gallery != null) rig.ins().removeMonitor(gallery);
        IntentFilter f = new IntentFilter(Intent.ACTION_GET_CONTENT);
        f.addCategory(Intent.CATEGORY_OPENABLE);
        f.addDataType("image/*");
        gallery = rig.ins().addMonitor(f, new Instrumentation.ActivityResult(Activity.RESULT_OK, new Intent().setData(Uri.fromFile(picture))), true);
        tap(part("qr_gallery"));
    }

    private File folder() {
        return new File(new File(RecordingStoragePaths.getInternalBaseDir(rig.app), Constants.RECORDING_SUBDIR_MINIAPPS),
                Constants.RECORDING_SUBDIR_MINIAPPS_QR);
    }

    private File[] scans() {
        File[] s = folder().listFiles();
        return s == null ? new File[0] : s;
    }

    private Set<File> fresh_() {
        Set<File> now = new HashSet<>(Arrays.asList(scans()));
        now.removeAll(scansBefore);
        return now;
    }

    private boolean onScreen(String words) {
        return main(() -> {
            for (View w : HoverRig.windows()) if (says(w, words)) return true;
            return false;
        });
    }

    private static boolean says(View v, String words) {
        if (v instanceof TextView && v.isShown() && words.contentEquals(((TextView) v).getText())) return true;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) if (says(((ViewGroup) v).getChildAt(i), words)) return true;
        return false;
    }

    // ---- the recorders

    private void take(String does) {
        Intent i = new Intent(rig.app, RecordingService.class).setAction(does);
        if (Constants.INTENT_ACTION_START_RECORDING.equals(does)) ContextCompat.startForegroundService(rig.app, i);
        else rig.app.startService(i);
    }

    private RecordingState state() {
        AtomicReference<RecordingState> s = new AtomicReference<>();
        BroadcastReceiver r = new BroadcastReceiver() {
            @Override public void onReceive(Context c, Intent i) { s.set((RecordingState) i.getSerializableExtra(Constants.INTENT_EXTRA_RECORDING_STATE)); }
        };
        ContextCompat.registerReceiver(rig.app, r, new IntentFilter(Constants.BROADCAST_ON_RECORDING_STATE_CALLBACK), ContextCompat.RECEIVER_NOT_EXPORTED);
        take(Constants.BROADCAST_ON_RECORDING_STATE_REQUEST);
        until("the recorder says how it is", 5000, () -> s.get() != null);
        rig.app.unregisterReceiver(r);
        return s.get();
    }

    private void filming() {
        take(Constants.INTENT_ACTION_START_RECORDING);
        until("a take runs", 20_000, () -> state() == RecordingState.IN_PROGRESS);
    }

    /**
     * The only film of this test lasts as long as was filmed (pauses do not count) and has no hole a lost camera would
     * leave. By its pictures: the recorder writes in pieces, and the file's header says 0.
     */
    private void whole(long filmed) throws Exception {
        until("a film is kept", 20_000, () -> !fresh().isEmpty());
        sleep(2500);
        assertEquals("one film, not pieces", 1, fresh().size());
        MediaExtractor x = new MediaExtractor();
        try {
            x.setDataSource(fresh().iterator().next().getAbsolutePath());
            for (int i = 0; i < x.getTrackCount(); i++) {
                if (String.valueOf(x.getTrackFormat(i).getString(MediaFormat.KEY_MIME)).startsWith("video/")) x.selectTrack(i);
            }
            long last = 0, hole = 0;
            while (x.getSampleTime() >= 0) {
                hole = Math.max(hole, x.getSampleTime() - last);
                last = Math.max(last, x.getSampleTime());
                if (!x.advance()) break;
            }
            String is = "filmed " + filmed + " ms, the film has " + last / 1000 + ", its longest hole " + hole / 1000;
            android.util.Log.i("ScanTakeTest", is);
            assertTrue("the whole take is there: " + is, Math.abs(last / 1000 - filmed) < 2000);
            assertTrue("without a hole: " + is, hole / 1000 < 2500);        // the camera opens anew after a pause
        } finally {
            x.release();
        }
    }

    // ---- fault 1: a take is never disturbed

    @Test public void a1_aTakeThatRunsIsLeftAlone() throws Exception {
        filming();
        long from = SystemClock.elapsedRealtime();
        sleep(3000);
        scanner();
        sleep(4000);
        rig.shot("scan_filming");
        assertEquals("the take goes on", RecordingState.IN_PROGRESS, state());
        assertTrue("the scanner says why it does not look, and has no torch: " + said("qr_hint_text"), leavesIt());
        pick("TEST in a take");
        until("a picture is read all the same", 8000, () -> "TEST in a take".equals(said("qr_result_text")));
        tap(part("qr_btn_scan_again"));
        until("and it still leaves the camera", 4000, this::leavesIt);
        long filmed = SystemClock.elapsedRealtime() - from;
        take(Constants.INTENT_ACTION_PAUSE_RECORDING);
        until("paused", 8000, () -> state() == RecordingState.PAUSED);
        sleep(2500);
        assertTrue("in a pause too", leavesIt());
        from = SystemClock.elapsedRealtime();
        take(Constants.INTENT_ACTION_RESUME_RECORDING);
        until("it goes on", 10_000, () -> state() == RecordingState.IN_PROGRESS);
        sleep(3000);
        filmed += SystemClock.elapsedRealtime() - from;
        take(Constants.INTENT_ACTION_STOP_RECORDING);
        until("the take is over: the scanner looks again", 20_000, this::looks);
        assertEquals(rig.app.getString(R.string.qr_scanner_hint), said("qr_hint_text"));
        whole(filmed);
    }

    @Test public void a2_aTakeThatStartsWhileItLooks() throws Exception {
        scanner();
        until("it looks", 10_000, this::looks);
        take(Constants.INTENT_ACTION_START_RECORDING);
        until("it lets the camera go: " + said("qr_hint_text"), 3000, this::leavesIt);
        until("the take runs", 15_000, () -> state() == RecordingState.IN_PROGRESS);
        long from = SystemClock.elapsedRealtime();
        sleep(6000);
        assertEquals("and goes on", RecordingState.IN_PROGRESS, state());
        assertTrue(leavesIt());
        long filmed = SystemClock.elapsedRealtime() - from;
        take(Constants.INTENT_ACTION_STOP_RECORDING);
        until("it looks again", 20_000, this::looks);
        whole(filmed);
    }

    @Test public void a3_frontAndBackIsLeftAlone() {
        org.junit.Assume.assumeTrue("SKIPPED: needs a device that films with both cameras", new com.fadcam.dualcam.DualCameraCapability(rig.app).isSupported());
        ContextCompat.startForegroundService(rig.app, new Intent(rig.app, DualCameraRecordingService.class).setAction(Constants.INTENT_ACTION_START_DUAL_RECORDING));
        sleep(1500);
        scanner();
        until("it leaves the cameras", 3000, this::leavesIt);
        sleep(4000);
        rig.app.startService(new Intent(rig.app, DualCameraRecordingService.class).setAction(Constants.INTENT_ACTION_STOP_DUAL_RECORDING));
        until("it looks again", 25_000, this::looks);
    }

    /** Android ended the app in a take: the saved "a recording is on" stays, and the recorder is started again with nothing to do. */
    @Test public void a4_anEndedAppDoesNotLockIt() {
        prefs.setRecordingInProgress(true);
        rig.app.startService(new Intent(rig.app, RecordingService.class));
        sleep(1500);
        scanner();
        until("it looks", 12_000, this::looks);
    }

    @Test public void a5_aScreenRecordingWithoutTheWebcamDoesNotMatter() {
        boolean was = prefs.isScreenRecordingInProgress();
        try {
            prefs.setScreenRecordingInProgress(true);
            scanner();
            until("it looks", 12_000, this::looks);
        } finally {
            prefs.setScreenRecordingInProgress(was);
        }
    }

    // ---- fault 2: no scan is lost without a word

    @Test public void b1_twoInOneSecond() {
        Bitmap b = Bitmap.createBitmap(40, 40, Bitmap.Config.ARGB_8888);
        until("a second begins", 2000, () -> System.currentTimeMillis() % 1000 < 100);
        for (int i = 0; i < 3; i++) ScanKeep.keep(rig.app, "TEST " + i, "QR_CODE", b);
        assertEquals("each has a folder of its own", 3, fresh_().size());
        for (File d : fresh_()) {
            assertTrue(d + " has its words", new File(d, "metadata.json").length() > 20);
            assertTrue(d.getName(), d.getName().matches("\\d{8}_\\d{6}(_\\d)?"));
        }
    }

    @Test public void b2_oneThatCannotBeKeptIsTold() throws Exception {
        scanner();
        File home = folder(), aside = new File(home.getParentFile(), "QRScanner-aside");
        assertFalse(aside.exists());
        boolean had = home.isDirectory();
        if (had) assertTrue(home.renameTo(aside));
        else home.getParentFile().mkdirs();
        AtomicInteger told = new AtomicInteger();
        BroadcastReceiver r = new BroadcastReceiver() {
            @Override public void onReceive(Context c, Intent i) { told.incrementAndGet(); }
        };
        ContextCompat.registerReceiver(rig.app, r, new IntentFilter(Constants.ACTION_RECORDING_COMPLETE), ContextCompat.RECEIVER_NOT_EXPORTED);
        try {
            assertTrue("a file where the folder should be", home.createNewFile());
            pick("TEST nowhere");
            until("it is read", 8000, () -> "TEST nowhere".equals(said("qr_result_text")));
            until("the person is told: " + words("scan_not_kept"), 4000, () -> onScreen(words("scan_not_kept")));
            sleep(800);
            rig.shot("scan_not_kept");
            assertEquals("and the Library is not told of a scan that is not there", 0, told.get());
            until("on the card itself", 2000, () -> words("scan_not_kept").equals(said("qr_result_not_kept")));
            Rect line = HoverRig.settled(part("qr_result_not_kept"));
            assertTrue("inside the card", HoverRig.settled(part("qr_result_container")).contains(line));
            assertFalse("clear of the words", Rect.intersects(line, HoverRig.settled(part("qr_result_text"))));
            ViewGroup row = (ViewGroup) part("qr_result_buttons");
            assertTrue(row.getChildCount() >= 3);
            for (int i = 0; i < row.getChildCount(); i++) assertFalse("clear of button " + i, Rect.intersects(line, HoverRig.settled(row.getChildAt(i))));
            sleep(6000);
            assertEquals("it stays", words("scan_not_kept"), said("qr_result_not_kept"));
        } finally {
            rig.app.unregisterReceiver(r);
            home.delete();
            if (had) assertTrue(aside.renameTo(home));
        }
        tap(part("qr_btn_scan_again"));
        until("the card is gone", 4000, () -> !shown(part("qr_result_container")));
        pick("TEST kept");
        until("the next is read", 8000, () -> "TEST kept".equals(said("qr_result_text")));
        until("and kept", 4000, () -> !fresh_().isEmpty());
        sleep(500);
        assertFalse("the line went with the scan it was about", shown(part("qr_result_not_kept")));
        assertFalse(onScreen(words("scan_not_kept")));
    }
}
