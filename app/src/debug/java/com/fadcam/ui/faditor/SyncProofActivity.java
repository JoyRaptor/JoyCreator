package com.fadcam.ui.faditor;

import android.app.Activity;
import android.net.Uri;
import android.os.Bundle;
import android.util.Log;

import com.fadcam.ui.faditor.audio.bus.AudioGroup;
import com.fadcam.ui.faditor.audio.bus.AudioGroups;
import com.fadcam.ui.faditor.audio.fx.AudioFxTypes;
import com.fadcam.ui.faditor.audio.fx.EqBand;
import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.SolidColourFile;
import com.fadcam.ui.faditor.project.ProjectStorage;

import java.io.File;

/**
 * DEBUG BUILDS ONLY (AUD-late). Saves the lip-sync check's projects, all named "TEST sync proof (agent)", made from a film
 * whose white flashes and claps fall on the same instants and from two sound files clapping then too, each on its own note.
 * The queue script exports them and tools/sync_proof_measure.py says how far each clap is from its flash.
 *
 * <pre>am start -n com.fadcam.beta/com.fadcam.ui.faditor.SyncProofActivity -e dir (folder with what tools/sync_proof_measure.py make writes)</pre>
 * logcat SYNCPROOF: "PROJECT name id" for each.
 */
public final class SyncProofActivity extends Activity {
    static final String TAG = "SYNCPROOF", NAME = "TEST sync proof (agent)";
    private static final long LONG = 12_000;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        File dir = new File(String.valueOf(getIntent().getStringExtra("dir")));
        try {
            save("plain", film(dir, 1f));
            save("fast", film(dir, 2f));
            save("trimmed", trimmed(dir));
            FaditorProject p = film(dir, 1f);
            lane(p, dir, "high.wav", "sync-lane-a");
            lane(p, dir, "top.wav", "sync-lane-b");
            AudioGroups groups = p.getTimeline().getAudioGroups();
            AudioGroup g = groups.add("Grouped");
            new EqBand(EqBand.PEAK, true, 200, 3, 1).to(g.getAudioFx().add(AudioFxTypes.EQ), 0);   // a card: the group is mixed first, then again in the film
            groups.route(AudioGroups.laneSource("sync-lane-b"), g.id);
            save("lanes", p);
            save("cuts", cuts(dir, true, "high.wav", "top.mp3"));
            save("splits", cuts(dir, false, "steady500.wav", "steady800.mp3", "steady1300.m4a"));
            Log.i(TAG, "SYNCPROOF READY");
        } catch (Exception e) {
            Log.e(TAG, "FAIL " + e, e);
        }
        finish();
    }

    private FaditorProject film(File dir, float speed) {
        FaditorProject p = new FaditorProject(NAME);
        Clip c = new Clip(Uri.fromFile(new File(dir, "clap.mp4")), LONG);
        c.setSpeedMultiplier(speed);
        p.getTimeline().addClip(c);
        return p;
    }

    /** The same film from 2 s in: what a cut in the middle does to it. */
    private FaditorProject trimmed(File dir) {
        FaditorProject p = film(dir, 1f);
        p.getTimeline().getClip(0).setInPointMs(2_000);
        return p;
    }

    /** Everything cut into short pieces that still lie end to end, as after an afternoon of trimming: nothing may move. */
    private FaditorProject cuts(File dir, boolean withFilm, String... sounds) {
        FaditorProject p = new FaditorProject(NAME);
        for (long at = 0; at < LONG; ) {
            long end = Math.min(LONG, at + 437 + at % 91);
            Clip c = new Clip(Uri.fromFile(new File(dir, "clap.mp4")), LONG);
            c.setInPointMs(at);
            c.setOutPointMs(end);
            if (withFilm) p.getTimeline().addClip(c);
            for (String file : sounds) {
                AudioClip a = new AudioClip(Uri.fromFile(new File(dir, file)), LONG);
                a.setLayerId("sync-" + file);
                a.setInPointMs(at);
                a.setOutPointMs(end);
                a.setOffsetMs(at);
                p.getTimeline().addAudioClip(a);
            }
            at = end;
        }
        if (!withFilm) {
            Clip still = new Clip(SolidColourFile.ensure(getApplication(), 0xFF2F6FDF, 0f), LONG);
            still.setSourceDurationMs(3_600_000L);
            still.setImageClip(true);
            still.setAudioMuted(true);
            p.getTimeline().addClip(still);
        }
        return p;
    }

    private static void lane(FaditorProject p, File dir, String file, String layer) {
        AudioClip a = new AudioClip(Uri.fromFile(new File(dir, file)), LONG);
        a.setLayerId(layer);
        p.getTimeline().addAudioClip(a);
    }

    private void save(String what, FaditorProject p) {
        Log.i(TAG, new ProjectStorage(getApplication()).save(p) ? "PROJECT " + what + " " + p.getId() : "FAIL could not save " + what);
    }
}
