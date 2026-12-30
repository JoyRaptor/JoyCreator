package androidx.media3.extractor;

/** Harness stand-in (run-fmp4open.sh ONLY). */
public class ForwardingTrackOutput implements TrackOutput {
    private final TrackOutput to;
    public ForwardingTrackOutput(TrackOutput to) { this.to = to; }
    @Override public void sampleMetadata(long timeUs, int flags, int size, int offset, CryptoData crypto) { to.sampleMetadata(timeUs, flags, size, offset, crypto); }
}
