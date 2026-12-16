import com.fadcam.ui.faditor.tools.DrawerOwner;
import com.fadcam.ui.faditor.tools.DrawerOwner.Move;

/**
 * STU-8 A-2: an open drawer belongs to what is selected, or it goes.
 *
 *   bash tools/jvm-harness/run-drawerowner.sh
 */
public class DrawerOwnerTest {
    static int pass = 0, fail = 0;

    static void check(String name, boolean ok) {
        if (ok) { pass++; System.out.println("ok   " + name); }
        else { fail++; System.out.println("FAIL " + name); }
    }

    public static void main(String[] args) {
        Object pipA = new Object(), filmA = new Object(), sound = new Object();
        DrawerOwner pip = new DrawerOwner(DrawerOwner.PIP, "pip-a", pipA);
        DrawerOwner film = new DrawerOwner(DrawerOwner.FILM, "clip-a", filmA);
        DrawerOwner audio = new DrawerOwner(DrawerOwner.AUDIO, "song-1", sound);

        final String A = "clip-a", B = "clip-b";
        // whenSelectionSettled(owner, laneSelected, selectedFilmId, letGo, filmTapped)

        // ── a lane object's drawer ───────────────────────────────────────────────────────────────────────────────
        check("a picture-in-picture's drawer closes when he taps empty space (its object is let go)",
                DrawerOwner.whenSelectionSettled(pip, false, A, true, false) == Move.CLOSE);
        check("a picture-in-picture's drawer becomes the film clip's when he taps a film clip",
                DrawerOwner.whenSelectionSettled(pip, false, B, true, true) == Move.RETARGET);
        check("a sound clip's drawer closes when nothing at all is selected",
                DrawerOwner.whenSelectionSettled(audio, false, null, true, false) == Move.CLOSE);
        check("playing across a cut does not touch a lane object's drawer (nobody let go of it)",
                DrawerOwner.whenSelectionSettled(pip, true, B, false, false) == Move.KEEP
                        && DrawerOwner.whenSelectionSettled(pip, false, B, false, false) == Move.KEEP);
        check("a split or an undo that swaps the selected object for a new one keeps the drawer (one is selected)",
                DrawerOwner.whenSelectionSettled(pip, true, A, false, false) == Move.KEEP);
        check("a film tap with no clip under it is a tap on nothing: the lane object's drawer closes",
                DrawerOwner.whenSelectionSettled(pip, false, null, true, true) == Move.CLOSE);
        for (String kind : new String[] {DrawerOwner.PIP, DrawerOwner.AUDIO, DrawerOwner.TEXT, DrawerOwner.IMAGE,
                DrawerOwner.DOCUMENT, DrawerOwner.PROXY, DrawerOwner.SPRITE, DrawerOwner.ADJUSTMENT,
                DrawerOwner.VISUALISER}) {
            DrawerOwner o = new DrawerOwner(kind, "x", new Object());
            check("every lane object's drawer goes once its object is let go: " + kind,
                    !o.isFilm() && DrawerOwner.whenSelectionSettled(o, false, "x", true, false) == Move.CLOSE);
        }

        // ── the film clip's own drawer ───────────────────────────────────────────────────────────────────────────
        check("the film clip's drawer stays while its clip stays selected",
                DrawerOwner.whenSelectionSettled(film, false, A, false, true) == Move.KEEP);
        check("the film clip's drawer moves to the next clip when it is tapped",
                DrawerOwner.whenSelectionSettled(film, false, B, false, true) == Move.RETARGET);
        check("the film clip's drawer moves to the next clip when the film plays into it (no tap)",
                DrawerOwner.whenSelectionSettled(film, false, B, false, false) == Move.RETARGET);
        check("the film clip's drawer closes when he taps the clip off (nothing selected)",
                DrawerOwner.whenSelectionSettled(film, false, null, true, false) == Move.CLOSE);
        check("a passing 'no clip' while the editor reselects does not close the film's drawer",
                DrawerOwner.whenSelectionSettled(film, false, null, false, false) == Move.KEEP);
        check("with a lane object selected the film's drawer is the lane handler's business",
                DrawerOwner.whenSelectionSettled(film, true, B, false, false) == Move.KEEP);

        // ── a drawer that is nobody's ────────────────────────────────────────────────────────────────────────────
        check("a drawer that is nobody's (captions, the word list) is left alone, whatever happens",
                DrawerOwner.whenSelectionSettled(null, false, A, true, true) == Move.KEEP
                        && DrawerOwner.whenSelectionSettled(null, false, null, true, false) == Move.KEEP
                        && DrawerOwner.whenSelectionSettled(null, true, B, false, false) == Move.KEEP);

        // ── the project's objects were replaced (undo of a snapshot, a Joybot change) ───────────────────────────
        check("after an undo the same object keeps its drawer", DrawerOwner.whenProjectReplaced(pip, pipA) == Move.KEEP);
        check("after an undo a NEW object under the same id gets the drawer (the old one is no longer saved)",
                DrawerOwner.whenProjectReplaced(pip, new Object()) == Move.RETARGET);
        check("after an undo that removed the object its drawer closes",
                DrawerOwner.whenProjectReplaced(pip, null) == Move.CLOSE);
        check("an equal but different object still counts as replaced (identity, not equals)",
                DrawerOwner.whenProjectReplaced(new DrawerOwner(DrawerOwner.TEXT, "t", new String("a")), new String("a"))
                        == Move.RETARGET);
        check("nobody's drawer survives a project swap", DrawerOwner.whenProjectReplaced(null, null) == Move.KEEP);

        // ── STU-8b: the small Loop and Opacity drawers (film clip) ───────────────────────────────────────────────
        Object clipA = new Object(), clipB = new Object();
        check("small drawer: the same clip still selected keeps it", DrawerOwner.smallFilmDrawer(clipA, clipA, false) == Move.KEEP);
        check("small drawer: another film clip tapped re-aims it at that clip",
                DrawerOwner.smallFilmDrawer(clipA, clipB, false) == Move.RETARGET
                        && DrawerOwner.smallFilmDrawer(clipA, clipB, true) == Move.RETARGET);
        check("small drawer: after an undo the clip under the same id is a new object, so it is re-aimed",
                DrawerOwner.smallFilmDrawer(clipA, new Object(), false) == Move.RETARGET);
        check("small drawer: the clip tapped off or empty space tapped closes it",
                DrawerOwner.smallFilmDrawer(clipA, null, true) == Move.CLOSE);
        check("small drawer: a passing 'no clip' while the editor reselects keeps it",
                DrawerOwner.smallFilmDrawer(clipA, null, false) == Move.KEEP);
        int smallStale = 0;
        if (DrawerOwner.oldRule(film) != DrawerOwner.smallFilmDrawer(clipA, clipB, true)) smallStale++;
        if (DrawerOwner.oldRule(film) != DrawerOwner.smallFilmDrawer(clipA, new Object(), false)) smallStale++;
        if (DrawerOwner.oldRule(film) != DrawerOwner.smallFilmDrawer(clipA, null, true)) smallStale++;
        check("CONTROL: with the old rule the small drawers stayed on the wrong clip in all three cases ("
                + smallStale + " of 3)", smallStale == 3);

        // ── CONTROL: the rule before the fix kept the drawer in every one of the stale cases ───────────────────
        int stale = 0;
        if (DrawerOwner.oldRule(pip) != DrawerOwner.whenSelectionSettled(pip, false, A, true, false)) stale++;
        if (DrawerOwner.oldRule(pip) != DrawerOwner.whenSelectionSettled(pip, false, B, true, true)) stale++;
        if (DrawerOwner.oldRule(film) != DrawerOwner.whenSelectionSettled(film, false, B, false, false)) stale++;
        if (DrawerOwner.oldRule(film) != DrawerOwner.whenSelectionSettled(film, false, null, true, false)) stale++;
        if (DrawerOwner.oldRule(pip) != DrawerOwner.whenProjectReplaced(pip, new Object())) stale++;
        check("CONTROL: with the old rule the drawer stayed on the wrong object in all five cases (" + stale + " of 5)",
                stale == 5);
        check("CONTROL: the old rule and the new one agree where nothing was wrong (film drawer, same clip)",
                DrawerOwner.oldRule(film) == DrawerOwner.whenSelectionSettled(film, false, A, false, false));

        System.out.println((fail == 0 ? "PASS " : "FAIL ") + pass + "/" + (pass + fail));
        if (fail != 0) System.exit(1);
    }
}
