package com.fadcam.ui.library;

import com.fadcam.joyfolder.FileKind;
import com.fadcam.joyfolder.JoyFs;
import com.fadcam.joyfolder.Placement;
import com.fadcam.joyfolder.SheetName;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * What is inside an installed pack or plugin folder ({@code Supplies/Packs/Film titles/}), which the folder
 * index keeps as ONE item. The Library lists each preset inside a pack beside the person's own supplies
 * (W1-P085) and shows the pack's real size (FILE-d). Pure Java over the folder's file view: tested on a
 * plain JVM against a real folder.
 *
 * <p>Read only, and bounded: at most {@link #MAX_FILES} files and {@link #MAX_DEPTH} levels, so a huge or
 * looping folder can never stall the Library. Hidden names (a dot first) are skipped, as the index does.</p>
 */
public final class PackContents {

    public static final int MAX_FILES = 2000;
    public static final int MAX_DEPTH = 6;

    /** One file inside the pack. */
    public static final class File {
        public final String path;
        public final long size;
        public final long modified;

        File(String path, long size, long modified) {
            this.path = path;
            this.size = size;
            this.modified = modified;
        }

        /** A preset the Library lists on its own: a supply file, or a look's moving preview sheet. */
        public boolean listed() {
            String name = Placement.nameOf(path);
            FileKind k = FileKind.of(name);
            if (k.group == FileKind.Group.SUPPLY && k != FileKind.PLUGIN) return true;
            return SheetName.parse(name) != null;
        }
    }

    public final List<File> files = new ArrayList<>();
    /** Every file's bytes added up: what the pack takes up in the folder. */
    public long bytes;
    /** True when the walk stopped at a limit (the size is then at least this much). */
    public boolean cut;

    private PackContents() {}

    public static PackContents read(JoyFs fs, String dir) throws IOException {
        PackContents pc = new PackContents();
        pc.walk(fs, dir, 0);
        return pc;
    }

    private void walk(JoyFs fs, String dir, int depth) throws IOException {
        if (depth > MAX_DEPTH) { cut = true; return; }
        for (JoyFs.Entry e : fs.list(dir)) {
            if (files.size() >= MAX_FILES) { cut = true; return; }
            if (e.name.startsWith(".")) continue;
            String rel = Placement.join(dir, e.name);
            if (e.dir) {
                walk(fs, rel, depth + 1);
            } else {
                files.add(new File(rel, e.size, e.modified));
                bytes += Math.max(0L, e.size);
            }
        }
    }
}
