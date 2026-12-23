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
        // an unnamed sprite bar says its sheet's name, with the key count when it has more than one
        eq(ItemLabel.spriteAuto("Dino", 0), "Dino", "sprite default is the sheet name");
        eq(ItemLabel.spriteAuto("Dino", 5), "Dino ✦ 5", "sheet name with keys");
        eq(ItemLabel.spriteAuto(null, 5), "✦ 5", "no sheet: as before");
        eq(ItemLabel.spriteAuto("  ", 1), "✦", "blank sheet name: as before");
        // a picked sound is called by its file, unless the file name says nothing
        eq(ItemLabel.audioFileName("Rain on tin.mp3", "Audio"), "Rain on tin", "audio called by its file");
        eq(ItemLabel.audioFileName("1000004521", "Audio"), "Audio", "a bare number says nothing");
        eq(ItemLabel.audioFileName("3f2504e0-4f89-11d3-9a0c-0305e82c3301.m4a", "Audio"), "Audio", "a random id says nothing");
        eq(ItemLabel.audioFileName(null, "Audio"), "Audio", "no file name");
        eq(ItemLabel.audioFileName(".mp3", "Audio"), "Audio", "only an ending");
        // relink list rows: clips are 0 and up, sounds -1 and down, picture layers further down
        eq(com.fadcam.ui.faditor.project.RelinkIndex.isImageLayer(-1), false, "-1 is the first sound");
        eq(com.fadcam.ui.faditor.project.RelinkIndex.isImageLayer(com.fadcam.ui.faditor.project.RelinkIndex.ofImageLayer(0)), true, "picture layer row");
        eq(com.fadcam.ui.faditor.project.RelinkIndex.imageLayer(com.fadcam.ui.faditor.project.RelinkIndex.ofImageLayer(7)), 7, "picture layer back");
        int[] rows = {com.fadcam.ui.faditor.project.RelinkIndex.NONE, 0, 299, com.fadcam.ui.faditor.project.RelinkIndex.ofSound(0),
                com.fadcam.ui.faditor.project.RelinkIndex.ofSound(299), com.fadcam.ui.faditor.project.RelinkIndex.ofLayerFilm(0),
                com.fadcam.ui.faditor.project.RelinkIndex.ofLayerFilm(299), com.fadcam.ui.faditor.project.RelinkIndex.ofImageLayer(0),
                com.fadcam.ui.faditor.project.RelinkIndex.ofImageLayer(299)};
        int[] kinds = {0, 1, 1, 2, 2, 3, 3, 4, 4}, places = {-1, 0, 299, 0, 299, 0, 299, 0, 299};
        for (int i = 0; i < rows.length; i++) {
            int r = rows[i];
            int is = (com.fadcam.ui.faditor.project.RelinkIndex.isMainClip(r) ? 1 : 0) + (com.fadcam.ui.faditor.project.RelinkIndex.isSound(r) ? 2 : 0)
                    + (com.fadcam.ui.faditor.project.RelinkIndex.isLayerFilm(r) ? 3 : 0) + (com.fadcam.ui.faditor.project.RelinkIndex.isImageLayer(r) ? 4 : 0);
            eq(is, kinds[i], "row " + r + " is one kind only");
            eq(com.fadcam.ui.faditor.project.RelinkIndex.position(r), places[i], "row " + r + " place");
        }
        System.out.println(fails == 0 ? "ALL PASS" : fails + " FAILED");
        System.exit(fails == 0 ? 0 : 1);
    }
}
