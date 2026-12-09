import com.fadcam.ui.faditor.ai.joybot.RevisionGuard;

/**
 * BOT-3 (cloud run 47243940307): Joybot holds back a changing step when the project's structure moved under it.
 * Off device: the digest must change for a retime, an added, removed or re-ordered item, and must NOT change for
 * key order, text, colour or the editor's own lastModified re-save.
 */
public class RevisionGuardTest {
    static int pass, fail;

    static void check(String name, boolean ok) {
        if (ok) { pass++; System.out.println("PASS " + name); }
        else { fail++; System.out.println("FAIL " + name); }
    }

    static final String BASE = "{\"lastModified\":1,\"name\":\"Film\",\"layers\":["
            + "{\"id\":\"a\",\"startMs\":0,\"endMs\":2000,\"text\":\"Hi\",\"color\":\"#fff\"},"
            + "{\"id\":\"b\",\"startMs\":500,\"endMs\":1500,\"zIndex\":2}]}";

    public static void main(String[] args) {
        String seen = RevisionGuard.digest(BASE);
        check("digest of a readable project", seen != null && !seen.isEmpty());

        String reordered = "{\"layers\":[{\"endMs\":2000,\"color\":\"#fff\",\"text\":\"Hi\",\"startMs\":0,\"id\":\"a\"},"
                + "{\"zIndex\":2,\"endMs\":1500,\"startMs\":500,\"id\":\"b\"}],\"name\":\"Film\",\"lastModified\":1}";
        check("same project with keys in another order: not moved", !RevisionGuard.moved(seen, RevisionGuard.digest(reordered)));

        String cosmetic = BASE.replace("\"Hi\"", "\"Hello\"").replace("#fff", "#000").replace("\"lastModified\":1", "\"lastModified\":99")
                .replace("\"Film\"", "\"Film 2\"");
        check("text, colour, name and lastModified changed: not moved", !RevisionGuard.moved(seen, RevisionGuard.digest(cosmetic)));

        check("an item retimed: moved", RevisionGuard.moved(seen, RevisionGuard.digest(BASE.replace("\"endMs\":2000", "\"endMs\":2500"))));
        check("an item re-stacked: moved", RevisionGuard.moved(seen, RevisionGuard.digest(BASE.replace("\"zIndex\":2", "\"zIndex\":0"))));

        String added = BASE.replace("]}", ",{\"id\":\"c\",\"startMs\":0,\"endMs\":100}]}");
        check("an item added: moved", RevisionGuard.moved(seen, RevisionGuard.digest(added)));

        String removed = "{\"lastModified\":1,\"name\":\"Film\",\"layers\":["
                + "{\"id\":\"a\",\"startMs\":0,\"endMs\":2000,\"text\":\"Hi\",\"color\":\"#fff\"}]}";
        check("an item removed: moved", RevisionGuard.moved(seen, RevisionGuard.digest(removed)));

        String swapped = "{\"lastModified\":1,\"name\":\"Film\",\"layers\":["
                + "{\"id\":\"b\",\"startMs\":500,\"endMs\":1500,\"zIndex\":2},"
                + "{\"id\":\"a\",\"startMs\":0,\"endMs\":2000,\"text\":\"Hi\",\"color\":\"#fff\"}]}";
        check("two items swapped in the list: moved", RevisionGuard.moved(seen, RevisionGuard.digest(swapped)));

        check("unreadable project gives no digest", RevisionGuard.digest("{not json") == null);
        check("unknown picture or unknown now: never held back",
                !RevisionGuard.moved(null, seen) && !RevisionGuard.moved(seen, null) && !RevisionGuard.moved(null, null));
        check("open_room, open_library_item, new_project_from are exempt; add_text is not",
                RevisionGuard.exempt("open_room") && RevisionGuard.exempt("open_library_item")
                        && RevisionGuard.exempt("new_project_from") && !RevisionGuard.exempt("add_text"));
        check("the refusal tells the model to read again", RevisionGuard.REFUSAL.contains("get_project_state"));

        System.out.println(pass + " passed, " + fail + " failed");
        System.exit(fail == 0 ? 0 : 1);
    }
}
