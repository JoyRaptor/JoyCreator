package com.fadcam.forensics;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.Intent;

import androidx.fragment.app.Fragment;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.fadcam.forensics.ui.ForensicsGalleryFragment;
import com.fadcam.forensics.ui.ForensicsInsightsFragment;

import cc.joycreator.space.FilmsSpaceActivity;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.lang.reflect.Field;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Detect's pages are taken away while they work, as when the phone is turned. They used to break their own thread off; a read
 * of the list that had just begun then threw InterruptedException, which nobody catches, and the whole app closed (seen 1-1 in
 * cloud run 53224357460). That moment is a few microseconds long and cannot be hit on purpose, so what is held here is its
 * cause: work in the page's own thread is finished, never broken off.
 */
@RunWith(AndroidJUnit4.class)
public final class DetectTurnedTest {

    @Test public void thePicturesPage() throws Exception { goesWhileItWorks(new ForensicsGalleryFragment()); }

    @Test public void theInsightsPage() throws Exception { goesWhileItWorks(new ForensicsInsightsFragment()); }

    private static void goesWhileItWorks(Fragment page) throws Exception {
        Context c = InstrumentationRegistry.getInstrumentation().getTargetContext();
        Field own = page.getClass().getDeclaredField("executor");
        own.setAccessible(true);
        CountDownLatch began = new CountDownLatch(1), ended = new CountDownLatch(1);
        AtomicInteger brokenOff = new AtomicInteger();
        // a page of the app that the intro and the folder question leave alone
        try (ActivityScenario<FilmsSpaceActivity> s = ActivityScenario.launch(new Intent(c, FilmsSpaceActivity.class))) {
            s.onActivity(a -> {
                a.getSupportFragmentManager().beginTransaction().add(android.R.id.content, page).commitNow();
                try {
                    ((ExecutorService) own.get(page)).execute(() -> {       // after the page's own first read
                        began.countDown();
                        try {
                            Thread.sleep(3000);
                        } catch (InterruptedException e) {
                            brokenOff.incrementAndGet();
                        }
                        ended.countDown();
                    });
                } catch (IllegalAccessException e) {
                    throw new IllegalStateException(e);
                }
            });
            assertTrue("the page's thread came to the work", began.await(30, TimeUnit.SECONDS));
            s.onActivity(a -> a.getSupportFragmentManager().beginTransaction().remove(page).commitNow());
            assertTrue("the work ended", ended.await(30, TimeUnit.SECONDS));
        }
        assertEquals("times the page broke its own work off when it went", 0, brokenOff.get());
    }
}
