package com.fadcam.looks;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.media.AudioManager;
import android.media.MediaMetadataRetriever;
import android.net.ConnectivityManager;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;

import androidx.core.content.ContextCompat;
import androidx.fragment.app.FragmentActivity;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.fadcam.MainActivity;
import com.fadcam.R;
import com.fadcam.joyfolder.JoyFolder;
import com.fadcam.joyfolder.JoyFs;
import com.fadcam.joyfolder.android.JoyFolderHome;
import com.fadcam.joyfolder.studio.ProjectSend;
import com.fadcam.joyfolder.studio.StudioMirror;
import com.fadcam.ui.faditor.FaditorEditorActivity;
import com.fadcam.ui.faditor.export.ExportService;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.motion.emu.MotionFootageTransitionTest;
import com.fadcam.ui.faditor.project.ProjectStorage;
import com.fadcam.ui.faditor.slides.GeneratedSlideView;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * P121 on a real phone: tasks/jobs/ONLINE_LIBRARY_PHONE_CHECK.md, one step() per walk step (9 needs a second phone).
 * The library is the repository's own test folder on the web. Only a TEST project of its own is made and removed, media
 * volume is 0 and put back, and an address the owner already saved is never touched (steps 3-7 and 11 are then left out).
 * The network goes off only with the argument {@code offline=true}, and is put back as it was.
 * No line this class writes holds the address or its mark.
 */
@RunWith(AndroidJUnit4.class)
public final class OnlineLibraryPhoneTest {

    private static final String MARK = "testmark121";
    private static final String HOST = "raw.githubusercontent.com";
    private static final String FOLDER_URL = "https://" + HOST + "/JoyRaptor/JoyCreator/joy-creator/tools/test-library/";
    private static final String NAME_START = "TEST online library ";
    private static final long FILM_MS = 5000;

    // the card as the preview draws it: words; colour; underline; stage; picture width; library font; words wear it
    private static final String PLAIN = "Hello there;rgb(255, 255, 255);none;rgb(34, 34, 34);0;none;false";
    private static final String STYLED = "Hello there;rgb(192, 40, 28);underline;rgb(243, 227, 195);0;none;false";
    private static final String STRIPED = "Hello there;rgb(192, 40, 28);underline;rgb(243, 227, 195);540;none;false";
    private static final String LETTERED = "Hello there;rgb(192, 40, 28);underline;rgb(243, 227, 195);540;loaded;true";

    /** What the phone had on before this turned it off; null while nothing is off. */
    private static String wifiWas, dataWas;

    private final Look look = new Look("online-library");
    private final String stamp = NAME_START + System.currentTimeMillis() % 1_000_000;
    private final boolean offline = "true".equals(InstrumentationRegistry.getArguments().getString("offline"));
    private final List<String> exports = new ArrayList<>();
    private final List<File> temps = new ArrayList<>();
    private String projectId;
    private String cardAsImported;
    private String cardWithPicks;

    @After
    public void networkBack() {
        restoreNetwork();
    }

    @Test
    public void onlineLibraryWalk() throws Exception {
        Context app = Look.app();
        AudioManager am = (AudioManager) app.getSystemService(Context.AUDIO_SERVICE);
        int volume = am.getStreamVolume(AudioManager.STREAM_MUSIC);
        SharedPreferences ui = app.getSharedPreferences("faditor_ui", Context.MODE_PRIVATE);
        boolean coached = ui.getBoolean("coachmark_item_gestures_shown", false);
        SharedPreferences slideImport = app.getSharedPreferences("studio_slide_import", Context.MODE_PRIVATE);
        boolean hadPlace = slideImport.contains("as_object");
        boolean asObject = slideImport.getBoolean("as_object", false);
        ProjectStorage storage = new ProjectStorage(app);
        List<String> before = ids(storage);

        // LibraryMemory's own file. One that holds our mark is a leftover of an earlier run of this test.
        File memory = new File(app.getNoBackupFilesDir(), "online-library.txt");
        if (memory.isFile() && new String(Files.readAllBytes(memory.toPath()), StandardCharsets.UTF_8).contains(MARK)) {
            memory.delete();
        }
        boolean ownersAddress = memory.isFile();

        BroadcastReceiver done = new BroadcastReceiver() {
            @Override public void onReceive(Context c, Intent i) {
                String p = i.getStringExtra(ExportService.EXTRA_OUTPUT_PATH);
                if (p != null) exports.add(p);
            }
        };
        ContextCompat.registerReceiver(app, done, new IntentFilter(ExportService.ACTION_EXPORT_COMPLETED),
                ContextCompat.RECEIVER_EXPORTED);
        try {
            am.setStreamVolume(AudioManager.STREAM_MUSIC, 0, 0);
            ui.edit().putBoolean("coachmark_item_gestures_shown", true).commit();

            look.step("1-project", this::makeProject);
            look.step("2-card", this::card);
            if (ownersAddress) {
                look.info("steps 3-7 and 11 skipped: the phone already holds an online library address of its owner; left alone");
            } else {
                look.step("3-open-the-library", this::openLibrary);
                look.step("4-pick-three", this::pickThree);
                look.step("5-refusals", this::refusals);
                look.step("6-undo-redo", this::undoRedo);
                if (offline) {
                    look.step("7-without-internet", () -> withoutInternet(true));
                } else {
                    look.info("steps 7 and 8 skipped: the queue is on Wi-Fi (the offline part; the film is still made and checked)");
                }
            }
            // step 8 stays offline when step 7 turned the network off
            look.step("8-film", () -> film(!ownersAddress));
            restoreNetwork();
            look.info("step 9 not done: no second phone");
            look.step("10-mark-nowhere", this::markNowhere);
            if (!ownersAddress) look.step("11-forget", () -> forget(memory));
        } finally {
            restoreNetwork();
            try {
                closeStudio();
            } catch (Throwable t) {
                look.info("Studio did not close: " + t.getClass().getSimpleName());
            }
            app.unregisterReceiver(done);
            // only an address this run saved
            if (!ownersAddress && memory.isFile()) memory.delete();
            binTestFilms();
            for (String id : ids(storage)) {
                FaditorProject p = storage.load(id);
                if (p == null || before.contains(id)) continue;
                if (String.valueOf(p.getName()).startsWith(NAME_START)) look.info("removed TEST project: " + storage.delete(id));
                else look.info("a new project without our name was left alone");
            }
            for (File f : temps) f.delete();
            ui.edit().putBoolean("coachmark_item_gestures_shown", coached).commit();
            if (hadPlace) slideImport.edit().putBoolean("as_object", asObject).commit();
            else slideImport.edit().remove("as_object").commit();
            am.setStreamVolume(AudioManager.STREAM_MUSIC, volume, 0);
        }
    }

    // ── the steps ───────────────────────────────────────────────────────

    private void makeProject() throws Exception {
        File video = temp("TEST_online_library.mp4");
        MotionFootageTransitionTest.film(video, 360, 640, 150);
        FaditorProject p = new FaditorProject(stamp);
        p.getTimeline().addClip(new Clip(Uri.fromFile(video), FILM_MS));
        if (!new ProjectStorage(Look.app()).save(p)) throw new AssertionError("the project did not save");
        projectId = p.getId();
        FaditorEditorActivity a = openStudio();
        seek(a, p.getTimeline().getTotalDurationMs());
        long at = (Long) Look.call(Look.get(a, "editorTimeline"), "getPlayheadPositionMs");
        look.shot("step1-playhead-at-end");
        check(Math.abs(at - FILM_MS) < 150, "the playhead is at " + at + " ms, not at the end");
    }

    private void card() throws Exception {
        FaditorEditorActivity a = studio();
        File card = new File(Look.app().getFilesDir(), "avatar-emu/test-card.html");
        check(card.isFile(), "the test card was not placed in the app's files");
        press(look.waitFor("the Add tool", v -> named(v, "tool_add_asset"), 10_000));
        press(look.want(str(R.string.add_tile_slide), 8000));
        press(look.want(str(R.string.studio_slideimport_as_clip), 8000));
        look.want(str(R.string.studio_slideimport_import_file), 5000);
        look.shot("step2-ai-slide-sheet");
        Look.back();    // Import .html file would open the system's picker: not touched
        Look.sleep(1000);

        // What the picker's result handler does with the file it gets.
        String html;
        try (InputStream in = Look.app().getContentResolver().openInputStream(Uri.fromFile(card))) {
            html = new String(read(in), StandardCharsets.UTF_8);
        }
        Look.call(a, "importSlideHtml", html, "external-file", false);
        String said = str(R.string.studio_toast_animated_slide_added_preparing_video_in);
        boolean told = seen(said, 6000);
        check(project(a).getTimeline().getClipCount() == 2, "clips on the film: " + project(a).getTimeline().getClipCount());
        check(project(a).getTimeline().getClip(1).isGeneratedSlide(), "the card is not after the video");
        cardAsImported = written(a);
        Look.sleep(3000);
        tapCard(a);
        expectCard(a, PLAIN);
        look.shot("photo-01-the-card");
        check(told, "the words 'Animated slide added' were not seen");
    }

    private void openLibrary() throws Exception {
        FaditorEditorActivity a = studio();
        openCodeSheet(a);
        press(look.want(str(R.string.online_library), 8000));
        String label = str(R.string.online_library_address);
        EditText box = (EditText) look.waitFor("the address box",
                v -> v instanceof EditText && Look.says(v, label, true), 10_000);
        Look.sleep(1000);
        check(box.getText().length() == 0, "the address box is not empty");
        look.shot("photo-02-address-empty");
        Look.main(() -> box.setText(FOLDER_URL + "?key=" + MARK));
        press(look.want(str(R.string.online_library_open), 5000));
        look.want("Warm paper", 45_000);
        look.want(str(R.string.online_library_styles), 2000);
        look.want(str(R.string.online_library_pictures), 2000);
        look.want(str(R.string.online_library_fonts), 2000);
        Look.sleep(1000);
        look.shot("photo-03-the-list");
    }

    private void pickThree() throws Exception {
        FaditorEditorActivity a = studio();
        // step 3 left the list open
        pick(a, null, "Warm paper", "library/warm-paper-", STYLED, "photo-04-warm-paper");
        openListAgain(a);
        pick(a, str(R.string.online_library_pictures), "Blue stripes", "library/stripes-", STRIPED, "photo-05-blue-stripes");
        openListAgain(a);
        pick(a, str(R.string.online_library_fonts), "Brush", "library/brush-", LETTERED, "photo-06-brush");
        cardWithPicks = written(a);
    }

    private void refusals() throws Exception {
        FaditorEditorActivity a = studio();
        String was = written(a);
        openListAgain(a);
        press(look.want(str(R.string.online_library_pictures), 8000));
        press(look.want("Moving ball", 8000));
        look.want(str(R.string.online_library_moves), 45_000);
        Look.sleep(1000);
        look.shot("photo-07-moving-ball");
        press(look.want(str(R.string.online_library_fonts), 8000));
        press(look.want("Broken font", 8000));
        look.want(str(R.string.online_library_broken_font), 45_000);
        Look.sleep(1000);
        look.shot("photo-08-broken-font");
        closeSheets(a);
        check(was.equals(written(a)), "a refused file changed the card");
        tapCard(a);
        expectCard(a, LETTERED);
        look.shot("step5-card-after-refusals");
    }

    private void undoRedo() throws Exception {
        FaditorEditorActivity a = studio();
        check(cardWithPicks != null && cardAsImported != null, "the picks were not all made");
        String[] back = { STRIPED, STYLED, PLAIN };
        for (int i = 0; i < 3; i++) {
            press(look.waitFor("Undo", v -> named(v, "btn_undo"), 8000));
            Look.sleep(1500);
            tapCard(a);
            expectCard(a, back[i]);
        }
        check(cardAsImported.equals(written(a)), "three Undos did not bring the card back to step 2");
        look.shot("step6-after-third-undo");
        String[] again = { STYLED, STRIPED, LETTERED };
        for (int i = 0; i < 3; i++) {
            press(look.waitFor("Redo", v -> named(v, "btn_redo"), 8000));
            Look.sleep(1500);
            tapCard(a);
            expectCard(a, again[i]);
        }
        check(cardWithPicks.equals(written(a)), "three Redos did not bring the card back to step 4");
        look.shot("step6-after-third-redo");
    }

    private void withoutInternet(boolean turnOff) throws Exception {
        if (turnOff) networkOff();
        closeStudio();
        // Recents cannot be swiped from inside the app's own test: the screens are cleared, the process lives on.
        look.info("step 7: Studio and the app's screens were closed and opened again; the app was not swiped from recents");
        Look.app().startActivity(new Intent(Look.app(), MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
        Look.sleep(4000);
        FaditorEditorActivity a = openStudio();
        tapCard(a);
        expectCard(a, LETTERED);
        look.shot("photo-09-offline-card");
        openCodeSheet(a);
        press(look.want(str(R.string.online_library), 8000));
        look.want(str(R.string.online_library_no_internet), 45_000);
        Look.sleep(1000);
        look.shot("photo-10-offline-library");
        closeSheets(a);
    }

    private void film(boolean withPicks) throws Exception {
        FaditorEditorActivity a = studio();
        closeSheets(a);
        long start = (Long) Look.call(Look.get(a, "editorTimeline"), "getSegmentStartTimeMs", 1);
        long end = project(a).getTimeline().getTotalDurationMs();
        String html = written(a);
        boolean styled = html.contains("library/warm-paper-") && html.contains("library/stripes-") && html.contains("library/brush-");

        int had = exports.size();
        press(look.waitFor("Export", v -> named(v, "btn_export"), 10_000));
        View now = look.want(str(R.string.faditor_export_confirm_action), 15_000);
        View field = look.waitFor("the file name", v -> v instanceof EditText, 5000);
        Look.main(() -> ((EditText) field).setText(stamp));
        Look.sleep(1000);
        look.shot("step8-export-sheet");
        look.tap(now);
        String complete = str(R.string.faditor_export_completed);
        look.waitFor("Export complete", v -> Look.says(v, complete, false), 600_000);
        for (int i = 0; i < 40 && exports.size() == had; i++) Look.sleep(500);
        look.shot("step8-export-complete");
        check(exports.size() > had, "the export gave no path");
        String path = exports.get(exports.size() - 1);

        MediaMetadataRetriever r = new MediaMetadataRetriever();
        try {
            if (path.startsWith("content:") || path.startsWith("file:")) r.setDataSource(Look.app(), Uri.parse(path));
            else r.setDataSource(path);
            Bitmap plain = frame(r, 2000);
            save(plain, "film-plain-video.png");
            long first = start + 8, last = end - 80;
            Bitmap opening = frame(r, first);
            save(opening, "photo-12-film-card-first-moment.png");
            long mid = (start + end) / 2;
            save(frame(r, mid), "photo-11-film-card-middle.png");
            for (int i = 1; i <= 5; i++) save(frame(r, start + (end - start) * i / 6), "film-card-" + i + ".png");

            // Every frame of the card: none may be the plain video, or lose its picture or words.
            List<String> bad = new ArrayList<>();
            int frames = 0;
            for (long ms = first; ms <= last; ms += 33) {
                Bitmap f = frame(r, ms);
                frames++;
                boolean ok = differs(f, plain) > 0.3 && (!withPicks || (share(f, STRIPES) > 0.4 && share(f, RED) > 0.002));
                if (!ok) {
                    bad.add(ms + " ms");
                    if (bad.size() <= 3) save(f, "film-bad-frame-" + bad.size() + ".png");
                }
                f.recycle();
            }
            look.info("card frames looked at: " + frames);
            check(!withPicks || styled, "the card in the project lacks one of the three picks");
            check(bad.isEmpty(), bad.size() + " of " + frames + " card frames are not the card, first at " + (bad.isEmpty() ? "" : bad.get(0)));
            if (withPicks) {
                double from = middleOfRed(opening), to = middleOfRed(frame(r, last));
                check(to > from + opening.getWidth() * 0.08, "the words did not slide right: " + Math.round(from) + " to " + Math.round(to) + " px");
            }
        } finally {
            r.release();
        }
    }

    private void markNowhere() throws Exception {
        check(projectId != null, "there is no project");
        closeStudio();
        ProjectStorage storage = new ProjectStorage(Look.app());
        List<String> finds = new ArrayList<>();
        File dir = storage.projectDir(projectId);
        check(new File(dir, ProjectStorage.PROJECT_FILE).isFile(), "no saved project file");
        scan(dir, dir, finds);

        String inFolder = null;
        for (int i = 0; i < 40 && inFolder == null; i++, Look.sleep(500)) inFolder = StudioMirror.folderPathOf(Look.app(), projectId);
        JoyFolder jf = JoyFolderHome.open(Look.app());
        if (inFolder != null && jf != null) {
            if (holdsMark(jf.readAll(inFolder))) finds.add("the folder's project file");
        } else {
            look.info("step 10: no project file in the Joy Creator folder to search");
        }

        // The .joy file that Share would send, made the same way.
        File out = new File(Look.app().getCacheDir(), "TEST_online_library_send");
        File joy = ProjectSend.packTo(Look.app(), projectId, stamp, true, out);
        temps.add(joy);
        temps.add(out);
        try (ZipFile z = new ZipFile(joy)) {
            for (Enumeration<? extends ZipEntry> e = z.entries(); e.hasMoreElements(); ) {
                ZipEntry one = e.nextElement();
                try (InputStream in = z.getInputStream(one)) {
                    if (holdsMark(one.getName().getBytes(StandardCharsets.UTF_8)) || holdsMark(read(in))) finds.add(".joy:" + one.getName());
                }
            }
        }
        check(finds.isEmpty(), "the mark or the website is in: " + finds);
    }

    private void forget(File memory) throws Exception {
        FaditorEditorActivity a = openStudio();
        String was = written(a);
        tapCard(a);
        openCodeSheet(a);
        press(look.want(str(R.string.online_library), 8000));
        press(look.want(str(R.string.online_library_forget), 45_000));
        look.want(str(R.string.online_library_forgotten), 8000);
        Look.sleep(1000);
        look.shot("photo-15-forgotten");
        check(!memory.exists(), "the address is still saved");
        closeSheets(a);
        check(was.equals(written(a)), "forgetting changed the card");
        tapCard(a);
        expectCard(a, LETTERED);
        look.shot("step11-card-after-forget");
    }

    // ── Studio ──────────────────────────────────────────────────────────

    private FaditorEditorActivity openStudio() throws Exception {
        check(projectId != null, "there is no project");
        Look.app().startActivity(new Intent(Look.app(), FaditorEditorActivity.class)
                .putExtra(FaditorEditorActivity.EXTRA_PROJECT_ID, projectId).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        look.waitFor("Studio's Export button", v -> named(v, "btn_export"), 30_000);
        Look.sleep(5000);
        return studio();
    }

    /** The open editor, and only when it holds this run's own project. */
    private FaditorEditorActivity studio() {
        Activity now = Look.resumed();
        check(now instanceof FaditorEditorActivity, "not in Studio");
        FaditorEditorActivity a = (FaditorEditorActivity) now;
        FaditorProject p = (FaditorProject) Look.get(a, "project");
        check(p != null && p.getId().equals(projectId), "Studio holds a project that is not ours; left alone");
        return a;
    }

    private void closeStudio() {
        Activity now = Look.resumed();
        if (!(now instanceof FaditorEditorActivity)) return;
        Look.main(now::finish);
        Look.sleep(3000);
    }

    private static FaditorProject project(Activity a) {
        return (FaditorProject) Look.get(a, "project");
    }

    private static void seek(Activity a, long ms) {
        Look.call(a, "seekMarkerPosition", ms);
        Look.sleep(1500);
    }

    /** The card's HTML as the project holds it now. */
    private static String written(Activity a) throws IOException {
        FaditorProject p = project(a);
        for (int i = 0; i < p.getTimeline().getClipCount(); i++) {
            Clip c = p.getTimeline().getClip(i);
            if (!c.isGeneratedSlide()) continue;
            File f = new File(Uri.parse(c.getGeneratedSource().htmlUri).getPath());
            return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
        }
        throw new AssertionError("no card on the film");
    }

    /** Where the card's middle stands on the timeline, with the playhead brought there. */
    private float[] cardSpot(Activity a) {
        Object timeline = Look.get(a, "editorTimeline");
        long start = (Long) Look.call(timeline, "getSegmentStartTimeMs", 1);
        long mid = (start + project(a).getTimeline().getTotalDurationMs()) / 2;
        seek(a, mid);
        float x = (Float) Look.call(timeline, "getViewXForTimelineMs", mid);
        float y = (Float) Look.call(timeline, "masterContentTopPx") + (Float) Look.call(timeline, "spineTrackHeightPx") / 2f;
        android.graphics.Rect r = Look.placeNow((View) timeline);
        return new float[] { r.left + x, r.top + y };
    }

    private void tapCard(Activity a) {
        float[] at = cardSpot(a);
        Look.tapAt(at[0], at[1]);
        Look.sleep(2000);
    }

    /** Double tap on the card on the timeline. When that opens nothing it is a FAIL line, and the sheet is opened for the rest. */
    private void openCodeSheet(Activity a) {
        closeSheets(a);
        float[] at = cardSpot(a);
        Look.sleep(1000);
        Look.doubleTapAt(at[0], at[1]);
        if (seen(str(R.string.online_library), 6000)) return;
        look.fail("double-tap", "a double tap on the card did not open Slide code");
        Look.call(a, "showSlideCodeSheet", project(a).getTimeline().getClip(1));
        look.want(str(R.string.online_library), 8000);
    }

    private void openListAgain(Activity a) throws Exception {
        openCodeSheet(a);
        press(look.want(str(R.string.online_library), 8000));
        look.want(str(R.string.online_library_forget), 45_000);
        View[] box = new View[1];
        String label = str(R.string.online_library_address);
        Look.main(() -> box[0] = Look.first(v -> v instanceof EditText && Look.says(v, label, true)));
        check(box[0] == null, "it asked for the address again");
    }

    private void pick(Activity a, String kind, String name, String inCard, String expected, String photo) throws Exception {
        if (kind != null) press(look.want(kind, 8000));
        press(look.want(name, 8000));
        boolean told = seen(str(R.string.studio_toast_slide_updated_re_rendering_in_background), 45_000);
        for (int i = 0; i < 80 && (sheetUp(a, "onlineLibrary") || sheetUp(a, "slideCode")); i++) Look.sleep(250);
        check(!sheetUp(a, "onlineLibrary") && !sheetUp(a, "slideCode"), "the sheets did not close after " + name);
        check(written(a).contains(inCard), name + " is not in the card");
        Look.sleep(2000);
        tapCard(a);
        expectCard(a, expected);
        look.shot(photo);
        if (!told) look.fail("toast " + name, "'Slide updated' was not seen");
    }

    private static boolean sheetUp(Activity a, String tag) {
        boolean[] up = new boolean[1];
        Look.main(() -> up[0] = ((FragmentActivity) a).getSupportFragmentManager().findFragmentByTag(tag) != null);
        return up[0];
    }

    private static void closeSheets(Activity a) {
        for (int i = 0; i < 3 && (sheetUp(a, "onlineLibrary") || sheetUp(a, "slideCode") || sheetUp(a, "slideImport")); i++) {
            Look.back();
        }
    }

    /** The card in the preview reads as {@code expected}. */
    private void expectCard(Activity a, String expected) throws Exception {
        String js = "(function(){var l=document.getElementById('label');if(!l)return '';var s=getComputedStyle(l),i=document.images[0];"
                + "var f=Array.from(document.fonts).filter(function(x){return x.family.indexOf('joy-')>=0})[0];"
                + "return [l.textContent,s.color,s.textDecorationLine,getComputedStyle(document.getElementById('stage')).backgroundColor,"
                + "i?i.naturalWidth:0,f?f.status:'none',s.fontFamily.indexOf('joy-library-brush')>=0].join(';')})()";
        String said = "no card in the preview";
        for (int i = 0; i < 30; i++, Look.sleep(500)) {
            View[] view = new View[1];
            Look.main(() -> view[0] = Look.first(v -> v instanceof GeneratedSlideView));
            if (view[0] == null) continue;
            String[] out = new String[1];
            CountDownLatch done = new CountDownLatch(1);
            Look.main(() -> ((GeneratedSlideView) view[0]).evaluateJavascript(js, v -> { out[0] = v; done.countDown(); }));
            done.await(10, TimeUnit.SECONDS);
            said = String.valueOf(out[0]).replace("\"", "");
            if (said.equals(expected)) {
                Look.sleep(1500);
                return;
            }
        }
        throw new AssertionError("the card reads " + said + ", expected " + expected);
    }

    // ── touching and finding ────────────────────────────────────────────

    /** Brought into sight as a swipe would, then touched. */
    private void press(View v) {
        Look.main(() -> v.requestRectangleOnScreen(new android.graphics.Rect(0, 0, v.getWidth(), v.getHeight()), true));
        Look.sleep(800);
        View hit = v;
        while (!hit.hasOnClickListeners() && hit.getParent() instanceof ViewGroup) hit = (View) hit.getParent();
        look.tap(hit);
        Look.sleep(800);
    }

    private boolean seen(String words, long ms) {
        try {
            look.wantPart(words, ms);
            return true;
        } catch (AssertionError e) {
            return false;
        }
    }

    private static boolean named(View v, String idName) {
        if (v.getId() == View.NO_ID) return false;
        try { return idName.equals(v.getResources().getResourceEntryName(v.getId())); }
        catch (android.content.res.Resources.NotFoundException e) { return false; }
    }

    private static String str(int id) {
        Activity a = Look.resumed();
        return (a != null ? a : Look.app()).getString(id);
    }

    private static void check(boolean ok, String why) {
        if (!ok) throw new AssertionError(why);
    }

    // ── the network ─────────────────────────────────────────────────────

    private void networkOff() throws Exception {
        String wifi = shell("settings get global wifi_on").trim();
        String data = shell("settings get global mobile_data").trim();
        wifiWas = wifi;
        dataWas = data;
        shell("svc wifi disable");
        shell("svc data disable");
        ConnectivityManager m = (ConnectivityManager) Look.app().getSystemService(Context.CONNECTIVITY_SERVICE);
        for (int i = 0; i < 40 && m.getActiveNetwork() != null; i++) Look.sleep(500);
        check(m.getActiveNetwork() == null, "the internet did not go off");
    }

    /** Puts on exactly what was on. Does nothing when this never turned it off. */
    private static void restoreNetwork() {
        if (wifiWas == null) return;
        try {
            // wifi_on: 1 on, 2 on in flight mode
            if ("1".equals(wifiWas) || "2".equals(wifiWas)) shell("svc wifi enable");
            if ("1".equals(dataWas)) shell("svc data enable");
            wifiWas = null;
            dataWas = null;
        } catch (IOException e) {
            android.util.Log.w(Look.TAG, "FAIL  online-library network: it was not put back", e);
        }
    }

    private static String shell(String command) throws IOException {
        try (InputStream in = new ParcelFileDescriptor.AutoCloseInputStream(
                Look.ins().getUiAutomation().executeShellCommand(command))) {
            return new String(read(in), StandardCharsets.UTF_8);
        }
    }

    // ── the film's pictures ─────────────────────────────────────────────

    private static Bitmap frame(MediaMetadataRetriever r, long ms) {
        Bitmap b = r.getFrameAtTime(ms * 1000, MediaMetadataRetriever.OPTION_CLOSEST);
        if (b == null) throw new AssertionError("no frame at " + ms + " ms");
        return Bitmap.createScaledBitmap(b, 270, Math.max(1, b.getHeight() * 270 / b.getWidth()), true);
    }

    private interface Ink { boolean is(int c); }

    private static final Ink STRIPES = c -> Color.blue(c) > 160 && Color.red(c) < 160 && Color.blue(c) - Color.red(c) > 80;
    private static final Ink RED = c -> Color.red(c) > 130 && Color.green(c) < 100 && Color.blue(c) < 100;

    private static double share(Bitmap b, Ink ink) {
        int n = 0, all = 0;
        for (int y = 0; y < b.getHeight(); y += 2) {
            for (int x = 0; x < b.getWidth(); x += 2, all++) if (ink.is(b.getPixel(x, y))) n++;
        }
        return (double) n / all;
    }

    private static double middleOfRed(Bitmap b) {
        long sum = 0, n = 0;
        for (int y = 0; y < b.getHeight(); y++) {
            for (int x = 0; x < b.getWidth(); x++) if (RED.is(b.getPixel(x, y))) { sum += x; n++; }
        }
        return n == 0 ? 0 : (double) sum / n;
    }

    /** The share of pixels that are clearly not the same. */
    private static double differs(Bitmap a, Bitmap b) {
        int n = 0, all = 0;
        for (int y = 0; y < Math.min(a.getHeight(), b.getHeight()); y += 2) {
            for (int x = 0; x < Math.min(a.getWidth(), b.getWidth()); x += 2, all++) {
                int p = a.getPixel(x, y), q = b.getPixel(x, y);
                if (Math.abs(Color.red(p) - Color.red(q)) + Math.abs(Color.green(p) - Color.green(q))
                        + Math.abs(Color.blue(p) - Color.blue(q)) > 36) n++;
            }
        }
        return (double) n / all;
    }

    private void save(Bitmap b, String file) throws IOException {
        try (FileOutputStream o = new FileOutputStream(new File(look.dir, file))) {
            b.compress(Bitmap.CompressFormat.PNG, 100, o);
        }
        look.say("LOOK  online-library film: " + file);
    }

    // ── files ───────────────────────────────────────────────────────────

    private static boolean holdsMark(byte[] b) {
        String s = new String(b, StandardCharsets.ISO_8859_1).toLowerCase(Locale.ROOT);
        return s.contains(MARK) || s.contains(HOST);
    }

    /** Names only, never what is in them. */
    private static void scan(File root, File dir, List<String> finds) throws IOException {
        File[] all = dir.listFiles();
        if (all == null) return;
        for (File f : all) {
            if (f.isDirectory()) scan(root, f, finds);
            else if (holdsMark(Files.readAllBytes(f.toPath()))) finds.add(root.toURI().relativize(f.toURI()).getPath());
        }
    }

    private static byte[] read(InputStream in) throws IOException {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        byte[] buf = new byte[16384];
        for (int n; (n = in.read(buf)) != -1; ) o.write(buf, 0, n);
        return o.toByteArray();
    }

    private static List<String> ids(ProjectStorage storage) {
        List<String> out = new ArrayList<>();
        for (ProjectStorage.ProjectSummary s : storage.listProjects()) out.add(s.id);
        return out;
    }

    /** Our exported films (an earlier run's leftovers too) to the folder's Trash. */
    private void binTestFilms() {
        try {
            JoyFolder jf = JoyFolderHome.open(Look.app());
            if (jf == null) return;
            List<String> ours = new ArrayList<>();
            find(jf, "", 0, ours);
            look.info("TEST films to Trash: " + StudioMirror.trashFiles(Look.app(), ours));
        } catch (Exception e) {
            look.info("TEST films were left in the Library: " + e);
        }
    }

    private static void find(JoyFolder jf, String dir, int depth, List<String> out) throws IOException {
        for (JoyFs.Entry e : jf.fs.list(dir)) {
            String rel = dir.isEmpty() ? e.name : dir + "/" + e.name;
            if (e.dir) {
                if (depth < 2 && !e.name.startsWith(".")) find(jf, rel, depth + 1, out);
            } else if (e.name.startsWith(NAME_START) && e.name.endsWith(".mp4")) {
                out.add(rel);
            }
        }
    }

    private File temp(String name) {
        File f = new File(Look.app().getCacheDir(), name);
        temps.add(f);
        return f;
    }
}
