package com.fadcam.doc;

import android.content.Context;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;

import com.fadcam.joyfolder.FileKind;
import com.fadcam.joyfolder.JoyFolder;
import com.fadcam.joyfolder.JoyFs;
import com.fadcam.joyfolder.Placement;
import com.fadcam.joyfolder.android.JoyFolderHome;

import cc.joycreator.joybrush.core.markdoc.DocCss;
import cc.joycreator.joybrush.core.markdoc.DocLooks;
import cc.joycreator.joybrush.core.markdoc.DocStyle;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * DOC-1 E1: the document looks a host offers: the built-in ones, then each {@code .css} the person put in the Joy
 * Creator folder's {@code Supplies/Looks/} (an Obsidian theme works), read through {@link DocCss}: only the mapped
 * subset, nothing ever fetched. A look's key is {@code builtin:<id>} or {@code folder:<path>}.
 */
public final class DocLookShelf {

    private static final String TAG = "DocLookShelf";
    /** A theme file bigger than this is not a document look (the biggest community themes are a few hundred KB). */
    static final int MAX_CSS_BYTES = 1 << 20;

    public static final class Item {
        @NonNull public final String key;
        @NonNull public final String name;
        @NonNull public final DocStyle style;
        /** What the file asked for that was refused (url(), @import, fonts): shown beside a folder look. */
        @NonNull public final List<String> refused;

        Item(@NonNull String key, @NonNull String name, @NonNull DocStyle style, @NonNull List<String> refused) {
            this.key = key;
            this.name = name;
            this.style = style;
            this.refused = refused;
        }
    }

    private DocLookShelf() {}

    @NonNull
    public static List<Item> builtIn() {
        List<Item> out = new ArrayList<>();
        for (DocLooks.Look l : DocLooks.ALL) out.add(new Item("builtin:" + l.getId(), l.getName(), l.getStyle(), new ArrayList<>()));
        return out;
    }

    /** Built-in looks, then the folder's {@code .css} looks. Folder thread; built-in only when the folder is away. */
    @WorkerThread
    @NonNull
    public static List<Item> all(@NonNull Context c, boolean dark) {
        List<Item> out = builtIn();
        JoyFolder jf = JoyFolderHome.open(c);
        if (jf == null) return out;
        String dir = "Supplies/" + FileKind.LOOK.suppliesFolder;
        try {
            if (jf.fs.stat(dir) == null) return out;
            List<JoyFs.Entry> files = jf.fs.list(dir);
            files.sort((a, b) -> a.name.compareToIgnoreCase(b.name));
            for (JoyFs.Entry f : files) {
                if (f.dir || !f.name.toLowerCase(Locale.ROOT).endsWith(".css")) continue;
                Item it = read(jf, Placement.join(dir, f.name), f.name, dark);
                if (it != null) out.add(it);
            }
        } catch (Exception e) {
            Log.w(TAG, "folder document looks not read", e);
        }
        return out;
    }

    /** A look by key; Clean dark when it is gone (a document keeps opening). Folder thread for folder keys. */
    @WorkerThread
    @NonNull
    public static DocStyle style(@NonNull Context c, @Nullable String key, boolean dark) {
        if (key != null && key.startsWith("folder:")) {
            JoyFolder jf = JoyFolderHome.open(c);
            if (jf != null) {
                String rel = key.substring(7);
                Item it = read(jf, rel, rel.substring(rel.lastIndexOf('/') + 1), dark);
                if (it != null) return it.style;
            }
            return DocLooks.CLEAN_DARK.getStyle();
        }
        return DocLooks.byId(key != null && key.startsWith("builtin:") ? key.substring(8) : key).getStyle();
    }

    @Nullable
    private static Item read(@NonNull JoyFolder jf, @NonNull String rel, @NonNull String fileName, boolean dark) {
        try {
            byte[] b = jf.readAll(rel);
            if (b.length > MAX_CSS_BYTES) { Log.w(TAG, "document look too big: " + rel); return null; }
            DocCss.Result r = DocCss.parse(new String(b, StandardCharsets.UTF_8), DocStyle.DEFAULT, dark);
            if (!r.getRefused().isEmpty()) Log.i(TAG, rel + ": refused " + r.getRefused());
            String name = fileName.length() > 4 ? fileName.substring(0, fileName.length() - 4) : fileName;
            return new Item("folder:" + rel, name, r.getStyle(), new ArrayList<>(r.getRefused()));
        } catch (Exception e) {
            Log.w(TAG, "document look not read: " + rel, e);
            return null;
        }
    }
}
