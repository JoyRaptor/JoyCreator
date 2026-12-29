package cc.joycreator.log;

import android.content.Context;
import android.content.ContextWrapper;
import android.net.Uri;

import java.io.File;

/** For the page's test: a log of an older version, with a place in it, on a phone too full to clean it. */
public final class StuckOldLog {
    private StuckOldLog() { }

    public static void lay(Context app) throws Exception {
        Uri old = LogFile.make(app);
        LogFile.write(app, old, "<font color=\"34495e\">2026-01-02 03:04:05 INFO: [GeotagHelper]gps location update: 52.4, 4.9</font><br>", false);
        LogBook.app = new ContextWrapper(app) {
            @Override public Context getApplicationContext() { return this; }

            @Override public File getNoBackupFilesDir() { return new File(app.getNoBackupFilesDir(), "none/there"); }
        };
    }

    public static void free(Context app) {
        LogBook.app = app;
        LogBook.delete(app, LogBook.all(app).keySet());
    }
}
