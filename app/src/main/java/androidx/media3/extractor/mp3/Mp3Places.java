package androidx.media3.extractor.mp3;

import android.content.Context;
import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.OptIn;
import androidx.annotation.WorkerThread;
import androidx.media3.common.C;
import androidx.media3.common.DataReader;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.datasource.DataSpec;
import androidx.media3.datasource.DefaultDataSource;
import androidx.media3.extractor.DefaultExtractorInput;
import androidx.media3.extractor.DefaultExtractorsFactory;
import androidx.media3.extractor.DiscardingTrackOutput;
import androidx.media3.extractor.Extractor;
import androidx.media3.extractor.ExtractorInput;
import androidx.media3.extractor.ExtractorOutput;
import androidx.media3.extractor.ExtractorsFactory;
import androidx.media3.extractor.PositionHolder;
import androidx.media3.extractor.SeekMap;
import androidx.media3.extractor.SeekPoint;
import androidx.media3.extractor.SniffFailure;
import androidx.media3.extractor.TrackOutput;
import androidx.media3.extractor.text.SubtitleParser;

import java.io.File;
import java.io.IOException;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Where in an MP3 each tenth of a second begins, found by counting its frames once and kept for every reader after that. The
 * file itself does not say, and Media3 counts anew for each reader: four lanes that began in the tenth minute each went through
 * 15 MB first and were up to 2.4 s late (AUD-live2, Note 9). In Media3's package because its index is closed to others.
 */
@OptIn(markerClass = UnstableApi.class)
public final class Mp3Places {
    private static final int FILES = 12;
    private static final Map<String, Mp3Places> KNOWN = Collections.synchronizedMap(new LinkedHashMap<String, Mp3Places>(16, 0.75f, true) {
        @Override protected boolean removeEldestEntry(java.util.Map.Entry<String, Mp3Places> e) { return size() > FILES; }
    });

    private long[] timesUs = new long[1024], bytes = new long[1024];
    private int count;
    private final long start, end;

    private Mp3Places(IndexSeeker from) {
        start = from.getDataStartPosition();
        end = from.getDataEndPosition();
        SeekPoint p = from.getSeekPoints(0).first;
        while (true) {
            if (count == bytes.length) {
                timesUs = Arrays.copyOf(timesUs, count * 2);
                bytes = Arrays.copyOf(bytes, count * 2);
            }
            timesUs[count] = p.timeUs;
            bytes[count++] = p.position;
            SeekPoint next = from.getSeekPoints(p.timeUs + 1).second;   // the one after p, or p itself at the end
            if (next.timeUs <= p.timeUs) break;
            p = next;
        }
    }

    /** The same file under the same name may be another recording by now. */
    private static String key(Uri uri) {
        String path = "file".equals(uri.getScheme()) || uri.getScheme() == null ? uri.getPath() : null;
        return path == null ? uri.toString() : uri + "|" + new File(path).lastModified();
    }

    /** Goes through {@code uri} once if it is an MP3. @return how many places are known, 0 when it is none */
    @WorkerThread
    public static int learn(@NonNull Context context, @NonNull Uri uri) throws IOException {
        String key = key(uri);
        Mp3Places had = KNOWN.get(key);
        if (had != null) return had.count;
        DefaultDataSource file = new DefaultDataSource(context, false);
        try {
            long length = file.open(new DataSpec(uri));
            ExtractorInput in = new DefaultExtractorInput(new InLargeParts(file), 0, length);
            Mp3Extractor mp3 = new Mp3Extractor(Mp3Extractor.FLAG_ENABLE_INDEX_SEEKING);
            if (!mp3.sniff(in)) return 0;
            in.resetPeekPosition();
            IndexSeeker[] index = new IndexSeeker[1];
            mp3.init(new ExtractorOutput() {
                @NonNull @Override public TrackOutput track(int id, int type) { return new DiscardingTrackOutput(); }
                @Override public void endTracks() { }
                @Override public void seekMap(@NonNull SeekMap map) { if (map instanceof IndexSeeker) index[0] = (IndexSeeker) map; }
            });
            PositionHolder to = new PositionHolder();
            while (mp3.read(in, to) == Extractor.RESULT_CONTINUE) if (Thread.interrupted()) return 0;
            if (index[0] == null) return 0;
            Mp3Places p = new Mp3Places(index[0]);
            KNOWN.put(key, p);
            return p.count;
        } finally { file.close(); }
    }

    /** {@code base}, with an MP3's places known from the start when {@link #learn} has been through it. */
    @NonNull
    public static ExtractorsFactory with(@NonNull DefaultExtractorsFactory base) {
        return new ExtractorsFactory() {
            @NonNull @Override public Extractor[] createExtractors() { return base.createExtractors(); }

            @NonNull @Override public Extractor[] createExtractors(@NonNull Uri uri, @NonNull Map<String, List<String>> headers) {
                Extractor[] all = base.createExtractors(uri, headers);
                Mp3Places places = KNOWN.get(key(uri));
                if (places != null) for (int i = 0; i < all.length; i++) if (all[i] instanceof Mp3Extractor) all[i] = new Knowing(all[i], places);
                return all;
            }

            @NonNull @Override public ExtractorsFactory setSubtitleParserFactory(@NonNull SubtitleParser.Factory f) {
                base.setSubtitleParserFactory(f);
                return this;
            }
        };
    }

    private void tell(SeekMap map) {
        if (!(map instanceof IndexSeeker)) return;
        IndexSeeker s = (IndexSeeker) map;
        if (s.getDataStartPosition() != start || s.getDataEndPosition() != end) return;
        for (int i = 1; i < count; i++) s.maybeAddSeekPoint(timesUs[i], bytes[i]);
    }

    /** For the log. */
    @NonNull
    public static String say(@NonNull Uri uri) {
        Mp3Places p = KNOWN.get(key(uri));
        return p == null ? "nothing known" : p.count + " places to " + p.timesUs[p.count - 1] / 1000 + " ms";
    }

    /** Media3's own MP3 reader; only its index is filled before anyone sees it. */
    private static final class Knowing implements Extractor {
        private final Extractor mp3;
        private final Mp3Places places;

        Knowing(Extractor mp3, Mp3Places places) {
            this.mp3 = mp3;
            this.places = places;
        }

        @Override public void init(@NonNull ExtractorOutput out) {
            mp3.init(new ExtractorOutput() {
                @NonNull @Override public TrackOutput track(int id, int type) { return out.track(id, type); }
                @Override public void endTracks() { out.endTracks(); }
                @Override public void seekMap(@NonNull SeekMap map) {
                    places.tell(map);
                    out.seekMap(map);
                }
            });
        }

        @Override public boolean sniff(@NonNull ExtractorInput in) throws IOException { return mp3.sniff(in); }
        @NonNull @Override public List<SniffFailure> getSniffFailureDetails() { return mp3.getSniffFailureDetails(); }
        @Override public int read(@NonNull ExtractorInput in, @NonNull PositionHolder to) throws IOException { return mp3.read(in, to); }
        @Override public void seek(long position, long timeUs) { mp3.seek(position, timeUs); }
        @Override public void release() { mp3.release(); }
        @NonNull @Override public Extractor getUnderlyingImplementation() { return mp3; }
    }

    /** A frame is half a kilobyte: asked for one by one, the phone spends its time on the asking. */
    private static final class InLargeParts implements DataReader {
        private final DataReader file;
        private final byte[] part = new byte[256 * 1024];
        private int at, held;

        InLargeParts(DataReader file) { this.file = file; }

        @Override public int read(@NonNull byte[] into, int offset, int length) throws IOException {
            if (length == 0) return 0;
            if (at == held) {
                int n = file.read(part, 0, part.length);
                if (n == C.RESULT_END_OF_INPUT) return n;
                at = 0;
                held = n;
            }
            int n = Math.min(length, held - at);
            System.arraycopy(part, at, into, offset, n);
            at += n;
            return n;
        }
    }
}
