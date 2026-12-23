package com.fadcam.vislab.room;

import android.content.Context;
import android.content.SharedPreferences;

import com.fadcam.vislab.VisLab;
import com.fadcam.vislab.model.VisScene;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/** Asks {@link BuiltInFiles} for the Library, also on a phone where MusicScape has not been open yet. */
public final class UntouchedLooks {

    private UntouchedLooks() {}

    /** The untouched files among {@code paths}, "path|length". Reader thread: the first call may read the app's looks. */
    public static Set<String> among(Context c, Iterable<String> paths) {
        SharedPreferences p = c.getSharedPreferences("vislab", Context.MODE_PRIVATE);
        Set<String> known = BuiltInFiles.read(p);
        if (known != null) return known;
        // MusicScape has not been open since this install, but its looks can be in the folder from the one before
        // (a reinstall keeps the folder): tell them by their own names and lengths.
        boolean any = false;
        for (String path : paths) if (path.endsWith(LookFiles.ENDING)) { any = true; break; }
        if (!any) return new HashSet<>();
        Map<String, String> texts = new HashMap<>();
        for (VisScene s : VisLab.get(c).builtInLooks()) texts.put(s.name(), LooksTakeIn.text(s));
        String blank = LooksTakeIn.text(new VisScene(BlankLook.make(LooksTakeIn.slug(BlankLook.NAME), BlankLook.NAME)));
        texts.put(BlankLook.NAME, blank);
        return BuiltInFiles.byName(paths, texts);
    }
}
