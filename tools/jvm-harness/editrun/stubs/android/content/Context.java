package android.content;

/** Harness stand-in. */
public class Context {
    private final java.io.File home = make();
    private static java.io.File make() {
        try { return java.nio.file.Files.createTempDirectory("editrun-app").toFile(); } catch (java.io.IOException e) { throw new RuntimeException(e); }
    }
    public Context getApplicationContext() { return this; }
    public java.io.File getFilesDir() { return home; }
    public java.io.File getCacheDir() { return home; }
    public ContentResolver getContentResolver() { return new ContentResolver(); }
}
