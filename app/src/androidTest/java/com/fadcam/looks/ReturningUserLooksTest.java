package com.fadcam.looks;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.media.AudioManager;
import android.net.Uri;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.TextView;

import androidx.core.content.ContextCompat;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.MainActivity;
import com.fadcam.ui.faditor.FaditorEditorActivity;
import com.fadcam.ui.faditor.export.ExportService;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.motion.emu.MotionFootageTransitionTest;
import com.fadcam.ui.faditor.project.ProjectStorage;
import com.fadcam.joyfolder.JoyFolder;
import com.fadcam.joyfolder.JoyFs;
import com.fadcam.joyfolder.android.JoyFolderHome;
import com.fadcam.joyfolder.studio.StudioMirror;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * A returning user's film, start to share: a film of ours is exported so it stands in the Library, opened from there
 * in Studio, given captions, a music look and a photo, one clip slowed, exported and offered for sharing. Nothing in
 * the share sheet is touched. Only TEST things are made; the films are put in Recently deleted and the projects removed.
 * Media volume is 0 throughout and put back.
 */
@RunWith(AndroidJUnit4.class)
public final class ReturningUserLooksTest {

    private final Look look = new Look("returning");
    private final String stamp = "TEST returning " + System.currentTimeMillis() % 1_000_000;
    private final List<String> exports = new ArrayList<>();
    private final List<File> files = new ArrayList<>();

    private String ourUntitled;   // the film Open in Studio made of ours: its id, as the walk then edits it

    @Test
    public void returningUser() throws Exception {
        AudioManager am = (AudioManager) Look.app().getSystemService(Context.AUDIO_SERVICE);
        int volume = am.getStreamVolume(AudioManager.STREAM_MUSIC);
        SharedPreferences ui = Look.app().getSharedPreferences("faditor_ui", Context.MODE_PRIVATE);
        boolean coached = ui.getBoolean("coachmark_item_gestures_shown", false);
        ProjectStorage storage = new ProjectStorage(Look.app());
        List<String> before = ids(storage);
        BroadcastReceiver done = new BroadcastReceiver() {
            @Override public void onReceive(Context c, Intent i) {
                String p = i.getStringExtra(ExportService.EXTRA_OUTPUT_PATH);
                look.info("export finished: " + (p == null ? "no path given" : "a path given"));
                if (p != null) exports.add(p);
            }
        };
        ContextCompat.registerReceiver(Look.app(), done, new IntentFilter(ExportService.ACTION_EXPORT_COMPLETED),
                ContextCompat.RECEIVER_EXPORTED);
        try {
            am.setStreamVolume(AudioManager.STREAM_MUSIC, 0, 0);
            ui.edit().putBoolean("coachmark_item_gestures_shown", true).commit();
            look.step("1-a-film-of-ours-into-the-library", this::makeFilm);
            look.step("2-library-opens-it-in-studio", this::fromLibrary);
            look.step("3-captions", this::captions);
            look.step("4-music-look", this::musicLook);
            look.step("5-photo", this::photo);
            look.step("6-slow-a-clip", this::slow);
            look.step("7-export", () -> export(stamp + " b"));
            look.step("8-share-sheet", this::share);
            look.step("9-library-shares-the-export", this::libraryShare);
            look.step("10-library-renames-it", this::libraryRename);
            look.step("11-library-moves-it-to-trash", this::libraryTrash);
        } finally {
            Look.app().unregisterReceiver(done);
            binTestFilms();
            for (String id : ids(storage)) {
                FaditorProject p = storage.load(id);
                if (p == null) continue;
                String name = String.valueOf(p.getName());
                // only ours: new since this run began with our name; or the "Untitled N" that Open in Studio makes of
                // one of our TEST films (this run's or an earlier one's), still holding nothing but it
                if (!before.contains(id) && name.startsWith("TEST ")
                        || id.equals(ourUntitled)
                        || name.startsWith("Untitled") && onlyHolds(p, "TEST returning ")) {
                    look.info("removed TEST project: " + storage.delete(id));
                } else if (!before.contains(id)) {
                    look.info("a new project without our name was left alone");
                }
            }
            for (File f : files) f.delete();
            ui.edit().putBoolean("coachmark_item_gestures_shown", coached).commit();
            am.setStreamVolume(AudioManager.STREAM_MUSIC, volume, 0);
        }
    }

    /** A film made of one of our TEST films and nothing else. */
    private static boolean onlyHolds(FaditorProject p, String ours) {
        if (p == null || p.getTimeline().getClipCount() == 0) return false;
        for (int i = 0; i < p.getTimeline().getClipCount(); i++) {
            if (!Uri.decode(String.valueOf(p.getTimeline().getClip(i).getSourceUri())).contains(ours)) return false;
        }
        return p.getTimeline().getAudioClips().isEmpty() && p.getTimeline().getTextOverlays().isEmpty();
    }

    private static List<String> ids(ProjectStorage storage) {
        List<String> out = new ArrayList<>();
        for (ProjectStorage.ProjectSummary s : storage.listProjects()) out.add(s.id);
        return out;
    }

    /** Our films (their names begin "TEST returning ", so an earlier run's leftovers too) to the folder's Trash. */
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

    private static void find(JoyFolder jf, String dir, int depth, List<String> out) throws java.io.IOException {
        for (JoyFs.Entry e : jf.fs.list(dir)) {
            String rel = dir.isEmpty() ? e.name : dir + "/" + e.name;
            if (e.dir) {
                if (depth < 2 && !e.name.startsWith(".")) find(jf, rel, depth + 1, out);
            } else if (e.name.startsWith("TEST returning ") && e.name.endsWith(".mp4")) {
                out.add(rel);
            }
        }
    }

    private void makeFilm() throws Exception {
        File film = cache("TEST_returning.mp4");
        MotionFootageTransitionTest.film(film, 640, 360, 240);
        File talk = cache("TEST_returning.wav");
        StudioSoundLooksTest.speech(talk, 8000);
        FaditorProject p = new FaditorProject(stamp);
        p.getTimeline().addClip(new Clip(Uri.fromFile(film), 8000));
        p.getTimeline().addClip(new Clip(Uri.fromFile(film), 8000));
        com.fadcam.ui.faditor.model.AudioClip sound = new com.fadcam.ui.faditor.model.AudioClip(Uri.fromFile(talk), 8000);
        sound.setLabel("talk");
        sound.setLayerId("v");
        p.getTimeline().addAudioClip(sound, false);
        if (!new ProjectStorage(Look.app()).save(p)) throw new AssertionError("the project did not save");
        Look.app().startActivity(new Intent(Look.app(), FaditorEditorActivity.class)
                .putExtra(FaditorEditorActivity.EXTRA_PROJECT_ID, p.getId()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        studio();
        export(stamp);
    }

    private FaditorEditorActivity studio() throws Exception {
        look.waitFor("Studio's Export button", v -> named(v, "btn_export"), 30_000);
        Look.sleep(5000);
        if (!(Look.resumed() instanceof FaditorEditorActivity)) throw new AssertionError("not in Studio");
        FaditorEditorActivity open = (FaditorEditorActivity) Look.resumed();
        // every edit goes through here: a project that is not this run's own is never touched
        Object project = Look.get(open, "project");
        String name = project == null ? "" : String.valueOf(((FaditorProject) project).getName());
        if (project != null && onlyHolds((FaditorProject) project, stamp)) ourUntitled = ((FaditorProject) project).getId();
        if (!name.startsWith(stamp) && (project == null || !((FaditorProject) project).getId().equals(ourUntitled))) {
            open.finish();
            throw new AssertionError("Studio holds a project that is not ours; left alone");
        }
        return open;
    }

    private static boolean named(View v, String idName) {
        if (v.getId() == View.NO_ID) return false;
        try { return idName.equals(v.getResources().getResourceEntryName(v.getId())); }
        catch (android.content.res.Resources.NotFoundException e) { return false; }
    }

    private void export(String name) throws Exception {
        int had = exports.size();
        look.tap(look.waitFor("Export", v -> named(v, "btn_export"), 10_000));
        View now = look.want("Export now", 15_000);
        View field = look.waitFor("the file name", v -> v instanceof EditText, 5000);
        Look.main(() -> ((EditText) field).setText(name));
        Look.sleep(1000);
        look.shot("export-sheet");
        look.tap(now);
        look.waitFor("Export complete", v -> Look.says(v, "Export complete", false), 420_000);
        Look.sleep(2000);
        look.shot("export-complete");
        for (int i = 0; i < 20 && exports.size() == had; i++) Look.sleep(500);
        if (exports.size() == had) look.info("no export path was reported; the TEST film may stay in the Library");
    }

    private void fromLibrary() throws Exception {
        longPressInLibrary(stamp);
        look.tap(look.want("Open in Studio", 8000));
        studio();
        look.shot("studio-from-library");
    }

    /** The Library from the lobby, searched for these words, and the export's card held. */
    private void longPressInLibrary(String words) throws Exception {
        Look.app().startActivity(new Intent(Look.app(), MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
        Look.sleep(5000);
        // the lobby's Library heading, under the last project
        look.tap(look.waitFor("the lobby's LIBRARY", v -> v.isShown() && v instanceof TextView
                && ((TextView) v).getText().toString().equalsIgnoreCase("Library"), 15_000));
        Look.sleep(4000);
        // (the Library's own pictures may show the owner's films: this shot stays with the phone results)
        look.shot("library");
        // the Library may stand A to Z with many films: ours is searched for, as a person would
        look.tap(look.waitFor("the Library's search", v -> v.isShown() && Look.says(v, "Search", false), 10_000));
        Look.sleep(1500);
        View box = look.waitFor("the search box", v -> v instanceof EditText && v.isShown(), 8000);
        Look.main(() -> ((EditText) box).setText(words));     // typed keys did not reach it on the phone
        Look.sleep(3000);
        look.shot("library-searched");
        // the film, not the project of the same name that stands beside it
        View card = look.waitFor("our film's card", v -> v.isShown() && Look.says(v, words, false) && inList(v)
                && v.getParent() instanceof View
                && Look.firstIn((View) v.getParent(), w -> w instanceof TextView
                        && ((TextView) w).getText().toString().toUpperCase(java.util.Locale.ROOT).startsWith("PROJECT")) == null,
                20_000);
        look.hold(card, 900, null);       // a tap plays it; the long press offers what can be done with it
        Look.sleep(2500);
        look.shot("library-card-actions");
    }

    private void libraryShare() throws Exception {
        longPressInLibrary(stamp + " b");
        look.tap(look.want("Share", 8000));
        Look.sleep(4000);
        look.shot("library-share-sheet");     // may show contacts: stays with the phone results, never tapped
        Look.back();
        Look.sleep(1500);
    }

    private void libraryRename() throws Exception {
        longPressInLibrary(stamp + " b");
        look.tap(look.want("Rename", 8000));
        View field = look.waitFor("the name box", v -> v instanceof EditText && v.isShown()
                && ((EditText) v).getText().toString().contains(stamp), 8000);
        Look.main(() -> ((EditText) field).setText(stamp + " renamed"));
        Look.sleep(1500);
        look.shot("library-rename");
        // the sheet's title says Rename too: the button is the one under the box
        int[] under = new int[2];
        Look.main(() -> field.getLocationOnScreen(under));
        look.tap(look.waitFor("the Rename button", v -> {
            int[] at = new int[2];
            v.getLocationOnScreen(at);
            return v.isShown() && at[1] > under[1] && v instanceof TextView && ((TextView) v).getText().toString().equals("Rename");
        }, 8000));
        Look.sleep(4000);
        look.shot("library-renamed");
    }

    private void libraryTrash() throws Exception {
        longPressInLibrary(stamp + " renamed");
        look.tap(look.want("Move to Trash", 8000));
        Look.sleep(5000);
        look.shot("library-after-trash");
        View[] card = new View[1];
        Look.main(() -> card[0] = Look.first(v -> v.isShown() && inList(v) && Look.says(v, stamp + " renamed", false)));
        if (card[0] != null) throw new AssertionError("the card is still in the Library");
    }

    /** In the Library's list, not a message floating over it. */
    private static boolean inList(View v) {
        for (android.view.ViewParent p = v.getParent(); p != null; p = p.getParent()) {
            if (p.getClass().getName().contains("RecyclerView")) return true;
        }
        return false;
    }

    /** A tool of the bottom row by its name: brought into sight as a swipe would, then touched. */
    private void tool(String label) throws Exception {
        View t = look.waitFor("the tool " + label, v -> Look.says(v, label, true), 8000);
        Look.main(() -> t.requestRectangleOnScreen(new Rect(0, 0, t.getWidth(), t.getHeight()), true));
        Look.sleep(1500);
        View hit = t;
        while (!hit.hasOnClickListeners() && hit.getParent() instanceof ViewGroup) hit = (View) hit.getParent();
        look.tap(hit);
        Look.sleep(2500);
    }

    private void backToTimeline() {
        for (int i = 0; i < 3; i++) {
            View[] export = new View[1];
            Look.main(() -> export[0] = Look.first(v -> named(v, "btn_export") && v.hasWindowFocus()));
            if (export[0] != null) return;
            Look.back();
            Look.sleep(1500);
        }
    }

    private void captions() throws Exception {
        studio();
        tool("Captions");
        look.shot("captions-open");
        look.tap(look.want("Transcribe", 8000));
        Look.sleep(3000);
        look.shot("captions-asked");
        Look.sleep(20_000);
        look.shot("captions-after");
        look.tree("captions-after");
        View[] cancel = new View[1];
        Look.main(() -> cancel[0] = Look.first(v -> v.isShown() && Look.says(v, "Cancel", true)));
        if (cancel[0] != null) look.tap(cancel[0]);     // no speech model is asked for by a walk
        Look.sleep(1500);
        Look.back();                                    // the transcript drawer
        Look.sleep(1500);
        backToTimeline();
    }

    private void musicLook() throws Exception {
        studio();
        Look.call(studio(), "addWaveformVisualizer");   // what its tool runs
        Look.sleep(3000);
        look.shot("music-look-picker");
        look.tree("music-look-picker");
        backToTimeline();
        look.shot("music-look-after");
    }

    private void photo() throws Exception {
        File png = cache("TEST_returning_photo.png");
        Bitmap b = Bitmap.createBitmap(900, 600, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        c.drawColor(Color.rgb(20, 110, 190));
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(Color.rgb(250, 200, 40));
        c.drawCircle(450, 300, 220, p);
        try (OutputStream o = new FileOutputStream(png)) {
            b.compress(Bitmap.CompressFormat.PNG, 100, o);
        }
        Activity a = studio();
        // what the picker hands back; the picker itself is the phone's and is not touched
        Look.call(a, "onImageAsNewLayerPicked", Uri.fromFile(png));
        Look.sleep(6000);
        look.shot("photo-on-the-film");
        backToTimeline();
    }

    private void slow() throws Exception {
        Activity a = studio();
        Look.call(a, "selectSegment", 0);
        Look.sleep(2000);
        Look.call(a, "showSpeedSlider");               // what its tool runs
        Look.sleep(2000);
        look.shot("speed-open");
        look.tree("speed-open");
        View[] half = new View[1];
        Look.main(() -> half[0] = Look.first(v -> Look.says(v, "0.5x", true) || Look.says(v, "0.5×", true)));
        if (half[0] != null) {
            look.tap(half[0]);
            Look.sleep(2500);
            look.shot("speed-half");
        } else {
            look.info("no 0.5x chip in the speed tool; the clip was not slowed");
        }
        backToTimeline();
        look.shot("after-slowing");
    }

    private void share() throws Exception {
        look.tap(look.want("Share", 8000));
        Look.sleep(4000);
        look.shot("share-sheet");     // may show contacts: stays with the phone results, never tapped
        Look.back();
        Look.sleep(1500);
        look.shot("back-from-share");
    }

    private File cache(String name) {
        File f = new File(Look.app().getCacheDir(), name);
        files.add(f);
        return f;
    }
}
