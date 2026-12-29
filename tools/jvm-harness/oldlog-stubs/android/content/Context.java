package android.content;
import android.content.res.AssetManager;
import java.io.File;
public class Context {
    public static final String ACTIVITY_SERVICE = "activity";
    public static final int MODE_PRIVATE = 0;
    public final ContentResolver downloads = new ContentResolver();
    public final File own;
    public File inside;
    private final SharedPreferences kept = new SharedPreferences();
    public Context(File own) {
        this.own = own;
        inside = new File(own, "inside");
        inside.mkdirs();
    }
    public File getNoBackupFilesDir() { return inside; }
    public SharedPreferences getSharedPreferences(String name, int mode) { return kept; }
    public Context getApplicationContext() { return this; }
    public ContentResolver getContentResolver() { return downloads; }
    public AssetManager getAssets() { return new AssetManager(); }
    public File getExternalFilesDir(String type) { return own; }
    public String getPackageName() { return "app.test"; }
    public Object getSystemService(String name) { return null; }
}
