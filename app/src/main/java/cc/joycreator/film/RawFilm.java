package cc.joycreator.film;

import android.content.Context;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.ParcelFileDescriptor;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.OptIn;
import androidx.media3.common.MediaItem;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.datasource.DataSource;
import androidx.media3.datasource.DefaultDataSource;
import androidx.media3.datasource.FileDataSource;
import androidx.media3.exoplayer.source.MediaSource;
import androidx.media3.exoplayer.source.ProgressiveMediaSource;
import androidx.media3.extractor.ChunkIndex;
import androidx.media3.extractor.Extractor;
import androidx.media3.extractor.ExtractorInput;
import androidx.media3.extractor.ExtractorOutput;
import androidx.media3.extractor.PositionHolder;
import androidx.media3.extractor.SeekMap;
import androidx.media3.extractor.SniffFailure;
import androidx.media3.extractor.ForwardingTrackOutput;
import androidx.media3.extractor.TrackOutput;
import androidx.media3.extractor.mp4.FragmentedMp4Extractor;
import androidx.media3.extractor.text.DefaultSubtitleParserFactory;

import com.fadcam.FLog;
import com.fadcam.utils.SafPaths;
import com.google.common.collect.ImmutableList;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InterruptedIOException;
import java.nio.channels.FileChannel;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * A recording as the recorder wrote it, in pieces: the player can jump about in it with {@link FilmPieces} in its hand.
 *
 * <p>Nothing here reads the pieces on the calling thread. They are asked for when the player's own thread first reads the
 * film: read on the main thread, a 54-minute recording froze Studio for 15 s (12-19).
 */
@OptIn(markerClass = UnstableApi.class)
public final class RawFilm {
    private static final String TAG = "RawFilm";
    /** The first piece comes right after the opening; one that is not in the first MB is not a recorder's film. */
    private static final long OPENING = 1024 * 1024;
    private static final Map<String, Boolean> KNOWN = new ConcurrentHashMap<>();

    private final Context app;
    private final PieceShelf shelf;

    public RawFilm(@NonNull Context context) {
        app = context.getApplicationContext();
        shelf = PieceShelf.get(app);
    }

    /** Whether this file is written in pieces. Quick: a few short reads, once for each version of the file. */
    public static boolean inPieces(@Nullable File film) {
        if (film == null || !film.isFile()) return false;
        String version = PieceShelf.version(film);
        Boolean known = KNOWN.get(version);
        if (known != null) return known;
        try (FileInputStream in = new FileInputStream(film)) {
            boolean found = inPieces(in.getChannel());
            if (KNOWN.size() > 512) KNOWN.clear();
            KNOWN.put(version, found);
            return found;
        } catch (IOException e) {
            FLog.w(TAG, "a film's opening could not be read", e);
            return false;
        }
    }

    /** The same for a link. */
    public boolean inPieces(@NonNull Uri film) {
        File file = SafPaths.fileOf(film);
        if (file != null) return inPieces(file);
        if (!"content".equals(film.getScheme())) return false;
        try (ParcelFileDescriptor fd = app.getContentResolver().openFileDescriptor(film, "r")) {
            if (fd == null) return false;
            try (FileInputStream in = new FileInputStream(fd.getFileDescriptor())) {
                return inPieces(in.getChannel());
            }
        } catch (IOException | RuntimeException e) {       // the film's own app is gone, or takes its leave back
            FLog.w(TAG, "a linked film could not be looked at", e);
            return false;
        }
    }

    /** Changes when the film does, where that can be seen. */
    @NonNull
    public static String version(@NonNull Uri film) {
        File file = SafPaths.fileOf(film);
        return film + (file == null ? "" : PieceShelf.version(file));
    }

    private static boolean inPieces(FileChannel film) throws IOException {
        Boxes boxes = new Boxes(film, 32);
        for (Boxes.Box b = boxes.at(0, boxes.length); b != null && b.at < OPENING; b = boxes.at(b.end, boxes.length)) {
            if (b.is("moof")) return true;
        }
        return false;
    }

    /** The film for the player, with a way to jump about in it. Quick: call it anywhere. */
    @NonNull
    public MediaSource source(@NonNull MediaItem item) {
        if (item.localConfiguration == null) throw new IllegalArgumentException("a film with no link");
        Uri link = item.localConfiguration.uri;
        File file = SafPaths.fileOf(link);
        DataSource.Factory from = file != null ? new FileDataSource.Factory() : new DefaultDataSource.Factory(app);
        // past the app that lent the link: a player jumps better in a file
        MediaItem read = file == null ? item : item.buildUpon().setUri(Uri.fromFile(file)).build();
        return new ProgressiveMediaSource.Factory(from, () -> new Extractor[]{new Reader(app, shelf, file, link)})
                .createMediaSource(read);
    }

    /** Reads the film as it always is read, and hands the player our list where the file has none. */
    private static final class Reader implements Extractor {
        private final FragmentedMp4Extractor film = new FragmentedMp4Extractor(new DefaultSubtitleParserFactory());
        private final Context app;
        private final PieceShelf shelf;
        @Nullable private final File file;
        private final Uri link;
        private boolean asked;
        @Nullable private SeekMap ours;
        /** Where the film's own clock starts; the player counts from 0 (PLAY-g3). */
        private long clockUs;

        Reader(Context app, PieceShelf shelf, @Nullable File file, Uri link) {
            this.app = app;
            this.shelf = shelf;
            this.file = file;
            this.link = link;
        }

        @Override public boolean sniff(@NonNull ExtractorInput in) throws IOException { return film.sniff(in); }

        @NonNull @Override public ImmutableList<SniffFailure> getSniffFailureDetails() { return film.getSniffFailureDetails(); }

        @Override
        public void init(@NonNull ExtractorOutput player) {
            film.init(new ExtractorOutput() {
                @NonNull @Override public TrackOutput track(int id, int type) {
                    TrackOutput to = player.track(id, type);
                    if (clockUs == 0) return to;
                    return new ForwardingTrackOutput(to) {
                        @Override public void sampleMetadata(long us, int flags, int size, int offset, @Nullable CryptoData c) {
                            super.sampleMetadata(us - clockUs, flags, size, offset, c);
                        }
                    };
                }

                @Override public void endTracks() { player.endTracks(); }

                @Override public void seekMap(@NonNull SeekMap own) {
                    boolean use = ours != null && !own.isSeekable();
                    SeekMap map = use ? ours : own;
                    if (!use) clockUs = 0;                    // its own list has its own times
                    FLog.i(TAG, (use ? "our list" : "the film's own list") + ", can jump: " + map.isSeekable()
                            + ", " + map.getDurationUs() / 1000 + " ms");
                    player.seekMap(map);
                }
            });
        }

        /** The one call that is always on the player's own thread and may take its time. */
        @Override
        public int read(@NonNull ExtractorInput in, @NonNull PositionHolder place) throws IOException {
            if (!asked) {
                ours = list();
                asked = true;
            }
            return film.read(in, place);
        }

        @Nullable
        private SeekMap list() throws InterruptedIOException {
            FilmPieces p = file != null ? shelf.of(file) : shelf.of(app, link);
            if (p != null && p.count > 0) {
                clockUs = p.clockUs;
                if (clockUs > 0) FLog.i(TAG, "the film's clock starts at " + clockUs + "us: counted from there");
                int[] sizes = new int[p.count];
                for (int i = 0; i < p.count; i++) sizes[i] = (int) Math.min(Integer.MAX_VALUE, p.bytes[i]);
                return new ChunkIndex(sizes, p.at, p.lengthUs, p.startUs);
            }
            long us = file == null ? lengthUs() : 0;
            FLog.w(TAG, "no list of its pieces: this film plays from its start only, " + us / 1000 + " ms");
            return us > 0 ? new SeekMap.Unseekable(us) : null;
        }

        private long lengthUs() {
            MediaMetadataRetriever m = new MediaMetadataRetriever();
            try {
                m.setDataSource(app, link);
                String ms = m.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
                return ms == null ? 0 : Long.parseLong(ms) * 1000;
            } catch (RuntimeException e) {
                FLog.w(TAG, "a linked film does not say how long it is", e);
                return 0;
            } finally {
                try { m.release(); } catch (IOException | RuntimeException e) { FLog.w(TAG, "the look at a film did not close", e); }
            }
        }

        @Override
        public void seek(long position, long timeUs) {
            FLog.d(TAG, "seek() called: position=" + position + ", timeUs=" + timeUs);   // the emulator's walk reads this
            film.seek(position, timeUs + clockUs);
        }

        @Override public void release() { film.release(); }
    }
}
