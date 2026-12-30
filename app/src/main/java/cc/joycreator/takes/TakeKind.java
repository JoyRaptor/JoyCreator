package cc.joycreator.takes;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.Constants;
import cc.joycreator.takes.TakeFile.CameraSubtype;
import cc.joycreator.takes.TakeFile.Category;
import cc.joycreator.takes.TakeFile.FaditorSubtype;
import cc.joycreator.takes.TakeFile.MediaType;
import cc.joycreator.takes.TakeFile.ShotSubtype;
import com.fadcam.utils.RecordingStoragePaths.JoyKind;

import java.util.Locale;

/** What a take is, told by the folder it lies in and by its name: names of today ("Front camera 2026-12-25 ...") and of before. */
final class TakeKind {

    /** Neither the folder nor the name says. */
    static final TakeKind UNKNOWN = new TakeKind(Category.UNKNOWN, null, null);
    /** A film Studio put into the folder under a name of the person's own. */
    static final TakeKind EXPORT = new TakeKind(Category.FADITOR, null, null);

    @NonNull final Category category;
    @NonNull final CameraSubtype camera;
    @NonNull final ShotSubtype shot;
    @NonNull final FaditorSubtype studio;

    private TakeKind(Category category, @Nullable String folder, @Nullable String name) {
        JoyKind says = JoyKind.ofName(name);
        this.category = category;
        camera = category != Category.CAMERA ? CameraSubtype.UNKNOWN
                : is(folder, Constants.RECORDING_SUBDIR_CAMERA_FRONT) ? CameraSubtype.FRONT
                : is(folder, Constants.RECORDING_SUBDIR_CAMERA_DUAL) ? CameraSubtype.DUAL
                : is(folder, Constants.RECORDING_SUBDIR_CAMERA_BACK) ? CameraSubtype.BACK
                : says == JoyKind.FRONT_CAMERA ? CameraSubtype.FRONT
                : says == JoyKind.DUAL_CAMERA || starts(name, "DualCam_") ? CameraSubtype.DUAL : CameraSubtype.BACK;
        shot = category != Category.SHOT ? ShotSubtype.UNKNOWN
                : is(folder, Constants.RECORDING_SUBDIR_SHOT_SELFIE) ? ShotSubtype.SELFIE
                : is(folder, Constants.RECORDING_SUBDIR_SHOT_FADREC) ? ShotSubtype.FADREC
                : is(folder, Constants.RECORDING_SUBDIR_SHOT_BACK) ? ShotSubtype.BACK
                : says == JoyKind.SELFIE || starts(name, Constants.RECORDING_FILE_PREFIX_FADSHOT + "Selfie_") ? ShotSubtype.SELFIE
                : says == JoyKind.SCREENSHOT || starts(name, Constants.RECORDING_FILE_PREFIX_FADSHOT + "FadRec_") ? ShotSubtype.FADREC
                : ShotSubtype.BACK;
        studio = category != Category.FADITOR ? FaditorSubtype.UNKNOWN
                : is(folder, Constants.RECORDING_SUBDIR_FADITOR_CONVERTED) ? FaditorSubtype.CONVERTED
                : is(folder, Constants.RECORDING_SUBDIR_FADITOR_MERGE) ? FaditorSubtype.MERGE
                : says == JoyKind.CONVERTED || starts(name, Constants.RECORDING_FILE_PREFIX_FADITOR_STANDARD) ? FaditorSubtype.CONVERTED
                : says == JoyKind.MERGED || starts(name, Constants.RECORDING_FILE_PREFIX_FADITOR_MERGE) ? FaditorSubtype.MERGE
                : FaditorSubtype.OTHER;
    }

    private static boolean is(@Nullable String folder, String one) { return one.equalsIgnoreCase(folder); }

    private static boolean starts(@Nullable String name, String with) { return name != null && name.startsWith(with); }

    /** A picture, a film, or null: no take at all. A film still being put together is none yet. */
    @Nullable static MediaType media(@Nullable String name) {
        if (name == null || name.startsWith("temp_")) return null;
        String n = name.toLowerCase(Locale.ROOT);
        if (n.endsWith("." + Constants.RECORDING_FILE_EXTENSION)) return MediaType.VIDEO;
        return n.endsWith(".jpg") || n.endsWith(".jpeg") || n.endsWith(".png") || n.endsWith(".webp") ? MediaType.IMAGE : null;
    }

    /** What the takes in this folder are, or null when it is none of ours. */
    @Nullable static Category room(@Nullable String folder) {
        return is(folder, Constants.RECORDING_SUBDIR_CAMERA) || is(folder, Constants.RECORDING_SUBDIR_DUAL) ? Category.CAMERA
                : is(folder, Constants.RECORDING_SUBDIR_SCREEN) ? Category.SCREEN
                : is(folder, Constants.RECORDING_SUBDIR_FADITOR) ? Category.FADITOR
                : is(folder, Constants.RECORDING_SUBDIR_STREAM) ? Category.STREAM
                : is(folder, Constants.RECORDING_SUBDIR_SHOT) ? Category.SHOT
                : is(folder, Constants.RECORDING_SUBDIR_MINIAPPS) ? Category.MINIAPPS : null;
    }

    /** One in such a room; {@code folder} is the innermost it lies in. */
    @NonNull static TakeKind filed(@NonNull Category room, @NonNull String folder, @NonNull String name) {
        return new TakeKind(room, folder, name);
    }

    /** One in no room, by its name alone, or null when that is no name of ours. */
    @Nullable static TakeKind loose(@NonNull String name) {
        Category c = starts(name, Constants.RECORDING_DIRECTORY + "_") || starts(name, "DualCam_") ? Category.CAMERA
                : starts(name, Constants.RECORDING_FILE_PREFIX_FADREC) ? Category.SCREEN
                : starts(name, "Faditor_") ? Category.FADITOR
                : starts(name, "Stream_") ? Category.STREAM
                : starts(name, Constants.RECORDING_FILE_PREFIX_FADSHOT) ? Category.SHOT : of(JoyKind.ofName(name));
        return c == null ? null : new TakeKind(c, null, name);
    }

    @Nullable private static Category of(@Nullable JoyKind k) {
        if (k == null) return null;
        switch (k) {
            case CAMERA: case FRONT_CAMERA: case DUAL_CAMERA: return Category.CAMERA;
            case SCREEN: return Category.SCREEN;
            case STREAM: return Category.STREAM;
            case PHOTO: case SELFIE: case SCREENSHOT: return Category.SHOT;
            default: return Category.FADITOR;
        }
    }
}
