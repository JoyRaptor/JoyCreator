package com.fadcam.utils;

import android.content.Context;
import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.documentfile.provider.DocumentFile;

import com.fadcam.BuildConfig;
import com.fadcam.Constants;
import com.fadcam.joyfolder.FolderRoles;
import com.fadcam.joyfolder.JoyFolder;
import com.fadcam.joyfolder.ReadableNames;
import com.fadcam.joyfolder.android.JoyFolderHome;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.TimeZone;

/**
 * Where a take is written, and under what name. In the Joy Creator folder all lie together under names that say what they are; in
 * the app's own folder, and in one picked in older days, each kind has a room of its own. Any of these may be null: the place is
 * out of reach, and the recorder goes on to the next. {@code cc.joycreator.takes.TakeFinder} finds them again.
 */
public final class RecordingStoragePaths {

    /** The rooms, and what their folders are called. */
    public enum Category {
        CAMERA(Constants.RECORDING_SUBDIR_CAMERA), SCREEN(Constants.RECORDING_SUBDIR_SCREEN), FADITOR(Constants.RECORDING_SUBDIR_FADITOR),
        STREAM(Constants.RECORDING_SUBDIR_STREAM), SHOT(Constants.RECORDING_SUBDIR_SHOT);

        final String folder;

        Category(String folder) { this.folder = folder; }
    }

    public enum CameraSource {
        BACK(Constants.RECORDING_SUBDIR_CAMERA_BACK), FRONT(Constants.RECORDING_SUBDIR_CAMERA_FRONT), DUAL(Constants.RECORDING_SUBDIR_CAMERA_DUAL);

        final String folder;

        CameraSource(String folder) { this.folder = folder; }
    }

    public enum ShotSource {
        BACK(Constants.RECORDING_SUBDIR_SHOT_BACK), SELFIE(Constants.RECORDING_SUBDIR_SHOT_SELFIE), FADREC(Constants.RECORDING_SUBDIR_SHOT_FADREC);

        final String folder;

        ShotSource(String folder) { this.folder = folder; }
    }

    public enum FaditorOutputType {
        CONVERTED(Constants.RECORDING_SUBDIR_FADITOR_CONVERTED), MERGE(Constants.RECORDING_SUBDIR_FADITOR_MERGE);

        final String folder;

        FaditorOutputType(String folder) { this.folder = folder; }
    }

    private RecordingStoragePaths() {}

    // ---- the app's own folder

    /**
     * Where new recordings go inside the app when no Joy Creator folder is set: {@code files/Joy Creator/} (FR2-d, 12-11; it was
     * {@code files/FadCam/}). Takes made before stay in {@link #getLegacyInternalBaseDir} and are still read from there: every
     * reader lists {@link #getInternalBaseDirs}, so nothing goes missing whether or not they are ever moved.
     */
    @Nullable
    public static File getInternalBaseDir(@NonNull Context context) {
        File external = context.getExternalFilesDir(null);
        if (external == null) return null;
        return new File(external, Constants.PUBLIC_FOLDER_NAME);
    }

    /** The app's old recordings folder, {@code files/FadCam/}: read, never written (FR2-d). */
    @Nullable
    public static File getLegacyInternalBaseDir(@NonNull Context context) {
        File external = context.getExternalFilesDir(null);
        if (external == null) return null;
        return new File(external, Constants.RECORDING_DIRECTORY);
    }

    /** Every folder inside the app that holds recordings, the new one first; empty when storage is missing. */
    @NonNull
    public static List<File> getInternalBaseDirs(@NonNull Context context) {
        List<File> out = new ArrayList<>(2);
        File now = getInternalBaseDir(context), old = getLegacyInternalBaseDir(context);
        if (now != null) out.add(now);
        if (old != null) out.add(old);
        return out;
    }

    @Nullable public static File getInternalCategoryDir(@NonNull Context c, @NonNull Category room, boolean make) {
        return in(getInternalBaseDir(c), room.folder, make);
    }

    @Nullable public static File getInternalCameraSourceDir(@NonNull Context c, @NonNull CameraSource from, boolean make) {
        return in(getInternalCategoryDir(c, Category.CAMERA, make), from.folder, make);
    }

    @Nullable public static File getInternalShotSourceDir(@NonNull Context c, @NonNull ShotSource from, boolean make) {
        return in(getInternalCategoryDir(c, Category.SHOT, make), from.folder, make);
    }

    @Nullable public static File getInternalFaditorOutputDir(@NonNull Context c, @NonNull FaditorOutputType what, boolean make) {
        return in(getInternalCategoryDir(c, Category.FADITOR, make), what.folder, make);
    }

    @Nullable private static File in(@Nullable File dir, String folder, boolean make) {
        if (dir == null) return null;
        File f = new File(dir, folder);
        return !make || f.exists() || f.mkdirs() || f.exists() ? f : null;      // another recorder may have made it meanwhile
    }

    // ---- a folder of the person's; the whole of the Joy Creator folder is one room

    @Nullable public static DocumentFile getSafCategoryDir(@NonNull Context c, @Nullable String tree, @NonNull Category room, boolean make) {
        return picked(c, tree, room, null, make);
    }

    @Nullable public static DocumentFile getSafCameraSourceDir(@NonNull Context c, @Nullable String tree, @NonNull CameraSource from, boolean make) {
        return picked(c, tree, Category.CAMERA, from.folder, make);
    }

    @Nullable public static DocumentFile getSafShotSourceDir(@NonNull Context c, @Nullable String tree, @NonNull ShotSource from, boolean make) {
        return picked(c, tree, Category.SHOT, from.folder, make);
    }

    @Nullable public static DocumentFile getSafFaditorOutputDir(@NonNull Context c, @Nullable String tree, @NonNull FaditorOutputType what, boolean make) {
        return picked(c, tree, Category.FADITOR, what.folder, make);
    }

    @Nullable private static DocumentFile picked(Context c, @Nullable String tree, Category room, @Nullable String part, boolean make) {
        DocumentFile joy = joyRecordingsDir(c, tree);
        if (joy != null) return joy;
        DocumentFile base = getSafBaseDir(c, tree);
        DocumentFile dir = base == null ? null : findOrCreateChildDirectory(base, room.folder, make);
        return dir == null || part == null ? dir : findOrCreateChildDirectory(dir, part, make);
    }

    /** The folder itself, if it is there and may be written to. */
    @Nullable private static DocumentFile getSafBaseDir(Context c, @Nullable String tree) {
        if (tree == null || tree.isEmpty()) return null;
        try {
            DocumentFile dir = DocumentFile.fromTreeUri(c, Uri.parse(tree));
            return dir != null && dir.exists() && dir.canWrite() ? dir : null;
        } catch (RuntimeException e) {          // no folder's address, or no longer ours to open
            return null;
        }
    }

    @Nullable public static DocumentFile findOrCreateChildDirectory(@NonNull DocumentFile dir, @NonNull String name, boolean make) {
        for (DocumentFile d : dir.listFiles()) if (name.equals(d.getName()) && d.isDirectory()) return d;
        return make ? dir.createDirectory(name) : null;
    }

    // ---- the Joy Creator folder, and names

    /** What a recording is, and the words its file name starts with in the Joy Creator folder. */
    public enum JoyKind {
        CAMERA("Camera"),
        FRONT_CAMERA("Front camera"),
        DUAL_CAMERA("Dual camera"),
        SCREEN("Screen recording"),
        STREAM("Stream"),
        PHOTO("Photo"),
        SELFIE("Selfie"),
        SCREENSHOT("Screenshot"),
        CONVERTED("Converted"),
        MERGED("Merged");

        public final String label;

        JoyKind(String label) {
            this.label = label;
        }

        /** The kind a readable name starts with ("Screen recording 2026-…"), or null for any other name. */
        @Nullable
        public static JoyKind ofName(@Nullable String fileName) {
            if (fileName == null) return null;
            JoyKind best = null;
            for (JoyKind k : values()) {
                if (fileName.startsWith(k.label + " ") && (best == null || k.label.length() > best.label.length())) {
                    best = k;
                }
            }
            return best;
        }
    }

    /** True when {@code treeUriString} is the user's Joy Creator folder. */
    public static boolean isJoyFolder(@NonNull Context context, @Nullable String treeUriString) {
        if (treeUriString == null || treeUriString.isEmpty()) return false;
        Uri joy = JoyFolderHome.treeUri(context);
        return joy != null && joy.toString().equals(treeUriString);
    }

    /** Where recordings go inside the Joy Creator folder: its Recordings folder if the user has one, else the top. */
    @NonNull
    private static String joyRecordingsRel(@NonNull Context context) {
        JoyFolder jf = JoyFolderHome.open(context);
        if (jf == null) return "";
        try {
            if (jf.roles.reconcile(jf.fs)) jf.saveRoles();   // a Recordings folder made a moment ago counts
        } catch (Exception ignored) {
        }
        String rel = jf.roles.get(FolderRoles.Role.RECORDINGS);
        return rel == null ? "" : rel;
    }

    @Nullable
    private static DocumentFile joyRecordingsDir(@NonNull Context context, @Nullable String treeUriString) {
        if (!isJoyFolder(context, treeUriString)) return null;
        DocumentFile dir = getSafBaseDir(context, treeUriString);
        if (dir == null) return null;
        String rel = joyRecordingsRel(context);
        if (rel.isEmpty()) return dir;
        for (String part : rel.split("/")) {
            DocumentFile child = findOrCreateChildDirectory(dir, part, false);
            if (child == null) return getSafBaseDir(context, treeUriString);   // gone: back to the top
            dir = child;
        }
        return dir;
    }

    /**
     * The name for a new recording anywhere: inside the Joy Creator folder the folder's own free name, outside it
     * (another picked folder, or inside the app when the folder cannot be reached) the same readable shape,
     * "Camera 2026-12-09 11.30.mp4". FadCam_, FadRec_, FadShot_ and Faditor_ names are only read now (FR2-b, 12-09).
     * Outside the folder the minute can repeat: plain files go through {@code ExportNames.freeFile}; a picked folder
     * and MediaStore number a clash themselves.
     */
    @NonNull
    public static String recordingName(@NonNull Context context, @Nullable String treeUriString,
                                       @NonNull JoyKind kind, int part, @NonNull String ending) {
        String joy = joyRecordingName(context, treeUriString, kind, part, ending);
        if (joy != null) return joy;
        return checkPrefix(context) + ReadableNames.recording(kind.label, System.currentTimeMillis(),
                TimeZone.getDefault(), (part > 1 ? " part " + part : "") + ending);
    }

    /**
     * The file name for a new recording when it goes into the Joy Creator folder, or null when it
     * doesn't (the caller keeps its usual name). Unique in its folder: a second take in the same
     * minute becomes "… 14.32 2.mp4".
     *
     * @param part   0 or 1 for the first piece of a recording, 2+ for the pieces after a split
     * @param ending including its dot, e.g. ".mp4"
     */
    @Nullable
    public static String joyRecordingName(@NonNull Context context, @Nullable String treeUriString,
                                          @NonNull JoyKind kind, int part, @NonNull String ending) {
        if (!isJoyFolder(context, treeUriString)) return null;
        String name = checkPrefix(context) + ReadableNames.recording(kind.label, System.currentTimeMillis(),
                TimeZone.getDefault(), (part > 1 ? " part " + part : "") + ending);
        JoyFolder jf = JoyFolderHome.open(context);
        if (jf == null) return name;
        try {
            return jf.freeName(joyRecordingsRel(context), name);
        } catch (Exception e) {
            return name;
        }
    }

    /**
     * Debug builds only: "TEST " before a take's name while a phone check has switched it on
     * (debug TakeNameProbe), so the check may delete its own takes under tools/phone-delete-guard.ps1 on every phone.
     * Always "" in a release build.
     */
    static String checkPrefix(@NonNull Context context) {
        if (!BuildConfig.DEBUG) return "";
        try {
            return context.getSharedPreferences("debug_checks", Context.MODE_PRIVATE)
                    .getBoolean("test_take_names", false) ? "TEST " : "";
        } catch (Exception e) {
            return "";
        }
    }
}
