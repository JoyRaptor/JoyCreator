package com.fadcam.ui.library;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Build;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.fragment.app.FragmentActivity;
import androidx.recyclerview.widget.RecyclerView;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.fadcam.R;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.data.VideoIndexRepository;
import com.fadcam.ui.faditor.FaditorEditorActivity;
import com.fadcam.utils.RecordingStoragePaths;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.concurrent.atomic.AtomicReference;

/** Studio's film chooser: the person's films are there, a tap takes the one that was tapped, a missing film's namesake comes first. */
@RunWith(AndroidJUnit4.class)
public final class FilmSheetTest {
    private final Context app = InstrumentationRegistry.getInstrumentation().getTargetContext();
    private File beach, birthday;
    private FaditorEditorActivity studio;

    @Before public void films() throws Exception {
        File dir = RecordingStoragePaths.getInternalCategoryDir(app, RecordingStoragePaths.Category.SCREEN, true);
        beach = film(new File(dir, "TEST beach.mp4"), "clip/loud_middle.mp4");
        birthday = film(new File(dir, "TEST birthday.mp4"), "clip/bframes.mp4");
        assertTrue(beach.setLastModified(System.currentTimeMillis() - 3 * 86_400_000L));
        VideoIndexRepository all = VideoIndexRepository.getInstance(app);
        all.invalidateIndex();
        if (Build.HARDWARE.contains("ranchu") || Build.HARDWARE.contains("goldfish")) {
            // FFmpeg's code is for ARM and takes the emulator's app down with it: here the lengths are known beforehand
            for (cc.joycreator.takes.TakeFile v : all.getVideos(SharedPreferencesManager.getInstance(app))) {
                if (all.getCachedDuration(v.uri.toString()) <= 0) all.persistDurationToDb(v.uri.toString(), 6000);
            }
        }
        studio = (FaditorEditorActivity) InstrumentationRegistry.getInstrumentation().startActivitySync(
                new Intent(app, FaditorEditorActivity.class).putExtra(FaditorEditorActivity.EXTRA_START_BLANK_AUDIO, true)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        SystemClock.sleep(3000);
    }

    @After public void tidy() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync(studio::finish);
        beach.delete();
        birthday.delete();
        VideoIndexRepository.getInstance(app).invalidateIndex();
    }

    @Test public void aNewProject() throws Exception {
        Told told = new Told();
        FilmSheet s = show(FilmSheet.forNewProject(), told);
        assertNotNull(wait(s, app.getString(R.string.sound_door)));
        assertNotNull(wait(s, app.getString(R.string.template_source_row_title)));
        View card = wait(s, "TEST birthday");
        assertNotNull("the newest film", card);
        picture("new");
        tap(card);
        SystemClock.sleep(1000);
        assertEquals("the film that was tapped", Uri.fromFile(birthday), told.film);
        assertFalse("the sheet is gone", s.isAdded());
    }

    @Test public void aMissingFilmsNamesakeComesFirst() throws Exception {
        Told told = new Told();
        FilmSheet s = show(FilmSheet.toFind("test beach (2).mp4"), told);
        assertNotNull(wait(s, app.getString(R.string.film_sheet_same_name)));
        View first = null;
        for (int i = 0; i < 20 && first == null; i++, SystemClock.sleep(250)) first = firstCard(s);
        assertNotNull(first);
        picture("find");
        assertEquals("nothing here starts a project", null, find(s.requireView(), app.getString(R.string.sound_door)));
        tap(first);
        SystemClock.sleep(1000);
        assertEquals("the older film of that name, before the newer one", Uri.fromFile(beach), told.film);
    }

    @Test public void thePhonesOwnFiles() throws Exception {
        Told told = new Told();
        FilmSheet s = show(FilmSheet.toAdd("Add a film on top"), told);
        tap(wait(s, app.getString(R.string.faditor_browse_device)));
        SystemClock.sleep(500);
        assertTrue(told.phone);
    }

    @Test public void names() {
        assertTrue(FilmSheet.sameName("Beach.mp4", "beach (3).MP4"));
        assertTrue(FilmSheet.sameName("Beach copy.mp4", "Beach.mov"));
        assertFalse(FilmSheet.sameName("Beach 1.mp4", "Beach 2.mp4"));
    }

    private static final class Told implements FilmSheet.Chosen {
        volatile Uri film;
        volatile boolean phone;
        @Override public void film(Uri f) { film = f; }
        @Override public void fromThePhone() { phone = true; }
    }

    private FilmSheet show(FilmSheet s, Told told) {
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> s.tell(told).showNow(((FragmentActivity) studio).getSupportFragmentManager(), "test"));
        return s;
    }

    private void picture(String name) throws Exception {
        SystemClock.sleep(2500);
        File dir = new File(app.getFilesDir(), "motion-emu/film-sheet");        // where the cloud run looks for pictures
        dir.mkdirs();
        try (FileOutputStream out = new FileOutputStream(new File(dir, name + ".png"))) {
            InstrumentationRegistry.getInstrumentation().getUiAutomation().takeScreenshot().compress(Bitmap.CompressFormat.PNG, 100, out);
        }
    }

    private View wait(FilmSheet s, String words) {
        AtomicReference<View> got = new AtomicReference<>();
        for (int i = 0; i < 60 && got.get() == null; i++) {
            InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> { if (s.getView() != null) got.set(find(s.getView(), words)); });
            if (got.get() == null) SystemClock.sleep(250);
        }
        return got.get();
    }

    private static View firstCard(FilmSheet s) {
        AtomicReference<View> got = new AtomicReference<>();
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> got.set(card(s.requireView())));
        return got.get();
    }

    private static View card(View v) {
        if (v instanceof RecyclerView) {
            RecyclerView r = (RecyclerView) v;
            for (int at = 0; at < r.getAdapter().getItemCount(); at++) {
                RecyclerView.ViewHolder h = r.findViewHolderForAdapterPosition(at);
                if (h != null && h.itemView instanceof LibraryCardView) return h.itemView;
            }
            return null;
        }
        for (int i = 0; v instanceof ViewGroup && i < ((ViewGroup) v).getChildCount(); i++) {
            View found = card(((ViewGroup) v).getChildAt(i));
            if (found != null) return found;
        }
        return null;
    }

    private static void tap(View v) {
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
            View w = v;
            while (!w.hasOnClickListeners()) w = (View) w.getParent();
            w.performClick();
        });
    }

    private static View find(View v, String words) {
        if (v instanceof TextView && words.contentEquals(((TextView) v).getText())) return v;
        for (int i = 0; v instanceof ViewGroup && i < ((ViewGroup) v).getChildCount(); i++) {
            View found = find(((ViewGroup) v).getChildAt(i), words);
            if (found != null) return found;
        }
        return null;
    }

    private File film(File f, String asset) throws Exception {
        try (InputStream in = InstrumentationRegistry.getInstrumentation().getContext().getAssets().open(asset); FileOutputStream out = new FileOutputStream(f)) {
            byte[] b = new byte[65536];
            for (int n; (n = in.read(b)) > 0; ) out.write(b, 0, n);
        }
        return f;
    }
}
