package android.content;

/** Harness stand-in (run-fmp4open.sh ONLY). */
public class Context {
    public static java.io.File root = new java.io.File(".");
    public Context getApplicationContext() { return this; }
    public java.io.File getFilesDir() { return new java.io.File(root, "files"); }
    public java.io.File getCacheDir() { return new java.io.File(root, "cache"); }
    public java.io.File[] getExternalFilesDirs(String type) { return new java.io.File[0]; }
    public ContentResolver getContentResolver() { return null; }
}
