package cc.joycreator.intro;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.graphics.Bitmap;
import android.view.View;
import android.view.ViewGroup;

import androidx.lifecycle.Lifecycle;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.viewpager2.widget.ViewPager2;

import com.fadcam.R;
import com.fadcam.SharedPreferencesManager;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;

/** The first two pages: forth, back with the phone's own Back, the AI card put away, and in, never to be asked again. */
@RunWith(AndroidJUnit4.class)
public class IntroTest {

    private SharedPreferencesManager prefs;
    private boolean before;

    @Before public void start() {
        Context c = InstrumentationRegistry.getInstrumentation().getTargetContext();
        prefs = SharedPreferencesManager.getInstance(c);
        before = prefs.isShowOnboarding();
        prefs.setShowOnboarding(true);
    }

    @After public void end() {
        prefs.setShowOnboarding(before);
    }

    @Test public void thereAndBackAndIn() throws Exception {
        try (ActivityScenario<IntroScreen> s = ActivityScenario.launch(IntroScreen.class)) {
            page(s, 0);
            shot("intro_1");
            touch(s, R.id.welcome_start);
            page(s, 1);
            shot("intro_2");
            s.onActivity(a -> {
                assertTrue("the way in is on the page", inside(a, R.id.intro_enter));
                View bar = a.findViewById(R.id.intro_bar), enter = a.findViewById(R.id.intro_enter);
                int[] b = new int[2], e = new int[2];
                bar.getLocationInWindow(b);
                enter.getLocationInWindow(e);
                assertTrue("the arrows do not cover the way in", e[1] + enter.getHeight() <= b[1]);
            });
            s.onActivity(a -> a.getOnBackPressedDispatcher().onBackPressed());
            page(s, 0);
            s.recreate();
            page(s, 0);
            touch(s, R.id.welcome_start);
            page(s, 1);
            tap(s, R.id.intro_ai_later);
            s.onActivity(a -> assertEquals(View.GONE, a.findViewById(R.id.intro_ai_card).getVisibility()));
            assertTrue(prefs.isShowOnboarding());
            touch(s, R.id.intro_enter);
            for (int i = 0; i < 40 && prefs.isShowOnboarding(); i++) Thread.sleep(100);
            assertFalse("asked again next time", prefs.isShowOnboarding());
            for (int i = 0; i < 80 && s.getState() != Lifecycle.State.DESTROYED; i++) Thread.sleep(100);
            assertEquals(Lifecycle.State.DESTROYED, s.getState());
        }
    }

    /** For the eye: the lights and Joybot have come to rest by then. */
    private static void shot(String name) throws Exception {
        Thread.sleep(2500);
        File d = new File(InstrumentationRegistry.getInstrumentation().getTargetContext().getFilesDir(), "avatar-emu/intro");
        d.mkdirs();
        try (FileOutputStream o = new FileOutputStream(new File(d, name + ".png"))) {
            InstrumentationRegistry.getInstrumentation().getUiAutomation().takeScreenshot().compress(Bitmap.CompressFormat.PNG, 100, o);
        }
    }

    /** A finger near the button's right end: a page that is away must not lie over it, unseen. */
    private static void touch(ActivityScenario<IntroScreen> s, int id) throws Exception {
        int[] at = new int[2];
        s.onActivity(a -> {
            View v = a.findViewById(id);
            v.getLocationOnScreen(at);
            at[0] += v.getWidth() * 9 / 10;
            at[1] += v.getHeight() / 2;
        });
        InstrumentationRegistry.getInstrumentation().getUiAutomation().executeShellCommand("input tap " + at[0] + " " + at[1]).close();
    }

    private static void tap(ActivityScenario<IntroScreen> s, int id) {
        s.onActivity(a -> assertTrue(a.findViewById(id).performClick()));
    }

    private static boolean inside(IntroScreen a, int id) {
        View v = a.findViewById(id), all = a.getWindow().getDecorView();
        int[] at = new int[2];
        v.getLocationInWindow(at);
        return at[1] >= 0 && at[1] + v.getHeight() <= all.getHeight();
    }

    private static void page(ActivityScenario<IntroScreen> s, int want) throws Exception {
        int[] at = {-1};
        for (int i = 0; i < 50; i++) {
            s.onActivity(a -> {
                ViewPager2 p = pager((ViewGroup) a.findViewById(android.R.id.content));
                at[0] = p.getScrollState() == ViewPager2.SCROLL_STATE_IDLE && p.isLaidOut() ? p.getCurrentItem() : -1;
            });
            if (at[0] == want) {
                s.onActivity(a -> {
                    assertEquals("the first page is there", want == 0, a.findViewById(R.id.welcome_start).isShown());
                    View enter = a.findViewById(R.id.intro_enter);
                    assertEquals("the second page is there", want == 1, enter != null && enter.isShown());
                });
                return;
            }
            Thread.sleep(100);
        }
        assertEquals("the page shown", want, at[0]);
    }

    private static ViewPager2 pager(ViewGroup g) {
        for (int i = 0; i < g.getChildCount(); i++) {
            View v = g.getChildAt(i);
            if (v instanceof ViewPager2) return (ViewPager2) v;
            ViewPager2 in = v instanceof ViewGroup ? pager((ViewGroup) v) : null;
            if (in != null) return in;
        }
        return null;
    }
}
