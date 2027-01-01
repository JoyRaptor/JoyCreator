package com.fadcam.ui.studio.templates;

import android.content.Context;
import android.media.MediaMetadataRetriever;
import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.annotation.WorkerThread;

import com.fadcam.FLog;
import com.fadcam.ui.faditor.compositor.lane.StudioLayerOrder;
import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.model.Timeline;
import com.fadcam.ui.faditor.model.Transition;
import com.fadcam.ui.faditor.model.WaveformOverlayInstance;
import com.fadcam.ui.faditor.project.ProjectStorage;

import java.io.File;
import java.util.Map;

/**
 * Makes a new, ordinary Studio project from a {@link TemplatePlan} (P095), the way {@code DemoProject} makes the demo:
 * a project through {@link StudioLayerOrder#newProject}, the stand-ins copied into its own {@code assets/} folder
 * ({@link TemplateCopier}), the person's picks linked as "New project from clips" links them, clips, a blend at each
 * join, fades, text boxes, the song and a visualiser built with Studio's own model classes, then one save. No save
 * code is special to it; after this the project is like any other. A project that fails part way is deleted.
 */
public final class TemplateMaker {

    private static final String TAG = "TemplateMaker";
    /** How far a still may be stretched by its trim handle (Studio's own bound for stills). */
    private static final long STILL_MAX_MS = 60 * 60 * 1000L;
    /** A stretched cover never runs longer than this, whatever the song. */
    private static final long STRETCH_MAX_MS = 10 * 60 * 1000L;
    /** The classic visualiser style, under a VisLab look (Studio keeps it as the fallback). */
    private static final String CLASSIC_STYLE = "spectrum_mirror";

    private TemplateMaker() {}

    /** Makes the project; its id. Throws (after deleting the half-made project) when it cannot. */
    @WorkerThread
    @NonNull
    public static String make(@NonNull Context app, @NonNull TemplatePlan plan, @NonNull TemplateCopier.Home home,
                              @NonNull String projectName) throws Exception {
        ProjectStorage storage = new ProjectStorage(app);
        FaditorProject p = StudioLayerOrder.newProject(app, storage.uniqueName(projectName));
        p.setCanvasPreset(plan.template.canvasKey());
        if (!storage.save(p)) throw new IllegalStateException("project not saved");
        String id = p.getId();
        try {
            File dir = storage.projectDir(id);
            TemplateCopier.copyInto(plan, home, dir);
            File assets = new File(dir, TemplatePlan.ASSETS);
            Timeline tl = p.getTimeline();

            // The song first: a stretched cover takes its length from it.
            AudioClip song = null;
            long songMs = 0;
            if (plan.song != null) {
                Uri u = uriOf(plan.song.media, assets);
                songMs = lengthOf(app, u);
                if (songMs <= 0) throw new IllegalStateException("song unreadable");
                song = new AudioClip(u, songMs);
                song.setLabel(plan.song.label);
                song.setFadeInMs(plan.song.fadeInMs);
                song.setFadeOutMs(plan.song.fadeOutMs);
            }

            for (int i = 0; i < plan.track.size(); i++) {
                TemplatePlan.Clip c = plan.track.get(i);
                Uri u = uriOf(c.media, assets);
                Clip clip;
                if (c.still) {
                    long ms = c.stillMs;
                    boolean last = i == plan.track.size() - 1;
                    if (last && song != null && plan.template.music.stretch) {
                        ms = Math.max(ms, Math.min(STRETCH_MAX_MS, songMs - startOfLast(plan, i)));
                    }
                    ms = Math.max(100L, ms);
                    com.fadcam.ui.faditor.util.GifFilm.Made gif = com.fadcam.ui.faditor.util.GifFilm.of(app, u, assets, ms, null, null);
                    if (gif != null && gif.moves()) {   // as long as the template gives it: cut there, or held on its last picture
                        clip = gif.clip(u);
                        if (gif.ms > ms) {
                            clip.setOutPointMs(ms);
                        } else if (gif.ms < ms) {
                            clip.setLoopMode(Clip.LOOP_MODE_STILL);
                            clip.setLoopAfterMs(ms - gif.ms);
                        }
                    } else {
                        clip = new Clip(gif != null ? Uri.fromFile(gif.file) : u, ms);
                        clip.setSourceDurationMs(Math.max(STILL_MAX_MS, ms));
                        clip.setImageClip(true);
                        clip.setAudioMuted(true);
                    }
                } else {
                    long ms = lengthOf(app, u);
                    if (ms <= 0) throw new IllegalStateException("video unreadable: " + c.slot);
                    clip = new Clip(u, ms);
                }
                clip.setDisplayName(c.label);
                tl.addClip(clip);
            }

            // A blend at every join (a new blend moves the later clips, as Studio's own Add does).
            TemplateSpec.Blend b = plan.template.between;
            if (b != null && tl.getClipCount() > 1) {
                Map<String, Long> before = tl.beginStructural();
                try {
                    for (int i = 1; i < tl.getClipCount(); i++) {
                        tl.addTransition(new Transition(Transition.Type.valueOf(b.type), b.ms, i, 0f));
                    }
                } finally {
                    tl.endStructural(before);
                }
            }
            if (tl.getClipCount() > 0) {
                if (plan.template.fadeInMs > 0) tl.getClip(0).setMasterFadeInMs(plan.template.fadeInMs);
                if (plan.template.fadeOutMs > 0) tl.getClip(tl.getClipCount() - 1).setMasterFadeOutMs(plan.template.fadeOutMs);
            }
            long total = tl.getTotalDurationMs();

            if (song != null) {
                song.setOutPointMs(Math.min(songMs, total));
                tl.addAudioClip(song);
                TemplateSpec.Visualizer v = plan.template.visualizer;
                if (v != null) {
                    WaveformOverlayInstance wo = new WaveformOverlayInstance(CLASSIC_STYLE);
                    wo.setAudioSourceRef(song.getId());
                    wo.setTimeRange(0, song.getTrimmedDurationMs());
                    wo.setCenter(v.x, v.y);
                    wo.setSize(v.w, v.h);
                    if (v.look != null) wo.setVisLook(v.look);
                    tl.addWaveformOverlay(wo);
                }
            }

            for (TemplatePlan.Words w : plan.words) {
                TemplateSpec.Text x = w.spec;
                TextOverlayItem item = new TextOverlayItem(w.text, x.color, x.x, x.y, x.size, 0f);
                item.setBold(x.bold);
                if (x.box != 0) item.setBackgroundColorInt(x.box);
                item.setTextAlign(x.align);
                long from = Math.min(x.fromMs, Math.max(0, total - 100));
                long to = x.toMs < 0 ? total : Math.min(x.toMs, total);
                item.setTimeRange(from, Math.max(from + 100, to));
                tl.addTextOverlay(item);
            }

            if (!storage.save(p)) throw new IllegalStateException("project not saved");
            return id;
        } catch (Exception e) {
            FLog.w(TAG, "template project stopped part way; removing it", e);
            storage.delete(id);
            throw e;
        }
    }

    /** Where the last clip starts if every clip before it keeps its still length (pictures only before a cover). */
    private static long startOfLast(@NonNull TemplatePlan plan, int last) {
        long t = 0;
        for (int i = 0; i < last; i++) t += plan.track.get(i).stillMs;
        return t;
    }

    @NonNull
    private static Uri uriOf(@NonNull TemplatePlan.Media m, @NonNull File assets) {
        return m.standIn() ? Uri.fromFile(new File(assets, m.copied)) : Uri.parse(m.uri);
    }

    /** A video's or a song's length in ms, or -1. */
    static long lengthOf(@NonNull Context c, @NonNull Uri uri) {
        MediaMetadataRetriever r = new MediaMetadataRetriever();
        try {
            if ("file".equals(uri.getScheme()) && uri.getPath() != null) r.setDataSource(uri.getPath());
            else r.setDataSource(c, uri);
            String d = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
            return d == null ? -1 : Long.parseLong(d);
        } catch (Exception e) {
            return -1;
        } finally {
            try { r.release(); } catch (Exception ignored) { }
        }
    }
}
