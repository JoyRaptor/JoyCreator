package android.content;

/** SPEC-ZB-scoped stub (run-clipwarp.sh ONLY): signature holder for Context.getContentResolver. */
public class ContentResolver {
    public java.io.InputStream openInputStream(android.net.Uri uri) { return null; }
    /** P107: the folder code (SafJoyFs, JoyFolderHome) compiles against these; none runs in a harness. */
    public android.database.Cursor query(android.net.Uri uri, String[] projection, String selection, String[] args, String order) { return null; }
    public android.os.ParcelFileDescriptor openFileDescriptor(android.net.Uri uri, String mode) throws java.io.FileNotFoundException { return null; }
    public void takePersistableUriPermission(android.net.Uri uri, int flags) {}
    public void releasePersistableUriPermission(android.net.Uri uri, int flags) {}
    public java.util.List<android.content.UriPermission> getPersistedUriPermissions() { return new java.util.ArrayList<>(); }
}
