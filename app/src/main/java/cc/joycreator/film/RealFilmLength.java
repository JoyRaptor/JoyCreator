package cc.joycreator.film;

import android.content.Context;
import android.media.MediaMetadataRetriever;
import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.File;
import java.io.InterruptedIOException;

/** How long a film really is now, or 0 where that is not certain: a clip may be shortened by it, so it never guesses. */
public final class RealFilmLength {
    private RealFilmLength() {}

    /** Reads the file: not on main. */
    public static long of(@NonNull Context context, @Nullable File file, @NonNull Uri uri) throws InterruptedIOException {
        if (file != null ? RawFilm.inPieces(file) : new RawFilm(context).inPieces(uri)) {
            // A film in pieces lists no length of its own; what Android says of it is often wrong.
            PieceShelf shelf = PieceShelf.get(context);
            FilmPieces pieces = file != null ? shelf.of(file) : shelf.of(context, uri);
            return pieces != null && pieces.complete ? pieces.durationUs / 1000 : 0;
        }
        MediaMetadataRetriever r = new MediaMetadataRetriever();
        try {
            if (file != null) r.setDataSource(file.getPath()); else r.setDataSource(context, uri);
            String ms = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
            return ms == null ? 0 : Long.parseLong(ms);
        } catch (RuntimeException e) {      // not there, or not a film any more
            return 0;
        } finally {
            try { r.release(); } catch (Exception ignored) { }
        }
    }
}
