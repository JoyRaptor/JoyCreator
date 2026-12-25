package com.fadcam.fadrec.ui;

import static com.fadcam.fadrec.ui.HoverRig.byId;
import static com.fadcam.fadrec.ui.HoverRig.main;
import static com.fadcam.fadrec.ui.HoverRig.shell;
import static com.fadcam.fadrec.ui.HoverRig.sleep;
import static com.fadcam.fadrec.ui.HoverRig.until;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

import android.content.Intent;

import androidx.fragment.app.DialogFragment;
import androidx.fragment.app.Fragment;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.MainActivity;
import com.fadcam.R;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.concurrent.atomic.AtomicInteger;

import cc.joycreator.updates.FakeAnswer;
import cc.joycreator.updates.UpdateAnswer;
import cc.joycreator.updates.UpdateDaily;

/** "Auto Update Check" does what its words say: looks when the app is opened, tells of a version once, and off is off. */
@RunWith(AndroidJUnit4.class)
public class UpdateDailyTest extends CameraRoomCase {

    private final AtomicInteger asked = new AtomicInteger();
    private volatile UpdateAnswer answer;

    @Before public void start() {
        UpdateDaily.feed = v -> {
            asked.incrementAndGet();
            return answer;
        };
        clean(true);
    }

    @After public void end() {
        UpdateDaily.feed = v -> FakeAnswer.none();
        clean(true);
    }

    private void clean(boolean on) {
        prefs.sharedPreferences.edit().remove("update_last_looked").remove("update_last_told").putBoolean("auto_update_check_enabled", on).commit();
    }

    private void open(boolean lobby) {
        rig.app.startActivity(new Intent(rig.app, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK)
                .putExtra("navigate_to_tab", lobby ? -1 : 0));
        until("the app opens", 30_000, () -> byId(R.id.nav_container) != null);
        sleep(6000);
    }

    /** Away and back again, the app still running. */
    private void again() {
        shell("input keyevent 3");
        sleep(1500);
        rig.app.startActivity(new Intent(rig.app, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        sleep(4000);
    }

    private static Fragment sheet() {
        return main(() -> activity().getSupportFragmentManager().findFragmentByTag("UpdateAvailableBottomSheet"));
    }

    @Test public void toldOnceAndOffIsOff() {
        answer = FakeAnswer.noAnswer();
        prefs.sharedPreferences.edit().remove("auto_update_check_enabled").commit();
        open(true);
        assertEquals("nothing leaves the phone unasked", 0, asked.get());
        clean(true);
        open(true);
        assertEquals(1, asked.get());
        answer = FakeAnswer.version("98.0.0");
        again();
        assertEquals("no answer is asked for again", 2, asked.get());
        until("the new version is told of", 8000, () -> sheet() != null);
        sleep(1200);
        rig.shot("update_told");
        main(() -> {
            ((DialogFragment) sheet()).dismiss();
            return null;
        });
        sleep(800);
        again();
        assertEquals("once a day", 2, asked.get());
        assertEquals("and a version once", null, sheet());
        clean(false);
        open(true);
        assertEquals("off is off", 2, asked.get());
        assertFalse(sheet() != null);
    }
}
