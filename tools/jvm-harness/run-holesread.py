"""STU-holesread: the readers that count samples (the tape, the wave, the sound of scrubbing, the tape as it is heard) all
take them from DecodedSound. The production DecodedSound and SoundHoles, with the decoder's buffers of a film whose
recorder lost blocks of its sound: is each second's click where the film has it, and what becomes of waves made before?
Usage: python -B tools/jvm-harness/run-holesread.py"""
from pathlib import Path
import subprocess
import sys
import tempfile

ROOT = Path(__file__).resolve().parents[2]
MAIN = ROOT / "app/src/main/java/com/fadcam"
STUBS = {
    "androidx.annotation.NonNull": "public @interface NonNull {}",
    "androidx.annotation.Nullable": "public @interface Nullable {}",
    "android.content.Context": "public class Context {}",
    "android.net.Uri": "public class Uri {}",
    "android.media.AudioFormat": "public class AudioFormat { public static final int ENCODING_PCM_16BIT=2,ENCODING_PCM_8BIT=3,ENCODING_PCM_FLOAT=4; }",
    "android.media.MediaCodec": "public class MediaCodec { public static class BufferInfo { public int offset,size,flags; public long presentationTimeUs; } }",
    "android.media.MediaFormat": """public class MediaFormat {
        public static final String KEY_SAMPLE_RATE="rate",KEY_CHANNEL_COUNT="ch",KEY_PCM_ENCODING="enc",KEY_MIME="mime";
        public static String mime="audio/mp4a-latm"; final int rate,ch; public MediaFormat(int r,int c){rate=r;ch=c;}
        public boolean containsKey(String k){return !k.equals(KEY_PCM_ENCODING);} public int getInteger(String k){return k.equals(KEY_CHANNEL_COUNT)?ch:rate;}
        public String getString(String k){return mime;} public java.nio.ByteBuffer getByteBuffer(String k){return null;} }""",
    "android.media.MediaExtractor": """public class MediaExtractor { public void setDataSource(android.content.Context c,android.net.Uri u,Object o) throws java.io.IOException {}
        public int getTrackCount(){return 1;} public MediaFormat getTrackFormat(int i){return new MediaFormat(48000,1);} public void release(){} }""",
    "com.fadcam.FLog": "public class FLog { public static void w(String a,String b,Throwable t){} }",
    "com.fadcam.ui.faditor.export.AacIndex": "public class AacIndex { public static SoundHoles give; public static SoundHoles holes(android.content.Context c,android.net.Uri u){return give;} }",
    "com.fadcam.ui.faditor.waveform.BandWaveformExtractor": "class BandWaveformExtractor { static android.net.Uri resolveDecodeUri(android.content.Context c,android.net.Uri u){return u;} }",
}
TEST = r"""
package com.fadcam.ui.faditor.waveform;

import android.content.Context;
import android.media.*;
import android.net.Uri;
import com.fadcam.ui.faditor.export.AacIndex;
import com.fadcam.ui.faditor.export.SoundHoles;
import java.io.*;
import java.nio.*;
import java.util.*;

public class HolesReadTest {
    static int passed, failed;
    static void check(boolean ok, String what) { System.out.println((ok ? "PASS  " : "FAIL  ") + what); if (ok) passed++; else failed++; }

    /** Decodes {@code pieces} from {@code from} on, {@code many} to a buffer, and counts; true when every click is in its place. */
    static void clicks(String what, int[] pieces, int from, int many, int ch, boolean keep) {
        DecodedSound s = new DecodedSound(new MediaFormat(48000, ch));
        if (keep) s.inTime(new Context(), new Uri());
        long here = -1;
        double worst = 0, last = 0;
        int n = 0, quiet = 48000;
        for (int k = from; k < pieces.length; k += many) {
            int of = Math.min(many, pieces.length - k);
            ByteBuffer b = ByteBuffer.allocate(of * 2048 * ch).order(ByteOrder.LITTLE_ENDIAN);
            for (int j = 0; j < of; j++) for (int i = 0; i < 1024; i++) {
                long at = pieces[k + j] * 1024L + i;
                for (int c = 0; c < ch; c++) b.putShort((short) (at % 48000 < 1440 && at > 24000 ? 16000 : 50));
            }
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            info.size = of * 2048 * ch;
            info.presentationTimeUs = pieces[k] * 1024L * 1_000_000 / 48000;
            if (here < 0) here = Math.round(info.presentationTimeUs * 0.048);
            int got = s.read(b, info);
            for (int i = 0; i + ch <= got; i += ch, here++) {
                if (s.pcm[i + ch - 1] < 1000) { quiet++; continue; }
                if (quiet > 4800) {
                    double off = here / 48.0 - Math.round(here / 48000.0) * 1000;
                    n++;
                    last = off;
                    if (Math.abs(off) > Math.abs(worst)) worst = off;
                }
                quiet = 0;
            }
        }
        check(n > 3 && Math.abs(worst) <= 1, String.format(Locale.US, "%s: %d clicks, off by at most %.1f ms, the last by %.1f", what, n, worst, last));
    }

    static int[] film(java.util.function.IntPredicate lost) {
        List<Integer> l = new ArrayList<>();
        for (int k = 0; k < 2800; k++) if (!lost.test(k)) l.add(k);
        int[] a = new int[l.size()];
        for (int i = 0; i < a.length; i++) a[i] = l.get(i);
        long[] pts = new long[a.length];
        for (int i = 0; i < a.length; i++) pts[i] = a[i] * 1024L * 1_000_000 / 48000;
        SoundHoles h = SoundHoles.in(pts, 48000);
        AacIndex.give = h.none() ? null : h;
        return a;
    }

    static boolean holds(int version, int now, int earlier) throws Exception {
        File f = File.createTempFile("wave", ".bin");
        try {
            try (DataOutputStream o = new DataOutputStream(new FileOutputStream(f))) { o.writeInt(version); o.writeInt(7); }
            boolean h = DecodedSound.stillInTime(new Context(), new Uri(), f, version, now, earlier);
            try (DataInputStream i = new DataInputStream(new FileInputStream(f))) {
                int v = i.readInt();
                if (v != (h ? now : version) || i.readInt() != 7) throw new AssertionError("the file says " + v);
            }
            return h;
        } finally { f.delete(); }
    }

    public static void main(String[] args) throws Exception {
        clicks("no holes", film(k -> false), 0, 1, 1, true);
        boolean plain = holds(2, 3, 1) && holds(1, 3, 1) && holds(3, 3, 1) && !holds(0, 3, 1) && !holds(4, 3, 1);
        check(plain, "no holes: a wave made before goes on being used");
        MediaFormat.mime = "audio/flac";
        check(holds(2, 3, 1) && !holds(1, 3, 1), "a sound once misread: read right by the version before this, read again from an older one");
        MediaFormat.mime = "audio/mp4a-latm";
        int[] small = film(k -> k % 94 >= 70 && k % 94 < 78);
        clicks("many small holes", small, 0, 1, 1, true);
        clicks("the same, two channels", small, 0, 1, 2, true);
        clicks("the same, three pieces to a buffer", small, 0, 3, 1, true);
        clicks("the same, from the middle on", small, 1301, 1, 1, true);
        clicks("the same, from the piece just before a hole", small, 69, 1, 1, true);
        check(!holds(2, 3, 1) && !holds(1, 3, 1) && holds(3, 3, 1), "holes: a wave made before is made again");
        int[] large = film(k -> k >= 586 && k < 1100);
        clicks("one hole of 11 s", large, 0, 1, 2, true);
        if (args.length > 0) clicks("(as it was) many small holes", small, 0, 1, 1, false);
        System.out.println("HolesRead: " + passed + " passed, " + failed + " failed");
        System.exit(failed == 0 ? 0 : 1);
    }
}
"""


def main() -> int:
    with tempfile.TemporaryDirectory() as tmp:
        work = Path(tmp)
        files = [MAIN / "ui/faditor/waveform/DecodedSound.java", MAIN / "ui/faditor/export/SoundHoles.java", MAIN / "vislab/audio/PcmShorts.java"]
        for name, body in {**STUBS, "com.fadcam.ui.faditor.waveform.HolesReadTest": None}.items():
            pkg, cls = name.rsplit(".", 1)
            f = work / "src" / pkg.replace(".", "/") / f"{cls}.java"
            f.parent.mkdir(parents=True, exist_ok=True)
            f.write_text(TEST if body is None else f"package {pkg};\n{body}\n", encoding="utf-8")
            files.append(f)
        r = subprocess.run(["javac", "-nowarn", "-encoding", "UTF-8", "-d", str(work / "out"), *map(str, files)], capture_output=True, text=True)
        if r.returncode:
            print(r.stdout + r.stderr)
            return 1
        return subprocess.run(["java", "-cp", str(work / "out"), "com.fadcam.ui.faditor.waveform.HolesReadTest", *sys.argv[1:]]).returncode


if __name__ == "__main__":
    sys.exit(main())