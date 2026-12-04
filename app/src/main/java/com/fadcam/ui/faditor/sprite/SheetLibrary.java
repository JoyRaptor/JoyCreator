package com.fadcam.ui.faditor.sprite;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.vislab.room.SheetCopies;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.File;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Sprite sheets across projects (SPEC_SEMANTIC_CELLS 5.4, "the third missing door"): a character perfected in one
 * project can be brought into the next. Reads every other project's saved sheets, and brings one over with its
 * pictures COPIED into the new project, so deleting the old project cannot take them.
 *
 * <p>Plain Java on files, no Android: tested by {@code run-sheet-library.sh}. Call off the main thread.</p>
 */
public final class SheetLibrary {

    private static final String PROJECT_JSON = "project.json";
    private static final String PROJECT_SCHEME = "project://";
    /** Under the receiving project's folder. */
    public static final String FOLDER = "sheets";

    private SheetLibrary() {}

    /** One sheet found in another project, its picture links already made absolute. */
    public static final class Entry {
        @NonNull public final String projectName;
        @NonNull public final SpriteSheet sheet;
        final long saved;

        Entry(@NonNull String projectName, @NonNull SpriteSheet sheet, long saved) {
            this.projectName = projectName;
            this.sheet = sheet;
            this.saved = saved;
        }
    }

    /**
     * Sheets of every project under {@code projectsRoot} except {@code ownProjectId}, newest project first. A sheet
     * already in this project ({@code have}) is left out; the same sheet found in several projects is listed once, from
     * the project saved last.
     */
    @NonNull
    public static List<Entry> others(@NonNull File projectsRoot, @NonNull String ownProjectId,
                                     @NonNull Set<String> have) {
        List<Entry> all = new ArrayList<>();
        File[] dirs = projectsRoot.listFiles(File::isDirectory);
        if (dirs == null) return all;
        for (File dir : dirs) {
            if (dir.getName().equals(ownProjectId)) continue;
            File json = new File(dir, PROJECT_JSON);
            if (!json.isFile()) continue;
            try {
                String text = new String(Files.readAllBytes(json.toPath()), StandardCharsets.UTF_8);
                if (!text.contains("\"spriteSheets\"")) continue;
                JsonObject root = JsonParser.parseString(text).getAsJsonObject();
                if (root.has("id") && ownProjectId.equals(root.get("id").getAsString())) continue;
                String name = root.has("name") && !root.get("name").isJsonNull()
                        ? root.get("name").getAsString() : dir.getName();
                long saved = root.has("lastModified") ? root.get("lastModified").getAsLong() : json.lastModified();
                for (JsonElement el : root.getAsJsonArray("spriteSheets")) {
                    SpriteSheet s = SpriteSheet.fromJson(el.getAsJsonObject());
                    s.setSheetUri(absolute(dir, s.getSheetUri()));
                    List<String> frames = s.getFrameUris();
                    for (int i = 0; i < frames.size(); i++) frames.set(i, absolute(dir, frames.get(i)));
                    all.add(new Entry(name, s, saved));
                }
            } catch (IOException | RuntimeException unreadable) {
                // a project that cannot be read offers nothing; the others still do
            }
        }
        Collections.sort(all, (a, b) -> Long.compare(b.saved, a.saved));
        Set<String> seen = new HashSet<>(have);
        List<Entry> out = new ArrayList<>();
        for (Entry e : all) if (seen.add(e.sheet.getId())) out.add(e);
        return out;
    }

    /**
     * The sheet as it should live in the project at {@code projectDir}: same id, name, grid, cell names and animations,
     * with every picture file copied inside. Null when a picture is gone or cannot be copied: half a character is not
     * brought over.
     */
    @Nullable
    public static SpriteSheet bringInto(@NonNull File projectDir, @NonNull SpriteSheet from) {
        File home = new File(projectDir, FOLDER);
        JsonObject source = from.toJson();
        if (SheetCopies.missing(source)) return null;
        SpriteSheet made = SpriteSheet.fromJson(SheetCopies.own(home, source));
        if (!isHome(home, made.getSheetUri())) return null;
        for (String f : made.getFrameUris()) if (!isHome(home, f)) return null;
        return made;
    }

    /** A link that is either inside {@code home} or not a file at all (a phone picture keeps its own permission). */
    private static boolean isHome(@NonNull File home, @NonNull String link) {
        if (!link.startsWith("file:")) return !link.startsWith("/");
        try {
            return new File(new URI(link)).getAbsolutePath()
                    .startsWith(home.getAbsolutePath() + File.separator);
        } catch (Exception e) {
            return false;
        }
    }

    @NonNull
    private static String absolute(@NonNull File dir, @NonNull String stored) {
        if (!stored.startsWith(PROJECT_SCHEME)) return stored;
        File f = new File(dir, stored.substring(PROJECT_SCHEME.length()));
        return "file://" + f.getAbsoluteFile().toURI().getRawPath();
    }
}
