package cc.joycreator.avatar.emu;

import android.os.SystemClock;
import android.view.ViewTreeObserver;
import android.widget.TextView;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.ui.faditor.model.FaditorProject;

import org.junit.Test;
import org.junit.runner.RunWith;

/** A project name too long for the top bar scrolls past three times and rests; a tap on it and coming back to the editor let it scroll again. */
@RunWith(AndroidJUnit4.class)
public final class NameRestsTest {
    private volatile long drawn;
    private volatile int count;

    @Test public void rests() throws Exception {
        SoundWalkRig w = new SoundWalkRig("name-rests");
        FaditorProject p = w.project();
        p.setName("TEST a project name that is far too long for it");
        w.open(p);
        TextView title = SoundWalkRig.ui(() -> w.a.findViewById(R.id.editor_title));
        ViewTreeObserver.OnPreDrawListener l = () -> {
            if (title.isDirty()) { drawn = SystemClock.uptimeMillis(); count++; }
            return true;
        };
        SoundWalkRig.ui(() -> { title.getViewTreeObserver().addOnPreDrawListener(l); return null; });
        w.step("it scrolls, then it rests", () -> scrollsThenRests(w, "opened"));
        w.shot("at-rest");
        w.step("a tap on the name: Rename as before, and it scrolls again", () -> {
            w.tap(R.id.editor_title);
            Emu.sleep(1200);
            w.check(SoundWalkRig.roots().size() > 1, "Rename is open");
            w.shot("tapped");
            count = 0;
            Emu.shell("input keyevent KEYCODE_ESCAPE");
            Emu.sleep(800);
            if (SoundWalkRig.roots().size() > 1) Emu.shell("input keyevent KEYCODE_BACK");
            scrollsThenRests(w, "after the tap");
        });
        w.step("away and back in front: it scrolls again", () -> {
            Emu.shell("am start -a android.settings.SETTINGS");
            Emu.sleep(4000);
            w.check(!SoundWalkRig.ui(() -> w.a.hasWindowFocus()), "another app is in front");
            count = 0;
            Emu.shell("input keyevent KEYCODE_BACK");
            w.check(SoundWalkRig.until(15_000, () -> w.a.hasWindowFocus()), "the same editor is in front again");
            scrollsThenRests(w, "back in front");
        });
        SoundWalkRig.ui(() -> { title.getViewTreeObserver().removeOnPreDrawListener(l); return null; });
        w.end();
    }

    private void scrollsThenRests(SoundWalkRig w, String when) throws Exception {
        long from = SystemClock.uptimeMillis();
        w.check(SoundWalkRig.until(10_000, () -> count > 5), when + ": it scrolls");
        boolean rests = SoundWalkRig.until(150_000, () -> SystemClock.uptimeMillis() - drawn > 6000);
        w.say("MEASURED  " + w.walk + ": " + when + ", it scrolled for " + (drawn - from) + " ms, drawn " + count + " times");
        w.check(rests && drawn - from > 10_000, when + ": it rests after a while, not at once");
    }
}
