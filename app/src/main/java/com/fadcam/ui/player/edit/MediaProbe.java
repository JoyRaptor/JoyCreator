package com.fadcam.ui.player.edit;

import android.content.Context;
import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.arthenica.ffmpegkit.FFmpegKitConfig;
import com.arthenica.ffmpegkit.FFprobeKit;
import com.arthenica.ffmpegkit.MediaInformation;
import com.arthenica.ffmpegkit.MediaInformationSession;
import com.arthenica.ffmpegkit.StreamInformation;
import com.fadcam.FLog;

import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Reads {@link MediaFacts} for a player-toolkit edit with FFprobe (the same FFmpeg build that makes the copy), with
 * the phone's rotation applied to the picture size. Worker thread.
 */
final class MediaProbe {

    private static final String TAG = "MediaProbe";

    private MediaProbe() {}

    /** FFmpeg's name for a file: its path, or a {@code saf:} link for a content link. */
    @NonNull
    static String input(@NonNull Context app, @NonNull Uri uri) {
        if ("file".equals(uri.getScheme()) && uri.getPath() != null) return uri.getPath();
        return FFmpegKitConfig.getSafParameterForRead(app, uri);
    }

    @Nullable
    static MediaFacts read(@NonNull String input, @Nullable String fileName, long knownBytes) {
        MediaInformationSession s = FFprobeKit.getMediaInformation(input);
        MediaInformation info = s == null ? null : s.getMediaInformation();
        if (info == null) {
            FLog.w(TAG, "no media information for " + fileName);
            return null;
        }
        long durMs = Math.round(num(info.getDuration()) * 1000.0);
        long size = (long) num(info.getSize());
        if (size <= 0) size = knownBytes;
        int w = 0, h = 0;
        double fps = 0;
        boolean video = false, audio = false;
        long vbr = 0;
        String acodec = "";
        for (StreamInformation st : info.getStreams()) {
            String type = st.getType();
            if ("video".equals(type) && !video && !isCoverPicture(st)) {
                video = true;
                w = st.getWidth() != null ? st.getWidth().intValue() : 0;
                h = st.getHeight() != null ? st.getHeight().intValue() : 0;
                fps = rate(st.getAverageFrameRate());
                if (fps <= 0) fps = rate(st.getRealFrameRate());
                vbr = (long) num(st.getBitrate());
                int turn = Math.abs(rotation(st)) % 180;
                if (turn == 90) { int t = w; w = h; h = t; }
            } else if ("audio".equals(type) && !audio) {
                audio = true;
                acodec = st.getCodec() != null ? st.getCodec() : "";
            }
        }
        String ext = "";
        if (fileName != null && fileName.lastIndexOf('.') > 0) ext = fileName.substring(fileName.lastIndexOf('.') + 1);
        MediaFacts f = new MediaFacts(durMs, w, h, fps, video, audio, vbr, acodec, size, ext);
        FLog.i(TAG, "facts: " + f);
        return f;
    }

    /** An MP3's album art shows up as a one-frame "video": that is not a picture to edit. */
    private static boolean isCoverPicture(StreamInformation st) {
        try {
            JSONObject disp = st.getAllProperties().optJSONObject("disposition");
            return disp != null && disp.optInt("attached_pic", 0) == 1;
        } catch (Exception e) {
            return false;
        }
    }

    /** Degrees the phone asked the picture to be turned (its side data, or the older "rotate" tag). */
    static int rotation(StreamInformation st) {
        try {
            JSONObject all = st.getAllProperties();
            JSONArray side = all == null ? null : all.optJSONArray("side_data_list");
            if (side != null) {
                for (int i = 0; i < side.length(); i++) {
                    JSONObject o = side.optJSONObject(i);
                    if (o != null && o.has("rotation")) return (int) Math.round(o.optDouble("rotation", 0));
                }
            }
            JSONObject tags = st.getTags();
            if (tags != null && tags.has("rotate")) return Integer.parseInt(tags.optString("rotate", "0").trim());
        } catch (Exception e) {
            FLog.w(TAG, "rotation not read", e);
        }
        return 0;
    }

    private static double rate(@Nullable String r) {
        if (r == null || r.isEmpty()) return 0;
        try {
            int slash = r.indexOf('/');
            if (slash < 0) return Double.parseDouble(r);
            double d = Double.parseDouble(r.substring(slash + 1));
            return d == 0 ? 0 : Double.parseDouble(r.substring(0, slash)) / d;
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static double num(@Nullable String s) {
        if (s == null) return 0;
        try { return Double.parseDouble(s.trim()); } catch (NumberFormatException e) { return 0; }
    }
}
