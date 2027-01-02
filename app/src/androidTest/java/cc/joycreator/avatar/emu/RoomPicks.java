package cc.joycreator.avatar.emu;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.view.View;
import android.widget.EditText;
import android.widget.TextView;

import androidx.fragment.app.Fragment;

import com.fadcam.Constants;
import com.fadcam.MainActivity;
import com.fadcam.R;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.ui.faditor.sprite.SpriteSheetEditorActivity;
import com.fadcam.vislab.room.VisLabActivity;

import org.junit.Assert;

import cc.joycreator.textlab.TextLabActivity;

/**
 * The owner's picks for Sprite Lab, MusicScape and TitleScreen (12-23): the three lobby boxes with a live example and two
 * buttons, and where each button goes; Sprite Lab's open tab says its name; TitleScreen's first view with every slider one
 * tap away and remembered; MusicScape's two buttons on the picture. Pictures: files/avatar-emu/room-picks-*.
 * A test class for each room (this emulator can lose one to the drawing of another).
 */
abstract class RoomPicks extends EdgeChecks {

    private static final int SPRITE = 2, MUSIC = 4, TITLE = 6;

    @org.junit.After public void theLobbyAsChosen() { com.fadcam.ui.lobby.comic.OldLobby.back(); }

    void lobbyBoxes() throws Exception {
        com.fadcam.ui.lobby.comic.OldLobby.open();
        out = Emu.dir("room-picks-lobby");
        SharedPreferencesManager.getInstance(app).sharedPreferences.edit()
                .putBoolean(Constants.FIRST_INSTALL_CHECKED_KEY, true).putBoolean(Constants.COMPLETED_ONBOARDING_KEY, true).commit();
        AvatarSendToStudioTest.chooseFolder(app, out, log);

        int[] ids = {SPRITE, MUSIC, TITLE};
        String[] names = {"sprite", "music", "title"}, quiet = {"Try this one", "Just watch", "Look around"},
                go = {"Pick a picture", "Use my song", "Type my words"};
        for (int k = 0; k < 3; k++) {
            final int at = k;
            step("box " + names[k], () -> {
                Fragment lobby = lobby(ids[at]);
                View root = ui(lobby::requireView);
                check(until(30_000, () -> shown(root, quiet[at]) != null), names[at] + ": the quiet button says " + quiet[at]);
                Emu.sleep(2500);
                shot(names[at]);
                TextView a = shown(root, quiet[at]), b = shown(root, go[at]);
                check(b != null, names[at] + ": the coloured button says " + go[at]);
                if (a == null || b == null) return;
                check(ui(() -> !lobby.requireView().findViewById(R.id.lobby_hero_new).isShown()), names[at] + ": no third button");
                View box = (View) ui(() -> get(lobby, "example"));
                View hero = ui(() -> lobby.requireView().findViewById(R.id.lobby_hero));
                int[] h = ui(() -> new int[]{box.getHeight(), hero.getHeight(), ((View) b.getParent()).getHeight()});
                check(h[0] == h[1] + h[2], names[at] + ": the picture goes on behind the buttons (" + h[0] + " = " + h[1] + " + " + h[2] + ")");
                check(ui(() -> left(a) < left(b) && a.getLayout().getEllipsisCount(0) == 0 && b.getLayout().getEllipsisCount(0) == 0
                        && left(b) + b.getWidth() <= root.getWidth()), names[at] + ": both buttons whole, side by side");
            });
        }

        step("doors", () -> {
            // the quiet ones, then the coloured ones
            press(SPRITE, "Try this one");
            SpriteSheetEditorActivity s = Emu.resumed(SpriteSheetEditorActivity.class, 60_000);
            check(until(60_000, () -> on(s, "labSection", "play")), "Try this one: the example lands in Play");
            Emu.sleep(2500);
            shot("try-this-one");
            ui(() -> { s.finish(); return null; });
            Emu.sleep(2500);
            Emu.shell("settings put secure show_ime_with_hard_keyboard 1");   // (this emulator has a keyboard plugged in)
            restShelf();
            press(TITLE, "Type my words");
            TextLabActivity t = Emu.resumed(TextLabActivity.class, 60_000);
            Emu.sleep(6000);
            EditText box = (EditText) ui(() -> get(t, "wordsBox"));
            check(ui(() -> box.hasFocus() && box.getSelectionEnd() == box.length() && box.getSelectionStart() == 0), "Type my words: the sample is ready to be typed over");
            check(keyboard(box), "Type my words: the keyboard is up");
            shot("type-my-words");
            ui(() -> { t.finish(); return null; });
            Emu.sleep(2500);
        });
        Assert.assertEquals(log.toString(), 0, fails);
    }

    void spriteTabs() throws Exception {
        out = Emu.dir("room-picks-sprite");
        AvatarSendToStudioTest.chooseFolder(app, out, log);

        step("sprite tabs", () -> {
            SpriteSheetEditorActivity s = open(SpriteSheetEditorActivity.class, new Intent()
                    .putExtra(SpriteSheetEditorActivity.EXTRA_NEW_PROJECT, true).putExtra("sprite_editor_example", "sprite_example/hopping.gif"));
            check(until(60_000, () -> on(s, "labSection", "play")), "tabs: the example is open in Play");
            Emu.sleep(2000);
            @SuppressWarnings("unchecked") java.util.Map<String, TextView> tabs = (java.util.Map<String, TextView>) ui(() -> get(s, "navBtns"));
            String[] keys = {"slice", "play", "clips", "out"}, words = {"Slice", "Play", "Clips", "Out"};
            for (int i = 0; i < 4; i++) {
                final int at = i;
                ui(() -> tabs.get(keys[at]).performClick());
                Emu.sleep(1200);
                shot("tab-" + keys[i]);
                String all = ui(() -> tabs.get("slice").getText() + "|" + tabs.get("play").getText() + "|" + tabs.get("clips").getText() + "|" + tabs.get("out").getText());
                check(all.replace("|", "").equals(words[i]), "tabs: only the open one says its name (" + all + ")");
                String tip = String.valueOf(ui(() -> tabs.get(keys[at]).getTooltipText()));
                check(tip.startsWith(words[i]), "tabs: held, it says what it is for (" + tip + ")");
                check(ui(() -> ((View) get(s, "nameField")).getWidth()) > 0, "tabs: the sheet's name keeps its place");
            }
            ui(() -> { s.finish(); return null; });
        });

        Assert.assertEquals(log.toString(), 0, fails);
    }

    void titleScreen() throws Exception {
        out = Emu.dir("room-picks-title");
        app.getSharedPreferences("textlab", Context.MODE_PRIVATE).edit().remove("simple").commit();
        AvatarSendToStudioTest.chooseFolder(app, out, log);
        if (emulator()) half();
        step("title", () -> {
            TextLabActivity a = titles();
            View panel = (View) ui(() -> get(a, "panel")), chips = (View) ui(() -> get(a, "chips"));
            check(ui(() -> !panel.isShown() && chips.isShown() && chips.getHeight() > a.getWindow().getDecorView().getHeight() / 4),
                    "title: it opens on the looks, no slider in sight");
            shot("title-first");
            int[] at = ui(() -> new int[]{((androidx.recyclerview.widget.RecyclerView) chips).getChildAt(0).getTop(), ((androidx.recyclerview.widget.RecyclerView) chips).getChildAt(1).getTop()});
            check(at[0] == at[1], "title: two looks side by side");
            View root = ui(() -> a.getWindow().getDecorView());
            for (String w : new String[]{"Use in Studio", "Share", "Adjust this look"}) check(shown(root, w) != null, "title: a button says " + w);
            TextView adjust = shown(root, "Adjust this look");
            ui(adjust::performClick);
            Emu.sleep(2000);
            check(ui(panel::isShown), "title: one tap brings the sliders");
            shot("title-sliders");
            check(ui(() -> chips.isShown() && chips.getHeight() < panel.getHeight()), "title: with the looks as a row above them");
            ui(() -> { field(a.getClass(), "dirty").set(a, false); a.finish(); return null; });
            Emu.sleep(2500);
            TextLabActivity b = titles();
            check(ui(() -> ((View) get(b, "panel")).isShown()), "title: left with the sliders open, it opens with them open");
            ui(() -> ((View) get(b, "looksBtn")).performClick());
            Emu.sleep(1500);
            check(ui(() -> !((View) get(b, "panel")).isShown()), "title: and one tap puts them away");
            EditText box = (EditText) ui(() -> get(b, "wordsBox"));
            check(ui(() -> ((View) get(b, "wordsNudge")).isShown()), "title: the sample word asks for yours");
            ui(() -> { box.requestFocus(); box.setText("HELLO"); box.clearFocus(); return null; });
            Emu.sleep(1500);
            check(ui(() -> !((View) get(b, "wordsNudge")).isShown()), "title: your own word does not");
            ui(() -> call(b, "askThenChoose", 3));
            Emu.sleep(3000);
            check("HELLO".equals(ui(() -> String.valueOf(get(b, "words")))), "title: another look keeps your word");
            Emu.sleep(emulator() ? 0 : 45_000);           // on a phone the pictures come; the emulator does without
            shot("title-mine");
            ui(() -> { field(b.getClass(), "dirty").set(b, false); b.finish(); return null; });
            Emu.sleep(2000);
        });
        step("typing", () -> {
            Emu.shell("settings put secure show_ime_with_hard_keyboard 1");
            TextLabActivity c = open(TextLabActivity.class, new Intent().putExtra("type", true));
            if (emulator()) try {
                ui(() -> { call(get(c, "stage"), "setHeld", true); return null; });
            } catch (Exception ignored) {
            }
            EditText box = (EditText) ui(() -> get(c, "wordsBox"));
            check(keyboard(box), "typing: the keyboard comes by itself");
            Emu.sleep(2500);
            check(ui(() -> box.hasFocus() && box.length() > 0 && box.getSelectionStart() == 0 && box.getSelectionEnd() == box.length()), "typing: over the look's own word");
            shot("title-typing");
            ui(() -> { box.getText().replace(0, box.length(), "MINE"); return null; });
            Emu.sleep(1500);
            check("MINE".equals(ui(() -> String.valueOf(get(c, "words")))), "typing: and it is yours");
            shot("title-typed");
            ui(() -> { field(c.getClass(), "dirty").set(c, false); c.finish(); return null; });
            Emu.sleep(1500);
        });

        Assert.assertEquals(log.toString(), 0, fails);
    }

    void onThePicture() throws Exception {
        out = Emu.dir("room-picks-music");
        AvatarSendToStudioTest.chooseFolder(app, out, log);
        if (emulator()) half();
        step("music", () -> {
            VisLabActivity v = open(VisLabActivity.class, new Intent());
            Emu.sleep(5000);
            still(v);
            View root = ui(() -> v.getWindow().getDecorView());
            TextView use = shown(root, "Use in Studio"), share = shown(root, "Share a video");
            check(use != null && share != null, "music: two buttons on the picture");
            shot("music");
            ui(share::performClick);
            Emu.sleep(2500);
            check(inAnyWindow("Make the video"), "music: Share a video asks what kind");
            shot("music-share");
            ui(() -> { v.shareVideo(); return null; });
            Emu.sleep(1500);
            int cards = ui(() -> android.view.inspector.WindowInspector.getGlobalWindowViews().size());
            check(cards == 2, "music: tapped twice, still one card (" + cards + " windows)");
            back();
            Emu.sleep(1000);
            ui(() -> { v.finish(); return null; });
        });

        step("which piece", () -> {
            Class<?> c = Class.forName("com.fadcam.vislab.room.ShareVideo");
            java.lang.reflect.Method piece = c.getDeclaredMethod("piece", int.class, boolean.class, double.class, long.class),
                    offered = c.getDeclaredMethod("offered", int.class, double.class);
            piece.setAccessible(true);
            offered.setAccessible(true);
            check(piece.invoke(null, 0, false, 5.0, 60_000L) == null, "piece: the whole song is no piece");
            check(piece.invoke(null, 15, true, 5.0, 12_000L) == null, "piece: a song shorter than the piece is all of it");
            check(java.util.Arrays.equals((long[]) piece.invoke(null, 15, false, 40.0, 60_000L), new long[]{0, 15_000}), "piece: from the beginning");
            check(java.util.Arrays.equals((long[]) piece.invoke(null, 15, true, 20.0, 60_000L), new long[]{20_000, 35_000}), "piece: from now");
            check(java.util.Arrays.equals((long[]) piece.invoke(null, 15, true, 58.0, 60_000L), new long[]{45_000, 60_000}), "piece: near the end it starts earlier, and is whole");
            check(!(boolean) offered.invoke(null, 1, 20.0) && (boolean) offered.invoke(null, 0, 20.0) && (boolean) offered.invoke(null, 3, 2.0), "piece: only lengths the song has, and always the whole song");
        });

        step("the film", () -> {
            // the export refuses a project with no clip at all ("The video wasn't made", Note 9, 12-23)
            java.io.File wav = new java.io.File(out, "TEST song.wav");
            MusicScapeFilmTest.song(wav, 2, new int[]{500});
            java.lang.reflect.Method film = Class.forName("com.fadcam.vislab.room.ShareVideo").getDeclaredMethod("film", Context.class,
                    com.fadcam.ui.faditor.model.AudioClip.class, String.class, String.class, String.class, int.class);
            film.setAccessible(true);
            for (String shape : new String[]{"9_16", "1_1", "16_9"}) {
                com.fadcam.ui.faditor.model.Timeline t = ((com.fadcam.ui.faditor.model.FaditorProject) film.invoke(null, app,
                        new com.fadcam.ui.faditor.model.AudioClip(android.net.Uri.fromFile(wav), 2000), "look", "Look", shape, 0xFF000000)).getTimeline();
                check(t.getClipCount() == 1 && t.getTotalDurationMs() == 2000, "film " + shape + ": something lies under the look, as long as the song ("
                        + t.getClipCount() + ", " + t.getTotalDurationMs() + " ms)");
                android.graphics.Bitmap b = android.graphics.BitmapFactory.decodeFile(t.getClip(0).getSourceUri().getPath());
                String[] wh = shape.split("_");
                check(Math.abs(b.getWidth() / (float) b.getHeight() - Float.parseFloat(wh[0]) / Float.parseFloat(wh[1])) < 0.02f, "film " + shape + ": in the film's shape");
            }
        });
        Assert.assertEquals(log.toString(), 0, fails);
    }

    // ---- small helpers -----------------------------------------------------------------------------

    TextLabActivity titles() {
        TextLabActivity a = open(TextLabActivity.class, new Intent());
        if (emulator()) try {
            ui(() -> { call(get(a, "stage"), "setHeld", true); return null; });
        } catch (Exception ignored) {
        }
        until(60_000, () -> {
            try {
                return ui(() -> get(a, "look") != null && get(a, "editing") != null);
            } catch (Exception e) {
                return false;
            }
        });
        Emu.sleep(3000);
        return a;
    }

    /** The lobby on this room. */
    Fragment lobby(int room) throws Exception {
        Activity up = Emu.resumed();
        MainActivity m = up instanceof MainActivity ? (MainActivity) up : open(MainActivity.class, new Intent());
        Fragment[] f = new Fragment[1];
        until(30_000, () -> {
            try {
                return ui(() -> {
                    for (Fragment x : m.getSupportFragmentManager().getFragments())
                        if (x.getClass().getSimpleName().equals("LobbyFragment") && x.getView() != null) f[0] = x;
                    return f[0] != null;
                });
            } catch (Exception e) {
                return false;
            }
        });
        Assert.assertNotNull("no lobby", f[0]);
        ui(() -> {
            // the dial, as a tap on the room's name turns it
            android.view.ViewGroup dial = (android.view.ViewGroup) get(f[0], "marquee");
            int at = (int) call(f[0], "indexOfRoom", room), per = ((java.util.List<?>) get(f[0], "rooms")).size();
            dial.getChildAt(per + at).performClick();
            return null;
        });
        until(20_000, () -> {
            try {
                return ui(() -> get(f[0], "active").equals(call(f[0], "indexOfRoom", room)));
            } catch (Exception e) {
                return false;
            }
        });
        Emu.sleep(2500);
        return f[0];
    }

    private void press(int room, String button) throws Exception {
        View root = ui(lobby(room)::requireView);
        until(30_000, () -> shown(root, button) != null);
        TextView b = shown(root, button);
        Assert.assertNotNull("no button " + button, b);
        ui(b::performClick);
        Emu.sleep(1500);
    }

    private static boolean keyboard(View v) {
        return until(60_000, () -> {                                              // (a slow emulator is still starting its keyboard after 20)
            try {
                return ui(() -> androidx.core.view.ViewCompat.getRootWindowInsets(v).isVisible(androidx.core.view.WindowInsetsCompat.Type.ime()));
            } catch (Exception e) {
                return false;
            }
        });
    }

    private static int left(View v) {
        int[] at = new int[2];
        v.getLocationInWindow(at);
        return at[0];
    }

    /** The words {@code says} on screen in {@code root}, or null. */
    static TextView shown(View root, String says) {
        try {
            return (TextView) ui(() -> find(root, v -> v instanceof TextView && v.isShown() && says.contentEquals(((TextView) v).getText())));
        } catch (Exception e) {
            return null;
        }
    }

    /** Read from the views: this room draws all the time, and Android's own reading of the screen waits for it to rest. */
    /** The cloud emulator draws the look in software and the whole system waits for it: it rests there, as under "Making your video". */
    static void still(VisLabActivity v) throws Exception {
        if (!emulator()) return;
        ui(() -> call(get(v, "sharing"), "rest", true));
        Emu.sleep(1500);
    }

    static boolean inAnyWindow(String says) throws Exception {
        for (View w : ui(android.view.inspector.WindowInspector::getGlobalWindowViews)) if (shown(w, says) != null) return true;
        return false;
    }

    private static boolean on(Object o, String name, String value) {
        try {
            return value.equals(ui(() -> get(o, name)));
        } catch (Exception e) {
            return false;
        }
    }
}
