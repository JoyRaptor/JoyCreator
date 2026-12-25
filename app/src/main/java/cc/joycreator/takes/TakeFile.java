package cc.joycreator.takes;

import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/** One thing the app recorded, photographed or made: where it lies, and what its folder and name say it is. */
public final class TakeFile {

    // The names of all kinds are kept in the list of takes on the phone: a new one may join, none may change.
    // ALL is no kind; it is the filter that lets every kind through.
    public enum MediaType { VIDEO, IMAGE }
    public enum Category { ALL, CAMERA, DUAL, SCREEN, FADITOR, STREAM, SHOT, MINIAPPS, UNKNOWN }
    public enum CameraSubtype { ALL, BACK, FRONT, DUAL, UNKNOWN }
    public enum ShotSubtype { ALL, BACK, SELFIE, FADREC, UNKNOWN }
    public enum FaditorSubtype { ALL, CONVERTED, MERGE, OTHER, UNKNOWN }

    @NonNull public final Uri uri;
    public final String displayName;
    public final long size;
    /** In milliseconds. */
    public final long lastModified;
    @NonNull public final Category category;
    @NonNull public final MediaType mediaType;
    @NonNull public final ShotSubtype shotSubtype;
    @NonNull public final CameraSubtype cameraSubtype;
    @NonNull public final FaditorSubtype faditorSubtype;

    /** Not looked at yet, as far as its age can tell. */
    public boolean isNew;
    /** Stands in a list for a take that is still being read. */
    public final boolean isSkeleton;

    /** A film of which nothing more is known. */
    public TakeFile(@NonNull Uri uri, String displayName, long size, long lastModified) {
        this(uri, displayName, size, lastModified, null, null, null, null, null);
    }

    /** What is null is not known; a take whose medium is not known is a film. */
    public TakeFile(@NonNull Uri uri, String displayName, long size, long lastModified, @Nullable Category category,
                @Nullable MediaType medium, @Nullable ShotSubtype shot, @Nullable CameraSubtype camera, @Nullable FaditorSubtype studio) {
        this(uri, displayName, size, lastModified, category, medium, shot, camera, studio, false);
    }

    private TakeFile(Uri uri, String displayName, long size, long lastModified, Category category, MediaType medium,
                 ShotSubtype shot, CameraSubtype camera, FaditorSubtype studio, boolean standIn) {
        this.uri = uri;
        this.displayName = displayName;
        this.size = size;
        this.lastModified = lastModified;
        this.category = or(category, Category.UNKNOWN);
        mediaType = or(medium, MediaType.VIDEO);
        shotSubtype = or(shot, ShotSubtype.UNKNOWN);
        cameraSubtype = or(camera, CameraSubtype.UNKNOWN);
        faditorSubtype = or(studio, FaditorSubtype.UNKNOWN);
        isSkeleton = standIn;
    }

    @NonNull public static TakeFile standIn() {
        return new TakeFile(Uri.EMPTY, "", 0, System.currentTimeMillis(), null, null, null, null, null, true);
    }

    private static <E> E or(@Nullable E known, E otherwise) { return known != null ? known : otherwise; }

    /** The same place is the same take, whatever is known about it. */
    @Override public boolean equals(Object o) { return o instanceof TakeFile && uri.equals(((TakeFile) o).uri); }

    @Override public int hashCode() { return uri.hashCode(); }

    @NonNull @Override public String toString() { return category + " " + mediaType + " " + displayName + " (" + size + " bytes) " + uri; }
}
