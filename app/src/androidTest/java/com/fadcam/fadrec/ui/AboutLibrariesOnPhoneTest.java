package com.fadcam.fadrec.ui;

import static com.fadcam.fadrec.ui.HoverRig.byId;
import static com.fadcam.fadrec.ui.HoverRig.main;
import static com.fadcam.fadrec.ui.HoverRig.shown;
import static com.fadcam.fadrec.ui.HoverRig.sleep;
import static com.fadcam.fadrec.ui.HoverRig.tap;
import static com.fadcam.fadrec.ui.HoverRig.until;
import static org.junit.Assert.assertTrue;

import android.graphics.Rect;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.recyclerview.widget.RecyclerView;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.ui.about.AboutJoyFragment;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;

/** About names FFmpeg and the libraries with it, and shows their licences. Which ones and which texts: AboutLibrariesTest on the PC. */
@RunWith(AndroidJUnit4.class)
public class AboutLibrariesOnPhoneTest extends CameraRoomCase {
    private static final String LAST = "THE SOFTWARE.";

    @After public void usualLetters() { HoverRig.shell("settings put system font_scale 1.0"); }

    @Test public void ffmpegIsNamedAndItsLicencesCanBeRead() { look("about_ffmpeg"); }

    /** Letters twice as big, the most any Android offers. */
    @Test public void withTheLargestLetters() {
        HoverRig.shell("settings put system font_scale 2.0");
        sleep(2500);
        look("about_ffmpeg_big");
    }

    private void look(String as) {
        room();
        main(() -> {
            AboutJoyFragment.open(activity());
            return null;
        });
        until("About", 8000, () -> shown(byId(R.id.aboutjoy_scroll)));
        sleep(1500);
        TextView words = saying(rig.app.getString(R.string.aboutjoy_ffmpeg)), row = saying(rig.app.getString(R.string.aboutjoy_ffmpeg_read));
        assertTrue("it is on the page", words != null && row != null);
        main(() -> {
            ScrollView page = (ScrollView) byId(R.id.aboutjoy_scroll);
            Rect r = new Rect(0, 0, words.getWidth(), words.getHeight());
            page.offsetDescendantRectToMyCoords(words, r);
            page.scrollTo(0, r.top - page.getHeight() / 5);
            return null;
        });
        sleep(1200);
        rig.shot(as);
        assertTrue("all its words can be read", HoverRig.whole(words) && words.getLayout().getEllipsisCount(words.getLineCount() - 1) == 0);

        // from the tap to the text, without the rests a test's finger takes
        long[] still = {0, SystemClock.uptimeMillis()};              // the longest the app stood still, its last sign of life
        Handler life = new Handler(Looper.getMainLooper());
        Runnable beat = new Runnable() {
            @Override public void run() {
                long now = SystemClock.uptimeMillis();
                still[0] = Math.max(still[0], now - still[1]);
                still[1] = now;
                life.postDelayed(this, 5);
            }
        };
        life.post(beat);
        long t = SystemClock.uptimeMillis();
        main(() -> ((View) row.getParent()).performClick());
        while (!main(() -> shown(first()) && first().getHeight() > 0) && SystemClock.uptimeMillis() - t < 15_000) sleep(5);
        long took = SystemClock.uptimeMillis() - t;
        long opening = main(() -> still[0]);
        sleep(3000);
        long longest = main(() -> {
            life.removeCallbacks(beat);
            return still[0];
        });
        Log.i("AvatarEmu", as + ": the licences were there after " + took + " ms; the app stood still for " + opening
                + " ms at most until then, " + longest + " ms at most while the rest came in");
        assertTrue("the licences are there after " + took + " ms", shown(first()));
        HoverRig.shell("input keyevent 4");
        until("back closes them", 5000, () -> first() == null);

        tap(row);
        until("a tap opens them too", 8000, () -> shown(first()));
        RecyclerView list = (RecyclerView) first().getParent();
        int[] had = {-1};
        until("all of it has come in", 20_000, () -> {
            int before = had[0];
            had[0] = main(() -> list.getAdapter().getItemCount());
            sleep(700);
            return before == had[0];
        });
        rig.shot(as + "_licences");
        assertTrue("most of it waits its turn: " + list.getChildCount(), list.getChildCount() < list.getAdapter().getItemCount() / 3);
        int top = main(() -> list.computeVerticalScrollOffset());
        Rect at = HoverRig.place(list);
        HoverRig.drag(at.centerX(), at.bottom - at.height() / 6f, at.centerX(), at.top + at.height() / 6f);
        sleep(900);
        assertTrue("a finger moves it", main(() -> list.computeVerticalScrollOffset()) > top);
        rig.shot(as + "_moved");
        main(() -> {
            list.scrollToPosition(list.getAdapter().getItemCount() - 1);
            return null;
        });
        sleep(600);
        main(() -> {
            list.scrollBy(0, 100_000);
            return null;
        });
        sleep(900);
        rig.shot(as + "_end");
        assertTrue("to its last words", find(x -> x.trim().endsWith(LAST)) != null);
        HoverRig.shell("input keyevent 4");
        until("and closed again", 5000, () -> !shown(list));
    }

    /** The older notices open the same way, to their last words. */
    @Test public void theOlderNoticesToo() throws Exception {
        room();
        main(() -> {
            AboutJoyFragment.open(activity());
            return null;
        });
        until("About", 8000, () -> shown(byId(R.id.aboutjoy_scroll)));
        sleep(1500);
        int[] rows = {R.string.aboutjoy_mediapipe_read, R.string.aboutjoy_deepfilternet_read, R.string.aboutjoy_localvqe_read};
        String[] files = {"mediapipe-models", "deepfilternet3", "localvqe"};
        for (int i = 0; i < rows.length; i++) {
            String[] lines;
            try (java.util.Scanner in = new java.util.Scanner(rig.app.getAssets().open("licenses/" + files[i] + ".txt"), "UTF-8")) {
                lines = in.useDelimiter("\\A").next().trim().split("\n");
            }
            String begins = lines[0], ends = lines[lines.length - 1].trim();
            TextView row = saying(rig.app.getString(rows[i]));
            main(() -> ((View) row.getParent()).performClick());
            until(files[i] + " is there", 8000, () -> find(x -> x.startsWith(begins)) != null);
            sleep(1200);
            rig.shot("about_" + files[i]);
            RecyclerView list = (RecyclerView) find(x -> x.startsWith(begins)).getParent();
            main(() -> {
                list.scrollToPosition(list.getAdapter().getItemCount() - 1);
                return null;
            });
            sleep(600);
            assertTrue(files[i] + " to its last words", find(x -> x.trim().endsWith(ends)) != null);
            HoverRig.shell("input keyevent 4");
            until("and closed again", 5000, () -> !shown(list));
        }
    }

    /** The first piece of the licences. */
    private static TextView first() {
        TextView v = find(s -> s.startsWith("FFmpeg in Joy Creator"));
        return v != null && v.getParent() instanceof RecyclerView ? v : null;
    }

    private static TextView saying(String words) { return find(words::equals); }

    private static TextView find(java.util.function.Predicate<String> says) {
        return main(() -> {
            for (View w : HoverRig.windows()) {
                TextView v = find(w, says);
                if (v != null) return v;
            }
            return null;
        });
    }

    private static TextView find(View v, java.util.function.Predicate<String> says) {
        if (v instanceof TextView && says.test(((TextView) v).getText().toString())) return (TextView) v;
        for (int i = 0; v instanceof ViewGroup && i < ((ViewGroup) v).getChildCount(); i++) {
            TextView t = find(((ViewGroup) v).getChildAt(i), says);
            if (t != null) return t;
        }
        return null;
    }
}
