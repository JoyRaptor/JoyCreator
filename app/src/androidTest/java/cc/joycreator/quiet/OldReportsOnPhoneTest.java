package cc.joycreator.quiet;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.database.sqlite.SQLiteDatabase;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.google.android.datatransport.runtime.TransportRuntime;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;

/** A store as an older version left it goes at the start of the app, but never under a library that is already up. */
@RunWith(AndroidJUnit4.class)
public class OldReportsOnPhoneTest {
    private final Context app = InstrumentationRegistry.getInstrumentation().getTargetContext().getApplicationContext();

    private File old() {
        File f = app.getDatabasePath(StoredReports.STORE);
        f.getParentFile().mkdirs();
        try (SQLiteDatabase db = SQLiteDatabase.openOrCreateDatabase(f, null)) {
            db.execSQL("CREATE TABLE IF NOT EXISTS waiting (payload BLOB)");
            db.execSQL("INSERT INTO waiting VALUES (x'0102')");
        }
        app.getSharedPreferences("old_reports", 0).edit().clear().commit();
        assertTrue(f.exists());
        return f;
    }

    private int left() { return app.getSharedPreferences("old_reports", 0).getInt("tries_left", -1); }

    @Test public void itGoesOnceAndNeverUnderTheLibrary() throws Exception {
        for (long end = System.currentTimeMillis() + 10_000; left() != 0 && System.currentTimeMillis() < end; ) Thread.sleep(100);
        assertEquals("this start of the app has looked already", 0, left());
        File f = old();
        OldReports.onAppStart(app);
        for (long end = System.currentTimeMillis() + 10_000; f.exists() && System.currentTimeMillis() < end; ) Thread.sleep(50);
        assertFalse("the old reports are gone", f.exists());
        for (long end = System.currentTimeMillis() + 5_000; left() != 0 && System.currentTimeMillis() < end; ) Thread.sleep(50);
        assertEquals("and that is remembered", 0, left());
        old();
        TransportRuntime.initialize(app);
        assertFalse("a library that is up is left alone", OldReports.clear(app));
        assertTrue("with its store", f.exists());
        assertEquals("and no try is used", -1, left());
    }
}
