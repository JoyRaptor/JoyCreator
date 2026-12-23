import com.fadcam.markdoc.DocLayout;
import com.fadcam.markdoc.DocLooks;
import com.fadcam.markdoc.DocScroll;
import com.fadcam.markdoc.MdParser;
import com.fadcam.markdoc.TextMeasurer;
import com.fadcam.ui.faditor.doc.DocWindow;
import com.fadcam.ui.faditor.model.DocObject;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.project.ProjectStorage;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.nio.file.Files;
import java.util.List;

/**
 * DOC-1j/k/s, off device: a Studio document object through the REAL model, ProjectStorage save/load, the overlay copy, and
 * the window math the preview and export share (DocWindow), on the real Markdown engine with a fixed fake measurer.
 * Storage harness of run-workloss.sh.
 */
public class DocObjectTest extends WorkLossStorageTest {

    static final TextMeasurer FAKE = new TextMeasurer() {
        @Override public float width(String text, Font font) { return text.length() * font.size * 0.5f; }
        @Override public float lineHeight(Font font) { return font.size * 1.25f; }
    };

    static boolean near(float a, float b) {
        return Math.abs(a - b) < 0.01f;
    }

    /** Within half a page px: the window's scroll is whole px (the preview's strips are placed at a rounded scroll). */
    static boolean px(float a, float b) {
        return Math.abs(a - b) <= 0.5f;
    }

    public static void main(String[] args) throws Exception {
        root = Files.createTempDirectory("doc-object").toFile();

        // ── the model ──
        DocObject d = new DocObject("Talks/Intro.md");
        check(DocObject.DEFAULT_LOOK.equals(d.lookKey) && d.background && d.textSize == 1f,
                "a new document wears Clean dark, background on, text as made");
        check(d.at(DocObject.PROGRESS, 500) == 0f && d.at(DocObject.ZOOM, 0) == 1f && d.at(DocObject.ASPECT, 0) == DocObject.DEFAULT_ASPECT,
                "defaults: top of the page, no zoom, a portrait page");
        d.set(DocObject.PROGRESS, 7f);
        d.set(DocObject.ZOOM, 0.2f);
        check(d.get(DocObject.PROGRESS) == 1f && d.get(DocObject.ZOOM) == 1f, "values are kept in range");
        d.set(DocObject.PROGRESS, 0f);
        d.setAt(DocObject.PROGRESS, 2000, 0.4f);
        check(!d.hasKeys(DocObject.PROGRESS) && d.get(DocObject.PROGRESS) == 0.4f,
                "with no keys, a row's change sets the value for the whole object");

        // two keys = two scroll positions, eased between (the owner's addition)
        d.keyAt(DocObject.PROGRESS, 1000, 0f);
        d.keyAt(DocObject.PROGRESS, 5000, 1f);
        float mid = d.at(DocObject.PROGRESS, 3000);
        check(d.at(DocObject.PROGRESS, 0) == 0f && d.at(DocObject.PROGRESS, 1000) == 0f && d.at(DocObject.PROGRESS, 9000) == 1f,
                "progress keys: before the first key it holds the first, after the last it holds the last");
        check(near(mid, 0.5f), "progress keys: halfway in time is halfway down the page (" + mid + ")");
        float q = d.at(DocObject.PROGRESS, 2000);
        check(q > 0f && q < 0.25f, "progress keys ease in (a quarter of the time is less than a quarter of the way: " + q + ")");
        d.setAt(DocObject.PROGRESS, 3000, 0.8f);
        check(d.keys().get(DocObject.PROGRESS).keyframes.size() == 3 && near(d.at(DocObject.PROGRESS, 3000), 0.8f),
                "once keyed, a row's change adds a key at the playhead");
        check(d.isAnimated(), "a keyed document moves with time");

        // ── saved form ──
        d.lookKey = "builtin:paper";
        d.background = false;
        d.setTextSize(1.5f);
        d.keyAt(DocObject.ZOOM, 0, 2f);
        JsonObject j = d.toJson();
        DocObject back = DocObject.fromJson(JsonParser.parseString(j.toString()).getAsJsonObject());
        check(back != null && back.equals(d), "a document's settings and keys survive its saved form");
        check(back != null && near(back.at(DocObject.PROGRESS, 3000), 0.8f) && back.at(DocObject.ZOOM, 9000) == 2f,
                "keys read back play the same");
        String plain = new DocObject("a.md").toJson().toString();
        check(plain.equals("{\"rel\":\"a.md\"}"), "a document at its defaults saves only its file (" + plain + ")");
        JsonObject bad = JsonParser.parseString("{\"rel\":\"b.md\",\"look\":\"folder:Supplies/Looks/x.css\",\"progress\":\"oops\","
                + "\"keys\":{\"progress\":[{\"t\":0,\"v\":0.5,\"e\":\"EASE_IN_OUT\"},{\"bad\":1}],\"wobble\":[{\"t\":0,\"v\":3}]}}").getAsJsonObject();
        DocObject tol = DocObject.fromJson(bad);
        check(tol != null && "folder:Supplies/Looks/x.css".equals(tol.lookKey) && near(tol.at(DocObject.PROGRESS, 0), 0.5f)
                        && tol.keys().get("doc_wobble") == null,
                "a damaged block keeps what it can read and drops the rest");
        check(DocObject.fromJson(JsonParser.parseString("{\"look\":\"x\"}").getAsJsonObject()) == null,
                "no file named: not a document");

        // ── on the overlay: copy and project file ──
        FaditorProject project = video("Doc");
        TextOverlayItem o = new TextOverlayItem("", 0xFFFFFFFF, 0.5f, 0.5f, 0.6f, 0f);
        o.setTimeRange(0, 8000);
        o.setDocObject(d);
        project.getTimeline().addTextOverlay(o);
        check(o.isDocument() && !o.isImage() && !o.isGeneratedSlide(), "an overlay with a document is a document, not text or a picture");
        TextOverlayItem dup = o.copyWithNewId("dup");
        check(dup.getDocObject() != null && dup.getDocObject() != o.getDocObject() && dup.getDocObject().equals(d),
                "a duplicate carries its own copy of the document");
        dup.getDocObject().keyAt(DocObject.PROGRESS, 4000, 0.1f);
        check(!dup.getDocObject().equals(o.getDocObject()), "keying the duplicate leaves the original alone");

        ProjectStorage disk = storage();
        disk.save(project);
        FaditorProject reopened = storage().load(project.getId());
        TextOverlayItem ro = reopened == null || reopened.getTimeline().getTextOverlays().isEmpty() ? null
                : reopened.getTimeline().getTextOverlays().get(0);
        check(ro != null && ro.isDocument() && d.equals(ro.getDocObject()), "the document survives save and reopen");
        FaditorProject words = video("Words");
        TextOverlayItem t = new TextOverlayItem("Hello", 0xFFFFFFFF, 0.5f, 0.5f, 0.1f, 0f);
        words.getTimeline().addTextOverlay(t);
        check(!disk.toJson(words).contains("\"doc\""), "a text box saves no document field (older projects unchanged)");

        // ── DOC-1m: a TextLab look on the headings ──
        DocObject hl = new DocObject("Notes/Talk.md");
        check(hl.headingLook == null && !hl.toJson().has("head"), "a new document's headings are plain (nothing saved for them)");
        hl.headingLook = cc.joycreator.textlab.TitleLook.of("builtin:neon", "Neon", "{\"fill\":\"#00e5ff\",\"glow\":0.6}");
        hl.headingLook.light = cc.joycreator.textlab.TitleLook.STILL;
        DocObject hlBack = DocObject.fromJson(hl.toJson());
        check(hlBack != null && hlBack.headingLook != null && "builtin:neon".equals(hlBack.headingLook.key)
                        && hlBack.headingLook.signature().equals(hl.headingLook.signature()) && hlBack.equals(hl),
                "the heading look survives the document's saved form");
        check(!hl.equals(new DocObject("Notes/Talk.md")), "a heading look makes the document differ (undo sees the change)");
        DocObject hlCopy = hl.copy();
        hlCopy.headingLook.light = cc.joycreator.textlab.TitleLook.SWAY;
        check(hl.headingLook.light.equals(cc.joycreator.textlab.TitleLook.STILL), "a copy's heading look is its own (undo snapshots stay put)");
        hlCopy.headingLook = null;
        check(hl.headingLook != null && !hlCopy.toJson().has("head"), "plain again on the copy: nothing saved, the original keeps its look");
        DocObject hlBad = DocObject.fromJson(JsonParser.parseString("{\"rel\":\"a.md\",\"head\":7,\"text\":2}").getAsJsonObject());
        check(hlBad != null && hlBad.headingLook == null && hlBad.textSize == 2f, "an unreadable heading look reads as plain and loses nothing else");
        FaditorProject hp = video("Heads");
        TextOverlayItem ho = new TextOverlayItem("", 0xFFFFFFFF, 0.5f, 0.5f, 0.3f, 0f);
        ho.setDocObject(hl.copy());
        hp.getTimeline().addTextOverlay(ho);
        disk.save(hp);
        FaditorProject hpBack = storage().load(hp.getId());
        TextOverlayItem hro = hpBack == null || hpBack.getTimeline().getTextOverlays().isEmpty() ? null
                : hpBack.getTimeline().getTextOverlays().get(0);
        check(hro != null && hro.getDocObject() != null && hl.equals(hro.getDocObject())
                        && hro.getTextLook() == null,
                "the heading look survives save and reopen, on the document and not as a title look");

        // ── DOC-1m: a VisLab look behind the words ──
        DocObject vb = new DocObject("Notes/Talk.md");
        check(vb.visLook == null && !vb.toJson().has("vis") && vb.pageColour() && !vb.underColour(),
                "a new document has the page's own colour behind its words (nothing saved for a VisLab look)");
        vb.visLook = "neon-tunnel";
        check(!vb.pageColour() && vb.underColour(),
                "with a VisLab look the page is laid out clear and its colour is painted under the look (colour, look, words)");
        DocObject vbBack = DocObject.fromJson(JsonParser.parseString(vb.toJson().toString()).getAsJsonObject());
        check(vbBack != null && "neon-tunnel".equals(vbBack.visLook) && vbBack.equals(vb),
                "the VisLab background survives the document's saved form");
        check(!vb.equals(new DocObject("Notes/Talk.md")), "a VisLab background makes the document differ (undo sees the change)");
        DocObject vbCopy = vb.copy();
        check("neon-tunnel".equals(vbCopy.visLook) && vbCopy.equals(vb), "a copy carries the VisLab background (undo snapshots keep it)");
        vbCopy.visLook = null;
        check("neon-tunnel".equals(vb.visLook) && !vbCopy.toJson().has("vis"), "a copy's VisLab background is its own");
        vb.background = false;
        check(!vb.pageColour() && !vb.underColour() && "neon-tunnel".equals(vb.visLook),
                "Page background off: the VisLab look sits on the video, no page colour under it");
        vb.background = true;
        DocObject vbBad = DocObject.fromJson(JsonParser.parseString("{\"rel\":\"a.md\",\"vis\":{},\"text\":2}").getAsJsonObject());
        check(vbBad != null && vbBad.visLook == null && vbBad.textSize == 2f, "an unreadable VisLab background reads as none and loses nothing else");
        FaditorProject vp = video("VisBack");
        TextOverlayItem vo = new TextOverlayItem("", 0xFFFFFFFF, 0.5f, 0.5f, 0.3f, 0f);
        vo.setDocObject(vb.copy());
        vp.getTimeline().addTextOverlay(vo);
        disk.save(vp);
        FaditorProject vpBack = storage().load(vp.getId());
        TextOverlayItem vro = vpBack == null || vpBack.getTimeline().getTextOverlays().isEmpty() ? null
                : vpBack.getTimeline().getTextOverlays().get(0);
        check(vro != null && vro.getDocObject() != null && "neon-tunnel".equals(vro.getDocObject().visLook),
                "the VisLab background survives save and reopen");

        // ── DOC-1m: what the background hears (preview and export ask the same) ──
        FaditorProject sp = video("Sound");   // a 10 s video clip from 0
        com.fadcam.ui.faditor.doc.DocVisSound.Heard h1 = com.fadcam.ui.faditor.doc.DocVisSound.at(sp.getTimeline(), 2500L);
        check(h1 != null && h1.uri.toString().endsWith("a.mp4") && h1.sourceMs == 2500L, "with no song, the video clip's sound at that place");
        check(com.fadcam.ui.faditor.doc.DocVisSound.at(sp.getTimeline(), 12_000L) == null, "past every sound: nothing heard (the look keeps its own clock)");
        com.fadcam.ui.faditor.model.AudioClip song = new com.fadcam.ui.faditor.model.AudioClip(android.net.Uri.parse("file:///sdcard/Music/song.m4a"), 60_000L);
        song.setInPointMs(500L);
        song.setOffsetMs(1000L);
        sp.getTimeline().addAudioClip(song);
        com.fadcam.ui.faditor.doc.DocVisSound.Heard h2 = com.fadcam.ui.faditor.doc.DocVisSound.at(sp.getTimeline(), 2500L);
        check(h2 != null && h2.uri.toString().endsWith("song.m4a") && h2.sourceMs == 2000L, "the song under the moment wins, at its own place (trim and offset)");
        com.fadcam.ui.faditor.doc.DocVisSound.Heard h3 = com.fadcam.ui.faditor.doc.DocVisSound.at(sp.getTimeline(), 500L);
        check(h3 != null && h3.uri.toString().endsWith("a.mp4"), "before the song starts, the clip's sound");
        check(com.fadcam.ui.faditor.doc.DocVisSound.at(sp.getTimeline(), 61_600L) == null, "after the song ends (and past the clip): nothing heard");
        sp.getTimeline().getClip(0).setAudioMuted(true);
        check(com.fadcam.ui.faditor.doc.DocVisSound.at(sp.getTimeline(), 500L) == null, "a muted clip is not heard");
        FaditorProject fast = video("Fast");
        fast.getTimeline().getClip(0).setSpeedMultiplier(2f);
        com.fadcam.ui.faditor.doc.DocVisSound.Heard h4 = com.fadcam.ui.faditor.doc.DocVisSound.at(fast.getTimeline(), 1000L);
        check(h4 != null && h4.sourceMs == 2000L, "a clip at double speed is heard twice as far in");

        // ── the window: one authority for preview and export ──
        StringBuilder md = new StringBuilder();
        for (int s = 1; s <= 6; s++) {
            md.append("# Part ").append(s).append("\n\n");
            for (int p = 0; p < 6; p++) md.append("Words that wrap across the page so the document is several windows tall. ");
            md.append("\n\n");
        }
        com.fadcam.markdoc.DocLook look = DocLooks.cleanDark();
        float lw = DocWindow.layoutWidth(1f);
        DocLayout lay = DocLayout.of(MdParser.parse(md.toString()), lw, look.style(DocWindow.REF_WIDTH), look.measurer(FAKE));
        check(lw == DocWindow.REF_WIDTH && DocWindow.layoutWidth(2f) == DocWindow.REF_WIDTH / 2f
                && DocWindow.layoutWidth(99f) == DocWindow.REF_WIDTH / DocObject.MAX_TEXT, "text size narrows the page, in range");
        DocWindow top = DocWindow.of(lay, 600f, 1f, 0.75f, 0f);
        DocWindow end = DocWindow.of(lay, 600f, 1f, 0.75f, 1f);
        check(top.scroll == 0f && px(end.scroll + end.viewH, lay.height) && end.scroll == Math.round(end.scroll), "progress 0 shows the top, 1 shows the end (scroll in whole px)");
        check(near(top.boxW, 450f) && near(top.viewW, lw) && near(top.viewH, lw / 0.75f) && top.x0 == 0f,
                "the box is the item's height by the aspect; the whole page width shows");
        DocWindow small = DocWindow.of(lay, 300f, 1f, 0.75f, 0.37f);
        DocWindow big = DocWindow.of(lay, 2160f, 1f, 0.75f, 0.37f);
        check(near(small.scroll, big.scroll) && near(small.viewH, big.viewH) && near(big.scale / small.scale, 7.2f),
                "the preview's small box and a 4K export show the same part of the page, only scaled");
        DocWindow z = DocWindow.of(lay, 600f, 2f, 0.75f, 0f);
        check(near(z.viewW, lw / 2f) && near(z.x0, lw / 4f) && near(z.scale, 2f * top.scale) && near(z.boxW, top.boxW),
                "zoom 2 shows half the width about the centre, twice as big, in the same box");
        DocWindow wide = DocWindow.of(lay, 600f, 1f, 2f, 0f);
        check(near(wide.boxW, 1200f) && near(wide.viewH, lw / 2f), "a wide aspect makes a wide, short window");

        // the Outline tab: a heading's progress puts that heading at the top of the window
        float vh = DocWindow.viewHeight(lay, 1f, 0.75f);
        List<DocScroll.OutlineEntry> outline = DocScroll.outline(lay, vh);
        check(outline.size() == 6 && "Part 3".equals(outline.get(2).title), "the outline lists the headings in order");
        DocScroll.OutlineEntry e3 = outline.get(2);
        DocWindow at3 = DocWindow.of(lay, 600f, 1f, 0.75f, e3.progress);
        check(px(at3.scroll, lay.headings.get(2).y) || px(at3.scroll, DocScroll.max(lay, vh)),
                "jumping to a heading's progress puts the heading at the window's top (" + at3.scroll + " vs " + lay.headings.get(2).y + ")");
        DocObject jump = new DocObject("x.md");
        jump.keyAt(DocObject.PROGRESS, 2500, e3.progress);
        check(near(DocWindow.at(lay, jump, 600f, 2500).scroll, at3.scroll), "a key from the outline lands on that heading");

        // ── 12-23: the file is edited (or its text made bigger) after the glide was set: a key stays at its heading ──
        String longer = md.toString().replace("# Part 2\n", "# Before\n\nA whole new part, some lines long.\n\n- one\n- two\n- three\n\n# Part 2\n");
        DocLayout edited = DocLayout.of(MdParser.parse(longer), lw, look.style(DocWindow.REF_WIDTH), look.measurer(FAKE));
        DocLayout bigger = DocLayout.of(MdParser.parse(md.toString()), lw / 1.5f, look.style(DocWindow.REF_WIDTH), look.measurer(FAKE));
        DocObject glide = new DocObject("x.md");
        glide.placeOn(lay);
        glide.keyAt(DocObject.PROGRESS, 0, 0f);
        glide.keyAt(DocObject.PROGRESS, 2500, e3.progress);
        check(px(DocWindow.at(lay, glide, 600f, 2500).scroll, lay.headings.get(2).y), "on the page it was set on, the glide ends at Part 3");
        check(px(DocWindow.at(edited, glide, 600f, 2500).scroll, edited.headings.get(3).y), "a part added above: it still ends at Part 3");
        check(px(DocWindow.at(bigger, glide, 600f, 2500).scroll, bigger.headings.get(2).y), "bigger text: it still ends at Part 3");
        check(DocWindow.at(edited, glide, 600f, 0).scroll == 0f, "the top stays the top");
        DocObject saved = DocObject.fromJson(glide.toJson());
        check(px(DocWindow.at(edited, saved, 600f, 2500).scroll, edited.headings.get(3).y), "it is saved with the project");
        glide.placeOn(edited);
        glide.keyAt(DocObject.PROGRESS, 5000, DocScroll.outline(edited, vh).get(4).progress);
        check(px(DocWindow.at(edited, glide, 600f, 2500).scroll, edited.headings.get(3).y) && px(DocWindow.at(edited, glide, 600f, 5000).scroll, edited.headings.get(4).y),
                "a key added on the edited page: the old ones stay at their words too");

        DocObject go = new DocObject("x.md");
        go.placeOn(lay);
        go.glideTo(4000, e3.progress);
        check(go.at(DocObject.PROGRESS, 2900) == 0f && near(go.at(DocObject.PROGRESS, 4000), e3.progress)
                && go.at(DocObject.PROGRESS, 3500) > 0f && go.at(DocObject.PROGRESS, 3500) < e3.progress, "a heading tapped at 4 s: the page waits, then glides there and arrives at 4 s");
        go.glideTo(8000, outline.get(4).progress);
        check(near(go.at(DocObject.PROGRESS, 6900), e3.progress) && near(go.at(DocObject.PROGRESS, 8000), outline.get(4).progress), "the next one waits at Part 3 first");
        go.glideTo(4000, outline.get(1).progress);
        check(near(go.at(DocObject.PROGRESS, 4000), outline.get(1).progress) && go.keys().get(DocObject.PROGRESS).keyframes.size() == 4, "tapping another heading at the same moment changes that place, adds no keys");
        DocObject st0 = new DocObject("x.md");
        st0.glideTo(0, e3.progress);
        check(st0.keys().get(DocObject.PROGRESS).keyframes.size() == 1, "at the start the page simply starts there");

        // ── DOC-1t: the document's keys are the row's diamonds, and a diamond drag undoes them ──
        TextOverlayItem tape = new TextOverlayItem("", 0xFFFFFFFF, 0.5f, 0.5f, 0.6f, 0f);
        tape.setTimeRange(1000, 9000);
        DocObject td = new DocObject("t.md");
        td.keyAt(DocObject.PROGRESS, 1500, 0.2f);
        td.keyAt(DocObject.ZOOM, 3000, 1.5f);
        tape.setDocObject(td);
        java.util.Set<Long> times = new java.util.TreeSet<>();
        int docTracks = 0;
        for (com.fadcam.ui.faditor.keyframe.KeyframeTrack tr : com.fadcam.ui.faditor.layers.RowKeys.tracksOf(tape.getKeyframes(), tape)) {
            if (tr.property.startsWith("doc_")) docTracks++;
            for (com.fadcam.ui.faditor.keyframe.Keyframe k : tr.keyframes) times.add(k.timeMs);
        }
        check(docTracks == 2 && times.contains(1500L) && times.contains(3000L),
                "the row's key tracks include the document's Scroll and Zoom keys (" + times + ")");
        TextOverlayItem plainText = new TextOverlayItem("Hi", 0xFFFFFFFF, 0.5f, 0.5f, 0.1f, 0f);
        check(com.fadcam.ui.faditor.layers.RowKeys.tracksOf(
                plainText.getKeyframes(), plainText).isEmpty(), "a plain text with no keys shows none");
        TextOverlayItem.TransformSnapshot before = tape.snapshotTransform();
        td.keys().get(DocObject.PROGRESS).keyframes.get(0).timeMs = 2200;   // what a diamond drag does to the key
        TextOverlayItem.TransformSnapshot after = tape.snapshotTransform();
        check(!before.matches(after), "a moved document key makes the step worth an undo (snapshots differ)");
        tape.restoreTransform(before);
        check(tape.getDocObject() == td && td.keys().get(DocObject.PROGRESS).keyframes.get(0).timeMs == 1500,
                "undo puts the document key back, in the same document object (an open drawer keeps working)");
        tape.restoreTransform(after);
        check(td.keys().get(DocObject.PROGRESS).keyframes.get(0).timeMs == 2200, "redo moves it again");
        check(tape.snapshotTransform().matches(tape.snapshotTransform()), "an untouched document snapshots equal (a tap records nothing)");

        // a title in a slow look is drawn once its last letter has arrived, and never half blown away
        String title = "Light in the first line";
        java.io.File looks = new java.io.File("app/src/main/assets/textlab/looks");
        if (!looks.isDirectory()) looks = new java.io.File("../../app/src/main/assets/textlab/looks");
        int seen = 0, late = 0;
        for (java.io.File f : looks.listFiles()) {
            if (!f.getName().endsWith(".text.json")) continue;
            String json = new String(java.nio.file.Files.readAllBytes(f.toPath()), java.nio.charset.StandardCharsets.UTF_8);
            cc.joycreator.textlab.TitleLook tl = cc.joycreator.textlab.TitleLook.of(f.getName(), f.getName(), json);
            com.google.gson.JsonObject in = com.google.gson.JsonParser.parseString(json).getAsJsonObject().getAsJsonObject("motion").getAsJsonObject("in");
            com.google.gson.JsonArray rv = in.getAsJsonArray("reveal");
            double lastS = (title.length() - 1) * in.get("each").getAsDouble() + (rv == null ? 0 : rv.get(0).getAsDouble() + rv.get(1).getAsDouble());
            long at = tl.settledMs(title, 3000);
            if (at < 3000 || at < lastS * 1000) check(false, f.getName() + ": the last letter arrives at " + lastS + " s, drawn at " + at + " ms");
            if (at > 3000) late++;
            seen++;
            tl.holdReadable();
            if (tl.hasProgress() && !tl.progressPinned()) check(false, f.getName() + " is left to break up by itself");
        }
        check(seen > 30 && late >= 5, "every built-in look waits for a long title's last letter (" + seen + " looks, " + late + " need longer than 3 s)");
        cc.joycreator.textlab.TitleLook hand = cc.joycreator.textlab.TitleLook.of("h", "h",
                "{\"motion\":{\"in\":{\"each\":0.45,\"time\":0.01,\"reveal\":[0,5.0]}}}");
        check(hand.settledMs("Hi", 3000) == 5850 && hand.settledMs(title, 3000) == 15300, "longer words wait longer");

        System.out.println("DocObjectTest: " + passes + " passed, " + fails + " failed");
        if (fails > 0) System.exit(1);
    }
}
