package cc.joycreator.textlab;

import com.fadcam.ui.library.LibraryItem;
import com.fadcam.ui.library.LibraryKind;
import com.fadcam.ui.lobby.PartCard;

/**
 * The two 12-05 Note 9 faults (TEXT-1 card, "12-05 Note 9"): a TextLab look on the lobby's Recent work row was
 * called a VisLab look and showed its whole 5 x 4 frame sheet; after Edit in TextLab, picking another look and
 * "Use on the title", Studio's Look row still lit the old look (the title kept the old look's key and name).
 * The REAL PartCard and TlTitleBack. Run by tools/jvm-harness/run-labs-audit.sh.
 */
public final class TextLabCardsTest {

    private static int pass, fail;

    public static void main(String[] a) {
        aTextLabLookIsNotAVisLabLook();
        aLookCardPlaysItsSheet();
        anotherLookPickedInTheRoomIsTheTitlesLookNow();
        onlyChangingTheTitlesLookKeepsItsName();
        System.out.println(pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }

    private static LibraryItem look(String file, String sheet) {
        LibraryItem it = new LibraryItem("k:" + file, LibraryKind.SUPPLIES, "Neon Bar", 1L, 10L, false);
        it.folderPath = "Supplies/Text looks/" + file;
        it.fileName = file;
        it.thumbSheet = sheet;
        it.thumb = sheet == null ? null : "/x/" + sheet;
        return it;
    }

    static void aTextLabLookIsNotAVisLabLook() {
        check("a .text.json card is a TextLab look", PartCard.of(look("Neon Bar.text.json", null)) == PartCard.What.TEXT_LOOK);
        check("a .vis.json card is still a VisLab look", PartCard.of(look("Aurora.vis.json", null)) == PartCard.What.VIS_LOOK);
    }

    static void aLookCardPlaysItsSheet() {
        check("a look's 5x4 preview sheet plays on its card, not shown whole",
                "Neon Bar.5x4.sprite.webp".equals(PartCard.sheetOf(look("Neon Bar.text.json", "Neon Bar.5x4.sprite.webp"))));
        check("a still preview stays a still", PartCard.sheetOf(look("Neon Bar.text.json", null)) == null);
    }

    private static TitleLook titan() {
        TitleLook t = TitleLook.of("asset:textlab/looks/titan.text.json", "Titan", "{\"id\":\"titan\",\"name\":\"Titan\",\"p\":{}}");
        t.knobs.addProperty("uGlow", 0.5);
        t.light = TitleLook.STILL;
        t.keys.getOrCreate(TitleLook.PROGRESS).put(0, 0.3f, com.fadcam.ui.faditor.keyframe.Easing.LINEAR);
        return t;
    }

    static void anotherLookPickedInTheRoomIsTheTitlesLookNow() {
        TitleLook before = titan();
        TitleLook after = TlTitleBack.after(before, "{\"id\":\"gold-crown\",\"name\":\"Gold Crown\",\"p\":{}}",
                "asset:textlab/looks/gold-crown.text.json", "Gold Crown");
        check("the title's look key follows the look picked in the room (the Look row lights it)",
                "asset:textlab/looks/gold-crown.text.json".equals(after.key));
        check("the title's look name follows it too", "Gold Crown".equals(after.name));
        check("the look itself is the one handed back", "gold-crown".equals(after.look.get("id").getAsString()));
        check("the old look's sliders are gone", after.knobs.size() == 0);
        check("the light the person set is kept", TitleLook.STILL.equals(after.light));
        check("a pinned progress belonged to the old look", !after.keys.hasProperty(TitleLook.PROGRESS));
        check("undo's copy is untouched", before.key.endsWith("titan.text.json") && before.knobs.size() == 1);
    }

    static void onlyChangingTheTitlesLookKeepsItsName() {
        TitleLook before = titan();
        TitleLook after = TlTitleBack.after(before, "{\"id\":\"titan\",\"name\":\"Titan\",\"p\":{\"uGlow\":0.5}}", null, null);
        check("an edit of the same look keeps its key", before.key.equals(after.key));
        check("and its name", "Titan".equals(after.name));
        check("and its pinned progress", after.keys.hasProperty(TitleLook.PROGRESS));
        check("its sliders now live inside the look", after.knobs.size() == 0);
    }

    private static void check(String what, boolean ok) {
        if (ok) pass++;
        else fail++;
        System.out.println((ok ? "  PASS " : "  FAIL ") + what);
    }
}
