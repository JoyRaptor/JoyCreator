package com.fadcam.ui.faditor.export;

import android.content.Context;
import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.OptIn;
import androidx.media3.common.C;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import androidx.media3.exoplayer.source.MediaSource;
import androidx.media3.extractor.DefaultExtractorsFactory;
import androidx.media3.extractor.Extractor;
import androidx.media3.extractor.ExtractorInput;
import androidx.media3.extractor.ExtractorOutput;
import androidx.media3.extractor.ExtractorsFactory;
import androidx.media3.extractor.ForwardingExtractorOutput;
import androidx.media3.extractor.ForwardingSeekMap;
import androidx.media3.extractor.ForwardingTrackOutput;
import androidx.media3.extractor.PositionHolder;
import androidx.media3.extractor.SeekMap;
import androidx.media3.extractor.SniffFailure;
import androidx.media3.extractor.TrackOutput;
import androidx.media3.extractor.mp4.FragmentedMp4Extractor;
import androidx.media3.extractor.mp4.Mp4Extractor;

import java.io.IOException;
import java.util.List;
import java.util.Map;

/**
 * Media3's own MP4 readers, for a film whose sound is stamped in bunches ({@link SoundStamps}): each piece of sound is handed on with the
 * time it is heard, so a cut throws away what lies before it and no more. Only for files {@link AacIndex} found to be so.
 */
@OptIn(markerClass = UnstableApi.class)
public final class BunchReader {
    private BunchReader() { }

    /** What reads {@code uri} in the export when its sound is known to be bunched; null for every other file. Reads nothing. */
    @Nullable
    public static MediaSource.Factory sources(@NonNull Context context, @Nullable Uri uri, @NonNull DefaultExtractorsFactory base) {
        AacIndex ix = uri == null ? null : AacIndex.known(uri);
        return ix == null || ix.bunch == null ? null : new DefaultMediaSourceFactory(context, with(base, ix.bunch));
    }

    private static ExtractorsFactory with(DefaultExtractorsFactory base, Times times) {
        return new ExtractorsFactory() {
            @NonNull @Override public Extractor[] createExtractors() { return wrapped(base.createExtractors(), times); }

            @NonNull @Override public Extractor[] createExtractors(@NonNull Uri uri, @NonNull Map<String, List<String>> headers) {
                return wrapped(base.createExtractors(uri, headers), times);
            }
        };
    }

    private static Extractor[] wrapped(Extractor[] all, Times times) {
        for (int i = 0; i < all.length; i++) {
            if (all[i] instanceof Mp4Extractor || all[i] instanceof FragmentedMp4Extractor) all[i] = new Reader(all[i], times);
        }
        return all;
    }

    /** The times in a bunched file and the right ones. */
    static final class Times {
        /** The file's reader and the index may round differently. */
        private static final long SAME_US = 1000;
        final long[] file, right;
        /** How much earlier than its right time a piece may stand in the file, us. */
        final long most;

        Times(@NonNull long[] file, @NonNull long[] right) {
            this.file = file;
            this.right = right;
            long m = 0;
            for (int k = 0; k < file.length; k++) m = Math.max(m, right[k] - file[k]);
            most = m;
        }

        /** Which piece has this time in the file, {@code next} if it can be; -1 when none has. */
        int find(long us, int next) {
            if (next >= 0 && next < file.length && Math.abs(file[next] - us) <= SAME_US) return next;
            int k = java.util.Arrays.binarySearch(file, us);
            if (k < 0) {
                k = -k - 1;
                if (k == file.length || (k > 0 && us - file[k - 1] <= file[k] - us)) k--;
            }
            while (k > 0 && file[k - 1] == file[k]) k--;
            return Math.abs(file[k] - us) <= SAME_US ? k : -1;
        }
    }

    private static final class Reader implements Extractor {
        private final Extractor mp4;
        private final Times times;
        private int next = -1;

        Reader(Extractor mp4, Times times) {
            this.mp4 = mp4;
            this.times = times;
        }

        @Override public void init(@NonNull ExtractorOutput out) {
            mp4.init(new ForwardingExtractorOutput(out) {
                private int sound = C.INDEX_UNSET;

                @NonNull @Override public TrackOutput track(int id, @C.TrackType int type) {
                    TrackOutput t = super.track(id, type);
                    if (type != C.TRACK_TYPE_AUDIO || (sound != C.INDEX_UNSET && sound != id)) return t;
                    sound = id;     // the first sound of the file, as the index has it
                    return new ForwardingTrackOutput(t) {
                        @Override public void sampleMetadata(long timeUs, int flags, int size, int offset, @Nullable CryptoData crypto) {
                            int k = times.find(timeUs, next);
                            next = k < 0 ? -1 : k + 1;
                            super.sampleMetadata(k < 0 ? timeUs : times.right[k], flags, size, offset, crypto);
                        }
                    };
                }

                @Override public void seekMap(@NonNull SeekMap map) {
                    super.seekMap(new ForwardingSeekMap(map) {
                        @NonNull @Override public SeekPoints getSeekPoints(long timeUs) { return super.getSeekPoints(before(timeUs)); }
                    });
                }
            });
        }

        /** What is heard from {@code timeUs} on may stand a whole bunch earlier in the file. */
        private long before(long timeUs) { return Math.max(0, timeUs - times.most); }

        @Override public void seek(long position, long timeUs) {
            next = -1;
            mp4.seek(position, before(timeUs));
        }

        @Override public boolean sniff(@NonNull ExtractorInput in) throws IOException { return mp4.sniff(in); }
        @NonNull @Override public List<SniffFailure> getSniffFailureDetails() { return mp4.getSniffFailureDetails(); }
        @Override public int read(@NonNull ExtractorInput in, @NonNull PositionHolder to) throws IOException { return mp4.read(in, to); }
        @Override public void release() { mp4.release(); }
        @NonNull @Override public Extractor getUnderlyingImplementation() { return mp4; }
    }
}