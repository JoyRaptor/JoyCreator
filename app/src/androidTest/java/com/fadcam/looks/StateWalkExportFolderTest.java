package com.fadcam.looks;

import android.graphics.Bitmap;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.view.View;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.joyfolder.DocText;
import com.fadcam.joyfolder.JoyFolder;
import com.fadcam.joyfolder.JoyFs;
import com.fadcam.joyfolder.android.JoyFolderHome;
import com.fadcam.ui.faditor.model.DocObject;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.TextOverlayItem;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.nio.file.Files;

import cc.joycreator.avatar.emu.JoyFolderAnother;
import cc.joycreator.avatar.emu.JoyFolderForWalks;

/**
 * STATE walk, STU-exportfolder: a film is made in a process of its own that lives on between exports. A Joy Creator folder chosen after
 * the first export, and another one chosen after that, must be the folder the next film is made from and made in: its document is in the
 * picture as in the preview, and the film lies in that folder. A document whose file is gone is named on the finished screen.
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkExportFolderTest {
    private static final long[] AT = {500, 2000};
    private static final String WORDS = "TEST export folder.md", OTHER = "OtherJoy";   // as in FolderChangeTest: a name further down lies under the picker's own bar

    private interface OnFolder { void go(JoyFolder f) throws Exception; }

    private static void onFolder(OnFolder what) throws Exception {
        JoyFolderHome.io().submit(() -> {
            JoyFolder f = JoyFolderHome.open(Look.app());
            if (f == null) throw new AssertionError("NOTHING PROVEN: no Joy Creator folder");
            what.go(f);
            return null;
        }).get();
    }

    /** Longer than its box; {@code line} makes the two folders' documents look different. */
    private static void write(String line) throws Exception {
        StringBuilder words = new StringBuilder("# A page to film\n\n");
        for (int i = 1; i <= 30; i++) words.append(line.isEmpty() ? "- " : "## ").append(i).append(line).append('\n');
        onFolder(f -> DocText.saveAs(f, WORDS, words.toString(), null));
    }

    private static FaditorProject film(String name, boolean document) throws Exception {
        FaditorProject p = StateWalkMaskHand.film("export folder " + name, 3000);
        if (!document) return p;
        TextOverlayItem o = new TextOverlayItem("", 0xFFFFFFFF, 0.5f, 0.5f, 0.8f, 0f);
        o.setDocObject(new DocObject(WORDS));
        o.setName("page");
        o.setLayerId("page");
        o.setTimeRange(0, 3000);
        p.getTimeline().addTextOverlay(o);
        p.getTimeline().getOrCreateTrackFlags("page").zIndex = 3;
        return p;
    }

    /** The film is in the folder chosen now: a copy the walk can read. */
    private static String inFolder(StateWalkMaskHand h, String film) throws Exception {
        h.look.info("the film is " + film);
        String name = film.substring(film.lastIndexOf('/') + 1);
        File copy = new File(Look.app().getCacheDir(), name);
        StringBuilder there = new StringBuilder();
        onFolder(f -> {
            for (JoyFs.Entry e : f.fs.list("")) {
                there.append(e.name).append("; ");
                if (e.name.equals(name)) Files.write(copy.toPath(), f.readAll(name));
            }
        });
        if (film.contains("/") || !copy.isFile()) throw new AssertionError("the film is not in the chosen folder but at " + film + "; the folder holds " + there);
        return copy.getPath();
    }

    /** Where it went and what it shows, each a step of its own: the picture is judged wherever the film lies. */
    private static void filmed(StateWalkMaskHand h, String name, Bitmap[] preview) throws Exception {
        String[] film = new String[1];
        h.look.step(name + "-export", () -> film[0] = h.export());
        if (film[0] == null) return;
        String[] copy = {film[0]};
        h.look.step(name + "-where", () -> copy[0] = inFolder(h, film[0]));
        h.look.step(name + "-picture", () -> {
            long is = StateWalkMaskHand.length(copy[0]), want = h.project().getTimeline().getTotalDurationMs();
            if (Math.abs(is - want) > 150) throw new AssertionError("the film is " + is + " ms long, the project " + want);
            try (MediaMetadataRetriever r = new MediaMetadataRetriever()) {
                if (copy[0].startsWith("content:")) r.setDataSource(Look.app(), Uri.parse(copy[0])); else r.setDataSource(copy[0]);
                for (int i = 0; i < AT.length; i++) {
                    Bitmap b = r.getFrameAtTime(AT[i] * 1000, MediaMetadataRetriever.OPTION_CLOSEST);
                    if (b == null) throw new AssertionError("no picture at " + AT[i] + " ms");
                    Bitmap f = Bitmap.createScaledBitmap(b.copy(Bitmap.Config.ARGB_8888, false), StateWalkMaskHand.W, StateWalkMaskHand.H, true);
                    h.save(f, name + "-film-" + AT[i]);
                    SamePage.must(h.look, name + " at " + AT[i] + " ms", f, preview[i]);
                }
            }
        });
    }

    @Test public void chosenAndChangedBetweenExports() throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-export-folder")) {
            if (JoyFolderHome.isChosen(Look.app())) throw new AssertionError("NOTHING PROVEN: a folder is chosen already");
            h.open(film("before", false));
            Bitmap[] plain = h.previews("0-plain", AT);
            String first = h.export();
            if (!first.contains("/")) throw new AssertionError("NOTHING PROVEN: the first film went into a folder: " + first);

            JoyFolderForWalks.choose(Look.app());
            write("");
            h.open(film("chosen", true));
            Bitmap[] chosen = h.previews("1-chosen", AT);
            seen(plain, chosen);
            filmed(h, "1-chosen", chosen);

            JoyFolderAnother.choose(Look.app(), OTHER);
            write(" and a good many more words on every line of it");
            h.open(film("changed", true));
            Bitmap[] changed = h.previews("2-changed", AT);
            seen(plain, changed);
            seen(chosen, changed);
            filmed(h, "2-changed", changed);

            onFolder(f -> f.fs.delete(WORDS));
            h.open(film("gone", true));
            h.look.step("3-gone-is-named", () -> named(h));
            h.end();
        }
    }

    private static void seen(Bitmap[] a, Bitmap[] b) { SamePage.differ(a[0], b[0]); }

    /** The finished screen itself, before it is left. */
    private static void named(StateWalkMaskHand h) throws Exception {
        h.letGo();
        h.look.tap(h.a.findViewById(R.id.btn_export));
        h.press(h.look.want("Export now", 15_000));
        h.look.waitFor("Export complete", v -> Look.says(v, "Export complete", false), 400_000);
        Look.sleep(1500);
        h.look.shot("gone-export-complete");
        View line = h.look.wantPart("Left out of this film", 5000);
        if (!Look.says(line, WORDS, false)) throw new AssertionError("it is not named: " + ((android.widget.TextView) line).getText());
        Look.back();
        Look.sleep(1500);
    }
}