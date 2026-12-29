package com.fadcam.playback;

import androidx.media3.common.DataReader;
import androidx.media3.common.Format;
import androidx.media3.common.util.ParsableByteArray;
import androidx.media3.extractor.DefaultExtractorInput;
import androidx.media3.extractor.Extractor;
import androidx.media3.extractor.ExtractorInput;
import androidx.media3.extractor.ExtractorOutput;
import androidx.media3.extractor.PositionHolder;
import androidx.media3.extractor.SeekMap;
import androidx.media3.extractor.TrackOutput;

import java.io.File;
import java.io.RandomAccessFile;
import java.lang.reflect.Constructor;
import java.lang.reflect.Proxy;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.function.LongSupplier;

/**
 * PLAY-g3 (12-29): a film in pieces whose clock starts at 3 s and not at 0 (a stretch cut out of a longer recording or a
 * stream). Its words are heard from its beginning (ffmpeg counts from there), so the player has to count from there too;
 * and Studio offered to "put back" 3 s of it that never were. Real Media3 reader, real ffmpeg.
 */
public class LateFilmTest {
    static int failed;

    static void check(String what, boolean ok) {
        System.out.println((ok ? "ok   " : "FAIL ") + what);
        if (!ok) failed++;
    }

    /** What the player is given: the times of the pictures and of the sound. */
    static final class Read implements ExtractorOutput {
        final List<Long> pictures = new ArrayList<>(), sounds = new ArrayList<>();
        SeekMap map;

        @Override public TrackOutput track(int id, int type) {
            List<Long> to = type == 2 ? pictures : sounds;
            return new TrackOutput() {
                @Override public void format(Format f) { }
                @Override public int sampleData(DataReader in, int n, boolean eof, int part) throws java.io.IOException {
                    return in.read(new byte[n], 0, n);
                }
                @Override public void sampleData(ParsableByteArray d, int n, int part) { d.skipBytes(n); }
                @Override public void sampleMetadata(long us, int flags, int size, int offset, CryptoData c) { to.add(us); }
            };
        }
        @Override public void endTracks() { }
        @Override public void seekMap(SeekMap m) { map = m; }
    }

    /** The app's own reader of such films, from the start ({@code us} below 0) or after a seek. */
    static Read read(File f, long us) throws Exception {
        FragmentedMp4IndexBuilder.FragmentIndex index = new FragmentedMp4IndexBuilder().buildIndex(f);
        String factory = SeekableFragmentedMp4MediaSourceFactory.class.getName();
        Class<?> source = Class.forName(factory + "$IndexSource");
        Constructor<?> make = Class.forName(factory + "$SeekMapInjectingExtractor").getDeclaredConstructor(source, LongSupplier.class);
        make.setAccessible(true);
        Extractor x = (Extractor) make.newInstance(Proxy.newProxyInstance(source.getClassLoader(), new Class<?>[]{source}, (p, m, a) -> index),
                (LongSupplier) () -> -1L);
        Read r = new Read();
        x.init(r);
        try (RandomAccessFile raf = new RandomAccessFile(f, "r")) {
            DataReader d = raf::read;
            ExtractorInput in = new DefaultExtractorInput(d, 0, raf.length());
            PositionHolder to = new PositionHolder();
            boolean asked = us < 0;
            for (int got; (got = x.read(in, to)) != Extractor.RESULT_END_OF_INPUT; ) {
                if (got == Extractor.RESULT_SEEK) {
                    raf.seek(to.position);
                    in = new DefaultExtractorInput(d, to.position, raf.length());
                }
                if (!asked && r.map != null && !r.pictures.isEmpty()) {
                    asked = true;
                    long at = r.map.getSeekPoints(us).first.position;
                    r.pictures.clear();
                    r.sounds.clear();
                    x.seek(at, us);
                    raf.seek(at);
                    in = new DefaultExtractorInput(d, at, raf.length());
                }
            }
        }
        return r;
    }

    /** Every piece starts {@code seconds} later than it was written. */
    static void late(File from, File to, double seconds) throws Exception {
        ByteBuffer b = ByteBuffer.wrap(Files.readAllBytes(from.toPath()));
        boxes(b, 0, b.limit(), new long[8], seconds, new int[1]);
        Files.write(to.toPath(), b.array());
    }

    static void boxes(ByteBuffer b, int from, int to, long[] perSecond, double seconds, int[] track) {
        for (int i = from; i + 8 <= to; i += b.getInt(i)) {
            byte[] n = new byte[4];
            for (int k = 0; k < 4; k++) n[k] = b.get(i + 4 + k);
            String kind = new String(n, java.nio.charset.StandardCharsets.US_ASCII);
            int end = i + b.getInt(i);
            switch (kind) {
                case "moov": case "trak": case "mdia": case "moof": case "traf": boxes(b, i + 8, end, perSecond, seconds, track); break;
                case "tkhd": track[0] = b.getInt(i + (b.get(i + 8) == 1 ? 28 : 20)); break;
                case "mdhd": perSecond[track[0]] = b.getInt(i + (b.get(i + 8) == 1 ? 28 : 20)); break;
                case "tfhd": track[0] = b.getInt(i + 12); break;
                case "tfdt": {
                    long more = Math.round(seconds * perSecond[track[0]]);
                    if (b.get(i + 8) == 1) b.putLong(i + 12, b.getLong(i + 12) + more);
                    else b.putInt(i + 12, (int) (b.getInt(i + 12) + more));
                    break;
                }
                default:
            }
        }
    }

    static void run(String... cmd) throws Exception {
        Process p = new ProcessBuilder(cmd).inheritIO().start();
        if (p.waitFor() != 0) throw new IllegalStateException(String.join(" ", cmd));
    }

    /** The first sound in it, as the app hears a film for its words (TranscriptionEngine.extractPcm), in ms. */
    static long heardMs(File f, File dir) throws Exception {
        File pcm = new File(dir, "heard.pcm");
        run("ffmpeg", "-v", "error", "-y", "-ss", "0", "-i", f.getPath(), "-ss", "0", "-t", "30", "-vn", "-af",
                "aresample=async=1:first_pts=0", "-ac", "1", "-ar", "16000", "-f", "s16le", pcm.getPath());
        byte[] d = Files.readAllBytes(pcm.toPath());
        for (int i = 0; i + 1 < d.length; i += 2) if (Math.abs((short) (d[i] & 0xFF | d[i + 1] << 8)) > 1500) return i / 2 * 1000L / 16000;
        return -1;
    }

    public static void main(String[] a) throws Exception {
        File dir = Files.createTempDirectory("latefilm").toFile();
        File plain = new File(dir, "plain.mp4"), late = new File(dir, "late.mp4");
        // a tone from 5 s on
        run("ffmpeg", "-v", "error", "-y", "-f", "lavfi", "-i", "testsrc2=s=160x120:r=30:d=20", "-f", "lavfi", "-i",
                "sine=440:d=14.5,adelay=5000", "-c:v", "libx264", "-g", "60", "-bf", "0", "-pix_fmt", "yuv420p", "-c:a", "aac",
                "-movflags", "+frag_keyframe+empty_moov+default_base_moof", plain.getPath());
        late(plain, late, 3);
        for (File f : new File[]{plain, late}) {
            String name = f == plain ? "starts at 0: " : "starts at 3 s: ";
            FragmentedMp4IndexBuilder.FragmentIndex index = new FragmentedMp4IndexBuilder().buildIndex(f);
            Read r = read(f, -1);
            long heard = heardMs(f, dir), played = r.sounds.get(0) / 1000 + 5000;
            check(name + "its length is 20 s, got " + index.durationUs / 1000 + " ms", Math.abs(index.durationUs - 20_000_000L) < 50_000);
            check(name + "it plays from 0, got " + r.pictures.get(0) / 1000 + " ms", Math.abs(r.pictures.get(0)) < 40_000);
            check(name + "a word heard at " + heard + " ms is said at " + played + " ms", heard > 0 && Math.abs(heard - played) < 60);
            OldFilmLength cut = OldFilmLength.from(index);
            check(name + "nothing is offered back" + (cut == null ? "" : ", but it was: " + (cut.trueMs - cut.oldMs) + " ms") + " (the old count was " + index.oldDurationUs / 1000 + " ms)", cut == null);
            Read s = read(f, 11_000_000L);
            check(name + "a jump to 11 s reads from the piece that holds it, got " + s.pictures.get(0) / 1000 + " ms",
                    s.pictures.get(0) <= 11_000_000L && s.pictures.get(0) >= 8_900_000L);
            check(name + "sound and picture keep their distance", Math.abs(r.sounds.get(0) - r.pictures.get(0)) < 40_000);
        }
        System.out.println(failed == 0 ? "ALL PASS" : failed + " FAILED");
        System.exit(failed == 0 ? 0 : 1);
    }
}
