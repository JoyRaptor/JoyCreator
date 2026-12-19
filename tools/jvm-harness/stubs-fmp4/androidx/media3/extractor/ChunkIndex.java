package androidx.media3.extractor;

/** Harness stand-in (run-fmp4open.sh ONLY). */
public final class ChunkIndex implements SeekMap {
    public final int length;
    public final int[] sizes;
    public final long[] offsets, durationsUs, timesUs;
    public ChunkIndex(int[] sizes, long[] offsets, long[] durationsUs, long[] timesUs) {
        this.sizes = sizes; this.offsets = offsets; this.durationsUs = durationsUs; this.timesUs = timesUs;
        length = sizes.length;
    }
    public boolean isSeekable() { return true; }
    public long getDurationUs() { return length == 0 ? 0 : timesUs[length - 1] + durationsUs[length - 1]; }
}
