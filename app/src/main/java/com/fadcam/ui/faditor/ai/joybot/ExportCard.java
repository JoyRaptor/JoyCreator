package com.fadcam.ui.faditor.ai.joybot;

import android.content.Context;
import android.content.Intent;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;

import com.fadcam.ui.faditor.compositor.lane.StudioLayerOrder;
import com.fadcam.ui.faditor.export.ExportService;
import com.fadcam.ui.faditor.export.ExportSheetParts;
import com.fadcam.ui.faditor.export.SoundFile;
import com.fadcam.ui.faditor.export.StemLanes;
import com.fadcam.ui.faditor.export.StemPlan;
import com.fadcam.ui.faditor.model.ExportSettings;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.project.ProjectStorage;

import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Joybot's export card (R-ST8): what it says, and the exports its button starts. The same service, extras and file names as
 * the Studio's export sheet. The choices go on the copy that is exported; the project keeps its own.
 */
public final class ExportCard {
    private ExportCard() { }

    public static final String VIDEO = "VIDEO", SOUND = "SOUND", STEMS = "SEPARATE_SOUNDS", FRAME = "FRAME";

    /** What comes out, then every choice that isn't the usual one. */
    @NonNull
    public static String line(@NonNull JSONObject o) {
        String what = o.optString("what", VIDEO), loud = o.optString("loudness", "OFF"), name = o.optString("name");
        List<String> l = new ArrayList<>();
        if (SOUND.equals(what)) {
            SoundFile f = SoundFile.of(o.optString("soundFile", "m4a"));
            l.add("Only the sound, " + (f == null ? "M4A" : f.kind.name()));
            if (f != null && f.podcast) l.add("Loudness for podcast");
        } else if (STEMS.equals(what)) {
            int n = o.optInt("files");
            l.add("Separate sounds, " + n + (n == 1 ? " file" : " files"));
        } else {
            if (FRAME.equals(what)) l.add("One frame at " + clock(o.optLong("frameMs")) + (o.optBoolean("jpeg") ? ", JPG" : ", PNG"));
            l.add(o.optString("resolution", "Original"));
            if (VIDEO.equals(what)) {
                String q = o.optString("quality", "HIGH");
                l.add("LOW".equals(q) ? "Low quality" : "MEDIUM".equals(q) ? "Medium quality" : "High quality");
            }
        }
        if (VIDEO.equals(what) || SOUND.equals(what)) {
            l.add(o.has("fromMs") ? clock(o.optLong("fromMs")) + "–" + clock(o.optLong("toMs")) : VIDEO.equals(what) ? "full video" : "all of it");
            if (o.optBoolean("cleanAudio")) l.add("Clean audio");
            if (o.optBoolean("surround")) l.add("5.1 sound");
            if (!"OFF".equals(loud)) l.add("Loudness for " + ("YOUTUBE".equals(loud) ? "YouTube" : "TIKTOK".equals(loud) ? "TikTok" : loud.toLowerCase(Locale.US)));
        }
        return String.join(" · ", l) + (name.isEmpty() ? "" : "\nCalled \"" + name + "\"");
    }

    @NonNull
    public static String title(@NonNull JSONObject o) {
        String what = o.optString("what", VIDEO);
        return SOUND.equals(what) ? "Export the sound?" : STEMS.equals(what) ? "Export each sound?" : FRAME.equals(what) ? "Save this frame?" : "Export the video?";
    }

    private static String clock(long ms) { return String.format(Locale.US, "%d:%02d", ms / 60000, ms / 1000 % 60); }

    /** Writes the project's snapshot(s) and makes the export(s) to start: one, or one for each separate sound. */
    @WorkerThread
    @NonNull
    public static List<Intent> jobs(@NonNull Context c, @NonNull ProjectStorage st, @NonNull FaditorProject p, @NonNull JSONObject o) throws Exception {
        String what = o.optString("what", VIDEO), name = o.optString("name"), resolution = o.optString("resolution", "Original");
        ExportSettings es = p.getExportSettings();
        es.setResolution("1080p".equals(resolution) ? ExportSettings.Resolution.FHD_1080P : "720p".equals(resolution) ? ExportSettings.Resolution.HD_720P
                : "480p".equals(resolution) ? ExportSettings.Resolution.SD_480P : ExportSettings.Resolution.ORIGINAL);
        es.setQuality(ExportSettings.Quality.valueOf(o.optString("quality", "HIGH")));
        es.setCleanAudio(o.optBoolean("cleanAudio"));
        es.setSurround51(o.optBoolean("surround"));
        if (!name.isEmpty()) es.setOutputFileName(ExportSheetParts.sanitizeName(name, "Export"));

        List<Intent> out = new ArrayList<>();
        List<File> written = new ArrayList<>();
        try {
            if (STEMS.equals(what)) {
                List<StemPlan.Stem> stems = StemLanes.plan(c, p, name.isEmpty() ? p.getName() : name);
                if (stems.isEmpty()) throw new IOException("There's no added sound to split off any more.");
                for (StemPlan.Stem s : stems) {
                    Intent i = start(c, st, p, written, true, s.fileName);
                    i.putExtra(ExportService.EXTRA_STEM_KEY, s.key);
                    i.putExtra(ExportService.EXTRA_STEM_LENGTH_MS, p.getTimeline().getTotalDurationMs());
                    i.putExtra("extra_loudness_target", "OFF");   // so they add back up to the mix
                    out.add(i);
                }
                return out;
            }
            Intent i = start(c, st, p, written, SOUND.equals(what), es.getOutputFileName());
            String loud = o.optString("loudness", "OFF"), sound = o.optString("soundFile", "m4a");
            if (SOUND.equals(what) && !"m4a".equals(sound)) i.putExtra(ExportService.EXTRA_SOUND_FILE, sound);   // a plain M4A is the sheet's own
            if (FRAME.equals(what)) {
                i.putExtra(ExportService.EXTRA_SINGLE_FRAME, true);
                i.putExtra(ExportService.EXTRA_FRAME_TIME_MS, o.optLong("frameMs"));
                i.putExtra(ExportService.EXTRA_FRAME_JPEG, o.optBoolean("jpeg"));
            } else if (o.has("fromMs") && o.has("toMs")) {
                i.putExtra(ExportService.EXTRA_RANGE_START_MS, o.optLong("fromMs"));
                i.putExtra(ExportService.EXTRA_RANGE_END_MS, o.optLong("toMs"));
            }
            i.putExtra("extra_loudness_target", loud);
            out.add(i);
            return out;
        } catch (Exception e) {
            for (File f : written) f.delete();   // none of them starts
            throw e;
        }
    }

    private static Intent start(Context c, ProjectStorage st, FaditorProject p, List<File> written, boolean soundOnly, @Nullable String file) throws Exception {
        // The snapshot file the Studio writes at export time (ExportService reads it and deletes it).
        File dir = new File(c.getFilesDir(), "faditor");
        if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("There's no room on the phone for the export.");
        File snapshot = new File(dir, "export_snapshot_" + System.currentTimeMillis() + "_" + written.size() + ".json");
        written.add(snapshot);
        try (FileOutputStream o = new FileOutputStream(snapshot)) {
            o.write(com.fadcam.vislab.studio.LooksCarried.into(c, p.getTimeline(), st.toJson(p)).getBytes(StandardCharsets.UTF_8));
        }
        Intent i = new Intent(c, ExportService.class);
        i.setAction(ExportService.ACTION_START_EXPORT);
        i.putExtra(ExportService.EXTRA_PROJECT_SNAPSHOT_PATH, snapshot.getAbsolutePath());
        i.putExtra(ExportService.EXTRA_AUDIO_ONLY, soundOnly);
        if (StudioLayerOrder.enabled(c)) i.putExtra(ExportService.EXTRA_DEBUG_PROJECT_LANE_ORDER, true);
        i.putExtra(ExportService.EXTRA_OUTPUT_FILE_NAME, file);
        return i;
    }
}
