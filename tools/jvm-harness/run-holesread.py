"""STU-holesread: the readers that count samples (the tape, the wave, the sound of scrubbing, the tape as it is heard) all
take them from DecodedSound. The production DecodedSound and SoundHoles, with the decoder's buffers of a film whose
recorder lost blocks of its sound: is each second's click where the film has it, and what becomes of waves made before?
Usage: python -B tools/jvm-harness/run-holesread.py"""
from pathlib import Path
import shutil
import subprocess
import sys
import tempfile
import time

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
        if (args.length > 1) {       // the chain a Clean of a film with a hole in every second gets
            List<Long> pts = new ArrayList<>();
            for (long k = 0; k < 600 * 48000L / 1024; k++) if (k * 1024 % 48000 < 24000 || k * 1024 % 48000 >= 32000) pts.add(k * 1024 * 1_000_000 / 48000);
            SoundHoles h = SoundHoles.in(pts.stream().mapToLong(x -> x).toArray(), 48000);
            java.nio.file.Files.writeString(java.nio.file.Path.of(args[1]), h.filling(0, 600_000));
            System.out.println(h.count());
            return;
        }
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


def many(work: Path) -> int:
    """Ten minutes with a hole in every second, through the real FFmpeg: a chain of hundreds of parts."""
    if not shutil.which("ffmpeg"):
        print("NOT RUN: a film with hundreds of holes: no ffmpeg on this machine")
        return 0
    chain = work / "chain.txt"
    count = int(subprocess.run(["java", "-cp", str(work / "out"), "com.fadcam.ui.faditor.waveform.HolesReadTest", "chain", str(chain)],
                               capture_output=True, text=True, check=True).stdout)
    second = b"\x00\x40" * 1440 + bytes(2 * (48000 - 1440))
    whole = second * 600
    closed = b"".join(whole[k * 2048:(k + 1) * 2048] for k in range(600 * 48000 // 1024) if not 24000 <= k * 1024 % 48000 < 32000)
    (work / "closed.pcm").write_bytes(closed)
    raw = ["-f", "s16le", "-ar", "48000", "-ac", "1"]
    began = time.time()
    subprocess.run(["ffmpeg", "-nostdin", "-v", "error", "-y", *raw, "-i", str(work / "closed.pcm"), "-filter_script:a" if old_ffmpeg() else "-/af", str(chain),
                    *raw, str(work / "filled.pcm")], check=True, timeout=300)
    took, out = time.time() - began, (work / "filled.pcm").read_bytes()
    off = []
    for s in range(600):
        at = out.find(b"\x00\x40", max(0, s * 96000 - 24000))
        while at >= 0 and at % 2:
            at = out.find(b"\x00\x40", at + 1)
        off.append(1000.0 if at < 0 else abs(at / 96 - s * 1000))
    ok = count > 500 and max(off) <= 1 and abs(len(out) / 96 - 600_000) < 200
    print(f"{'PASS' if ok else 'FAIL'}  {count} holes in ten minutes: a chain of {chain.stat().st_size} letters, {took:.1f} s; 600 clicks, off by at most {max(off):.2f} ms")
    return 0 if ok else 1


def old_ffmpeg() -> bool:
    """Before 7 a chain from a file had an option of its own."""
    said = subprocess.run(["ffmpeg", "-version"], capture_output=True, text=True).stdout.split()[2].lstrip("n")
    return said.split(".")[0].isdigit() and int(said.split(".")[0]) < 7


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
        bad = subprocess.run(["java", "-cp", str(work / "out"), "com.fadcam.ui.faditor.waveform.HolesReadTest", *sys.argv[1:2]]).returncode
        return bad or many(work)


if __name__ == "__main__":
    sys.exit(main())