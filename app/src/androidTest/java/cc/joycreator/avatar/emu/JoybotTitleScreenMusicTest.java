package cc.joycreator.avatar.emu;

import android.content.Intent;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.ai.AIChatState;
import com.fadcam.ui.faditor.ai.AiService;
import com.fadcam.ui.faditor.ai.joybot.his.AppUndo;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.project.ProjectStorage;
import com.fadcam.vislab.room.VisLabActivity;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Assert;
import org.junit.FixMethodOrder;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.MethodSorters;

import java.io.File;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.Callable;

import cc.joycreator.textlab.TextLabActivity;
import cc.joycreator.textlab.TextLabHands;

/**
 * Joybot in TitleScreen and MusicScape (R-TS1, R-TS2, R-MS1, R-MS2): each thing done by his own tool with the room open, then a
 * finger on the button that names it in his chat, and everything must be as before. No AI is asked.
 * Its name says TitleScreen because the cloud run has Android wait for the slow software drawing only where a name says
 * TitleScreen or MusicScape. How long a room took to close stands in the log ({@link Emu#closing}).
 */
@RunWith(AndroidJUnit4.class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)     // the light room first: an emulator that chokes on MusicScape has done the other one
public class JoybotTitleScreenMusicTest extends JoybotRoomChecks {
    private final Set<String> before = new HashSet<>();
    private ProjectStorage storage;

    private final java.util.List<AppUndo.Change> part = new java.util.ArrayList<>();

    @After
    public void noProjects() {
        for (AppUndo.Change c : part) c.undo();
        if (storage == null) return;
        for (ProjectStorage.ProjectSummary p : storage.listProjects()) if (!before.contains(p.id)) storage.delete(p.id);
    }

    private void start(String dir) throws Exception {
        out = Emu.dir(dir);
        AiService.standIn("");
        AppUndo.takeWaiting();
        AvatarSendToStudioTest.chooseFolder(app, out, new StringBuilder());
        half();
        storage = new ProjectStorage(app);
        for (ProjectStorage.ProjectSummary p : storage.listProjects()) before.add(p.id);
    }

    private static JSONObject with(Object... pairs) throws Exception {
        JSONObject o = new JSONObject();
        for (int i = 0; i < pairs.length; i += 2) o.put((String) pairs[i], pairs[i + 1]);
        return o;
    }

    private static JSONArray list(String... s) { return new JSONArray(java.util.Arrays.asList(s)); }

    /** Does it; {@code so} must hold then, and not before nor after a finger on its Undo. */
    private void there(String room, String tool, String undo, Callable<Boolean> so, Object... args) throws Exception {
        check(!so.call(), tool + ": not so yet");
        String r = he(tool, with(args));
        check(!r.startsWith("Error") && so.call(), tool + " " + with(args) + " is done (" + r + ")");
        if (r.startsWith("Error")) { AppUndo.takeWaiting(); return; }
        press(room, "Undo Joybot's " + undo);
        until(8000, () -> {
            try { return !so.call(); } catch (Exception e) { return false; }
        });
        check(!so.call(), "Undo Joybot's " + undo + ": as before");
    }

    private boolean file(String rel) throws Exception {
        folderDone();
        return folder().fs.stat(rel) != null;
    }

    private FaditorProject made() {
        for (ProjectStorage.ProjectSummary p : storage.listProjects()) if (!before.contains(p.id)) return storage.load(p.id);
        return null;
    }

    private static String look() throws Exception { return String.valueOf(TextLabHands.onScreen()[0]); }

    @Test
    public void aTitleScreen() throws Exception {
        start("joybot-title");
        try (OnScreen<TextLabActivity> room = OnScreen.open(TextLabActivity.class, new Intent(app, TextLabActivity.class))) {
            Emu.sleep(6000);
            step("a look of their own", () -> {
                check(!he("textlab_pick_look", with("look", "Ember Fade")).startsWith("Error"), "a look with a burn is picked");
                String r = he("textlab_rename", with("name", "TEST no"));
                check(r.startsWith("Error") && r.contains("Save this one first"), "a built-in look has no name to change (" + r + ")");
                check(!he("textlab_save", with("as_new", "TEST glow")).startsWith("Error"), "it is saved as their own");
            });
            check(until(240_000, () -> { try { return TextLabHands.mine(false).name.equals("TEST glow"); } catch (Exception e) { return false; } }), "and it is the one on screen");
            // (the emulator draws the shelf's small pictures without a graphics chip, a minute and more each: the room answers in between)
            until(400_000, () -> { try { return TextLabHands.mine(false) != null; } catch (Exception busy) { return false; } });
            String rel = TextLabHands.mine(false).path, dir = rel.substring(0, rel.lastIndexOf('/') + 1), end = rel.substring(rel.indexOf('.', rel.lastIndexOf('/')));
            step("rename", () -> there("TEXTLAB", "textlab_rename", "new name for “TEST glow”", () -> file(dir + "TEST shine" + end) && !file(rel)
                    && TextLabHands.mine(false).name.equals("TEST shine"), "name", "TEST shine"));
            step("the light", () -> {
                there("TEXTLAB", "textlab_light", "light", () -> String.valueOf(get(room.it, "stillX")).equals("0.5"), "light", "still", "x", 0.5, "y", -0.25);
                String r = he("textlab_play", with("at", 0.5));
                check(r.contains("held at 50 %"), "the burn is held half way (" + r + ")");
                check(!he("textlab_play", with()).startsWith("Error") && AppUndo.takeWaiting().isEmpty(), "and played; it is only shown, so there is nothing to undo");
            });
            step("its letters and background", () -> {
                String was = look();
                String r = he("textlab_change", with("changes", list("background = bricks", "join letters = on", "drawing = off")));
                check(!look().equals(was) && look().contains("weld") && r.contains("Not understood: no drawing"), "changed, and he says what there was nothing of (" + r + ")");
                r = he("textlab_change", with("changes", list("background = own", "join letters = off")));
                check(r.contains("the look's own") && r.contains("apart"), "and back by words (" + r + ")");
                he("textlab_undo", with());
                he("textlab_undo", with());
                check(look().equals(was), "the room's Undo takes both back (" + was + " / " + look() + ")");
            });
            step("a picture of it", () -> {
                String[] at = {null};
                String r = he("textlab_export", with("as", "picture", "size", "small", "clear", true));
                if (r.startsWith("Saved: ")) at[0] = r.substring(7, r.length() - 1);
                check(at[0] != null && file(at[0]) && folder().fs.stat(at[0]).size > 2000, "the picture is in the folder (" + r + ")");
                press("TEXTLAB", "Undo Joybot's picture");
                check(at[0] == null || !file(at[0]), "and in the Trash after his Undo");
                r = he("textlab_export", with("as", "video", "clear", true));
                check(r.startsWith("Error") && r.contains("can't be see-through"), "a see-through video is refused (" + r + ")");
            });
            step("to Studio", () -> {
                there("TEXTLAB", "textlab_to_studio", "title “SUMMER” in “SUMMER”", () -> made() != null && made().getTimeline().getTextOverlays().size() == 1, "project", "new", "words", "SUMMER");
                FaditorProject p = new FaditorProject("TEST summer film");
                TextOverlayItem t = new TextOverlayItem("There already", -1, 0.5f, 0.3f, 0.1f, 0f);
                t.setTimeRange(0, 8000);
                p.getTimeline().addTextOverlay(t);
                storage.save(p);
                there("TEXTLAB", "textlab_to_studio", "title “SUMMER” in “TEST summer film”", () -> storage.load(p.getId()).getTimeline().getTextOverlays().size() == 2, "project", "summer film", "words", "SUMMER");
                check("There already".equals(storage.load(p.getId()).getTimeline().getTextOverlays().get(0).getText()), "what was in the project is still there");
                String r = he("textlab_to_studio", with("project", "no such film"));
                check(r.startsWith("Error") && r.contains("no project called"), "a project that isn't there (" + r + ")");
            });
            step("delete", () -> {
                String r = he("textlab_delete", with("sure", true));
                check(r.startsWith("Error") && r.contains("to Trash?") && file(rel), "never before they were asked (" + r + ")");
                there("TEXTLAB", "textlab_delete", "delete of “TEST glow”", () -> !file(rel), "sure", true);
            });
        }
        end();
    }

    @Test
    public void bMusicScape() throws Exception {
        start("joybot-music");
        try (OnScreen<VisLabActivity> room = OnScreen.open(VisLabActivity.class, new Intent(app, VisLabActivity.class).putExtra("vislab_still", true))) {
            Emu.sleep(6000);
            step("what plays", () -> {
                there("VISLAB", "vislab_play", "play", () -> Boolean.FALSE.equals(get(room.it, "paused")), "do", "play");
                String r = he("vislab_play", with("do", "pause"));
                check(r.startsWith("Error") && r.contains("already"), "paused already (" + r + ")");
                AIChatState.liveAsk = "make it dance";
                r = he("vislab_play", with("do", "microphone"));
                check(r.startsWith("Error") && r.contains("Only you"), "never the microphone unasked (" + r + ")");
            });
            step("parts", () -> {
                check(!he("vislab_pick_look", with("look", "Meltdown")).startsWith("Error"), "a look with a picture layer");
                there("VISLAB", "vislab_save_part", "part “TEST part”", () -> he("vislab_parts", with()).contains("TEST part"), "layer", "1", "name", "TEST part");
                he("vislab_save_part", with("layer", "1", "name", "TEST part"));
                part.addAll(AppUndo.takeWaiting());                   // taken back at the end: the next step still needs it
            });
            step("layers", () -> {
                String was = he("vislab_describe", with());
                String r = he("vislab_change", with("add_parts", list("TEST part", "2 from Smoke Words"), "copy_layers", list("1"),
                        "changes", list("2.title = SUMMER in Ember Fade".replace("2.", "3."))));
                String now = he("vislab_describe", with());
                check(!r.startsWith("Error") && !now.equals(was) && r.contains("shows “SUMMER” in Ember Fade") && r.contains("Copied"), "a part, a layer of another look, a copy, and a title in the picture layer (" + r + ")");
                r = he("vislab_change", with("changes", list("5.words = HAPPY BIRTHDAY")));
                check(r.contains("“HAPPY BIRTHDAY”, one word a beat"), "the words layer says their words (" + r + ")");
                r = he("vislab_change", with("changes", list("5.font = no such font")));
                check(r.startsWith("Error") && r.contains("Fonts: "), "and he knows the fonts (" + r + ")");
                he("vislab_undo", with());
                he("vislab_undo", with());
                check(he("vislab_describe", with()).equals(was), "the room's Undo takes both back");
            });
            step("to Studio", () -> there("VISLAB", "vislab_to_studio", "MusicScape look “Meltdown” in “Meltdown”", () -> made() != null
                    && made().getTimeline().getWaveformOverlays().size() == 1 && made().getTimeline().getAudioClips().size() == 1, "project", "new"));
        }
        end();
    }

    private void end() {
        android.util.Log.i(Emu.TAG, fails == 0 ? "all checks passed" : fails + " checks failed");
        Assert.assertEquals(log.toString(), 0, fails);
    }
}
