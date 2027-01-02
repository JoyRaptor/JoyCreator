package android.content;

import android.content.pm.PackageManager;

import java.io.File;
import java.util.HashMap;
import java.util.Map;

/** A phone with the Play build, for OldSettingsTest. */
public class Context {
    public static final int MODE_PRIVATE = 0;
    public final File files;
    private final Map<String, SharedPreferences> stores = new HashMap<>();
    private final PackageManager pm = new PackageManager();

    public Context(File files) { this.files = files; }
    public Context getApplicationContext() { return this; }
    public SharedPreferences getSharedPreferences(String name, int mode) { return stores.computeIfAbsent(name, n -> new SharedPreferences()); }
    public File getFilesDir() { return files; }
    public PackageManager getPackageManager() { return pm; }
}
