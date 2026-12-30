package cc.joycreator.avatar.emu;

import android.graphics.Rect;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.FaditorProject;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.LinkedHashSet;
import java.util.Set;

/**
 * STU-w-sndmore (a hand walk, 12-30): "More" at the foot of the sound editor took its own word away and showed nothing, the
 * editor's title was cut off, and its small words were hard to read over the picture. Here the sound's name is whole, its three
 * tabs (Sound, Effects, Move) can be touched, and whatever height the drawer has, More is there only when a tap on it
 * shows something, with no empty stretch under it.
 */
@RunWith(AndroidJUnit4.class)
public final class SoundEditorMoreTest {
    private static final String NAME = "Tone or noise";

    @Test public void theNameTheTabsAndMore() throws Exception {
        SoundWalkRig w = new SoundWalkRig("editor-more");
        FaditorProject p = w.project();
        for (AudioClip c : p.getTimeline().getAudioClips()) if ("song".equals(c.getLabel())) c.setLabel(NAME);
        w.open(p);
        w.step("the name and the tabs", () -> {
            w.drawer(w.sound(NAME));
            w.shot("editor");
            View title = w.see(NAME, 3000);
            w.check(SoundWalkRig.ui(() -> ((TextView) title).getLayout().getEllipsisCount(0)) == 0, "the name is whole: " + SoundWalkRig.ui(() -> ((TextView) title).getText()));
            for (String tab : new String[]{"=Sound", "=Effects", "=Move"}) {
                View t = w.look(v -> SoundWalkRig.says(v, tab) && whole(v) && inHeader(v), 1500);
                w.check(t != null, "the tab " + tab.substring(1) + " can be touched");
            }
            View fx = w.look(v -> SoundWalkRig.says(v, "=Effects") && whole(v) && inHeader(v), 500);
            if (fx != null) {
                w.tap(fx);
                Emu.sleep(1000);
                w.shot("effects");
                w.check(w.look(v -> SoundWalkRig.says(v, "Tap to type an exact percentage") && whole(v), 500) == null, "a tap on Effects shows another page");
                w.tap(w.see("=Sound", v -> SoundWalkRig.says(v, "=Sound") && whole(v) && inHeader(v), 3000));
                Emu.sleep(1000);
            }
        });
        w.closeDrawer();
        w.step("More where the rows are cut", () -> more(w, "as it opens"));
        // The timeline pulled down, so that all rows fit but not the last row's empty edge: as on the phone of the walk.
        w.step("More where nothing is cut", () -> {
            w.drawer(w.sound(NAME));
            int[] h = heights(w);
            w.say("INFO  the page is " + h[0] + " px, its last word ends at " + h[1] + ", " + h[2] + " show");
            int by = h[1] - h[2] + Math.max(2, (h[0] - h[1]) / 2);
            w.closeDrawer();
            if (by > 0) pull(w, by);
            more(w, "with the timeline pulled down by " + by + " px");
        });
        w.end();
    }

    private void more(SoundWalkRig w, String when) throws Exception {
        w.drawer(w.sound(NAME));
        Emu.sleep(1000);
        Set<String> before = words(w);
        w.shot("before-more");
        View more = w.look(v -> SoundWalkRig.says(v, "=" + w.app.getString(R.string.faditor_lc_drawer_more)) && whole(v), 1500);
        int[] h = heights(w);
        w.say("INFO  " + when + ": More is " + (more == null ? "not " : "") + "there; the page is " + h[0] + " px, its last word ends at " + h[1] + ", " + h[2] + " show");
        if (more == null) {
            w.check(h[1] <= h[2] + 2, when + ": without More nothing is cut off");
        } else {
            w.tap(more);
            Emu.sleep(1500);
            w.shot("after-more");
            Set<String> now = words(w);
            now.removeAll(before);
            w.check(!now.isEmpty(), when + ": a tap on More shows more: " + now);
            h = heights(w);
            w.check(h[2] <= h[0] + 2, when + ": no empty stretch under the page: " + h[0] + " px of page in " + h[2]);
        }
        w.closeDrawer();
    }

    /** The page's height, where its last word ends, and how much of it shows. */
    private static int[] heights(SoundWalkRig w) throws Exception {
        return SoundWalkRig.ui(() -> {
            ScrollView s = page(w);
            return new int[]{s.getChildAt(0).getHeight(), end(s.getChildAt(0)), s.getHeight()};
        });
    }

    private static ScrollView page(SoundWalkRig w) throws Exception {
        return (ScrollView) SoundWalkRig.get(SoundWalkRig.get(w.a, "objectDrawer"), "bodyScroll");
    }

    private static int end(View v) {
        if (!v.isShown()) return 0;
        if (!(v instanceof ViewGroup)) return v.getHeight();
        int far = 0;
        for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) {
            View c = ((ViewGroup) v).getChildAt(i);
            int e = end(c);
            if (e > 0) far = Math.max(far, c.getTop() + e);
        }
        return far;
    }

    /** The words of the page that show whole. */
    private static Set<String> words(SoundWalkRig w) throws Exception {
        return SoundWalkRig.ui(() -> {
            Set<String> s = new LinkedHashSet<>();
            gather(page(w), s);
            return s;
        });
    }

    private static void gather(View v, Set<String> into) {
        if (v instanceof TextView && ((TextView) v).length() > 0 && whole(v)) into.add(((TextView) v).getText().toString());
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) gather(((ViewGroup) v).getChildAt(i), into);
    }

    private static boolean whole(View v) {
        Rect r = new Rect();
        return v.isShown() && v.getGlobalVisibleRect(r) && r.width() >= v.getWidth() - 2 && r.height() >= v.getHeight() - 2;
    }

    /** In the drawer's upper lines: the same words stand elsewhere on the screen too. */
    private static boolean inHeader(View v) {
        int[] at = new int[2];
        v.getLocationOnScreen(at);
        return at[1] < 130 * v.getResources().getDisplayMetrics().density;
    }

    /** The bar over the timeline dragged down by a finger. */
    private static void pull(SoundWalkRig w, int by) throws Exception {
        Rect r = w.place(w.see("the timeline's bar", v -> v.getId() == R.id.timeline_grab_bar, 3000));
        Emu.shell("input swipe " + r.centerX() + " " + r.centerY() + " " + r.centerX() + " " + (r.centerY() + by + 24) + " 900");
        SystemClock.sleep(1500);
        Rect now = w.place(w.see("the timeline's bar", v -> v.getId() == R.id.timeline_grab_bar, 3000));
        w.say("INFO  the timeline's bar went from " + r.centerY() + " to " + now.centerY() + " (wanted " + by + " px)");
    }
}