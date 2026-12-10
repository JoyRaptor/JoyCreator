package com.fadcam.ui.studio.templates;

import android.content.Context;
import android.content.res.Resources;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;

import com.fadcam.FLog;
import com.fadcam.joyfolder.JoyFolder;
import com.fadcam.joyfolder.JoyFs;
import com.fadcam.joyfolder.PackShelf;
import com.fadcam.joyfolder.Placement;
import com.fadcam.joyfolder.android.JoyFolderHome;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Where the gallery's templates come from (P095): the built-ins in {@code assets/templates/} (listed by its
 * {@code index.json}) and every installed Joy pack's {@code template} entries (job PACK-1), merged by
 * {@link TemplateShelf}. A template that does not read is left out and logged; it never breaks the gallery.
 */
public final class TemplateLibrary {

    private static final String TAG = "TemplateLibrary";
    private static final String INDEX = "templates/index.json";
    private static final String DIR = "templates/";

    private TemplateLibrary() {}

    /** Every usable template, built-ins first. Blocking: reads assets and the Joy Creator folder. */
    @WorkerThread
    @NonNull
    public static List<TemplateShelf.Item> load(@NonNull Context c) {
        Context app = c.getApplicationContext();
        List<TemplateShelf.Item> builtIn = new ArrayList<>();
        try {
            JsonArray names = JsonParser.parseString(text(app.getAssets().open(INDEX)))
                    .getAsJsonObject().getAsJsonArray("templates");
            for (JsonElement n : names) {
                String file = DIR + n.getAsString();
                try {
                    builtIn.add(new TemplateShelf.Item(TemplateSpec.parse(text(app.getAssets().open(file))), null, ""));
                } catch (TemplateSpec.Bad | IOException e) {
                    FLog.w(TAG, "Built-in template " + file + " left out: " + e.getMessage());
                }
            }
        } catch (Exception e) {
            FLog.w(TAG, "No built-in template list", e);
        }
        List<TemplateShelf.Item> packs = new ArrayList<>();
        JoyFolder jf = JoyFolderHome.open(app);
        if (jf != null) {
            for (PackShelf.Found f : PackShelf.installed(jf.fs, TemplateSpec.SOCKET)) {
                try {
                    String json = new String(PackShelf.readAll(jf.fs, f.rel), StandardCharsets.UTF_8);
                    packs.add(new TemplateShelf.Item(TemplateSpec.parse(json), f.pack.name, f.packDir));
                } catch (TemplateSpec.Bad | IOException | RuntimeException e) {
                    FLog.w(TAG, "Pack template " + f.rel + " left out: " + e.getMessage());
                }
            }
        }
        return TemplateShelf.merge(builtIn, packs);
    }

    /** How to read an item's files: the app's assets for a built-in, its pack's folder for a pack's. */
    @NonNull
    public static TemplateCopier.Home homeOf(@NonNull Context c, @NonNull TemplateShelf.Item item) {
        Context app = c.getApplicationContext();
        if (item.builtIn()) return rel -> app.getAssets().open(rel);
        return rel -> {
            JoyFolder jf = JoyFolderHome.open(app);
            if (jf == null) throw new IOException("the Joy Creator folder is out of reach");
            JoyFs fs = jf.fs;
            return fs.open(Placement.join(item.home, rel));
        };
    }

    /** A template's words in the screen's language: "@string/name" from the app's strings, anything else as written. */
    @NonNull
    public static String words(@NonNull Context c, @Nullable String raw) {
        if (raw == null) return "";
        if (!raw.startsWith("@string/")) return raw;
        Resources r = c.getResources();
        int id = r.getIdentifier(raw.substring("@string/".length()), "string", c.getPackageName());
        return id != 0 ? r.getString(id) : raw.substring("@string/".length());
    }

    @NonNull
    private static String text(@NonNull InputStream in) throws IOException {
        try (InputStream s = in) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[16 * 1024];
            int n;
            while ((n = s.read(buf)) > 0) out.write(buf, 0, n);
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        }
    }
}
