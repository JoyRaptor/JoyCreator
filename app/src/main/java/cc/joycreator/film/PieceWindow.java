package cc.joycreator.film;

import android.content.Context;
import android.media.MediaDataSource;
import android.net.Uri;
import android.os.ParcelFileDescriptor;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;

import com.fadcam.utils.SafPaths;

import java.io.Closeable;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.util.Arrays;

/**
 * Any moment of a recording in pieces for Android's own reader, which can only read such a film from its start. It is
 * given the film with everything between its opening and the piece that is wanted marked as one stretch of empty room, so
 * it steps over that at once and every place in the file stays what it was.
 */
public final class PieceWindow implements Closeable {
    private final FilmPieces pieces;
    private final FileInputStream in;
    private final FileChannel film;

    /** Null when the film is not in pieces, or cannot be read. */
    @WorkerThread
    @Nullable
    public static PieceWindow of(@NonNull Context c, @NonNull Uri link) throws IOException {
        if (!new RawFilm(c).inPieces(link)) return null;
        File file = SafPaths.fileOf(link);
        PieceShelf shelf = PieceShelf.get(c.getApplicationContext());
        FilmPieces p = file != null ? shelf.of(file) : shelf.of(c, link);
        if (p == null || p.count == 0) return null;
        if (file != null) return new PieceWindow(p, new FileInputStream(file));
        ParcelFileDescriptor fd = c.getContentResolver().openFileDescriptor(link, "r");
        return fd == null ? null : new PieceWindow(p, new ParcelFileDescriptor.AutoCloseInputStream(fd));
    }

    private PieceWindow(FilmPieces pieces, FileInputStream in) {
        this.pieces = pieces;
        this.in = in;
        film = in.getChannel();
    }

    public long lengthUs() { return pieces.durationUs; }

    /** The film as if the piece that plays at {@code us} were its first. Good until this is closed. */
    @NonNull
    public MediaDataSource at(long us) throws IOException {
        int i = Arrays.binarySearch(pieces.startUs, us);
        if (i < 0) i = Math.max(0, -i - 2);
        long first = pieces.at[0], wanted = pieces.at[i], end = film.size();
        ByteBuffer room = ByteBuffer.allocate(16);           // a box of its own kind of size: 1, "free", then how long it is
        room.putInt(1).put(new byte[]{'f', 'r', 'e', 'e'}).putLong(wanted - first);
        boolean skips = wanted - first >= room.capacity();
        return new MediaDataSource() {
            @Override public int readAt(long at, byte[] into, int offset, int size) throws IOException {
                if (at >= end) return -1;
                int n = (int) Math.min(size, end - at);
                if (n <= 0) return 0;
                n = film.read(ByteBuffer.wrap(into, offset, n), at);
                for (int k = 0; skips && k < room.capacity(); k++) {
                    long to = first + k - at;
                    if (to >= 0 && to < n) into[offset + (int) to] = room.get(k);
                }
                return n;
            }

            @Override public long getSize() { return end; }
            @Override public void close() { }
        };
    }

    @Override public void close() throws IOException { in.close(); }
}
