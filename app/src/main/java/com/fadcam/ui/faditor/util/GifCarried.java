package com.fadcam.ui.faditor.util;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.FLog;
import com.fadcam.ui.faditor.keyframe.KeyframeSet;
import com.fadcam.ui.faditor.keyframe.KeyframeTrack;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.Timeline;
import com.fadcam.ui.faditor.model.Transition;
import com.fadcam.ui.faditor.project.ProjectStorage;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/** Whether a GIF on the film's track has nothing that a sprite is not KNOWN to carry ({@link GifLift}): it is read as it would be saved. */
final class GifCarried {
    private static final String TAG = "GifLift";

    /** Carried along, or nothing to a film without sound. All else must be as it is on a new clip. */
    private static final Set<String> CARRIED = new HashSet<>(Arrays.asList("id", "sourceUri", "gif", "inPointMs", "outPointMs", "sourceDurationMs",
            "speedMultiplier", "overlayTransform", "name", "displayName", "objHidden", "objLocked",
            "audioMuted", "volumeLevel", "overlayAudioEnabled", "pitchCompensation"));
    /** Of captions that are not shown. */
    private static final Set<String> CAPTIONS = new HashSet<>(Arrays.asList("captionStyleId", "captionCenterX", "captionCenterY", "captionSizeFraction"));
    private static final Set<String> MOVES = new HashSet<>(Arrays.asList(KeyframeSet.X, KeyframeSet.Y, KeyframeSet.SCALE, KeyframeSet.ROTATION, KeyframeSet.OPACITY));

    private GifCarried() { }

    static boolean is(@NonNull FaditorProject p, int index, @NonNull JsonElement saved, @NonNull ProjectStorage storage) {
        Timeline t = p.getTimeline();
        Clip clip = t.getClip(index);
        for (Transition tr : t.getTransitions()) if (tr.clipIndex == index || tr.clipIndex == index - 1) return not("a transition");
        int named = named(saved, clip.getId());
        if (named > 1) return not("it is named " + named + " times");   // something else is tied to it
        FaditorProject empty = com.fadcam.ui.faditor.compositor.lane.StudioLayerOrder.roomFilm("plain");   // saved nowhere: only to see a new clip as it is written
        Clip plain = new Clip(clip.getSourceUri(), clip.getSourceDurationMs());
        empty.getTimeline().addClip(plain);
        JsonObject is = find(saved, clip.getId()), none = find(JsonParser.parseString(storage.toCompactJson(empty)), plain.getId());
        if (is == null || none == null) return not("it is not in the saved project");
        Set<String> keys = new HashSet<>(is.keySet());
        keys.addAll(none.keySet());
        for (String k : keys) {
            if (CARRIED.contains(k) || CAPTIONS.contains(k) && !clip.isCaptionsEnabled()) continue;
            if (is.has(k) && is.get(k).equals(none.get(k))) continue;
            return not(k);
        }
        KeyframeSet moves = clip.getOverlayTransform();
        if (moves != null) for (KeyframeTrack m : moves.tracks()) if (!m.isEmpty() && !MOVES.contains(m.property)) return not("moves of " + m.property);
        return true;
    }

    private static boolean not(String why) {
        FLog.i(TAG, "a GIF stays a film on its layer: " + why);
        return false;
    }

    /** What the saved list of rows says of a clip that only lies there: the clip itself is saved in another place. */
    private static boolean onlyLiesThere(JsonObject row, String clip) {
        if (!row.has("payloadId") || !clip.equals(row.get("payloadId").getAsString())) return false;
        for (Map.Entry<String, JsonElement> e : row.entrySet()) {
            String is = e.getValue().isJsonPrimitive() ? e.getValue().getAsString() : null;
            switch (e.getKey()) {
                case "timelineStartMs": case "payloadId": continue;
                case "id": if (clip.equals(is)) continue; return false;
                case "payloadKind": if ("clip".equals(is)) continue; return false;
                case "zHint": if ("0".equals(is)) continue; return false;
                case "blendMode": if ("NORMAL".equals(is)) continue; return false;
                default: return false;
            }
        }
        return true;
    }

    /** The clip as it is saved. */
    @Nullable
    static JsonObject find(JsonElement in, String clip) {
        if (in.isJsonObject()) {
            JsonObject o = in.getAsJsonObject();
            if (o.has("sourceUri") && o.has("inPointMs") && o.has("id") && clip.equals(o.get("id").getAsString())) return o;
            for (Map.Entry<String, JsonElement> e : o.entrySet()) {
                JsonObject found = find(e.getValue(), clip);
                if (found != null) return found;
            }
        } else if (in.isJsonArray()) {
            for (JsonElement e : in.getAsJsonArray()) {
                JsonObject found = find(e, clip);
                if (found != null) return found;
            }
        }
        return null;
    }

    /** How often a clip is named in the project; what rides on it does not count, the move itself hands that to the film under it. */
    private static int named(JsonElement in, String clip) {
        int n = 0;
        if (in.isJsonObject()) {
            if (onlyLiesThere(in.getAsJsonObject(), clip)) return 0;
            for (Map.Entry<String, JsonElement> e : in.getAsJsonObject().entrySet()) if (!"hostClipId".equals(e.getKey())) n += named(e.getValue(), clip);
        } else if (in.isJsonArray()) {
            JsonArray all = in.getAsJsonArray();
            for (JsonElement e : all) n += named(e, clip);
        } else if (in.isJsonPrimitive() && clip.equals(in.getAsString())) {
            n = 1;
        }
        return n;
    }
}
