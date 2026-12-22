package cc.joycreator.fleet;

import android.content.Context;
import android.net.Uri;
import android.os.ParcelFileDescriptor;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.documentfile.provider.DocumentFile;

import com.fadcam.FLog;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.data.FastFileScanner;
import com.fadcam.data.entity.VideoIndexEntity;
import com.fadcam.ui.faditor.export.ExportNames;
import com.fadcam.utils.RecordingStoragePaths;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/** The files of a take: finding the ones just filmed, reading one in pieces, putting one that arrived away. */
final class TakeFiles {

    private static final String TAG = "TakeFiles";

    private TakeFiles() {}

    /** What the recorder wrote since {@code wallMs}, oldest first (a long take may be in parts). */
    @NonNull
    static List<String> since(@NonNull Context c, long wallMs, @NonNull Collection<String> notThese) {
        List<VideoIndexEntity> found = new ArrayList<>();
        for (VideoIndexEntity e : new FastFileScanner(c).scanAll(SharedPreferencesManager.getInstance(c))) {
            boolean filmed = "CAMERA".equals(e.category) || "STREAM".equals(e.category);
            // A folder's clock may count whole seconds only, so a file can look up to a second older than it is.
            if (filmed && "VIDEO".equals(e.mediaType) && e.fileSize > 0 && e.lastModified >= wallMs - 1000L
                    && !notThese.contains(e.uriString)) {
                found.add(e);
            }
        }
        found.sort((a, b) -> a.lastModified != b.lastModified ? Long.compare(a.lastModified, b.lastModified)
                : String.valueOf(a.displayName).compareTo(String.valueOf(b.displayName)));
        List<String> out = new ArrayList<>();
        for (VideoIndexEntity e : found) out.add(e.uriString);
        return out;
    }

    static long size(@NonNull Context c, @NonNull String uri) {
        try (ParcelFileDescriptor p = c.getContentResolver().openFileDescriptor(Uri.parse(uri), "r")) {
            return p == null ? -1 : p.getStatSize();
        } catch (Exception e) {
            return -1;
        }
    }

    /** Piece {@code n} of a file; null past its end or when it cannot be read. */
    @Nullable
    static byte[] piece(@NonNull Context c, @NonNull String uri, int n) {
        try (ParcelFileDescriptor p = c.getContentResolver().openFileDescriptor(Uri.parse(uri), "r")) {
            if (p == null) return null;
            long from = (long) n * FleetHost.PIECE, size = p.getStatSize();
            if (from >= size) return null;
            ByteBuffer b = ByteBuffer.allocate((int) Math.min(FleetHost.PIECE, size - from));
            try (FileInputStream in = new FileInputStream(p.getFileDescriptor())) {
                FileChannel ch = in.getChannel();
                while (b.hasRemaining()) {
                    int got = ch.read(b, from + b.position());
                    if (got < 0) return null;
                }
            }
            return b.array();
        } catch (Exception e) {
            FLog.w(TAG, "piece: " + e.getMessage());
            return null;
        }
    }

    /** Put a file that arrived where this phone's own recordings go, named after the phone that filmed it. */
    @NonNull
    static String keep(@NonNull Context c, @NonNull File arrived, @NonNull String phone, int part) throws IOException {
        SharedPreferencesManager p = SharedPreferencesManager.getInstance(c);
        String words = phone.replaceAll("[\\\\/:*?\"<>|.\\p{C}]", " ").replaceAll("\\s+", " ").trim();
        String ending = (words.isEmpty() ? "" : " " + words) + ".mp4";
        String tree = SharedPreferencesManager.STORAGE_MODE_CUSTOM.equals(p.getStorageMode()) ? p.getCustomStorageUri() : null;
        if (tree != null) {
            DocumentFile dir = RecordingStoragePaths.getSafCameraSourceDir(c, tree, RecordingStoragePaths.CameraSource.BACK, true);
            DocumentFile f = dir == null ? null : dir.createFile("video/mp4",
                    RecordingStoragePaths.recordingName(c, tree, RecordingStoragePaths.JoyKind.CAMERA, part, ending));
            if (f != null) {
                try (InputStream in = new FileInputStream(arrived);
                     OutputStream out = c.getContentResolver().openOutputStream(f.getUri(), "w")) {
                    if (out == null) throw new IOException("no way to write there");
                    byte[] buf = new byte[256 * 1024];
                    for (int n; (n = in.read(buf)) > 0; ) out.write(buf, 0, n);
                } catch (IOException e) {
                    f.delete();              // half a copy is no copy; the whole one is still in arrived
                    throw e;
                }
                if (size(c, f.getUri().toString()) != arrived.length()) {
                    f.delete();
                    throw new IOException("the copy is not whole");
                }
                if (!arrived.delete()) FLog.w(TAG, "left over: " + arrived.getName());
                return f.getUri().toString();
            }
            FLog.w(TAG, "the folder cannot be written; keeping the angle inside the app");
        }
        File dir = RecordingStoragePaths.getInternalCameraSourceDir(c, RecordingStoragePaths.CameraSource.BACK, true);
        if (dir == null) throw new IOException("no storage");
        File to = ExportNames.freeFile(dir, RecordingStoragePaths.recordingName(c, null, RecordingStoragePaths.JoyKind.CAMERA, part, ending));
        if (!arrived.renameTo(to)) {
            try (InputStream in = new FileInputStream(arrived); OutputStream out = new FileOutputStream(to)) {
                byte[] buf = new byte[256 * 1024];
                for (int n; (n = in.read(buf)) > 0; ) out.write(buf, 0, n);
            }
            if (to.length() != arrived.length()) throw new IOException("the copy is not whole");
            if (!arrived.delete()) FLog.w(TAG, "left over: " + arrived.getName());
        }
        return Uri.fromFile(to).toString();
    }
}
