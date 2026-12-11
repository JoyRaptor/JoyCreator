package com.fadcam.ui.faditor;

import android.content.Context;
import android.net.Uri;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.SolidColour;
import com.fadcam.ui.faditor.model.SolidColourFile;
import com.fadcam.ui.faditor.project.ProjectStorage;

import java.util.Locale;

/**
 * DEBUG BUILDS ONLY. Phone-queue checks make their own Studio project and remove it afterwards, so they never open or
 * change anyone's work (STU-UNDO-a). Used by RoomDoorActivity:
 *
 * <pre>am start -n com.fadcam.beta/com.fadcam.ui.RoomDoorActivity -e room studio --es seed_test "TEST ... (agent)"</pre>
 * makes a project of that name holding one colour clip (5 s, or {@code --ei seed_ms N} milliseconds) and opens it;
 * <pre>am start -n com.fadcam.beta/com.fadcam.ui.RoomDoorActivity -e room studio-cleanup-test --es project "TEST ... (agent)"</pre>
 * moves every project of exactly that name to Trash. Both refuse a name that does not start with TEST.
 */
public final class StudioTestSeed {
    private static final String TAG = "StudioTestSeed";

    private StudioTestSeed() {}

    static boolean isTestName(@Nullable String name) {
        return name != null && name.trim().toUpperCase(Locale.ROOT).startsWith("TEST");
    }

    /** @return the new project's id, or null (logged) when the name is not a TEST name or the save failed. */
    @Nullable
    public static String seed(@NonNull Context app, @Nullable String name) { return seed(app, name, 5_000L); }

    /** As {@link #seed(Context, String)} with the clip {@code lengthMs} long (1 s to 10 min; else 5 s). */
    @Nullable
    public static String seed(@NonNull Context app, @Nullable String name, long lengthMs) {
        if (lengthMs < 1_000L || lengthMs > 600_000L) lengthMs = 5_000L;
        if (!isTestName(name)) { Log.w(TAG, "seed refused, not a TEST name: " + name); return null; }
        Uri still = SolidColourFile.ensure(app, 0xFF2F6FDF, 0f);
        if (still == null) { Log.w(TAG, "seed: could not write the colour still"); return null; }
        FaditorProject p = new FaditorProject(name.trim());
        Clip c = new Clip(still, lengthMs);
        c.setSourceDurationMs(60 * 60 * 1000L);
        c.setImageClip(true);
        c.setAudioMuted(true);
        c.setDisplayName(SolidColour.displayName(0xFF2F6FDF));
        p.getTimeline().addClip(c);
        boolean ok = new ProjectStorage(app).save(p);
        Log.i(TAG, "seeded project=" + p.getId() + " name=\"" + p.getName() + "\" clips=1 lengthMs=" + lengthMs + " saved=" + ok);
        return ok ? p.getId() : null;
    }

    /** Moves every project named exactly {@code name} (a TEST name) to Trash, off the main thread. */
    public static void cleanup(@NonNull Context app, @Nullable String name) {
        if (!isTestName(name)) { Log.w(TAG, "cleanup refused, not a TEST name: " + name); return; }
        final String want = name.trim();
        new Thread(() -> {
            ProjectStorage st = new ProjectStorage(app);
            int n = 0;
            for (ProjectStorage.ProjectSummary s : st.listProjects()) {
                if (s.name != null && s.name.trim().equals(want) && st.delete(s.id)) n++;
            }
            Log.i(TAG, "cleanup name=\"" + want + "\" removed=" + n);
        }, "studio-test-cleanup").start();
    }
}
