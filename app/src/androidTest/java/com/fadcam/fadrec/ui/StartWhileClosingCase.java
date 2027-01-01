package com.fadcam.fadrec.ui;

import static com.fadcam.fadrec.ui.HoverRig.byId;
import static com.fadcam.fadrec.ui.HoverRig.main;
import static com.fadcam.fadrec.ui.HoverRig.shell;
import static com.fadcam.fadrec.ui.HoverRig.shown;
import static com.fadcam.fadrec.ui.HoverRig.sleep;
import static com.fadcam.fadrec.ui.HoverRig.tap;
import static com.fadcam.fadrec.ui.HoverRig.until;

import android.content.Intent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import com.fadcam.Constants;
import com.fadcam.MainActivity;
import com.fadcam.R;
import com.fadcam.fadrec.MediaProjectionHelper;
import com.fadcam.ui.capture.CaptureChoice;
import com.fadcam.ui.livestrip.LiveJobs;
import com.fadcam.ui.livestrip.LiveStrip;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/** Start pressed in the app while the last take of the screen is still being closed (CAP-startrefused). */
abstract class StartWhileClosingCase extends CameraRoomCase {
    private static final String MODE = "capture_ui_mode";
    private ClosingSlowly take;
    private String kind;

    /** Which recorder. */
    abstract boolean old();

    @Before public void begin() {
        kind = prefs.getCurrentRecordingMode();
        take = new ClosingSlowly(rig.app, old());
    }

    @After public void end() {
        if (rig == null) return;
        shell("input keyevent 224");
        shell("wm dismiss-keyguard");
        CaptureChoice.setClassic(rig.app, false);
        if (kind != null) prefs.setCurrentRecordingMode(kind);
        if (take != null) take.back();
    }

    private String shot(String what) { return "refused_" + what + (old() ? "_old" : "_ours"); }

    /** Stop in the notification, back into the app, Record. */
    @Test public void a_fromCapture() throws Exception {
        prefs.sharedPreferences.edit().putString(MODE, "screen").commit();
        room();
        tap(byId(R.id.capture_record));
        take.filming();
        stopped();
        capture("Capture, left open,");
        if (LiveStrip.JOBS.isLive(LiveJobs.Kind.RECORDING)) take.wrong("the strip says recording while the film is closed");
        shell("input keyevent 3");
        sleep(1200);
        rig.app.startActivity(rig.app.getPackageManager().getLaunchIntentForPackage(rig.app.getPackageName())
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        until("the app is back", 15_000, () -> main(() -> activity().hasWindowFocus()));
        sleep(1000);
        main(() -> {            // its icon opens the lobby
            activity().switchFragment(0, false);
            return null;
        });
        until("Capture again", 15_000, () -> main(() -> byIdHere(R.id.capture_info) != null) && shown(byId(R.id.capture_record)));
        sleep(1500);
        capture("Capture, come back to,");
        rig.shot(shot("capture"));
        int n = take.starts();
        tap(byId(R.id.capture_record));
        take.arrived(n);
        take.letGo();
        take.filmsAfterwards();
        LiveJobs.Job done = main(() -> LiveStrip.JOBS.lead(android.os.SystemClock.elapsedRealtime()));
        if (done == null || done.kind != LiveJobs.Kind.RECORDING || done.state != LiveJobs.State.DONE) {
            take.wrong("the strip does not say that it is saved");
        }
        take.nothingWrong();
    }

    /** What Capture's page shows while the film is closed. */
    private void capture(String when) {
        if (shown(byId(R.id.capture_pause)) || shown(byId(R.id.capture_time_pill))) take.wrong(when + " shows a running take while the film is closed");
        String was = elapsed();
        sleep(2500);
        if (!was.equals(elapsed())) take.wrong(when + " counts on while the film is closed: " + was + ", then " + elapsed());
    }

    /** The third of the facts under the picture. */
    private static String elapsed() {
        return main(() -> {
            View card = ((ViewGroup) byIdHere(R.id.capture_info)).getChildAt(2);
            return ((TextView) ((ViewGroup) card).getChildAt(1)).getText().toString();
        });
    }

    private static View byIdHere(int id) { return activity().findViewById(id); }

    /** The classic screen recorder's home, with its own Stop. */
    @Test public void b_fromTheClassicHome() throws Exception {
        CaptureChoice.setClassic(rig.app, true);
        prefs.setCurrentRecordingMode(Constants.MODE_FADREC);
        rig.app.startActivity(new Intent(rig.app, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
        until("the app opens", 30_000, () -> byId(R.id.nav_container) != null && byId(R.id.nav_container).hasWindowFocus());
        sleep(3000);
        main(() -> {
            activity().switchFragment(0, false);
            return null;
        });
        until("the classic home", 15_000, () -> shown(byId(R.id.buttonStartStop)));
        sleep(3000);
        tap(byId(R.id.buttonStartStop));
        take.filming();
        take.slow(false);
        tap(byId(R.id.buttonStartStop));
        take.closing();
        sleep(1500);        // it asks how things are 0.9 s after Stop
        take.noticeIsQuiet("while the film is closed");
        rig.shot(shot("classic"));
        String says = main(() -> ((TextView) byIdHere(R.id.buttonStartStop)).getText().toString());
        if (says.equals(rig.app.getString(R.string.button_stop))) take.wrong("the classic home shows Stop while the film is closed");
        int n = take.starts();
        tap(byId(R.id.buttonStartStop));
        take.arrived(n);
        take.letGo();
        take.filmsAfterwards();
        take.nothingWrong();
    }

    private void keptStart() throws Exception {
        take.ask();
        take.filming();
        stopped();
        int n = take.starts();
        take.ask();
        take.arrived(n);
    }

    private void stopped() throws Exception {
        take.slow(false);
        take.noticeStop();
        take.closing();
        take.noticeIsQuiet("while the film is closed");
    }

    /** Stop after the Start: that take is not wanted any more. */
    @Test public void c_stopDropsIt() throws Exception {
        keptStart();
        take.stop();
        sleep(800);
        take.letGo();
        take.nobodyFilms(12, "Stop was pressed after the Start");
        take.nothingWrong();
    }

    /** The phone is locked after the Start, and nobody comes back within the ten seconds. */
    @Test public void d_lockedAndAway() throws Exception {
        keptStart();
        shell("input keyevent 223");
        sleep(1000);
        take.letGo();
        take.nobodyFilms(13, "the phone was locked after the Start");
        if (!take.toldNotRecording()) take.wrong("nobody says that it does not record");
        shell("input keyevent 224");
        shell("wm dismiss-keyguard");
        take.nobodyFilms(5, "the phone was locked after the Start, and opened again too late");
        take.nothingWrong();
    }

    /** The phone is locked after the Start and opened again at once: not filmed while it is locked, and then it films. */
    @Test public void e_lockedAndBack() throws Exception {
        keptStart();
        shell("input keyevent 223");
        sleep(700);
        take.letGo();
        take.whileLocked(1500);
        shell("input keyevent 224");
        shell("wm dismiss-keyguard");
        take.filmsAfterwards();
        take.nothingWrong();
    }

    /** The film takes longer to close than anybody waits: the Start is dropped, and that is said. */
    @Test public void f_tooLong() throws Exception {
        keptStart();
        sleep(12_000);
        if (!take.toldNotRecording()) take.wrong("after 12 s nobody says that it does not record");
        take.noticeIsQuiet("after 12 s of closing");
        take.letGo();
        take.nobodyFilms(8, "the Start was older than ten seconds");
        take.nothingWrong();
    }

    /** Something breaks while stopping: everybody is told that nothing records. */
    @Test public void g_stoppingBreaks() throws Exception {
        MediaProjectionHelper.setStayReady(rig.app, true);      // the screen is handed over first, and that is what breaks
        take.ask();
        take.filming();
        take.told.clear();
        take.slow(true);
        take.noticeStop();
        take.closing();
        sleep(8000);
        if (!take.told.contains("NONE")) take.wrong("stopping broke and nobody was told that nothing records: " + take.told);
        take.nobodyFilms(2, "after stopping broke");
        take.brokeAndKept();
        take.nothingWrong();
    }
}
