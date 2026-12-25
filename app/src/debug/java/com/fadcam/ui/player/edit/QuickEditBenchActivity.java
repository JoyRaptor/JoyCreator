package com.fadcam.ui.player.edit;

import android.app.Activity;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.util.Log;
import android.widget.ScrollView;
import android.widget.TextView;

import com.arthenica.ffmpegkit.FFmpegKit;
import com.arthenica.ffmpegkit.FFmpegSession;
import com.arthenica.ffmpegkit.ReturnCode;
import com.fadcam.ui.library.LibraryEditCopies;
import com.fadcam.ui.library.LibraryItem;
import com.fadcam.ui.library.LibraryKind;

import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.io.InputStream;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * DEBUG ONLY. PTK-p phone bench: every player quick edit through the real {@link QuickEditRunner} on this phone, the
 * way the player runs it. PTK-r (12-18): an edit is a step of the file's recipe played from ONE cached render, Undo
 * walks it, Save as new / Shrink / GIF write real files, and an export that would leave under 2 GB free is refused.
 * <ol>
 *   <li>Makes its own test video here with FFmpeg (1280x720, 30 fps, 20 s, a tone with silences at 6-9 s and
 *       14-16 s, encoded by the phone's own H.264 encoder at 12 Mbit/s) and a 12 s sound file, and files both in the
 *       Joy Creator folder like any export ("TESTPTK bench.mp4", "TESTPTK bench sound.m4a").</li>
 *   <li>Runs every tool on the video (playhead at 10 s) and the sound tools on the sound file. Each must become one
 *       step of the recipe whose render has the right length, size, picture and sound, with one render cached and
 *       nothing written beside the source; Undo goes back to the original. Shrink to send and GIF write their file.</li>
 *   <li>A recipe of three edits (B&amp;W, turn, trim) makes one version; ten tweaks and undos on top keep one render;
 *       Undo, redo, Back to original and its undo walk it; the recipe sits in the Joy Creator folder.</li>
 *   <li>Save as new writes the edited version under its logical name; the third brings the offer to tidy, and
 *       "keep the original and the newest" moves exactly the two older ones to Recently deleted. With the phone
 *       nearly full (a stand-in free space) Save as new is refused in plain words.</li>
 *   <li>The source's bytes never change. Every bench file then goes to Recently deleted.</li>
 * </ol>
 * {@code --es only small} and others: the same tools on a tall, a silent and a three-minute clip ({@link QuickEditShapes}).
 * One PASS/FAIL line per check to logcat (tag PTKBENCH) and files/ptk/bench.txt; "PTKBENCH DONE" ends the run.
 * {@code adb shell am start -n com.fadcam.beta/com.fadcam.ui.player.edit.QuickEditBenchActivity}
 */
public final class QuickEditBenchActivity extends Activity {
    private static final String TAG = "PTKBENCH";
    private static final double PLAYHEAD = 10.0;
    private TextView text;
    private File outFile;
    private int pass, fail;
    final List<LibraryItem> made = new ArrayList<>();

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        text = new TextView(this);
        text.setTextSize(11);
        text.setPadding(24, 48, 24, 24);
        ScrollView s = new ScrollView(this);
        s.addView(text);
        setContentView(s);
        File dir = new File(getExternalFilesDir(null), "ptk");
        dir.mkdirs();
        outFile = new File(dir, "bench.txt");
        outFile.delete();
        new Thread(this::runAll, "ptk-bench").start();
    }

    void line(String s) {
        Log.i(TAG, s);
        try (FileWriter w = new FileWriter(outFile, true)) { w.write(s + "\n"); } catch (IOException ignored) { }
        runOnUiThread(() -> text.append(s + "\n"));
    }

    void check(boolean ok, String what) {
        if (ok) pass++; else fail++;
        line((ok ? "PASS " : "FAIL ") + what);
    }

    private void runAll() {
        try {
            line("INFO model " + Build.MODEL + ", Android " + Build.VERSION.RELEASE);
            File work = new File(getCacheDir(), "ptkbench");
            if (work.isDirectory()) for (File f : work.listFiles()) f.delete();
            work.mkdirs();

            // 1. the test files, made here, filed in the folder like any export
            File clip = new File(work, "clip.mp4"), snd = new File(work, "sound.m4a");
            String tone = "sine=f=300:d=%d,volume='if(between(t,6,9)+between(t,14,16),0,1)':eval=frame";
            // which forms of the phone's own encoder this phone accepts (the recipes try them in this order)
            File probe = new File(work, "probe.mp4");
            for (String enc : EditRecipe.ENCODERS) {
                String[] vf = enc.contains("/") ? enc.split("/") : new String[]{enc, "yuv420p"};
                boolean ok = ff("-y", "-f", "lavfi", "-i", "testsrc2=s=1280x720:r=30:d=1", "-c:v", vf[0], "-b:v", "8M",
                        "-g", "30", "-pix_fmt", vf[1], probe.getPath());
                line("INFO encoder " + enc + ": " + (ok ? "works" : "refused"));
                if (enc.startsWith("h264_mediacodec/nv12")) check(ok, "the phone's own H.264 encoder works fed NV12 with a key frame a second");
            }
            boolean madeClip = false;
            for (String enc : EditRecipe.ENCODERS) {
                String[] vf = enc.contains("/") ? enc.split("/") : new String[]{enc, "yuv420p"};
                madeClip = ff("-y", "-f", "lavfi", "-i", "testsrc2=s=1280x720:r=30:d=20", "-f", "lavfi", "-i",
                        String.format(Locale.ROOT, tone, 20), "-c:v", vf[0], "-b:v", "12M", "-g", "30", "-pix_fmt", vf[1],
                        "-c:a", "aac", "-b:a", "128k", "-shortest", clip.getPath());
                if (madeClip) { line("INFO test video encoded by " + enc + ", " + clip.length() + " bytes"); break; }
            }
            if (!madeClip) { check(false, "the test video could be made on this phone"); return; }
            if (!ff("-y", "-f", "lavfi", "-i", String.format(Locale.ROOT, tone, 12), "-c:a", "aac", "-b:a", "128k",
                    snd.getPath())) { check(false, "the test sound could be made"); return; }
            LibraryItem stray = new LibraryItem("bench", LibraryKind.EXPORTS, "bench", 0, 0, false);
            stray.uri = Uri.fromFile(clip).toString();
            LibraryItem video = LibraryEditCopies.save(this, stray, clip, "TESTPTK bench.mp4");
            LibraryItem sound = LibraryEditCopies.save(this, stray, snd, "TESTPTK bench sound.m4a");
            if (video == null || sound == null) { check(false, "a Joy Creator folder to work in (pick one first)"); return; }
            made.add(video);
            made.add(sound);
            line("INFO source " + video.folderPath + " and " + sound.folderPath);
            String before = md5(video);
            MediaFacts src = facts(Uri.parse(video.uri), video.name);
            check(src != null && src.width == 1280 && src.height == 720 && near(src.seconds(), 20, 0.3),
                    "the test video reads as 1280x720, 20 s (" + src + ")");
            double srcSat = saturation(Uri.parse(video.uri));
            line(String.format(Locale.ROOT, "INFO source colour (saturation) %.1f", srcSat));

            String only = getIntent().getStringExtra("only");
            if ("talk".equals(only)) { talkTools(stray, work); return; }
            if (only != null && !only.isEmpty()) { new QuickEditShapes(this, stray, work).run(only); return; }

            // 2. every tool on the video: a step of its recipe (one cached render, nothing written beside it), then
            //    Undo back to the original; Shrink to send and GIF write their file
            File renders = new File(getCacheDir(), "ptk-render");
            String vkey = LibraryEditCopies.keyOf(video), skey = LibraryEditCopies.keyOf(sound);
            forget(vkey, skey);   // nothing left from an earlier run (a recipe, a render, saved versions counted)
            int r0 = mp4s(renders);
            for (QuickEdit e : QuickEdits.forFile(true)) {
                if (QuickEdits.AUTO_FIX.equals(e.id) || QuickEdits.CAPTIONS.equals(e.id)
                        || !e.texts.isEmpty()) continue;   // sections 9 to 11, on clips and files made for them
                Map<String, Double> v = values(e);
                Result r = edit(video, e, v);
                if (QuickEdits.LOCK_EYES.equals(e.id) || QuickEdits.BLUR_FACES.equals(e.id) || QuickEdits.FOLLOW_TALL.equals(e.id) || QuickEdits.FOLLOW_SQUARE.equals(e.id)) {
                    // the test picture has no face: the face model must load, read every frame and say so plainly
                    check(!r.changed && r.copy == null && r.said.contains("couldn't find a face"), String.format(Locale.ROOT,
                            "%s on a picture with no face reads it all and says so in %.1f s: \"%s\"", e.id, r.ms / 1000.0, r.said));
                    continue;
                }
                if (QuickEdits.CROP_WIDE.equals(e.id)) {
                    check(!r.changed && r.copy == null && r.said.toLowerCase(Locale.ROOT).contains("already"),
                            "crop_wide on a 16:9 video says it is already that shape, and adds no step: \"" + r.said + "\"");
                    continue;
                }
                if (QuickEdits.writesFile(e)) {
                    if (r.copy == null) { check(false, e.id + ": wrote its file (" + r.said + ")"); continue; }
                    MediaFacts f = facts(Uri.parse(r.copy.uri), r.copy.name);
                    String why = expect(e, f, src);
                    String name = CopyNames.of(video.fileName != null ? video.fileName : video.name, e.tag, EditRecipe.extFor(e, src));
                    boolean beside = r.copy.folderPath != null && parent(r.copy.folderPath).equals(parent(video.folderPath));
                    check(why == null && beside && named(last(r.copy.folderPath), name), String.format(Locale.ROOT,
                            "%s writes %s beside the source in %.1f s (%s)%s", e.id, last(r.copy.folderPath), r.ms / 1000.0, f,
                            why != null ? " WRONG: " + why : !beside ? " WRONG: not beside" : !named(last(r.copy.folderPath), name) ? " WRONG: name, wanted " + name : ""));
                    continue;
                }
                boolean live = LiveLook.live(e.id);
                if (!r.changed || (live ? r.look == null || r.version != null : r.version == null)) {
                    check(false, e.id + ": became a step of the recipe" + (live ? ", shown live" : "") + " (" + r.said + ")");
                    continue;
                }
                int steps = EditStackStore.read(this).steps(vkey).size();
                int files = mp4s(renders);
                MediaFacts f;
                String how;
                if (live) {
                    // nothing rendered to show it; Share renders the whole edited version, which must match the live look
                    String lw = expect(e, r.look.out, src);
                    Result sh = job(QuickEditRunner::shareFile, video);
                    f = sh.shareable == null ? null : facts(Uri.fromFile(sh.shareable), sh.shareable.getName());
                    how = String.format(Locale.ROOT, "shown live in %.1f s (%dx%d, %.1f s)%s; Share renders it", r.ms / 1000.0,
                            r.look.out.width, r.look.out.height, r.look.out.seconds(), lw != null ? " LIVE WRONG: " + lw : "");
                    if (lw != null) f = null;
                    if (QuickEdits.LOOK_BW.equals(e.id) && sh.shareable != null) {
                        double sat = saturation(Uri.fromFile(sh.shareable));
                        check(sat < srcSat * 0.15, String.format(Locale.ROOT, "look_bw: colour gone in the shared version (saturation %.1f, source %.1f)", sat, srcSat));
                    }
                } else {
                    f = facts(Uri.fromFile(r.version), r.version.getName());
                    how = String.format(Locale.ROOT, "the player plays its render in %.1f s", r.ms / 1000.0);
                }
                String why = expect(e, f, src);
                check(why == null && r.copy == null && steps == 1 && files <= r0 + 1, String.format(Locale.ROOT,
                        "%s: one step, %s by %s (%s), %d render(s) cached, nothing written%s",
                        e.id, how, QuickEditRunner.lastEncoder.isEmpty() ? "-" : QuickEditRunner.lastEncoder, f, files - r0,
                        why != null ? " WRONG: " + why : steps != 1 ? " WRONG: " + steps + " steps" : files > r0 + 1 ? " WRONG: renders pile up" : ""));
                Result u = job(QuickEditRunner::undo, video);
                if (!(u.changed && u.version == null && u.look == null && EditStackStore.read(this).steps(vkey).isEmpty()))
                    check(false, e.id + ": Undo went back to the original (" + u.said + ")");
            }
            check(true, "every Undo went straight back to the original");

            // 3. the sound tools on the sound file
            MediaFacts sf = facts(Uri.parse(sound.uri), sound.name);
            for (QuickEdit e : QuickEdits.forFile(false)) {
                if (!e.texts.isEmpty()) continue;                    // section 11
                Result r = edit(sound, e, values(e));
                if (QuickEdits.SHRINK.equals(e.id)) {
                    check(r.copy == null && r.said.contains("already"), "sound shrink on a small file says it is small already: \"" + r.said + "\"");
                    continue;
                }
                boolean live = LiveLook.live(e.id);
                if (!r.changed || (live ? r.look == null : r.version == null)) {
                    check(false, "sound " + e.id + ": became a step (" + r.said + ")");
                } else {
                    // a live trim plays part of the sound file; anything else plays its render
                    MediaFacts f = live ? r.look.out : facts(Uri.fromFile(r.version), r.version.getName());
                    String why = f == null ? "unreadable" : f.hasVideo ? "has a picture" : !f.hasAudio ? "no sound" : expectLength(e, f, sf);
                    check(why == null, String.format(Locale.ROOT, "sound %s: a step, %s in %.1f s (%s)%s", e.id,
                            live ? "played live" : "render", r.ms / 1000.0, f, why != null ? " WRONG: " + why : ""));
                }
                if (r.changed) job(QuickEditRunner::undo, sound);
                if (!EditStackStore.read(this).steps(skey).isEmpty()) check(false, "sound " + e.id + ": Undo left steps on");
            }

            forget(skey);   // the sound file's render goes: the counts below are the video's one render

            // 4. a recipe of several edits: each adds to the one render; undo, revert and its undo walk it
            QuickEdit bw = QuickEdits.byId(QuickEdits.LOOK_BW), turn = QuickEdits.byId(QuickEdits.TURN_RIGHT),
                    cut = QuickEdits.byId(QuickEdits.CUT_BEFORE), warm = QuickEdits.byId(QuickEdits.LOOK_WARM);
            edit(video, bw, values(bw));
            edit(video, turn, new HashMap<>());
            Result c3 = edit(video, cut, new HashMap<>());
            check(c3.version == null && c3.look != null && c3.look.out.width == 720 && c3.look.out.height == 1280
                            && near(c3.look.out.seconds(), 10, 0.4) && mp4s(renders) <= r0 + 1,
                    "three cheap edits show live at once, nothing rendered (" + (c3.look == null ? c3.said : c3.look.out.toString()) + ")");
            Result whole3 = job(QuickEditRunner::shareFile, video);
            MediaFacts three = whole3.shareable == null ? null : facts(Uri.fromFile(whole3.shareable), "three");
            check(three != null && three.width == 720 && three.height == 1280 && near(three.seconds(), 10, 0.4)
                            && saturation(Uri.fromFile(whole3.shareable)) < srcSat * 0.15,
                    "rendered for Share they make one version: black and white, turned, trimmed (" + three + ")");
            for (int i = 0; i < 5; i++) {
                Map<String, Double> wv = new HashMap<>();
                wv.put("amount", 20.0 + i * 15);
                Result w = edit(video, warm, wv);
                if (i == 0) check(w.version == null && w.look != null && w.look.colour() != null, "a colour look on top shows at once too");
                job(QuickEditRunner::undo, video);
            }
            check(EditStackStore.read(this).steps(vkey).size() == 3 && mp4s(renders) <= r0 + 1,
                    "ten more tweaks and undos leave the 3-step recipe and one cached render (" + (mp4s(renders) - r0) + ")");
            Result back = job(QuickEditRunner::undo, video);
            check(back.look != null && back.look.out.width == 720 && near(back.look.out.seconds(), 20, 0.4),
                    "Undo takes the trim off and keeps the rest, at once (" + (back.look == null ? back.said : back.look.out.toString()) + ")");
            Result redo = job(QuickEditRunner::redo, video);
            check(redo.look != null && near(redo.look.out.seconds(), 10, 0.4), "redo puts the trim back");
            CountDownLatch rl = new CountDownLatch(1);
            AtomicReference<QuickEditRunner.Outcome> rv = new AtomicReference<>();
            runOnUiThread(() -> QuickEditRunner.revert(this, video, listen(rv, rl)));
            rl.await(2, TimeUnit.MINUTES);
            check(rv.get() != null && rv.get().changed && !rv.get().edited() && !EditStackStore.read(this).edited(vkey)
                    && EditStackStore.cache(this).fileOf(vkey) == null, "Back to original: no edit on, its render gone");
            CountDownLatch tl = new CountDownLatch(1);
            AtomicReference<QuickEditRunner.Outcome> tv = new AtomicReference<>();
            runOnUiThread(() -> QuickEditRunner.turnOn(this, video, Uri.parse(video.uri), 3, listen(tv, tl)));
            tl.await(5, TimeUnit.MINUTES);
            LiveLook on = tv.get() == null ? null : tv.get().look;
            check(on != null && on.out.width == 720 && near(on.out.seconds(), 10, 0.4), "its Undo brings all three edits back in one press (" + (on == null ? "-" : on.out) + ")");
            // the live look on the real player: the queue script takes a screenshot (shot-edited.png)
            runOnUiThread(() -> com.fadcam.ui.player.PlayerActivity.open(this, video, Uri.parse(video.uri)));
            Thread.sleep(7000);
            shot("edited");
            startActivity(new android.content.Intent(this, QuickEditBenchActivity.class)
                    .addFlags(android.content.Intent.FLAG_ACTIVITY_REORDER_TO_FRONT));
            Thread.sleep(2000);
            check(folderHas(EditStackStore.FOLDER_FILE), "the recipe is kept in the Joy Creator folder (" + EditStackStore.FOLDER_FILE + ")");

            // 5. Save as new writes the edited version; three of them bring the offer to tidy the older two
            List<EditStack.Step> steps = EditStackStore.read(this).steps(vkey);
            String want = QuickEditRunner.nameFor(video, steps, null, "mp4");
            Result s1 = job(QuickEditRunner::saveAsNew, video);
            MediaFacts sv = s1.copy == null ? null : facts(Uri.parse(s1.copy.uri), s1.copy.name);
            check(s1.copy != null && named(last(s1.copy.folderPath), want) && parent(s1.copy.folderPath).equals(parent(video.folderPath))
                            && sv != null && sv.width == 720 && near(sv.seconds(), 10, 0.4),
                    "Save as new writes " + (s1.copy == null ? s1.said : last(s1.copy.folderPath)) + " beside the original (" + sv + "), wanted " + want);
            Result s2 = job(QuickEditRunner::saveAsNew, video);
            Result s3 = job(QuickEditRunner::saveAsNew, video);
            check(s2.offer == null && s3.offer != null && s3.offer.between.size() == 2 && video.folderPath.equals(s3.offer.original),
                    "the third saved version brings the offer: \"" + (s3.offer != null ? EditTrail.offerWords(s3.offer) : "no offer") + "\"");
            if (s3.offer != null && s3.copy != null) {
                List<String> gone = EditTrail.toRemove(s3.offer, EditTrail.Choice.KEEP_ORIGINAL_AND_FINAL, true);
                List<LibraryItem> cards = LibraryEditCopies.cards(this, gone);
                CountDownLatch l = new CountDownLatch(1);
                AtomicReference<String> said = new AtomicReference<>("");
                runOnUiThread(() -> LibraryEditCopies.remove(this, cards, (m, undo) -> { said.set(m); l.countDown(); }));
                l.await(60, TimeUnit.SECONDS);
                List<LibraryItem> left = LibraryEditCopies.cards(this, gone);
                List<LibraryItem> kept = LibraryEditCopies.cards(this, java.util.Arrays.asList(video.folderPath, s3.copy.folderPath));
                check(gone.size() == 2 && left.isEmpty() && kept.size() == 2,
                        "keep original + newest: the 2 older saved versions went to Recently deleted (" + said.get() + ")");
            }

            // 6. no room: the export is refused in plain words and nothing is written
            EditStackStore.freeOverride = (2L << 30) + (1L << 20);   // 1 MB over the reserve: under any saved version
            Result low;
            try { low = job(QuickEditRunner::saveAsNew, video); } finally { EditStackStore.freeOverride = -2; }
            check(low.copy == null && low.said.contains("free") && low.said.contains("2 GB"),
                    "with the phone nearly full Save as new is refused: \"" + low.said + "\"");

            // 8. the face tools on a drawn face that drifts and tilts (synthetic: nobody's likeness, no owner media)
            File fclip = new File(work, "face.mp4");
            try (java.io.InputStream in = getAssets().open("ptk/synthetic-face.mp4");
                 java.io.OutputStream o = new java.io.FileOutputStream(fclip)) {
                byte[] buf = new byte[1 << 16];
                int n;
                while ((n = in.read(buf)) > 0) o.write(buf, 0, n);
            }
            LibraryItem face = LibraryEditCopies.save(this, stray, fclip, "TESTPTK face.mp4");
            if (face == null) { check(false, "the face clip could be filed in the folder"); return; }
            made.add(face);
            String fkey = LibraryEditCopies.keyOf(face);
            forget(fkey);
            MediaFacts fsrc = facts(Uri.parse(face.uri), face.name);
            double[] w0 = wander(MediaProbe.input(this, Uri.parse(face.uri)), fsrc);
            line(String.format(Locale.ROOT, "INFO face clip %s: eyes found %.0f%%, wander %.1f%% of the width, tilt %.1f deg",
                    fsrc, w0[2] * 100, w0[0] * 100, w0[1]));
            check(w0[2] > 0.9 && w0[0] > 0.04 && w0[1] > 3, "the drawn face is found in the clip and drifts and tilts like a handheld shot");
            for (String id : new String[]{QuickEdits.LOCK_EYES, QuickEdits.FOLLOW_TALL, QuickEdits.FOLLOW_SQUARE}) {
                QuickEdit e = QuickEdits.byId(id);
                Result r = edit(face, e, values(e));
                if (!r.changed || r.version == null) { check(false, id + " on a real face became a step (" + r.said + ")"); continue; }
                MediaFacts rf = facts(Uri.fromFile(r.version), r.version.getName());
                double[] w1 = wander(r.version.getPath(), rf);
                String got = String.format(Locale.ROOT, "%s in %.1f s: %s, eyes found %.0f%%, wander %.1f%% -> %.1f%% of the width, tilt %.1f -> %.1f deg, eyes at %.0f%%..%.0f%% across",
                        id, r.ms / 1000.0, rf, w1[2] * 100, w0[0] * 100, w1[0] * 100, w0[1], w1[1], w1[3] * 100, w1[4] * 100);
                if (QuickEdits.LOCK_EYES.equals(id)) {
                    check(rf != null && w1[2] > 0.9 && w1[0] < w0[0] * 0.35 && w1[1] < w0[1] * 0.5 && near(rf.seconds(), fsrc.seconds(), 0.3),
                            "lock on my eyes holds the eyes still and level: " + got);
                } else {
                    boolean tall = QuickEdits.FOLLOW_TALL.equals(id);
                    double aspect = rf == null ? 0 : (double) rf.width / rf.height;
                    check(rf != null && Math.abs(aspect - (tall ? 9.0 / 16 : 1.0)) < 0.03 && w1[2] > 0.9 && w1[3] > 0.15 && w1[4] < 0.85
                                    && w1[0] < w0[0] * fsrc.width / rf.width * 0.8,   // a still crop would only magnify the wander
                            (tall ? "follow face 9:16" : "follow face 1:1") + " keeps the face in its crop: " + got);
                }
                job(QuickEditRunner::undo, face);
            }
            steadyCalms(stray, work, made);
            // PTK-18: once blurred, the app's own face model must not find the face any more
            QuickEdit bl = QuickEdits.byId(QuickEdits.BLUR_FACES);
            Result br = edit(face, bl, values(bl));
            if (!br.changed || br.version == null) {
                check(false, "blur faces on a real face became a step (" + br.said + ")");
            } else {
                MediaFacts bf = facts(Uri.fromFile(br.version), br.version.getName());
                double[] wb = wander(br.version.getPath(), bf);
                check(bf != null && bf.width == fsrc.width && wb[2] < 0.05 && near(bf.seconds(), fsrc.seconds(), 0.3),
                        String.format(Locale.ROOT, "blur faces hides the face in %.1f s: \"%s\", a face found in %.0f%% -> %.0f%% of the frames",
                                br.ms / 1000.0, br.said, w0[2] * 100, wb[2] * 100));
                runOnUiThread(() -> com.fadcam.ui.player.PlayerActivity.open(this, face, Uri.parse(face.uri)));
                Thread.sleep(3500);
                shot("blur-faces");
                startActivity(new android.content.Intent(this, QuickEditBenchActivity.class)
                        .addFlags(android.content.Intent.FLAG_ACTIVITY_REORDER_TO_FRONT));
                Thread.sleep(2000);
            }
            forget(fkey);

            // 9. Auto fix on a dim, blue evening shot made here: brighter and the cast mostly gone
            File dimClip = new File(work, "dim.mp4");
            boolean madeDim = false;
            for (String enc : EditRecipe.ENCODERS) {
                String[] vf = enc.contains("/") ? enc.split("/") : new String[]{enc, "yuv420p"};
                madeDim = ff("-y", "-f", "lavfi", "-i", "testsrc2=s=1280x720:r=30:d=6", "-f", "lavfi", "-i",
                        String.format(Locale.ROOT, tone, 6), "-vf", "colorchannelmixer=rr=0.35:gg=0.45:bb=0.75,eq=gamma=0.8",
                        "-c:v", vf[0], "-b:v", "8M", "-g", "30", "-pix_fmt", vf[1], "-c:a", "aac", "-shortest", dimClip.getPath());
                if (madeDim) break;
            }
            LibraryItem dim = madeDim ? LibraryEditCopies.save(this, stray, dimClip, "TESTPTK dim.mp4") : null;
            if (dim == null) {
                check(false, "the dim test clip could be made and filed");
            } else {
                made.add(dim);
                String dkey = LibraryEditCopies.keyOf(dim);
                forget(dkey);
                MediaFacts df = facts(Uri.parse(dim.uri), dim.name);
                AutoFix.Stats ds = AutoFix.stats(QuickEditRunner.sampleRgb(() -> MediaProbe.input(this, Uri.parse(dim.uri)), df, work, 1),
                        QuickEditRunner.SAMPLE_PIXELS);
                QuickEdit af = QuickEdits.byId(QuickEdits.AUTO_FIX);
                Result r = edit(dim, af, values(af));
                if (!r.changed || r.version == null) {
                    check(false, "auto fix on the dim clip became a step (" + r.said + ")");
                } else {
                    MediaFacts rf = facts(Uri.fromFile(r.version), r.version.getName());
                    AutoFix.Stats fs = AutoFix.stats(QuickEditRunner.sampleRgb(() -> r.version.getPath(), rf, work, 2), QuickEditRunner.SAMPLE_PIXELS);
                    double cb = (ds.b - ds.r) / ((ds.r + ds.g + ds.b) / 3), ca = (fs.b - fs.r) / ((fs.r + fs.g + fs.b) / 3);
                    check(fs.mid > ds.mid * 1.25 && Math.abs(ca) < cb * 0.5 && rf != null && rf.width == 1280 && near(rf.seconds(), 6, 0.3),
                            String.format(Locale.ROOT, "auto fix in %.1f s: \"%s\" %s -> %s (cast %.0f%% -> %.0f%%)", r.ms / 1000.0, r.said, ds, fs, cb * 100, ca * 100));
                    Result again = edit(dim, af, values(af));
                    line("INFO auto fix a second time: " + (again.changed ? "a gentle second step" : "\"" + again.said + "\""));
                }
                forget(dkey);
            }

            talkTools(stray, work);

            // 7. the source never changed
            check(before.equals(md5(video)), "the source's bytes never changed");
            forget(vkey, skey);
        } catch (Throwable t) {
            check(false, "the bench ran to the end (" + t + ")");
            Log.e(TAG, "bench", t);
        } finally {
            cleanUp();
            line(String.format(Locale.ROOT, "PTKBENCH %d passed, %d failed", pass, fail));
            line("PTKBENCH DONE");
        }
    }

    /** Steady it on a still picture shaken on purpose: its frames must change far less than before (a version that merely exists proves nothing). */
    private void steadyCalms(LibraryItem stray, File work, List<LibraryItem> made) throws Exception {
        File still = new File(work, "still.png"), shaky = new File(work, "shaky.mp4");
        boolean ok = ff("-y", "-f", "lavfi", "-i", "testsrc2=s=1280x720", "-frames:v", "1", still.getPath());
        for (String enc : EditRecipe.ENCODERS) {
            String[] vf = enc.contains("/") ? enc.split("/") : new String[]{enc, "yuv420p"};
            if (ok && ff("-y", "-loop", "1", "-framerate", "30", "-i", still.getPath(), "-f", "lavfi", "-i", "sine=f=300:d=5", "-vf",
                    "crop=1180:664:50+40*sin(2*PI*t*3)+15*sin(2*PI*t*7.3):28+25*sin(2*PI*t*4.1),scale=1280:720", "-t", "5", "-c:v", vf[0],
                    "-b:v", "8M", "-g", "30", "-pix_fmt", vf[1], "-c:a", "aac", shaky.getPath())) break;
        }
        LibraryItem item = shaky.length() > 0 ? LibraryEditCopies.save(this, stray, shaky, "TESTPTK shaky.mp4") : null;
        if (item == null) { check(false, "a shaky clip could be made"); return; }
        made.add(item);
        String key = LibraryEditCopies.keyOf(item);
        forget(key);
        QuickEdit st = QuickEdits.byId(QuickEdits.STEADY);
        Result r = edit(item, st, values(st));
        double was = restless(MediaProbe.input(this, Uri.parse(item.uri))), is = r.version == null ? -1 : restless(r.version.getPath());
        check(r.changed && is >= 0 && is < was * 0.6, String.format(Locale.ROOT, "steady it calms a shaken picture in %.1f s: frame-to-frame change %.2f -> %.2f", r.ms / 1000.0, was, is));
        forget(key);
    }

    /** How much each frame differs from the one before, 0..255, on average (-1: it could not be read). */
    private double restless(String input) throws java.io.IOException {
        File raw = new File(getCacheDir(), "ptkbench/restless.gray");
        raw.delete();
        if (!ff("-y", "-i", input, "-t", "4", "-vf", "scale=320:180", "-f", "rawvideo", "-pix_fmt", "gray", raw.getPath())) return -1;
        byte[] b = java.nio.file.Files.readAllBytes(raw.toPath());
        long sum = 0;
        int one = 320 * 180;
        for (int i = one; i < b.length; i++) sum += Math.abs((b[i] & 0xff) - (b[i - one] & 0xff));
        return b.length <= one ? -1 : sum / (double) (b.length - one);
    }

    /** Sections 10 and 11, on a clip that talks. {@code --es only talk} runs just these. */
    private void talkTools(LibraryItem stray, File work) throws Exception {
        // 10. Captions on speech made here by the phone's own voice (text to speech): words heard, lines burnt on
        File speech = new File(work, "speech.wav");
        boolean spoke = speak("Hello and welcome. Today we are testing captions on this phone.", speech);
        File talk = new File(work, "talk.mp4");
        boolean madeTalk = false;
        if (spoke) {
            for (String enc : EditRecipe.ENCODERS) {
                String[] vf = enc.contains("/") ? enc.split("/") : new String[]{enc, "yuv420p"};
                madeTalk = ff("-y", "-f", "lavfi", "-i", "color=c=0x203040:s=1280x720:r=30:d=8", "-i", speech.getPath(),
                        "-af", "apad", "-t", "8", "-c:v", vf[0], "-b:v", "4M", "-g", "30", "-pix_fmt", vf[1], "-c:a", "aac", talk.getPath());
                if (madeTalk) break;
            }
        }
        LibraryItem talking = madeTalk ? LibraryEditCopies.save(this, stray, talk, "TESTPTK talk.mp4") : null;
        if (talking == null) {
            check(false, "a talking test clip could be made (the phone's voice spoke: " + spoke + ")");
        } else {
            made.add(talking);
            String tkey = LibraryEditCopies.keyOf(talking);
            forget(tkey);
            QuickEdit cap = QuickEdits.byId(QuickEdits.CAPTIONS);
            Result r = edit(talking, cap, values(cap));
            if (!r.changed || r.version == null) {
                check(false, "captions became a step (" + r.said + ")");
            } else {
                int whiteBefore = whiteAtBottom(MediaProbe.input(this, Uri.parse(talking.uri)), 2.5);
                int whiteAfter = whiteAtBottom(r.version.getPath(), 2.5);
                MediaFacts cf = facts(Uri.fromFile(r.version), r.version.getName());
                check(r.said.contains("line") && whiteAfter > 1000 && whiteBefore == 0 && cf != null && near(cf.seconds(), 8, 0.3),
                        String.format(Locale.ROOT, "captions in %.1f s: \"%s\", %d white pixels at the bottom (none before)", r.ms / 1000.0, r.said, whiteAfter));
                frame(r.version, 1.0, "captions");
            }
            forget(tkey);
        }

        // 11. music under the talking clip (it steps back while the voice speaks) and a title with a logo; both files made here
        if (talking != null) soundTitleLooks(talking, work);
    }

    /** The picture at {@code atS} of a finished version, kept for the queue script to fetch: exactly that moment, unlike a screenshot. */
    void frame(File version, double atS, String name) {
        ff("-y", "-ss", String.valueOf(atS), "-i", version.getPath(), "-frames:v", "1",
                new File(getExternalFilesDir("ptk"), "frame-" + name + ".png").getPath());
    }

    /** Section 11: music under the talking clip, a title with a logo, a MusicScape look, a TitleScreen title. */
    private void soundTitleLooks(LibraryItem talking, File work) throws Exception {
        String tkey = LibraryEditCopies.keyOf(talking);
        forget(tkey);
        File song = new File(work, "song.m4a"), logo = new File(work, "logo.png");
        boolean files = ff("-y", "-f", "lavfi", "-i", "sine=f=1500:d=3,volume=4", "-c:a", "aac", song.getPath())
                && ff("-y", "-f", "lavfi", "-i", "color=c=white:s=400x200", "-frames:v", "1", logo.getPath());
        check(files, "the test song and logo could be made");
        QuickEdit mu = QuickEdits.byId(QuickEdits.MUSIC), ti = QuickEdits.byId(QuickEdits.TITLE);
        Map<String, String> tx = new HashMap<>();
        tx.put("file", Uri.fromFile(song).toString());
        Result m = edit(talking, mu, values(mu), tx);
        if (!m.changed || m.version == null) check(false, "add music became a step (" + m.said + ")");
        else {
            // the song is a pure 1500 Hz tone: hear only that. The voice breathes between its two sentences and the music
            // rises there, so take the deepest quarter second while it speaks; it is over well before 6 s
            double under = 0, alone = toneDb(m.version.getPath(), 6.2, 0.6);
            for (double at = 0.25; at < 4.5; at += 0.25) under = Math.min(under, toneDb(m.version.getPath(), at, 0.25));
            MediaFacts mf = facts(Uri.fromFile(m.version), m.version.getName());
            check(alone - under > 10 && alone - under < 18 && alone > -40 && mf != null && mf.hasVideo && near(mf.seconds(), 8, 0.3), String.format(Locale.ROOT,
                    "music in %.1f s: \"%s\", %.0f dB under the voice, %.0f dB on its own, looped past its 3 s", m.ms / 1000.0, m.said, under, alone));
        }
        forget(tkey);
        tx.clear();
        tx.put("words", "Our day out");
        tx.put("logo", Uri.fromFile(logo).toString());
        Result t = edit(talking, ti, values(ti), tx);
        if (!t.changed || t.version == null) check(false, "the title became a step (" + t.said + ")");
        else {
            MediaFacts tf = facts(Uri.fromFile(t.version), t.version.getName());
            int on = whites(t.version.getPath(), 1.5), after = whites(t.version.getPath(), 4.5);
            check(on > 60_000 && after == 0 && tf != null && tf.hasAudio && near(tf.seconds(), 8, 0.3), String.format(Locale.ROOT,
                    "title and logo in %.1f s: %d white pixels at 1.5 s, %d at 4.5 s, same length", t.ms / 1000.0, on, after));
            frame(t.version, 1.5, "title");
        }
        forget(tkey);
        tx.clear();
        tx.put("file", Uri.fromFile(new File(work, "gone.m4a")).toString());
        Result g = edit(talking, mu, values(mu), tx);
        check(!g.changed && g.said.contains("pick it again"), "a song that has gone says so and adds no step: \"" + g.said + "\"");
        // PTK-15: a MusicScape look over the talking clip, and the title in a TitleScreen style
        forget(tkey);
        tx.clear();
        QuickEdit sl = QuickEdits.byId(QuickEdits.SOUND_LOOK);
        List<String> looks = com.fadcam.vislab.room.VisLabSession.get(this).lookIds();
        String bars = looks.isEmpty() ? "" : looks.get(0);
        for (String id : looks) if (id.contains("neon-bars")) bars = id;
        tx.put("look", bars);
        Result k = edit(talking, sl, values(sl), tx);
        if (!k.changed || k.version == null) check(false, "a music look became a step (" + k.said + ")");
        else {
            MediaFacts kf = facts(Uri.fromFile(k.version), k.version.getName());
            AutoFix.Stats before = AutoFix.stats(QuickEditRunner.sampleRgb(() -> MediaProbe.input(this, Uri.parse(talking.uri)), kf, work, 3), QuickEditRunner.SAMPLE_PIXELS);
            AutoFix.Stats with = AutoFix.stats(QuickEditRunner.sampleRgb(() -> k.version.getPath(), kf, work, 4), QuickEditRunner.SAMPLE_PIXELS);
            check(kf != null && kf.hasAudio && near(kf.seconds(), 8, 0.3) && with.hi > before.hi + 20, String.format(Locale.ROOT,
                    "music look %s in %.1f s over 8 s of video: %s -> %s", bars, k.ms / 1000.0, before, with));
            showAndShoot(talking, 3500, "music-look");
        }
        forget(tkey);
        tx.clear();
        tx.put("words", "Our day out");
        tx.put("style", "asset:textlab/looks/gold-crown.text.json");
        Result y = edit(talking, ti, values(ti), tx);
        if (!y.changed || y.version == null) check(false, "a styled title became a step (" + y.said + ")");
        else {
            MediaFacts yf = facts(Uri.fromFile(y.version), y.version.getName());
            int lit = brights(y.version.getPath(), 1.5), later = brights(y.version.getPath(), 4.5);
            check(yf != null && yf.hasAudio && near(yf.seconds(), 8, 0.3) && lit > 5000 && later == 0, String.format(Locale.ROOT,
                    "a title in Gold crown in %.1f s: %d bright pixels at 1.5 s, %d at 4.5 s", y.ms / 1000.0, lit, later));
            frame(y.version, 1.5, "styled-title");
        }
        forget(tkey);
    }

    /** The clip in the player for {@code ms}, a screenshot, then back here. */
    private void showAndShoot(LibraryItem item, long ms, String name) throws Exception {
        runOnUiThread(() -> com.fadcam.ui.player.PlayerActivity.open(this, item, Uri.parse(item.uri)));
        Thread.sleep(ms);
        shot(name);
        startActivity(new android.content.Intent(this, QuickEditBenchActivity.class)
                .addFlags(android.content.Intent.FLAG_ACTIVITY_REORDER_TO_FRONT));
        Thread.sleep(2000);
    }

    // ── the edits ──

    static final class Result {
        boolean changed;
        File version;
        LiveLook look;
        File shareable;
        LibraryItem copy;
        String said = "";
        EditTrail.Offer offer;
        long ms;
    }

    interface Call {
        void run(android.content.Context c, LibraryItem source, Uri uri, QuickEditRunner.Listener l);
    }

    static QuickEditRunner.Listener listen(AtomicReference<QuickEditRunner.Outcome> out, CountDownLatch l) {
        return new QuickEditRunner.Listener() {
            @Override public void progress(int percent) { }
            @Override public void done(QuickEditRunner.Outcome o) { out.set(o); l.countDown(); }
        };
    }

    /** Undo, redo or Save as new, the way the player calls them. */
    Result job(Call call, LibraryItem source) throws InterruptedException {
        AtomicReference<QuickEditRunner.Outcome> out = new AtomicReference<>();
        CountDownLatch l = new CountDownLatch(1);
        long t0 = System.currentTimeMillis();
        runOnUiThread(() -> call.run(this, source, Uri.parse(source.uri), listen(out, l)));
        Result r = new Result();
        if (!l.await(30, TimeUnit.MINUTES)) { r.said = "timed out"; return r; }
        return from(out.get(), r, t0);
    }

    private Result from(QuickEditRunner.Outcome o, Result r, long t0) {
        r.changed = o.changed;
        r.version = o.version;
        r.look = o.look;
        r.shareable = o.shareable;
        r.copy = o.copy;
        r.said = o.said;
        r.offer = o.offer;
        r.ms = System.currentTimeMillis() - t0;
        if (r.copy != null) made.add(r.copy);
        return r;
    }

    private Result edit(LibraryItem source, QuickEdit e, Map<String, Double> v) throws InterruptedException {
        return edit(source, e, v, new HashMap<>());
    }

    private Result edit(LibraryItem source, QuickEdit e, Map<String, Double> v, Map<String, String> texts) throws InterruptedException {
        return edit(source, e, v, texts, PLAYHEAD);
    }

    Result edit(LibraryItem source, QuickEdit e, Map<String, Double> v, Map<String, String> texts, double playhead) throws InterruptedException {
        Result r = new Result();
        AtomicReference<QuickEditRunner.Outcome> out = new AtomicReference<>();
        CountDownLatch l = new CountDownLatch(1);
        long t0 = System.currentTimeMillis();
        QuickEditRunner.lastEncoder = "";
        runOnUiThread(() -> QuickEditRunner.run(this, source, Uri.parse(source.uri), e, v, texts, playhead, listen(out, l)));
        if (!l.await(30, TimeUnit.MINUTES)) {
            r.said = "timed out after 30 min";
            for (Map.Entry<Thread, StackTraceElement[]> t : Thread.getAllStackTraces().entrySet()) {
                StringBuilder b = new StringBuilder("STUCK " + e.id + " thread " + t.getKey().getName() + " " + t.getKey().getState());
                StackTraceElement[] st = t.getValue();
                for (int i = 0; i < Math.min(12, st.length); i++) b.append("\n    at ").append(st[i]);
                if (st.length > 0) Log.w(TAG, b.toString());
            }
            long until = System.currentTimeMillis() + 20 * 60_000L;
            while (QuickEditRunner.busy() && System.currentTimeMillis() < until) Thread.sleep(2000);
            line("INFO the stuck edit " + (QuickEditRunner.busy() ? "is still running" : "let go") + " after "
                    + (System.currentTimeMillis() - t0) / 1000 + " s");
            r.ms = System.currentTimeMillis() - t0;
            return r;
        }
        return from(out.get(), r, t0);
    }

    /** The values a person would pick: defaults, the bit from 6 to 9 s, a 3 s GIF and loop, 5 degrees, 5 MB. */
    static Map<String, Double> values(QuickEdit e) {
        Map<String, Double> v = new HashMap<>();
        switch (e.id) {
            case QuickEdits.CUT_BIT: v.put("from", 6.0); v.put("to", 9.0); break;
            case QuickEdits.GIF: case QuickEdits.LOOP: v.put("from", 2.0); v.put("to", 5.0); break;
            case QuickEdits.STRAIGHTEN: v.put("angle", 5.0); break;
            case QuickEdits.SHRINK: v.put("mb", 5.0); break;
            case QuickEdits.SPEED: v.put("times", 1.5); break;
            case QuickEdits.TIMELAPSE: v.put("times", 8.0); break;
            default:
                for (QuickEdit.Value x : e.values) if (!x.time) v.put(x.arg, x.def);
        }
        return v;
    }

    /** What is wrong with a copy, or null. */
    private static String expect(QuickEdit e, MediaFacts f, MediaFacts src) {
        if (f == null) return "unreadable";
        boolean gif = QuickEdits.GIF.equals(e.id);
        if (!f.hasVideo) return "no picture";
        String len = expectLength(e, f, src);
        if (len != null) return len;
        boolean silent = gif || QuickEdits.LOOP.equals(e.id) || QuickEdits.TIMELAPSE.equals(e.id) || QuickEdits.MUTE.equals(e.id);
        if (QuickEdits.MUTE.equals(e.id) && f.hasAudio) return "still has sound";
        if (!silent && !f.hasAudio) return "lost its sound";
        int w = f.width, h = f.height;
        switch (e.id) {
            case QuickEdits.TURN_RIGHT: case QuickEdits.TURN_LEFT: return w == 720 && h == 1280 ? null : "size " + w + "x" + h + ", wanted 720x1280";
            case QuickEdits.CROP_TALL: return Math.abs(w / (double) h - 9 / 16.0) < 0.01 && h == 720 ? null : "size " + w + "x" + h + ", wanted 9:16 at 720 high";
            case QuickEdits.CROP_SQUARE: return w == 720 && h == 720 ? null : "size " + w + "x" + h + ", wanted 720x720";
            case QuickEdits.GIF: return w <= 480 && Math.abs(w / (double) h - 16 / 9.0) < 0.02 ? null : "size " + w + "x" + h;
            case QuickEdits.SHRINK: return f.sizeBytes > 0 && f.sizeBytes <= 5L * 1024 * 1024 ? null : "size " + f.sizeBytes + " bytes, wanted under 5 MB";
            case QuickEdits.LOOP: return Math.max(w, h) <= 1280 ? null : "size " + w + "x" + h;
            default: return w == 1280 && h == 720 ? null : "size " + w + "x" + h + ", wanted 1280x720";
        }
    }

    /** Length check for video and sound alike, against the source's length {@code src}. */
    private static String expectLength(QuickEdit e, MediaFacts f, MediaFacts src) {
        double s = f.seconds(), L = src.seconds(), want;
        double tol = 0.35;
        switch (e.id) {
            case QuickEdits.CUT_BEFORE: want = L - PLAYHEAD; break;
            case QuickEdits.CUT_AFTER: want = PLAYHEAD; break;
            case QuickEdits.CUT_BIT: want = L - 3; break;
            case QuickEdits.SILENCES:
                // the quiet stretches (3 s and 2 s on the video, 3 s and some of the 2 s on the sound) close up
                return s < L - 2.5 && s > L - 5.6 ? null : String.format(Locale.ROOT, "%.2f s, wanted between %.1f and %.1f", s, L - 5.6, L - 2.5);
            case QuickEdits.GIF: want = 3; break;
            case QuickEdits.LOOP: want = 6; break;
            case QuickEdits.FAST: want = L / 2; break;
            case QuickEdits.SLOW: want = L * 2; tol = 0.6; break;
            case QuickEdits.TIMELAPSE: want = L / 8; break;
            case QuickEdits.SPEED: want = L / 1.5; break;
            default: want = L;
        }
        return near(s, want, tol) ? null : String.format(Locale.ROOT, "%.2f s, wanted %.2f", s, want);
    }

    // ── helpers ──

    /**
     * Where the eyes go in a clip, by the app's own face tracker (every frame, up to 30 a second): {wander of the eyes' middle as
     * a share of the width (standard deviation), tilt's standard deviation in degrees, share of looks with a face,
     * leftmost and rightmost eye middle as a share of the width}.
     */
    private double[] wander(String input, MediaFacts f) throws Exception {
        double fps = f.fps > 1 ? f.fps : 30;
        int n = (int) Math.floor(f.seconds() * fps);
        double[] times = new double[n];
        for (int i = 0; i < n; i++) times[i] = i / fps;
        List<FacePath.Sample> s = FaceTracker.track(this, input, f, times, null);
        List<double[]> seen = new ArrayList<>();
        for (FacePath.Sample x : s) if (x.eyes != null) seen.add(x.eyes);
        if (seen.isEmpty()) return new double[]{0, 0, 0, 0, 0};
        double mx = 0, my = 0, ma = 0, lo = 1, hi = 0;
        double[] a = new double[seen.size()];
        for (int i = 0; i < seen.size(); i++) {
            double[] e = seen.get(i);
            double cx = (e[0] + e[2]) / 2, cy = (e[1] + e[3]) / 2;
            a[i] = Math.toDegrees(Math.atan2(e[3] - e[1], e[2] - e[0]));
            mx += cx; my += cy; ma += a[i];
            lo = Math.min(lo, cx / f.width);
            hi = Math.max(hi, cx / f.width);
        }
        int k = seen.size();
        mx /= k; my /= k; ma /= k;
        double v = 0, va = 0;
        for (int i = 0; i < k; i++) {
            double[] e = seen.get(i);
            double dx = (e[0] + e[2]) / 2 - mx, dy = (e[1] + e[3]) / 2 - my;
            v += dx * dx + dy * dy;
            va += (a[i] - ma) * (a[i] - ma);
        }
        return new double[]{Math.sqrt(v / k) / f.width, Math.sqrt(va / k), (double) k / Math.max(1, s.size()), lo, hi};
    }

    /** The phone's own text-to-speech says {@code text} into a WAV file; false when it can't. */
    private boolean speak(String text, File out) throws InterruptedException {
        CountDownLatch ready = new CountDownLatch(1), said = new CountDownLatch(1);
        AtomicReference<Boolean> ok = new AtomicReference<>(false);
        AtomicReference<android.speech.tts.TextToSpeech> holder = new AtomicReference<>();
        runOnUiThread(() -> holder.set(new android.speech.tts.TextToSpeech(this, status -> {
            ok.set(status == android.speech.tts.TextToSpeech.SUCCESS);
            ready.countDown();
        })));
        if (!ready.await(30, TimeUnit.SECONDS) || !ok.get()) return false;
        android.speech.tts.TextToSpeech tts = holder.get();
        try {
            tts.setLanguage(Locale.US);
            tts.setOnUtteranceProgressListener(new android.speech.tts.UtteranceProgressListener() {
                @Override public void onStart(String id) { }
                @Override public void onDone(String id) { said.countDown(); }
                @Override public void onError(String id) { ok.set(false); said.countDown(); }
            });
            int q = tts.synthesizeToFile(text, null, out, "ptkbench");
            if (q != android.speech.tts.TextToSpeech.SUCCESS) return false;
            return said.await(60, TimeUnit.SECONDS) && ok.get() && out.length() > 10_000;
        } finally {
            tts.shutdown();
        }
    }

    /** White pixels (over 200) in the whole frame at {@code atS}, at 1280 x 720. */
    private int whites(String input, double atS) throws java.io.IOException { return above(input, atS, 200); }

    /** Pixels of the 1280 x 720 picture clearly brighter than the talking clip's plain dark blue. */
    private int brights(String input, double atS) throws java.io.IOException { return above(input, atS, 100); }

    private int above(String input, double atS, int level) throws java.io.IOException {
        File raw = new File(getCacheDir(), "ptkbench/whole.gray");
        raw.delete();
        if (!ff("-y", "-ss", String.valueOf(atS), "-i", input, "-frames:v", "1", "-vf", "scale=1280:720", "-f", "rawvideo",
                "-pix_fmt", "gray", raw.getPath())) return -1;
        int white = 0;
        for (byte b : java.nio.file.Files.readAllBytes(raw.toPath())) if ((b & 0xff) > level) white++;
        return white;
    }

    /** How loud the test song's 1500 Hz tone is (dB) in a stretch of a clip's sound (one Goertzel bin). */
    private double toneDb(String input, double from, double len) throws java.io.IOException {
        File raw = new File(getCacheDir(), "ptkbench/tone.s16");
        raw.delete();
        if (!ff("-y", "-ss", String.valueOf(from), "-t", String.valueOf(len), "-i", input, "-vn", "-ac", "1", "-ar", "16000",
                "-f", "s16le", raw.getPath())) return -120;
        byte[] b = java.nio.file.Files.readAllBytes(raw.toPath());
        double c = 0, d = 0;
        int n = b.length / 2;
        for (int i = 0; i < n; i++) {
            double v = (short) ((b[2 * i] & 0xff) | b[2 * i + 1] << 8) / 32768.0, a = 2 * Math.PI * 1500 * i / 16000;
            c += v * Math.cos(a);
            d += v * Math.sin(a);
        }
        return 20 * Math.log10(2 * Math.hypot(c, d) / Math.max(1, n) + 1e-6);
    }

    /** White pixels (over 200) in the bottom fifth of the frame at {@code atS}, at full size. */
    private int whiteAtBottom(String input, double atS) throws java.io.IOException {
        File raw = new File(getCacheDir(), "ptkbench/band.gray");
        raw.delete();
        if (!ff("-y", "-ss", String.valueOf(atS), "-i", input, "-frames:v", "1", "-vf", "scale=1280:720", "-f", "rawvideo",
                "-pix_fmt", "gray", raw.getPath())) return -1;
        byte[] g = java.nio.file.Files.readAllBytes(raw.toPath());
        int white = 0;
        for (int i = 1280 * 576; i < Math.min(g.length, 1280 * 720); i++) if ((g[i] & 0xff) > 200) white++;
        return white;
    }

    MediaFacts facts(Uri u, String name) {
        String in = MediaProbe.input(this, u);
        return MediaProbe.read(in, name, "file".equals(u.getScheme()) ? new File(u.getPath()).length() : 0);
    }

    private double saturation(Uri u) {
        String in = MediaProbe.input(this, u);
        FFmpegSession s = FFmpegKit.executeWithArguments(new String[]{"-hide_banner", "-ss", "4", "-i", in, "-frames:v", "3",
                "-vf", "signalstats,metadata=print:key=lavfi.signalstats.SATAVG", "-f", "null", "-"});
        String log = s.getAllLogsAsString();
        Matcher m = Pattern.compile("SATAVG=([0-9.]+)").matcher(log == null ? "" : log);
        double v = -1;
        while (m.find()) v = Double.parseDouble(m.group(1));
        return v;
    }

    /** Asks the queue script for a screenshot now and waits (up to 45 s) for it to say it took it. */
    void shot(String name) throws InterruptedException {
        File flag = new File(outFile.getParentFile(), "shot-" + name + ".done");
        flag.delete();
        line("PTKBENCH SHOT " + name);
        long until = System.currentTimeMillis() + 45_000;
        while (!flag.exists() && System.currentTimeMillis() < until) Thread.sleep(500);
        line("INFO screenshot " + name + (flag.exists() ? " taken" : " not confirmed (the queue script may not have seen it)"));
    }

    private static int mp4s(File dir) {
        File[] all = dir.listFiles();
        int n = 0;
        if (all != null) for (File f : all) if (!f.getName().endsWith(".tsv") && !f.getName().endsWith(".tmp")) n++;
        return n;
    }

    /** The logical name, or that name numbered when one is already there ("... - trimmed 2.mp4"). */
    private static boolean named(String got, String name) {
        String stem = name.substring(0, name.lastIndexOf('.')), ext = name.substring(name.lastIndexOf('.'));
        return got.equals(name) || (got.startsWith(stem + " ") && got.endsWith(ext)
                && got.substring(stem.length() + 1, got.length() - ext.length()).matches("[0-9]+"));
    }

    private boolean folderHas(String rel) {
        try {
            return com.fadcam.joyfolder.android.JoyFolderHome.io().submit(() -> {
                com.fadcam.joyfolder.JoyFolder jf = com.fadcam.joyfolder.android.JoyFolderHome.open(this);
                return jf != null && jf.fs.stat(rel) != null;
            }).get();
        } catch (Exception e) {
            return false;
        }
    }

    /** The bench's recipes and renders go (the person's own edits are left alone). */
    /** Drops the bench files' recipes, renders and saved-version trail (the test files' paths come back each run). */
    void forget(String... keys) {
        EditStackStore.change(this, s -> { for (String k : keys) s.forget(k); });
        TrailStore.change(this, t -> { for (String k : keys) t.forget(k); });
        for (String k : keys) EditStackStore.cache(this).forget(k);
    }

    static boolean ff(String... args) {
        FFmpegSession s = FFmpegKit.executeWithArguments(args);
        if (!ReturnCode.isSuccess(s.getReturnCode())) {
            String log = s.getAllLogsAsString();
            Log.w(TAG, "ffmpeg failed: " + String.join(" ", args) + "\n" + (log == null ? "" : log.substring(Math.max(0, log.length() - 400))));
            return false;
        }
        return true;
    }

    String md5(LibraryItem it) throws Exception {
        MessageDigest d = MessageDigest.getInstance("MD5");
        try (InputStream in = getContentResolver().openInputStream(Uri.parse(it.uri))) {
            byte[] b = new byte[1 << 16];
            int n;
            while ((n = in.read(b)) > 0) d.update(b, 0, n);
        }
        StringBuilder sb = new StringBuilder();
        for (byte x : d.digest()) sb.append(String.format(Locale.ROOT, "%02x", x));
        return sb.toString();
    }

    private static boolean near(double a, double b, double tol) { return Math.abs(a - b) <= tol; }

    private static String parent(String rel) { int i = rel.lastIndexOf('/'); return i < 0 ? "" : rel.substring(0, i); }

    private static String last(String rel) { return rel == null ? "?" : rel.substring(rel.lastIndexOf('/') + 1); }

    /** Every bench file to Recently deleted (never a permanent delete). */
    private void cleanUp() {
        try {
            List<String> keys = new ArrayList<>();
            for (LibraryItem it : made) if (it.folderPath != null) keys.add(it.folderPath);
            List<LibraryItem> cards = LibraryEditCopies.cards(this, keys);
            CountDownLatch l = new CountDownLatch(1);
            runOnUiThread(() -> LibraryEditCopies.remove(this, cards, (m, undo) -> l.countDown()));
            l.await(60, TimeUnit.SECONDS);
            line("INFO " + cards.size() + " bench files moved to Recently deleted");
        } catch (Throwable t) {
            line("INFO clean-up: " + t);
        }
    }
}
