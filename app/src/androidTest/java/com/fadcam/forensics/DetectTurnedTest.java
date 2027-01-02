package com.fadcam.forensics;

import static org.junit.Assert.assertEquals;

import android.content.Context;
import android.content.Intent;
import android.os.SystemClock;

import androidx.fragment.app.Fragment;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.fadcam.forensics.data.local.ForensicsDatabase;
import com.fadcam.forensics.ui.ForensicsGalleryFragment;
import com.fadcam.forensics.ui.ForensicsInsightsFragment;

import cc.joycreator.space.FilmsSpaceActivity;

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

    @Test public void theInsightsPage() { comesAndGoes(ForensicsInsightsFragment::new); }

    private static void comesAndGoes(Callable<Fragment> page) {
        Context c = InstrumentationRegistry.getInstrumentation().getTargetContext();
        AtomicInteger fell = new AtomicInteger();
        Thread.UncaughtExceptionHandler was = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((t, e) -> {
            android.util.Log.e("DetectTurned", "fell over in " + t.getName(), e);
            fell.incrementAndGet();
        });
        java.util.concurrent.Executor readers = ForensicsDatabase.getInstance(c).getQueryExecutor();
        // a page of the app that the intro and the folder question leave alone
        try (ActivityScenario<FilmsSpaceActivity> s = ActivityScenario.launch(new Intent(c, FilmsSpaceActivity.class))) {
            for (int i = 0; i < 6; i++) {
                Fragment[] now = new Fragment[1];
                // the list's own threads are kept busy, so the page goes while its read is surely still on
                for (int k = 0; k < 16; k++) readers.execute(() -> SystemClock.sleep(900));
                s.onActivity(a -> {
                    try {
                        now[0] = page.call();
                    } catch (Exception e) {
                        throw new IllegalStateException(e);
                    }
                    a.getSupportFragmentManager().beginTransaction().add(android.R.id.content, now[0]).commitNow();
                });
                SystemClock.sleep(150 + i * 50);
                s.onActivity(a -> a.getSupportFragmentManager().beginTransaction().remove(now[0]).commitNow());
            }
            SystemClock.sleep(6000);
        } finally {
            Thread.setDefaultUncaughtExceptionHandler(was);
        }
        assertEquals("times the app would have closed", 0, fell.get());
    }
}
