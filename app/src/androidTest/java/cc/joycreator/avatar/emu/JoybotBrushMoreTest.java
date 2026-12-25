package cc.joycreator.avatar.emu;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.ai.AIChatState;
import com.fadcam.ui.faditor.ai.actions.AppActions;
import com.fadcam.ui.faditor.ai.joybot.his.AppUndo;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Assert;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import cc.joycreator.joybrush.android.JoyBrushActivity;
import cc.joycreator.joybrush.android.JoybotHands;
import cc.joycreator.joybrush.android.chrome.BrushMarks;
import cc.joycreator.joybrush.android.library.DrawingLibrary;

/**
 * Joybot in JoyBrush (R-JB1 to R-JB8), in a TEST drawing of its own: each tool used as he uses it, looked at in the picture itself, then
 * taken back by a finger on the room's Undo (what is a step of the drawing) or on the button that names it in his chat. No AI is asked.
 */
@RunWith(AndroidJUnit4.class)
public class JoybotBrushMoreTest extends JoybotRoomChecks {
    private static final String TITLE = "TEST reach";
    private final Set<String> drawings = new HashSet<>();

    @After
    public void onlyOurOwn() {
        for (DrawingLibrary.Drawing d : DrawingLibrary.list(app)) if (!drawings.contains(d.file) && d.name.startsWith(TITLE)) DrawingLibrary.delete(app, d.file);
    }

    private static JSONObject with(Object... pairs) throws Exception {
        JSONObject o = new JSONObject();
        for (int i = 0; i < pairs.length; i += 2) o.put((String) pairs[i], pairs[i + 1]);
        return o;
    }

    private static JSONObject lines(String... l) throws Exception {
        JSONArray a = new JSONArray();
        for (String x : l) a.put(x);
        return new JSONObject().put("lines", a);
    }

    // ── looking ──

    private static String words() throws Exception { return JoybotHands.describe().replaceAll("(?m)^(In hand|Undo|Redo).*$", ""); }

    private Bitmap picture() throws Exception {
        byte[] png = JoybotHands.picture("all", false).getPng();
        return BitmapFactory.decodeByteArray(png, 0, png.length);
    }

    /** The colour at x, y percent of the page. */
    private static int at(Bitmap b, double x, double y) { return b.getPixel((int) (x / 100 * (b.getWidth() - 1)), (int) (y / 100 * (b.getHeight() - 1))); }

    private static boolean near(int c, int want, int by) {
        return Color.alpha(c) > 240 && Math.abs(Color.red(c) - Color.red(want)) <= by && Math.abs(Color.green(c) - Color.green(want)) <= by
                && Math.abs(Color.blue(c) - Color.blue(want)) <= by;
    }

    private static String hex(int c) { return String.format("#%08X", c); }

    private static boolean same(Bitmap a, Bitmap b) { return a.getWidth() == b.getWidth() && a.getHeight() == b.getHeight() && a.sameAs(b); }

    interface So { boolean ok() throws Exception; }

    /** One tool, looked at; then the person's finger on JoyBrush's Undo, and the drawing is as before; Redo leaves it done. */
    private void paints(String tool, JSONObject args, String step, So so) throws Exception {
        Bitmap was = picture();
        String wasWords = words();
        String r = he(tool, args);
        Emu.sleep(900);
        check(!r.startsWith("Error") && so.ok(), tool + " " + args + " is done (" + r + ")");
        if (r.startsWith("Error")) return;
        String his = nextStep(false);
        check(his != null && his.contains(step), tool + ": the step is called “" + step + "” (" + his + ")");
        Bitmap now = picture();
        press(JoybotBrushMoreTest::undoButton);
        Emu.sleep(1200);
        check(same(was, picture()) && wasWords.equals(words()), tool + " " + args + ": a finger on Undo puts it back" + (wasWords.equals(words()) ? "" : "\nwas " + wasWords + "\nis " + words()));
        r = he("joybrush_undo", with("redo", true));
        Emu.sleep(900);
        check(same(now, picture()) && so.ok(), tool + ": and Redo does it again (" + r + ")");
    }

    private String nextStep(boolean redo) throws Exception {
        JoybotHands.NextStep n = JoybotHands.nextStep(redo);
        return n == null ? null : n.words;
    }

    private static View undoButton(Activity a) { return byDesc(a.getWindow().getDecorView(), d -> d.startsWith("Undo")); }

    interface Find { View in(Activity a) throws Exception; }

    private void press(Find f) throws Exception {
        until(10_000, () -> Emu.resumed() instanceof JoyBrushActivity);
        Activity a = Emu.resumed();
        View v = ui(() -> f.in(a));
        check(v != null, "the button is there");
        if (v == null) return;
        until(10_000, v::hasWindowFocus);
        int[] at = new int[2];
        ui(() -> { v.getLocationOnScreen(at); return null; });
        long t = SystemClock.uptimeMillis();
        Emu.touch(t, t, MotionEvent.ACTION_DOWN, at[0] + v.getWidth() / 2f, at[1] + v.getHeight() / 2f);
        Emu.sleep(60);
        Emu.touch(t, SystemClock.uptimeMillis(), MotionEvent.ACTION_UP, at[0] + v.getWidth() / 2f, at[1] + v.getHeight() / 2f);
    }

    /** What isn't a step of the drawing: done, looked at, and taken back by a finger on the button that names it in his chat. */
    private void there(String tool, String undo, So so, Object... args) throws Exception {
        String r = he(tool, with(args));
        check(!r.startsWith("Error") && so.ok(), tool + " " + with(args) + " is done (" + r + ")");
        if (r.startsWith("Error")) { AppUndo.takeWaiting(); return; }
        press("JOYBRUSH", "Undo Joybot's " + undo);
        inJoyBrush();
        check(!so.ok(), "and “Undo Joybot's " + undo + "” takes it back");
    }

    private void inJoyBrush() {
        until(20_000, () -> { try { return Emu.resumed() instanceof JoyBrushActivity && !JoybotHands.describe().isEmpty(); } catch (Exception e) { return false; } });
        Emu.sleep(700);
    }

    /** Asked first, and done only on the person's yes. */
    private void asks(String tool, JSONObject args, String words) throws Exception {
        String was = words();
        String q = he(tool, args);
        check(q.startsWith("Error") && q.contains(words) && was.equals(words()), tool + " " + args + ": he asks first (" + q + ")");
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("exactly this and stop: \"(.*?)\" If they").matcher(q);
        AIChatState.liveReplyBefore = m.find() ? m.group(1) : q;
        AIChatState.liveAsk = "yes";
        args.put("confirmed", true);
    }

    private void end() {
        android.util.Log.i(Emu.TAG, fails == 0 ? "all checks passed" : fails + " checks failed");
        Assert.assertEquals(log.toString(), 0, fails);
    }

    private void open(String dir) throws Exception {
        out = Emu.dir(dir);
        AvatarSendToStudioTest.chooseFolder(app, out, new StringBuilder());
        half();
        AppUndo.takeWaiting();
        for (DrawingLibrary.Drawing d : DrawingLibrary.list(app)) drawings.add(d.file);
        String r = he("joybrush_new_drawing", with("name", TITLE, "width", 800, "height", 600));
        check(!r.startsWith("Error"), "a new drawing (" + r + ")");
        check(until(120_000, () -> { try { return Emu.resumed() instanceof JoyBrushActivity && words().contains(TITLE); } catch (Exception e) { return false; } }), "JoyBrush opens with it");
        Emu.sleep(3000);
        Bitmap b = picture();
        check(b.getWidth() == 800 && b.getHeight() == 600, "its page is 800 by 600 (" + b.getWidth() + "x" + b.getHeight() + ")\n" + words());
    }

    // ── the tests ──

    @Test
    public void paintAndLayers() throws Exception {
        open("joybot-brush-paint");
        he("joybrush_layers", lines("add Low", "add Top"));
        Emu.sleep(1000);
        step("fill the page", () -> paints("joybrush_paint", lines("layer Low", "fill page #3366CC"), "", () -> near(at(picture(), 50, 50), 0xFF3366CC, 2)));
        step("gradient", () -> {
            paints("joybrush_paint", lines("layer Top", "gradient page #FF0000 #0000FF from 0,50 to 100,50"), "", () -> {
                Bitmap b = picture();
                return Color.red(at(b, 5, 50)) > 220 && Color.blue(at(b, 95, 50)) > 220 && Color.red(at(b, 95, 50)) < 40;
            });
            press(JoybotBrushMoreTest::undoButton);
            Emu.sleep(1000);
        });
        step("a piece deleted, only after asking", () -> {
            he("joybrush_paint", lines("layer Top", "fill page #00AA00"));
            JSONObject cut = lines("layer Top", "box 0,0 50,100", "delete");
            asks("joybrush_paint", cut, "Delete the picked paint?");
            paints("joybrush_paint", cut, "", () -> near(at(picture(), 25, 50), 0xFF3366CC, 2) && near(at(picture(), 75, 50), 0xFF00AA00, 2));
        });
        shot("half");
        step("the bucket in one shape", () -> {
            paints("joybrush_paint", lines("layer Top", "fill 25,50 #FFCC00"), "", () -> near(at(picture(), 25, 50), 0xFFFFCC00, 2) && near(at(picture(), 75, 50), 0xFF00AA00, 2));
            press(JoybotBrushMoreTest::undoButton);
            Emu.sleep(1000);
        });
        step("moved", () -> paints("joybrush_paint", lines("layer Top", "all", "move 10,0"), "", () -> near(at(picture(), 55, 50), 0xFF3366CC, 2) && near(at(picture(), 65, 50), 0xFF00AA00, 2)));
        step("turned", () -> paints("joybrush_paint", lines("layer Top", "box 60,10 20,20", "rotate 45"), "", () -> near(at(picture(), 61, 11), 0xFF3366CC, 40)));
        step("adjusted", () -> paints("joybrush_paint", lines("layer Top", "all", "adjust hue 120"), "", () -> near(at(picture(), 80, 80), 0xFF0000AA, 12)));
        step("nothing there", () -> {
            String was = words();
            he("joybrush_layers", lines("add Empty"));
            String r = he("joybrush_paint", lines("layer Empty", "all", "move 5,5"));
            check(r.startsWith("Error") && r.contains("no paint"), "no paint to pick up: he says so (" + r + ")");
            press(JoybotBrushMoreTest::undoButton);
            Emu.sleep(1000);
            check(was.replace("★", "").equals(words().replace("★", "")), "and nothing else happened");
        });
        shot("paint");

        step("blend", () -> paints("joybrush_layers", lines("blend Top to multiply"), "blending of Top", () -> words().contains("blends as multiply") && at(picture(), 80, 80) != 0xFF0000AA));
        step("clip", () -> paints("joybrush_layers", lines("clip Top"), "clipping Top", () -> words().contains("clipped to the layer below")));
        step("unclip", () -> paints("joybrush_layers", lines("unclip Top"), "", () -> !words().contains("clipped")));
        step("mask", () -> paints("joybrush_layers", lines("mask Top"), "mask", () -> words().contains("has a mask")));
        step("unmask", () -> paints("joybrush_layers", lines("unmask Top"), "", () -> !words().contains("has a mask")));
        step("clear, only after asking", () -> {
            JSONObject clear = lines("clear Top");
            asks("joybrush_layers", clear, "Empty layer Top?");
            paints("joybrush_layers", clear, "", () -> near(at(picture(), 80, 80), 0xFF3366CC, 2));
            press(JoybotBrushMoreTest::undoButton);
            Emu.sleep(1000);
        });
        step("merge, then go on", () -> {
            Bitmap was = picture();
            paints("joybrush_layers", lines("merge Top", "rename Low to Both"), "", () -> words().contains("Both") && !words().contains("Top"));
            check(near(at(picture(), 80, 80), at(was, 80, 80), 3), "the picture looks the same");
        });
        step("flatten", () -> {
            he("joybrush_layers", lines("add Ghost", "hide Ghost"));
            String r = he("joybrush_layers", lines("flatten"));
            check(r.startsWith("Error") && r.contains("hidden"), "with a hidden layer he asks which (" + r + ")");
            paints("joybrush_layers", lines("flatten drop hidden"), "", () -> !words().contains("Ghost") && !words().contains("Both —"));
        });
        shot("layers");
        end();
    }

    @Test
    public void framesBoardsWords() throws Exception {
        open("joybot-brush-boards");
        he("joybrush_paint", lines("fill page #FFFFFF"));
        String[] f = {
                "new animation Walk 400x300 at 10,10", "“Walk” (animation)",
        };
        step("an animation board", () -> paints("joybrush_boards", lines(f[0]), "board", () -> words().contains(f[1]) && words().contains("400×300 px at 10,10%")));
        step("frames", () -> paints("joybrush_frames", lines("add blank", "add blank"), "", () -> words().contains("3 frames")));
        step("speed", () -> paints("joybrush_frames", lines("speed 8"), "", () -> words().contains("8 fps") || words().contains("8 frames a second")));
        step("hold", () -> paints("joybrush_frames", lines("hold 1 3"), "frame timing", () -> words().contains("1 for 3")));
        step("tween", () -> paints("joybrush_frames", lines("tween 2 on"), "", () -> words().contains("2 for 2 (tween)")));
        step("the end", () -> paints("joybrush_frames", lines("end pingpong"), "", () -> words().contains("at its end: ")));
        step("order", () -> paints("joybrush_frames", lines("move 1 to 3"), "", () -> words().contains("3 for 3")));
        step("touch to play", () -> check(!he("joybrush_frames", lines("touch to play on")).startsWith("Error"), "touch to play"));
        step("play and stop", () -> {
            check(he("joybrush_frames", lines("play")).contains("Playing"), "it plays");
            Emu.sleep(1200);
            shot("plays");
            check(he("joybrush_frames", lines("stop")).contains("Stopped"), "it stops");
            check(he("joybrush_frames", lines("onion on")).contains("is on"), "onion skin on");
            check(he("joybrush_frames", lines("onion off")).contains("is off"), "onion skin off");
        });
        step("another, and joined", () -> {
            paints("joybrush_boards", lines("copy Walk"), "", () -> words().split("\\(animation\\)").length == 3);
            String[] name = {""};
            for (String l : words().split("\n")) if (l.contains("(animation)") && !l.contains("“Walk”")) name[0] = l.replaceAll("(?s).*“(.*?)”.*", "$1");
            paints("joybrush_boards", lines("join Walk with " + name[0]), "", () -> words().split("\\(animation\\)").length == 2);
        });
        step("a sprite board", () -> paints("joybrush_boards", lines("new sprite Sheet 128x64 grid 4x2 at 60,60"), "board", () -> words().contains("Sheet") && words().contains("4×2 cells")));
        step("its cells", () -> paints("joybrush_boards", lines("grid Sheet 2x2"), "", () -> words().contains("2×2 cells")));
        step("its name", () -> paints("joybrush_boards", lines("rename Sheet to Coins"), "", () -> words().contains("“Coins”")));
        step("its size", () -> paints("joybrush_boards", lines("size Coins to 64x64"), "", () -> words().contains("64×64 px")));
        step("its place", () -> paints("joybrush_boards", lines("place Coins at 5,70"), "moved", () -> words().contains("at 5,70%")));
        step("locked", () -> paints("joybrush_boards", lines("lock Coins"), "", () -> words().contains(", locked")));
        step("unlocked", () -> paints("joybrush_boards", lines("unlock Coins"), "", () -> !words().contains(", locked")));
        step("deleted, only after asking", () -> {
            JSONObject gone = lines("delete Coins");
            asks("joybrush_boards", gone, "the board “Coins”");
            paints("joybrush_boards", gone, "", () -> !words().contains("Coins"));
        });
        step("a tile", () -> {
            String r = he("joybrush_boards", lines("new tile Bricks 128x128"));
            check(!r.startsWith("Error") && words().contains("Bricks"), "a tile board (" + r + ")");
            check(!he("joybrush_boards", lines("tile Bricks off")).startsWith("Error"), "and off again");
        });
        step("a document board", () -> {
            folder().writeAtomic("TEST notes.md", "# Hello\n\nA page.".getBytes("UTF-8"));
            folderDone();
            paints("joybrush_boards", lines("new document TEST notes at 50,5"), "", () -> words().contains("TEST notes"));
        });
        shot("boards");

        step("words", () -> {
            Bitmap was = picture();
            paints("joybrush_words", with("words", "Hello TEST", "font", "Serif", "color", "#AA0000", "size", 20, "x", 50, "y", 40), "",
                    () -> words().contains("words “Hello TEST”") && !same(was, picture()));
            shot("words");
            paints("joybrush_words", with("do", "change", "words", "Bye"), "words", () -> words().contains("words “Bye”"));
            paints("joybrush_words", with("do", "flatten"), "", () -> !words().contains("words “"));
        });
        step("words in a look", () -> {
            paints("joybrush_words", with("words", "NEON", "look", "Neon Sign", "size", 25), "", () -> words().contains("words “NEON”"));
            shot("look");
            String r = he("joybrush_words", with("words", "X", "look", "no such look"));
            check(r.startsWith("Error") && r.contains("no such look"), "a look that isn't there (" + r + ")");
        });

        step("exports", () -> {
            for (String[] e : new String[][]{{"png", ".png"}, {"webp", ".webp"}, {"svg", ".svg"}, {"psd", ".psd"}, {"ora", ".ora"}, {"gif", ".gif"}}) {
                Set<String> was = new HashSet<>(all(e[1]));
                String r = he("joybrush_export", e[0].equals("gif") ? with("format", "gif", "board", "Walk") : with("format", e[0], "whole", true));
                check(!r.startsWith("Error"), "export " + e[0] + " (" + r + ")");
                boolean came = until(60_000, () -> { try { return !was.containsAll(all(e[1])); } catch (Exception x) { return false; } });
                if (!came) shot("export-" + e[0]);
                check(came, "a " + e[1] + " is in the Joy Creator folder " + all(e[1]));
                inJoyBrush();
            }
            String r = he("joybrush_export", with("format", "docx"));
            check(r.startsWith("Error") && r.contains("png"), "a format there isn't (" + r + ")");
        });
        end();
    }

    private List<String> all(String ending) throws Exception {
        folderDone();
        List<String> out = new ArrayList<>();
        for (String s : files("", ending)) out.add(s);
        return out;
    }

    @Test
    public void brushesColoursAndNew() throws Exception {
        open("joybot-brush-care");
        List<String> brushes = new ArrayList<>();
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("There are: (.*)|Brushes: (.*)\\.").matcher(he("joybrush_brush", with("brush", "no such brush")));
        if (m.find()) for (String s : (m.group(1) == null ? m.group(2) : m.group(1)).split(", ")) brushes.add(s);
        check(brushes.size() > 3, "brushes to choose from " + brushes);
        String first = brushes.get(0);
        he("joybrush_brush", with("brush", first));
        step("tuned, by name", () -> {
            String was = he("joybrush_brush_knobs", new JSONObject());
            java.util.regex.Matcher k = java.util.regex.Pattern.compile("(?m)^\\W*([\\w.]+): .* = (\\d+)%").matcher(was);
            check(k.find(), "it has sliders (" + was + ")");
            String line = k.group(1) + " " + (Integer.parseInt(k.group(2)) > 50 ? 20 : 80);
            there("joybrush_tune_brush", "tuning of “" + first + "”", () -> !he("joybrush_brush_knobs", new JSONObject()).equals(was), "settings", new JSONArray().put(line));
            he("joybrush_tune_brush", with("settings", new JSONArray().put(line)));
            AppUndo.takeWaiting();
            there("joybrush_brush_care", "reset of “" + first + "”", () -> he("joybrush_brush_knobs", new JSONObject()).equals(was), "say", "reset");
            he("joybrush_brush_care", with("say", "reset"));
            AppUndo.takeWaiting();
        });
        step("a star", () -> {
            Set<String> was = new HashSet<>(new BrushMarks(app).starred());
            there("joybrush_brush_care", "star on “" + first + "”", () -> !was.equals(new HashSet<>(new BrushMarks(app).starred())), "say", "star " + first);
        });
        Object canvas = get(Emu.resumed(), "canvas");
        step("smoothing", () -> there("joybrush_brush_care", "smoothing", () -> ui(() -> Math.abs(((Number) call(canvas, "getSmoothing")).floatValue() - 0.77f) < 0.001f
                && (Boolean) call(canvas, "getSmoothingFromUser")), "say", "smoothing 77"));
        step("editable lines", () -> {
            boolean done = false;
            for (int i = 0; i < brushes.size() && !done; i++) {
                he("joybrush_brush", with("brush", brushes.get(i)));
                boolean now = ui(() -> (Boolean) call(canvas, "getEditableLines"));
                String r = he("joybrush_brush_care", with("say", "editable lines " + (now ? "off" : "on")));
                AppUndo.takeWaiting();
                if (r.startsWith("Error")) continue;
                he("joybrush_brush_care", with("say", "editable lines " + (now ? "on" : "off")));
                AppUndo.takeWaiting();
                there("joybrush_brush_care", "editable lines", () -> ui(() -> (Boolean) call(canvas, "getEditableLines")) != now, "say", "editable lines " + (now ? "off" : "on"));
                done = true;
            }
            check(done, "a brush that can keep lines");
        });
        step("water", () -> {
            boolean done = false;
            for (int i = 0; i < brushes.size() && !done; i++) {
                he("joybrush_brush", with("brush", brushes.get(i)));
                if (he("joybrush_brush_care", with("say", "water refill")).startsWith("Error")) continue;
                String was = he("joybrush_brush_knobs", new JSONObject());
                String name = brushes.get(i);
                String r = he("joybrush_brush_care", with("say", "water dry"));
                AppUndo.takeWaiting();
                boolean dry = he("joybrush_brush_knobs", new JSONObject()).equals(was);
                there("joybrush_brush_care", "water in “" + name + "”", () -> !he("joybrush_brush_knobs", new JSONObject()).equals(was), "say", dry ? "water loaded" : "water dry");
                done = true;
            }
            check(done, "a brush with water");
        });
        step("colour sets", () -> {
            there("joybrush_colour_sets", "colour set “TEST autumn”", () -> sets().contains("TEST autumn: #B5442A #E0A040"), "say", "new TEST autumn #B5442A #E0A040");
            he("joybrush_colour_sets", with("say", "new TEST autumn #B5442A #E0A040"));
            AppUndo.takeWaiting();
            there("joybrush_colour_sets", "colour in “TEST autumn”", () -> sets().contains("#5A3A22"), "say", "add TEST autumn #5A3A22");
            there("joybrush_colour_sets", "missing colour in “TEST autumn”", () -> !sets().contains("#E0A040"), "say", "remove TEST autumn #E0A040");
            there("joybrush_colour_sets", "new name for “TEST autumn”", () -> sets().contains("TEST harvest"), "say", "rename TEST autumn to TEST harvest");
            JSONObject gone = with("say", "delete TEST autumn");
            asks("joybrush_colour_sets", gone, "to the Trash?");
            there("joybrush_colour_sets", "deleting “TEST autumn”", () -> !sets().contains("TEST autumn"), "say", "delete TEST autumn", "confirmed", true);
            AIChatState.liveReplyBefore = "Move the colour set “TEST autumn” to the Trash?";
            AIChatState.liveAsk = "yes";
            he("joybrush_colour_sets", gone);
            AppUndo.takeWaiting();
        });
        step("the new drawing goes too", () -> {
            String r = he("joybrush_new_drawing", with("name", TITLE + " two", "width", 300, "height", 200));
            check(until(60_000, () -> { try { return words().contains(TITLE + " two"); } catch (Exception e) { return false; } }), "a second one opens (" + r + ")");
            Emu.sleep(2500);
            back();
            Emu.sleep(2500);
            press("LOBBY", "Undo Joybot's drawing “" + TITLE + " two”");
            boolean still = false;
            for (DrawingLibrary.Drawing d : DrawingLibrary.list(app)) still |= d.name.equals(TITLE + " two");
            check(!still, "and a finger on its Undo puts it in the Trash");
        });
        end();
    }

    private String sets() { return AppActions.execute(app, null, "joybrush_colour_sets", new JSONObject()); }
}
