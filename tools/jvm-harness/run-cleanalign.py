"""CleanAudioAlignTest: production BakedAudioCache filter chains and bake commands, with real
FFmpeg when it is on PATH. CLEANALIGN_CACHE_SRC=<file> compiles another BakedAudioCache copy
(used to show the test failing on the old code)."""
import os
from pathlib import Path
import subprocess
import sys
import tempfile

ROOT = Path(__file__).resolve().parents[2]
CACHE = Path(os.environ.get("CLEANALIGN_CACHE_SRC") or
             ROOT / "app/src/main/java/com/fadcam/ui/faditor/audio/BakedAudioCache.java")
TOOLS = Path(__file__).resolve().parent
stubs = {
    "androidx.annotation.NonNull": "public @interface NonNull {}",
    "androidx.annotation.Nullable": "public @interface Nullable {}",
    "android.content.Context": "public class Context { public Context getApplicationContext(){return this;}"
        " public java.io.File getCacheDir(){return new java.io.File(System.getProperty(\"java.io.tmpdir\"));}"
        " public static final int MODE_PRIVATE=0; public SharedPreferences getSharedPreferences(String n,int m){return null;}"
        " public android.content.res.AssetManager getAssets(){return new android.content.res.AssetManager();} }",
    "android.net.Uri": "public class Uri { public String getScheme(){return \"file\";} public static String path=\"\"; public String getPath(){return path;} public String getAuthority(){return null;} public static Uri fromFile(java.io.File f){return new Uri();} }",
    "android.media.MediaMetadataRetriever": """public class MediaMetadataRetriever {
        public static final int METADATA_KEY_DURATION=9,METADATA_KEY_HAS_AUDIO=16;
        public void setDataSource(String s){} public static String length; public String extractMetadata(int k){return length==null?null:k==9?length:"yes";} public void release(){}
    }""",
    "com.fadcam.FLog": "public class FLog {" + "".join("public static void %s(String a,String b){}" % a for a in "wied")
        + " public static void w(String a,String b,Throwable t){} }",
    # the film's index is Android's; the test gives a request its holes itself
    "com.fadcam.ui.faditor.export.AacIndex": "public class AacIndex { public static SoundHoles give; public static SoundHoles holes(android.content.Context c,android.net.Uri u){return give;} }",
    "androidx.annotation.WorkerThread": "public @interface WorkerThread {}",
    "com.arthenica.ffmpegkit.FFmpegKitConfig": "public class FFmpegKitConfig { public static String getSafParameterForRead(android.content.Context c,android.net.Uri u){return null;}"
        " public static void ffmpegExecute(FFmpegSession s){ if(s.heard!=null) s.heard.accept(new Statistics()); s.rc=FFmpegKit.run.applyAsInt(s.args); } }",
    "com.arthenica.ffmpegkit.ReturnCode": "public class ReturnCode { public static boolean isSuccess(int i){return i==0;} }",
    "com.arthenica.ffmpegkit.Statistics": "public class Statistics { public long getTime(){return 0;} }",
    "com.arthenica.ffmpegkit.Log": "public class Log { public String getMessage(){return \"\";} }",
    "com.arthenica.ffmpegkit.FFmpegSession": "public class FFmpegSession { public int rc; public String[] args; public java.util.function.Consumer<Statistics> heard; public int getReturnCode(){return rc;} public String getAllLogsAsString(){return \"\";} public long getSessionId(){return 1;}"
        " public static FFmpegSession create(String[] a,Object done,java.util.function.Consumer<Log> l,java.util.function.Consumer<Statistics> s){FFmpegSession n=new FFmpegSession();n.args=a;n.heard=s;return n;} }",
    "com.arthenica.ffmpegkit.FFmpegKit": """import java.util.function.Consumer;
    public class FFmpegKit {
        public static FFmpegSession execute(String c){return new FFmpegSession();}
        public static java.util.function.ToIntFunction<String[]> run = a -> 0;
        public static FFmpegSession executeWithArguments(String[] a){ int rc=run.applyAsInt(a); return new FFmpegSession(){ public int getReturnCode(){return rc;} }; }
        public static void cancel(long id){}
        public static java.util.function.ToIntFunction<String> runLine;
        public static void executeAsync(String c,Consumer<FFmpegSession> d,Consumer<Log> l,Consumer<Statistics> s){
            if(runLine==null)return;
            int rc=runLine.applyAsInt(c);
            d.accept(new FFmpegSession(){ public int getReturnCode(){return rc;} });
        }
    }""",
}

with tempfile.TemporaryDirectory() as tmp:
    temp = Path(tmp)
    files = []
    for name, body in stubs.items():
        f = temp / (name.replace(".", "/") + ".java")
        f.parent.mkdir(parents=True, exist_ok=True)
        f.write_text("package " + name.rsplit(".", 1)[0] + ";\n" + body, encoding="utf8")
        files.append(str(f))
    # VOX-1: BakedAudioCache hands voice chains to VoiceCleanBake; the source path finds it (and the ONNX Runtime stub).
    src = os.pathsep.join([str(ROOT / "app/src/main/java"), str(ROOT / "studiokit/src/main/java"), str(TOOLS / "stubs")])
    subprocess.run(["javac", "-nowarn", "-encoding", "UTF-8", "-d", tmp, "-sourcepath", src, *files, str(CACHE),
                    str(TOOLS / "CleanAudioAlignTest.java")], check=True)
    sys.exit(subprocess.run(["java", "-cp", tmp, "CleanAudioAlignTest", tmp]).returncode)
