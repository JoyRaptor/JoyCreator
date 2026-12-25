package cc.joycreator.space;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.R;
import com.fadcam.joyfolder.studio.ShareInbox;
import com.fadcam.ui.faditor.export.ExportService;

import java.io.File;

/** What the app keeps and makes again when it is needed: waveforms, small pictures, playback copies. Not on the main thread. */
public final class Previews {

    private static final String[] IN_FILES = {
            "faditor/remuxed", "faditor/chunks", "export_silence", "waveform_legacy", "waveform_bands", "pcmscrub", "vidthumb",
    };

    private Previews() { }

    /** The part of {@link #size} that lies among the app's lasting files. */
    public static long inFiles(@NonNull Context c) {
        long n = 0;
        for (String d : IN_FILES) n += sizeOf(new File(c.getFilesDir(), d));
        return n;
    }

    public static long size(@NonNull Context c) {
        return inFiles(c) + sizeOf(c.getCacheDir()) + sizeOf(c.getExternalCacheDir());
    }

    /** Why they are in use now (words to say), or 0. Main thread. */
    public static int inUse(@NonNull Context c) {
        if (ExportService.isRunning(c)) return R.string.space_export_running;
        return ShareInbox.openProjectId() != null ? R.string.space_close_project_first : 0;
    }

    /** Clears them all; how many bytes that gave back. */
    public static long clear(@NonNull Context c) {
        long freed = 0;
        for (String d : IN_FILES) freed += empty(new File(c.getFilesDir(), d));
        return freed + empty(c.getCacheDir()) + empty(c.getExternalCacheDir());
    }

    /** What is inside a folder goes, not the folder itself. */
    private static long empty(@Nullable File dir) {
        long freed = 0;
        File[] kids = dir == null ? null : dir.listFiles();
        if (kids == null) return 0;
        for (File k : kids) {
            if (k.isDirectory()) {
                freed += empty(k);
                k.delete();
            } else {
                long n = k.length();
                if (k.delete()) freed += n;
            }
        }
        return freed;
    }

    public static long sizeOf(@Nullable File f) {
        if (f == null || !f.exists()) return 0;
        if (f.isFile()) return f.length();
        long n = 0;
        File[] kids = f.listFiles();
        if (kids != null) for (File k : kids) n += sizeOf(k);
        return n;
    }
}
