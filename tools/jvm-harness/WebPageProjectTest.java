import com.fadcam.ui.faditor.model.DocObject;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.google.gson.JsonParser;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.List;

/**
 * P120: a saved web page in a project, through the real ProjectStorage. Two runs over one folder (run-web-page-project.sh):
 * {@code new} is this tree, {@code old} is the same class compiled against the app of another commit, which knows no web page.
 */
public class WebPageProjectTest extends WorkLossStorageTest {

    static int stamp(FaditorProject p) {
        return JsonParser.parseString(storage().toJson(p)).getAsJsonObject().get("schemaVersion").getAsInt();
    }

    static TextOverlayItem item(DocObject d) {
        TextOverlayItem t = new TextOverlayItem("", 0xFFFFFFFF, 0.5f, 0.5f, 0.1f, 0f);
        t.setDocObject(d);
        return t;
    }

    public static void main(String[] args) throws Exception {
        root = new File(args[1]);
        if (args[0].equals("old")) old(); else fresh();
        System.out.println("WebPageProjectTest " + args[0] + ": " + passes + " passed, " + fails + " failed");
        System.exit(fails > 0 || passes == 0 ? 1 : 0);
    }

    /** Today's app meets the project the new one saved. */
    static void old() throws Exception {
        String id = text(new File(root, "id")).trim(), lowered = text(new File(root, "lowered")).trim();
        File json = new File(projectDir(id), "project.json"), page = new File(projectDir(id), "assets/web-1.joypage");
        byte[] was = Files.readAllBytes(json.toPath()), pageWas = Files.readAllBytes(page.toPath());
        long when = json.lastModified();
        System.out.println("the old app knows up to version " + FaditorProject.class.getField("SCHEMA_VERSION").getInt(null));
        com.fadcam.ui.faditor.project.ProjectStorage s = storage();
        FaditorProject p = s.load(id);
        check(p != null, "the old app opens it");
        check(p != null && p.isLoadedFromNewerVersion(), "to look at only");
        if (p != null) {
            p.setName("Changed by the old app");
            check(!s.save(p), "its save is refused");
            s.saveAsync(p);
            s.flushPendingWrites();
        }
        check(java.util.Arrays.equals(was, Files.readAllBytes(json.toPath())) && when == json.lastModified(), "project.json byte for byte, not written again");
        check(java.util.Arrays.equals(pageWas, Files.readAllBytes(page.toPath())), "and the page's file");
        FaditorProject q = s.load(lowered);
        check(q != null && !q.isLoadedFromNewerVersion() && s.save(q), "the project whose page was deleted opens and saves as any other");
    }

    static void fresh() throws Exception {
        // how the earlier versions behave when their last use is taken away
        FaditorProject p = video("Stamps");
        check(stamp(p) == 16, "a new project has the overlap clock, so it is 16 from the start");
        p.getTimeline().setClipsOverlapAtTransitions(false);
        String plain = storage().toJson(p);
        int low = stamp(p);
        TextOverlayItem title = new TextOverlayItem("Hi", 0xFFFFFFFF, 0.5f, 0.5f, 0.1f, 0f);
        p.getTimeline().getTextOverlays().add(title);
        int withTitle = stamp(p);
        title.setTextLook(new cc.joycreator.textlab.TitleLook("a", "b", new com.google.gson.JsonObject()));
        check(stamp(p) == 14, "a title look: 14");
        title.setTextLook(null);
        check(stamp(p) == withTitle, "its last look off: back to " + withTitle);
        p.getTimeline().getTextOverlays().remove(title);
        check(stamp(p) == low && plain.equals(storage().toJson(p)), "the title gone: the same file as before");
        p.setTrueLayerOrder(true);
        check(stamp(p) == 15, "true layer order: 15");
        p.setTrueLayerOrder(false);
        check(stamp(p) == low, "off: back to " + low);
        p.getTimeline().setClipsOverlapAtTransitions(true);
        check(stamp(p) == 16, "overlap clock: 16");
        p.getTimeline().setClipsOverlapAtTransitions(false);
        check(plain.equals(storage().toJson(p)), "off: the same file as before");
        System.out.println("stamps: plain " + low + ", title " + withTitle + ", look 14, order 15, overlap 16");

        // a web page
        p = video("With a page");
        String before = storage().toJson(p);
        check(!before.contains("\"web\""), "a project without a page says nothing of it");
        File dir = projectDir(p.getId()), assets = new File(dir, "assets");
        assets.mkdirs();
        Files.write(new File(assets, "web-1.joypage").toPath(), new byte[]{1, 2, 3});
        DocObject d = DocObject.webPage(dir, "web-1.joypage");
        check(new File(assets, "web-1.joypage").equals(d.webFile()), "its file is in the project");
        d.keyAt(DocObject.PROGRESS, 0, 0f);
        d.keyAt(DocObject.PROGRESS, 1500, 0.4f);
        d.keyAt(DocObject.MARK, 1500, 37f);
        TextOverlayItem it = item(d);
        List<TextOverlayItem> all = p.getTimeline().getTextOverlays();
        TextOverlayItem ordinary = item(new DocObject("Talks/Intro.md"));
        all.add(ordinary);
        check(stamp(p) == 16, "an ordinary document needs no new version");
        all.remove(ordinary);
        all.add(it);
        check(stamp(p) == FaditorProject.WEB_PAGE_SCHEMA_VERSION, "a page: " + FaditorProject.WEB_PAGE_SCHEMA_VERSION + ", was " + stamp(p));
        check(FaditorProject.SCHEMA_VERSION >= FaditorProject.WEB_PAGE_SCHEMA_VERSION, "and this app can open what it saves");
        check(storage().save(p) && storage().save(p), "it saves");

        FaditorProject back = storage().load(p.getId());
        DocObject b = back.getTimeline().getTextOverlays().get(0).getDocObject();
        check(!back.isLoadedFromNewerVersion() && b.equals(d) && b.web, "it opens again the same");
        check(new File(assets, "web-1.joypage").equals(b.webFile()), "and finds its file");
        check(b.keys().get(DocObject.MARK).valueAt(2000L, -1f) == 37f, "with its marker");
        check(d.copy().webFile() != null && d.copy().equals(d), "a copy finds it too");
        String kept = storage().toJson(p);
        check(!kept.contains(root.getName()), "where the project lies on this phone is not saved in it");

        // undo works on snapshots of the project
        FaditorProject undone = storage().fromJson(kept, p.getId());
        check(undone.getTimeline().getTextOverlays().get(0).getDocObject().webFile() != null, "brought back by an undo, it finds its file");

        for (String bad : new String[]{"project://assets/../../other/assets/web-1.joypage", "project://assets/a/b.joypage", "/data/x.joypage",
                "content://x/y.joypage", "project://assets/.joypage", "project://assets/web-1.txt", "file:///sdcard/a.joypage"}) {
            DocObject x = DocObject.fromJson(JsonParser.parseString("{\"rel\":\"" + bad + "\",\"web\":true}").getAsJsonObject());
            x.in(dir);
            check(x.webFile() == null, "only a plain name in the project's own assets: " + bad);
        }
        DocObject odd = DocObject.fromJson(JsonParser.parseString("{\"rel\":\"a.md\",\"web\":{\"x\":1}}").getAsJsonObject());
        check(odd != null && !odd.web, "a strange \"web\" is left alone");

        // the glide to a sentence: Scroll keys as a document's, and the marker as it arrives
        cc.joycreator.webpage.WebPageFile f = cc.joycreator.webpage.WebPageMade.of(new File(assets, "web-2.joypage"));
        com.fadcam.markdoc.DocLayout lay = com.fadcam.markdoc.DocLayout.ofStrips(1080, f.height, 1024, new int[0], new String[0], new float[0]);
        check(lay.lines.size() == f.strips() && lay.height == f.height && lay.lines.get(lay.lines.size() - 1).h == f.stripHeight(f.strips() - 1), "a line for each strip");
        DocObject g = DocObject.webPage(dir, "web-2.joypage");
        cc.joycreator.webpage.WebPageGlide.to(g, lay, f, 2, 3000);
        com.fadcam.ui.faditor.doc.DocWindow w = com.fadcam.ui.faditor.doc.DocWindow.at(lay, g, 800f, 3000);
        check(w.scroll < f.sentence(2).top() && f.sentence(2).bottom() < w.scroll + w.viewH, "at 3 s the sentence is in the window");
        check(com.fadcam.ui.faditor.doc.DocWindow.at(lay, g, 800f, 1900).scroll == 0f, "before the glide the page stands still");
        check(g.keys().get(DocObject.MARK).keyframes.get(0).timeMs == 3000, "the marker begins as it arrives");
        cc.joycreator.webpage.WebPageGlide.to(g, lay, f, 2, 5000);
        check(g.keys().get(DocObject.MARK).keyframes.size() == 1 && g.keys().get(DocObject.MARK).keyframes.get(0).timeMs == 5000, "a sentence is marked once");
        cc.joycreator.webpage.WebPageGlide.to(g, lay, f, 99, 6000);
        check(g.keys().get(DocObject.MARK).keyframes.size() == 1, "no such sentence: nothing");
        DocObject s = DocObject.webPage(dir, "web-2.joypage");
        cc.joycreator.webpage.WebPageGlide.to(s, lay, f, 2, 0);
        check(com.fadcam.ui.faditor.doc.DocWindow.at(lay, s, 800f, 0).scroll == 0f && s.keys().get(DocObject.MARK).keyframes.get(0).timeMs == 1000, "picked at the very start: it sets off there and is seen to glide");
        DocObject half = s.copy();
        half.keys().shiftAll(-1500);
        check(half.isAnimated() && s.keys().get(DocObject.MARK).keyframes.get(0).timeMs == 1000, "the second half of a cut has its own keys");

        // the last page gone
        FaditorProject less = video("Page deleted");
        TextOverlayItem gone = item(d.copy());
        less.getTimeline().getTextOverlays().add(gone);
        TextOverlayItem second = item(d.copy());
        less.getTimeline().getTextOverlays().add(second);
        storage().save(less);
        less.getTimeline().getTextOverlays().remove(gone);
        check(stamp(less) == FaditorProject.WEB_PAGE_SCHEMA_VERSION, "one of two pages deleted: still a project with a page");
        less.getTimeline().getTextOverlays().remove(second);
        check(stamp(less) == 16, "the last page deleted: 16 again, was " + stamp(less));
        storage().save(less);
        less.getTimeline().setClipsOverlapAtTransitions(false);
        check(stamp(less) == low, "and lower when nothing else needs it");

        Files.write(Paths.get(root.getPath(), "id"), p.getId().getBytes());
        Files.write(Paths.get(root.getPath(), "lowered"), less.getId().getBytes());
        travels();
    }

    /** Given to somebody else as a zip: the page goes along whole, and this is what they get of it. */
    static void travels() throws Exception {
        android.content.ContentResolver files = new android.content.ContentResolver() {
            @Override public java.io.InputStream openInputStream(android.net.Uri uri) {
                try { return new java.io.FileInputStream(new File(uri.getPath())); } catch (Exception e) { return null; }
            }
        };
        android.content.Context ctx = new android.content.Context() {
            @Override public File getFilesDir() { return root; }
            @Override public android.content.ContentResolver getContentResolver() { return files; }
        };
        FaditorProject p = new FaditorProject("Travels");
        File dir = new com.fadcam.ui.faditor.project.ProjectStorage(ctx).projectDir(p.getId());
        File page = new File(dir, "assets/web-7.joypage");
        cc.joycreator.webpage.WebPageMade.of(page);
        p.getTimeline().getTextOverlays().add(item(DocObject.webPage(dir, "web-7.joypage")));
        check(new com.fadcam.ui.faditor.project.ProjectStorage(ctx).save(p), "a project with a page is saved");
        File zip = new File(root, "travels.zip");
        com.fadcam.ui.faditor.project.ProjectBundle.ExportResult out = com.fadcam.ui.faditor.project.ProjectBundle.exportToZip(ctx, p.getId(), zip);
        check(out.ok, "it goes into a zip: " + out.error);
        com.fadcam.ui.faditor.project.ProjectBundle.ImportResult in = com.fadcam.ui.faditor.project.ProjectBundle.importFromFile(ctx, zip);
        check(in.ok && !p.getId().equals(in.newProjectId), "and comes out as another project: " + in.error);
        if (!in.ok) return;
        DocObject d = new com.fadcam.ui.faditor.project.ProjectStorage(ctx).load(in.newProjectId).getTimeline().getTextOverlays().get(0).getDocObject();
        File there = d.webFile();
        check(there != null && !there.equals(page) && there.getPath().contains(in.newProjectId), "with a page of its own");
        check(java.util.Arrays.equals(Files.readAllBytes(page.toPath()), Files.readAllBytes(there.toPath())), "byte for byte");
        cc.joycreator.webpage.WebPageFile f = new cc.joycreator.webpage.WebPageFile(there);
        check(f.link.equals("https://example.com/made") && f.title.equals("Made") && f.sentences() == 3, "whoever gets it has the link, the title and the words: " + f.link + " " + f.title);
    }
}
