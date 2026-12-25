package android.content;
import android.net.Uri;
public class ContentUris {
    public static Uri withAppendedId(Uri all, long id) { return new Uri("content", "/downloads/" + id); }
}
