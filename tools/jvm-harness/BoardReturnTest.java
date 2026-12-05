import com.fadcam.ui.faditor.sprite.BoardReturn;

import java.util.Arrays;
import java.util.Collections;

/** DOOR-4: a drawing that started as a Studio frame goes back into the project it came from, without asking. */
public final class BoardReturnTest {
    static int failed = 0;
    static void check(boolean ok, String what) {
        if (!ok) { failed++; System.out.println("FAIL " + what); } else System.out.println("ok   " + what);
    }

    public static void main(String[] args) {
        check("p2".equals(BoardReturn.target("p2", Arrays.asList("p1", "p2", "p3"))),
                "the project it came from is still there: straight back in, no question");
        check(BoardReturn.target("gone", Arrays.asList("p1", "p2")) == null,
                "the project it came from was deleted: ask where it goes, as before");
        check(BoardReturn.target(null, Arrays.asList("p1")) == null,
                "a drawing that never came from Studio: ask, as before");
        check(BoardReturn.target("", Arrays.asList("")) == null, "an empty id is no project");
        check(BoardReturn.target("p1", Collections.emptyList()) == null, "no projects at all: nothing to go back to");
        check(BoardReturn.target("p1", null) == null, "the list could not be read: ask");
        System.out.println(failed == 0 ? "ALL PASS" : failed + " FAILED");
        System.exit(failed == 0 ? 0 : 1);
    }
}
