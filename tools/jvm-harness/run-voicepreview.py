"""VoicePreviewTest (VOX-3b): a clean-up preview sounds like the same seconds of the full clean-up.

Runs the app's own BakedAudioCache and VoiceCleanBake on the PC: FFmpegKit is replaced by the desktop ffmpeg (same
arguments), MediaMetadataRetriever by ffprobe, and the noise step runs the real DeepFilterNet3 networks through the
desktop ONNX Runtime. Needs ffmpeg and ffprobe on PATH and the onnxruntime jar (fetched once, as run-deepfilternet.sh).
VOICE_PREVIEW_WARM=0 runs the previews cold (no warm-up), to show the check failing."""
import os
from pathlib import Path
import subprocess
import sys
import tempfile
import urllib.request

ROOT = Path(__file__).resolve().parents[2]
TOOLS = Path(__file__).resolve().parent
A = ROOT / "app/src/main/java/com/fadcam/ui/faditor/audio"
JARS = Path(os.environ.get("JC_HARNESS_JARS") or Path.home() / ".cache/jc-harness-jars")
ORT_URL = "https://repo1.maven.org/maven2/com/microsoft/onnxruntime/onnxruntime/1.32.0/onnxruntime-1.32.0.jar"
ORT = JARS / "onnxruntime-1.32.0.jar"
if not ORT.is_file() or ORT.stat().st_size == 0:
    JARS.mkdir(parents=True, exist_ok=True)
    urllib.request.urlretrieve(ORT_URL, ORT)
ASSETS = (ROOT / "app/src/main/assets").as_posix()

stubs = {
    "androidx.annotation.NonNull": "public @interface NonNull {}",
    "androidx.annotation.Nullable": "public @interface Nullable {}",
    "android.content.res.AssetManager": """public class AssetManager {
        public java.io.InputStream open(String name) throws java.io.IOException {
            return new java.io.FileInputStream(new java.io.File("%s", name));
        }
    }""" % ASSETS,
    "android.content.Context": """public class Context {
        static final java.io.File CACHE = new java.io.File(System.getProperty("java.io.tmpdir"), "voicepreview-cache");
        public Context getApplicationContext(){ return this; }
        public java.io.File getCacheDir(){ CACHE.mkdirs(); return CACHE; }
        public android.content.res.AssetManager getAssets(){ return new android.content.res.AssetManager(); }
    }""",
    "android.net.Uri": """public class Uri {
        private final String path;
        private Uri(String p){ path = p; }
        public static Uri fromFile(java.io.File f){ return new Uri(f.getAbsolutePath()); }
        public String getScheme(){ return "file"; }
        public String getPath(){ return path; }
        public String getAuthority(){ return null; }
        public String getLastPathSegment(){ return new java.io.File(path).getName(); }
        @Override public String toString(){ return "file://" + path; }
    }""",
    "android.media.MediaMetadataRetriever": """public class MediaMetadataRetriever {
        public static final int METADATA_KEY_DURATION = 9, METADATA_KEY_HAS_AUDIO = 16;
        private String duration;
        public void setDataSource(String path) {
            try {
                Process p = new ProcessBuilder("ffprobe", "-v", "error", "-show_entries", "format=duration",
                        "-of", "default=nw=1:nk=1", path).redirectErrorStream(true).start();
                String s = new String(p.getInputStream().readAllBytes()).trim();
                p.waitFor();
                duration = String.valueOf(Math.round(Double.parseDouble(s) * 1000));
            } catch (Exception e) { throw new RuntimeException(e); }
        }
        public String extractMetadata(int k){ return k == METADATA_KEY_DURATION ? duration : "yes"; }
        public void release(){}
    }""",
    "com.fadcam.FLog": "public class FLog {" + "".join(
        "public static void %s(String a,String b){ System.out.println(\"  log \" + a + \": \" + b); }" % a for a in "wied")
        + " public static void w(String a,String b,Throwable t){} }",
    "com.arthenica.ffmpegkit.ReturnCode": "public class ReturnCode { public static boolean isSuccess(int i){ return i == 0; } }",
    "com.arthenica.ffmpegkit.Statistics": "public class Statistics { public double getTime(){ return 0; } }",
    "com.arthenica.ffmpegkit.Log": "public class Log { final String m; Log(String m){ this.m = m; } public String getMessage(){ return m; } }",
    "com.arthenica.ffmpegkit.FFmpegSession": """import java.util.function.Consumer;
    public class FFmpegSession {
        final String[] args; final Consumer<Log> logs; int rc = -1; final StringBuilder all = new StringBuilder();
        FFmpegSession(String[] a, Consumer<Log> l){ args = a; logs = l; }
        public static FFmpegSession create(String[] a, Object done, Consumer<Log> l, Consumer<Statistics> s){ return new FFmpegSession(a, l); }
        public int getReturnCode(){ return rc; }
        public String getAllLogsAsString(){ return all.toString(); }
        public long getSessionId(){ return 1; }
    }""",
    "com.arthenica.ffmpegkit.FFmpegKitConfig": """public class FFmpegKitConfig {
        public static String getSafParameterForRead(android.content.Context c, android.net.Uri u){ return null; }
        public static void ffmpegExecute(FFmpegSession s) {
            java.util.List<String> cmd = new java.util.ArrayList<>();
            cmd.add("ffmpeg");
            cmd.addAll(java.util.Arrays.asList(s.args));
            try {
                Process p = new ProcessBuilder(cmd).redirectErrorStream(true).start();
                p.getOutputStream().close();
                for (String line : new String(p.getInputStream().readAllBytes()).split("\\n")) {
                    s.all.append(line).append('\\n');
                    if (s.logs != null) s.logs.accept(new Log(line + "\\n"));
                }
                s.rc = p.waitFor();
            } catch (Exception e) { s.rc = 1; s.all.append(e); }
        }
    }""",
    "com.arthenica.ffmpegkit.FFmpegKit": """import java.util.function.Consumer;
    public class FFmpegKit {
        public static FFmpegSession execute(String c){ return null; }
        public static void executeAsync(String c, Consumer<FFmpegSession> d, Consumer<Log> l, Consumer<Statistics> s){ throw new UnsupportedOperationException(c); }
        public static void cancel(long id){}
    }""",
}

with tempfile.TemporaryDirectory() as tmp:
    temp = Path(tmp)
    files = []
    for name, body in stubs.items():
        f = temp / "src" / (name.replace(".", "/") + ".java")
        f.parent.mkdir(parents=True, exist_ok=True)
        f.write_text("package " + name.rsplit(".", 1)[0] + ";\n" + body, encoding="utf8")
        files.append(str(f))
    app = [A / n for n in ("BakedAudioCache.java", "VoiceCleanBake.java", "VoiceCleanChains.java", "DfnDsp.java",
                           "DfnModel.java", "OrtDfnModel.java", "DeepFilterNet.java", "VoiceRoomNotches.java",
                           "RoomEcho.java", "EchoModel.java", "OrtEchoModel.java")]
    app += [ROOT / "app/src/main/java/com/fadcam/ui/faditor/waveform/Fft.java",
            ROOT / "app/src/main/java/com/fadcam/utils/SafPaths.java"]
    out = temp / "classes"
    out.mkdir()
    cp = str(ORT)
    subprocess.run(["javac", "-nowarn", "-encoding", "UTF-8", "-d", str(out), "-cp", cp, *files,
                    *map(str, app), str(TOOLS / "VoicePreviewTest.java")], check=True)
    props = []
    if os.environ.get("VOICE_PREVIEW_WARM") is not None:
        props.append("-Dvoice.preview.warm=" + os.environ["VOICE_PREVIEW_WARM"])
    sys.exit(subprocess.run(["java", "-Xmx2g", *props, "-cp", str(out) + os.pathsep + cp,
                             "com.fadcam.ui.faditor.audio.VoicePreviewTest", str(temp)]).returncode)
