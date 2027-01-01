package com.fadcam.looks;

import android.graphics.Bitmap;
import android.graphics.RectF;
import android.net.Uri;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.joyfolder.DocText;
import com.fadcam.joyfolder.JoyFolder;
import com.fadcam.joyfolder.JoyFs;
import com.fadcam.joyfolder.android.JoyFolderHome;
import com.fadcam.ui.faditor.model.DocObject;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.GeneratedSource;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.project.ProjectStorage;
import com.fadcam.ui.faditor.slides.SlideRenderer;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

import cc.joycreator.avatar.emu.JoyFolderForWalks;

/**
 * STATE walk, STU-maskwhere: a mask on a DOCUMENT and on a CARD on top, set with the Mask tab's own buttons in their drawers. Over a
 * yellow picture on a blue film: the paused preview shows the object inside the mask and what lies under it outside, closing the drawer
 * is one Undo step, the mask is there after leaving Studio and coming back, and the film's frames are the preview's.
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkMaskPagesTest {
    private static final long[] AT = {500, 2000, 3500};
    private static final String WORDS = "TEST mask walk.md";

    private static FaditorProject film(String name) throws Exception {
        FaditorProject p = StateWalkMaskHand.film("mask " + name, 4000);
        StateWalkMaskHand.picture(p, "under", StateWalkMaskHand.YELLOW, 0.5f, 0.35f, 0.3f, 1, 0, 4000);
        return p;
    }

    private interface Made { TextOverlayItem in(FaditorProject p) throws Exception; }

    private static void walk(StateWalkMaskHand h, String name, Made made) throws Exception {
        h.open(film(name + " without"));
        Bitmap[] without = h.previews("0-without", AT);
        FaditorProject p = film(name + " with");
        TextOverlayItem o = made.in(p);
        o.setName("red");
        o.setLayerId("red");
        o.setTimeRange(0, 4000);
        p.getTimeline().addTextOverlay(o);
        p.getTimeline().getOrCreateTrackFlags("red").zIndex = 3;
        h.open(p);
        Bitmap[] with = h.previews("1-unmasked", AT);

        h.playhead(2000);
        int before = h.steps();
        h.maskTab(h.item("red").getId(), 0.5f, 0.5f, true);
        h.look.shot("mask-tab");
        h.addMask(50, 50, 16, 40);
        h.look.shot("mask-set");
        Bitmap[] masked = h.previews("2-masked", AT);
        judge(h, "2-masked", masked, with, without);
        int after = h.steps();
        h.look.step("one-undo-step", () -> {
            if (after != before + 1) throw new AssertionError("the mask took " + (after - before) + " Undo steps");
            h.undoTo(before);
            h.same("undone", h.previews("3-undone", new long[] {2000})[0], with[1]);
            h.redoTo(after);
        });
        h.look.step("film", () -> h.filmIsThePreview(inReach(h.export()), "4-film", AT, masked));
        h.leaveAndReopen();
        judge(h, "5-reopened", h.previews("5-reopened", AT), with, without);
        h.end();
    }

    /** With a Joy Creator folder chosen the film is made in there, and the app says only its name: read it from a copy. */
    private static String inReach(String film) throws Exception {
        if (film.contains("/")) return film;
        File copy = new File(Look.app().getCacheDir(), film);
        onFolder(f -> Files.write(copy.toPath(), f.readAll(film)));
        return copy.getPath();
    }

    private static void judge(StateWalkMaskHand h, String what, Bitmap[] seen, Bitmap[] with, Bitmap[] without) {
        RectF mask = StateWalkMaskHand.mask(50, 50, 16, 40);
        for (int i = 0; i < AT.length; i++) {
            int k = i;
            h.look.step(what + "-" + AT[i], () -> h.masked(what + "-" + AT[k], seen[k], with[k], without[k], mask, false));
        }
    }

    @Test public void aDocument() throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-mask-document")) {
            JoyFolderForWalks.choose(Look.app());
            // Longer than its box: under a shorter page the preview leaves the box empty and the film fills it (seen in run 53127516047), which is not the mask's doing
            StringBuilder words = new StringBuilder("# A page to mask\n\nWords in the middle of the page, enough of them to fill it.\n\n");
            for (int i = 1; i <= 30; i++) words.append("- ").append(i).append('\n');
            onFolder(f -> DocText.saveAs(f, WORDS, words.toString(), null));
            try {
                walk(h, "document", p -> {
                    TextOverlayItem o = new TextOverlayItem("", 0xFFFFFFFF, 0.5f, 0.5f, 0.8f, 0f);
                    o.setDocObject(new DocObject(WORDS));
                    return o;
                });
            } finally {
                onFolder(f -> {
                    f.fs.delete(WORDS);
                    for (JoyFs.Entry e : f.fs.list("")) if (e.name.startsWith("TEST walk mask document") && e.name.endsWith(".mp4")) f.fs.delete(e.name);
                });
            }
        }
    }

    @Test public void aCardOnTop() throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-mask-card")) {
            walk(h, "card", p -> {
                File room = new ProjectStorage(Look.app()).projectDir(p.getId()), slides = new File(room, "slides");
                if (!slides.isDirectory() && !slides.mkdirs()) throw new AssertionError("no folder for the card");
                File page = new File(slides, "mask.html");
                Files.write(page.toPath(), ("<!doctype html><html><head><meta charset=\"utf-8\"><style>html,body{margin:0;background:#c02020;color:#fff}#stage{width:960px;height:540px;"
                        + "position:relative;overflow:hidden}#label{font-size:120px}</style></head><body><div id=\"stage\"><div id=\"label\">CARD</div></div><script src=\"gsap.min.js\"></script>"
                        + "<script src=\"faditor_runtime.js\"></script><script>const tl = gsap.timeline({ paused: true });tl.to('#label', { x: 300, duration: 1, ease: 'none' });"
                        + "Faditor.register(tl, 1000);</script></body></html>").getBytes(StandardCharsets.UTF_8));
                TextOverlayItem o = new TextOverlayItem("card", 0xFFFFFFFF, 0.5f, 0.5f, 0.6f, 0f);
                o.setGeneratedSource(new GeneratedSource(GeneratedSource.MODE_OVERLAY, Uri.fromFile(page).toString(), "maskwalk", 1000, 960, 540));
                String why = SlideRenderer.renderOverlayOne(Look.app(), room, o);
                if (why != null) throw new AssertionError("NOTHING PROVEN: the card was not drawn: " + why);
                return o;
            });
        }
    }

    private interface OnFolder { void go(JoyFolder f) throws Exception; }

    private static void onFolder(OnFolder what) throws Exception {
        JoyFolderHome.io().submit(() -> {
            JoyFolder f = JoyFolderHome.open(Look.app());
            if (f == null) throw new AssertionError("NOTHING PROVEN: no Joy Creator folder");
            what.go(f);
            return null;
        }).get();
    }
}