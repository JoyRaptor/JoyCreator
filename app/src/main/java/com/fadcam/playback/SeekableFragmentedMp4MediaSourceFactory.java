package com.fadcam.playback;

import com.fadcam.Log;
import com.fadcam.FLog;
import android.content.Context;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.OptIn;
import androidx.media3.common.C;
import androidx.media3.common.MediaItem;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.datasource.DefaultDataSource;
import androidx.media3.datasource.FileDataSource;
import androidx.media3.exoplayer.source.MediaSource;
import androidx.media3.exoplayer.source.ProgressiveMediaSource;
import androidx.media3.extractor.ChunkIndex;
import androidx.media3.extractor.Extractor;
import androidx.media3.extractor.ExtractorInput;
import androidx.media3.extractor.ExtractorOutput;
import androidx.media3.extractor.ExtractorsFactory;
import androidx.media3.extractor.PositionHolder;
import androidx.media3.extractor.SeekMap;
import androidx.media3.extractor.SniffFailure;
import androidx.media3.extractor.TrackOutput;
import androidx.media3.extractor.mp4.FragmentedMp4Extractor;
import androidx.media3.extractor.text.DefaultSubtitleParserFactory;

import com.google.common.collect.ImmutableList;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;

/**
 * Factory for creating MediaSources for fragmented MP4 files with proper seeking support.
 * 
 * <p>Nothing here reads the file's fragments on the calling thread: the index is fetched (kept from an earlier open, or
 * scanned) when the player's own loading thread first reads the source. Scanning on the main thread froze Studio for
 * 15 s on a 54-minute recording (12-19).
 *
 * <p>This factory builds a fragment index of fMP4 files, then wraps the standard
 * FragmentedMp4Extractor to provide a seekable SeekMap. This is the VLC-like approach
 * that enables seeking without requiring sidx boxes in the MP4 file.
 * 
 * <p>Usage:
 * <pre>
 * SeekableFragmentedMp4MediaSourceFactory factory = 
 *     new SeekableFragmentedMp4MediaSourceFactory(context);
 * MediaSource source = factory.createMediaSource(MediaItem.fromUri(uri));
 * player.setMediaSource(source);
 * </pre>
 */
@OptIn(markerClass = UnstableApi.class)
public class SeekableFragmentedMp4MediaSourceFactory {

    private static final String TAG = "SeekableFmp4Factory";

    private final Context context;
    private final FragmentedMp4IndexCache indexes;

    public SeekableFragmentedMp4MediaSourceFactory(@NonNull Context context) {
        this.context = context.getApplicationContext();
        this.indexes = FragmentedMp4IndexCache.get(this.context);
    }

    /**
     * Creates a MediaSource for the given MediaItem with proper fMP4 seeking support.
     *
     * <p>Cheap to call on the main thread: the fragment index of a {@code file://} or {@code content://} source comes
     * from {@link FragmentedMp4IndexCache} on the player's loading thread.
     *
     * @param mediaItem The MediaItem to create a source for.
     * @return A MediaSource with proper seeking for fMP4 files.
     */
    @NonNull
    public MediaSource createMediaSource(@NonNull MediaItem mediaItem) {
        Uri uri = mediaItem.localConfiguration != null ? 
                  mediaItem.localConfiguration.uri : null;
        
        if (uri == null) {
            throw new IllegalArgumentException("MediaItem has no URI");
        }

        String scheme = uri.getScheme();

        if ("content".equals(scheme)) {
            return createContentUriMediaSource(mediaItem, uri);
        }

        File file = "file".equals(scheme) && uri.getPath() != null ? new File(uri.getPath()) : null;
        ExtractorsFactory extractorsFactory = () -> new Extractor[] {
            new SeekMapInjectingExtractor(() -> file == null ? null : indexes.of(file), () -> C.TIME_UNSET)
        };
        return new ProgressiveMediaSource.Factory(new FileDataSource.Factory(), extractorsFactory)
                .createMediaSource(mediaItem);
    }

    /**
     * Creates a MediaSource for a {@code content://} URI fMP4 file.
     *
     * <p>Plays from the real file path when the SAF URI resolves to a readable one, else through the ContentResolver.
     * Either way the index is read on the loading thread; with no usable index the length comes from
     * {@link MediaMetadataRetriever}, also there (the source then plays from its start but cannot seek, as before).
     */
    @NonNull
    private MediaSource createContentUriMediaSource(@NonNull MediaItem mediaItem,
                                                     @NonNull Uri uri) {
        String reconstructedPath = tryReconstructFilePath(uri);
        if (reconstructedPath != null) {
            File file = new File(reconstructedPath);
            FLog.d(TAG, "Content URI resolved to a file path");
            ExtractorsFactory extractorsFactory = () -> new Extractor[] {
                new SeekMapInjectingExtractor(() -> indexes.of(file), () -> C.TIME_UNSET)
            };
            // MediaItem from the file URI for FileDataSource compatibility
            return new ProgressiveMediaSource.Factory(new FileDataSource.Factory(), extractorsFactory)
                    .createMediaSource(MediaItem.fromUri(Uri.fromFile(file)));
        }

        ExtractorsFactory extractorsFactory = () -> new Extractor[] {
            new SeekMapInjectingExtractor(() -> indexes.of(context, uri), () -> getDurationFromRetriever(uri))
        };
        // DefaultDataSource handles content:// URIs natively
        return new ProgressiveMediaSource.Factory(new DefaultDataSource.Factory(context), extractorsFactory)
                .createMediaSource(mediaItem);
    }

    /**
     * Attempts to reconstruct a real file system path from a SAF
     * {@code content://} URI.
     *
     * <p>SAF URIs on primary/external storage often contain a colon-separated
     * relative path. For example:
     * <pre>
     * content://...document/primary:Download/FadCam/file.mp4
     * content://...document/XXXX-XXXX:FadCam/file.mp4  (SD card)
     * </pre>
     * This method checks ALL mounted storage volumes (internal + SD cards)
     * instead of hardcoding {@code /storage/emulated/0/}.
     *
     * @return the reconstructed absolute path if the file exists and is
     *         readable, or {@code null} otherwise.
     */
    @Nullable
    private String tryReconstructFilePath(@NonNull Uri uri) {
        String path = com.fadcam.joyfolder.StorageIds.plainUriPath(uri.getPath());
        if (path == null || !path.contains(":")) return null;

        int lastColonIndex = path.lastIndexOf(':');
        if (lastColonIndex < 0 || lastColonIndex >= path.length() - 1) return null;

        String relativePath = path.substring(lastColonIndex + 1);

        // Try all mounted storage volumes (internal + SD cards)
        try {
            File[] externalDirs = context.getExternalFilesDirs(null);
            if (externalDirs != null) {
                for (File dir : externalDirs) {
                    if (dir == null) continue;
                    // externalDirs paths: /storage/XXXX-XXXX/Android/data/com.fadcam/files
                    String dirPath = dir.getAbsolutePath();
                    int androidIdx = dirPath.indexOf("/Android/");
                    if (androidIdx > 0) {
                        String volumeRoot = dirPath.substring(0, androidIdx + 1);
                        String reconstructed = volumeRoot + relativePath;
                        File file = new File(reconstructed);
                        if (file.exists() && file.canRead()) {
                            return reconstructed;
                        }
                    }
                }
            }
        } catch (Exception e) {
            FLog.w(TAG, "Error resolving storage volumes: " + e.getMessage());
        }
        return null;
    }

    /**
     * Retrieves the media duration using {@link MediaMetadataRetriever}, which
     * correctly parses fragmented MP4 structure for both {@code file://} and
     * {@code content://} URIs. For content:// URIs, tries the reconstructed
     * file path first since {@code setDataSource(context, contentUri)} often
     * returns 0 for fMP4 files.
     *
     * @return Duration in microseconds, or {@link C#TIME_UNSET} on failure.
     */
    private long getDurationFromRetriever(@NonNull Uri uri) {
        MediaMetadataRetriever retriever = null;
        try {
            retriever = new MediaMetadataRetriever();
            String scheme = uri.getScheme();

            if ("content".equals(scheme)) {
                // Reconstructed path works much better for fMP4 files
                String reconstructedPath = tryReconstructFilePath(uri);
                if (reconstructedPath != null) {
                    FLog.d(TAG, "Retriever: using reconstructed path: " + reconstructedPath);
                    retriever.setDataSource(reconstructedPath);
                } else {
                    retriever.setDataSource(context, uri);
                }
            } else if ("file".equals(scheme)) {
                retriever.setDataSource(uri.getPath());
            } else {
                retriever.setDataSource(uri.toString());
            }
            String durationStr = retriever.extractMetadata(
                    MediaMetadataRetriever.METADATA_KEY_DURATION);
            if (durationStr != null) {
                long durationMs = Long.parseLong(durationStr);
                long durationUs = durationMs * 1000;
                FLog.d(TAG, "Retriever duration: " + durationMs + "ms for " +
                      uri.getLastPathSegment());
                return durationUs;
            }
        } catch (Exception e) {
            FLog.w(TAG, "Error getting duration via Retriever for: " + uri, e);
        } finally {
            if (retriever != null) {
                try { retriever.release(); } catch (Exception ignored) {}
            }
        }
        return C.TIME_UNSET;
    }

    /**
     * Checks if a URI points to a fragmented MP4 that needs our special handling.
     * Supports both {@code file://} and {@code content://} (SAF / custom storage) URIs.
     */
    public boolean isFragmentedMp4(@NonNull Uri uri) {
        String scheme = uri.getScheme();
        if ("file".equals(scheme)) {
            String path = uri.getPath();
            if (path == null) return false;
            File file = new File(path);
            return isFragmentedMp4File(file);
        } else if ("content".equals(scheme)) {
            return isFragmentedMp4ContentUri(uri);
        }
        return false;
    }

    /**
     * Checks if a {@code content://} URI points to a fragmented MP4 by reading
     * the first &leq;1&thinsp;MB through ContentResolver and looking for
     * {@code ftyp} + {@code moof} box types.
     */
    private boolean isFragmentedMp4ContentUri(@NonNull Uri uri) {
        InputStream is = null;
        try {
            is = context.getContentResolver().openInputStream(uri);
            if (is == null) return false;

            // Box headers only, within the first 1 MB: this runs on the main thread, so nothing between them is read
            java.io.DataInputStream in = new java.io.DataInputStream(is);
            boolean foundFtyp = false;
            boolean foundMoof = false;
            long position = 0;
            while (position < 1024 * 1024) {
                long size, headerLength = 8;
                int type;
                try {
                    size = in.readInt() & 0xFFFFFFFFL;
                    type = in.readInt();
                    if (size == 1) { size = in.readLong(); headerLength = 16; }
                } catch (java.io.EOFException end) {
                    break;
                }
                if (type == 0x66747970) {        // 'ftyp'
                    foundFtyp = true;
                } else if (type == 0x6D6F6F66) { // 'moof'
                    foundMoof = true;
                    break;
                }
                if (size < headerLength) break; // Runs to the end of the file (0), or not a box
                if (size >= 1024 * 1024 - position) break;
                long skip = size - headerLength;
                while (skip > 0) {
                    long n = in.skip(skip);
                    if (n <= 0) {
                        if (in.read() < 0) break;
                        n = 1;
                    }
                    skip -= n;
                }
                if (skip > 0) break;
                position += size;
            }
            return foundFtyp && foundMoof;

        } catch (Exception e) {
            FLog.w(TAG, "Error checking content URI for fMP4: " + uri, e);
            return false;
        } finally {
            if (is != null) {
                try { is.close(); } catch (Exception ignored) {}
            }
        }
    }

    /**
     * Checks if a file is a fragmented MP4 by looking for moof boxes.
     */
    private boolean isFragmentedMp4File(@NonNull File file) {
        if (!file.exists() || !file.canRead()) {
            return false;
        }
        
        try (java.io.RandomAccessFile raf = new java.io.RandomAccessFile(file, "r")) {
            byte[] header = new byte[8];
            long position = 0;
            long fileLength = raf.length();
            
            // Scan first few boxes to check for ftyp and moof
            boolean foundFtyp = false;
            boolean foundMoof = false;
            
            while (position < Math.min(fileLength, 1024 * 1024)) { // Scan first 1MB
                raf.seek(position);
                if (raf.read(header, 0, 8) != 8) {
                    break;
                }
                
                long size = ((long)(header[0] & 0xFF) << 24) | 
                           ((long)(header[1] & 0xFF) << 16) | 
                           ((long)(header[2] & 0xFF) << 8) | 
                           ((long)(header[3] & 0xFF));
                int type = ((header[4] & 0xFF) << 24) | 
                          ((header[5] & 0xFF) << 16) | 
                          ((header[6] & 0xFF) << 8) | 
                          (header[7] & 0xFF);
                
                if (size == 1) {
                    // Extended size
                    if (raf.read(header, 0, 8) != 8) {
                        break;
                    }
                    size = ((long)(header[0] & 0xFF) << 56) |
                           ((long)(header[1] & 0xFF) << 48) |
                           ((long)(header[2] & 0xFF) << 40) |
                           ((long)(header[3] & 0xFF) << 32) |
                           ((long)(header[4] & 0xFF) << 24) |
                           ((long)(header[5] & 0xFF) << 16) |
                           ((long)(header[6] & 0xFF) << 8) |
                           ((long)(header[7] & 0xFF));
                } else if (size == 0) {
                    size = fileLength - position;
                }
                
                if (size < 8) {
                    break;
                }
                
                // Check box type
                if (type == 0x66747970) { // 'ftyp'
                    foundFtyp = true;
                } else if (type == 0x6D6F6F66) { // 'moof'
                    foundMoof = true;
                    break; // Found what we need
                }
                
                position += size;
            }
            
            return foundFtyp && foundMoof;
            
        } catch (IOException e) {
            FLog.w(TAG, "Error checking file type", e);
            return false;
        }
    }

    /** The index of a source; called on the player's loading thread only, where it may take a while. */
    private interface IndexSource {
        @Nullable FragmentedMp4IndexBuilder.FragmentIndex load() throws java.io.InterruptedIOException;
    }

    /**
     * Extractor that wraps FragmentedMp4Extractor and injects the fragment index as its SeekMap. The index is fetched
     * at the first read: {@code read} is the one call that is always on the loading thread and may throw.
     */
    private static class SeekMapInjectingExtractor implements Extractor {

        private static final String TAG_EXTRACTOR = "SeekMapInjExtractor";

        private final FragmentedMp4Extractor delegate;
        private final IndexSource indexSource;
        private final java.util.function.LongSupplier durationUsWithoutIndex;
        private SeekMapInterceptingOutput wrappedOutput;
        private boolean indexLoaded;

        SeekMapInjectingExtractor(@NonNull IndexSource indexSource,
                                  @NonNull java.util.function.LongSupplier durationUsWithoutIndex) {
            this.delegate = new FragmentedMp4Extractor(new DefaultSubtitleParserFactory());
            this.indexSource = indexSource;
            this.durationUsWithoutIndex = durationUsWithoutIndex;
        }

        private void loadIndex() throws java.io.InterruptedIOException {
            FragmentedMp4IndexBuilder.FragmentIndex index = indexSource.load();
            if (index != null && index.isSeekable) {
                wrappedOutput.ownSeekMap = new ChunkIndex(index.getSizes(), index.getOffsets(),
                        index.getDurationsUs(), index.getTimesUs());
                wrappedOutput.startUs = index.startUs;
                if (index.startUs > 0) FLog.i(TAG_EXTRACTOR, "the film's clock starts at " + index.startUs + "us: counted from there");
            } else {
                long durationUs = durationUsWithoutIndex.getAsLong();
                if (durationUs > 0) wrappedOutput.ownSeekMap = new SeekMap.Unseekable(durationUs);
                FLog.w(TAG_EXTRACTOR, "No fragment index: this source cannot seek, duration=" + durationUs + "us");
            }
            indexLoaded = true;
        }

        @Override
        public boolean sniff(@NonNull ExtractorInput input) throws IOException {
            return delegate.sniff(input);
        }

        @NonNull
        @Override
        public ImmutableList<SniffFailure> getSniffFailureDetails() {
            return delegate.getSniffFailureDetails();
        }

        @Override
        public void init(@NonNull ExtractorOutput output) {
            this.wrappedOutput = new SeekMapInterceptingOutput(output);
            delegate.init(wrappedOutput);
        }

        @Override
        public int read(@NonNull ExtractorInput input, @NonNull PositionHolder seekPosition) 
                throws IOException {
            if (!indexLoaded) loadIndex();
            return delegate.read(input, seekPosition);
        }

        @Override
        public void seek(long position, long timeUs) {
            FLog.d(TAG_EXTRACTOR, "seek() called: position=" + position + ", timeUs=" + timeUs + 
                  " (" + (timeUs / 1000000.0) + "s)");
            delegate.seek(position, timeUs + (wrappedOutput == null ? 0 : wrappedOutput.startUs));
        }

        @Override
        public void release() {
            delegate.release();
        }
    }

    /**
     * ExtractorOutput wrapper that intercepts seekMap() to provide our pre-built index.
     */
    private static class SeekMapInterceptingOutput implements ExtractorOutput {
        
        private static final String TAG_OUTPUT = "SeekMapIntercept";
        
        private final ExtractorOutput delegate;
        /** Ours, set before the delegate reads its first byte; used when the file brings no index of its own. */
        @Nullable SeekMap ownSeekMap;
        /** Where the film's own clock starts; the player counts from 0 (PLAY-g3). */
        long startUs;

        SeekMapInterceptingOutput(@NonNull ExtractorOutput delegate) {
            this.delegate = delegate;
        }

        @NonNull
        @Override
        public TrackOutput track(int id, int type) {
            TrackOutput to = delegate.track(id, type);
            if (startUs == 0) return to;
            return new androidx.media3.extractor.ForwardingTrackOutput(to) {
                @Override
                public void sampleMetadata(long timeUs, int flags, int size, int offset, @Nullable CryptoData cryptoData) {
                    super.sampleMetadata(timeUs - startUs, flags, size, offset, cryptoData);
                }
            };
        }

        @Override
        public void endTracks() {
            delegate.endTracks();
        }

        @Override
        public void seekMap(@NonNull SeekMap seekMap) {
            boolean ours = ownSeekMap != null && !seekMap.isSeekable();
            SeekMap use = ours ? ownSeekMap : seekMap;
            FLog.i(TAG_OUTPUT, "seekMap: " + (ours ? "our index" : "the file's own") + ", seekable="
                    + use.isSeekable() + ", duration=" + (use.getDurationUs() / 1000000.0) + "s");
            delegate.seekMap(use);
        }
    }
}
