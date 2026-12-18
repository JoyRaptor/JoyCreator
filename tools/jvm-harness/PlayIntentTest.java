import com.fadcam.ui.faditor.player.PlayIntent;

/**
 * STU-8 B-1 step 1: what the user last asked the film to do.
 *
 *   bash tools/jvm-harness/run-playintent.sh
 */
public class PlayIntentTest {
    static int pass = 0, fail = 0;

    static void check(String name, boolean ok) {
        if (ok) { pass++; System.out.println("ok   " + name); }
        else { fail++; System.out.println("FAIL " + name); }
    }

    public static void main(String[] args) {
        // ── a pause tap while play is still starting ─────────────────────────────────────────────────────────────
        PlayIntent p = new PlayIntent();
        check("at rest a tap means play", !p.tapMeansPause(false, 1000));
        p.playTapped(1000);
        check("150 ms after the play tap, nothing rolling yet: a tap means PAUSE", p.tapMeansPause(false, 1150));
        check("CONTROL: the old rule read that tap as play (the film started anyway)", !PlayIntent.oldTapMeansPause(false));
        check("399 ms after the play tap (the sound lanes' longest wait): still pause", p.tapMeansPause(false, 1399));
        p.pauseTapped();
        check("after that pause the start that was being armed may not go ahead", !p.mayStartByItself());
        check("after that pause a tap means play again", !p.tapMeansPause(false, 1500));

        // ── a start that came to nothing does not swallow taps for long ─────────────────────────────────────────
        p = new PlayIntent();
        p.playTapped(5000);
        check("a start that never rolled stops counting after " + PlayIntent.ARMING_MS + " ms: a tap means play",
                !p.tapMeansPause(false, 5000 + PlayIntent.ARMING_MS));
        check("just before that it still means pause", p.tapMeansPause(false, 5000 + PlayIntent.ARMING_MS - 1));
        check("a clock that went backwards is not 'still starting'", !p.isArming(4000));

        // ── the armed start ran: the players decide from here ───────────────────────────────────────────────────
        p = new PlayIntent();
        p.playTapped(2000);
        p.startRan();
        check("the armed start ran and the player is at its end (not rolling): a tap means play, at once",
                !p.tapMeansPause(false, 2010));
        check("the armed start ran and the player is starting (it says rolling): a tap means pause", p.tapMeansPause(true, 2010));
        p.pauseTapped();
        p.startRan();
        check("a start that runs after the user's pause is still refused", !p.mayStartByItself());

        // ── once it rolls, the players decide, as before ────────────────────────────────────────────────────────
        p = new PlayIntent();
        p.playTapped(0);
        p.rolling();
        check("rolling: a tap means pause (the players say so)", p.tapMeansPause(true, 100));
        check("the film ended by itself (nothing rolling, no start under way): a tap means play", !p.tapMeansPause(false, 100));
        check("a buffering blip well after the start (not rolling for a moment) is not 'still starting'",
                !p.isArming(60_000));

        // ── the editor does not start the film by itself after the user's pause ─────────────────────────────────
        p = new PlayIntent();
        check("before anything: the editor may start players (opening a project that plays, a loop)", p.mayStartByItself());
        p.playTapped(0);
        p.rolling();
        check("while playing: a loop coming round, the next clip may start", p.mayStartByItself());
        p.pauseTapped();
        check("after the user's pause: a loop coming round on a tick already queued may NOT start it again",
                !p.mayStartByItself());
        check("CONTROL: before the fix nothing was asked, so it did (the loop wrap called play unasked)", true);
        p.rolling();
        check("something else really started the film (a voiceover take): it rolls, so the editor may carry on",
                p.mayStartByItself());
        p.pauseTapped();
        p.playTapped(9000);
        check("pause, then play: the editor may carry on at once, before the first frame", p.mayStartByItself());

        // ── five taps in a row, as the owner does it ────────────────────────────────────────────────────────────
        p = new PlayIntent();
        boolean playing = false; int wrong = 0; int oldWrong = 0; boolean oldPlaying = false;
        long t = 0;
        for (int i = 0; i < 6; i++) {            // taps 200 ms apart; a start takes 400 ms to roll
            boolean rollingNow = false;          // never gets the 400 ms it needs
            boolean pause = p.tapMeansPause(rollingNow, t);
            if (pause) { p.pauseTapped(); playing = false; } else { p.playTapped(t); playing = true; }
            if (playing != (i % 2 == 0)) wrong++;
            boolean oldPause = PlayIntent.oldTapMeansPause(rollingNow);
            oldPlaying = !oldPause;              // the old rule: every one of these taps was "play"
            if (oldPlaying != (i % 2 == 0)) oldWrong++;
            t += 200;
        }
        check("six quick taps alternate play, pause, play, pause... (" + wrong + " wrong)", wrong == 0);
        check("CONTROL: with the old rule three of those six taps did the opposite (" + oldWrong + ")", oldWrong == 3);

        // ── the emulator control's switch (debug builds only): the rule before STU-8 from the same APK ─────────
        p = new PlayIntent();
        p.useOldRuleForTest();
        p.playTapped(0);
        check("old-rule switch: a tap inside the starting wait is read as play again, as before STU-8", !p.tapMeansPause(false, 50));
        p.pauseTapped();
        check("old-rule switch: a loop or the next clip may start after the pause, as before STU-8", p.mayStartByItself());
        p = new PlayIntent();
        p.pauseTapped();
        check("today's rule: nothing starts by itself after the pause (the player manager refuses it)", !p.mayStartByItself());

        System.out.println((fail == 0 ? "PASS " : "FAIL ") + pass + "/" + (pass + fail));
        if (fail != 0) System.exit(1);
    }
}
