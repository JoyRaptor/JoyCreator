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
import androidx.media3.extractor.mp3.Mp3Extractor;
import androidx.media3.extractor.mp4.Mp4Extractor;
import androidx.media3.extractor.text.SubtitleParser;

import com.fadcam.ui.faditor.util.ExactMp3;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.RandomAccessFile;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** W1-P014 edges: a cut in an MP3 lands where it was made. The app's own player code reads the songs; ffmpeg made them. */
public class ExactMp3Test {
    static int passes, fails;
    static void check(boolean ok, String what) { System.out.println((ok ? "  ok " : "FAIL ") + what); if (ok) passes++; else fails++; }

    static final class Read implements ExtractorOutput, TrackOutput {
        final List<byte[]> pieces = new ArrayList<>();
        final List<Long> times = new ArrayList<>();
        ByteArrayOutputStream now = new ByteArrayOutputStream();
        SeekMap map;
        Format format;
        public TrackOutput track(int id, int type) { return this; }
        public void endTracks() {}
        public void seekMap(SeekMap m) { map = m; }
        public void format(Format f) { format = f; }
        public int sampleData(DataReader in, int n, boolean eof, int part) throws java.io.IOException {
            byte[] b = new byte[n];
            int got = in.read(b, 0, n);
            if (got > 0) now.write(b, 0, got);
            return got;
        }
        public void sampleData(ParsableByteArray d, int n, int part) { byte[] b = new byte[n]; d.readBytes(b, 0, n); now.write(b, 0, n); }
        public void sampleMetadata(long us, int flags, int size, int offset, CryptoData c) {
            byte[] all = now.toByteArray();
            pieces.add(Arrays.copyOfRange(all, all.length - offset - size, all.length - offset));
            times.add(us);
            now.reset();
            now.write(all, all.length - offset, offset);
        }
    }

    /** Reads {@code most} pieces from {@code us} on (-1 = from the start). */
    static Read read(File f, boolean mp4, long us, int most) throws Exception {
        Read r = new Read();
        Extractor x = mp4 ? new Mp4Extractor(SubtitleParser.Factory.UNSUPPORTED) : new Mp3Extractor();
        x.init(r);
        try (RandomAccessFile raf = new RandomAccessFile(f, "r")) {
            DataReader d = (b, o, n) -> raf.read(b, o, n);
            ExtractorInput in = new DefaultExtractorInput(d, 0, raf.length());
            PositionHolder to = new PositionHolder();
            boolean asked = us < 0;
            while (r.pieces.size() < most) {
                if (!asked && r.map != null && r.format != null) {
                    asked = true;
                    long pos = r.map.getSeekPoints(us).first.position;
                    r.pieces.clear();
                    r.times.clear();
                    r.now.reset();
                    x.seek(pos, us);
                    raf.seek(pos);
                    in = new DefaultExtractorInput(d, pos, raf.length());
                }
                int got = x.read(in, to);
                if (got == Extractor.RESULT_END_OF_INPUT) break;
                if (got == Extractor.RESULT_SEEK) {
                    raf.seek(to.position);
                    in = new DefaultExtractorInput(d, to.position, raf.length());
                }
            }
        }
        return r;
    }

    /** How far, in ms, the sound found at {@code us} is from the sound that is there. */
    static long off(Read whole, File f, boolean mp4, long us, double pieceUs) throws Exception {
        Read r = read(f, mp4, us, 6);
        if (r.pieces.size() < 6) return Long.MAX_VALUE;
        next:
        for (int i = 0; i + 6 <= whole.pieces.size(); i++) {
            for (int k = 0; k < 6; k++) if (!Arrays.equals(whole.pieces.get(i + k), r.pieces.get(k))) continue next;
            return Math.round((r.times.get(0) - i * pieceUs) / 1000);
        }
        return Long.MAX_VALUE;
    }

    static ExactMp3.Source of(File f) { return () -> Files.newInputStream(f.toPath()); }
    static ExactMp3.Source of(byte[] b) { return () -> new ByteArrayInputStream(b); }

    static String ffprobe(File f) throws Exception {
        Process p = new ProcessBuilder("ffprobe", "-v", "error", "-show_entries", "stream=codec_name,sample_rate,channels,duration", "-of", "csv=p=0", f.getPath())
                .redirectErrorStream(true).start();
        String s = new String(p.getInputStream().readAllBytes()).trim();
        p.waitFor();
        return s;
    }

    static void ffmpeg(String... args) throws Exception {
        List<String> a = new ArrayList<>(Arrays.asList("ffmpeg", "-v", "error", "-y"));
        a.addAll(Arrays.asList(args));
        if (new ProcessBuilder(a).inheritIO().start().waitFor() != 0) throw new IllegalStateException("ffmpeg " + a);
    }

    public static void main(String[] args) throws Exception {
        File dir = Files.createTempDirectory("exactmp3").toFile();
        File src = new File(dir, "src.wav");
        // a minute of hum, two of noise, one of nothing: a talk with a song in it changes its bitrate as much
        ffmpeg("-f", "lavfi", "-i", "sine=440:d=60", "-f", "lavfi", "-i", "anoisesrc=d=120:a=0.5:s=7", "-f", "lavfi", "-i", "anullsrc=r=44100:cl=mono:d=60",
                "-filter_complex", "[0][1][2]concat=n=3:v=0:a=1,aresample=44100", "-ac", "1", src.getPath());
        String[][] kinds = {
                {"vbr", "-q:a", "4"}, {"vbr-no-head", "-q:a", "4", "-write_xing", "0", "-id3v2_version", "0"},
                {"vbr-22050-stereo", "-q:a", "5", "-ar", "22050", "-ac", "2"}, {"cbr", "-b:a", "96k"}};
        for (String[] k : kinds) {
            File mp3 = new File(dir, k[0] + ".mp3"), m4a = new File(dir, k[0] + ".m4a");
            List<String> a = new ArrayList<>(Arrays.asList("-i", src.getPath(), "-c:a", "libmp3lame"));
            a.addAll(Arrays.asList(k).subList(1, k.length));
            a.add(mp3.getPath());
            ffmpeg(a.toArray(new String[0]));
            Read whole = read(mp3, false, -1, Integer.MAX_VALUE);
            double pieceUs = k[0].contains("22050") ? 576e6 / 22050 : 1152e6 / 44100;
            long real = Math.round(whole.pieces.size() * pieceUs / 1000), worst = 0;
            for (int s = 65; s < 178; s += 7) worst = Math.max(worst, Math.abs(off(whole, mp3, false, s * 1_000_000L, pieceUs)));
            System.out.println("-- " + k[0] + ": " + real + " ms; the player believes " + whole.map.getDurationUs() / 1000 + "; a cut lands up to " + worst + " ms off");
            boolean need = ExactMp3.needed(of(mp3));
            check(need == !k[0].equals("cbr"), "brought in exactly: " + need);
            if (!need) { check(worst <= 27, "it needs no help"); continue; }
            long ms = ExactMp3.write(of(mp3), m4a);
            check(Math.abs(ms - real) <= 1, "its true length: " + ms);
            Read copy = read(m4a, true, -1, Integer.MAX_VALUE);
            boolean same = copy.pieces.size() == whole.pieces.size();
            for (int i = 0; same && i < copy.pieces.size(); i++) same = Arrays.equals(copy.pieces.get(i), whole.pieces.get(i));
            check(same, "the very same sound: " + copy.pieces.size() + " pieces, " + copy.format.sampleRate + "/" + copy.format.channelCount);
            check("audio/mpeg".equals(copy.format.sampleMimeType), "the player knows what it is: " + copy.format.sampleMimeType);
            check(Math.abs(copy.map.getDurationUs() / 1000 - real) <= 1, "the player's length: " + copy.map.getDurationUs() / 1000);
            long left = 0;
            for (int s = 65; s < 178; s += 7) left = Math.max(left, Math.abs(off(copy, m4a, true, s * 1_000_000L, pieceUs)));
            check(left <= 1, "a cut lands where it was made: " + left + " ms off");
            String probe = ffprobe(m4a);
            check(probe.startsWith("mp3,"), "ffmpeg reads it: " + probe);
        }
        // awkward files
        byte[] a = Files.readAllBytes(new File(dir, "cbr.mp3").toPath());
        ByteArrayOutputStream two = new ByteArrayOutputStream();
        two.write(a);
        two.write(a);
        check(ExactMp3.needed(of(two.toByteArray())), "two songs in one file: the head knows only the first");
        long both = ExactMp3.write(of(two.toByteArray()), new File(dir, "two.m4a"));
        check(Math.abs(both - 480_000) < 300, "both are there: " + both);
        byte[] v = Files.readAllBytes(new File(dir, "vbr.mp3").toPath());
        ByteArrayOutputStream hurt = new ByteArrayOutputStream();
        hurt.write(v, 0, v.length / 2);
        hurt.write(new byte[5000]);
        hurt.write(v, v.length / 2, v.length / 2 - 100);
        long h = ExactMp3.write(of(hurt.toByteArray()), new File(dir, "hurt.m4a"));
        check(Math.abs(h - 240_000) < 400, "a damaged spot costs a moment, not the rest: " + h);
        for (String other : new String[]{"wav", "aac", "ogg", "flac", "m4a"}) {
            File f = new File(dir, "other." + other);
            ffmpeg("-t", "20", "-i", src.getPath(), f.getPath());
            check(!ExactMp3.needed(of(f)), other + " is left as it is");
        }
        check(!ExactMp3.needed(of(new byte[0])) && !ExactMp3.needed(of(new byte[]{(byte) 0xff, (byte) 0xfb})), "nothing at all");
        File no = new File(dir, "no.m4a");
        check(ExactMp3.write(of(new byte[4000]), no) == 0 && !no.exists(), "no sound: no file");
        File other = new File(dir, "a48.mp3");
        ffmpeg("-t", "20", "-i", src.getPath(), "-ar", "48000", "-c:a", "libmp3lame", "-q:a", "4", other.getPath());
        ByteArrayOutputStream mix = new ByteArrayOutputStream();
        mix.write(v, 0, 20_000);
        mix.write(Files.readAllBytes(other.toPath()));
        check(ExactMp3.write(of(mix.toByteArray()), no) == 0 && !no.exists(), "two rates in one file: left as it is");
        ByteArrayOutputStream talk = new ByteArrayOutputStream();
        for (int i = 0; i < 45; i++) talk.write(v);
        long t0 = System.nanoTime();
        long three = ExactMp3.write(of(talk.toByteArray()), new File(dir, "three.m4a"));
        System.out.println("three hours in " + (System.nanoTime() - t0) / 1_000_000 + " ms on this computer");
        check(Math.abs(three - 45 * 240_000L) < 4000, "three hours: " + three);
        File[] all = dir.listFiles();
        if (all != null) for (File f : all) f.delete();
        dir.delete();
        System.out.println("ExactMp3Test: " + passes + " passed, " + fails + " failed");
        if (fails > 0) System.exit(1);
    }
}
