package android.content;

/** Harness stub — see {@code org.json.JSONObject}. */
public class Context {
    public static final int MODE_PRIVATE = 0;
    public Context getApplicationContext() { return this; }
    /** P107: JoyFolderHome/SafJoyFs (Studio project storage) reach it; inert here. */
    public android.content.ContentResolver getContentResolver() { return null; }
    public java.io.File getExternalFilesDir(String type) { return null; }
    public SharedPreferences getSharedPreferences(String name, int mode) { return null; }
    /** FontLibrary is dragged in transitively by TextOverlayItem; it only needs the signature. */
    public java.io.File getFilesDir() { return new java.io.File("."); }
    /** VOX-1: VoiceCleanBake (reached from BakedAudioCache) keeps its raw files here; inert in the harness. */
    public java.io.File getCacheDir() { return new java.io.File(System.getProperty("java.io.tmpdir")); }
    /** run-anchor.sh could not compile at all without this — see AssetManager for the semantics. */
    public android.content.res.AssetManager getAssets() {
        return new android.content.res.AssetManager();
    }
}
