package com.fadcam.playback;

import com.fadcam.Log;
import com.fadcam.FLog;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.util.ArrayList;
import java.util.List;

/**
 * Scans a fragmented MP4 file to find all moof (movie fragment) boxes and their
 * timestamps, building a seek index similar to sidx box data.
 * 
 * <p>This is the VLC-like approach - scan all fragments to enable seeking in fMP4
 * files that lack sidx boxes (which Media3's FragmentedMp4Muxer doesn't write).
 * 
 * <p>Usage:
 * <pre>
 * FragmentedMp4IndexBuilder builder = new FragmentedMp4IndexBuilder();
 * FragmentIndex index = builder.buildIndex(new File(path));
 * // Use index.getSeekPosition(timeUs) to find byte offset for seeking
 * </pre>
 *
 * <p>The scan reads every fragment's header (a long recording on an SD card has thousands), so it never runs on the
 * main thread: players go through {@link FragmentedMp4IndexCache}, which also keeps the result.
 */
public class FragmentedMp4IndexBuilder {

    private static final String TAG = "Fmp4IndexBuilder";

    // MP4 box type constants
    private static final int TYPE_ftyp = 0x66747970; // 'ftyp'
    private static final int TYPE_moov = 0x6D6F6F76; // 'moov'
    private static final int TYPE_moof = 0x6D6F6F66; // 'moof'
    private static final int TYPE_mdat = 0x6D646174; // 'mdat'
    private static final int TYPE_mvhd = 0x6D766864; // 'mvhd' (movie header)
    private static final int TYPE_trak = 0x7472616B; // 'trak' (track)
    private static final int TYPE_mdia = 0x6D646961; // 'mdia' (media)
    private static final int TYPE_mdhd = 0x6D646864; // 'mdhd' (media header)
    private static final int TYPE_traf = 0x74726166; // 'traf' (track fragment)
    private static final int TYPE_tfdt = 0x74666474; // 'tfdt' (track fragment decode time)
    private static final int TYPE_mvex = 0x6D766578; // 'mvex' (the fragments' defaults)
    private static final int TYPE_trex = 0x74726578; // 'trex' (one track's defaults)
    private static final int TYPE_trun = 0x7472756E; // 'trun' (track fragment run)

    /**
     * Represents a single fragment in the MP4 file.
     */
    public static class FragmentEntry {
        /** Byte offset of the moof box start. */
        public final long position;
        /** Size of moof + mdat in bytes. */
        public final long size;
        /** Presentation time in microseconds. */
        public final long timeUs;
        /** Duration in microseconds. */
        public long durationUs;

        FragmentEntry(long position, long size, long timeUs) {
            this.position = position;
            this.size = size;
            this.timeUs = timeUs;
            this.durationUs = 0;
        }
    }

    /**
     * Index of all fragments in the file with timing information.
     */
    public static class FragmentIndex {
        /** List of all fragments in the file. */
        public final List<FragmentEntry> fragments;
        /** Total duration in microseconds. */
        public final long durationUs;
        /** Timescale from moov/mvhd. */
        public final long timescale;
        /** Whether this index is valid for seeking. */
        public final boolean isSeekable;

        /** The length this index gave before 12-23, when it guessed 2 s for a fragment whose frames' length is named once.
         *  Studio cut films to it (STU-1tl), so it tells which clips were cut: {@link OldFilmLength}. */
        public long oldDurationUs;

        /** Where the film's own clock starts (PLAY-g3). Every time in this index is counted from there, as ffmpeg, and so the
         *  film's words and its copies, count; the reader takes it off each picture and sound. */
        public long startUs;

        /** False when the scan stopped on a read error: usable, but never kept. */
        public final boolean complete;

        FragmentIndex(List<FragmentEntry> fragments, long durationUs, long timescale) {
            this(fragments, durationUs, timescale, true);
        }

        FragmentIndex(List<FragmentEntry> fragments, long durationUs, long timescale, boolean complete) {
            this.fragments = fragments;
            this.durationUs = durationUs;
            this.oldDurationUs = durationUs;
            this.timescale = timescale;
            this.isSeekable = !fragments.isEmpty();
            this.complete = complete;
        }

        /**
         * Gets the byte position to seek to for a given time.
         * 
         * @param timeUs The target time in microseconds.
         * @return The byte position of the moof box to seek to, or 0 if not found.
         */
        public long getSeekPosition(long timeUs) {
            if (fragments.isEmpty()) {
                return 0;
            }

            // Binary search for the fragment at or before timeUs
            int left = 0;
            int right = fragments.size() - 1;
            int result = 0;

            while (left <= right) {
                int mid = (left + right) / 2;
                FragmentEntry fragment = fragments.get(mid);
                
                if (fragment.timeUs <= timeUs) {
                    result = mid;
                    left = mid + 1;
                } else {
                    right = mid - 1;
                }
            }

            return fragments.get(result).position;
        }

        /**
         * Gets the time in microseconds for a given fragment index.
         */
        public long getTimeUs(int fragmentIndex) {
            if (fragmentIndex >= 0 && fragmentIndex < fragments.size()) {
                return fragments.get(fragmentIndex).timeUs;
            }
            return 0;
        }

        /**
         * Gets the fragment index for a given time.
         */
        public int getFragmentIndex(long timeUs) {
            if (fragments.isEmpty()) {
                return 0;
            }

            int left = 0;
            int right = fragments.size() - 1;
            int result = 0;

            while (left <= right) {
                int mid = (left + right) / 2;
                FragmentEntry fragment = fragments.get(mid);
                
                if (fragment.timeUs <= timeUs) {
                    result = mid;
                    left = mid + 1;
                } else {
                    right = mid - 1;
                }
            }

            return result;
        }

        /**
         * Gets arrays suitable for creating a ChunkIndex.
         */
        public int[] getSizes() {
            int[] sizes = new int[fragments.size()];
            for (int i = 0; i < fragments.size(); i++) {
                sizes[i] = (int) fragments.get(i).size;
            }
            return sizes;
        }

        public long[] getOffsets() {
            long[] offsets = new long[fragments.size()];
            for (int i = 0; i < fragments.size(); i++) {
                offsets[i] = fragments.get(i).position;
            }
            return offsets;
        }

        public long[] getDurationsUs() {
            long[] durations = new long[fragments.size()];
            for (int i = 0; i < fragments.size(); i++) {
                durations[i] = fragments.get(i).durationUs;
            }
            return durations;
        }

        public long[] getTimesUs() {
            long[] times = new long[fragments.size()];
            for (int i = 0; i < fragments.size(); i++) {
                times[i] = fragments.get(i).timeUs;
            }
            return times;
        }
    }

    /**
     * Builds a fragment index for the given file.
     * 
     * @param file The fragmented MP4 file to scan.
     * @return A FragmentIndex with all fragments, or an empty index if scanning fails.
     */
    @NonNull
    public FragmentIndex buildIndex(@NonNull File file) {
        if (!file.exists() || !file.canRead()) {
            FLog.e(TAG, "File does not exist or is not readable: " + file.getPath());
            return new FragmentIndex(new ArrayList<>(), 0, 1000, false);
        }
        try (RandomAccessFile raf = new RandomAccessFile(file, "r")) {
            return buildIndex(raf.getChannel());
        } catch (IOException e) {
            FLog.e(TAG, "Error opening file: " + e.getMessage(), e);
            return new FragmentIndex(new ArrayList<>(), 0, 1000, false);
        }
    }

    /** The same scan over an open file (a content:// descriptor, or a file). The channel is not closed here. */
    @NonNull
    public FragmentIndex buildIndex(@NonNull FileChannel channel) {
        List<FragmentEntry> fragments = new ArrayList<>();
        long timescale = 1000; // Default timescale
        int videoTrackId = 0; // Video track ID from moov (0 = unknown)
        java.util.Map<Integer, Long> usual = new java.util.HashMap<>(); // a track's frame length when a fragment names none
        boolean complete = true;
        long oldUs = 0;
        long filmStartUs = 0;
        java.util.Map<Integer, Long> perSecond = new java.util.HashMap<>();

        try {
            Source raf = new Source(channel);
            long fileLength = raf.length();
            long position = 0;
            byte[] header = new byte[16]; // Buffer for atom headers

            // First pass: find moov and get timescale and video track ID
            while (position < fileLength) {
                raf.seek(position);
                if (raf.read(header, 0, 8) != 8) {
                    break;
                }

                long atomSize = readUint32(header, 0);
                int atomType = readInt32(header, 4);

                // Handle extended size
                if (atomSize == 1) {
                    if (raf.read(header, 8, 8) != 8) {
                        break;
                    }
                    atomSize = readInt64(header, 8);
                } else if (atomSize == 0) {
                    atomSize = fileLength - position;
                }

                if (atomSize < 8) {
                    FLog.w(TAG, "Invalid atom size at position " + position);
                    break;
                }

                if (atomType == TYPE_moov) {
                    MoovInfo moovInfo = readMoovInfo(raf, position, atomSize);
                    timescale = moovInfo.videoTimescale;
                    videoTrackId = moovInfo.videoTrackId;
                    usual = moovInfo.usual;
                    perSecond = moovInfo.perSecond;
                    break;   // one moov per file; walking on would visit every fragment twice
                }

                position += atomSize;
            }

            // Second pass: find all moof boxes
            position = 0;
            // A fragment's own start time (tfdt) is used when it has one. Media3's FragmentedMp4Muxer didn't write any,
            // so without one the time is added up from the frames' lengths.
            long cumulativeDecodeTimeUs = 0;

            while (position < fileLength) {
                raf.seek(position);
                if (raf.read(header, 0, 8) != 8) {
                    break;
                }

                long atomSize = readUint32(header, 0);
                int atomType = readInt32(header, 4);

                // Handle extended size
                if (atomSize == 1) {
                    if (raf.read(header, 8, 8) != 8) {
                        break;
                    }
                    atomSize = readInt64(header, 8);
                } else if (atomSize == 0) {
                    atomSize = fileLength - position;
                }

                if (atomSize < 8) {
                    break;
                }

                if (atomType == TYPE_moof) {
                    // Found moof - read fragment duration from video track's trun
                    TrafInfo times = readMoofTimes(raf, position, atomSize, videoTrackId, usual, perSecond);
                    if (fragments.isEmpty() && times != null) filmStartUs = Math.max(0, times.firstUs);
                    long fragmentDurationUs = times == null ? 0 : (times.duration * 1000000L) / timescale;
                    long listedUs = times == null ? 0 : (times.oldDuration * 1000000L) / timescale;
                    oldUs += listedUs > 0 ? listedUs : 2000000;
                    if (times != null && times.start >= 0) {
                        long startUs = Math.max(0, inUs(times.start, timescale) - filmStartUs);
                        FragmentEntry before = fragments.isEmpty() ? null : fragments.get(fragments.size() - 1);
                        // one that doesn't move on (a writer that leaves them all at 0) says nothing
                        if (before == null || startUs > before.timeUs) {
                            cumulativeDecodeTimeUs = startUs;
                            if (before != null) before.durationUs = startUs - before.timeUs;
                        }
                    }

                    // Find mdat size following moof
                    long mdatSize = 0;
                    long mdatPos = position + atomSize;
                    if (mdatPos < fileLength) {
                        raf.seek(mdatPos);
                        if (raf.read(header, 0, 8) == 8) {
                            long mdatAtomSize = readUint32(header, 0);
                            int mdatAtomType = readInt32(header, 4);
                            if (mdatAtomType == TYPE_mdat) {
                                if (mdatAtomSize == 1) {
                                    if (raf.read(header, 8, 8) == 8) {
                                        mdatAtomSize = readInt64(header, 8);
                                    }
                                }
                                mdatSize = mdatAtomSize;
                            }
                        }
                    }

                    long fragmentSize = atomSize + mdatSize;
                    
                    // Create fragment entry with current cumulative time
                    FragmentEntry entry = new FragmentEntry(position, fragmentSize, cumulativeDecodeTimeUs);
                    entry.durationUs = fragmentDurationUs > 0 ? fragmentDurationUs : 2000000; // Default 2s
                    fragments.add(entry);

                    // Update cumulative time for next fragment
                    cumulativeDecodeTimeUs += entry.durationUs;
                }

                position += atomSize;
            }

        } catch (IOException e) {
            FLog.e(TAG, "Error scanning file: " + e.getMessage(), e);
            complete = false;
        }

        // Calculate total duration
        long totalDurationUs = 0;
        if (!fragments.isEmpty()) {
            FragmentEntry last = fragments.get(fragments.size() - 1);
            totalDurationUs = last.timeUs + last.durationUs;
        }

        FragmentIndex index = new FragmentIndex(fragments, totalDurationUs, timescale, complete);
        index.oldDurationUs = oldUs;
        index.startUs = filmStartUs;
        return index;
    }

    /** Ticks to microseconds; a clock that counts from 1970 would not fit when multiplied first. */
    private static long inUs(long ticks, long perSecond) {
        return ticks / perSecond * 1000000L + ticks % perSecond * 1000000L / perSecond;
    }

    /**
     * Reads the timescale and video track ID from the moov box.
     * Prefers video track's mdhd timescale since trun durations are in track timescale.
     */
    private MoovInfo readMoovInfo(Source raf, long moovPosition, long moovSize) 
            throws IOException {
        long position = moovPosition + 8; // Skip moov header
        long moovEnd = moovPosition + moovSize;
        byte[] header = new byte[32];
        long videoTimescale = 0;
        long firstTrackTimescale = 0;
        long mvhdTimescale = 0;
        int videoTrackId = 0;
        java.util.Map<Integer, Long> usual = new java.util.HashMap<>();
        java.util.Map<Integer, Long> perSecond = new java.util.HashMap<>();
        int trackNumber = 0; // Counter for track ID (1-based)

        while (position < moovEnd) {
            raf.seek(position);
            if (raf.read(header, 0, 8) != 8) {
                break;
            }

            long atomSize = readUint32(header, 0);
            int atomType = readInt32(header, 4);

            if (atomSize == 1) {
                if (raf.read(header, 8, 8) != 8) {
                    break;
                }
                atomSize = readInt64(header, 8);
            }

            if (atomSize < 8) {
                break;
            }

            if (atomType == TYPE_mvhd) {
                // Read mvhd for movie timescale (fallback)
                raf.seek(position + 8);
                if (raf.read(header, 0, 24) == 24) {
                    int version = header[0] & 0xFF;
                    if (version == 0) {
                        mvhdTimescale = readUint32(header, 12);
                    } else {
                        mvhdTimescale = readUint32(header, 20);
                    }
                }
            } else if (atomType == TYPE_mvex) {
                long at = position + 8, end = position + atomSize;
                while (at + 8 <= end) {
                    raf.seek(at);
                    if (raf.read(header, 0, 24) < 8) break;
                    long size = readUint32(header, 0);
                    if (size < 8) break;
                    if (readInt32(header, 4) == TYPE_trex) usual.put(readInt32(header, 12), readUint32(header, 20));
                    at += size;
                }
            } else if (atomType == TYPE_trak) {
                // Track IDs are 1-based and assigned in order of trak appearance
                trackNumber++;
                // Read track's mdhd timescale and check if it's video
                TrackInfo trackInfo = readTrakInfo(raf, position, atomSize);
                if (trackInfo != null) {
                    trackInfo.trackId = trackNumber;
                    perSecond.put(trackNumber, trackInfo.timescale);
                    if (firstTrackTimescale == 0) {
                        firstTrackTimescale = trackInfo.timescale;
                    }
                    if (trackInfo.isVideo && videoTimescale == 0) {
                        videoTimescale = trackInfo.timescale;
                        videoTrackId = trackNumber;
                    }
                }
            }

            position += atomSize;
        }

        // Prefer video track timescale, fall back to first track, then mvhd
        long timescale = videoTimescale > 0 ? videoTimescale : 
                      (firstTrackTimescale > 0 ? firstTrackTimescale : 
                      (mvhdTimescale > 0 ? mvhdTimescale : 1000));
        
        MoovInfo moovInfo = new MoovInfo();
        moovInfo.videoTimescale = timescale;
        moovInfo.videoTrackId = videoTrackId;
        moovInfo.usual = usual;
        moovInfo.perSecond = perSecond;
        return moovInfo;
    }

    /**
     * Info about a track from moov/trak.
     */
    private static class TrackInfo {
        long timescale;
        boolean isVideo;
        int trackId; // 1-based track ID (order in moov)
    }

    /**
     * Info about the movie from moov box.
     */
    private static class MoovInfo {
        long videoTimescale;
        int videoTrackId; // Track ID of the video track
        java.util.Map<Integer, Long> usual; // track ID to its frames' usual length (trex)
        java.util.Map<Integer, Long> perSecond; // track ID to its clock's ticks a second
    }

    /**
     * Reads track info (timescale and type) from a trak box.
     */
    private TrackInfo readTrakInfo(Source raf, long trakPosition, long trakSize) 
            throws IOException {
        long position = trakPosition + 8; // Skip trak header  
        long trakEnd = trakPosition + trakSize;
        byte[] header = new byte[32];
        TrackInfo info = new TrackInfo();

        while (position < trakEnd) {
            raf.seek(position);
            if (raf.read(header, 0, 8) != 8) {
                break;
            }

            long atomSize = readUint32(header, 0);
            int atomType = readInt32(header, 4);

            if (atomSize == 1) {
                if (raf.read(header, 8, 8) != 8) {
                    break;
                }
                atomSize = readInt64(header, 8);
            }

            if (atomSize < 8) {
                break;
            }

            if (atomType == TYPE_mdia) {
                // Search mdia for mdhd (timescale) and hdlr (handler type)
                readMdiaInfo(raf, position, atomSize, info);
            }

            position += atomSize;
        }

        return info.timescale > 0 ? info : null;
    }

    /**
     * Reads mdia info - timescale from mdhd and handler type from hdlr.
     */
    private void readMdiaInfo(Source raf, long mdiaPosition, long mdiaSize, TrackInfo info) 
            throws IOException {
        long position = mdiaPosition + 8; // Skip mdia header
        long mdiaEnd = mdiaPosition + mdiaSize;
        byte[] header = new byte[32];

        // hdlr handler type constant for video
        final int HANDLER_vide = 0x76696465; // 'vide'

        while (position < mdiaEnd) {
            raf.seek(position);
            if (raf.read(header, 0, 8) != 8) {
                break;
            }

            long atomSize = readUint32(header, 0);
            int atomType = readInt32(header, 4);

            if (atomSize == 1) {
                if (raf.read(header, 8, 8) != 8) {
                    break;
                }
                atomSize = readInt64(header, 8);
            }

            if (atomSize < 8) {
                break;
            }

            if (atomType == TYPE_mdhd) {
                // Read mdhd for timescale
                raf.seek(position + 8);
                if (raf.read(header, 0, 24) == 24) {
                    int version = header[0] & 0xFF;
                    if (version == 0) {
                        info.timescale = readUint32(header, 12);
                    } else {
                        info.timescale = readUint32(header, 20);
                    }
                }
            } else if (atomType == 0x68646C72) { // 'hdlr'
                // Read hdlr for handler type
                raf.seek(position + 8); // Skip box header
                if (raf.read(header, 0, 16) == 16) {
                    // hdlr: version(1) + flags(3) + pre_defined(4) + handler_type(4)
                    int handlerType = readInt32(header, 8);
                    info.isVideo = (handlerType == HANDLER_vide);
                }
            }

            position += atomSize;
        }
    }

    /**
     * A fragment's start time (when it has one) and the total length of its frames.
     * 
     * <p>NOTE: Each moof may contain multiple traf boxes (one per track). We use the VIDEO
     * track's duration since we're using video timescale.
     *
     * @param raf The file to read from.
     * @param moofPosition The position of the moof box.
     * @param moofSize The size of the moof box.
     * @param targetVideoTrackId The video track ID from moov (0 if unknown).
     * @param usual each track's frame length from moov, for a fragment that names none.
     * @return in timescale units: the video track's, else the first track's; null when there is none.
     */
    private TrafInfo readMoofTimes(Source raf, long moofPosition, long moofSize,
            int targetVideoTrackId, java.util.Map<Integer, Long> usual, java.util.Map<Integer, Long> perSecond) throws IOException {
        long position = moofPosition + 8; // Skip moof header
        long moofEnd = moofPosition + moofSize;
        byte[] header = new byte[24];
        TrafInfo video = null;
        TrafInfo first = null;
        long oldVideo = 0, oldFirst = 0;
        long firstUs = Long.MAX_VALUE;

        while (position < moofEnd) {
            raf.seek(position);
            if (raf.read(header, 0, 8) != 8) {
                break;
            }

            long atomSize = readUint32(header, 0);
            int atomType = readInt32(header, 4);

            if (atomSize == 1) {
                if (raf.read(header, 8, 8) != 8) {
                    break;
                }
                atomSize = readInt64(header, 8);
            }

            if (atomSize < 8) {
                break;
            }

            if (atomType == TYPE_traf) {
                // Read tfhd to get track_id, then trun for duration
                TrafInfo trafInfo = readTrafInfo(raf, position, atomSize, usual);
                if (trafInfo != null) {
                    Long clock = perSecond.get(trafInfo.trackId);
                    firstUs = Math.min(firstUs, trafInfo.start >= 0 && clock != null && clock > 0 ? inUs(trafInfo.start, clock) : 0);
                    if (oldFirst == 0) oldFirst = trafInfo.oldDuration;
                    if (trafInfo.trackId == targetVideoTrackId && oldVideo == 0) oldVideo = trafInfo.oldDuration;
                    if (first == null || first.duration == 0) first = trafInfo;
                    // Match against the video track ID we found in moov
                    if (trafInfo.trackId == targetVideoTrackId && (video == null || video.duration == 0)) video = trafInfo;
                }
            }

            position += atomSize;
        }

        // Prefer video track duration, fall back to first track
        TrafInfo best = video != null && video.duration > 0 ? video : first;
        if (best != null) {
            best.oldDuration = oldVideo > 0 ? oldVideo : oldFirst;
            best.firstUs = firstUs == Long.MAX_VALUE ? 0 : firstUs;
        }
        return best;
    }

    /**
     * Info from a traf box.
     */
    private static class TrafInfo {
        int trackId;
        long duration;
        long oldDuration;  // as measured before 12-23: the last run's listed lengths, 0 when none are listed
        long start = -1;   // tfdt, -1 when the fragment has none
        long firstUs;      // the earliest start of its tracks
    }

    /**
     * Reads track_id from tfhd and duration from trun inside a traf.
     */
    private TrafInfo readTrafInfo(Source raf, long trafPosition, long trafSize, java.util.Map<Integer, Long> usual)
            throws IOException {
        long frame = 0;   // each frame's length where the run doesn't list them
        long position = trafPosition + 8; // Skip traf header
        long trafEnd = trafPosition + trafSize;
        byte[] header = new byte[32];
        TrafInfo info = new TrafInfo();

        // Type constants
        final int TYPE_tfhd = 0x74666864; // 'tfhd'

        while (position < trafEnd) {
            raf.seek(position);
            if (raf.read(header, 0, 8) != 8) {
                break;
            }

            long atomSize = readUint32(header, 0);
            int atomType = readInt32(header, 4);

            if (atomSize == 1) {
                if (raf.read(header, 8, 8) != 8) {
                    break;
                }
                atomSize = readInt64(header, 8);
            }

            if (atomSize < 8) {
                break;
            }

            if (atomType == TYPE_tfhd) {
                // Read tfhd: version(1) + flags(3) + track_id(4), then the fields its flags name
                raf.seek(position + 8);
                if (raf.read(header, 0, 8) == 8) {
                    int flags = readInt32(header, 0);
                    info.trackId = readInt32(header, 4);
                    Long known = usual.get(info.trackId);
                    frame = known != null ? known : 0;
                    if ((flags & 0x8) != 0) {
                        raf.seek(position + 16 + ((flags & 0x1) != 0 ? 8 : 0) + ((flags & 0x2) != 0 ? 4 : 0));
                        if (raf.read(header, 0, 4) == 4) frame = readUint32(header, 0);
                    }
                }
            } else if (atomType == TYPE_tfdt) {
                raf.seek(position + 8);
                if (raf.read(header, 0, 8) == 8) {
                    if (header[0] == 0) info.start = readUint32(header, 4);
                    else if (raf.read(header, 8, 4) == 4) info.start = readInt64(header, 4);
                }
            } else if (atomType == TYPE_trun) {
                // Parse trun box for sample durations
                long run = readTrunDuration(raf, position, atomSize, frame);
                info.duration += run;   // a fragment may hold several runs
                raf.seek(position + 8);
                boolean listed = raf.read(header, 0, 4) == 4 && (readInt32(header, 0) & 0x100) != 0;
                info.oldDuration = listed ? run : 0;
            }

            position += atomSize;
        }

        return info.trackId > 0 ? info : null;
    }

    /**
     * Reads sample count and durations from a trun box.
     * 
     * trun box structure:
     * - 1 byte version
     * - 3 bytes flags (tr_flags)
     * - 4 bytes sample_count
     * - if (tr_flags & 0x001) 4 bytes data_offset
     * - if (tr_flags & 0x004) 4 bytes first_sample_flags
     * - then for each sample (sample_count times):
     *   - if (tr_flags & 0x100) 4 bytes sample_duration
     *   - if (tr_flags & 0x200) 4 bytes sample_size
     *   - if (tr_flags & 0x400) 4 bytes sample_flags
     *   - if (tr_flags & 0x800) 4 bytes sample_composition_time_offset
     */
    private long readTrunDuration(Source raf, long trunPosition, long trunSize, long frame)
            throws IOException {
        // Read trun header: version (1) + flags (3) + sample_count (4)
        raf.seek(trunPosition + 8); // Skip box header
        byte[] data = new byte[8];
        if (raf.read(data, 0, 8) != 8) {
            return 0;
        }

        int version = data[0] & 0xFF;
        int flags = ((data[1] & 0xFF) << 16) | ((data[2] & 0xFF) << 8) | (data[3] & 0xFF);
        long sampleCount = readUint32(data, 4);

        // Check if sample_duration is present
        boolean hasSampleDuration = (flags & 0x100) != 0;
        boolean hasDataOffset = (flags & 0x001) != 0;
        boolean hasFirstSampleFlags = (flags & 0x004) != 0;
        boolean hasSampleSize = (flags & 0x200) != 0;
        boolean hasSampleFlags = (flags & 0x400) != 0;
        boolean hasSampleCTO = (flags & 0x800) != 0;

        if (!hasSampleDuration) {
            // All the same length, named once for the fragment or the track (ffmpeg, OBS). Guessing 2 s a fragment here cut
            // 34 s off a 35-minute film (Note 9, 12-23). None named anywhere: 0, and the caller still guesses.
            return sampleCount * frame;
        }

        // Calculate offset to sample table
        int offset = 8; // Already read version/flags/sample_count
        if (hasDataOffset) offset += 4;
        if (hasFirstSampleFlags) offset += 4;

        // Read all sample durations
        int bytesPerSample = 0;
        if (hasSampleDuration) bytesPerSample += 4;
        if (hasSampleSize) bytesPerSample += 4;
        if (hasSampleFlags) bytesPerSample += 4;
        if (hasSampleCTO) bytesPerSample += 4;

        // Read sample data in chunks
        long totalDuration = 0;
        int durationOffsetInSample = 0; // duration is first if present

        // Limit how many samples we read at once
        int maxSamplesPerRead = 256;
        byte[] sampleData = new byte[maxSamplesPerRead * bytesPerSample];

        raf.seek(trunPosition + 8 + offset);
        long remainingSamples = sampleCount;
        
        while (remainingSamples > 0) {
            int samplesToRead = (int) Math.min(remainingSamples, maxSamplesPerRead);
            int bytesToRead = samplesToRead * bytesPerSample;
            int bytesRead = raf.read(sampleData, 0, bytesToRead);
            
            if (bytesRead < bytesToRead) {
                break;
            }

            for (int i = 0; i < samplesToRead; i++) {
                int sampleOffset = i * bytesPerSample + durationOffsetInSample;
                long sampleDuration = readUint32(sampleData, sampleOffset);
                totalDuration += sampleDuration;
            }

            remainingSamples -= samplesToRead;
        }

        return totalDuration;
    }

    /**
     * Seek-and-read over a channel through one 8 KB window: a fragment's header boxes sit side by side (about 2 KB), so
     * each fragment costs one read of the file instead of the twenty-odd tiny ones that took seconds on an SD card.
     */
    private static final class Source {
        private final FileChannel channel;
        private final long length;
        private final ByteBuffer window = ByteBuffer.allocate(8192);
        private long windowStart;
        private int windowLength;
        private long position;

        Source(FileChannel channel) throws IOException {
            this.channel = channel;
            this.length = channel.size();
        }

        long length() { return length; }

        void seek(long to) throws IOException {
            if (to < 0) throw new IOException("Bad box position " + to);
            position = to;
        }

        /** Up to {@code count} bytes from the current position; fewer only at the end of the file, -1 past it. */
        int read(byte[] into, int offset, int count) throws IOException {
            int done = 0;
            while (done < count) {
                if (position < windowStart || position >= windowStart + windowLength) {
                    if (!fill()) break;
                }
                int at = (int) (position - windowStart);
                int n = Math.min(count - done, windowLength - at);
                System.arraycopy(window.array(), at, into, offset + done, n);
                position += n;
                done += n;
            }
            return done == 0 && count > 0 ? -1 : done;
        }

        private boolean fill() throws IOException {
            window.clear();
            while (window.hasRemaining()) {
                if (channel.read(window, position + window.position()) < 0) break;
            }
            windowStart = position;
            windowLength = window.position();
            return windowLength > 0;
        }
    }

    // Utility methods for reading bytes

    private static long readUint32(byte[] data, int offset) {
        return ((long) (data[offset] & 0xFF) << 24) |
               ((long) (data[offset + 1] & 0xFF) << 16) |
               ((long) (data[offset + 2] & 0xFF) << 8) |
               ((long) (data[offset + 3] & 0xFF));
    }

    private static int readInt32(byte[] data, int offset) {
        return ((data[offset] & 0xFF) << 24) |
               ((data[offset + 1] & 0xFF) << 16) |
               ((data[offset + 2] & 0xFF) << 8) |
               (data[offset + 3] & 0xFF);
    }

    private static long readInt64(byte[] data, int offset) {
        return ((long) (data[offset] & 0xFF) << 56) |
               ((long) (data[offset + 1] & 0xFF) << 48) |
               ((long) (data[offset + 2] & 0xFF) << 40) |
               ((long) (data[offset + 3] & 0xFF) << 32) |
               ((long) (data[offset + 4] & 0xFF) << 24) |
               ((long) (data[offset + 5] & 0xFF) << 16) |
               ((long) (data[offset + 6] & 0xFF) << 8) |
               ((long) (data[offset + 7] & 0xFF));
    }
}
