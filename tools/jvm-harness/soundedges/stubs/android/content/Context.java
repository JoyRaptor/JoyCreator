package android.content;
public class Context {
    public static final int MODE_PRIVATE = 0;
    public Context getApplicationContext() { return this; }
    public java.io.File getFilesDir() { return new java.io.File("."); }
    public android.content.res.AssetManager getAssets() { return null; }
    public SharedPreferences getSharedPreferences(String name, int mode) { return null; }
}
