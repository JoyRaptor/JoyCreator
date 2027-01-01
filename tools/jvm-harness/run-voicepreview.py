"""VoicePreviewTest (VOX-3b): a clean-up preview sounds like the same seconds of the full clean-up.

Runs the app's own BakedAudioCache and VoiceCleanBake on the PC: FFmpegKit is replaced by the desktop ffmpeg (same
arguments), MediaMetadataRetriever by ffprobe, and the noise step runs the real DeepFilterNet3 networks through the
desktop ONNX Runtime. Needs ffmpeg and ffprobe on PATH and the onnxruntime jar (fetched once, as run-deepfilternet.sh).
run-voicepreview.sh, on the Studio list, starts every test of it.
VOICE_PREVIEW_WARM=0 runs the previews cold (no warm-up), to show the check failing."""
import os
from pathlib import Path
import subprocess
import sys
import tempfile
import urllib.request

MAIN = sys.argv[1] if len(sys.argv) > 1 else "VoicePreviewTest"   # VoiceWindTest (Windy outside) VoiceLoudnessTest (the measurement that comes late, or not at all) VoiceEdgesTest (two at once, killed half-way, no sound, very short) or VoiceAwkwardTest (silence, very loud, a voice on one side; SPEECH=<file>) or VoiceLongTest (two hours, JC_XMX=256m)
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
    "androidx.annotation.WorkerThread": "public @interface WorkerThread {}",
    # the film's index is read by Android; these films have no holes (run-cleanalign.py has some)
    "com.fadcam.ui.faditor.export.AacIndex": "public class AacIndex { public static SoundHoles holes(android.content.Context c,android.net.Uri u){return null;} }",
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
        public static final int MODE_PRIVATE = 0;
        public static final SharedPreferences KEPT = new SharedPreferences();
        public SharedPreferences getSharedPreferences(String n, int m){ return KEPT; }
    }""",
    "android.content.SharedPreferences": """public class SharedPreferences {
        public final java.util.Map<String, String> all = new java.util.concurrent.ConcurrentHashMap<>();
        public String getString(String k, String d){ return all.getOrDefault(k, d); }
        public Editor edit(){ return new Editor(); }
        public class Editor {
            public Editor putString(String k, String v){ all.put(k, v); return this; }
            public void apply(){}
        }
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
        final java.util.concurrent.CountDownLatch told = new java.util.concurrent.CountDownLatch(1);
        public String getAllLogsAsString(){
            try { told.await(5, java.util.concurrent.TimeUnit.SECONDS); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
            synchronized (all) { return all.toString(); }
        }
        void deliver(String text) {
            long late = Long.getLong("ffmpeg.late", 0);
            Runnable r = () -> {
                try { Thread.sleep(late); } catch (InterruptedException e) { return; }
                for (String line : text.split("\\n")) {
                    synchronized (all) { all.append(line).append('\\n'); }
                    if (logs != null) logs.accept(new Log(line + "\\n"));
                }
                told.countDown();
            };
            if (late == 0) r.run(); else new Thread(r).start();
        }
        public long getSessionId(){ return 1; }
    }""",
    "com.arthenica.ffmpegkit.FFmpegKitConfig": """public class FFmpegKitConfig {
        public static String getSafParameterForRead(android.content.Context c, android.net.Uri u){ return null; }
        public static void ffmpegExecute(FFmpegSession s) {
            java.util.List<String> cmd = new java.util.ArrayList<>();
            cmd.add("ffmpeg");
            cmd.addAll(java.util.Arrays.asList(s.args));
            boolean measuring = String.join(" ", s.args).contains("print_format=json");
            String spoil = System.getProperty("ffmpeg.measure", "");
            try {
                if (measuring && spoil.equals("fails")) { s.deliver("Conversion failed!"); s.rc = 1; return; }
                Process p = new ProcessBuilder(cmd).redirectErrorStream(true).start();
                p.getOutputStream().close();
                String text = new String(p.getInputStream().readAllBytes());
                int code = p.waitFor();
                s.deliver(measuring && spoil.equals("says nothing") ? "size=N/A" : text);
                s.rc = code;
            } catch (Exception e) { s.rc = 1; s.deliver(e.toString()); }
        }
    }""",
    "com.arthenica.ffmpegkit.FFmpegKit": """import java.util.function.Consumer;
    public class FFmpegKit {
        public static FFmpegSession execute(String c){ return null; }
        public static void executeAsync(String c, Consumer<FFmpegSession> d, Consumer<Log> l, Consumer<Statistics> s){
            java.util.List<String> a = new java.util.ArrayList<>();
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("\\"([^\\"]*)\\"|'([^']*)'|(\\\\S+)").matcher(c);
            while (m.find()) a.add(m.group(1) != null ? m.group(1) : m.group(2) != null ? m.group(2) : m.group(3));
            FFmpegSession x = FFmpegSession.create(a.toArray(new String[0]), null, l, s);
            new Thread(() -> { FFmpegKitConfig.ffmpegExecute(x); d.accept(x); }).start();
        }
        public static FFmpegSession executeWithArguments(String[] a){ FFmpegSession x = FFmpegSession.create(a, null, null, null); FFmpegKitConfig.ffmpegExecute(x); return x; }
        public static void cancel(long id){}
    }""",
}


def silent_start_hangs(folder):
    """FFmpeg 9.1's AAC encoder never finishes a one-sided sound at 192k that begins with silence, and every piece cut from the
    middle of a clip begins so (tasks/audits/FFMPEG_REPLACEMENT_PLAN.md, section 6). The app carries 6.0, which does."""
    try:
        subprocess.run(["ffmpeg", "-nostdin", "-v", "error", "-y", "-f", "lavfi", "-i", "sine=frequency=300:sample_rate=48000:duration=4",
                        "-af", "adelay=delays=1000:all=1", "-c:a", "aac", "-b:a", "192k", "-f", "mp4", str(folder / "probe.m4a")], check=True, timeout=30)
        return False
    except subprocess.TimeoutExpired:
        return True


with tempfile.TemporaryDirectory() as tmp:
    temp = Path(tmp)
    files = []
    for name, body in stubs.items():
        f = temp / "src" / (name.replace(".", "/") + ".java")
        f.parent.mkdir(parents=True, exist_ok=True)
        f.write_text("package " + name.rsplit(".", 1)[0] + ";\n" + body, encoding="utf8")
        files.append(str(f))
    app = [A / n for n in ("BakedAudioCache.java", "ClosedCopy.java", "CleanSpan.java", "VoiceCleanBake.java", "StepCosts.java", "VoiceSides.java", "VoiceCleanChains.java", "DfnDsp.java",
                           "DfnModel.java", "OrtDfnModel.java", "DeepFilterNet.java", "VoiceRoomNotches.java",
                           "RoomEcho.java", "EchoModel.java", "OrtEchoModel.java")]
    app += [ROOT / "app/src/main/java/com/fadcam/ui/faditor/waveform/Fft.java", ROOT / "app/src/main/java/com/fadcam/ui/faditor/export/SoundHoles.java",
            ROOT / "app/src/main/java/com/fadcam/utils/SafPaths.java", ROOT / "studiokit/src/main/java/com/fadcam/joyfolder/StorageIds.java"]
    out = temp / "classes"
    out.mkdir()
    cp = str(ORT)
    subprocess.run(["javac", "-nowarn", "-encoding", "UTF-8", "-d", str(out), "-cp", cp, *files,
                    *map(str, app), str(TOOLS / "VoicePreviewTest.java"), str(TOOLS / "VoiceWindTest.java"), str(TOOLS / "VoiceLoudnessTest.java"), str(TOOLS / "VoiceEdgesTest.java"), str(TOOLS / "VoiceAwkwardTest.java"), str(TOOLS / "VoiceLongTest.java")], check=True)
    # The app's cache folder is made in here, so that a run that was killed leaves nothing for the next one to find.
    props = ["-Djava.io.tmpdir=" + str(temp)]
    if MAIN == "VoiceEdgesTest" and silent_start_hangs(temp):
        props.append("-Dsilent.start=hangs")
    if MAIN == "VoiceWindTest":
        # The noise model only keeps real speech, so the voice is spoken: JC_SPEECH_WAV, or Windows' own David voice.
        spoken = Path(os.environ.get("JC_SPEECH_WAV") or temp / "spoken.wav")
        if not spoken.is_file():
            if os.name != "nt":
                print("NOT RUN: Windy outside on a spoken voice: no spoken voice on this machine")   # JC_SPEECH_WAV: a clean spoken wav of 24 s or more
                sys.exit(77)
            subprocess.run(["powershell", "-NoProfile", "-Command",
                "Add-Type -AssemblyName System.Speech; $s = New-Object System.Speech.Synthesis.SpeechSynthesizer; "
                "$s.SelectVoiceByHints('Male'); $s.SetOutputToWaveFile('%s'); $s.Speak('%s'); $s.Dispose()" % (spoken,
                "We walked up to the top of the hill this morning. The path was steep, and the view was worth it. "
                "You can see the whole bay from here, all the way out to the lighthouse. Down on the left is the old "
                "harbour, where the fishing boats come in. Later we will follow the coast road back, stop for lunch, "
                "and look at the ruins behind the church. If the weather holds, tomorrow we take the ferry across. "
                "Bring a warm coat, because it gets cold out on the water, even in the summer.")], check=True)
        props += ["-Dspoken=" + str(spoken), "-Dgust=" + os.environ.get("GUST", "9")]
    if os.environ.get("VOICE_PREVIEW_WARM") is not None:
        props.append("-Dvoice.preview.warm=" + os.environ["VOICE_PREVIEW_WARM"])
    sys.exit(subprocess.run(["java", "-Xmx" + os.environ.get("JC_XMX", "2g"), *props, "-cp", str(out) + os.pathsep + cp,
                             "com.fadcam.ui.faditor.audio." + MAIN, str(temp)]).returncode)
