import cc.joycreator.filming.FilmRule;
import cc.joycreator.filming.FilmRule.Says;

/** Whether a recorder has the camera, in every order the news can come in. */
public final class FilmRuleTest {
    private static int pass, fail;

    private static void check(String what, boolean ok) {
        System.out.println((ok ? "PASS  " : "FAIL  ") + what);
        if (ok) pass++; else fail++;
    }

    public static void main(String[] a) {
        FilmRule r = new FilmRule(false);
        check("nothing runs: free", !r.taken(false, false, false, 0) && !r.hasLamp(false, false));

        r.saved(true, 100);
        check("a take is asked for: taken at once, before the recorder says a word", r.taken(true, false, false, 100));
        r.tells(Says.FILMS);
        check("it films: taken, and the lamp is its own", r.taken(true, false, false, 200) && r.hasLamp(true, false));
        r.saved(false, 300);
        r.tells(Says.PAUSED);
        check("paused: the saved word says no, the camera is still not ours", r.taken(true, false, false, 400));
        check("but the lamp is free", !r.hasLamp(true, false));
        r.saved(true, 500);
        r.tells(Says.FILMS);
        check("it goes on", r.taken(true, false, false, 600) && r.hasLamp(true, false));
        r.saved(false, 700);
        r.tells(Says.IDLE);
        check("it ends: free", !r.taken(true, false, false, 800) && !r.hasLamp(true, false));

        // Android ended the app in the middle of a take and started the recorder again, with nothing to do
        r = new FilmRule(true);
        check("an old word: careful until the recorder has answered", r.taken(true, false, false, 0) && r.mustAsk(true));
        r.asked(10);
        r.answers(Says.IDLE);
        check("it films nothing: the scanner is not locked", !r.taken(true, false, false, 20) && !r.mustAsk(true));
        check("and the lamp is ours", !r.hasLamp(true, false));
        r.saved(false, 25);
        r.saved(true, 30);
        check("the next real take counts again", r.taken(true, false, false, 31) && r.hasLamp(true, false));
        r = new FilmRule(true);
        check("an old word and no recorder at all: free", !r.taken(false, false, false, 0) && !r.hasLamp(false, false) && !r.mustAsk(false));

        r = new FilmRule(false);
        r.asked(10);
        r.saved(true, 20);
        r.answers(Says.IDLE);
        check("\"idle\" said before the take began does not free it", r.taken(true, false, false, 30));
        r.asked(40);
        r.answers(Says.FILMS);
        check("asked again it says so", r.taken(true, false, false, 50));

        r = new FilmRule(true);
        r.tells(Says.IDLE);
        check("the end of the last take, heard when the next has begun", r.taken(true, false, false, 0));

        r = new FilmRule(false);
        check("a recorder nobody asked yet may hold a paused take", r.taken(true, false, false, 0) && r.mustAsk(true));
        r.asked(100);
        check("still waiting", r.taken(true, false, false, 1000));
        r.asked(1500);
        check("one that never answers does not lock the scanner", !r.taken(true, false, false, 2200));
        r.answers(Says.PAUSED);
        check("a late answer counts", r.taken(true, false, false, 2300));
        r.gone();
        check("the recorder is gone: free", !r.taken(false, false, false, 2400));

        r = new FilmRule(false);
        check("front and back: taken, though the saved word comes late", r.taken(false, true, false, 0) && r.hasLamp(false, true));
        check("the webcam bubble of a screen recording: taken, its lamp is not", r.taken(false, false, true, 0) && !r.hasLamp(false, false));

        System.out.println("FilmRuleTest: " + pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
