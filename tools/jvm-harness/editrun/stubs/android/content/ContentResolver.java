package android.content;

/** Harness stand-in. */
public class ContentResolver {
    public java.io.InputStream openInputStream(android.net.Uri u) throws java.io.FileNotFoundException { return new java.io.FileInputStream(u.getPath()); }
}
