package android.provider;
public class MediaStore {
    public static class Downloads { public static final android.net.Uri EXTERNAL_CONTENT_URI = new android.net.Uri("content", "/downloads"); }
    public static class MediaColumns {
        public static final String _ID = "_id", DISPLAY_NAME = "_display_name", OWNER_PACKAGE_NAME = "owner_package_name", MIME_TYPE = "mime_type", RELATIVE_PATH = "relative_path";
    }
}
