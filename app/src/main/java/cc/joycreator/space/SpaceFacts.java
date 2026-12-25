package cc.joycreator.space;

import android.content.Context;
import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;

import com.fadcam.FLog;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.data.entity.VideoIndexEntity;
import com.fadcam.joyfolder.FileKind;
import com.fadcam.joyfolder.FolderIndex;
import com.fadcam.joyfolder.InsideTakes;
import com.fadcam.joyfolder.JoyFolder;
import com.fadcam.joyfolder.Placement;
import com.fadcam.joyfolder.SpaceErrors;
import com.fadcam.joyfolder.SpaceParts;
import com.fadcam.joyfolder.SpaceParts.Part;
import com.fadcam.joyfolder.TrashBatch;
import com.fadcam.joyfolder.android.JoyFolderHome;
import com.fadcam.joyfolder.android.SafJoyFs;
import com.fadcam.joyfolder.studio.RecordingsMoveRun;
import com.fadcam.joyfolder.studio.StudioMirror;
import com.fadcam.model.TrashItem;
import com.fadcam.ui.trash.TrashRoom;
import com.fadcam.utils.RecordingStoragePaths;
import com.fadcam.utils.RecordingStoragePaths.JoyKind;
import com.fadcam.utils.StorageInfoCache;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import cc.joycreator.takes.TakeFinder;

/** What the "Films and space" page tells: what takes room, how much is left, and which films no project uses. */
final class SpaceFacts {

    private static final String TAG = "SpaceFacts";

    /** One film in the folder that no Studio project uses. */
    static final class Film {
        final String path, name;
        final Uri uri;
        final long size, made;

        Film(String path, Uri uri, long size, long made) {
            this.path = path;
            this.name = Placement.nameOf(path);
            this.uri = uri;
            this.size = size;
            this.made = made;
        }
    }

    /** The last look, shown while the next is on its way. */
    @Nullable static volatile SpaceFacts last;

    final SpaceParts parts = new SpaceParts();
    /** Biggest first. */
    final List<Film> unused = new ArrayList<>();
    long unusedBytes;
    int inTrash;
    /** Films that lie only inside the app, and go with it. */
    int inside;
    long insideBytes;
    /** Bringing those into the folder: what can go, what waits. */
    RecordingsMoveRun.Status move;
    /** A folder was chosen and does not answer: its part is not in the numbers. */
    boolean away;

    @WorkerThread
    @NonNull static SpaceFacts measure(@NonNull Context c) {
        SpaceFacts f = new SpaceFacts();
        SharedPreferencesManager prefs = SharedPreferencesManager.getInstance(c);
        f.folder(c);
        f.elsewhere(c, prefs);
        f.app(c);
        List<TrashItem> trash = TrashRoom.items(c);
        f.inTrash = trash.size();
        for (TrashItem t : trash) f.parts.add(Part.TRASH, TrashRoom.size(c, t));
        StorageInfoCache.StorageInfo room = StorageInfoCache.calculateAndCacheStorageInfo(c, prefs);
        if (room != null) f.parts.add(Part.FREE, room.availableBytes);
        f.move = RecordingsMoveRun.status(c);
        last = f;
        return f;
    }

    private void folder(Context c) {
        JoyFolder jf = JoyFolderHome.open(c);
        SafJoyFs saf = JoyFolderHome.fsOf(jf);
        away = jf == null && JoyFolderHome.isChosen(c);
        if (jf == null) return;
        try {
            jf.index.scan(jf.fs);
            Set<String> used = StudioMirror.usedByAnyProject(c);
            for (FolderIndex.Item it : jf.index.items()) {
                String name = Placement.nameOf(it.path);
                Part p = SpaceParts.partOf(name, it.origin, JoyKind.ofName(name) != null);
                parts.add(p, it.size);
                if (saf == null || p == Part.EXPORTS || FileKind.of(name) != FileKind.VIDEO) continue;
                Uri uri = saf.documentUri(it.path);
                if (used.contains(StudioMirror.usageKey(uri.toString()))) continue;
                unused.add(new Film(it.path, uri, it.size, it.modified));
                unusedBytes += it.size;
            }
            unused.sort((a, b) -> Long.compare(b.size, a.size));
        } catch (IOException | RuntimeException e) {
            FLog.w(TAG, "the folder could not be measured", e);
            away = true;
        }
    }

    /** Films sent to a place of their own, such as a memory card. */
    private void elsewhere(Context c, SharedPreferencesManager prefs) {
        String place = prefs.getCustomStorageUri();
        if (place == null || place.isEmpty() || RecordingStoragePaths.isJoyFolder(c, place)) return;
        for (VideoIndexEntity t : TakeFinder.look(c, prefs).takes) {
            if (t.uriString == null || t.uriString.startsWith("file:")) continue;      // inside the app: counted there
            parts.add(RecordingStoragePaths.Category.FADITOR.name().equals(t.category) ? Part.EXPORTS : Part.FILMS, t.fileSize);
        }
    }

    private void app(Context c) {
        parts.add(Part.PREVIEWS, Previews.size(c));
        List<File> takes = InsideTakes.list(RecordingStoragePaths.getInternalBaseDirs(c));
        Set<String> copied = RecordingsMoveRun.hidden(c);            // safe in the folder already; these only wait for their day (FR2-d)
        takes.removeIf(f -> copied.contains(f.getPath()));
        inside = takes.size();
        insideBytes = InsideTakes.bytes(takes);
        parts.add(Part.FILMS, insideBytes);
        long projects = Previews.sizeOf(new File(c.getFilesDir(), "faditor/projects"));
        long drawings = Previews.sizeOf(c.getExternalFilesDir("joybrush"));
        parts.add(Part.PROJECTS, projects);
        parts.add(Part.DRAWINGS, drawings);
        long all = Previews.sizeOf(c.getFilesDir()) + Previews.sizeOf(c.getExternalFilesDir(null));
        parts.add(Part.OTHER, all - Previews.inFiles(c) - insideBytes - projects - drawings - TrashRoom.appBytes(c));
    }

    /**
     * Moves films to the Trash and says in words how it went. Whether a project uses one is asked again now: it may have begun
     * to since the page was measured, and that one stays.
     */
    @WorkerThread
    @NonNull static String toTrash(@NonNull Context c, @NonNull List<String> paths) {
        try {
            JoyFolder jf = JoyFolderHome.open(c);
            SafJoyFs saf = JoyFolderHome.fsOf(jf);
            if (jf == null || saf == null) throw new IOException("folder not reachable");
            Set<String> used = StudioMirror.usedByAnyProject(c), now = new HashSet<>();
            for (String p : paths) if (used.contains(StudioMirror.usageKey(saf.documentUri(p).toString()))) now.add(p);
            boolean[] ticked = new boolean[paths.size()];
            Arrays.fill(ticked, true);
            TrashBatch.Plan plan = TrashBatch.plan(paths, ticked, now);
            return TrashBatch.summary(TrashBatch.run(jf, plan.toTrash, System.currentTimeMillis()), plan.inUse.size());
        } catch (Exception e) {
            return "Couldn't move them: " + SpaceErrors.plainHere(e) + ". Nothing was lost.";
        }
    }
}
