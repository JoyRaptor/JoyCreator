import com.fadcam.ui.faditor.model.ItemLabel;

/** The person's own item names in the drawer header and in missing-file messages (NAMING_DESIGN 2026-10-14). */
public class ItemLabelTest {
    static int fails = 0;
    static void eq(Object got, Object want, String n) {
        boolean ok = want == null ? got == null : want.equals(got);
        System.out.println((ok ? "PASS  " : "FAIL  ") + n + (ok ? "" : "  got=" + got + " want=" + want));
        if (!ok) fails++;
    }
    public static void main(String[] a) {
        // clean: blank means "no name"
        eq(ItemLabel.clean(null), null, "clean null");
        eq(ItemLabel.clean("   "), null, "clean blank");
        eq(ItemLabel.clean("  Cat 1 "), "Cat 1", "clean trims");
        // drawer header: "Cat 1 · Image", or just the kind
        eq(ItemLabel.drawerTitle(null, "Image"), "Image", "title without a name");
        eq(ItemLabel.drawerTitle("  ", "Image"), "Image", "title with blank name");
        eq(ItemLabel.drawerTitle("Cat 1", "Image"), "Cat 1 · Image", "title with a name");
        // a name equal to the kind is not said twice
        eq(ItemLabel.drawerTitle("Image", "Image"), "Image", "name same as kind");
        // missing-file text says both
        eq(ItemLabel.missingText("Cat 2", "IMG_0042.jpg"), "Cat 2 (IMG_0042.jpg) is missing", "missing both");
        eq(ItemLabel.missingText(null, "IMG_0042.jpg"), "IMG_0042.jpg is missing", "missing file only");
        eq(ItemLabel.missingText("Cat 2", null), "Cat 2 is missing", "missing name only");
        eq(ItemLabel.missingText("Cat 2", "Cat 2"), "Cat 2 is missing", "name equals file");
        eq(ItemLabel.missingText(null, null), "A file is missing", "missing neither");
        // where: the label a missing-file list shows for an item
        eq(ItemLabel.where("Cat 2", "IMG_0042.jpg", "Overlay 1"), "Cat 2 (IMG_0042.jpg)", "where named with file");
        eq(ItemLabel.where("Cat 2", null, "Overlay 1"), "Cat 2", "where named no file");
        eq(ItemLabel.where(null, "IMG_0042.jpg", "Overlay 1"), "Overlay 1", "where unnamed keeps the position label");
        // a long name is cut with an ellipsis on the bar, whole elsewhere
        eq(ItemLabel.cut("Short", 10), "Short", "cut short");
        eq(ItemLabel.cut("A very long name indeed", 10), "A very lo…", "cut long");
        // rename as one undo step: apply then restore
        String[] box = {"Cat 1"};
        Runnable undo = ItemLabel.renameStep(box[0], "Cat 2", v -> box[0] = v);
        eq(box[0], "Cat 2", "rename applies");
        undo.run();
        eq(box[0], "Cat 1", "undo restores");
        Runnable clear = ItemLabel.renameStep("Cat 1", "  ", v -> box[0] = v);
        eq(box[0], null, "blank clears to automatic");
        clear.run();
        eq(box[0], "Cat 1", "undo of clear restores");
        // audio: the stored label is only a name when it is not the automatic "Audio"
        eq(ItemLabel.ownName("voice-note.mp3", "Audio"), "voice-note.mp3", "audio with a label");
        eq(ItemLabel.ownName("Audio", "Audio"), null, "the automatic label is no name");
        eq(ItemLabel.ownName("  ", "Audio"), null, "blank is no name");
        eq(ItemLabel.ownName(null, "Audio"), null, "null is no name");
        eq(ItemLabel.keptAs(null, "Audio"), "Audio", "clearing a name puts the automatic label back");
        eq(ItemLabel.keptAs(" Narration ", "Audio"), "Narration", "a typed name is kept trimmed");
        System.out.println(fails == 0 ? "ALL PASS" : fails + " FAILED");
        System.exit(fails == 0 ? 0 : 1);
    }
}
