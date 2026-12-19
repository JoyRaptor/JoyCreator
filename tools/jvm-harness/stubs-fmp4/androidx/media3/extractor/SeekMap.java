package androidx.media3.extractor;

/** Harness stand-in (run-fmp4open.sh ONLY). */
public interface SeekMap {
    boolean isSeekable();
    long getDurationUs();
    final class Unseekable implements SeekMap {
        private final long durationUs;
        public Unseekable(long durationUs) { this.durationUs = durationUs; }
        public boolean isSeekable() { return false; }
        public long getDurationUs() { return durationUs; }
    }
}
