package com.fadcam.ui.faditor;

import android.app.Activity;
import android.view.View;

import com.fadcam.ui.dialogkit.JoyBanner;

/** Studio's "this is a large file, so it's linked": its button still opens Joybot, and it stays its ten seconds. */
public class LargeFileNoteTest {
    static int fails;

    static void check(String what, boolean ok) {
        if (!ok) fails++;
        System.out.println((ok ? "PASS  " : "FAIL  ") + what);
    }

    public static void main(String[] args) {
        View root = new View(), bot = new View();
        View[] there = {null};
        LargeFileNote.show(new Activity(), root, "This is a large file", () -> there[0]);
        check("it waits until \"Added\" has been read (one banner at a time)", JoyBanner.press == null && root.after >= JoyBanner.LONG_MS);
        root.later.run();
        check("it says its words", "This is a large file".contentEquals(JoyBanner.words));
        check("it stays ten seconds", JoyBanner.stays == 10_000L);
        check("its button is Ask Joybot", "Ask Joybot".contentEquals(JoyBanner.button));
        check("Joybot is not tapped by the banner itself", bot.taps == 0);
        there[0] = bot;                           // his button is looked for when it is wanted
        JoyBanner.press.run();
        check("the button taps Joybot", bot.taps == 1);
        JoyBanner.press.run();
        check("a second tap as it fades does not tap him again", bot.taps == 1);
        there[0] = null;
        LargeFileNote.show(new Activity(), root, "x", () -> there[0]);
        root.later.run();
        JoyBanner.press.run();
        check("no Joybot on the screen: nothing happens", bot.taps == 1);
        for (int how = 0; how < 2; how++) {
            Activity left = new Activity();
            JoyBanner.press = null;
            LargeFileNote.show(left, root, "x", () -> bot);
            left.finishing = how == 0;
            left.destroyed = how == 1;
            root.later.run();
            check("Studio " + (how == 0 ? "left" : "gone") + " before it is due: no banner", JoyBanner.press == null);
        }
        System.out.println(fails == 0 ? "LargeFileNoteTest: all passed" : "LargeFileNoteTest: " + fails + " FAILED");
        System.exit(fails == 0 ? 0 : 1);
    }
}
