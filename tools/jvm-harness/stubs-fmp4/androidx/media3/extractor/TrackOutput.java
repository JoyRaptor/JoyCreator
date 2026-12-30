package androidx.media3.extractor;

/** Harness stand-in (run-fmp4open.sh ONLY). */
public interface TrackOutput {
    final class CryptoData {}
    default void sampleMetadata(long timeUs, int flags, int size, int offset, CryptoData crypto) {}
}
