import java.io.ByteArrayInputStream;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.xml.parsers.DocumentBuilderFactory;

import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

/**
 * STU-TAB-PREVIEW: on a Galaxy Tab sideways, Studio opened the template slideshow with no picture at all.
 *
 * <p>Phone queue 221/226 (tablet, 2960x1848 sideways), PreviewPip's column dump:
 * timeline_grab_bar 56 + controls_section 1174 = 1230 px, and remux_progress_overlay h=1848 VISIBLE. That overlay is
 * the "Opening project..." cover, a match_parent child INSIDE the vertical editor column, so while it shows it takes
 * the whole weighted share: the picture gets 0 px, the grab bar goes to the very top and the cover itself lands below
 * the tool row, off screen. Two bugs kept it showing for good:</p>
 * <ol>
 *   <li>the cover lived in the column instead of over it (TAB-1 rule: nothing may take the picture's whole height);</li>
 *   <li>the cover only drops on the player's first READY, and opening a project whose first clip is a PICTURE fed the
 *       JPEG to the video player (error 3003, no extractor), which never gets READY. Every other path shows a picture
 *       clip as a picture (selectSegment, undo); the open path was the odd one out.</li>
 * </ol>
 *
 * <p>Run: {@code bash tools/jvm-harness/run-tabpreview.sh}</p>
 */
public class TabPreviewTest {
    static int pass = 0, fail = 0;
    static void check(boolean ok, String name) { if (ok) pass++; else { fail++; System.out.println("FAIL " + name); } }

    /** The direct children of {@code editor_root}, in order. */
    static java.util.List<Element> columnChildren(String xml) throws Exception {
        DocumentBuilderFactory f = DocumentBuilderFactory.newInstance();
        f.setNamespaceAware(false);
        org.w3c.dom.Document doc = f.newDocumentBuilder().parse(new ByteArrayInputStream(xml.getBytes("UTF-8")));
        NodeList all = doc.getElementsByTagName("*");
        Element root = null;
        for (int i = 0; i < all.getLength(); i++) {
            Element e = (Element) all.item(i);
            if ("@+id/editor_root".equals(e.getAttribute("android:id"))) { root = e; break; }
        }
        java.util.List<Element> out = new java.util.ArrayList<>();
        if (root == null) return out;
        for (Node n = root.getFirstChild(); n != null; n = n.getNextSibling()) {
            if (n instanceof Element) out.add((Element) n);
        }
        return out;
    }

    static String id(Element e) { return e.getAttribute("android:id").replace("@+id/", ""); }

    /**
     * The picture's share of a vertical LinearLayout column (what LinearLayout gives its one weighted child): the
     * column minus every unweighted child that is showing. A match_parent child asks for the whole column.
     */
    static int pictureShare(int columnPx, java.util.List<Element> kids, java.util.Map<String, Integer> shownHeights) {
        int used = 0;
        for (Element k : kids) {
            String name = id(k);
            if (!shownHeights.containsKey(name)) continue;           // GONE right now
            boolean weighted = !k.getAttribute("android:layout_weight").isEmpty()
                    && Float.parseFloat(k.getAttribute("android:layout_weight")) > 0f;
            if (weighted) continue;
            boolean fills = "match_parent".equals(k.getAttribute("android:layout_height"));
            used += fills ? columnPx : shownHeights.get(name);
        }
        return Math.max(0, columnPx - used);
    }

    public static void main(String[] args) throws Exception {
        String xml = new String(Files.readAllBytes(Paths.get("app/src/main/res/layout/activity_faditor_editor.xml")), "UTF-8");
        java.util.List<Element> kids = columnChildren(xml);
        check(!kids.isEmpty(), "the editor column is found");

        // 1. TAB-1: nothing in the column may take the picture's whole height.
        for (Element k : kids) {
            if ("player_container".equals(id(k))) continue;
            check(!"match_parent".equals(k.getAttribute("android:layout_height")),
                    "editor column child " + id(k) + " does not ask for the whole column (it belongs over the column)");
        }
        boolean coverInColumn = false;
        for (Element k : kids) if ("remux_progress_overlay".equals(id(k))) coverInColumn = true;
        check(!coverInColumn, "the Opening project cover sits over the editor, not inside its column");
        check(xml.contains("android:id=\"@+id/remux_progress_overlay\""), "the cover still exists");

        // The tablet's measured case, sideways, with the cover showing: the picture keeps its room.
        java.util.Map<String, Integer> shown = new java.util.HashMap<>();
        shown.put("player_container", 0);
        shown.put("timeline_grab_bar", 56);
        shown.put("controls_section", 1174);
        shown.put("remux_progress_overlay", 1848);
        int share = pictureShare(1848, kids, shown);
        int minPicturePx = 110 * 2;   // PreviewPipController.PROMOTE_BELOW_DP at the tablet's density 2
        check(share >= minPicturePx, "tablet sideways, cover showing: the picture gets " + share
                + " px of 1848 (needs at least " + minPicturePx + ")");
        check(share == 618, "tablet sideways: the picture gets the 618 px the column has left");
        // The phone upright (Fold, 212): unchanged by the cover.
        java.util.Map<String, Integer> fold = new java.util.HashMap<>();
        fold.put("editor_top_bar", 252);
        fold.put("player_container", 0);
        fold.put("timeline_grab_bar", 74);
        fold.put("controls_section", 1029);
        fold.put("remux_progress_overlay", 2316);
        check(pictureShare(2316, kids, fold) == 961, "Fold upright: the picture keeps its 961 px while the cover shows");

        // 2. Opening on a picture clip shows the picture, and an unreadable clip still lets the cover go.
        String src = new String(Files.readAllBytes(Paths.get(
                "app/src/main/java/com/fadcam/ui/faditor/FaditorEditorActivity.java")), "UTF-8");
        int open = src.indexOf("Clip initialClip = getSelectedClip();");
        int end = open < 0 ? -1 : src.indexOf("loadClipForPlayback(initialClip);", open);
        String branch = open < 0 || end < 0 ? "" : src.substring(open, end);
        check(!branch.isEmpty(), "the open branch is found");
        int img = branch.indexOf("initialClip.isImageClip()");
        check(img >= 0, "opening checks for a picture first clip before handing it to the video player");
        String imgPart = img < 0 ? "" : branch.substring(img);
        check(imgPart.contains("showImagePreview(initialClip.getSourceUri())"),
                "a picture first clip is shown as a picture (as selectSegment does)");
        check(imgPart.contains("dropOpeningOverlay()"), "and the opening cover goes, since no video frame will come");

        Matcher err = Pattern.compile("public void onPlayerError\\([^)]*\\)\\s*\\{([^}]*)\\}").matcher(src);
        boolean dropsOnError = false;
        while (err.find()) if (err.group(1).contains("dropOpeningOverlay()")) dropsOnError = true;
        check(dropsOnError, "a player error drops the opening cover (one unreadable clip never blanks the editor)");

        System.out.println("TabPreviewTest: " + pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
