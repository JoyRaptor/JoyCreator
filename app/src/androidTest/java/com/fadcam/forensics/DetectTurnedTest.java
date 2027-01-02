package com.fadcam.forensics;

import static org.junit.Assert.assertEquals;

import android.content.Context;
import android.content.Intent;
import android.os.SystemClock;

import androidx.fragment.app.Fragment;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.fadcam.MainActivity;
import com.fadcam.forensics.ui.ForensicsEventsFragment;
import com.fadcam.forensics.ui.ForensicsGalleryFragment;
import com.fadcam.forensics.ui.ForensicsInsightsFragment;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Detect's pages are taken away while they still read their list, as when the phone is turned (1-1: the whole app closed). The
 * read used to be broken off in the middle, and what came of that got out of its thread.
 */
@RunWith(AndroidJUnit4.class)
public final class DetectTurnedTest {

    @Test public void thePicturesPage() { comesAndGoes(ForensicsGalleryFragment::new); }

    @Test public void theMomentsPage() { comesAndGoes(ForensicsEventsFragment::new); }

    @Test public void theInsightsPage() { comesAndGoes(ForensicsInsightsFragment::new); }

    private static void comesAndGoes(Callable<Fragment> page) {
        Context c = InstrumentationRegistry.getInstrumentation().getTargetContext();
        com.fadcam.SharedPreferencesManager prefs = com.fadcam.SharedPreferencesManager.getInstance(c);
        boolean intro = prefs.isShowOnboarding();
        prefs.sharedPreferences.edit().putBoolean(com.fadcam.Constants.FIRST_INSTALL_CHECKED_KEY, true).commit();
        prefs.setShowOnboarding(false);                          // or the intro takes the window's place
        AtomicInteger fell = new AtomicInteger();
        Thread.UncaughtExceptionHandler was = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((t, e) -> {
            android.util.Log.e("DetectTurned", "fell over in " + t.getName(), e);
            fell.incrementAndGet();
        });
        try (ActivityScenario<MainActivity> s = ActivityScenario.launch(new Intent(c, MainActivity.class))) {
            for (int i = 0; i < 24; i++) {
                Fragment[] now = new Fragment[1];
                s.onActivity(a -> {
                    try {
                        now[0] = page.call();
                    } catch (Exception e) {
                        throw new IllegalStateException(e);
                    }
                    a.getSupportFragmentManager().beginTransaction().add(android.R.id.content, now[0]).commitNow();
                });
                SystemClock.sleep(i * 3);
                s.onActivity(a -> a.getSupportFragmentManager().beginTransaction().remove(now[0]).commitNow());
            }
            SystemClock.sleep(3000);
        } finally {
            Thread.setDefaultUncaughtExceptionHandler(was);
            prefs.setShowOnboarding(intro);
        }
        assertEquals("times the app would have closed", 0, fell.get());
    }
}
