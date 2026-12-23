package com.fadcam.ui.lobby.hero;

import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.graphics.Bitmap;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.BuildConfig;

import java.io.File;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

/**
 * Where a room's demo clip is ({@link HeroDemo}), and its first picture. In a debug build a file of the same name in
 * {@code Android/data/<app>/files/lobby_demos/} wins, so a clip can be tried on a phone without building the app.
 */
public final class HeroDemoFiles {

    /** The clips the app carries, read once. */
    @Nullable private static Set<String> carried;

    private HeroDemoFiles() {}

    /** The room's clip, or null when there is none yet. */
    @Nullable
    public static Uri clipOf(@NonNull Context c, @NonNull HeroDemo.Room room) {
        String name = HeroDemo.fileFor(room);
        if (BuildConfig.DEBUG) {
            File mine = new File(c.getExternalFilesDir(HeroDemo.DIR), name);
            if (mine.isFile() && mine.length() > 0) return Uri.fromFile(mine);
        }
        return carried(c).contains(name) ? Uri.parse("asset:///" + HeroDemo.DIR + "/" + name) : null;
    }

    @NonNull
    private static synchronized Set<String> carried(@NonNull Context c) {
        if (carried == null) {
            try {
                String[] names = c.getAssets().list(HeroDemo.DIR);
                carried = names == null ? Collections.emptySet() : new HashSet<>(Arrays.asList(names));
            } catch (java.io.IOException e) {
                carried = Collections.emptySet();
            }
        }
        return carried;
    }

    /** The clip's first picture, or null when the file can't be read. Off the main thread. */
    @Nullable
    public static Bitmap firstPicture(@NonNull Context c, @NonNull Uri clip) {
        MediaMetadataRetriever r = new MediaMetadataRetriever();
        try {
            if ("asset".equals(clip.getScheme())) {
                try (AssetFileDescriptor f = c.getAssets().openFd(clip.getPath().substring(1))) {
                    r.setDataSource(f.getFileDescriptor(), f.getStartOffset(), f.getLength());
                    return r.getFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
                }
            }
            r.setDataSource(clip.getPath());
            return r.getFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
        } catch (Exception | OutOfMemoryError e) {
            Log.w("HeroDemo", "no first picture in " + clip, e);
            return null;
        } finally {
            try { r.release(); } catch (Exception ignored) { }
        }
    }
}
