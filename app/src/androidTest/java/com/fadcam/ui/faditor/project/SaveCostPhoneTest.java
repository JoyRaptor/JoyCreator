package com.fadcam.ui.faditor.project;

import static org.junit.Assert.assertEquals;

import android.content.Context;
import android.net.Uri;
import android.os.Bundle;
import android.os.SystemClock;
import android.util.Log;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.fadcam.ui.faditor.keyframe.Easing;
import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.transcript.NamedTranscript;
import com.fadcam.ui.faditor.transcript.Transcript;
import com.fadcam.ui.faditor.transcript.TranscriptWord;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.Locale;

/**
 * STU-savecost: how long one edit holds the screen for its Undo copy and again for the save, on this phone, and which part of the
 * project costs it. Both are read on the main thread, as the editor does. The save holds it for the tree; the copy for the tree and
 * its text.
 *
 * <p>It measures and judges nothing but that the whole film was read: the times go to the log ("savecost ...") and the test's
 * output. The projects are made in memory. Nothing is saved, no project on the phone is opened.</p>
 *
 * <p>Left out, both small: the marks added to the copy, and the save's look at the date in the file it replaces.</p>
 */
@RunWith(AndroidJUnit4.class)
public class SaveCostPhoneTest {

    private static final int TIMES = 20;
    /** A drawn wave has 50 numbers a second (20 minutes: 60,000, see ProjectStorage). */
    private static final int WAVE_A_SECOND = 50;

    private ProjectStorage storage;
    private Method tree;

    @Test public void whatAnEditHolds() throws Exception {
        Context app = InstrumentationRegistry.getInstrumentation().getTargetContext();
        storage = new ProjectStorage(app);
        tree = ProjectStorage.class.getDeclaredMethod("treeForSave", FaditorProject.class);
        tree.setAccessible(true);

        // 54 minutes of talk in 301 pieces with 200 titles, and a short film of half a minute.
        int longS = 54 * 60, shortS = 30;
        measure("long film, all", film(301, 200, 9000, longS), 301);
        measure("long film, only its clips", film(301, 0, 0, 0), 301);
        measure("long film, only its titles", film(1, 200, 0, 0), 1);
        measure("long film, only its words", film(2, 0, 9000, 0), 2);
        measure("long film, only its sound's wave", film(1, 0, 0, longS), 1);
        measure("short film, all", film(5, 3, 80, shortS), 5);
        say("done");
    }

    private interface Read { Object now() throws Exception; }

    private void measure(String what, FaditorProject p, int clips) throws Exception {
        Object[] last = new Object[2];
        double[] save = times(() -> last[0] = tree.invoke(storage, p));
        double[] copy = times(() -> last[1] = storage.toCompactJson(p));
        String text = (String) last[1];
        assertEquals(what + ": clips in the save", clips, clipsIn((JsonObject) last[0]));
        assertEquals(what + ": clips in the Undo copy", clips, clipsIn(JsonParser.parseString(text).getAsJsonObject()));
        say(what + " | save (tree) " + told(save) + " | Undo copy (tree and text) " + told(copy) + " | " + text.length() + " letters");
    }

    private static int clipsIn(JsonObject project) {
        return project.getAsJsonObject("timeline").getAsJsonArray("clips").size();
    }

    /** Each reading is a turn of its own on the main thread. In the order they were made: the first is the cold one. */
    private static double[] times(Read r) throws Exception {
        double[] ms = new double[TIMES];
        Exception[] wrong = new Exception[1];
        for (int i = 0; i < TIMES && wrong[0] == null; i++) {
            final int n = i;
            InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
                long t0 = SystemClock.elapsedRealtimeNanos();
                try {
                    r.now();
                } catch (Exception e) {
                    wrong[0] = e;
                }
                ms[n] = (SystemClock.elapsedRealtimeNanos() - t0) / 1e6;
            });
            SystemClock.sleep(30);
        }
        if (wrong[0] != null) throw wrong[0];
        return ms;
    }

    private static String told(double[] ms) {
        double[] sorted = ms.clone();
        Arrays.sort(sorted);
        double middle = sorted[sorted.length / 2];
        return String.format(Locale.US, "first %.1f, middle %.1f, longest %.1f ms: %s",
                ms[0], middle, sorted[sorted.length - 1], felt(middle));
    }

    private static String felt(double ms) {
        return ms > 100 ? "A HITCH A PERSON FEELS (over 100)" : ms > 16 ? "a picture is missed (over 16)" : "not seen";
    }

    private static void say(String line) {
        Log.i("SaveCost", "savecost " + line);
        Bundle b = new Bundle();
        b.putString("savecost", line);
        InstrumentationRegistry.getInstrumentation().sendStatus(0, b);
    }

    /** All clips cut from one recording share its words, as in the editor; every fourth title moves. */
    private static FaditorProject film(int clips, int titles, int words, int waveSeconds) {
        FaditorProject p = new FaditorProject("TEST save cost");
        Uri source = Uri.parse("file:///sdcard/Movies/test-save-cost.mp4");
        long whole = 54 * 60_000L, piece = whole / clips;
        NamedTranscript talk = words == 0 ? null : talk(words, whole);
        for (int i = 0; i < clips; i++) {
            Clip c = new Clip("c" + i, source, i * piece, (i + 1) * piece, whole);
            if (talk != null) c.addTranscript(talk);
            p.getTimeline().addClip(c);
        }
        for (int i = 0; i < titles; i++) {
            TextOverlayItem t = new TextOverlayItem("What is said here, part " + i, 0xFFFFFFFF, 0.5f, 0.8f, 0.08f, 0f);
            if (i % 4 == 0) {
                for (int k = 0; k < 4; k++) t.getKeyframes().getOrCreate("x").put(k * 400L, 0.2f + k * 0.2f, Easing.LINEAR);
            }
            p.getTimeline().addTextOverlay(t);
        }
        if (waveSeconds > 0) {
            AudioClip sound = new AudioClip(source, waveSeconds * 1000L);
            int[] wave = new int[waveSeconds * WAVE_A_SECOND];
            for (int i = 0; i < wave.length; i++) wave[i] = (i * 37) % 100;
            sound.setWaveform(wave);
            p.getTimeline().addAudioClip(sound);
        }
        return p;
    }

    private static NamedTranscript talk(int words, long wholeMs) {
        String[] said = {"the", "picture", "moves", "because", "we", "drew", "it", "by", "hand", "yesterday."};
        Transcript t = new Transcript();
        long each = wholeMs / words;
        for (int i = 0; i < words; i++) {
            t.words.add(new TranscriptWord(said[i % said.length], i * each, i * each + each * 3 / 4, i % 50 == 0));
        }
        return new NamedTranscript("v1", "Words", "vosk", t);
    }
}
