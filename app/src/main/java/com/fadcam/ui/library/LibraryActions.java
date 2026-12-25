package com.fadcam.ui.library;


import com.fadcam.ui.dialogkit.JoyToast;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.FLog;
import com.fadcam.R;
import com.fadcam.data.VideoIndexRepository;
import com.fadcam.joyfolder.FileKind;
import com.fadcam.joyfolder.android.JoyFolderHome;
import com.fadcam.joyfolder.android.SafJoyFs;
import com.fadcam.joyfolder.studio.StudioMirror;
import com.fadcam.ui.RecordsMediaActions;
import com.fadcam.ui.faditor.project.ProjectStorage;
import com.fadcam.utils.TrashManager;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;

/**
 * What can be done to a thing from its long-press sheet, and doing it. Each action is offered ONLY
 * where a helper the app already trusts makes it safe; anything else is left out rather than
 * half-built:
 *
 * <table>
 *   <tr><td>Rename</td><td>drawings ({@code DrawingLibrary.rename}); Studio projects (the editor's own
 *       rename: load, set the name, save, which also updates the folder copy)</td></tr>
 *   <tr><td>Share</td><td>any single file: folder files, older recordings, a sheet's picture, a font</td></tr>
 *   <tr><td>Move to Trash</td><td>folder files no project uses ({@code StudioMirror.trashFiles}, the
 *       Space screen's path); projects with a folder copy (the Studio list's delete); drawings
 *       ({@code DrawingLibrary.delete}); recordings outside the folder ({@code TrashManager}, the
 *       classic Records path). All of these land in the one Trash and can be put back.</td></tr>
 * </table>
 *
 * Not offered, because nothing safe exists yet: renaming projects, folder files and recordings;
 * trashing sprite sheets, characters and fonts (their only deletes are permanent or in-editor).
 */
final class LibraryActions {

    interface Done {
        /** On the main thread: a sentence for the user, and whether the list should be read again. */
        void onDone(@NonNull String message, boolean changed);
        /** LIB-m3: it changed and one press takes it back (a rename, with everything that uses the file). */
        default void onUndoable(@NonNull String message, @NonNull Undo undo) { onDone(message, true); }
    }

    /** One press, one step: takes a change back, then says so through {@code after}. */
    interface Undo {
        void run(@NonNull Context c, @NonNull Done after);
    }

    /** {@link Done} for a Move to Trash: also the Trash entries this move made, so Undo can put them back. */
    interface TrashDone {
        void onTrashed(@NonNull String message, boolean changed, @NonNull List<com.fadcam.model.TrashItem> added);
    }

    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private LibraryActions() {}

    /** Projects only (W1-P082): tags live in the folder's Tags.json, keyed by the project's id. */
    static boolean canTag(@NonNull LibraryItem it) {
        return it.kind == LibraryKind.PROJECTS && it.projectId != null;
    }

    static boolean canRename(@NonNull LibraryItem it) {
        if (it.trouble != null) return false;
        if (it.inPack) return false;   // a pack's presets change only with the pack (the pack folder contract)
        if (it.kind == LibraryKind.PROJECTS) return it.projectId != null;
        if (LibraryGlance.isTextLabLook(it)) return true;   // a TextLab look: its moving preview follows the name
        if (LibraryMoves.isPlainFile(it)) return true;      // LIB-v5: a recording, export, picture, sound or document
        return it.kind == LibraryKind.DRAWINGS && it.drawingFile != null;
    }

    /** LIB-v5: a plain file of the folder moves to another of its folders. */
    static boolean canMove(@NonNull LibraryItem it) {
        return LibraryMoves.isPlainFile(it);
    }

    /** Where it lives now, then the folders it may move to (on the folder thread; the answer on the main thread). */
    interface Places {
        void ready(@NonNull String here, @NonNull List<String> folders);
    }

    static void places(@NonNull Context c, @NonNull LibraryItem it, @NonNull Places then) {
        final Context app = c.getApplicationContext();
        JoyFolderHome.io().execute(() -> {
            List<String> dirs = new java.util.ArrayList<>();
            try {
                com.fadcam.joyfolder.JoyFolder jf = JoyFolderHome.open(app);
                if (jf != null) {
                    if (!jf.index.scannedWithin(60_000L)) jf.index.scan(jf.fs);
                    List<String> paths = new java.util.ArrayList<>(), sealed = new java.util.ArrayList<>();
                    for (com.fadcam.joyfolder.FolderIndex.Item fi : jf.index.items()) {
                        paths.add(fi.path);
                        if (fi.plugin) sealed.add(fi.path);
                    }
                    dirs = LibraryMoves.folderChoices(paths, sealed);
                }
            } catch (Exception e) {
                FLog.w("LibraryActions", "folders not listed", e);
            }
            final List<String> out = dirs;
            final String here = it.folderPath == null ? "" : com.fadcam.joyfolder.Placement.parentOf(it.folderPath);
            MAIN.post(() -> then.ready(here, out));
        });
    }

    /** What a rename or move of a plain file did: the sentence, and its new card (null when it failed). */
    interface Moved {
        void onMoved(@NonNull String message, @Nullable LibraryItem now);
    }

    /** LIB-v5: moves a plain file into {@code toDir} ("" is the top of the folder). */
    static void move(@NonNull Context c, @NonNull LibraryItem it, @NonNull String toDir, @NonNull Moved done) {
        final Context app = c.getApplicationContext();
        JoyFolderHome.io().execute(() -> {
            LibraryItem now = null;
            try {
                com.fadcam.joyfolder.JoyFolder jf = JoyFolderHome.open(app);
                String to = jf == null ? null : renameFollowing(app, jf, it.folderPath, null, toDir);
                if (to != null) now = followed(jf, it, to);
            } catch (Exception e) {
                FLog.w("LibraryActions", "move failed: " + it.folderPath, e);
            }
            final LibraryItem moved = now;
            String where = LibraryMoves.readable(toDir, app.getString(R.string.library_move_top));
            final String was = com.fadcam.joyfolder.Placement.nameOf(it.folderPath);
            final String said = moved != null && moved.folderPath != null && !was.equals(com.fadcam.joyfolder.Placement.nameOf(moved.folderPath))
                    ? app.getString(R.string.library_moved_taken, where, com.fadcam.joyfolder.Placement.nameOf(moved.folderPath))
                    : app.getString(moved != null ? R.string.library_moved : whyNot(app, it, R.string.library_move_failed), where);
            if (moved == null) dropIfGone(app, it);
            MAIN.post(() -> done.onMoved(said, moved));
        });
    }

    /** LIB-v5: renames a plain file in place (its extension stays). */
    static void renameFile(@NonNull Context c, @NonNull LibraryItem it, @NonNull String typed, @NonNull Moved done) {
        final Context app = c.getApplicationContext();
        final String name = LibraryMoves.cleanName(typed);
        JoyFolderHome.io().execute(() -> {
            LibraryItem now = null;
            try {
                com.fadcam.joyfolder.JoyFolder jf = name == null ? null : JoyFolderHome.open(app);
                String to = jf == null ? null : renameFollowing(app, jf, it.folderPath, name, null);
                if (to != null) now = followed(jf, it, to);
            } catch (Exception e) {
                FLog.w("LibraryActions", "rename failed: " + it.folderPath, e);
            }
            final LibraryItem renamed = now;
            final String said = renamed != null ? saidRenamed(app, name, renamed.folderPath) : app.getString(whyNot(app, it, R.string.library_rename_failed));
            MAIN.post(() -> done.onMoved(said, renamed));
        });
    }

    /** "Renamed.", and the name it has when that is not the one that was typed ("Fox 2": Fox was taken). */
    @NonNull
    private static String saidRenamed(@NonNull Context app, @NonNull String typed, @Nullable String to) {
        if (to == null) return app.getString(R.string.library_renamed);
        String file = com.fadcam.joyfolder.Placement.nameOf(to), base = FileKind.baseOf(file);
        if (file.equals(typed) || base.equals(typed)) return app.getString(R.string.library_renamed);
        return app.getString(base.matches("(?s).+ \\d+") && !typed.matches("(?s).*\\d") ? R.string.library_renamed_taken : R.string.library_renamed_as, base);
    }

    /**
     * EDGE-a: an export opens each clip as it reaches it, by the link it had at the start; a clip renamed or moved
     * meanwhile stopped the whole export. A file no project uses is never held.
     */
    private static boolean exportHolds(@NonNull Context app, @Nullable String link) {
        return link != null && com.fadcam.ui.faditor.export.ExportService.isRunning(app)
                && StudioMirror.usedByAnyProject(app).contains(StudioMirror.usageKey(link));
    }

    /**
     * LIB-MESS (12-23): true when the folder can be read and this file is no longer in it (another app deleted, moved or
     * renamed it). The person is told that, not only that it "couldn't", and its card leaves the list. Folder thread.
     */
    static boolean goneFromFolder(@NonNull Context app, @NonNull LibraryItem it) {
        if (it.folderPath == null) return false;
        try {
            com.fadcam.joyfolder.JoyFolder jf = JoyFolderHome.open(app);
            return jf != null && jf.fs.stat(it.folderPath) == null && JoyFolderHome.isReachable(app);
        } catch (Exception e) {
            return false;   // out of reach is not gone
        }
    }

    private static void dropIfGone(@NonNull Context app, @NonNull LibraryItem it) {
        if (goneFromFolder(app, it)) MAIN.post(() -> LibraryShelf.get().gone(it.key));
    }

    private static int whyNot(@NonNull Context app, @NonNull LibraryItem it, int otherwise) {
        return goneFromFolder(app, it) ? R.string.library_file_gone : whyNot(app, otherwise);
    }

    /** Why a rename or move did not happen: the export that is running, or {@code otherwise}. */
    private static int whyNot(@NonNull Context app, int otherwise) {
        return com.fadcam.ui.faditor.export.ExportService.isRunning(app) ? R.string.library_export_holds : otherwise;
    }

    /**
     * LIB-m3: renames ({@code newBase}) or moves ({@code toDir}) a folder file, and everything saved that uses it
     * (Studio projects, TextLab and VisLab looks, JoyBrush's pinned picture) follows in the same step. Folder thread.
     */
    @Nullable
    static String renameFollowing(@NonNull Context app, @NonNull com.fadcam.joyfolder.JoyFolder jf, @NonNull String from,
                                  @Nullable String newBase, @Nullable String toDir) throws java.io.IOException {
        return following(app, jf, from, () -> newBase != null ? jf.renameFile(from, newBase) : jf.moveFile(from, toDir));
    }

    private interface Step {
        @Nullable String to() throws java.io.IOException;
    }

    @Nullable
    private static String following(@NonNull Context app, @NonNull com.fadcam.joyfolder.JoyFolder jf, @NonNull String from,
                                    @NonNull Step step) throws java.io.IOException {
        String oldRef = com.fadcam.joyfolder.studio.FileRenamed.linkOf(jf, from);
        if (exportHolds(app, oldRef)) throw new java.io.IOException("an export is reading it");
        com.fadcam.joyfolder.studio.HalfDone.renameStarts(app, jf, from, oldRef);
        String to;
        try {
            to = step.to();
            if (to != null) com.fadcam.joyfolder.studio.FileRenamed.follow(app, jf, from, to, oldRef);
        } catch (java.io.IOException | RuntimeException e) {
            com.fadcam.joyfolder.studio.HalfDone.finishRename(app, jf);   // it may have moved before it failed
            throw e;
        }
        com.fadcam.joyfolder.studio.HalfDone.renameDone(app);
        return to;
    }

    /** The Undo of a rename or move from {@code was} to {@code now}: back to its old name and folder, links and all. */
    @NonNull
    static Undo backTo(@NonNull String was, @NonNull String now) {
        return (c, after) -> {
            final Context app = c.getApplicationContext();
            JoyFolderHome.io().execute(() -> {
                String back = null;
                try {
                    com.fadcam.joyfolder.JoyFolder jf = JoyFolderHome.open(app);
                    if (jf != null) {
                        String dir = com.fadcam.joyfolder.Placement.parentOf(was);
                        String name = com.fadcam.joyfolder.Placement.nameOf(was);
                        if (!dir.equals(com.fadcam.joyfolder.Placement.parentOf(now))) {
                            back = renameFollowing(app, jf, now, null, dir);
                        }
                        String at = back != null ? back : now;
                        if (!com.fadcam.joyfolder.Placement.nameOf(at).equals(name)) {
                            String r = following(app, jf, at, () -> jf.renameBack(at, name));   // letter for letter, however odd it was
                            back = r != null ? r : back;
                        }
                        FLog.i("LibraryActions", "undo: " + now + " back to " + back);
                    }
                } catch (Exception e) {
                    FLog.w("LibraryActions", "undo failed: " + now, e);
                }
                final boolean ok = back != null;
                final String at = ok ? com.fadcam.joyfolder.Placement.nameOf(back) : "";
                final String said = ok && !at.equals(com.fadcam.joyfolder.Placement.nameOf(was)) ? app.getString(R.string.library_renamed_taken, at)
                        : app.getString(ok ? R.string.library_rename_undone : whyNot(app, R.string.library_rename_failed));
                MAIN.post(() -> after.onDone(said, ok));
            });
        };
    }

    /** The card a renamed or moved file has now; the shelf swaps it in so the list shows it at once. Folder thread. */
    @Nullable
    private static LibraryItem followed(@NonNull com.fadcam.joyfolder.JoyFolder jf, @NonNull LibraryItem was,
                                        @NonNull String to) {
        LibraryItem now = FolderReader.placedItem(jf, to);
        FLog.i("LibraryActions", "file now at " + to + " (was " + was.folderPath + ")");
        LibraryShelf.get().replaced(was.key, now, System.currentTimeMillis());
        return now;
    }

    static boolean canShare(@NonNull LibraryItem it) {
        // BAK-1: a Studio project goes as one .joy file that Joy Creator on another device opens as a new project
        if (it.kind == LibraryKind.PROJECTS && it.trouble == null) return it.projectId != null;
        return it.uri != null && it.fileKind != FileKind.PLUGIN;
    }

    static boolean canTrash(@NonNull LibraryItem it) {
        if (it.inPack) return false;   // removed with its pack, never one file at a time
        if (it.kind == LibraryKind.PROJECTS) return it.projectId != null || it.folderPath != null;
        if (it.kind == LibraryKind.DRAWINGS && it.trouble == null) return it.drawingFile != null;
        return it.folderPath != null || it.captureCategory != null;
    }

    /** A TextLab look: export it as a picture, video or moving sheet, as the room's export button does. */
    static boolean canExportLook(@NonNull LibraryItem it) {
        return LibraryGlance.isTextLabLook(it);
    }

    static void exportLook(@NonNull android.app.Activity a, @NonNull LibraryItem it) {
        JoyFolderHome.io().execute(() -> {
            org.json.JSONObject look = null;
            try {
                com.fadcam.joyfolder.JoyFolder jf = JoyFolderHome.open(a);
                if (jf != null) look = new org.json.JSONObject(new String(jf.readAll(it.folderPath), java.nio.charset.StandardCharsets.UTF_8));
            } catch (Exception e) {
                FLog.w("LibraryActions", "look not read for export: " + it.folderPath, e);
            }
            final org.json.JSONObject l = look;
            MAIN.post(() -> {
                if (l == null || a.isFinishing()) return;
                cc.joycreator.textlab.LookExport.ask(a, l, l.optString("sample", it.name));
            });
        });
    }

    /** Recordings and other videos only, the same files the classic Records could save. */
    static boolean canSaveToGallery(@NonNull LibraryItem it) {
        return it.uri != null && it.isVideo();
    }

    static boolean canOpenWith(@NonNull LibraryItem it) {
        return it.uri != null && (it.isVideo() || it.isImage() || it.isAudio());
    }

    static boolean canOpenInStudio(@NonNull LibraryItem it) {
        return it.uri != null && (it.isVideo() || it.isAudio());   // a sound (LIB-v3): a project with it on the timeline
    }

    /** Queues a copy into Downloads/FadCam through the classic Records' own service; says so at once. */
    static void saveToGallery(@NonNull Context c, @NonNull LibraryItem it, @NonNull Done done) {
        com.fadcam.service.RecordsDeletionRequestItem q = RecordsMediaActions.requestItem(
                Uri.parse(it.uri), it.fileName != null ? it.fileName : it.name, it.size);
        if (q == null) { done.onDone(c.getString(R.string.library_save_gallery_failed), false); return; }
        RecordsMediaActions.saveToGallery(c, Collections.singletonList(q), false);
        done.onDone(c.getString(R.string.library_save_gallery_queued), false);
    }

    /**
     * Batch save: every video among {@code its} whose file is really there, queued as one session.
     * Says how many at once, and (SHELL-11, 11-13) how many it left out and why: a chosen item that
     * is not a video, or a stale entry whose file is gone, used to vanish from the count unexplained.
     * The files are looked at on the folder thread.
     */
    static void saveAllToGallery(@NonNull Context c, @NonNull List<LibraryItem> its, @NonNull Done done) {
        final Context app = c.getApplicationContext();
        final List<LibraryItem> chosen = new ArrayList<>(its);
        JoyFolderHome.io().execute(() -> {
            List<com.fadcam.service.RecordsDeletionRequestItem> q = new ArrayList<>();
            int notVideo = 0, missing = 0;
            for (LibraryItem it : chosen) {
                if (!canSaveToGallery(it)) { notVideo++; continue; }
                Uri u = Uri.parse(it.uri);
                if (!fileIsThere(app, u)) { missing++; continue; }
                com.fadcam.service.RecordsDeletionRequestItem r = RecordsMediaActions.requestItem(
                        u, it.fileName != null ? it.fileName : it.name, it.size);
                if (r != null) q.add(r); else missing++;
            }
            final String m;
            if (q.isEmpty()) {
                m = missing > 0
                        ? app.getResources().getQuantityString(R.plurals.library_batch_save_none_there, missing, missing)
                        : app.getString(R.string.library_save_gallery_failed);
            } else {
                String said = app.getResources().getQuantityString(R.plurals.library_batch_save_queued, q.size(), q.size());
                if (missing > 0) said += " " + app.getResources().getQuantityString(R.plurals.library_batch_save_skipped_missing, missing, missing);
                if (notVideo > 0) said += " " + app.getResources().getQuantityString(R.plurals.library_batch_save_skipped_not_video, notVideo, notVideo);
                m = said;
            }
            final List<com.fadcam.service.RecordsDeletionRequestItem> go = q;
            MAIN.post(() -> {
                if (!go.isEmpty()) RecordsMediaActions.saveToGallery(app, go, false);
                done.onDone(m, false);
            });
        });
    }

    /** True when the file behind {@code u} can be opened for reading now. Folder thread. */
    static boolean fileIsThere(@NonNull Context c, @NonNull Uri u) {
        if ("file".equals(u.getScheme()) || u.getScheme() == null) {
            String p = u.getPath();
            return p != null && new java.io.File(p).isFile();
        }
        try (android.os.ParcelFileDescriptor fd = c.getContentResolver().openFileDescriptor(u, "r")) {
            return fd != null;
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * Batch Move to Trash: the same per-item path as {@link #trash}, one after another on the folder
     * thread, ONE message at the end. Items that cannot be trashed are skipped and counted.
     */
    static void trashAll(@NonNull Context c, @NonNull List<LibraryItem> its, @NonNull TrashDone done) {
        final Context app = c.getApplicationContext();
        sayMoving(c);
        JoyFolderHome.io().execute(() -> {
            final long from = System.currentTimeMillis();
            final List<com.fadcam.model.TrashItem> before = trashNow(app);
            int moved = 0, failed = 0;
            String why = null;
            final List<LibraryItem> files = new ArrayList<>();
            final List<String> late = new ArrayList<>();
            for (LibraryItem it : its) {
                if (!canTrash(it)) { failed++; continue; }
                if (isFolderFile(it)) { files.add(it); continue; }
                try {
                    String msg = trashNow(app, it, late);
                    if (msg == null) moved++;
                    else { failed++; if (why == null) why = msg; dropIfGone(app, it); }
                } catch (Exception e) {
                    FLog.w("LibraryActions", "trash failed for " + it.key, e);
                    failed++;
                    if (why == null) why = cc.joycreator.joybrush.android.chrome.PlainWords.forPerson(app.getString(R.string.library_trash_failed, String.valueOf(e.getMessage())));
                }
            }
            // LIB-HUNT (12-24): the folder's own files go together. One by one, 2,000 of them listed the folder thousands of times.
            if (!files.isEmpty()) {
                List<String> whys = new ArrayList<>();
                int n = trashFiles(app, files, whys);
                moved += n;
                failed += files.size() - n;
                if (why == null && !whys.isEmpty()) why = whys.get(0);
            }
            final String m;
            if (failed == 0) m = app.getResources().getQuantityString(R.plurals.library_batch_trashed, moved, moved);
            else if (moved == 0) m = why != null ? why : app.getString(R.string.library_trash_failed, "");
            else m = app.getString(R.string.library_batch_trashed_some, moved, failed, why != null ? why : "");
            tellTrashed(app, before, from, late, m, moved > 0, done);
        });
    }

    /** A file that goes to Trash as the file it is: not a project or a drawing, which have their own way there. */
    private static boolean isFolderFile(@NonNull LibraryItem it) {
        if (it.folderPath == null) return false;
        if (it.trouble != null) return true;
        return it.kind == LibraryKind.PROJECTS ? it.needsRestore : it.kind != LibraryKind.DRAWINGS;
    }

    /** The folder's files to Trash in one go. Returns how many went; {@code whys} gets the reasons for the others. Folder thread. */
    private static int trashFiles(@NonNull Context app, @NonNull List<LibraryItem> files, @NonNull List<String> whys) {
        final long t0 = android.os.SystemClock.elapsedRealtime();
        int n = 0;
        try {
            com.fadcam.joyfolder.JoyFolder jf = JoyFolderHome.open(app);
            SafJoyFs saf = JoyFolderHome.fsOf(jf);
            if (jf == null || saf == null) {
                whys.add(app.getString(R.string.library_trash_no_folder));
                return 0;
            }
            if (noRoom(app)) com.bumptech.glide.Glide.get(app).clearDiskCache();   // as for one: Trash needs a little room itself
            Set<String> used = StudioMirror.usedByAnyProject(app);
            java.util.Map<String, LibraryItem> byPath = new java.util.LinkedHashMap<>();
            java.util.Map<String, String> links = new java.util.HashMap<>();
            List<String> along = new ArrayList<>();
            for (LibraryItem it : files) {
                Uri doc = saf.documentUri(it.folderPath);
                if (doc != null && it.kind != LibraryKind.PROJECTS && used.contains(StudioMirror.usageKey(doc.toString()))) {
                    whys.add(app.getString(R.string.library_trash_in_use));
                    continue;
                }
                byPath.put(it.folderPath, it);
                if (doc != null && (it.isVideo() || it.isImage())) links.put(it.folderPath, doc.toString());
                if (LibraryGlance.isTextLabLook(it)) {
                    List<String> two = cc.joycreator.textlab.TlLookFiles.withSheet(it.folderPath);
                    along.addAll(two.subList(1, two.size()));
                }
            }
            List<String> paths = new ArrayList<>(byPath.keySet());
            List<String> gonePictures = new ArrayList<>(), left = new ArrayList<>();
            for (int i = 0; i < paths.size(); i += 200) {   // what has gone is counted even when a later part fails
                com.fadcam.joyfolder.JoyFolder.Many m = jf.trashMany(paths.subList(i, Math.min(paths.size(), i + 200)), System.currentTimeMillis());
                n += m.done.size();
                for (String rel : m.done.keySet()) if (links.containsKey(rel)) gonePictures.add(links.get(rel));
                for (String rel : m.gone) left.add(byPath.get(rel).key);
                if (!m.gone.isEmpty()) whys.add(app.getString(R.string.library_file_gone));
                for (java.util.Map.Entry<String, Exception> f : m.failed.entrySet()) {
                    FLog.w("LibraryActions", "trash failed for " + f.getKey(), f.getValue());
                    whys.add(whyNotTrashed(app, f.getValue()));
                }
            }
            if (!along.isEmpty()) jf.trashMany(along, System.currentTimeMillis());   // a title look's moving picture
            if (!gonePictures.isEmpty()) VideoIndexRepository.getInstance(app).removeFromIndex(gonePictures);
            if (!left.isEmpty()) MAIN.post(() -> { for (String k : left) LibraryShelf.get().gone(k); });
            try {
                jf.saveIndex();
            } catch (Exception noRoom) {
                FLog.w("LibraryActions", "the folder's list was not saved after a move to Trash", noRoom);   // read again from the folder
            }
        } catch (Exception e) {
            FLog.w("LibraryActions", "trash of several stopped", e);
            whys.add(0, whyNotTrashed(app, e));
        }
        FLog.i("LibraryActions", "trash timing: " + n + " of " + files.size() + " files in " + (android.os.SystemClock.elapsedRealtime() - t0) + " ms");
        return n;
    }

    @NonNull
    private static String whyNotTrashed(@NonNull Context app, @NonNull Exception e) {
        if (com.fadcam.joyfolder.SpaceErrors.isOutOfSpace(e) || noRoom(app)) return app.getString(R.string.library_trash_no_room);
        if (!JoyFolderHome.isReachable(app)) return app.getString(R.string.library_trash_no_folder);
        return cc.joycreator.joybrush.android.chrome.PlainWords.forPerson(app.getString(R.string.library_trash_failed, com.fadcam.joyfolder.SpaceErrors.plainHere(e)));
    }

    /** The Studio editor with this recording as its clip, exactly as the classic Records opened it. */
    static void openInStudio(@NonNull Context c, @NonNull LibraryItem it) {
        if (it.isAudio()) {
            // a sound starts a project the way Share to Joy Creator does (videos keep the classic Records' door)
            ArrayList<Uri> uris = new ArrayList<>(Collections.singletonList(Uri.parse(it.uri)));
            Intent i = new Intent(c, com.fadcam.ui.faditor.FaditorEditorActivity.class)
                    .putParcelableArrayListExtra(com.fadcam.ui.faditor.FaditorEditorActivity.EXTRA_START_SHARED, uris)
                    .putExtra(com.fadcam.ui.faditor.FaditorEditorActivity.EXTRA_START_NAME, it.name)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            if (!(c instanceof android.app.Activity)) i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            c.startActivity(i);
            return;
        }
        RecordsMediaActions.openInStudio(c, Collections.singletonList(Uri.parse(it.uri)));
    }

    /** Details of a film, a picture or a sound ({@link DetailsSheet}): length, size, format, when, where. */
    static boolean canShowDetails(@NonNull LibraryItem it) {
        return it.uri != null && (it.isVideo() || it.isImage() || it.isAudio());
    }

    static void showDetails(@NonNull Context c, @NonNull LibraryItem it) {
        if (canShowDetails(it)) DetailsSheet.show(c, it);
    }

    static void share(@NonNull Context c, @NonNull LibraryItem it) {
        if (it.kind == LibraryKind.PROJECTS && it.trouble == null) {
            if (it.projectId != null && c instanceof android.app.Activity)
                com.fadcam.joyfolder.studio.ProjectSend.send((android.app.Activity) c, it.projectId, it.name);
            return;
        }
        final Uri uri = LibraryOpener.shareable(c, it.uri);
        final Context app = c.getApplicationContext();
        JoyFolderHome.io().execute(() -> {
            // LIB-MESS: a file that has gone was handed to the other app all the same, which then failed in its own way.
            final boolean there = uri != null && fileIsThere(app, Uri.parse(it.uri));
            MAIN.post(() -> {
                if (c instanceof android.app.Activity && ((android.app.Activity) c).isFinishing()) return;
                if (!there) {
                    JoyToast.error(c, R.string.library_file_gone, android.widget.Toast.LENGTH_LONG).show();
                    LibraryShelf.get().gone(it.key);
                    return;
                }
                Intent send = new Intent(Intent.ACTION_SEND).setType(LibraryOpener.mimeOf(it))
                        .putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                c.startActivity(Intent.createChooser(send, it.name));
            });
        });
    }

    static void rename(@NonNull Context c, @NonNull LibraryItem it, @NonNull String newName, @NonNull Done done) {
        final Context app = c.getApplicationContext();
        JoyFolderHome.io().execute(() -> {
            boolean ok = false;
            Undo undo = null;
            String as = null;
            try {
                if (it.kind == LibraryKind.PROJECTS) {
                    // The same three steps as the editor's title rename; save() mirrors the folder copy.
                    ProjectStorage ps = new ProjectStorage(app);
                    com.fadcam.ui.faditor.model.FaditorProject p = ps.load(it.projectId);
                    if (p != null) { p.setName(newName); ok = ps.save(p); }
                    if (ok) LibraryTags.renamed(app, it, newName);   // its line in Tags.json reads the new name
                } else if (LibraryGlance.isTextLabLook(it)) {
                    ok = cc.joycreator.textlab.TlLookFiles.renamePath(app, it.folderPath, newName).ok();
                } else if (LibraryMoves.isPlainFile(it)) {
                    String name = LibraryMoves.cleanName(newName);
                    com.fadcam.joyfolder.JoyFolder jf = name == null ? null : JoyFolderHome.open(app);
                    String to = jf == null ? null : renameFollowing(app, jf, it.folderPath, name, null);
                    if (to != null) { followed(jf, it, to); undo = backTo(it.folderPath, to); as = saidRenamed(app, name, to); }
                    ok = to != null;
                } else {
                    ok = cc.joycreator.joybrush.android.library.DrawingLibrary.rename(app, it.drawingFile, newName);
                }
            } catch (Exception e) {
                FLog.w("LibraryActions", "rename failed", e);
            }
            final boolean renamed = ok;
            final Undo back = undo;
            final boolean gone = !renamed && goneFromFolder(app, it);
            final String said = as != null ? as : app.getString(renamed ? R.string.library_renamed : whyNot(app, it, R.string.library_rename_failed));
            MAIN.post(() -> {
                if (back != null) done.onUndoable(said, back); else done.onDone(said, renamed || gone);
            });
        });
    }

    static void trash(@NonNull Context c, @NonNull LibraryItem it, @NonNull TrashDone done) {
        final Context app = c.getApplicationContext();
        sayMoving(c);
        JoyFolderHome.io().execute(() -> {
            final long t0 = android.os.SystemClock.elapsedRealtime(), from = System.currentTimeMillis();
            final List<com.fadcam.model.TrashItem> before = trashNow(app);
            final long t1 = android.os.SystemClock.elapsedRealtime();
            String msg;
            boolean changed = false;
            final List<String> late = new ArrayList<>();
            try {
                msg = trashNow(app, it, late);
                changed = msg == null;
                if (!changed) dropIfGone(app, it);
                // where the time goes on a big folder (LIB-trash: 150 s on the Note 9)
                FLog.i("LibraryActions", "trash timing: list before " + (t1 - t0) + " ms, move "
                        + (android.os.SystemClock.elapsedRealtime() - t1) + " ms");
            } catch (Exception e) {
                FLog.w("LibraryActions", "trash failed for " + it.key, e);
                msg = cc.joycreator.joybrush.android.chrome.PlainWords.forPerson(app.getString(R.string.library_trash_failed, String.valueOf(e.getMessage())));
            }
            final String m = msg == null ? app.getString(R.string.library_trashed) : msg;
            tellTrashed(app, before, from, late, m, changed, done);
        });
    }

    /**
     * What the move added to the Trash, then the word to the person. In its own turn on the folder thread: a project's folder
     * copy is moved there by a job queued behind the delete (StudioMirror.onProjectDeleted), so looking at once found nothing
     * and a project never got its Undo (12-22). Another move may have run by then, so only what went in while this one ran counts,
     * and of what came after it only what lay at {@code late}: the places in the folder of the projects this move sent.
     */
    private static void tellTrashed(@NonNull Context app, @NonNull List<com.fadcam.model.TrashItem> before, long from, @NonNull List<String> late,
                                    @NonNull String message, boolean changed, @NonNull TrashDone done) {
        final long to = System.currentTimeMillis();
        JoyFolderHome.io().execute(() -> {
            final long t = android.os.SystemClock.elapsedRealtime();
            final List<com.fadcam.model.TrashItem> added = changed ? TrashUndo.added(before, trashNow(app), from, to, late)
                    : Collections.emptyList();
            FLog.i("LibraryActions", "trash timing: list after " + (android.os.SystemClock.elapsedRealtime() - t) + " ms");
            MAIN.post(() -> done.onTrashed(message, changed, added));
        });
    }

    /**
     * Said the moment Move to Trash is tapped, before the move runs on the folder thread (which can be busy with
     * other folder work for a while): the tap always gets an answer at once, and the result follows (LIB-trash, 12-11).
     */
    private static void sayMoving(@NonNull Context c) {
        JoyToast.makeText(c, R.string.library_trashing, JoyToast.LENGTH_SHORT).show();
    }

    /** On the folder thread: everything in the Trash now, the app's own and the Joy Creator folder's. */
    @NonNull
    private static List<com.fadcam.model.TrashItem> trashNow(@NonNull Context app) {
        List<com.fadcam.model.TrashItem> all = new java.util.ArrayList<>();
        try {
            List<com.fadcam.model.TrashItem> own = TrashManager.loadTrashMetadata(app);
            if (own != null) all.addAll(own);
            all.addAll(com.fadcam.joyfolder.studio.JoyTrashBridge.items(app));
        } catch (Exception e) {
            FLog.w("LibraryActions", "could not read the Trash", e);
        }
        return all;
    }

    /**
     * Undo of a Move to Trash: puts back what that move added, as the Trash screen's Restore does (folder
     * things where they were; recordings to their chosen folder or the app's own place).
     */
    static void undoTrash(@NonNull Context c, @NonNull List<com.fadcam.model.TrashItem> added, @NonNull Done done) {
        final Context app = c.getApplicationContext();
        JoyFolderHome.io().execute(() -> {
            List<com.fadcam.model.TrashItem> folder = new java.util.ArrayList<>(), saf = new java.util.ArrayList<>(),
                    own = new java.util.ArrayList<>();
            TrashUndo.split(added, com.fadcam.joyfolder.studio.JoyTrashBridge::isFolderItem, folder, saf, own);
            int back = 0;
            final List<com.fadcam.model.TrashItem> gone = new java.util.ArrayList<>();
            final List<String[]> elsewhere = new java.util.ArrayList<>(), outside = new java.util.ArrayList<>();
            try {
                if (!folder.isEmpty()) back += com.fadcam.joyfolder.studio.JoyTrashBridge.restore(app, folder, gone, elsewhere);
                com.fadcam.utils.TrashStore.Restored s = TrashManager.restoreCounted(app, saf, TrashManager.RestoreDestination.SAF_STORAGE),
                        o = TrashManager.putBack(app, own);
                back += s.back + o.back;
                gone.addAll(s.gone);
                gone.addAll(o.gone);
                outside.addAll(s.elsewhere);
                outside.addAll(o.elsewhere);
                if (!saf.isEmpty() || !own.isEmpty()) {
                    VideoIndexRepository.getInstance(app).invalidateIndex();   // a picked folder is only looked through when told
                    app.sendBroadcast(new Intent(com.fadcam.Constants.ACTION_FILES_RESTORED).setPackage(app.getPackageName()));
                }
            } catch (Exception e) {
                FLog.w("LibraryActions", "undo of trash failed", e);
            }
            final int n = back;
            final int total = added.size() - gone.size();
            String lost = gone.isEmpty() ? "" : app.getResources().getQuantityString(R.plurals.trash_gone_undo, gone.size(), gone.size());
            String msg = total == 0 ? lost : com.fadcam.joyfolder.studio.JoyTrashBridge.saidBack(app, n, total, elsewhere, outside, saf.isEmpty() && own.isEmpty()) + (lost.isEmpty() ? "" : " " + lost);
            MAIN.post(() -> done.onDone(msg, n > 0));
        });
    }

    /**
     * On the folder thread. Null when it went to Trash, else the reason in words. {@code late} hears where a project's own file lies
     * in the folder: that one goes to the Trash in a job of its own, after this.
     */
    @Nullable
    private static String trashNow(@NonNull Context app, @NonNull LibraryItem it, @NonNull List<String> late) throws Exception {
        if (noRoom(app)) {
            // LIB-MESS (12-23): Trash is how a person makes room, and it needs a little itself to note where the file came
            // from. The app's own picture cache gives that up (the pictures are made again).
            FLog.w("LibraryActions", "hardly any room: clearing the picture cache before a move to Trash");
            com.bumptech.glide.Glide.get(app).clearDiskCache();
        }
        try {
            return moveToTrash(app, it, late);
        } catch (Exception e) {
            if (!com.fadcam.joyfolder.SpaceErrors.isOutOfSpace(e) && !noRoom(app)) throw e;
            FLog.w("LibraryActions", "no room to move " + it.key + " to Trash", e);
            return app.getString(R.string.library_trash_no_room);
        }
    }

    /** True when the phone's storage is as good as full. */
    private static boolean noRoom(@NonNull Context app) {
        try {
            return new android.os.StatFs(app.getFilesDir().getPath()).getAvailableBytes() < 2L * 1024 * 1024;
        } catch (RuntimeException e) {
            return false;
        }
    }

    /** The move itself, for {@link #trashNow}. */
    private static String moveToTrash(@NonNull Context app, @NonNull LibraryItem it, @NonNull List<String> late) throws Exception {
        if (it.kind == LibraryKind.DRAWINGS && it.trouble == null) {
            String why = cc.joycreator.joybrush.android.library.DrawingLibrary.delete(app, it.drawingFile);
            return why == null ? null : app.getString(R.string.library_trash_failed, why);
        }
        if (it.kind == LibraryKind.PROJECTS && it.trouble == null && !it.needsRestore) {
            // The Studio list's delete: the folder copy goes to Trash. Refused when the project and its
            // media cannot all be copied there first (ProjectStorage.delete, bug hunt 11-15 A5),
            // because then the delete could not be undone.
            if (!JoyFolderHome.isReachable(app)) return app.getString(R.string.library_trash_no_folder);
            if (!new ProjectStorage(app).delete(it.projectId)) return app.getString(R.string.library_trash_no_copy);
            try {                                       // asked after the delete, which writes the file up to date, maybe under a newer name
                String place = StudioMirror.folderPathOf(app, it.projectId);
                if (place != null) late.add(place);
            } catch (RuntimeException e) {              // it is in the Trash all the same; only this Undo is not offered
                FLog.w("LibraryActions", "where the project lay is not known", e);
            }
            return null;
        }
        if (it.folderPath != null) {
            if (!JoyFolderHome.isReachable(app)) return app.getString(R.string.library_trash_no_folder);
            SafJoyFs saf = JoyFolderHome.fsOf(JoyFolderHome.open(app));
            Uri doc = saf == null ? null : saf.documentUri(it.folderPath);
            if (goneFromFolder(app, it)) return app.getString(R.string.library_file_gone);
            if (doc != null && it.kind != LibraryKind.PROJECTS) {
                final long u0 = android.os.SystemClock.elapsedRealtime();
                Set<String> used = StudioMirror.usedByAnyProject(app);
                FLog.i("LibraryActions", "trash timing: in-use check " + (android.os.SystemClock.elapsedRealtime() - u0) + " ms");
                if (used.contains(StudioMirror.usageKey(doc.toString()))) return app.getString(R.string.library_trash_in_use);
            }
            // a TextLab look goes to Trash with its moving preview (one item to the person)
            java.util.List<String> paths = LibraryGlance.isTextLabLook(it)
                    ? cc.joycreator.textlab.TlLookFiles.withSheet(it.folderPath) : Collections.singletonList(it.folderPath);
            if (StudioMirror.trashFiles(app, paths) == 0) {
                return app.getString(R.string.library_trash_failed, it.name);
            }
            if (doc != null && (it.isVideo() || it.isImage())) {
                VideoIndexRepository.getInstance(app).removeFromIndex(doc.toString());
            }
            return null;
        }
        if (it.captureCategory != null && it.uri != null) {
            Uri u = Uri.parse(it.uri);
            String name = it.fileName != null ? it.fileName : it.name;
            // The same "a project uses this" as for the folder's files: it went without a word (edge hunt 12-22).
            if (StudioMirror.usedByAnyProject(app).contains(StudioMirror.usageKey(it.uri))) return app.getString(R.string.library_trash_in_use);
            if (!TrashManager.moveToTrash(app, u, name, "content".equals(u.getScheme()))) {
                return app.getString(R.string.library_trash_failed, name);
            }
            VideoIndexRepository.getInstance(app).removeFromIndex(it.uri);
            return null;
        }
        return app.getString(R.string.library_trash_failed, it.name);
    }
}
