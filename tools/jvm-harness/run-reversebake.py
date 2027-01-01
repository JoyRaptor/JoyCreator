"""STU-F7 (11-28, Note 9): a ping-pong clip from a content:// source (Downloads, the Joy Creator folder) was never
baked reversed ("Cannot bake reverse - input file missing/unreadable"), so every leg played forward, in the preview and
the export. Runs the production ReversedSegmentCache on the host against stand-ins for Android and FFmpegKit: a
content:// source with no file must still bake, reading it through a SAF parameter, a fresh one for each attempt
(FFmpegKit closes a SAF descriptor when its session ends).

STU-8ad (12-16): the copy is made in pieces (ReversePieces), so memory stays small: no ffmpeg run reverses more than
a piece's frames. With ffmpeg on the machine, real films (60 fps, 30 fps starting late, uneven frame times) are baked
by the production class through real ffmpeg (the fallback encoder made lossless for the comparison) and compared frame
for frame with an exact reverse: the frames inside the trim, chosen by their own times.
Usage: python -B tools/jvm-harness/run-reversebake.py [--old]   (--old: the one-pass bake from joy-creator 12-16,
which must fail the piece checks)"""
from pathlib import Path
import shutil
import subprocess
import sys
import tempfile

ROOT = Path(__file__).resolve().parents[2]
SRC = ROOT / "app/src/main/java/com/fadcam/ui/faditor/export/ReversedSegmentCache.java"
HOLES = ROOT / "app/src/main/java/com/fadcam/ui/faditor/export/SoundHoles.java"
PIECES = ROOT / "app/src/main/java/com/fadcam/ui/faditor/export/ReversePieces.java"
OLD_REV = "cefc728d4"   # joy-creator before STU-8ad: one pass over the whole trim

STUBS = {
    "androidx.annotation.NonNull": "public @interface NonNull {}",
    "androidx.annotation.Nullable": "public @interface Nullable {}",
    "android.content.Context": """public class Context {
        public static java.io.File cache;
        public Context getApplicationContext(){return this;}
        public java.io.File getCacheDir(){return cache;}
    }""",
    "android.net.Uri": """public class Uri {
        private final String s; public Uri(String s){this.s=s;}
        public String getScheme(){int i=s.indexOf(':');return i<0?null:s.substring(0,i);}
        public String getLastPathSegment(){return s.substring(s.lastIndexOf('/')+1);}
        public String getPath(){return s.startsWith("file://")?s.substring(7):null;}
        public String toString(){return s;}
        public static Uri fromFile(java.io.File f){return new Uri("file://" + f.getPath());}
    }""",
    "androidx.annotation.WorkerThread": "public @interface WorkerThread {}",
    # the film's index is read by Android; here ffprobe says when each piece of sound comes
    "com.fadcam.ui.faditor.export.AacIndex": """public class AacIndex {
        public static SoundHoles give; public static int asked = 0;
        public static SoundHoles holes(android.content.Context c, android.net.Uri u) {
            asked++;
            if (!com.arthenica.ffmpegkit.FFmpegKit.real) return give;
            String[] r = com.arthenica.ffmpegkit.FFmpegKit.host("ffprobe", new String[]{"-v", "error", "-select_streams", "a:0", "-show_entries", "packet=pts_time", "-of", "csv=p=0", u.getPath()});
            long[] pts = java.util.Arrays.stream(r[1].split("\\\\s+")).filter(x -> !x.isEmpty()).mapToLong(x -> Math.round(Double.parseDouble(x.replace(",", "")) * 1e6)).toArray();
            SoundHoles h = SoundHoles.in(pts, 48000);
            return h.none() ? null : h;
        }
    }""",
    "com.fadcam.FLog": "public class FLog {" + "".join(
        "public static void %s(String a,String b){ if (com.arthenica.ffmpegkit.FFmpegKit.real && \"we\".indexOf(\"%s\") >= 0) System.err.println(b); } public static void %s(String a,String b,Throwable t){ %s(a,b); }" % (a, a, a, a)
        for a in "wied") + "}",
    "android.media.MediaMetadataRetriever": """public class MediaMetadataRetriever {
        public static final int METADATA_KEY_VIDEO_WIDTH = 18, METADATA_KEY_VIDEO_HEIGHT = 19, METADATA_KEY_VIDEO_ROTATION = 24;
        /** Width, height, rotation by a piece of the file's path; none: the size cannot be read. */
        public static java.util.Map<String, int[]> sizes = new java.util.LinkedHashMap<>();
        /** Sizes read one after another (each opening takes the next; the last one stays). */
        public static java.util.Map<String, java.util.ArrayDeque<int[]>> reads = new java.util.LinkedHashMap<>();
        private String path = "";
        private int[] now;
        public void setDataSource(String p){ open(p); }
        public void setDataSource(android.content.Context c, android.net.Uri u){ open(u.toString()); }
        private void open(String p){
            path = p; now = null;
            for (java.util.Map.Entry<String, java.util.ArrayDeque<int[]>> e : reads.entrySet())
                if (p.contains(e.getKey())) now = e.getValue().size() > 1 ? e.getValue().poll() : e.getValue().peek();
        }
        public String extractMetadata(int key){
            if (now != null) return String.valueOf(key == METADATA_KEY_VIDEO_WIDTH ? now[0] : key == METADATA_KEY_VIDEO_HEIGHT ? now[1] : now[2]);
            for (java.util.Map.Entry<String, int[]> e : sizes.entrySet()) {
                if (!path.contains(e.getKey())) continue;
                int[] s = e.getValue();
                return String.valueOf(key == METADATA_KEY_VIDEO_WIDTH ? s[0] : key == METADATA_KEY_VIDEO_HEIGHT ? s[1] : s[2]);
            }
            return null;
        }
        public void release(){}
    }""",
    "com.fadcam.utils.SafPaths": """public class SafPaths {
        public static java.io.File fileOf(android.net.Uri u){ return u != null && "file".equals(u.getScheme()) ? new java.io.File(u.getPath()) : null; }
    }""",
    "com.arthenica.ffmpegkit.ReturnCode": "public class ReturnCode { public static boolean isSuccess(Object o){return Integer.valueOf(0).equals(o);} }",
    "com.arthenica.ffmpegkit.FFmpegSession": """public class FFmpegSession {
        public final Integer code; public final String out; public FFmpegSession(int c){this(c, "");}
        public FFmpegSession(int c, String o){code=c; out=o;}
        public Integer getReturnCode(){return code;} public String getOutput(){return out;}
    }""",
    "com.arthenica.ffmpegkit.FFprobeSession": """public class FFprobeSession {
        public final Integer code; public final String out; public FFprobeSession(int c, String o){code=c; out=o;}
        public Integer getReturnCode(){return code;} public String getOutput(){return out;}
    }""",
    "com.arthenica.ffmpegkit.FFprobeKit": """public class FFprobeKit {
        /** The probe's answer in fake mode: frame times of a 640x360 30 fps clip, 20 s. */
        public static String fake = fakeClip(640, 360, 30, 20);
        public static String fakeClip(int w, int h, int fps, int sec){
            StringBuilder b = new StringBuilder();
            for (int i = 0; i < fps * sec; i++) b.append("pts_time=").append(String.format(java.util.Locale.US, "%.6f", i / (double) fps)).append('\\n');
            return b.append("width=").append(w).append("\\nheight=").append(h).append("\\nstart_time=0.000000\\n").toString();
        }
        public static FFprobeSession executeWithArguments(String[] args){
            if (FFmpegKit.real) { String[] r = FFmpegKit.host("ffprobe", args); return new FFprobeSession(Integer.parseInt(r[0]), r[1]); }
            return new FFprobeSession(0, fake);
        }
    }""",
    "com.arthenica.ffmpegkit.FFmpegKitConfig": """public class FFmpegKitConfig {
        public static int next = 0;
        public static String getSafParameterForRead(android.content.Context c, android.net.Uri u){ return "saf:" + (++next) + ".mp4"; }
    }""",
    "com.arthenica.ffmpegkit.FFmpegSessionCompleteCallback": "public interface FFmpegSessionCompleteCallback { void apply(FFmpegSession s); }",
    "com.arthenica.ffmpegkit.LogCallback": "public interface LogCallback { void apply(Log l); }",
    "com.arthenica.ffmpegkit.StatisticsCallback": "public interface StatisticsCallback { void apply(Statistics s); }",
    "com.arthenica.ffmpegkit.Log": "public class Log { public String getMessage(){return \"\";} }",
    "com.arthenica.ffmpegkit.Statistics": "public class Statistics {}",
    "com.arthenica.ffmpegkit.FFmpegKit": """public class FFmpegKit {
        /** execute(String) runs: the padding crops. */
        public static java.util.List<String> commands = new java.util.ArrayList<>();
        /** executeWithArguments runs: the pieces, the join, the sound. */
        public static java.util.List<String[]> runs = new java.util.ArrayList<>();
        public static int failFirst = 0, failRuns = 0;
        /** Real mode: run the host's ffmpeg; the fallback encoder lossless so frames can be compared exactly. */
        public static boolean real = false;
        public static String[] host(String tool, String[] args){
            java.util.List<String> cmd = new java.util.ArrayList<>(); cmd.add(tool); if (tool.equals("ffmpeg")) cmd.add("-nostdin");
            for (int i = 0; i < args.length; i++) {
                if (real && "-crf".equals(args[i]) && i + 1 < args.length) { cmd.add("-qp"); cmd.add("0"); i++; continue; }
                if (real && ("-maxrate".equals(args[i]) || "-bufsize".equals(args[i]) || "-level".equals(args[i]) || "-profile:v".equals(args[i]))) { i++; continue; }
                cmd.add(args[i]);
            }
            try {
                Process p = new ProcessBuilder(cmd).redirectErrorStream(true).start();   // one stream: no pipe can fill unread
                byte[] out = p.getInputStream().readAllBytes();
                int c = p.waitFor();
                return new String[] {String.valueOf(c), new String(out)};
            } catch (Exception e) { return new String[] {"1", e.toString()}; }
        }
        public static FFmpegSession executeWithArguments(String[] args) {
            runs.add(args);
            if (real) { String[] r = host("ffmpeg", args); return new FFmpegSession(Integer.parseInt(r[0]), r[1]); }
            if (runs.size() <= failRuns) return new FFmpegSession(1);
            try { java.nio.file.Files.write(java.nio.file.Path.of(args[args.length - 1]), new byte[4096]); } catch (Exception e) { throw new RuntimeException(e); }
            return new FFmpegSession(0);
        }
        public static FFmpegSession execute(String cmd) {
            commands.add(cmd);
            if (commands.size() <= failFirst) return new FFmpegSession(1);
            String out = cmd.substring(cmd.lastIndexOf(" \\"") + 2, cmd.length() - 1);
            try { java.nio.file.Files.write(java.nio.file.Path.of(out), new byte[4096]); } catch (Exception e) { throw new RuntimeException(e); }
            return new FFmpegSession(0);
        }
        public static FFmpegSession executeAsync(String cmd, FFmpegSessionCompleteCallback done, LogCallback log, StatisticsCallback stats) {
            FFmpegSession s = execute(cmd); done.apply(s); return s;
        }
    }""",
}

TEST = r'''
import android.content.Context;
import android.net.Uri;
import com.arthenica.ffmpegkit.FFmpegKit;
import com.fadcam.ui.faditor.export.ReversedSegmentCache;
import java.io.File;

public class ReverseBakeTest {
    static int failed = 0, ran = 0;
    static void check(boolean ok, String what) { ran++; System.out.println((ok ? "PASS " : "FAIL ") + what); if (!ok) failed++; }
    public static void main(String[] a) throws Exception {
        Context.cache = new File(a[0]);
        ReversedSegmentCache cache = new ReversedSegmentCache(new Context());
        Uri download = new Uri("content://com.android.providers.downloads.documents/document/msf%3A133588");

        if (a.length > 1 && a[1].equals("real")) { real(cache, a); return; }
        File baked = cache.bakeSync(download, null, 0L, 18_000L);
        check(baked != null && baked.isFile(), "a content:// clip with no file is baked reversed");
        java.util.List<String> inputs = new java.util.ArrayList<>();
        for (String[] r : FFmpegKit.runs) for (int i = 0; i + 1 < r.length; i++) if (r[i].equals("-i") && r[i + 1].startsWith("saf:")) inputs.add(r[i + 1]);
        check(!inputs.isEmpty(), "it is read through a SAF parameter");
        check(new java.util.HashSet<>(inputs).size() == inputs.size(), "every ffmpeg run reads through its own SAF parameter (" + inputs.size() + " runs)");
        check(cache.isCached(download, 0L, 18_000L), "and the preview and export find it");

        // STU-8ad: no ffmpeg run reverses more than a piece; the pieces cover the trim, joined last-first.
        int most = 0, reversing = 0;
        for (String[] r : FFmpegKit.runs) for (int i = 0; i + 1 < r.length; i++) if (r[i].equals("-vf") && r[i + 1].contains("reverse")) {
            reversing++;
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("between\\(t,(-?[0-9.]+),(-?[0-9.]+)\\)").matcher(r[i + 1]);
            if (m.find()) most = Math.max(most, (int) Math.round((Double.parseDouble(m.group(2)) - Double.parseDouble(m.group(1))) * 30) + 1);
            else most = Integer.MAX_VALUE;
        }
        check(reversing >= 2 && most <= 388, "a 640x360 30 fps trim of 18 s is reversed in pieces of at most 388 frames ("
                + reversing + " runs, largest " + most + ")");

        // The first encoder refuses: the next attempt reads through fresh SAF parameters, not the closed one.
        FFmpegKit.runs.clear(); FFmpegKit.failRuns = 1;
        Uri other = new Uri("content://com.android.externalstorage.documents/document/primary%3AJoy%20Creator%2Fclip.mp4");
        File second = cache.bakeSync(other, null, 1_000L, 9_000L);
        check(second != null, "a second encoder bakes it when the first refuses");
        check(String.join(" ", FFmpegKit.runs.get(0)).contains("hevc_mediacodec -pix_fmt nv12")
                && String.join(" ", FFmpegKit.runs.get(1)).contains("hevc_mediacodec -pix_fmt yuv420p"), "the next encoder takes over");
        inputs.clear();
        for (String[] r : FFmpegKit.runs) for (int i = 0; i + 1 < r.length; i++) if (r[i].equals("-i") && r[i + 1].startsWith("saf:")) inputs.add(r[i + 1]);
        check(new java.util.HashSet<>(inputs).size() == inputs.size(), "each attempt reads through its own SAF parameters " + inputs);

        // A file:// clip that exists is still read as a file.
        FFmpegKit.runs.clear(); FFmpegKit.failRuns = 0;
        File src = new File(a[0], "clip.mp4"); java.nio.file.Files.write(src.toPath(), new byte[10]);
        cache.bakeSync(new Uri("file://" + src.getPath()), src, 0L, 5_000L);
        check(java.util.Arrays.asList(FFmpegKit.runs.get(0)).contains(src.getAbsolutePath()), "a clip on disk is read from its file");

        // STU-8ae: the key carries the source file's size and date. The same file finds its copy; another file at the
        // same path (a project made again under its old name, a film of the same name) gets its own.
        File same = new File(a[0], "same.mp4"); java.nio.file.Files.write(same.toPath(), new byte[100]);
        Uri sameUri = new Uri("file://" + same.getPath());
        File first = cache.fileFor(sameUri, 0L, 5_000L);
        check(first.equals(cache.fileFor(sameUri, 0L, 5_000L)), "the same file finds the same copy");
        java.nio.file.Files.write(same.toPath(), new byte[200]);
        same.setLastModified(same.lastModified() + 5_000L);
        check(!first.equals(cache.fileFor(sameUri, 0L, 5_000L)), "another file at the same path gets its own copy");
        check(cache.fileFor(download, 0L, 18_000L).isFile(), "a SAF clip with no file keeps its copy (path and trim alone)");

        // A 28 s 1080p60 trim (queue 1081: about 5 GB in one pass) is reversed 43 frames at a time.
        FFmpegKit.runs.clear();
        com.arthenica.ffmpegkit.FFprobeKit.fake = com.arthenica.ffmpegkit.FFprobeKit.fakeClip(1920, 1080, 60, 30);
        File big = new File(a[0], "big.mp4"); java.nio.file.Files.write(big.toPath(), new byte[10]);
        cache.bakeSync(new Uri("file://" + big.getPath()), big, 1_000L, 29_000L);
        most = 0; reversing = 0;
        for (String[] r : FFmpegKit.runs) for (int i = 0; i + 1 < r.length; i++) if (r[i].equals("-vf") && r[i + 1].contains("reverse")) {
            reversing++;
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("between\\(t,(-?[0-9.]+),(-?[0-9.]+)\\)").matcher(r[i + 1]);
            most = Math.max(most, m.find() ? (int) Math.round((Double.parseDouble(m.group(2)) - Double.parseDouble(m.group(1))) * 60) + 1 : Integer.MAX_VALUE);
        }
        check(most <= 43 && reversing >= 39, "a 28 s 1080p60 trim is reversed at most 43 frames at a time (" + reversing + " pieces, largest " + most + ")");
        com.arthenica.ffmpegkit.FFprobeKit.fake = com.arthenica.ffmpegkit.FFprobeKit.fakeClip(640, 360, 30, 20);
        // STU-5o: the Note 9's HEVC encoder padded 640x360 to 640x376. The copy is cropped back to its clip's size
        // with a stream copy, so the preview and export show the clip's own picture.
        FFmpegKit.commands.clear();
        File tall = new File(a[0], "tall.mp4"); java.nio.file.Files.write(tall.toPath(), new byte[10]);
        android.media.MediaMetadataRetriever.sizes.put("tall.mp4", new int[] {640, 360, 0});
        android.media.MediaMetadataRetriever.sizes.put("rev-", new int[] {640, 376, 0});
        File padded = cache.bakeSync(new Uri("file://" + tall.getPath()), tall, 0L, 1_900L);
        check(padded != null && padded.isFile(), "a padded copy is still baked");
        check(FFmpegKit.commands.size() == 1 && FFmpegKit.commands.get(0).contains("hevc_metadata=crop_right=0:crop_bottom=16")
                && FFmpegKit.commands.get(0).contains("-c copy"), "its padding is cropped off with a stream copy: " + FFmpegKit.commands);
        // A rotated clip: ffmpeg turns the picture upright, so the copy is compared turned.
        FFmpegKit.commands.clear();
        File upright = new File(a[0], "upright.mp4"); java.nio.file.Files.write(upright.toPath(), new byte[10]);
        android.media.MediaMetadataRetriever.sizes.clear();
        android.media.MediaMetadataRetriever.sizes.put("upright.mp4", new int[] {640, 360, 90});
        android.media.MediaMetadataRetriever.sizes.put("rev-", new int[] {368, 640, 0});
        cache.bakeSync(new Uri("file://" + upright.getPath()), upright, 0L, 1_900L);
        check(FFmpegKit.commands.size() == 1 && FFmpegKit.commands.get(0).contains("crop_right=8:crop_bottom=0"),
                "a turned clip is compared turned: " + FFmpegKit.commands);
        // The encoder already crops part of its padding (the Note 9: shown 376, coded taller still): the first crop
        // leaves 368, so the crop, counted from the coded picture, grows by what is left.
        FFmpegKit.commands.clear();
        File coded = new File(a[0], "coded.mp4"); java.nio.file.Files.write(coded.toPath(), new byte[10]);
        android.media.MediaMetadataRetriever.sizes.clear();
        android.media.MediaMetadataRetriever.sizes.put("coded.mp4", new int[] {640, 360, 0});
        android.media.MediaMetadataRetriever.reads.put("rev-", new java.util.ArrayDeque<>(java.util.List.of(
                new int[] {640, 376, 0}, new int[] {640, 368, 0}, new int[] {640, 360, 0})));
        cache.bakeSync(new Uri("file://" + coded.getPath()), coded, 0L, 1_900L);
        check(FFmpegKit.commands.size() == 3 && FFmpegKit.commands.get(0).contains("crop_bottom=16")
                && FFmpegKit.commands.get(1).contains("crop_right=0:crop_bottom=24"),
                "a crop that leaves padding is grown from the coded picture: " + FFmpegKit.commands);
        // A stream copy writes the file's header from the size its input showed (one rewrite behind; the export
        // sizes the picture by it), so a last plain copy brings the header to the cropped size.
        check(FFmpegKit.commands.size() == 3 && FFmpegKit.commands.get(2).contains("-c copy")
                && !FFmpegKit.commands.get(2).contains("-bsf"), "then a plain copy brings the header along: " + FFmpegKit.commands);
        android.media.MediaMetadataRetriever.reads.clear();
        // The copy already the clip's size: nothing more runs.
        FFmpegKit.commands.clear();
        File exact = new File(a[0], "exact.mp4"); java.nio.file.Files.write(exact.toPath(), new byte[10]);
        android.media.MediaMetadataRetriever.sizes.clear();
        android.media.MediaMetadataRetriever.sizes.put("exact.mp4", new int[] {640, 360, 0});
        android.media.MediaMetadataRetriever.sizes.put("rev-", new int[] {640, 360, 0});
        cache.bakeSync(new Uri("file://" + exact.getPath()), exact, 0L, 1_900L);
        check(FFmpegKit.commands.isEmpty(), "a copy the clip's size is left as it is: " + FFmpegKit.commands);
        before(cache, new File(a[0], "before.mp4"));
        System.out.println("ReverseBake: " + (ran - failed) + " passed, " + failed + " failed");
        System.exit(failed == 0 ? 0 : 1);
    }

    /** STU-holesread: a copy made before the holes were kept. Good and used on, or made anew; never touched while it is open. */
    static void before(ReversedSegmentCache cache, File film) throws Exception {
        java.nio.file.Files.write(film.toPath(), new byte[10]);
        Uri u = new Uri("file://" + film.getPath());
        java.lang.reflect.Method named = ReversedSegmentCache.class.getDeclaredMethod("fileFor", Uri.class, long.class, long.class, String.class);
        named.setAccessible(true);
        java.lang.reflect.Field kept = ReversedSegmentCache.class.getDeclaredField("KEPT");
        kept.setAccessible(true);
        long[] pts = new long[900];
        for (int i = 0; i < pts.length; i++) pts[i] = (i + (i >= 200 ? 20 : 0)) * 1024 * 1_000_000L / 48000;      // 427 ms missing at 4.3 s
        com.fadcam.ui.faditor.export.SoundHoles holes = com.fadcam.ui.faditor.export.SoundHoles.in(pts, 48000);
        byte[] was = new byte[5000];
        for (int end = 9000; end <= 9002; end++) java.nio.file.Files.write(((File) named.invoke(cache, u, 0L, (long) end, "v4")).toPath(), was);

        // no holes, or an index that cannot be read (AacIndex says null for both)
        File old = (File) named.invoke(cache, u, 0L, 9000L, "v4");
        check(!cache.isCached(u, 0L, 9000L), "a copy from before is looked at first");
        FFmpegKit.runs.clear();
        com.fadcam.ui.faditor.export.AacIndex.give = null;
        File used = cache.bakeSync(u, film, 0L, 9000L);
        check(old.equals(used) && FFmpegKit.runs.isEmpty() && cache.isCached(u, 0L, 9000L) && old.equals(cache.fileFor(u, 0L, 9000L)), "no holes, or nothing known of them: it is used on, nothing is made");
        ((java.util.Set<?>) kept.get(null)).clear();
        int asked = com.fadcam.ui.faditor.export.AacIndex.asked;
        check(cache.isCached(u, 0L, 9000L) && old.equals(cache.bakeSync(u, film, 0L, 9000L)) && com.fadcam.ui.faditor.export.AacIndex.asked == asked, "the other process, and the app opened again, know it without looking");

        // the small file cannot be written: used all the same, and looked at another time
        File old1 = (File) named.invoke(cache, u, 0L, 9001L, "v4"), full = new File(old1.getPath() + ".whole");
        full.mkdir();
        check(old1.equals(cache.bakeSync(u, film, 0L, 9001L)) && old1.equals(cache.fileFor(u, 0L, 9001L)), "that cannot be noted: used on in this sitting");
        ((java.util.Set<?>) kept.get(null)).clear();
        check(!cache.isCached(u, 0L, 9001L) && old1.equals(cache.bakeSync(u, film, 0L, 9001L)) && FFmpegKit.runs.isEmpty(), "and looked at again the next time");

        // holes, while somebody reads it
        com.fadcam.ui.faditor.export.AacIndex.give = holes;
        File old2 = (File) named.invoke(cache, u, 0L, 9002L, "v4");
        try (java.io.FileInputStream open = new java.io.FileInputStream(old2)) {
            open.read(new byte[1000]);
            FFmpegKit.runs.clear(); FFmpegKit.failRuns = 1000;
            check(old2.equals(cache.bakeSync(u, film, 0L, 9002L)) && old2.equals(cache.fileFor(u, 0L, 9002L)), "holes, and no new one can be made: the old one goes on in this sitting");
            ((java.util.Set<?>) kept.get(null)).clear();
            check(!cache.isCached(u, 0L, 9002L), "and the next one tries again");
            FFmpegKit.runs.clear(); FFmpegKit.failRuns = 0;
            File made = cache.bakeSync(u, film, 0L, 9002L);
            check(made != null && made.getName().startsWith("rev-v5-") && made.equals(cache.fileFor(u, 0L, 9002L)) && cache.isCached(u, 0L, 9002L), "holes: a new one under its own name");
            check(open.readAllBytes().length == 4000 && old2.length() == 5000, "the old one lies there whole for whoever has it open");
        }
        String[] last = FFmpegKit.runs.get(FFmpegKit.runs.size() - 1);
        check(String.join(" ", last).contains("apad=pad_len=20480"), "20 pieces of silence go in");
        cache.bakeSync(u, film, 5000L, 9000L);
        last = FFmpegKit.runs.get(FFmpegKit.runs.size() - 1);
        check(String.join(" ", last).contains("-ss 5.000 -to 9.000") && String.join(" ", last).contains("-af areverse,asetpts=PTS-STARTPTS -c:v"), "a piece of it without a hole is read as ever");
        com.fadcam.ui.faditor.export.AacIndex.give = null;
    }

    /** Real ffmpeg: bake each "film|inMs|outMs" and print where the copy went. */
    static void real(ReversedSegmentCache cache, String[] a) {
        FFmpegKit.real = true;
        for (int i = 2; i < a.length; i++) {
            String[] f = a[i].split("\\|");
            File film = new File(f[0]);
            File out = cache.bakeSync(new Uri("file://" + film.getPath()), film, Long.parseLong(f[1]), Long.parseLong(f[2]));
            System.out.println("BAKED " + a[i] + " -> " + out);
        }
    }
}
'''


def main() -> int:
    work = Path(tempfile.mkdtemp(prefix="reversebake-"))
    try:
        src = work / "src"
        for name, body in STUBS.items():
            pkg, cls = name.rsplit(".", 1)
            d = src / pkg.replace(".", "/")
            d.mkdir(parents=True, exist_ok=True)
            (d / f"{cls}.java").write_text(f"package {pkg};\n{body}\n", encoding="utf-8")
        prod = src / "com/fadcam/ui/faditor/export"
        prod.mkdir(parents=True, exist_ok=True)
        if "--old" in sys.argv:
            old = subprocess.run(["git", "-C", str(ROOT), "show", f"{OLD_REV}:{SRC.relative_to(ROOT).as_posix()}"],
                                 capture_output=True, text=True, encoding="utf-8").stdout
            (prod / SRC.name).write_text(old, encoding="utf-8")
        else:
            shutil.copy(SRC, prod / SRC.name)
        shutil.copy(PIECES, prod / PIECES.name)
        shutil.copy(HOLES, prod / HOLES.name)
        (work / "ReverseBakeTest.java").write_text(TEST, encoding="utf-8")
        out = work / "out"
        out.mkdir()
        files = [str(p) for p in src.rglob("*.java")] + [str(work / "ReverseBakeTest.java")]
        r = subprocess.run(["javac", "-nowarn", "-encoding", "UTF-8", "-d", str(out)] + files, capture_output=True, text=True)
        if r.returncode != 0:
            print(r.stdout + r.stderr)
            return 1
        cache = work / "cache"
        cache.mkdir()
        r = subprocess.run(["java", "-cp", str(out), "ReverseBakeTest", str(cache)], capture_output=True, text=True)
        print(r.stdout + r.stderr)
        fake_rc = r.returncode
        if "--old" in sys.argv:
            return fake_rc
        if not shutil.which("ffmpeg") or not shutil.which("ffprobe"):
            print("NOT RUN: real films, frame for frame: no ffmpeg on this machine")
            return fake_rc
        return max(fake_rc, holed_films(work, out, cache), 0 if "--holes" in sys.argv else real_films(work, out, cache))
    finally:
        shutil.rmtree(work, ignore_errors=True)


def ff(*args):
    r = subprocess.run(["ffmpeg", "-nostdin", "-v", "error", "-y", *args], capture_output=True, text=True)
    if r.returncode:
        raise RuntimeError(r.stderr[-600:])


def frames(path):
    r = subprocess.run(["ffmpeg", "-nostdin", "-v", "error", "-i", str(path), "-map", "0:v", "-fps_mode", "passthrough",
                        "-f", "framemd5", "-"], capture_output=True, text=True)
    sums = [l.split(",")[5].strip() for l in r.stdout.splitlines() if l and not l.startswith("#")]
    # the frames' own times from the file (framemd5 re-times them onto its own grid, 1/60 s here)
    t = subprocess.run(["ffprobe", "-v", "error", "-select_streams", "v:0", "-show_entries", "packet=pts_time",
                        "-of", "csv=p=0", str(path)], capture_output=True, text=True).stdout.split()
    times = sorted(float(x.strip(",")) for x in t if x.strip(",") not in ("", "N/A"))
    return list(zip(times, sums))


def holed_films(work, out, cache):
    """STU-holesread: a film whose recorder lost blocks of its sound, played backward. A click each second of the film
    has to come where the picture shows that second, and a film without holes as it always did."""
    films = work / "holed"
    films.mkdir()
    click = "0.05*sin(2*PI*300*t)+0.5*sin(2*PI*1000*t)*gte(t,0.5)*lt(mod(t,1),0.03)"
    whole = films / "whole.mp4"
    ff("-f", "lavfi", "-i", "testsrc2=size=320x180:rate=30", "-f", "lavfi", "-i", f"aevalsrc='{click}':s=48000", "-t", "40",
       "-c:v", "libx264", "-pix_fmt", "yuv420p", "-c:a", "aac", "-b:a", "160k", str(whole))
    drops = {"whole": None, "small": r"gte(mod(n\,94)\,70)*lt(mod(n\,94)\,78)", "large": r"gte(n\,586)*lt(n\,606)"}
    for name, drop in drops.items():
        if drop:
            ff("-i", str(whole), "-c", "copy", "-bsf:a", f"noise=drop='{drop}'", str(films / f"{name}.mp4"))
    cases = [(f, i, o) for f in drops for (i, o) in ((0, 20000), (10300, 39700))]
    args = [f"{films / f}.mp4|{i}|{o}" for f, i, o in cases]
    r = subprocess.run(["java", "-cp", str(out), "ReverseBakeTest", str(cache), "real", *args], capture_output=True, text=True)
    baked = dict(l[6:].split(" -> ") for l in r.stdout.splitlines() if l.startswith("BAKED "))
    failed = 0
    for (f, i, o), key in zip(cases, args):
        got = baked.get(key, "null")
        if got == "null":
            print(f"FAIL {f} [{i},{o}] ms: no copy made\n{r.stdout[-800:]}{r.stderr[-800:]}")
            failed += 1
            continue
        raw = subprocess.run(["ffmpeg", "-nostdin", "-v", "error", "-i", got, "-vn", "-af", "highpass=f=700,aresample=48000", "-ac", "1", "-f", "s16le", "-"],
                             capture_output=True).stdout
        pcm = memoryview(raw).cast("h")
        at, last = [], -48000
        for n in range(0, len(pcm)):
            if abs(pcm[n]) > 4000:
                if n - last > 4800:
                    at.append(n / 48.0)
                last = n
        want = [o - s * 1000 - 30 for s in range(1, 40) if i <= s * 1000 and s * 1000 + 30 <= o]
        off = [min((a - w for a in at), key=abs) for w in want]
        worst = max(off, key=abs)
        ok = len(at) >= len(want) and abs(worst) <= 30 and abs(len(pcm) / 48 - (o - i)) < 60
        print(f"{'PASS' if ok else 'FAIL'} backward, {f} holes [{i},{o}] ms: {len(at)} clicks of {len(want)}, off by {off[0]:.1f} at its start and "
              f"{off[-1]:.1f} at its end, at most {worst:.1f} ms; {len(pcm) // 48} ms of sound for {o - i}")
        failed += 0 if ok else 1
    return 1 if failed else 0


def real_films(work, out, cache):
    films = work / "films"
    films.mkdir()
    ff("-f", "lavfi", "-i", "testsrc2=size=1920x1080:rate=60", "-f", "lavfi", "-i", "sine=frequency=440:sample_rate=48000",
       "-t", "8", "-c:v", "libx264", "-bf", "3", "-pix_fmt", "yuv420p", "-c:a", "aac", "-shortest", str(films / "steady60.mp4"))
    ff("-f", "lavfi", "-i", "testsrc2=size=1920x1080:rate=30", "-f", "lavfi", "-i", "sine=frequency=300:sample_rate=44100",
       "-t", "8", "-c:v", "libx264", "-bf", "2", "-pix_fmt", "yuv420p", "-c:a", "aac", "-shortest",
       "-output_ts_offset", "1.5", str(films / "late30.mp4"))
    ff("-f", "lavfi", "-i", "testsrc2=size=1280x720:rate=60", "-t", "8", "-vf", "setpts='PTS+0.004*sin(N)/TB'",
       "-fps_mode", "vfr", "-c:v", "libx264", "-bf", "3", "-pix_fmt", "yuv420p", str(films / "uneven.mp4"))
    cases = [(f, i, o) for f in (sys.argv[sys.argv.index("--only") + 1].split(",") if "--only" in sys.argv else ("steady60", "late30", "uneven")) for (i, o) in ((1000, 7000), (370, 5110), (2500, 3100))]
    args = [f"{films / f}.mp4|{i}|{o}" for f, i, o in cases]
    r = subprocess.run(["java", "-cp", str(out), "ReverseBakeTest", str(cache), "real", *args], capture_output=True, text=True)
    baked = dict(l[6:].split(" -> ") for l in r.stdout.splitlines() if l.startswith("BAKED "))
    failed = 0
    for (f, i, o), key in zip(cases, args):
        got = baked.get(key, "null")
        if got == "null":
            print(f"FAIL {f} [{i},{o}] ms: no copy made\n{r.stdout[-800:]}{r.stderr[-800:]}")
            failed += 1
            continue
        src = films / f"{f}.mp4"
        start = float(subprocess.run(["ffprobe", "-v", "error", "-show_entries", "format=start_time", "-of", "csv=p=0",
                                      str(src)], capture_output=True, text=True).stdout.strip() or 0)
        a, b = start + i / 1000 - 1e-6, start + o / 1000 - 1e-6
        ref = work / "ref.mp4"
        ff("-copyts", "-i", str(src), "-an", "-vf", f"select='gte(t,{a})*lt(t,{b})',reverse,setpts=PTS-STARTPTS",
           "-c:v", "libx264", "-qp", "0", "-bf", "0", "-pix_fmt", "yuv420p", "-fps_mode", "passthrough", str(ref))
        want, have = frames(ref), frames(got)
        times = sorted(float(x) for x in subprocess.run(["ffprobe", "-v", "error", "-select_streams", "v:0", "-show_entries",
                       "packet=pts_time", "-of", "csv=p=0", str(src)], capture_output=True, text=True).stdout.split() if x != "N/A")
        inside = sum(1 for t in times if a <= t < b)
        same = sum(1 for x, y in zip(want, have) if x[1] == y[1])
        drift = max((abs(x[0] - y[0]) for x, y in zip(want, have)), default=0)
        # ffmpeg's reverse gives the backward frames the FORWARD pattern of the gaps it is handed (one pass: the whole
        # trim's; pieces: each piece's), so where a film dropped a frame, one frame may show one frame-time early or
        # late against the one-pass copy. Steady films are exact; elsewhere the bound is one frame time.
        gaps = sorted(y - x for x, y in zip(times, times[1:]))
        period = gaps[len(gaps) // 2] if gaps else 1 / 30
        steady = gaps and gaps[-1] - gaps[0] < 1e-4
        bound = 0.002 if steady else period + 0.001
        ok = len(have) == inside and same >= min(len(want), len(have)) and (len(want) == inside or len(want) == inside - 1) and drift < bound
        print(f"{'PASS' if ok else 'FAIL'} {f} [{i},{o}] ms: {len(have)} frames (the trim holds {inside}), "
              f"{same} of {min(len(want), len(have))} the very frames of an exact reverse, times within {drift * 1000:.2f} ms "
              f"({'steady film: within 2 ms' if steady else f'frames dropped in the film: within one frame time, {period * 1000:.2f} ms'})")
        if not ok:
            print("   times off at", [(k, round(x[0] * 1000, 2), round(y[0] * 1000, 2)) for k, (x, y) in enumerate(zip(want, have))
                                     if abs(x[0] - y[0]) >= 0.002][:8])
        failed += 0 if ok else 1
    print(f"ReverseBake real films: {len(cases) - failed} passed, {failed} failed")
    return 1 if failed else 0


def _unused():
    try:
        pass
    finally:
        shutil.rmtree(work, ignore_errors=True)


if __name__ == "__main__":
    sys.exit(main())
