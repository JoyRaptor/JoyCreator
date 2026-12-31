package cc.joycreator.avatar.emu;

import android.content.Intent;
import android.net.Uri;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.widget.EditText;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.vislab.room.VisLabActivity;

import org.junit.Assert;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;

import cc.joycreator.textlab.TextLabActivity;

/**
 * The first minutes in TitleScreen and MusicScape (12-23): the first words typed take the sample's place, your own keep
 * the cursor; another look keeps your words and asks nothing while only the words are new; a song goes to Studio under
 * its own name. Pictures: files/avatar-emu/first-words/*.png.
 */
// ("TitleScreen" in this class's name is what has the cloud run wait for a slow picture: avatar-emulator.yml marks such a class as being debugged.)
@RunWith(AndroidJUnit4.class)
public class TitleScreenFirstWordsAndSongTest extends EdgeChecks {

    /** A finger on the words box, left of its middle, through the window as a real touch goes. */
    private static void touch(EditText box) throws Exception {
        ui(() -> {
            int[] at = new int[2];
            box.getLocationInWindow(at);
            long t = SystemClock.uptimeMillis();
            float x = at[0] + box.getPaddingLeft() + 3, y = at[1] + box.getHeight() / 2f;
            for (int act : new int[]{MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP}) {
                MotionEvent e = MotionEvent.obtain(t, t + (act == MotionEvent.ACTION_UP ? 60 : 0), act, x, y, 0);
                box.getRootView().dispatchTouchEvent(e);
                e.recycle();
            }
            return null;
        });
        Emu.sleep(1500);
    }

    /** Letters as a keyboard puts them in: where the cursor is, over what is selected. */
    private static void type(EditText box, String s) throws Exception {
        ui(() -> box.getText().replace(Math.min(box.getSelectionStart(), box.getSelectionEnd()),
                Math.max(box.getSelectionStart(), box.getSelectionEnd()), s));
        Emu.sleep(800);
    }

    private static String words(TextLabActivity a) throws Exception { return ui(() -> String.valueOf(get(a, "words"))); }

    private static int windows() throws Exception {
        return ui(() -> android.view.inspector.WindowInspector.getGlobalWindowViews().size());
    }

    private static String name(TextLabActivity a) throws Exception {
        return ui(() -> String.valueOf(get(get(a, "editing"), "name")));
    }

    @Test
    public void firstWordsAndSong() throws Exception {
        out = Emu.dir("first-words");
        AvatarSendToStudioTest.chooseFolder(app, out, log);
        half();

        step("words", () -> {
            TextLabActivity a = open(TextLabActivity.class, new Intent());
            // (the cloud emulator draws the picture in software and the system closed the app over it; the words are what is asked here)
            if (emulator()) ui(() -> call(get(a, "stage"), "setHeld", true));
            until(60_000, () -> {
                try {
                    return ui(() -> get(a, "look") != null && get(a, "editing") != null);
                } catch (Exception e) {
                    return false;
                }
            });
            ui(() -> { call(get(a, "stage"), "setHeld", true); return null; });   // a still picture: moving, this emulator can miss a window's 5 s
            EditText box = (EditText) ui(() -> get(a, "wordsBox"));
            String sample = words(a);
            touch(box);
            type(box, "HELLO");
            check("HELLO".equals(words(a)), "1: the first words take the sample's place (" + sample + " -> " + words(a) + ")");
            shot("1-typed");

            String first = name(a);
            int open = windows();
            ui(() -> call(a, "askThenChoose", 1));
            Emu.sleep(2500);
            check(windows() <= open, "2: only the words are new: another look asks nothing");
            check(!first.equals(name(a)), "2: and the other look is on (" + first + " -> " + name(a) + ")");
            check("HELLO".equals(words(a)), "2: with the same words (" + words(a) + ")");
            shot("2-other-look");

            touch(box);
            type(box, "X");
            check("HELLOX".length() == words(a).length() && words(a).replace("X", "").equals("HELLO"),
                    "3: your own words stay when tapped again (" + words(a) + ")");

            ui(() -> {
                a.beginChange("TEST slider");
                a.knob("bevel", 0.31);
                a.settled();
                return null;
            });
            open = windows();
            String now = name(a);
            ui(() -> call(a, "askThenChoose", 2));
            Emu.sleep(2500);
            check(windows() > open && now.equals(name(a)), "4: a changed look still asks before another opens");
            shot("4-asks");
            ui(() -> {
                field(a.getClass(), "dirty").set(a, false);
                a.finish();
                return null;
            });
            Emu.sleep(1500);
        });

        step("song", () -> {
            File song = new File(out, "TEST my song.m4a");
            try (InputStream in = app.getAssets().open("vislab/demo/vislab_demo.m4a"); OutputStream o = new FileOutputStream(song)) {
                byte[] b = new byte[65536];
                for (int k; (k = in.read(b)) > 0; ) o.write(b, 0, k);
            }
            VisLabActivity a = open(VisLabActivity.class, new Intent());
            check("MusicScape demo song".equals(ui(() -> call(a, "songName"))), "5: the demo song keeps its name");
            ui(() -> call(a, "useSource", 2, Uri.fromFile(song)));
            Emu.sleep(3000);
            check("TEST my song".equals(ui(() -> call(a, "songName"))), "5: your song goes to Studio under its own name ("
                    + ui(() -> call(a, "songName")) + ")");
            ui(() -> { a.finish(); return null; });
        });
        Assert.assertFalse(log.toString(), log.toString().contains("FAIL"));
    }
}
