package android.content;

import java.io.File;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Runtime shim: the app's Context on the PC. Files live under one folder per benchmark run, assets
 * come from the app's own assets folder, settings are kept in memory, and services the agent
 * starts (the foreground notification) are recorded and otherwise ignored.
 */
public class Context {
    public static final int MODE_PRIVATE = 0;

    private final File files;
    private final File assets;
    private final Map<String, SharedPreferences> prefs = new ConcurrentHashMap<>();

    public Context(File files, File assets) {
        this.files = files;
        this.assets = assets;
        files.mkdirs();
    }

    public Context getApplicationContext() { return this; }
    public File getFilesDir() { return files; }
    public File getCacheDir() { File f = new File(files.getParentFile(), "cache"); f.mkdirs(); return f; }
    public File getNoBackupFilesDir() { return getFilesDir(); }

    public File getExternalFilesDir(String type) {
        File f = new File(files.getParentFile(), type == null ? "external" : "external/" + type);
        f.mkdirs();
        return f;
    }

    public File getDir(String name, int mode) { File f = new File(files.getParentFile(), "app_" + name); f.mkdirs(); return f; }
    public String getPackageName() { return "com.fadcam"; }
    /** No system services on the bench: callers that ask (Room asks for ActivityManager) get null and take their fallback. */
    public Object getSystemService(String name) {
        // BOT1-a: a task can take the phone offline; then the connection service says there is no network.
        if (benchOffline && "connectivity".equals(name)) return new android.net.ConnectivityManager();
        return null;
    }

    /** On: no Wi-Fi and no mobile data (a bench task's "offline": true). */
    public static volatile boolean benchOffline;
    public android.content.res.AssetManager getAssets() { return new android.content.res.AssetManager(assets); }

    public SharedPreferences getSharedPreferences(String name, int mode) {
        return prefs.computeIfAbsent(name, n -> new MemPrefs());
    }

    /** The app's own English words, by the number R has for them (res/values beside the assets). */
    public String getString(int id, Object... args) {
        String s = getString(id);
        return args.length == 0 ? s : String.format(java.util.Locale.US, s, args);
    }

    public String getString(int id) {
        if (words == null) {
            Map<Integer, String> all = new java.util.HashMap<>();
            Map<String, String> byName = new java.util.HashMap<>();
            File[] xml = new File(assets.getParentFile(), "res/values").listFiles();
            try {
                for (File f : xml == null ? new File[0] : xml) {
                    java.util.regex.Matcher m = java.util.regex.Pattern.compile("(?s)<string name=\"(\\w+)\"[^>]*>(.*?)</string>")
                            .matcher(new String(java.nio.file.Files.readAllBytes(f.toPath()), "UTF-8"));
                    while (m.find()) byName.put(m.group(1), m.group(2).replace("\\'", "'").replace("\\\"", "\"").replace("\\n", "\n").replace("&amp;", "&"));
                }
                for (java.lang.reflect.Field f : Class.forName("com.fadcam.R$string").getFields()) if (byName.containsKey(f.getName())) all.put(f.getInt(null), byName.get(f.getName()));
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
            words = all;
        }
        String s = words.get(id);
        return s == null ? "string " + id : s;
    }

    private Map<Integer, String> words;

    public ComponentName startService(Intent service) { return null; }
    public ComponentName startForegroundService(Intent service) { return null; }
    public boolean stopService(Intent service) { return true; }
    public void sendBroadcast(Intent intent) { }
}
