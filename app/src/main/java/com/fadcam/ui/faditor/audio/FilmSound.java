package com.fadcam.ui.faditor.audio;

import android.content.Context;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.faditor.audio.bus.AudioGroups;
import com.fadcam.ui.faditor.compositor.LayerPreviewController;
import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.Timeline;
import com.fadcam.vislab.audio.SoundTurn;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * STU-soundtaken: Studio's turn at the phone's sound. A film that can be heard takes it as it begins, so another app's music ends; a
 * call or another app pauses the film, and it does not begin again by itself. A short tone over it changes nothing. Main thread.
 */
public final class FilmSound {

    /** The film in the editor. */
    public interface Film {
        /** It plays, loads to play on, or is about to start. */
        boolean isOn();

        /** A voice is being recorded: nothing here may stop that. */
        boolean recordsVoice();

        @Nullable Timeline timeline();

        /** This file is known to have no sound. Not asked yet: false. It answers at once. */
        boolean isSilent(@NonNull Uri file);

        /** As the play button pauses. */
        void pause();
    }

    /** At rest for this long, others may have the sound. */
    private static final long REST_MS = 1000;
    /** Files that were never asked whether they hold a sound get this long to answer. No answer counts as a sound. */
    private static final long ASK_MS = 500;

    private final Film film;
    private final SoundTurn turn;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Set<Uri> asked = new HashSet<>();
    private boolean plays, asking;

    /** Not in a gap between two clips, where the player says "not playing" too. */
    private final Runnable give = new Runnable() {
        @Override public void run() {
            if (film.isOn()) handler.postDelayed(this, REST_MS);
            else turn.give();
        }
    };

    private final Runnable take = this::take;

    public FilmSound(@NonNull Context c, @NonNull Film film) {
        this.film = film;
        turn = new SoundTurn(c, new SoundTurn.Listener() {
            @Override public void hush(boolean on) { if (on && !asking) film.pause(); }
            @Override public void lost() { film.pause(); }
        });
    }

    /** The play button's own state changed. */
    public void plays(boolean now) {
        if (now == plays || film.recordsVoice()) return;
        plays = now;
        handler.removeCallbacks(give);
        handler.removeCallbacks(take);
        Timeline t = film.timeline();
        if (!now) handler.postDelayed(give, REST_MS);
        else if (t != null && (ask(t.getClips()) | ask(t.getOverlayClips()))) handler.postDelayed(take, ASK_MS);
        else take();
    }

    /** True when one of these files is asked for the first time. */
    private boolean ask(List<Clip> clips) {
        boolean first = false;
        for (Clip c : clips) {
            if (c.isImageClip() || c.isGeneratedSlide() || !asked.add(c.getSourceUri())) continue;
            film.isSilent(c.getSourceUri());
            first = true;
        }
        return first;
    }

    private void take() {
        Timeline t = film.timeline();
        if (t == null || !heard(t)) {      // looked at again while it plays: a clip may be unmuted, from any of a dozen places
            if (plays) handler.postDelayed(take, REST_MS);
            return;
        }
        asking = true;      // play was pressed during a call: it plays
        turn.take();
        asking = false;
    }

    /** The sound goes back at once: Studio is left, or a voice is recorded, which nothing Studio asked for may stop. */
    public void giveNow() {
        plays = false;
        handler.removeCallbacks(give);
        handler.removeCallbacks(take);
        turn.give();
    }

    /** Something in it can be heard: not muted, nor its row, nor turned to nothing, nor a file without a sound. */
    private boolean heard(@NonNull Timeline t) {
        AudioGroups groups = t.getAudioGroups();
        for (AudioClip a : t.getAudioClips()) {
            if (!a.isMuted() && (a.hasVolumeKeyframes() || a.getVolumeLevel() > 0) && !LayerPreviewController.isAudioClipTrackMuted(t, a)
                    && groups.gainFor(AudioGroups.laneSource(a.getLayerId())) > 0) return true;
        }
        if (groups.gainFor(AudioGroups.FILM) <= 0) return false;
        for (Clip c : t.getClips()) if (heard(t, c)) return true;
        for (Clip c : t.getOverlayClips()) if (c.isOverlayAudioEnabled() && heard(t, c)) return true;
        return false;
    }

    private boolean heard(Timeline t, Clip c) {
        return !c.isImageClip() && !c.isGeneratedSlide() && !c.isAudioMuted() && (c.hasVolumeKeyframes() || c.getVolumeLevel() > 0)
                && !LayerPreviewController.isVideoClipTrackMuted(t, c) && !film.isSilent(c.getSourceUri());
    }
}
