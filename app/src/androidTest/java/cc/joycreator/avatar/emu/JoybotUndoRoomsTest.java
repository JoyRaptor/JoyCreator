package cc.joycreator.avatar.emu;

import android.app.Activity;
import android.content.Intent;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.ai.AIChatState;
import com.fadcam.ui.faditor.ai.actions.AppActions;
import com.fadcam.vislab.room.VisLabActivity;
import com.fadcam.vislab.room.VisLabSession;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Assert;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.ArrayList;
import java.util.List;

import cc.joycreator.avatar.AvatarRoomActivity;
import cc.joycreator.avatar.file.CharacterDoc;
import cc.joycreator.avatar.file.Stack;
import cc.joycreator.textlab.TextLabActivity;

/**
 * "Undo that" said to Joybot in the real MusicScape, TitleScreen, Avatar Studio, JoyBrush and Story Board, through the same door the chat
 * uses ({@link AppActions#execute}). A change of Joybot's goes at once and is named. A change the person made themselves is
 * named and asked about; it goes only on their yes, in a later message, and only that one (owner's rule, 12-23). And Avatar
 * Studio's "in front or behind": Joybot's moves leave the character exactly as the room's own four chips do.
 *
 * <p>Every check logs a PASS or FAIL line; older code fails the asking.</p>
 */
@RunWith(AndroidJUnit4.class)
public class JoybotUndoRoomsTest extends EdgeChecks {
    private int asked;

    /** One request of the person's: their words, what Joybot said just before, and the tool he calls. */
    private String say(String words, String before, String tool, JSONObject args) {
        AIChatState.liveWriteRequest = "test-" + (++asked);
        return again(words, before, tool, args);
    }

    /** The same request still going on. */
    private String again(String words, String before, String tool, JSONObject args) {
        AIChatState.liveAsk = words;
        AIChatState.liveReplyBefore = before;
        AIChatState.liveWriteLabel = "Joybot: " + words;
        String r = AppActions.execute(app, null, tool, args);
        android.util.Log.i(Emu.TAG, tool + " " + args + " -> " + r);
        Emu.sleep(700);
        return r;
    }

    @After
    public void nobodyIsTalking() {
        AIChatState.liveWriteRequest = "";
        AIChatState.liveWriteLabel = "Joybot";
        AIChatState.liveAsk = "";
        AIChatState.liveReplyBefore = "";
    }

    interface State { String of() throws Exception; }

    /**
     * The whole rule in one room. {@code joybot} makes one change of his (its words are {@code his}), {@code person} makes one
     * by the room's own hands, and the room calls it {@code theirs}.
     */
    private void rule(String room, String undo, State state, Step joybot, String his, Step person, String theirs) throws Exception {
        String start = state.of();
        try { joybot.run(); } catch (Throwable t) { throw new Exception(t); }
        String mine = state.of();
        check(!mine.equals(start), room + ": Joybot's change changes something");
        String r = say("undo that", "Done.", undo, new JSONObject());
        check(state.of().equals(start), room + ": his own change goes at once (" + r + ")");
        check(r.contains("Joybot") && r.contains(his), room + ": and he names it as his: " + his + " (" + r + ")");
        r = say("redo", "", undo, new JSONObject().put("redo", true));
        check(state.of().equals(mine), room + ": redo puts it back (" + r + ")" + (state.of().equals(mine) ? "" : " was " + mine + " now " + state.of()));

        try { person.run(); } catch (Throwable t) { throw new Exception(t); }
        String both = state.of();
        check(!both.equals(mine), room + ": the person's own change changes something");
        String q = say("ok undo that", "Shall I undo something?", undo, new JSONObject());
        check(state.of().equals(both), room + ": the person's own change stays (" + q + ")");
        check(q.contains(theirs) && q.contains("yours") && q.contains("Take it back?"), room + ": he says what it is and asks (" + q + ")");
        r = again("ok undo that", "Shall I undo something?", undo, new JSONObject());
        check(state.of().equals(both), room + ": trying again in the same breath takes nothing (" + r + ")");
        r = say("no, leave it", q, undo, new JSONObject());
        check(state.of().equals(both), room + ": a no takes nothing (" + r + ")");

        // the person goes on working after he asked: a yes was for the change he named, not for this one
        q = say("undo that", "", undo, new JSONObject());
        try { person.run(); } catch (Throwable t) { throw new Exception(t); }
        String more = state.of();
        r = say("yes", q, undo, new JSONObject());
        check(state.of().equals(more), room + ": a yes to the change before takes nothing newer (" + r + ")");
        r = say("yes", r, undo, new JSONObject());
        check(state.of().equals(both), room + ": the yes to this one takes it, and only it (" + r + ")");

        // the card's "Take it back"
        q = say("undo that", "", undo, new JSONObject());
        try {
            Class.forName("com.fadcam.ui.faditor.ai.joybot.his.UndoAsk").getMethod("agree").invoke(null);
        } catch (ClassNotFoundException e) {
            check(false, room + ": there is no card to press");
        }
        r = again("undo that", "", undo, new JSONObject());
        check(state.of().equals(mine), room + ": \"Take it back\" on the card takes it (" + r + ")");
        r = say("undo that", "", undo, new JSONObject());
        check(state.of().equals(start), room + ": and under it is Joybot's again, with no question (" + r + ")");
    }

    private static JSONObject lines(String key, String... lines) throws Exception {
        JSONArray a = new JSONArray();
        for (String l : lines) a.put(l);
        return new JSONObject().put(key, a);
    }

    private void end() {
        android.util.Log.i(Emu.TAG, fails == 0 ? "all checks passed" : fails + " checks failed");
        Assert.assertEquals("checks that failed (see the FAIL lines)", 0, fails);
    }

    @Test
    public void musicScape() throws Exception {
        out = Emu.dir("joybot-undo-music");
        half();
        VisLabActivity a = open(VisLabActivity.class, new Intent());
        VisLabSession s = ui(() -> VisLabSession.get(app));
        check(until(240_000, () -> { try { return ui(s::isLoaded); } catch (Exception e) { return false; } }), "MusicScape has read its looks");
        Emu.sleep(2500);
        step("MusicScape", () -> {
            final int[] n = {0};
            rule("MusicScape", "vislab_undo", () -> ui(() -> a.scene().json().toString()),
                    () -> say("make it green", "", "vislab_change", lines("changes", "look.background = #00FF00")), "make it green",
                    () -> ui(() -> {
                        a.beginEdit("Height");
                        a.scene().json().addProperty("description", "TEST " + (++n[0]));
                        a.edited();
                        return null;
                    }), "Height");
        });
        shot("after");
        end();
    }

    @Test
    public void titleScreen() throws Exception {
        out = Emu.dir("joybot-undo-title");
        half();
        TextLabActivity a = open(TextLabActivity.class, new Intent());
        check(until(120_000, () -> { try { return ui(() -> get(a, "look") != null); } catch (Exception e) { return false; } }), "TitleScreen shows a look");
        Emu.sleep(2000);
        step("TitleScreen", () -> {
            final int[] n = {0};
            rule("TitleScreen", "textlab_undo", () -> ui(() -> get(a, "look") + "|" + get(a, "words")),
                    () -> say("write hello", "", "textlab_change", lines("changes", "words = HELLO")), "write hello",
                    () -> ui(() -> {   // what a slider does: begins, moves, settles
                        call(a, "beginChange", "Glow");
                        call(a, "knob", "testGlow", (Object) (0.1 * ++n[0]));
                        call(a, "settled");
                        return null;
                    }), "Glow");
            // a request that changed nothing leaves no step of his for the person's next change to hide under
            String was = ui(() -> String.valueOf(get(a, "look")));
            say("no such thing", "", "textlab_change", lines("changes", "nosuchslider = 3"));
            ui(() -> { call(a, "beginChange", "Edge"); call(a, "knob", "testEdge", (Object) 0.4); call(a, "settled"); return null; });
            String r = say("undo that", "", "textlab_undo", new JSONObject());
            check(!ui(() -> String.valueOf(get(a, "look"))).equals(was) && r.contains("Edge"),
                    "TitleScreen: the person's change after a refused request of Joybot's is still the person's (" + r + ")");
        });
        shot("after");
        end();
    }

    private static String tree(AvatarRoomActivity a) throws Exception {
        return ui(() -> {
            JSONObject all = ((CharacterDoc) get(a, "character")).json, o = new JSONObject();
            for (java.util.Iterator<String> it = all.keys(); it.hasNext(); ) {
                String k = it.next();
                if (!"pictures".equals(k)) o.put(k, all.get(k));
            }
            return o.toString();
        });
    }

    private static CharacterDoc.Node node(AvatarRoomActivity a, String id) throws Exception {
        return ui(() -> ((CharacterDoc) get(a, "character")).find(id));
    }

    @Test
    public void avatarStudio() throws Exception {
        out = Emu.dir("joybot-undo-avatar");
        half();
        AvatarRoomActivity a = open(AvatarRoomActivity.class, new Intent());
        check(until(120_000, () -> { try { return ui(() -> get(a, "character") != null && !a.drawOrder().isEmpty()); } catch (Exception e) { return false; } }),
                "Avatar Studio shows a character");
        Emu.sleep(2000);

        // layers a person can name: two different ones, shown now
        List<String> ids = new ArrayList<>(), names = new ArrayList<>();
        List<Boolean> whole = new ArrayList<>();
        ui(() -> {
            CharacterDoc doc = (CharacterDoc) get(a, "character");
            List<String> drawn = a.drawOrder();
            doc.walk((n, d, p) -> {
                if (p == null || n.name.isEmpty() || n.hidden || names.contains(n.name)) return;
                try {
                    if (call(a, "byName", n.name) == null || !((CharacterDoc.Node) call(a, "byName", n.name)).id.equals(n.id)) return;
                    Stack.Read r = Stack.read(doc.json, drawn, n.id);
                    if (r == null || r.mine(n.json) < 0) return;
                    ids.add(n.id);
                    names.add(n.name);
                    whole.add(r.whole);
                } catch (Exception e) {
                    android.util.Log.w(Emu.TAG, "layer " + n.name, e);
                }
            });
            return null;
        });
        check(ids.size() >= 2 && whole.contains(true), "the character has layers to name (" + names + ", whole " + whole + ")");

        step("Avatar Studio", () -> rule("Avatar Studio", "avatar_undo", () -> tree(a),
                () -> say("hide it", "", "avatar_layer_visible", new JSONObject().put("layer", names.get(0)).put("shown", false)), names.get(0),
                () -> { CharacterDoc.Node n = node(a, ids.get(1)); ui(() -> { a.eye(n); return null; }); }, names.get(1)));

        // in front or behind: as the four chips under Arrange do it (PartsView's own steps, on the same character)
        step("in front or behind", () -> {
            int i = whole.indexOf(true);
            String id = ids.get(i), name = names.get(i), start = tree(a);
            String[] hows = {"back one", "forward one", "very back", "very front"};
            for (String how : hows) {
                final int by = how.equals("back one") ? -1 : 1;
                final String z = how.equals("very back") ? "back" : "front";
                ui(() -> {
                    a.stackEdit("TEST", id, (ch, pid, n, d) -> {
                        if (how.startsWith("very")) Stack.setZ(ch, pid, n, new JSONObject().put("how", z));
                        else Stack.step(ch, pid, d, n, by);
                    });
                    return null;
                });
                Emu.sleep(500);
                String chip = tree(a);
                boolean moved = !chip.equals(start);
                if (moved) ui(() -> { call(get(a, "edit"), "undo"); return null; });
                Emu.sleep(500);
                check(tree(a).equals(start), name + ": back as it was before " + how);
                String r = say("move it", "", "avatar_layer_stack", new JSONObject().put("layer", name).put("how", how));
                check(tree(a).equals(chip), name + " " + how + ": Joybot leaves it as the chip does (" + r + ")");
                check(moved ? r.contains("Moved") : r.contains("already"), name + " " + how + ": and says so (" + r + ")");
                if (moved) {
                    r = say("undo that", "", "avatar_undo", new JSONObject());
                    check(tree(a).equals(start) && r.contains(how), name + " " + how + ": \"undo that\" takes it back by name (" + r + ")");
                }
            }
            // a layer that is one piece of a part, and one that has no part word
            for (int k = 0, done = 0; k < ids.size() && done < 2; k++) {
                if (whole.get(k)) continue;
                done++;
                for (String how : new String[]{"forward one", "back one"}) {
                    String was = tree(a);
                    String r = say("move it", "", "avatar_layer_stack", new JSONObject().put("layer", names.get(k)).put("how", how));
                    boolean moved = !tree(a).equals(was);
                    check(moved == r.contains("Moved"), names.get(k) + " " + how + ": he says what happened (" + r + ")");
                    if (moved) say("undo that", "", "avatar_undo", new JSONObject());
                    check(tree(a).equals(was), names.get(k) + " " + how + ": and it goes back");
                }
            }
        });
        shot("after");
        end();
    }

    @Test
    public void joyBrush() throws Exception {
        out = Emu.dir("joybot-undo-brush");
        Activity a = open(cc.joycreator.joybrush.android.JoyBrushActivity.class, new Intent());
        check(until(120_000, () -> { try { hands(); return true; } catch (Exception e) { return false; } }), "JoyBrush has a drawing open");
        Emu.sleep(4000);
        shot("open");
        Object canvas = get(a, "canvas");
        step("JoyBrush", () -> rule("JoyBrush", "joybrush_undo", JoybotUndoRoomsTest::hands,
                () -> say("add a layer", "", "joybrush_layers", lines("lines", "add Hair")), "new layer Hair",
                () -> { ui(() -> call(canvas, "addLayer")); Emu.sleep(1500); }, "new layer"));
        // his guides carry no mark in the drawing's history: once he has set some, an older step can't be called theirs for certain
        step("JoyBrush guides", () -> {
            String was = hands();
            say("a mandala", "", "joybrush_guides", lines("lines", "radial 8"));
            check(!hands().equals(was), "JoyBrush: Joybot sets a guide");
            String r = say("undo that", "", "joybrush_undo", new JSONObject());
            check(hands().equals(was) && r.contains("Joybot's change") && r.contains("guides"), "JoyBrush: his guide goes at once, by name (" + r + ")");
            ui(() -> call(canvas, "addLayer"));
            Emu.sleep(1500);
            String theirs = hands();
            r = say("undo that", "", "joybrush_undo", new JSONObject());
            check(hands().equals(theirs) && r.contains("new layer") && r.contains("can't be sure") && !r.contains("yours, not mine"),
                    "JoyBrush: after that he names a step and says he can't be sure whose it is (" + r + ")");
        });
        shot("after");
        end();
    }

    /** The open drawing in words, without what is no step: the brush in hand, the layer picked, whether there is an Undo. */
    private static String hands() throws Exception {
        return cc.joycreator.joybrush.android.JoybotHands.describe().replaceAll("(?m)^(In hand|Undo ).*$", "").replaceAll("[★•\\s]+", " ");
    }

    @Test
    public void storyBoard() throws Exception {
        out = Emu.dir("joybot-undo-board");
        AvatarSendToStudioTest.chooseFolder(app, out, log);
        Activity a = open(com.fadcam.ui.library.StoryBoardActivity.class, new Intent());
        Emu.sleep(2500);
        folderDone();
        say("a new board", "", "storyboard_new", new JSONObject().put("name", "TEST undo"));
        folderDone();
        // without the number the next card gets: Undo leaves that one on purpose, so no new card is taken for one taken off
        step("Story Board", () -> rule("Story Board", "storyboard_undo",
                () -> ui(() -> new String((byte[]) call(get(a, "board"), "toBytes"))).replaceFirst("\"next\":\\d+,", ""),
                () -> say("note the music", "", "storyboard_note", new JSONObject().put("words", "music comes in")), "ote",
                () -> ui(() -> { call(a, "rename", "TEST board " + System.nanoTime()); return null; }), "TEST board"));
        end();
    }
}
