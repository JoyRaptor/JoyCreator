package com.fadcam.ui.library;

import com.fadcam.joyfolder.FileKind;

/**
 * One thing in the Library. Pure data, no Android, so the filter can be tested on a plain JVM.
 *
 * <p>The core fields say what it is. The "where" fields are filled once, by the reader that found
 * it, and say how to show and open it; most are null for most kinds.</p>
 */
public final class LibraryItem {

    /** Stable and unique across every source ("project:&lt;id&gt;", "folder:&lt;path&gt;"…). */
    public final String key;
    public final LibraryKind kind;
    /** The readable name, without a file ending. */
    public final String name;
    public final long modified;
    /** Bytes, or -1 when unknown (projects, drawings). */
    public final long size;
    /** Shared in from another app, or imported (owner ruling b). */
    public final boolean sharedIn;

    // ── where it lives and how to open it (set once by its reader) ──────────────
    /** What the file itself is, by its ending; null for things that are not one file. */
    public FileKind fileKind;
    /** The full file name with its ending, when it is a file. */
    public String fileName;
    /** A content:// or file:// link to the file itself, when it is a file. */
    public String uri;
    /** A link or absolute path a picture can be drawn from, or null for a glyph. */
    public String thumb;
    /** When {@link #thumb} is a moving sprite sheet, its file name ({@code Dust.5x4.sprite.png}: the grid). */
    public String thumbSheet;
    /** A sprite clip's frame pictures in play order (links or paths), or null. Two or more make the card loop them. */
    public java.util.List<String> clipFrames;
    /** How fast {@link #clipFrames} plays, frames per second. */
    public float clipFps;
    /** Its path inside the Joy Creator folder ("Recordings/x.mp4"), when it lives there. */
    public String folderPath;
    /** The project, or the project a sheet or character lives in. */
    public String projectId;
    /** The project's name, for "in Restore video test". */
    public String parentName;
    /** Another name search should also match: a project shown by its video's file name still answers to "Untitled". */
    public String searchAlias;
    /** The words on the pictures of a project (its titles), and the words spoken in it or in this recording; null when none are known. */
    public Find.Words written, spoken;
    /** Why a search found it, when the card would not show it by itself ("“…the beach house…”"); null nearly always. */
    public String why;
    /** A sprite sheet's or a character rig's id inside its project. */
    public String partId;
    /** A Joy Brush drawing's working file name. */
    public String drawingFile;
    /** An Avatar Studio library bundle's folder name. */
    public String avatarDir;
    /** An imported font's absolute path. */
    public String fontPath;
    /** A recording's old Records category name, so its viewer behaves as it did there. */
    public String captureCategory;
    /** A project that is in the folder but not yet in the app (after a reinstall). */
    public boolean needsRestore;
    /** A project's layers (what sits on its main track), or -1 until its facts are read. */
    public int layers = -1;
    /** A project's running time in milliseconds, or -1 until its facts are read. */
    public long durationMs = -1;
    /** A project's voiceovers (recorded in the Studio), or -1 until its facts are read. */
    public int voiceovers = -1;
    /** What those voiceovers take up, in bytes; -1 when unknown. */
    public long voiceoverBytes = -1;
    /** A project's tags, from the folder's Tags.json ({@link ProjectTags}); never null. */
    public java.util.List<String> tags = java.util.Collections.emptyList();
    /** The app's own copy of a built-in look, untouched: under Supplies and presets, never counted as the person's. */
    public boolean builtIn;
    /** A preset inside an installed pack: listed and opened, but renamed or removed only with its pack. */
    public boolean inPack;
    /**
     * LIB-MESS (12-23): a project, drawing or character file of the folder that cannot stand for one in the app. It was
     * left out without a word; now it shows, says why, and can be shared or moved to Trash like any file.
     */
    public enum Trouble {
        /** Damaged, empty, or still being copied. */
        UNREADABLE,
        /** A second file of something the Library already shows. */
        COPY
    }

    /** Why this file cannot be opened as what its name says, or null (nearly always). */
    public Trouble trouble;
    /** FLD-d: pinned to a Story Board (a small pin on the card). */
    public boolean pinned;

    public LibraryItem(String key, LibraryKind kind, String name, long modified, long size,
                       boolean sharedIn) {
        this.key = key;
        this.kind = kind;
        this.name = name == null ? "" : name;
        this.modified = modified;
        this.size = size;
        this.sharedIn = sharedIn;
    }

    /**
     * True when a card for {@code o} would look and behave exactly like a card for this one: every field a card
     * shows, opens or draws its picture from. (R3-LIB-04: an identical refresh must not rebind the card.)
     */
    public boolean sameShown(LibraryItem o) {
        return o != null && key.equals(o.key) && kind == o.kind && name.equals(o.name)
                && modified == o.modified && size == o.size && sharedIn == o.sharedIn
                && fileKind == o.fileKind && layers == o.layers && durationMs == o.durationMs
                && needsRestore == o.needsRestore && trouble == o.trouble && inPack == o.inPack && pinned == o.pinned
                && voiceovers == o.voiceovers && voiceoverBytes == o.voiceoverBytes && tags.equals(o.tags)
                && eq(fileName, o.fileName) && eq(uri, o.uri) && eq(thumb, o.thumb)
                && eq(thumbSheet, o.thumbSheet) && java.util.Objects.equals(clipFrames, o.clipFrames) && clipFps == o.clipFps && eq(folderPath, o.folderPath)
                && eq(projectId, o.projectId) && eq(parentName, o.parentName)
                && eq(searchAlias, o.searchAlias) && eq(why, o.why) && eq(partId, o.partId)
                && eq(drawingFile, o.drawingFile) && eq(avatarDir, o.avatarDir)
                && eq(fontPath, o.fontPath) && eq(captureCategory, o.captureCategory);
    }

    /**
     * The same card with another running time: a new object, so a list that already shows this one sees the
     * change and repaints just that card (REB-REC 12-10, recording lengths learned after the first paint).
     */
    public LibraryItem withDuration(long ms) {
        LibraryItem c = copy();
        c.durationMs = ms;
        return c;
    }

    /** The same card saying why a search found it: a new object, for the same reason. */
    public LibraryItem withWhy(String words) {
        LibraryItem c = copy();
        c.why = words;
        return c;
    }

    /**
     * What a search compares, folded once and kept: with thousands of things, folding every name again for every letter
     * typed made the typing wait. Read again when one of the words it was made from has been set since.
     */
    static final class Folded {
        private final String parentRaw, aliasRaw, fileRaw;
        private final java.util.List<String> tagsRaw;
        final String name, parent, alias, file, all;
        final java.util.List<String> tags;
        private final Find.Words writtenRaw, spokenRaw;
        private java.util.List<String> nameWords, parentWords;
        /** One search's answer for this item: that search's number, and its lowest bit when it was found. */
        private long answer;

        private Folded(LibraryItem it) {
            parentRaw = it.parentName;
            aliasRaw = it.searchAlias;
            fileRaw = it.fileName;
            tagsRaw = it.tags;
            writtenRaw = it.written;
            spokenRaw = it.spoken;
            name = Find.fold(it.name);
            parent = Find.fold(parentRaw);
            alias = Find.fold(aliasRaw);
            file = Find.fold(fileRaw);
            StringBuilder b = new StringBuilder(name).append(' ').append(parent).append(' ').append(alias).append(' ').append(file);
            if (tagsRaw.isEmpty()) {
                tags = java.util.Collections.emptyList();
            } else {
                tags = new java.util.ArrayList<>(tagsRaw.size());
                for (String t : tagsRaw) tags.add(Find.fold(t));
                for (String t : tags) b.append(' ').append(t);
            }
            all = b.toString();
        }

        private boolean of(LibraryItem it) {
            return parentRaw == it.parentName && aliasRaw == it.searchAlias && fileRaw == it.fileName && tagsRaw == it.tags
                    && writtenRaw == it.written && spokenRaw == it.spoken;
        }

        /** What search number {@code asked} said of this item: 1 found, 0 not, -1 not looked yet. */
        int answer(long asked) {
            long a = answer;
            return a >> 1 == asked ? (int) (a & 1) : -1;
        }

        void answer(long asked, boolean found) { answer = asked << 1 | (found ? 1 : 0); }

        java.util.List<String> nameWords() {
            java.util.List<String> w = nameWords;
            if (w == null) nameWords = w = Find.words(name);
            return w;
        }

        java.util.List<String> parentWords() {
            java.util.List<String> w = parentWords;
            if (w == null) parentWords = w = Find.words(parent);
            return w;
        }
    }

    private transient Folded folded;   // made from the fields above, never one of them

    Folded folded() {
        Folded f = folded;
        if (f == null || !f.of(this)) folded = f = new Folded(this);
        return f;
    }

    private LibraryItem copy() {
        LibraryItem c = new LibraryItem(key, kind, name, modified, size, sharedIn);
        c.fileKind = fileKind;
        c.fileName = fileName;
        c.uri = uri;
        c.thumb = thumb;
        c.thumbSheet = thumbSheet;
        c.clipFrames = clipFrames;
        c.clipFps = clipFps;
        c.folderPath = folderPath;
        c.projectId = projectId;
        c.parentName = parentName;
        c.searchAlias = searchAlias;
        c.written = written;
        c.spoken = spoken;
        c.why = why;
        c.partId = partId;
        c.drawingFile = drawingFile;
        c.avatarDir = avatarDir;
        c.fontPath = fontPath;
        c.captureCategory = captureCategory;
        c.needsRestore = needsRestore;
        c.trouble = trouble;
        c.layers = layers;
        c.durationMs = durationMs;
        c.voiceovers = voiceovers;
        c.voiceoverBytes = voiceoverBytes;
        c.tags = tags;
        c.inPack = inPack;
        c.builtIn = builtIn;
        c.pinned = pinned;
        c.folded = folded;
        return c;
    }

    private static boolean eq(String a, String b) {
        return a == null ? b == null : a.equals(b);
    }

    /** True when it plays as a video: recordings, exports, clips, and video project media. */
    public boolean isVideo() {
        return fileKind == FileKind.VIDEO;
    }

    /** True when it is a still picture file: photos, images, and picture project media. */
    public boolean isImage() {
        return fileKind == FileKind.IMAGE;
    }

    /** True when it is a sound file (a voice recording, music, a voiceover): it plays in the app's player (LIB-v3). */
    public boolean isAudio() {
        return fileKind == FileKind.AUDIO;
    }

    /** What the export notice's first button does with this file: look at a picture, watch, play, or hand it to an app that opens it. */
    public enum Verb { LOOK, WATCH, PLAY, OPEN }

    public Verb exportVerb() {
        return isImage() ? Verb.LOOK : isVideo() ? Verb.WATCH : isAudio() ? Verb.PLAY : Verb.OPEN;
    }
}
