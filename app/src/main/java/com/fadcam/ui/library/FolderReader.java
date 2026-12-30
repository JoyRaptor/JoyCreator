package com.fadcam.ui.library;

import android.content.Context;
import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.FLog;
import com.fadcam.joyfolder.FileKind;
import com.fadcam.joyfolder.FolderIndex;
import com.fadcam.joyfolder.JoyFolder;
import com.fadcam.joyfolder.Placement;
import com.fadcam.joyfolder.android.JoyFolderHome;
import com.fadcam.joyfolder.android.SafJoyFs;
import com.fadcam.joyfolder.studio.SuppliesFolderCopy;
import com.fadcam.utils.RecordingStoragePaths;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Everything in the Joy Creator folder, read through its index rather than by guessing at folder
 * names: every file the index holds becomes a row, sorted into a kind by {@link LibraryClassifier}.
 * This is the storage audit's step B2, done for the new screen only (the classic one is untouched).
 *
 * <p>Two kinds are left to {@link WorkReader}, because the app's working copy is the one that opens:
 * drawings (the lobby already brings folder-only drawings into Joy Brush), and projects the app
 * already has. A project that is only in the folder (after a reinstall) is kept, marked
 * {@link LibraryItem#needsRestore}, and is brought back when opened.</p>
 *
 * <p>Folder I/O: run on {@link JoyFolderHome#io()}, the one thread all folder work shares.</p>
 */
public final class FolderReader {

    private static final String TAG = "LibraryFolder";
    private static final Pattern PROJECT_ID = Pattern.compile("\"id\"\\s*:\\s*\"([^\"]+)\"");

    enum State { READ, NOT_CHOSEN, UNREACHABLE }

    static final class Result {
        final State state;
        final List<LibraryItem> items;
        /** The person's project tags (Tags.json); empty when there is no folder or no file. */
        ProjectTags tags = ProjectTags.parse(null);

        Result(State state, List<LibraryItem> items) {
            this.state = state;
            this.items = items;
        }
    }

    private FolderReader() {}

    @NonNull
    static Result read(@NonNull Context c, @NonNull Set<String> projectIdsInApp) {
        List<LibraryItem> out = new ArrayList<>();
        if (!JoyFolderHome.isChosen(c)) return new Result(State.NOT_CHOSEN, out);
        JoyFolder jf = JoyFolderHome.open(c);
        SafJoyFs saf = JoyFolderHome.fsOf(jf);
        if (jf == null || saf == null) return new Result(State.UNREACHABLE, out);
        try {
            jf.index.scan(jf.fs);   // read-only: the index is a cache, and nothing here saves it
        } catch (Exception e) {
            FLog.w(TAG, "folder scan failed", e);
            return new Result(State.UNREACHABLE, out);
        }
        List<LibraryItem> inPacks = new ArrayList<>();
        List<FolderIndex.Item> all = jf.index.items();
        // LIB-v2: a voice recording shows as its one sound file, not one card per piece plus its voice.json
        List<String> paths = new ArrayList<>(all.size());
        for (FolderIndex.Item fi : all) paths.add(fi.path);
        Set<String> pieces = com.fadcam.ui.capture.voice.VoiceParts.hiddenInLibrary(paths);
        Set<String> builtIn = com.fadcam.vislab.room.UntouchedLooks.among(c, paths);
        FolderTrouble troubles = new FolderTrouble(c, jf);
        for (FolderIndex.Item fi : all) {
            try {
                if (pieces.contains(fi.path)) continue;
                // The tags file is the Library's own bookkeeping, shown as tags, not as a document.
                if (ProjectTagsFile.isTagsFile(fi.path)) continue;
                // A character's folder copy and a font the app already lists are the same thing, not a second one.
                FileKind kind = FileKind.of(Placement.nameOf(fi.path));
                if (FolderTrouble.mayHave(kind)) {
                    LibraryItem.Trouble trouble = troubles.of(fi, kind);
                    if (trouble != null) {
                        out.add(FolderTrouble.card(saf, fi, kind, trouble));
                        continue;
                    }
                }
                if (kind == FileKind.AVATAR) continue;
                if (kind == FileKind.FONT && SuppliesFolderCopy.hasLocalFont(c, Placement.nameOf(fi.path))) continue;
                if (fi.plugin) {
                    packAndContents(jf, saf, fi, out, inPacks);
                    continue;
                }
                LibraryItem it = toItem(jf, saf, fi, projectIdsInApp);
                if (it == null) continue;
                it.builtIn = com.fadcam.vislab.room.BuiltInFiles.has(builtIn, fi.path, fi.size);
                out.add(it);
            } catch (Exception e) {
                FLog.w(TAG, "skipping " + fi.path, e);
            }
        }
        List<String> stale = SheetLinks.link(out);
        // a look with no moving preview, or one older than the look (edited by hand): make it a new one
        if (!stale.isEmpty()) cc.joycreator.textlab.TextLabPreviews.get(c).remake(stale);
        // A pack's own previews are linked the same way, but never made again: nothing writes inside a pack.
        SheetLinks.link(inPacks);
        out.addAll(inPacks);
        LibraryStoryPin.reload(jf);   // FLD-d: which files are on a Story Board
        for (LibraryItem it : out) it.pinned = LibraryStoryPin.isPinned(it);
        Result r = new Result(State.READ, out);
        r.tags = ProjectTagsFile.read(jf);
        return r;
    }

    /**
     * An installed pack or plugin: its real size on the pack's own card (FILE-d), and each preset inside a
     * pack as a card of its own, "in Film titles", so the Library shows presets like everything else (W1-P085).
     */
    private static void packAndContents(@NonNull JoyFolder jf, @NonNull SafJoyFs saf, @NonNull FolderIndex.Item fi,
                                        @NonNull List<LibraryItem> out, @NonNull List<LibraryItem> into) {
        PackContents pc = null;
        try {
            pc = PackContents.read(jf.fs, fi.path);
        } catch (Exception e) {
            FLog.w(TAG, "pack not read: " + fi.path, e);
        }
        LibraryItem pack = new LibraryItem("folder:" + fi.path, LibraryKind.SUPPLIES, Placement.nameOf(fi.path),
                fi.modified, pc == null ? -1 : pc.bytes, LibraryClassifier.isSharedIn(fi.origin));
        pack.fileKind = FileKind.PLUGIN;
        pack.folderPath = fi.path;
        out.add(pack);
        boolean isPack;
        try {
            isPack = pc != null && jf.fs.stat(fi.path + "/" + com.fadcam.joyfolder.JoyPack.MANIFEST) != null;
        } catch (Exception e) {
            isPack = false;
        }
        if (!isPack) return;   // a plugin's insides are its own business
        for (PackContents.File f : pc.files) {
            if (!f.listed()) continue;
            String file = Placement.nameOf(f.path);
            FileKind fk = FileKind.of(file);
            LibraryItem it = new LibraryItem("folder:" + f.path, LibraryKind.SUPPLIES, FileKind.baseOf(file),
                    f.modified, f.size, pack.sharedIn);
            it.fileKind = fk;
            it.fileName = file;
            it.folderPath = f.path;
            it.parentName = pack.name;
            it.inPack = true;
            try {
                Uri doc = saf.documentUri(f.path);
                it.uri = doc == null ? null : doc.toString();
            } catch (Exception e) {
                it.uri = null;   // listed without a link: it still shows, it just cannot be shared or previewed
            }
            if (fk == FileKind.IMAGE) it.thumb = it.uri;
            into.add(it);
        }
    }

    @Nullable
    private static LibraryItem toItem(@NonNull JoyFolder jf, @NonNull SafJoyFs saf,
                                      @NonNull FolderIndex.Item fi, @NonNull Set<String> inApp)
            throws Exception {
        String file = Placement.nameOf(fi.path);   // a pack or plugin folder never comes here: packAndContents
        FileKind fk = FileKind.of(file);
        if (fk == FileKind.DRAWING) return null;
        String projectId = null;
        if (fk == FileKind.PROJECT) {
            projectId = readProjectId(jf, fi.path);
            if (projectId == null || inApp.contains(projectId)) return null;
        }
        LibraryKind kind = LibraryClassifier.kindOf(file, fi.origin, captureOf(file));
        LibraryItem it = new LibraryItem("folder:" + fi.path, kind, FileKind.baseOf(file),
                fi.when(), fi.size, LibraryClassifier.isSharedIn(fi.origin));   // a take brought in: the day it was filmed
        it.fileKind = fk;
        it.fileName = file;
        it.folderPath = fi.path;
        Uri doc = saf.documentUri(fi.path);   // the scan cached every id: no further query
        it.uri = doc == null ? null : doc.toString();
        if (fk == FileKind.VIDEO || fk == FileKind.IMAGE) it.thumb = it.uri;
        if (projectId != null) {
            it.projectId = projectId;
            it.needsRestore = true;
        }
        return it;
    }

    /**
     * LIB-x2: the card for one file that just joined the folder (its index entry is already written), made the same
     * way a full read makes it, so the read that finds it later paints the same card. Null for what the Library
     * does not show (a drawing's copy, a project the app holds). Not on the main thread.
     */
    @Nullable
    static LibraryItem placedItem(@NonNull JoyFolder jf, @NonNull String rel) {
        SafJoyFs saf = JoyFolderHome.fsOf(jf);
        FolderIndex.Item fi = jf.index.get(rel);
        if (saf == null || fi == null || fi.plugin || ProjectTagsFile.isTagsFile(rel)) return null;
        String file = Placement.nameOf(rel);
        if (file.equals(com.fadcam.ui.capture.voice.VoiceParts.JSON)
                || com.fadcam.ui.capture.voice.VoiceParts.isPart(file)) return null;   // a recording's pieces (LIB-v2)
        FileKind kind = FileKind.of(Placement.nameOf(rel));
        if (kind == FileKind.AVATAR || kind == FileKind.PROJECT || kind == FileKind.FONT) return null;
        try {
            return toItem(jf, saf, fi, java.util.Collections.emptySet());
        } catch (Exception e) {
            FLog.w(TAG, "placed card for " + rel, e);
            return null;
        }
    }

    /** What the recorder's readable name says made the file ("Screen recording 2026-…"). */
    @NonNull
    public static LibraryClassifier.Capture captureOf(@NonNull String fileName) {
        RecordingStoragePaths.JoyKind k = RecordingStoragePaths.JoyKind.ofName(fileName);
        if (k == null) return LibraryClassifier.Capture.NONE;
        switch (k) {
            case PHOTO:
            case SELFIE:
            case SCREENSHOT: return LibraryClassifier.Capture.PHOTO;
            case CONVERTED:
            case MERGED:     return LibraryClassifier.Capture.STUDIO_OUTPUT;
            default:         return LibraryClassifier.Capture.RECORDING;
        }
    }

    /** A project's id, from the first few KB of its file (where the Studio writes it). */
    @Nullable
    static String readProjectId(@NonNull JoyFolder jf, @NonNull String rel) {
        try (InputStream in = jf.fs.open(rel)) {
            byte[] head = new byte[8192];
            int n = 0;
            for (int r; n < head.length && (r = in.read(head, n, head.length - n)) > 0; ) n += r;
            if (n <= 0) return null;
            Matcher m = PROJECT_ID.matcher(new String(head, 0, n, StandardCharsets.UTF_8));
            return m.find() ? m.group(1) : null;
        } catch (Exception e) {
            return null;
        }
    }
}
