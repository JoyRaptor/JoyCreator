package androidx.media3.extractor;

/** Harness stand-in (run-fmp4open.sh ONLY). */
public interface Extractor {
    boolean sniff(ExtractorInput in) throws java.io.IOException;
    default com.google.common.collect.ImmutableList<SniffFailure> getSniffFailureDetails() { return null; }
    void init(ExtractorOutput out);
    int read(ExtractorInput in, PositionHolder at) throws java.io.IOException;
    void seek(long position, long timeUs);
    void release();
}
