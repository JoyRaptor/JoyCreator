import cc.joycreator.look.PictureCaption;
import cc.joycreator.look.PictureFit;

/** The picture viewer's sums and words: whole, 1 to 5 times about the fingers, never past an edge, and what it says below. */
public final class PictureLookTest {
    private static int pass, fail;

    private static void check(String what, boolean ok) {
        System.out.println((ok ? "PASS  " : "FAIL  ") + what);
        if (ok) pass++; else fail++;
    }

    private static boolean near(float a, float b) { return Math.abs(a - b) < 0.01f * Math.max(1f, Math.abs(b)); }

    private static PictureFit phone(float w, float h) {
        PictureFit f = new PictureFit();
        f.sizes(1000, 2000, w, h);
        return f;
    }

    public static void main(String[] a) {
        PictureFit f = phone(500, 500);
        check("a small picture fills the width", near(f.scale, 2f));
        check("and stands in the middle", near(f.x, 0) && near(f.y, 500));
        f = phone(1000, 8000);
        check("a tall one fits by its height", near(f.scale, 0.25f) && near(f.x, 375) && near(f.y, 0));
        check("whole is not zoomed", !f.zoomed());

        f = phone(500, 500);
        f.zoomBy(2f, 250, 1000);
        check("twice as large", near(f.times(), 2f) && f.zoomed());
        check("the spot under the fingers stays there", near((250 - f.x) / f.scale, 125) && near((1000 - f.y) / f.scale, 250));
        f.zoomBy(100f, 250, 1000);
        check("five times and no further", near(f.times(), 5f));
        f.zoomBy(0.001f, 900, 100);
        check("never smaller than whole, and in the middle again", near(f.times(), 1f) && near(f.x, 0) && near(f.y, 500) && !f.zoomed());

        f = phone(500, 500);
        f.zoomBy(4f, 500, 1000);
        f.panBy(99999, 99999);
        check("a drag stops at the left and top edge", near(f.x, 0) && near(f.y, 0));
        f.panBy(-99999, -99999);
        check("and at the right and bottom edge", near(f.x, 1000 - 500 * f.scale) && near(f.y, 2000 - 500 * f.scale));
        f = phone(500, 500);
        f.zoomBy(1.5f, 500, 1000);
        f.panBy(0, 300);
        check("a side that still fits stays in the middle", near(f.y, (2000 - 500 * f.scale) / 2f));
        f = phone(500, 500);
        f.panBy(50, 50);
        check("a whole picture does not slide", near(f.x, 0) && near(f.y, 500));

        f = phone(500, 500);
        f.doubleTap(250, 1000);
        check("a double tap goes close", f.times() > 2f && f.times() <= 5f);
        check("where the finger is", near((250 - f.x) / f.scale, 125));
        f.doubleTap(700, 900);
        check("and the next one shows it whole", !f.zoomed() && near(f.x, 0) && near(f.y, 500));

        f = phone(500, 500);
        f.zoomBy(3f, 0, 1000);
        f.sizes(2000, 1000, 500, 500);
        check("the phone turned: whole again", !f.zoomed() && near(f.scale, 2f) && near(f.x, 500) && near(f.y, 0));
        f = new PictureFit();
        f.sizes(0, 0, 500, 500);
        f.zoomBy(2f, 0, 0);
        f.panBy(5, 5);
        check("no room yet: nothing odd", !Float.isNaN(f.x) && !Float.isInfinite(f.scale) && f.scale > 0);

        check("a long pull down puts it away", PictureFit.putAway(40, 420, 2000));
        check("a short one does not", !PictureFit.putAway(0, 120, 2000));
        check("nor one to the side", !PictureFit.putAway(600, 420, 2000));
        check("nor one up", !PictureFit.putAway(0, -900, 2000));

        String no = "Unknown time";
        check("an ordinary photo is not a find", !PictureCaption.found(null, "", 0f));
        check("a kind, an event or a certainty is", PictureCaption.found("dog", null, 0f) && PictureCaption.found("", "PET", 0f)
                && PictureCaption.found(null, null, 0.4f));
        check("an ordinary photo says its time", "12 Mar".equals(PictureCaption.line(null, null, 0f, "12 Mar", "Found", "%1$d%% sure", no)));
        check("or nothing at all", "".equals(PictureCaption.line(null, null, 0f, null, "Found", "%1$d%% sure", no)));
        check("a find: what, how sure, when", "PERSON \u2022 87% sure \u2022 12 Mar".equals(
                PictureCaption.line("person", "MOTION", 0.87f, "12 Mar", "Found", "%1$d%% sure", no)));
        check("without a kind, its event", "PET \u2022 60% sure \u2022 Unknown time".equals(
                PictureCaption.line("", "pet", 0.6f, null, "Found", "%1$d%% sure", no)));
        check("without either, Found", "FOUND \u2022 50% sure \u2022 12 Mar".equals(
                PictureCaption.line(null, null, 0.5f, "12 Mar", "Found", "%1$d%% sure", no)));

        System.out.println("PictureLookTest: " + pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
