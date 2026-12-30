package cc.joycreator.takes;

import android.content.Context;
import android.content.UriPermission;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.provider.DocumentsContract;
import android.provider.DocumentsContract.Document;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.Constants;
import com.fadcam.FLog;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.Utils;
import com.fadcam.data.entity.VideoIndexEntity;
import com.fadcam.joyfolder.FolderIndex;
import com.fadcam.joyfolder.FolderRoles.Role;
import com.fadcam.joyfolder.JoyFolder;
import com.fadcam.joyfolder.Placement;
import com.fadcam.joyfolder.android.JoyFolderHome;
import cc.joycreator.takes.TakeFile.Category;
import cc.joycreator.takes.TakeFile.MediaType;
import com.fadcam.joyfolder.studio.RecordingsMoveRun;
import com.fadcam.utils.RecordingStoragePaths;

import java.io.File;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Looks through the folders takes are filmed into: the app's own, and the one the person chose. Not on the main thread.
 *
 * <p>What it could not read it says ({@link #unread}), so that a card taken out or a permission gone is not mistaken for films
 * thrown away.</p>
 */
public final class TakeFinder {

    private static final String TAG = "TakeFinder";
    private static final String[] ASKED = {Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE,
            Document.COLUMN_SIZE, Document.COLUMN_LAST_MODIFIED};

    public final List<VideoIndexEntity> takes = new ArrayList<>();
    /** How the addresses begin of whatever was out of reach. */
    public final List<String> unread = new ArrayList<>();

    private final Context context;
    private final long now = System.currentTimeMillis();

    private TakeFinder(Context context) { this.context = context.getApplicationContext(); }

    @NonNull public static TakeFinder look(@NonNull Context context, @NonNull SharedPreferencesManager prefs) {
        TakeFinder f = new TakeFinder(context);
        String chosen = prefs.getCustomStorageUri();
        boolean theirs = chosen != null && !chosen.isEmpty();
        boolean joy = theirs && RecordingStoragePaths.isJoyFolder(context, chosen);
        boolean open = theirs && f.mayRead(Uri.parse(chosen));
        if (open) f.picked(Uri.parse(chosen), joy);
        else if (theirs) f.unread.add(chosen);
        if (!open || joy) f.own(open);
        return f;
    }

    private void add(String uri, String name, long size, long modified, TakeKind k) {
        MediaType media = TakeKind.media(name);
        if (media == null) return;
        VideoIndexEntity e = new VideoIndexEntity();
        long named = modified > 0 ? 0 : Utils.parseTimestampFromFilename(name);
        e.uriString = uri;
        e.displayName = name;
        e.fileSize = size;
        e.lastModified = modified > 0 ? modified : named > 0 ? named : now;
        e.mediaType = media.name();
        e.category = k.category.name();
        e.cameraSubtype = k.camera.name();
        e.shotSubtype = k.shot.name();
        e.faditorSubtype = k.studio.name();
        e.indexedAt = now;
        takes.add(e);
    }

    // ---- the app's own folders

    /** @param folderRead the Joy Creator folder was looked through too, so a take's copy there is in the list */
    private void own(boolean folderRead) {
        List<File> bases = RecordingStoragePaths.getInternalBaseDirs(context);
        if (bases.isEmpty()) unread.add("file:");           // the phone's storage itself is away
        for (File b : bases) if (b.isDirectory()) own(b, null);
        if (!folderRead) return;         // the copies are not in this list: the ones inside are the ones to show
        Set<String> copied = RecordingsMoveRun.hidden(context);          // its copy in the folder is shown instead (FR2-d)
        if (!copied.isEmpty()) takes.removeIf(e -> e.uriString.startsWith("file:") && copied.contains(Uri.parse(e.uriString).getPath()));
    }

    /** {@code room}: what lies here is, or null at the top. */
    private void own(File dir, @Nullable Category room) {
        File[] all = dir.listFiles();
        if (all == null) {
            unread.add(Uri.fromFile(dir) + "/");
            return;
        }
        for (File f : all) {
            String name = f.getName();
            if (f.isDirectory()) {
                Category in = room != null ? room : TakeKind.room(name);
                if (in != null) own(f, in);
            } else if (TakeKind.media(name) != null) {
                TakeKind k = room != null ? TakeKind.filed(room, dir.getName(), name) : TakeKind.loose(name);
                add(Uri.fromFile(f).toString(), name, f.length(), f.lastModified(), k != null ? k : TakeKind.UNKNOWN);
            }
        }
    }

    // ---- the person's folder

    private static final class Doc {
        String id, name;
        boolean folder;
        long size, modified;
    }

    private boolean mayRead(Uri tree) {
        for (UriPermission p : context.getContentResolver().getPersistedUriPermissions()) {
            if (p.isReadPermission() && p.getUri().equals(tree)) return true;
        }
        return false;
    }

    /** What is in a folder, asked in one go; null, and noted, when it does not answer or not in full. */
    @Nullable private List<Doc> list(Uri tree, String folder) {
        List<Doc> all = new ArrayList<>();
        try (Cursor c = context.getContentResolver().query(DocumentsContract.buildChildDocumentsUriUsingTree(tree, folder), ASKED, null, null, null)) {
            Bundle more = c == null ? null : c.getExtras();
            if (c != null && (more == null
                    || !more.getBoolean(DocumentsContract.EXTRA_LOADING) && more.getString(DocumentsContract.EXTRA_ERROR) == null)) {
                while (c.moveToNext()) {
                    Doc d = new Doc();
                    d.id = c.getString(0);
                    d.name = c.getString(1);
                    d.folder = Document.MIME_TYPE_DIR.equals(c.getString(2));
                    d.size = c.getLong(3);           // 0 when it does not say
                    d.modified = c.getLong(4);
                    if (d.id != null && d.name != null) all.add(d);
                }
                return all;
            }
        } catch (RuntimeException e) {
            FLog.w(TAG, "a chosen folder does not answer", e);
        }
        if (!unread.contains(tree.toString())) unread.add(tree.toString());
        return null;
    }

    @Nullable private static Doc folder(List<Doc> in, String name) {
        for (Doc d : in) if (d.folder && name.equals(d.name)) return d;
        return null;
    }

    private void add(Uri tree, Doc d, @Nullable TakeKind k) {
        if (k != null) add(DocumentsContract.buildDocumentUriUsingTree(tree, d.id).toString(), d.name, d.size, d.modified, k);
    }

    private void picked(Uri tree, boolean joy) {
        List<Doc> top = list(tree, DocumentsContract.getTreeDocumentId(tree));
        if (top == null) return;
        if (joy) {
            joyFolder(tree, top);
            return;
        }
        // A folder from before the Joy Creator folder: takes lie in rooms, in it and in a folder "FadCam" in it.
        rooms(tree, top);
        Doc within = folder(top, Constants.RECORDING_DIRECTORY);
        List<Doc> old = within == null ? null : list(tree, within.id);
        if (old != null) rooms(tree, old);
    }

    private void rooms(Uri tree, List<Doc> in) {
        for (Doc d : in) {
            if (d.folder) room(tree, d, TakeKind.room(d.name));
            else {
                TakeKind k = TakeKind.loose(d.name);
                add(tree, d, k != null ? k : TakeKind.UNKNOWN);
            }
        }
    }

    /** The takes in one, and one folder deeper where front, back and so on are kept apart. */
    private void room(Uri tree, Doc dir, @Nullable Category room) {
        List<Doc> all = room == null ? null : list(tree, dir.id);
        if (all == null) return;
        boolean apart = room == Category.CAMERA || room == Category.SHOT || room == Category.FADITOR;
        for (Doc d : all) {
            if (!d.folder) add(tree, d, TakeKind.filed(room, dir.name, d.name));
            else if (apart) {
                List<Doc> in = list(tree, d.id);
                if (in != null) for (Doc f : in) if (!f.folder) add(tree, f, TakeKind.filed(room, d.name, f.name));
            }
        }
    }

    /**
     * The Joy Creator folder is the person's: takes and Studio's films lie where the person puts them, among files of their own.
     * So only what carries a name of ours or is known to come from Studio counts, in the folders where such have been seen.
     */
    private void joyFolder(Uri tree, List<Doc> top) {
        Set<String> exports = new HashSet<>(), places = new LinkedHashSet<>(), filmed = new HashSet<>();
        // A take whose file could not be given its date when it was brought in: the day it was filmed, as the Library shows it.
        java.util.Map<String, Long> made = new java.util.HashMap<>();
        places.add("");
        // A take brought in from inside the app keeps the name the person gave it (FR2-d): it is a take all the same, of the
        // kind its original was. Without this the original was hidden, the copy not counted, and the take gone from the list.
        java.util.Map<String, String> moved = RecordingsMoveRun.copies(context);
        for (String rel : moved.keySet()) places.add(Placement.parentOf(rel));
        JoyFolder jf = JoyFolderHome.open(context);
        if (jf != null) {
            for (FolderIndex.Item it : jf.index.items()) {
                String name = Placement.nameOf(it.path);
                boolean export = "export".equals(it.origin), take = "recording".equals(it.origin);
                if (export) exports.add(name);
                if (take) filmed.add(it.path);       // put there by us as a take, under whatever name
                if (it.made > 0) made.put(it.path, it.made);
                if (export || take || RecordingStoragePaths.JoyKind.ofName(name) != null) places.add(Placement.parentOf(it.path));
            }
            for (Role r : new Role[]{Role.RECORDINGS, Role.EXPORTS}) if (jf.roles.get(r) != null) places.add(jf.roles.get(r));
        }
        for (String place : places) {
            List<Doc> here = top;
            for (String part : place.isEmpty() ? new String[0] : place.split("/")) {
                Doc d = here == null ? null : folder(here, part);
                here = d == null ? null : list(tree, d.id);
            }
            if (here == null) continue;         // moved or gone since; or noted as unread
            for (Doc d : here) {
                if (d.folder) continue;
                String rel = Placement.join(place, d.name), from = moved.get(rel);
                TakeKind k = from != null ? asInside(new File(from)) : TakeKind.loose(d.name);
                Long day = made.get(rel);
                if (day != null) d.modified = day;
                add(tree, d, k != null ? k : exports.contains(d.name) ? TakeKind.EXPORT : filmed.contains(rel) ? TakeKind.UNKNOWN : null);
            }
        }
    }

    /** What a take was while it lay inside the app, read off its place there as {@link #own} reads it. */
    private static TakeKind asInside(File original) {
        File dir = original.getParentFile();
        String name = original.getName(), folder = dir == null ? null : dir.getName();
        for (int up = 0; dir != null && up < 3; up++, dir = dir.getParentFile()) {
            Category room = TakeKind.room(dir.getName());
            if (room != null) return TakeKind.filed(room, folder, name);
        }
        TakeKind k = TakeKind.loose(name);
        return k != null ? k : TakeKind.UNKNOWN;
    }
}
