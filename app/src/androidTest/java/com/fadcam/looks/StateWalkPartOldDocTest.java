package com.fadcam.looks;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Bitmap;
import android.media.MediaMetadataRetriever;

import androidx.core.content.ContextCompat;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.joyfolder.DocText;
import com.fadcam.joyfolder.JoyFolder;
import com.fadcam.joyfolder.android.JoyFolderHome;
import com.fadcam.ui.faditor.export.ExportService;
import com.fadcam.ui.faditor.model.DocObject;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.project.ProjectStorage;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import cc.joycreator.avatar.emu.JoyFolderForWalks;

/**
 * STU-partolddoc: a long film is made in parts, and a part is kept for the next film of the project while nothing in it changed. A
 * document that was changed since must be in the next film as it is now, and a part made while its document was missing is not kept.
 * The parts are made short by the debug door ({@code part_ms}), and looked at where they lie: joining them is FFmpeg's, which does not run on
 * the emulator, so the encoder of the last part is told to stop and each film ends there, its first part made.
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkPartOldDocTest {
    private static final long[] AT = {500, 2000};
    /** The two pages are only some 3 % of the picture apart; a film is within 0.4 % of its preview. */
    private static final double CLOSE = 0.01;
    private static final String WORDS = "TEST old part.md";
    private static final long CLIP_MS = 3000;

    private interface OnFolder { void go(JoyFolder f) throws Exception; }

    private static void onFolder(OnFolder what) throws Exception {
        JoyFolderHome.io().submit(() -> {
            JoyFolder f = JoyFolderHome.open(Look.app());
            if (f == null) throw new AssertionError("NOTHING PROVEN: no Joy Creator folder");
            what.go(f);
            return null;
        }).get();
    }

    private static void write(String line) throws Exception {
        StringBuilder words = new StringBuilder("# A page to film\n\n");
        for (int i = 1; i <= 30; i++) words.append(line.isEmpty() ? "- " : "## ").append(i).append(line).append('\n');
        onFolder(f -> {
            if (f.fs.stat(WORDS) != null) f.fs.delete(WORDS);
            DocText.saveAs(f, WORDS, words.toString(), null);
        });
    }

    /** Three clips, so two parts: the document is in the first alone. */
    private static FaditorProject film(String name) throws Exception {
        FaditorProject p = StateWalkMaskHand.film("old part " + name, CLIP_MS);
        for (int i = 0; i < 2; i++) p.getTimeline().addClip(StateWalkMaskHand.film("more", CLIP_MS).getTimeline().getClip(0));
        TextOverlayItem o = new TextOverlayItem("", 0xFFFFFFFF, 0.5f, 0.5f, 0.8f, 0f);
        o.setDocObject(new DocObject(WORDS));
        o.setName("page");
        o.setLayerId("page");
        o.setTimeRange(0, CLIP_MS);
        p.getTimeline().addTextOverlay(o);
        p.getTimeline().getOrCreateTrackFlags("page").zIndex = 3;
        return p;
    }

    private Look look;
    private FaditorProject project;

    /** The parts this film made; what was there before stays as it is. */
    private List<File> made(String name) throws Exception {
        long from = System.currentTimeMillis();
        CountDownLatch ended = new CountDownLatch(1);
        String[] how = {""};
        BroadcastReceiver ear = new BroadcastReceiver() {
            @Override public void onReceive(Context c, Intent i) {
                how[0] = i.getAction() + " " + i.getStringExtra("error_class") + " " + i.getStringExtra("error_message");
                ended.countDown();
            }
        };
        IntentFilter f = new IntentFilter("com.fadcam.EXPORT_ERROR");
        f.addAction(ExportService.ACTION_EXPORT_COMPLETED);
        ContextCompat.registerReceiver(Look.app(), ear, f, ContextCompat.RECEIVER_NOT_EXPORTED);
        try {
            Look.app().startActivity(new Intent().setClassName(Look.app(), "com.fadcam.ui.faditor.export.ExportDebugActivity").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_MULTIPLE_TASK)
                    .putExtra("project_id", project.getId()).putExtra("keep_awake", false)
                    .putExtra("part_ms", CLIP_MS).putExtra("encoder_fails", 60).putExtra("encoder_fails_parts", "2:9@60"));
            if (!ended.await(300, TimeUnit.SECONDS)) throw new AssertionError("NOTHING PROVEN, " + name + ": the film did not end");
        } finally { Look.app().unregisterReceiver(ear); }
        Look.sleep(3000);
        List<File> now = new ArrayList<>();
        StringBuilder all = new StringBuilder();
        File[] there = new File(Look.app().getFilesDir(), "faditor/chunks/" + project.getId()).listFiles((d, n) -> n.matches("part_.*\\.mp4") && !n.contains(".writing"));
        if (there != null) for (File p : there) {
            boolean fresh = p.lastModified() >= from - 1000;
            all.append(' ').append(p.getName()).append(fresh ? " (made now)" : " (kept)");
            if (fresh) now.add(p);
        }
        look.info(name + ": " + how[0] + ";" + all);
        if (!how[0].contains("ExportEncoderGaveUp")) throw new AssertionError("NOTHING PROVEN, " + name + ": it ended otherwise: " + how[0]);
        if (there == null || there.length == 0) throw new AssertionError("NOTHING PROVEN, " + name + ": no part lies there");
        return now;
    }

    private double off(File part, String name, int i, Bitmap preview) throws Exception {
        MediaMetadataRetriever r = new MediaMetadataRetriever();
        try {
            r.setDataSource(part.getPath());
            Bitmap b = r.getFrameAtTime(AT[i] * 1000, MediaMetadataRetriever.OPTION_CLOSEST);
            if (b == null) throw new AssertionError("no picture in the part at " + AT[i]);
            Bitmap f = Bitmap.createScaledBitmap(b.copy(Bitmap.Config.ARGB_8888, false), preview.getWidth(), preview.getHeight(), true);
            try (java.io.FileOutputStream o = new java.io.FileOutputStream(new File(look.dir, name + "-part-" + AT[i] + ".png"))) { f.compress(Bitmap.CompressFormat.PNG, 100, o); }
            double off = StateWalkMaskHand.off(f, preview);
            look.info(name + " at " + AT[i] + " ms: the part against the preview " + Math.round(off * 1000) / 10.0 + " %");
            return off;
        } finally { r.release(); }
    }

    private void shows(List<File> made, String name, Bitmap[] preview) throws Exception {
        if (made.size() != 1) throw new AssertionError("made now: " + made + ", wanted the one part with the document");
        for (int i = 0; i < AT.length; i++) {
            double off = off(made.get(0), name, i, preview[i]);
            if (off > CLOSE) throw new AssertionError("at " + AT[i] + " ms the part differs from the preview on " + Math.round(off * 1000) / 10.0 + " %");
        }
    }

    @Test public void aPartIsMadeAgainWhenItsDocumentChanged() throws Exception {
        JoyFolderForWalks.choose(Look.app());
        Bitmap[] first, second;
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-part-old-document-preview")) {
            write("");
            h.open(film("seen"));
            first = h.previews("first", AT);
            write(" and a good many more words on every line of it");
            h.leaveAndReopen();
            second = h.previews("second", AT);
        }
        if (StateWalkMaskHand.off(first[0], second[0]) < 2 * CLOSE) throw new AssertionError("NOTHING PROVEN: the two documents look alike");
        look = new Look("walk-part-old-document");
        ProjectStorage storage = new ProjectStorage(Look.app());
        project = film("filmed");
        if (!storage.save(project)) throw new AssertionError("the TEST project did not save");
        try {
            write("");
            List<File> one = made("1-first");
            shows(one, "1-first", first);
            look.step("2-nothing-changed-is-kept", () -> {
                List<File> again = made("2-same");
                if (!again.isEmpty()) throw new AssertionError("made again though nothing changed: " + again);
            });
            look.step("3-changed-document", () -> {
                write(" and a good many more words on every line of it");
                shows(made("3-changed"), "3-changed", second);
            });
            onFolder(f -> f.fs.delete(WORDS));
            look.step("4-gone", () -> missing(made("4-gone")));
            look.step("5-gone-again-is-made-again", () -> missing(made("5-gone-again")));
            look.step("6-it-is-back", () -> {
                write("");
                shows(made("6-back"), "6-back", first);
            });
        } finally { storage.delete(project.getId()); }
        if (look.failures() > 0) throw new AssertionError(look.failures() + " step(s) failed:\n" + look.failedLines());
    }

    /** Made in this film, once or (the film began again) twice, and under no name a later film would ask for. */
    private static void missing(List<File> made) {
        if (made.isEmpty()) throw new AssertionError("no part was made: the old one was used, and nobody was told that the document is missing");
        for (File p : made) if (!p.getName().startsWith("part_once_")) throw new AssertionError("a part without its document is kept for the next film: " + p.getName());
    }
}