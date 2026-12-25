package androidx.core.content;
public class FileProvider {
    public static android.net.Uri getUriForFile(android.content.Context c, String who, java.io.File f) { return new android.net.Uri("content", f.getPath()); }
}
