package com.fadcam.looks;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.project.ProjectStorage;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * STATE walk, a project that was only looked at (STU-opensaves). Opened, waited on for longer than Studio takes to save by itself,
 * and left by the button at the top: its file is byte for byte what it was, its time too, so another phone's copy is not taken for
 * the older one. A real change is still saved, and so is a project whose file is gone.
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkOnlyLookedTest {
    private StateWalkMaskHand h;
    private StateWalkEditHand e;

    private void walk(String group, Look.Body body) throws Exception {
        try (StateWalkMaskHand hand = new StateWalkMaskHand(group)) {
            h = hand;
            e = new StateWalkEditHand(h);
            body.run();
            h.end();
        }
    }

    private static File file(FaditorProject p) { return new File(new ProjectStorage(Look.app()).projectDir(p.getId()), "project.json"); }

    private static String text(File f) throws Exception { return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8); }

    private static long changed(String text) { return JsonParser.parseString(text).getAsJsonObject().get("lastModified").getAsLong(); }

    /** Saved by the test, not yet seen by Studio. */
    @SuppressWarnings("unchecked")
    private String save(FaditorProject p) throws Exception {
        if (!new ProjectStorage(Look.app()).save(p)) throw new AssertionError("the TEST project did not save");
        ((Collection<String>) Look.get(h, "made")).add(p.getId());
        return text(file(p));
    }

    private void open(FaditorProject p) throws Exception {
        Method m = StateWalkMaskHand.class.getDeclaredMethod("open", String.class);
        m.setAccessible(true);
        try { m.invoke(h, p.getId()); } catch (InvocationTargetException x) { throw new AssertionError("the project did not open: " + x.getCause(), x.getCause()); }
        Look.sleep(6000);   // Studio saves by itself 3 s after a change
    }

    private void leave() {
        h.look.tap(h.a.findViewById(R.id.btn_close));
        for (int i = 0; i < 60 && !h.a.isFinishing(); i++) Look.sleep(100);
        if (!h.a.isFinishing()) throw new AssertionError("the button at the top did not leave Studio");
        Look.sleep(3000);
    }

    /** What the two differ in, by its place in the file. */
    private static void differs(String at, JsonElement a, JsonElement b, List<String> out) {
        if (out.size() > 12 || a != null && a.equals(b)) return;
        if (a != null && b != null && a.isJsonObject() && b.isJsonObject()) {
            JsonObject x = a.getAsJsonObject(), y = b.getAsJsonObject();
            Set<String> keys = new LinkedHashSet<>(x.keySet());
            keys.addAll(y.keySet());
            for (String k : keys) differs(at + "/" + k, x.get(k), y.get(k), out);
        } else if (a != null && b != null && a.isJsonArray() && b.isJsonArray() && a.getAsJsonArray().size() == b.getAsJsonArray().size()) {
            for (int i = 0; i < a.getAsJsonArray().size(); i++) differs(at + "/" + i, a.getAsJsonArray().get(i), b.getAsJsonArray().get(i), out);
        } else {
            out.add(at + ": " + brief(a) + " became " + brief(b));
        }
    }

    private static String brief(JsonElement x) {
        String s = x == null ? "nothing" : x.isJsonArray() ? "a list of " + x.getAsJsonArray().size() : x.toString();
        return s.length() > 80 ? s.substring(0, 80) + "..." : s;
    }

    private void asItWas(String when, String was, FaditorProject p) throws Exception {
        String is = text(file(p));
        List<String> what = new ArrayList<>();
        differs("", JsonParser.parseString(was), JsonParser.parseString(is), what);
        h.look.info(when + ": " + (is.equals(was) ? "byte for byte as it was" : "written anew; " + what));
        if (!is.equals(was)) throw new AssertionError(when + " its file is not what it was: " + what);
    }

    private void onlyLooked(FaditorProject p) throws Exception {
        String was = save(p);
        h.look.step("open", () -> {
            open(p);
            h.look.shot("open");
            h.look.info(e.s.told());
            asItWas("open for 12 s", was, p);
        });
        h.look.step("left", () -> {
            leave();
            asItWas("left again", was, p);
        });
        h.look.step("a-second-look", () -> {
            open(p);
            leave();
            asItWas("looked at twice", was, p);
        });
    }

    @Test public void aTitlePastTheFilm() throws Exception {
        walk("walk-looked-title", () -> {
            FaditorProject p = StateWalkShapeHand.films("looked title", "B2000");
            StateWalkMaskHand.picture(p, "late", StateWalkMaskHand.YELLOW, 0.5f, 0.5f, 0.2f, 1, 1000, 4000);
            onlyLooked(p);
        });
    }

    @Test public void aSoundPastTheFilm() throws Exception {
        walk("walk-looked-sound", () -> {
            FaditorProject p = StateWalkShapeHand.films("looked sound", "B2000");
            AudioClip s = new AudioClip(StateWalkShapeHand.clip('A', 2000).getSourceUri(), 4000);
            s.setLabel("late");
            s.setLayerId("audio");
            s.setOffsetMs(500);
            p.getTimeline().addAudioClip(s, false);
            onlyLooked(p);
        });
    }

    @Test public void aFilmOnly() throws Exception {
        walk("walk-looked-film", () -> onlyLooked(StateWalkShapeHand.films("looked film", "A2000 B3000")));
    }

    /** The one looked at last stands first in the lists, as it did when a look renewed its time. */
    @Test public void itStandsFirst() throws Exception {
        walk("walk-looked-first", () -> {
            FaditorProject p = StateWalkShapeHand.films("looked first", "B2000");
            StateWalkMaskHand.picture(p, "late", StateWalkMaskHand.YELLOW, 0.5f, 0.5f, 0.2f, 1, 1000, 4000);
            String was = save(p);
            Look.sleep(50);
            FaditorProject newer = StateWalkShapeHand.films("made after it", "A2000");
            save(newer);
            h.look.step("before", () -> first(newer));
            h.look.step("looked-at", () -> {
                open(p);
                leave();
                asItWas("looked at", was, p);
                first(p);
            });
        });
    }

    private void first(FaditorProject p) {
        ProjectStorage.ProjectSummary s = new ProjectStorage(Look.app()).listProjects().get(0);
        h.look.info("first in the list: " + s.name);
        if (!s.id.equals(p.getId())) throw new AssertionError("first in the list is " + s.name + ", not " + p.getName());
    }
    /** What must still be saved: a change, and a project whose file went away while it was open. */
    @Test public void aChangeIsSaved() throws Exception {
        walk("walk-looked-changed", () -> {
            FaditorProject p = StateWalkShapeHand.films("looked changed", "A2000 B3000");
            StateWalkMaskHand.picture(p, "late", StateWalkMaskHand.YELLOW, 0.5f, 0.5f, 0.2f, 1, 1000, 7000);
            String was = save(p);
            open(p);
            h.look.step("a-change", () -> {
                h.playhead(1000);
                e.s.tool(R.id.tool_split);
                leave();
                String is = text(file(p));
                int clips = JsonParser.parseString(is).getAsJsonObject().getAsJsonObject("timeline").getAsJsonArray("clips").size();
                h.look.info("after the cut: " + clips + " clips in the file, newer by " + (changed(is) - changed(was)) + " ms");
                if (clips != 4 || changed(is) <= changed(was)) throw new AssertionError("the cut is not in the file: " + clips + " clips, newer by " + (changed(is) - changed(was)) + " ms");
            });
            h.look.step("the-file-is-gone", () -> {
                open(p);
                File f = file(p);
                if (!f.delete()) throw new AssertionError("the test could not take the file away");
                leave();
                if (!f.isFile()) throw new AssertionError("left without a file: the project is not saved");
                h.look.info("written again, " + f.length() + " bytes");
            });
        });
    }
}
