package androidx.media3.extractor;

/** Harness stand-in (run-fmp4open.sh ONLY). */
public interface ExtractorOutput {
    TrackOutput track(int id, int type);
    void endTracks();
    void seekMap(SeekMap map);
}
