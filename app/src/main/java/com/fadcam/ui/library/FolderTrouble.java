package com.fadcam.ui.library;

import android.content.Context;
import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.joyfolder.FileKind;
import com.fadcam.joyfolder.FolderIndex;
import com.fadcam.joyfolder.JoyFolder;
import com.fadcam.joyfolder.Placement;
import com.fadcam.joyfolder.android.SafJoyFs;
import com.fadcam.joyfolder.studio.AvatarBundleFile;
import com.fadcam.joyfolder.studio.StudioMirror;

import java.io.InputStream;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import cc.joycreator.joybrush.android.library.DrawingLibrary;

/**
 * LIB-MESS (12-23): the Library shows the app's own projects, drawings and characters and leaves out their files in the
 * folder, which are the same things. A file that is NOT the same thing was left out as well, without a word: one that is
 * damaged or half copied, and a second copy the person made. Those get a card that says which it is.
 *
 * <p>One is made for each read of the folder; run on the folder thread.</p>
 */
final class FolderTrouble {

    private final Context context;
    private final JoyFolder jf;
    private Map<String, String> projectPlaces;
    private DrawingLibrary.FolderLook drawings;
    private final Set<String> characters = new HashSet<>();

    /** Whose file it is, by path, size and date: read once, not at every visit. Files that say nothing are asked again. */
    private static final Map<String, String> IDS = new ConcurrentHashMap<>();

    FolderTrouble(@NonNull Context context, @NonNull JoyFolder jf) {
        this.context = context;
        this.jf = jf;
    }

    static boolean mayHave(@NonNull FileKind kind) {
        return kind == FileKind.PROJECT || kind == FileKind.DRAWING || kind == FileKind.AVATAR;
    }

    @Nullable
    LibraryItem.Trouble of(@NonNull FolderIndex.Item fi, @NonNull FileKind kind) {
        if (kind == FileKind.DRAWING) {
            if (drawings == null) drawings = DrawingLibrary.folderLook(context, jf);
            int t = drawings.troubleOf(fi);
            return t == 1 ? LibraryItem.Trouble.UNREADABLE : t == 2 ? LibraryItem.Trouble.COPY : null;
        }
        String id = idIn(fi, kind);
        if (id == null) return LibraryItem.Trouble.UNREADABLE;
        if (kind == FileKind.AVATAR) return characters.add(id) ? null : LibraryItem.Trouble.COPY;
        if (projectPlaces == null) projectPlaces = StudioMirror.projectPlaces(jf);
        String place = projectPlaces.get(id);
        return place != null && !place.equals(fi.path) && jf.index.get(place) != null ? LibraryItem.Trouble.COPY : null;
    }

    @Nullable
    private String idIn(@NonNull FolderIndex.Item fi, @NonNull FileKind kind) {
        String key = fi.path + "|" + fi.size + "|" + fi.modified;
        String id = IDS.get(key);
        if (id != null) return id;
        if (kind == FileKind.PROJECT) {
            id = FolderReader.readProjectId(jf, fi.path);
        } else {
            try (InputStream in = jf.fs.open(fi.path)) {
                AvatarBundleFile.Head h = AvatarBundleFile.headOf(in);
                id = h == null ? null : h.shortId();
            } catch (Exception e) {
                id = null;
            }
        }
        if (id != null) IDS.put(key, id);
        return id;
    }

    /** A card for a file like this: its own name and size, no picture. */
    @NonNull
    static LibraryItem card(@NonNull SafJoyFs saf, @NonNull FolderIndex.Item fi, @NonNull FileKind kind,
                            @NonNull LibraryItem.Trouble trouble) throws Exception {
        String file = Placement.nameOf(fi.path);
        LibraryItem it = new LibraryItem("folder:" + fi.path, LibraryClassifier.kindOf(file, fi.origin, LibraryClassifier.Capture.NONE),
                FileKind.baseOf(file), fi.modified, fi.size, LibraryClassifier.isSharedIn(fi.origin));
        it.fileKind = kind;
        it.fileName = file;
        it.folderPath = fi.path;
        it.trouble = trouble;
        Uri doc = saf.documentUri(fi.path);
        it.uri = doc == null ? null : doc.toString();
        return it;
    }
}
