package com.fadcam.ui.theme;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;

import com.fadcam.FLog;
import com.fadcam.joyfolder.JoyFolder;
import com.fadcam.joyfolder.PackShelf;
import com.fadcam.joyfolder.android.JoyFolderHome;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Where theme packs come from (P094): every installed Joy pack's {@code theme} entries (job PACK-1), read and checked
 * by {@link ThemeShelf}. Blocking: call it off the main thread.
 */
public final class ThemeLibrary {

    private static final String TAG = "ThemeLibrary";

    private ThemeLibrary() {}

    /**
     * The installed pack themes, or null when the Joy Creator folder cannot be reached right now (so a theme in use is
     * never dropped just because the folder was out of reach).
     */
    @WorkerThread
    @Nullable
    public static ThemeShelf load(@NonNull Context c) {
        JoyFolder jf = JoyFolderHome.open(c.getApplicationContext());
        if (jf == null) return null;
        try {
            jf.fs.stat(PackShelf.DIR);   // reachable? (null = no packs folder yet: that is an empty shelf)
        } catch (IOException | RuntimeException e) {
            return null;
        }
        List<ThemeShelf.Raw> raws = new ArrayList<>();
        for (PackShelf.Found f : PackShelf.installed(jf.fs, ThemeSpec.SOCKET)) {
            String text;
            try {
                text = new String(PackShelf.readAll(jf.fs, f.rel), StandardCharsets.UTF_8);
            } catch (IOException | RuntimeException e) {
                text = "";   // refused as unreadable, with a plain reason
            }
            raws.add(new ThemeShelf.Raw(f.pack.name, f.label(), text));
        }
        ThemeShelf shelf = ThemeShelf.build(raws);
        for (ThemeShelf.Refused r : shelf.refused) FLog.w(TAG, "Pack theme " + r.pack + "/" + r.label + " refused: " + r.why.getMessage());
        return shelf;
    }
}
