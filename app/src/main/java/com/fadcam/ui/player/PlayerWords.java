package com.fadcam.ui.player;

import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.media3.common.C;
import androidx.media3.common.TrackSelectionOverride;
import androidx.media3.common.Tracks;
import androidx.media3.exoplayer.ExoPlayer;

import com.fadcam.FLog;
import com.fadcam.R;
import com.fadcam.ui.faditor.transcript.Transcript;
import com.fadcam.ui.faditor.transcript.TranscriptWord;
import com.fadcam.ui.faditor.transcript.TranscriptionEngine;
import com.fadcam.ui.player.edit.CaptionCues;

import org.json.JSONArray;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Captions in the player (PLAY-g4): the film's own subtitles when it carries them, else what is said in it, heard once
 * on this phone by Studio's offline speech engine and kept for the next time. Nothing is written into the film. While
 * it listens the player says how far it is; another tap on the button stops it.
 */
@androidx.annotation.OptIn(markerClass = androidx.media3.common.util.UnstableApi.class)
final class PlayerWords {

    private final PlayerActivity a;
    private final TextView line;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService disk = Executors.newSingleThreadExecutor();
    @Nullable private TranscriptionEngine engine;
    @Nullable private List<CaptionCues.Cue> cues;
    @Nullable private Uri heard;
    private boolean on;
    private int run;

    PlayerWords(@NonNull PlayerActivity a, @NonNull TextView line) {
        this.a = a;
        this.line = line;
    }

    boolean on() { return on; }

    /** @param say false when it only comes back with a new film: nothing is listened to unasked then */
    void set(boolean on, boolean say) {
        this.on = on;
        run++;
        if (engine != null) { engine.shutdown(); engine = null; }
        line.setVisibility(View.GONE);
        if (!own(on) && on) find(say);
    }

    /** What plays is another file: its words are others. */
    void moved() {
        cues = null;
        heard = null;
        if (on || PlayerLook.on(a, LookPart.CAPTIONS)) set(true, false);
        else own(false);
    }

    /** The tracks are known: a film with its own subtitles shows those. */
    void tracks() {
        if (cues != null || engine != null || !(on || PlayerLook.on(a, LookPart.CAPTIONS)) || !own(true)) return;
        on = true;
        a.keys().dress();
    }

    /** The film's own subtitles on or off; false when it has none. */
    private boolean own(boolean show) {
        ExoPlayer p = a.player();
        if (p == null) return false;
        Tracks.Group words = null;
        for (Tracks.Group g : p.getCurrentTracks().getGroups()) if (g.getType() == C.TRACK_TYPE_TEXT && g.isSupported() && words == null) words = g;
        androidx.media3.common.TrackSelectionParameters.Builder b = p.getTrackSelectionParameters().buildUpon()
                .clearOverridesOfType(C.TRACK_TYPE_TEXT).setTrackTypeDisabled(C.TRACK_TYPE_TEXT, !show);
        if (show && words != null) b.setOverrideForType(new TrackSelectionOverride(words.getMediaTrackGroup(), 0));
        p.setTrackSelectionParameters(b.build());
        return words != null;
    }

    private void find(boolean say) {
        final Uri film = a.playing();
        if (film.equals(heard) && cues != null) return;
        final int mine = run;
        final File kept = kept(film);
        disk.execute(() -> {
            List<CaptionCues.Word> w = read(kept);
            main.post(() -> {
                if (mine != run) return;
                if (w != null) show(film, w);
                else if (say) listen(film, kept, mine);
                else { on = false; a.keys().dress(); }           // not heard yet: one tap on the button does it
            });
        });
    }

    private void listen(Uri film, File kept, int mine) {
        engine = new TranscriptionEngine(a.getApplicationContext());
        TranscriptionEngine.ModelType model = engine.anyReadyModel();
        if (model == null) model = TranscriptionEngine.ModelType.FAST;
        a.say(a.getString(R.string.player_words_listening), 2500L);
        FLog.i("PlayerWords", "listens with " + model);
        engine.transcribe(film, 0, a.playingFileMs(), model, new TranscriptionEngine.Callback() {
            private int told = -10;

            @Override public void onProgress(@NonNull String status, float fraction) {
                int percent = Math.round(fraction * 100);
                main.post(() -> {
                    if (mine != run || percent < told + 5) return;
                    told = percent;
                    a.say(a.getString(R.string.player_words_listening_percent, percent), 2500L);
                });
            }

            @Override public void onResult(@NonNull Transcript t) {
                List<CaptionCues.Word> w = new ArrayList<>();
                for (TranscriptWord k : t.words) w.add(new CaptionCues.Word(k.text, k.startMs / 1000.0, k.endMs / 1000.0));
                write(kept, w);
                main.post(() -> {
                    if (mine != run) return;
                    done();
                    show(film, w);
                    a.say(a.getString(w.isEmpty() ? R.string.player_words_none : R.string.player_words_ready), 1600L);
                });
            }

            @Override public void onError(@NonNull String message) {
                FLog.w("PlayerWords", "not heard: " + message);
                main.post(() -> {
                    if (mine != run) return;
                    done();
                    a.say(a.getString(R.string.player_words_failed), 3000L);
                    a.keys().captionsOff();
                });
            }
        });
    }

    private void done() {
        if (engine != null) engine.shutdown();
        engine = null;
    }

    private void show(Uri film, List<CaptionCues.Word> w) {
        heard = film;
        cues = CaptionCues.of(w);
        at(a.playingAtMs());
    }

    /** The line for this moment of the file that plays. */
    void at(long ms) {
        String now = null;
        if (on && cues != null) {
            double s = ms / 1000.0;
            int lo = 0, hi = cues.size() - 1;
            while (lo <= hi) {
                int m = (lo + hi) >>> 1;
                CaptionCues.Cue c = cues.get(m);
                if (s < c.start) hi = m - 1;
                else if (s >= c.end) lo = m + 1;
                else { now = c.text; break; }
            }
        }
        if (now == null) { if (line.getVisibility() == View.VISIBLE) line.setVisibility(View.GONE); return; }
        if (!now.contentEquals(line.getText())) line.setText(now);
        if (line.getVisibility() != View.VISIBLE) line.setVisibility(View.VISIBLE);
    }

    void close() {
        run++;
        if (engine != null) engine.shutdown();
        engine = null;
        disk.shutdown();
        ExoPlayer p = a.player();                     // shared with the other players: as they expect it
        if (p != null) p.setTrackSelectionParameters(p.getTrackSelectionParameters().buildUpon()
                .clearOverridesOfType(C.TRACK_TYPE_TEXT).setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false).build());
    }

    // ── kept words ───────────────────────────────────────────────────────────

    private File kept(Uri film) {
        File dir = new File(a.getCacheDir(), "player_words");
        String of = film + "|" + ("file".equals(film.getScheme()) && film.getPath() != null ? new File(film.getPath()).lastModified() : 0);
        return new File(dir, java.util.UUID.nameUUIDFromBytes(of.getBytes(StandardCharsets.UTF_8)) + ".json");
    }

    @Nullable private static List<CaptionCues.Word> read(File f) {
        if (!f.isFile()) return null;
        try (java.io.FileInputStream in = new java.io.FileInputStream(f)) {
            java.io.ByteArrayOutputStream all = new java.io.ByteArrayOutputStream();
            byte[] b = new byte[8192];
            for (int n; (n = in.read(b)) > 0; ) all.write(b, 0, n);
            JSONArray j = new JSONArray(new String(all.toByteArray(), StandardCharsets.UTF_8));
            List<CaptionCues.Word> w = new ArrayList<>();
            for (int i = 0; i + 2 < j.length(); i += 3) w.add(new CaptionCues.Word(j.getString(i), j.getDouble(i + 1), j.getDouble(i + 2)));
            return w;
        } catch (Exception e) {
            return null;
        }
    }

    private static void write(File f, List<CaptionCues.Word> w) {
        JSONArray j = new JSONArray();
        try {
            for (CaptionCues.Word k : w) j.put(k.text).put(k.start).put(k.end);
            File dir = f.getParentFile();
            if (dir != null && !dir.isDirectory() && !dir.mkdirs()) return;
            try (java.io.FileOutputStream out = new java.io.FileOutputStream(f)) { out.write(j.toString().getBytes(StandardCharsets.UTF_8)); }
        } catch (Exception e) {
            FLog.w("PlayerWords", "words not kept: " + e);
        }
    }
}
