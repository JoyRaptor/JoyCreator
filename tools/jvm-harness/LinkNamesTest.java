import com.fadcam.ui.faditor.links.LinkNames;
import com.fadcam.ui.faditor.links.ObjectLinks;
import com.fadcam.ui.faditor.links.PinNames;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.LinkFollower;
import com.fadcam.ui.faditor.model.LinkPose;
import com.fadcam.ui.faditor.model.MeshPinLink;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.model.Timeline;
import com.fadcam.ui.faditor.project.ProjectStorage;
import com.fadcam.ui.faditor.puppet.PuppetPin;
import com.fadcam.ui.faditor.puppet.PuppetRig;
import com.fadcam.ui.faditor.sprite.SpriteOverlayItem;
import com.fadcam.ui.faditor.transform.mesh.MeshWarpSpec;

import java.util.ArrayList;
import java.util.List;

/**
 * NAME-2: names on pins and in the link list. A pin's name is saved, copied and undone with its picture; two things of one
 * name are told apart; "Bob's left hand" is Bob's left hand; a link made by name moves nothing; and a pin taken away never
 * hands its followers to its neighbour.
 */
public class LinkNamesTest {
    static int fails = 0, passes = 0;
    static void check(boolean c, String n) {
        System.out.println((c ? "PASS  " : "FAIL  ") + n);
        if (c) passes++; else fails++;
    }

    static final LinkNames.Words WORDS = new LinkNames.Words() {
        @Override public String kind(LinkPose o) {
            return o instanceof SpriteOverlayItem ? "Sprite" : ((TextOverlayItem) o).isImage() ? "Picture" : "Title";
        }
        @Override public String sheet(String id) { return "sheet-1".equals(id) ? "Dino" : null; }
        @Override public String pin(int n) { return "Pin " + n; }
        @Override public String pinOf(String owner, String pin) { return owner + ", " + pin; }
        @Override public String numbered(String name, int n) { return name + " (" + n + ")"; }
    };

    static TextOverlayItem picture(Timeline tl, String name, long start) {
        TextOverlayItem o = TextOverlayItem.createImage("file:///sdcard/Pictures/x.png", 0.4f, 0.5f, 0.3f);
        o.setName(name);
        o.setImageAspect(0.8f);
        o.setTimeRange(start, start + 4000);
        tl.addTextOverlay(o);
        return o;
    }

    static TextOverlayItem title(Timeline tl, String words, long start) {
        TextOverlayItem o = new TextOverlayItem(words, 0xFFFFFFFF, 0.5f, 0.2f, 0.1f, 0f);
        o.setTimeRange(start, start + 4000);
        tl.addTextOverlay(o);
        return o;
    }

    static void pins(TextOverlayItem o, float[]... at) {
        PuppetRig r = new PuppetRig();
        for (float[] p : at) r.addPin(PuppetPin.Type.FREE, p[0], p[1]);
        o.setPuppet(r);
    }

    static String said(LinkNames n, String s) {
        StringBuilder b = new StringBuilder();
        for (LinkNames.Entry e : n.find(s)) b.append(b.length() == 0 ? "" : " | ").append(e.label);
        return b.toString();
    }

    static void is(String got, String want, String what) { check(want.equals(got), what + ": " + got); }

    static float[] at(LinkPose p, long t) { return new float[]{p.animatedCenterX(t), p.animatedCenterY(t), p.animatedSizeFraction(t)}; }
    static boolean same(float[] a, float[] b) {
        for (int i = 0; i < a.length; i++) if (Math.abs(a[i] - b[i]) > 1e-4f) return false;
        return true;
    }

    /** "Reset" takes a hand bend away: what follows one of its points stays where it is (12-23). */
    static void resetBend(boolean letGoFirst) {
        FaditorProject p = new FaditorProject("Bend");
        Timeline tl = p.getTimeline();
        SpriteOverlayItem dino = SpriteOverlayItem.create("sheet-1");
        dino.setCenter(0.3f, 0.4f);
        dino.setTimeRange(0, 4000);
        MeshWarpSpec bend = MeshWarpSpec.lattice(2);
        bend.handles()[0] = 0.25f;
        dino.setMesh(bend);
        tl.addSpriteOverlay(dino);
        TextOverlayItem hat = picture(tl, "Hat", 0);
        LinkPose pin = new LinkNames(tl, WORDS).byId(dino.getId() + MeshPinLink.MARK + 0).pose;
        com.fadcam.ui.faditor.links.LinkProps all = new com.fadcam.ui.faditor.links.LinkProps();
        ObjectLinks.link(tl, hat, pin, all, 500, 1f);
        tl.resolveSpaceLinks();
        float[] was = at(hat, 500);
        check(PinNames.isBend(dino), "a hand bend's points are a bend's");
        ObjectLinks.Change gone = letGoFirst ? ObjectLinks.pinGoes(tl, dino.getId(), -1, 500) : null;
        dino.setMesh(null);
        dino.setCenter(0.5f, 0.5f);
        tl.resolveSpaceLinks();
        if (!letGoFirst) { check(!same(at(hat, 500), was), "(control: without it the follower jumps)"); return; }
        check(same(at(hat, 500), was) && hat.getSpaceLink() == null, "a bend reset lets its follower go where it stands");
        dino.setMesh(bend.copy());
        dino.setCenter(0.3f, 0.4f);
        gone.undo.run();
        tl.resolveSpaceLinks();
        check(same(at(hat, 500), was) && hat.getSpaceLink() != null, "Undo: it follows the point again, and nothing moved");
        dino.setCenter(0.4f, 0.4f);
        tl.resolveSpaceLinks();
        check(Math.abs(at(hat, 500)[0] - was[0] - 0.1f) < 1e-3f, "and goes along with it");
    }

    static FaditorProject reopen(FaditorProject p) {
        final java.io.File root = new java.io.File(System.getProperty("java.io.tmpdir"), "linknames-test");
        root.mkdirs();
        ProjectStorage ps = new ProjectStorage(new android.content.Context() {
            @Override public java.io.File getFilesDir() { return root; }
        });
        return ps.fromJson(ps.toJson(p));
    }

    public static void main(String[] a) throws Exception {
        resetBend(false);
        resetBend(true);
        FaditorProject p = new FaditorProject("Names");
        Timeline tl = p.getTimeline();
        TextOverlayItem bob = picture(tl, "Bob", 0), ann = picture(tl, "Ann", 100), hat = picture(tl, "Hat", 200);
        TextOverlayItem hat2 = picture(tl, "hat", 300), plain = picture(tl, null, 400);
        TextOverlayItem hello = title(tl, "Hello there", 500);
        pins(bob, new float[]{0.5f, 0.1f}, new float[]{0.1f, 0.55f}, new float[]{0.9f, 0.55f});
        pins(ann, new float[]{0.5f, 0.1f}, new float[]{0.5f, 0.9f});
        SpriteOverlayItem dino = SpriteOverlayItem.create("sheet-1");
        dino.setTimeRange(600, 3000);
        MeshWarpSpec bend = MeshWarpSpec.lattice(2);
        bend.handles()[0] = 0.05f;
        dino.setMesh(bend);
        tl.addSpriteOverlay(dino);

        // ── names on pins ──
        check(PinNames.count(bob) == 3, "a puppet at rest offers its pins: " + PinNames.count(bob));
        is(PinNames.of(bob, 1), "L.Hand", "a puppet's pin has a name to begin with");
        PinNames.set(bob, 1, "  waving hand ");
        is(PinNames.of(bob, 1), "waving hand", "a puppet's pin takes a name");
        PinNames.set(bob, 1, "");
        check(PinNames.of(bob, 1) == null, "and gives it up again");
        PinNames.set(bob, 1, "L.Hand");
        check(PinNames.of(dino, 4) == null, "a bend's point has none to begin with");
        PinNames.set(dino, 4, "tail");
        is(PinNames.of(dino, 4), "tail", "a bend's point takes one");
        is(PinNames.of(dino.copyWithNewId("d2"), 4), "tail", "it is on the copy too");
        TextOverlayItem bobCopy = bob.copyWithNewId("b2");
        PinNames.set(bobCopy, 1, "other");
        is(PinNames.of(bob, 1), "L.Hand", "a copy's names are its own");
        FaditorProject again = reopen(p);
        is(PinNames.of(again.getTimeline().getTextOverlays().get(0), 1), "L.Hand", "a puppet's name is saved");
        is(PinNames.of(again.getTimeline().getSpriteOverlays().get(0), 4), "tail", "a bend's name is saved");
        PinNames.set(dino, 4, null);
        check(!String.valueOf(dino.getMesh().toJson()).contains("\"hn\""), "a bend with no names is saved as it always was");
        PinNames.set(dino, 4, "tail");

        ObjectLinks.Change named = PinNames.rename(bob, 2, "waving");
        is(PinNames.of(bob, 2), "waving", "renamed");
        bob.setPuppet(bob.getPuppet().copy());                    // (as another Undo step leaves it)
        named.undo.run();
        check("R.Hand".equals(PinNames.of(bob, 2)) && !bob.getPuppet().pin(2).nameIsMine, "Undo puts the name back, and that nobody chose it");
        named.redo.run();
        is(PinNames.of(bob, 2), "waving", "Redo");
        named.undo.run();
        check(PinNames.rename(bob, 2, "R.Hand") == null, "the same name is no change");
        ObjectLinks.Change bendNamed = PinNames.rename(dino, 4, "nose");
        bendNamed.undo.run();
        is(PinNames.of(dino, 4), "tail", "a bend's name goes back too");

        // ── the list ──
        LinkNames n = new LinkNames(tl, WORDS);
        StringBuilder all = new StringBuilder();
        for (LinkNames.Entry e : n.objects()) all.append(e.name).append(e.pins.isEmpty() ? "" : "[" + e.pins.size() + "]").append("; ");
        is(all.toString(), "Bob[3]; Ann[2]; Hat (1); hat (2); Picture; Hello there; Dino[9]; ", "objects by when they come in, pins under them, same names told apart");
        PinNames.set(bob, 0, "Hat (1)");
        TextOverlayItem third = picture(tl, "Hat (1)", 700);
        is(new LinkNames(tl, WORDS).label(hat), "Hat (2)", "a number somebody already uses is passed over");
        tl.removeTextOverlay(third);
        PinNames.set(bob, 0, "Head");
        n = new LinkNames(tl, WORDS);

        // ── the one a person means ──
        is(said(n, "Bob"), "Bob", "Bob is Bob, not his hand");
        is(said(n, "Bob's left hand"), "Bob, L.Hand", "Bob's left hand");
        is(said(n, "the left hand of Bob"), "Bob, L.Hand", "said the other way round");
        is(said(n, "bob\u2019s l hand"), "Bob, L.Hand", "with a curly apostrophe");
        is(said(n, "left hand"), "Bob, L.Hand", "only one thing has a left hand");
        is(said(n, "head"), "Bob, Head | Ann, Head", "two heads: ask");
        is(said(n, "the hat"), "Hat (1) | hat (2)", "two hats: ask");
        is(said(n, "Hat (2)"), "hat (2)", "the second hat");
        is(said(n, "the picture Bob"), "Bob", "with its kind in front");
        is(said(n, "dino pin 3"), "Dino, Pin 3", "a pin by number");
        is(said(n, "dino tail"), "Dino, tail", "a bend's point by name");
        is(said(n, "hello"), "Hello there", "a title by its words");
        is(said(n, "Zoe"), "", "nobody of that name");
        is(said(n, "the"), "", "nothing said");
        is(said(n, bob.getId() + MeshPinLink.MARK + 2), "Bob, R.Hand", "an id");
        hello.setName("Greeting");
        n = new LinkNames(tl, WORDS);
        is(said(n, "greeting") + " / " + said(n, "hello there"), "Greeting / Greeting", "a named title goes by both");

        // ── links by name ──
        com.fadcam.ui.faditor.links.LinkProps props = new com.fadcam.ui.faditor.links.LinkProps();
        float asp = 9f / 16f;
        tl.setLinkFrameAspect(asp);
        String left = bob.getId() + MeshPinLink.MARK + 1, right = bob.getId() + MeshPinLink.MARK + 2;
        LinkPose pinL = tl.linkPoseById(left);
        check(Math.abs(pinL.animatedCenterX(500) - bob.animatedCenterX(500)) > 0.05f, "a resting puppet's hand is at the hand, not in the middle");
        float[] was = at(hat, 500);
        ObjectLinks.Change ch = ObjectLinks.link(tl, hat, pinL, props, 500, asp);
        check(same(was, at(hat, 500)), "linking moves nothing");
        check(ObjectLinks.timeLinkOf(tl, hat.getId()) != null, "Timing is on, so it moves in time with the picture the pin is on");
        bob.setCenter(0.6f, 0.4f);
        check(!same(was, at(hat, 500)), "the hat goes with the hand");
        bob.setCenter(0.4f, 0.5f);
        ch.undo.run(); tl.resolveSpaceLinks();
        check(hat.getSpaceLink() == null && ObjectLinks.timeLinkOf(tl, hat.getId()) == null, "undone");
        ch.redo.run(); tl.resolveSpaceLinks();
        is(hat.getSpaceLink().parentId, left, "done again");
        check(ObjectLinks.refusal(tl, bob, tl.linkPoseById(left)) == ObjectLinks.No.ITSELF, "Bob cannot follow his own hand");
        check(ObjectLinks.refusal(tl, bob, hat) == ObjectLinks.No.LOOP, "nor his hat");
        check(ObjectLinks.refusal(tl, ann, hat) == null, "Ann can");

        // ── a pin taken away ──
        ObjectLinks.link(tl, hat2, tl.linkPoseById(right), props, 500, asp);
        float[] h1 = at(hat, 500), h2 = at(hat2, 500);
        ObjectLinks.Change gone = ObjectLinks.pinGoes(tl, bob.getId(), 1, 500);
        PuppetRig before = bob.getPuppet().copy();
        bob.getPuppet().removePin(1);
        tl.resolveSpaceLinks();
        check(hat.getSpaceLink() == null && same(h1, at(hat, 500)), "what followed the pin stays where it was, free");
        is(hat2.getSpaceLink().parentId, left, "what followed the next pin still follows that pin, by its new number");
        check(same(h2, at(hat2, 500)), "and has not moved");
        bob.setPuppet(before);
        gone.undo.run(); tl.resolveSpaceLinks();
        check(left.equals(hat.getSpaceLink().parentId) && right.equals(hat2.getSpaceLink().parentId), "one Undo puts both back");
        check(ObjectLinks.pinGoes(tl, ann.getId(), 0, 500) == null, "a pin nobody follows is nobody's business");
        hat2.getSpaceLink().putSwitch(900, left);
        tl.resolveSpaceLinks();
        ObjectLinks.pinGoes(tl, bob.getId(), 1, 500);
        check(hat2.getSpaceLink().switches.size() == 1 && hat2.getSpaceLink().switches.get(0).letsGo(), "a handoff to that pin becomes a letting go");

        // ── letting go ──
        float[] h = at(hat2, 500);
        List<LinkFollower> one = new ArrayList<>();
        one.add(hat2);
        ObjectLinks.Change free = ObjectLinks.unlink(tl, one, 500);
        check(free != null && hat2.getSpaceLink() == null && same(h, at(hat2, 500)), "let go, it stays where it is");
        check(ObjectLinks.unlink(tl, one, 500) == null, "nothing to let go of twice");

        System.out.println(fails == 0 ? "ALL PASS (" + passes + ")" : fails + " failed, " + passes + " passed");
        System.exit(fails == 0 ? 0 : 1);
    }
}
