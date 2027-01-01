package com.fadcam.ui.faditor.motion.emu;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.net.Uri;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.looks.StateWalkEndAddedFilmTest;
import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.List;

/**
 * A small video Joybot puts over the film brings its sound, as one added by hand does (STU-botsound): heard in the exported film
 * where it stands. One filmed without sound comes in as silent, as by hand.
 */
@RunWith(AndroidJUnit4.class)
public final class JoybotVideoSoundTest {
    private final Context app = MotionEmu.ins().getTargetContext();

    @Test public void itIsHeard() throws Exception {
        File film = StateWalkEndAddedFilmTest.recorded(clicking(), "TEST bot click");
        try {
            FaditorProject p = silentFilm("heard");
            StateWalkEndAddedFilmTest.joybot(p, "add_media", "file", "TEST bot click", "as", "layer", "atMs", 500);
            Clip small = p.getTimeline().getOverlayClips().get(0);
            MotionEmu.log("Joybot's small video: muted " + small.isAudioMuted() + ", its sound on " + small.isOverlayAudioEnabled());
            assertTrue("it came in muted", !small.isAudioMuted() && small.isOverlayAudioEnabled());
            File out = KeyframesFilmTest.export(app, p);
            List<Long> heard = SoundSpeedExportTest.clicksIn(out);
            out.delete();
            MotionEmu.log("clicks in the exported film at " + heard + ", due at 1500");
            boolean there = false;
            for (long at : heard) there |= Math.abs(at - 1500) <= 80;
            assertTrue("clicks at " + heard + ", none at 1500", there);
        } finally {
            StateWalkEndAddedFilmTest.forget(film);
        }
    }

    @Test public void aSilentOneStaysSilent() throws Exception {
        File film = StateWalkEndAddedFilmTest.recorded(silent(), "TEST bot silent");
        try {
            FaditorProject p = silentFilm("silent");
            StateWalkEndAddedFilmTest.joybot(p, "add_media", "file", "TEST bot silent", "as", "layer", "atMs", 500);
            Clip small = p.getTimeline().getOverlayClips().get(0);
            assertTrue("it has no sound to play", small.isAudioMuted());
            assertFalse("nor is it on", small.isOverlayAudioEnabled());
        } finally {
            StateWalkEndAddedFilmTest.forget(film);
        }
    }

    private File silent() throws Exception {
        File film = new File(app.getCacheDir(), "TEST_botsound_film.mp4");
        if (!film.isFile()) MotionFootageTransitionTest.film(film, 640, 360, 120, true);
        return film;
    }

    private FaditorProject silentFilm(String name) throws Exception {
        FaditorProject p = new FaditorProject("TEST-botsound-" + name);
        Clip c = new Clip(Uri.fromFile(silent()), 4000);
        c.setInPointMs(0);
        c.setOutPointMs(4000);
        p.getTimeline().addClip(c);
        return p;
    }

    /** 4 s of film with a click at 1 s. */
    private File clicking() throws Exception {
        File wav = new File(app.getCacheDir(), "TEST_botsound.wav"), kept = new File(app.getCacheDir(), "TEST_botsound_click.mp4");
        SoundSpeedExportTest.writeClicks(wav, 4000, new long[]{1000});
        FaditorProject p = silentFilm("click");
        AudioClip a = new AudioClip(Uri.fromFile(wav), 4000);
        a.setInPointMs(0);
        a.setOutPointMs(4000);
        p.getTimeline().addAudioClip(a);
        File out = KeyframesFilmTest.export(app, p);
        Files.copy(out.toPath(), kept.toPath(), StandardCopyOption.REPLACE_EXISTING);
        out.delete();
        return kept;
    }
}