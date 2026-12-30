package cc.joycreator.avatar.emu;

import static org.junit.Assert.assertEquals;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityEvent;
import android.widget.TextView;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.ui.dialogkit.JoyBanner;
import com.fadcam.vislab.room.VisLabActivity;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import cc.joycreator.textlab.TextLabActivity;

/**
 * TitleScreen and MusicScape on a phone that has no app to choose a file with: every picker of theirs (a picture, a
 * font, a song, a film) is asked for through the room's own {@code startActivityForResult}. The test asks through it
 * as the room's buttons do, with the missing picker played at the place where Android itself refuses: the room must
 * not stop, says what is missing, and stays. Pictures: files/avatar-emu/no-picker-rooms/*.png.
 */
@RunWith(AndroidJUnit4.class)
public class NoPickerRoomsTest extends EdgeChecks {

    private final Instrumentation.ActivityMonitor none = new Instrumentation.ActivityMonitor() {
        @Override public Instrumentation.ActivityResult onStartActivity(Intent intent) {
            String a = intent.getAction();
            if (!Intent.ACTION_OPEN_DOCUMENT.equals(a) && !Intent.ACTION_GET_CONTENT.equals(a)) return null;
            throw new ActivityNotFoundException("No Activity found to handle " + intent);
        }
    };
    private final List<String> heard = Collections.synchronizedList(new ArrayList<>());

    @After public void after() {
        Emu.ins().removeMonitor(none);
        Emu.ins().getUiAutomation().setOnAccessibilityEventListener(null);
    }

    @Test public void titleScreenSaysSoAndStays() throws Exception { room(TextLabActivity.class, "titlescreen", Intent.ACTION_GET_CONTENT); }

    @Test public void musicScapeSaysSoAndStays() throws Exception { room(VisLabActivity.class, "musicscape", Intent.ACTION_OPEN_DOCUMENT); }

    private void room(Class<? extends Activity> type, String name, String action) throws Exception {
        out = Emu.dir("no-picker-rooms");
        String words = app.getString(R.string.studio_no_file_picker);
        Activity a = open(type, new Intent());
        Emu.sleep(3000);
        Emu.ins().getUiAutomation().setOnAccessibilityEventListener(e -> {
            if (e.getEventType() == AccessibilityEvent.TYPE_ANNOUNCEMENT || e.getEventType() == AccessibilityEvent.TYPE_NOTIFICATION_STATE_CHANGED)
                heard.add(String.valueOf(e.getText()));
        });
        Emu.ins().addMonitor(none);
        Throwable[] thrown = {null};
        Emu.ins().runOnMainSync(() -> {
            try {
                a.startActivityForResult(new Intent(action).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*"), 77);
            } catch (Throwable t) {
                thrown[0] = t;              // (kept: thrown on from here it would take the whole app down, as it does for a person)
            }
        });
        check(thrown[0] == null, name + ": asking for a file on a phone with no picker does not stop the room (" + thrown[0] + ")");
        boolean said = until(15_000, () -> {
            synchronized (heard) {
                for (String h : heard) if (h.contains(words)) return true;
            }
            try {
                return ui(() -> {
                    ViewGroup b = JoyBanner.showing();
                    return b != null && b.isAttachedToWindow() && says(b, words);
                });
            } catch (Exception e) {
                return false;
            }
        });
        check(said, name + ": it says \"" + words + "\" (heard " + heard + ")");
        Emu.sleep(600);
        shot(name + "-no-picker");
        check(!ui(() -> a.isFinishing() || a.isDestroyed()), name + ": the room stays");
        Log.i(Emu.TAG, log.toString());
        ui(() -> { JoyBanner.cancelShowing(); a.finish(); return null; });
        assertEquals(log.toString(), 0, fails);
    }

    private static boolean says(View v, String words) {
        if (v instanceof TextView && ((TextView) v).getText().toString().contains(words)) return true;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) {
            if (says(((ViewGroup) v).getChildAt(i), words)) return true;
        }
        return false;
    }
}
