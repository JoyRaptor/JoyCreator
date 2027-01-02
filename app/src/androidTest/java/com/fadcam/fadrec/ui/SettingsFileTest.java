package com.fadcam.fadrec.ui;

import static com.fadcam.fadrec.ui.HoverRig.byId;
import static com.fadcam.fadrec.ui.HoverRig.main;
import static com.fadcam.fadrec.ui.HoverRig.shown;
import static com.fadcam.fadrec.ui.HoverRig.sleep;
import static com.fadcam.fadrec.ui.HoverRig.tap;
import static com.fadcam.fadrec.ui.HoverRig.until;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ResolveInfo;
import android.os.Build;

import androidx.fragment.app.FragmentActivity;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.Constants;
import com.fadcam.R;
import com.fadcam.SharedPreferencesManager;

import org.junit.After;
import org.junit.Assume;
import org.junit.Before;
import org.junit.FixMethodOrder;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.MethodSorters;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import cc.joycreator.settings.SettingsFile;
import cc.joycreator.settings.SettingsFileSheet;

/** Settings backup: what is in the file and what never is, the older files, and the way back. */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
@RunWith(AndroidJUnit4.class)
public class SettingsFileTest extends CameraRoomCase {

    private static final String EVERY = "watermark_update_interval", FOLDER = "content://some.place/tree/films";
    private SharedPreferences p;

    /** It changes every setting there is, so never on somebody's own phone. */
    private static boolean emulator() {
        return Build.HARDWARE.contains("ranchu") || Build.HARDWARE.contains("goldfish");
    }

    @Before public void start() {
        Assume.assumeTrue("SKIPPED: emulators only", emulator());
        p = prefs.sharedPreferences;
        new File(rig.app.getFilesDir(), "settings-before.json").delete();
        p.edit().putLong(EVERY, 30_000L).putString("watermark_custom_text", "TEST words").putBoolean("applock_enabled", true)
                .putString(Constants.PREF_REMOTE_AUTH_PASSWORD_HASH, "SECRETHASH").putString("remote_pairing_code", "SECRETCODE")
                .putString(SharedPreferencesManager.PREF_CUSTOM_STORAGE_URI, FOLDER).putFloat("a_float", 0.1f)
                .putBoolean(Constants.COMPLETED_ONBOARDING_KEY, true).commit();
        hover().edit().putBoolean("a_test", true).commit();
    }

    @After public void end() {
        if (p == null || !emulator()) return;
        p.edit().remove(EVERY).remove("watermark_custom_text").remove("applock_enabled").remove(Constants.PREF_REMOTE_AUTH_PASSWORD_HASH)
                .remove("remote_pairing_code").remove(SharedPreferencesManager.PREF_CUSTOM_STORAGE_URI).remove("a_float").commit();
        hover().edit().remove("a_test").commit();
    }

    private SharedPreferences hover() {
        return rig.app.getSharedPreferences("fadrec_ui", Context.MODE_PRIVATE);
    }

    private SettingsFile read(String s) throws Exception {
        return SettingsFile.read(rig.app, new ByteArrayInputStream(s.getBytes(StandardCharsets.UTF_8)));
    }

    private void phonesOwnStands() {
        assertTrue("the lock", p.getBoolean("applock_enabled", false));
        assertEquals("the remote's code", "SECRETCODE", p.getString("remote_pairing_code", null));
        assertEquals("where films are kept", FOLDER, p.getString(SharedPreferencesManager.PREF_CUSTOM_STORAGE_URI, null));
        assertTrue("the intro stays seen", p.getBoolean(Constants.COMPLETED_ONBOARDING_KEY, false));
    }

    @Test public void a_thereAndBack() throws Exception {
        String file = new String(SettingsFile.now(rig.app).bytes(), StandardCharsets.UTF_8);
        for (String never : new String[]{"SECRET", "content:", "applock", "remote_", "pref_completed_onboarding"}) {
            assertFalse(never + " is in the file", file.contains(never));
        }
        assertTrue("nothing to change yet", read(file).changes(rig.app).isEmpty());
        p.edit().putLong(EVERY, 5000L).putString("new_one", "x").remove("watermark_custom_text").commit();
        hover().edit().putBoolean("a_test", false).commit();
        Map<SettingsFile.Room, Integer> n = read(file).changes(rig.app);
        assertEquals("three of the app's own: " + n, Integer.valueOf(3), n.get(SettingsFile.Room.APP));
        assertEquals("one of the hover button: " + n, Integer.valueOf(1), n.get(SettingsFile.Room.HOVER));
        read(file).use(rig.app);
        assertEquals(30_000L, p.getLong(EVERY, 0));
        assertEquals("TEST words", p.getString("watermark_custom_text", null));
        assertEquals(0.1f, p.getFloat("a_float", 0), 0);
        assertFalse("one made since is gone", p.contains("new_one"));
        assertTrue(hover().getBoolean("a_test", false));
        phonesOwnStands();
        SettingsFile before = SettingsFile.before(rig.app);
        assertNotNull(before);
        before.use(rig.app);
        assertEquals("the way back", 5000L, p.getLong(EVERY, 0));
        assertEquals("x", p.getString("new_one", null));
        SettingsFile.before(rig.app).use(rig.app);
        assertEquals("and forth again", 30_000L, p.getLong(EVERY, 0));
    }

    @Test public void b_olderFiles() throws Exception {
        SettingsFile typed = read("{\"pref_completed_onboarding\":{\"t\":\"bool\",\"v\":true},\"" + EVERY + "\":{\"t\":\"long\",\"v\":5000},"
                + "\"remote_pairing_code\":{\"t\":\"string\",\"v\":\"THEIRS\"},\"applock_enabled\":{\"t\":\"bool\",\"v\":false}}");
        assertNotNull("a file of the old kind", typed);
        typed.use(rig.app);
        assertEquals(5000L, p.getLong(EVERY, 0));
        phonesOwnStands();
        SettingsFile bare = read("{\"pref_completed_onboarding\":true,\"" + EVERY + "\":60000,\"unknown_number\":7}");
        assertNotNull("one of the oldest", bare);
        bare.use(rig.app);
        assertEquals("as the kind of number it is here", 60_000L, p.getLong(EVERY, 0));
        assertFalse("a number of no known kind would end the app where it is read", p.contains("unknown_number"));
        assertNull("another app's file", read("{\"name\":\"a package\",\"version\":3}"));
        assertNull("no such file at all", read("hello"));
        assertEquals("and nothing changed", 60_000L, p.getLong(EVERY, 0));
    }

    private String waysIn() {
        List<String> on = new ArrayList<>();
        for (ResolveInfo r : rig.app.getPackageManager().queryIntentActivities(new Intent(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_LAUNCHER).setPackage(rig.app.getPackageName()), 0)) on.add(r.activityInfo.name);
        return on.toString();
    }

    /** A file from when the app could pass for another: it has its own icon after it, and its way in is left alone. */
    @Test public void d_anIconThatIsNoMore() throws Exception {
        String icon = "\"app_icon\":{\"t\":\"string\",\"v\":\"notes\"}", every = "\"" + EVERY + "\":{\"t\":\"long\",\"v\":5000}", in = waysIn();
        for (String file : new String[]{"{\"pref_completed_onboarding\":{\"t\":\"bool\",\"v\":true}," + icon + "," + every + "}",
                "{\"joy_creator_settings\":1,\"made\":1,\"sets\":{\"" + Constants.PREFS_NAME + "\":{" + icon + "," + every + "}}}"}) {
            p.edit().putLong(EVERY, 30_000L).commit();
            SettingsFile f = read(file);
            assertNotNull("a settings file", f);
            f.use(rig.app);
            assertEquals("the rest of it is taken", 5000L, p.getLong(EVERY, 0));
            assertFalse("the old icon is not", p.contains(Constants.PREF_APP_ICON));
            assertEquals(R.mipmap.ic_launcher, prefs.getCurrentAppIconResId());
            assertEquals(rig.app.getString(R.string.app_name), prefs.getAppIconDisplayName());
            assertEquals("the way in from the home screen", in, waysIn());
        }
        p.edit().putString(Constants.PREF_APP_ICON, "notes").commit();      // a phone that had it chosen
        String now = new String(SettingsFile.now(rig.app).bytes(), StandardCharsets.UTF_8);
        p.edit().remove(Constants.PREF_APP_ICON).commit();
        assertFalse("no new file names it", now.contains("app_icon"));
    }

    @Test public void c_theSheet() {
        room();
        sheet();
        rig.shot("settings_file");
        tap(byId(R.id.settings_file_fresh));
        until("it says what would change", 4000, () -> shown(byId(R.id.settings_file_use)));
        sleep(500);
        rig.shot("settings_file_fresh");
        assertEquals("nothing yet", 30_000L, p.getLong(EVERY, 0));
        tap(byId(R.id.settings_file_use));
        until("as it came", 6000, () -> !p.contains(EVERY));
        phonesOwnStands();
        sleep(4000);
        rig.shot("settings_file_done");
        sheet();
        until("a way back", 4000, () -> shown(byId(R.id.settings_file_back)));
        rig.shot("settings_file_back");
        tap(byId(R.id.settings_file_back));
        until("what it changes", 4000, () -> shown(byId(R.id.settings_file_use)));
        sleep(500);
        tap(byId(R.id.settings_file_use));
        until("all back", 6000, () -> p.getLong(EVERY, 0) == 30_000L && "TEST words".equals(p.getString("watermark_custom_text", null)));
        sleep(3000);
    }

    private void sheet() {
        main(() -> {
            new SettingsFileSheet().show(((FragmentActivity) activity()).getSupportFragmentManager(), "settings_file");
            return null;
        });
        until("the sheet", 6000, () -> shown(byId(R.id.settings_file_save)));
        sleep(900);
    }
}
