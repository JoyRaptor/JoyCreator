package androidx.media3.extractor.mp4;

import androidx.media3.extractor.*;

/** Harness stand-in (run-fmp4open.sh ONLY). */
public final class FragmentedMp4Extractor implements Extractor {
    private ExtractorOutput out;
    public FragmentedMp4Extractor(androidx.media3.extractor.text.DefaultSubtitleParserFactory f) {}
    public boolean sniff(ExtractorInput in) { return true; }
    public void init(ExtractorOutput o) { out = o; }
    /** Like the real one on a recording with no sidx: it reports a source that cannot seek. */
    public int read(ExtractorInput in, PositionHolder at) {
        out.seekMap(new SeekMap.Unseekable(androidx.media3.common.C.TIME_UNSET));
        return -1;
    }
    public void seek(long position, long timeUs) {}
    public void release() {}
}
