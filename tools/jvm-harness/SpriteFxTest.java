import com.fadcam.ui.faditor.sprite.SpriteOverlayItem;

/**
 * Owner, 11-28 (Note 20): "why aren't sprites on the GL stack yet? I can't add any effects to them. I don't see their
 * effects in their drop-down drawer." Text, pictures, clips and adjustment layers each carry their own FxStack; a sprite
 * had none. This is the sprite's: kept, copied with a duplicate, saved, drawn by the GL preview and the export through the
 * same compiler as text, and edited from an Effects tab in the sprite's drawer.
 */
public class SpriteFxTest {
    static int pass = 0, fail = 0;
    static void check(boolean ok, String name) { if (ok) pass++; else { fail++; System.out.println("FAIL " + name); } }

    static String read(String path) throws Exception {
        return new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(path)), "UTF-8");
    }

    public static void main(String[] args) throws Exception {
        SpriteOverlayItem s = new SpriteOverlayItem("star", "sheet");
        check(!s.hasActiveFx() && !s.wantsGl(), "a plain sprite has no effects and stays on the cheap path");
        s.getOrCreateFx().add("invert");
        check(s.hasActiveFx(), "an effect added to a sprite is kept");
        check(s.wantsGl(), "a sprite with effects is drawn by the GL path (preview and export)");
        SpriteOverlayItem dup = s.copyWithNewId("star-2");
        check(dup.getFx() != null && dup.getFx() != s.getFx() && dup.hasActiveFx(),
                "a duplicate gets its own copy of the effects, not the same stack");
        SpriteOverlayItem emptied = new SpriteOverlayItem("e", "sheet");
        emptied.getOrCreateFx();
        check(!emptied.hasActiveFx() && !emptied.wantsGl(), "an empty stack changes nothing");

        String store = read("app/src/main/java/com/fadcam/ui/faditor/project/ProjectStorage.java");
        int save = store.indexOf("timelineJson.add(\"spriteOverlays\"");
        int saveFrom = store.lastIndexOf("for (com.fadcam.ui.faditor.sprite.SpriteOverlayItem so", save);
        check(saveFrom > 0 && store.substring(saveFrom, save).contains("so.getFx()"), "the effects are saved with the sprite");
        int load = store.indexOf("tl.getAsJsonArray(\"spriteOverlays\")");
        int loadEnd = store.indexOf("addSpriteOverlay", load);
        check(load > 0 && store.substring(load, loadEnd).contains("FxStack.fromJson"), "and read back");

        String live = read("app/src/main/java/com/fadcam/ui/faditor/compositor/FxLivePreviewController.java");
        check(live.contains("sp.getFx(), playheadMs"), "the GL preview draws the sprite through its effects");
        check(live.contains("if (sp.hasActiveFx()) { objectFx = true; break; }"),
                "a project whose only effect is on a sprite switches the GL preview on (it stayed off and the sprite showed plain)");
        String exp = read("app/src/main/java/com/fadcam/ui/faditor/export/SpriteBlendGlEffect.java");
        check(exp.contains("FxCompiler.plan(") && exp.contains("getFx().resolveAt("), "the export runs the same effects on the sprite");
        String act = read("app/src/main/java/com/fadcam/ui/faditor/FaditorEditorActivity.java");
        check(act.contains("buildSpriteFxTab(ctx, s)"), "the sprite's drawer has an Effects tab");

        System.out.println("SpriteFx: " + pass + " passed, " + fail + " failed");
        System.exit(fail == 0 ? 0 : 1);
    }
}
