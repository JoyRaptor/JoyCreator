package android.net;
public class Uri {
    private final String scheme, path;
    public Uri(String scheme, String path) { this.scheme = scheme; this.path = path; }
    public static Uri fromFile(java.io.File f) { return new Uri("file", f.getPath()); }
    public String getScheme() { return scheme; }
    public String getPath() { return path; }
    @Override public String toString() { return scheme + "://" + path; }
}
