package com.fadcam.fadrec.ui;

import static com.fadcam.fadrec.ui.HoverRig.byId;
import static com.fadcam.fadrec.ui.HoverRig.main;
import static com.fadcam.fadrec.ui.HoverRig.place;
import static com.fadcam.fadrec.ui.HoverRig.quickTap;
import static com.fadcam.fadrec.ui.HoverRig.shell;
import static com.fadcam.fadrec.ui.HoverRig.shown;
import static com.fadcam.fadrec.ui.HoverRig.sleep;
import static com.fadcam.fadrec.ui.HoverRig.tap;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeTrue;

import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Rect;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.net.Uri;
import android.os.SystemClock;
import android.util.Log;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import com.fadcam.Constants;
import com.fadcam.R;
import com.fadcam.data.VideoIndexRepository;
import com.fadcam.media.OldRecorder;

import org.junit.After;
import org.junit.Before;

import java.io.File;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * STATE walk of Capture (tasks/specs/STATE_WALK_CAPTURE.md): the hands every walk needs. In by the lobby's own buttons, the
 * take by Capture's, and the result found in the Library and played in the player, all by touch.
 *
 * <p>What stands in for something on the emulator is told in the log, each line beginning "SKIPPED: ".</p>
 */
abstract class StateWalkTakeCase extends CameraRoomCase {
    static final String TAG = "CaptureWalk";
    /** The film and the player's words may differ by this many seconds. */
    static final int NEAR = 4;
    /**
     * The film may differ by this many seconds from what the clock on the picture said when the finger came down on Stop.
     * The pill shows whole seconds and is redrawn once a second (up to 2 s behind), the finger takes about half a second to
     * become Stop, and the clock starts about half a second late: about 3 s. The app's own time below is the real guard.
     */
    static final float PILL_NEAR = 3f;
    /** And by this many from the time the app itself had counted when Stop reached it. */
    static final float APP_NEAR = 1f;
    /**
     * A film's sound may be this many seconds shorter than its picture. Read from the 16 films our recorder made in the walks of 12-31:
     * the worst was 0.47 s short (a take of the screen), and its camera films were never short. Three times that worst.
     */
    static final float SOUND_NEAR = 1.5f;
    private static final Pattern CLOCK = Pattern.compile("(\\d+):(\\d\\d)");

    private Map<String, ?> was;

    @Before public void asFound() {
        com.fadcam.ui.lobby.comic.OldLobby.open();
        was = new HashMap<>(prefs.sharedPreferences.getAll());
        calm(false);     // the phone's own times: with more, the "saved" notice lies on the Library's chips for 30 s
        now = this;
    }

    @After public void asItWas() {
        com.fadcam.ui.lobby.comic.OldLobby.back();
        if (was == null) return;
        SharedPreferences.Editor e = prefs.sharedPreferences.edit();
        for (String k : new HashSet<>(prefs.sharedPreferences.getAll().keySet())) if (!was.containsKey(k)) e.remove(k);
        for (Map.Entry<String, ?> x : was.entrySet()) put(e, x.getKey(), x.getValue());
        e.commit();
    }

    @SuppressWarnings("unchecked")
    private static void put(SharedPreferences.Editor e, String k, Object v) {
        if (v instanceof Boolean) e.putBoolean(k, (Boolean) v);
        else if (v instanceof Integer) e.putInt(k, (Integer) v);
        else if (v instanceof Long) e.putLong(k, (Long) v);
        else if (v instanceof Float) e.putFloat(k, (Float) v);
        else if (v instanceof String) e.putString(k, (String) v);
        else if (v instanceof Set) e.putStringSet(k, (Set<String>) v);
    }

    private static StateWalkTakeCase now;

    /** Waits, and when it does not come keeps a picture of the screen as it stands then. */
    static void until(String what, long ms, HoverRig.Is is) {
        try {
            HoverRig.until(what, ms, is);
        } catch (AssertionError lost) {
            if (now != null) now.rig.shot(now.shot("lost"));
            throw lost;
        }
    }

    /**
     * The camera's walks are two methods, one for each recorder, because the old one's fault (POINTS.md, CAP-oldsound) stands in
     * tools/cloud/known-red.txt by the method's name and ours may not be excused with it. The one not meant leaves itself out.
     */
    void filmsWith(boolean old) {
        assumeTrue("SKIPPED: this run films with the other recorder", OldRecorder.on(rig.app) == old);
    }

    /** What is wrong with the films' lengths. */
    private final StringBuilder wrong = new StringBuilder();

    private void wrong(String what) { wrong.append(wrong.length() == 0 ? "" : ", and ").append(what); }

    interface Walk { void go() throws Exception; }

    /**
     * A walk with films. A film short of sound, or not as long as the clock said, is told at the end, so that it does not keep the rest from being walked, and beside
     * whatever else stopped the walk: each on a line of its own beginning with FAIL, as tools/cloud/class_result.py reads them.
     */
    void withFilms(Walk walk) throws Exception {
        try {
            walk.go();
        } catch (AssertionError other) {
            if (wrong.length() == 0) throw other;
            throw new AssertionError("\nFAIL " + wrong + "\nFAIL " + other.getMessage(), other);
        }
        assertTrue(wrong.toString(), wrong.length() == 0);
    }

    // ---- by touch

    /** The app as its icon opens it: new, or as it was left. */
    void icon() {
        Intent i = rig.app.getPackageManager().getLaunchIntentForPackage(rig.app.getPackageName());
        assertNotNull(i);
        rig.app.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    }

    /** The app opened new, and from the lobby into Capture by "Recording" in its New row. */
    void walkIn() {
        rig.app.startActivity(rig.app.getPackageManager().getLaunchIntentForPackage(rig.app.getPackageName())
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
        until("the lobby", 40_000, () -> shown(byId(R.id.lobby_new_row)));
        sleep(4000);
        lobbyToCapture();
    }

    void lobbyToCapture() {
        until("Recording in the lobby's New row", 10_000, () -> says(word(R.string.lobby_a11y_new_recording)) != null);
        tap(says(word(R.string.lobby_a11y_new_recording)));
        until("Capture", 15_000, () -> shown(byId(R.id.capture_modes)) || shown(byId(R.id.capture_record)));     // the modes are away while it films
        sleep(2500);
    }

    void captureToLobby() {
        tap(byId(R.id.capture_back));
        until("the lobby", 10_000, () -> shown(byId(R.id.lobby_new_row)));
        sleep(2500);
    }

    /** Out of the app by the phone's Home button, away a while, and back by the icon. */
    void homeAndBack(long away) {
        shell("input keyevent 3");
        until("the app is away", 8000, () -> !main(() -> activity().hasWindowFocus()));
        sleep(away);
        icon();
        until("the app is back", 15_000, () -> main(() -> activity().hasWindowFocus()));
        sleep(3000);
    }

    /** Camera, Screen or Audio on the switch at the top. */
    void mode(int hint) {
        View v = says(word(hint));
        assertNotNull("no such mode", v);
        tap(v);
        until("the mode is chosen", 6000, v::isSelected);
        sleep(1500);
    }

    /** A button that may be there only in a moment. */
    void hit(int id) {
        until("the button " + HoverRig.ins().getTargetContext().getResources().getResourceEntryName(id), 10_000, () -> shown(byId(id)));
        tap(byId(id));
    }

    String word(int id) { return rig.app.getString(id); }

    /** What shows and says exactly this, in its words or its label; the last window's first. */
    static View says(String words) { return find(words, false); }

    static View startsWith(String words) { return find(words, true); }

    private static View find(String words, boolean start) {
        return main(() -> {
            java.util.List<View> all = HoverRig.windows();
            for (int i = all.size() - 1; i >= 0; i--) {
                View v = find(all.get(i), words, start);
                if (v != null) return v;
            }
            return null;
        });
    }

    private static View find(View v, String words, boolean start) {
        if (v.getVisibility() != View.VISIBLE) return null;
        if (fits(v.getContentDescription(), words, start) || v instanceof TextView && fits(((TextView) v).getText(), words, start)) {
            if (shown(v)) return v;
        }
        if (v instanceof ViewGroup) {
            for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) {
                View k = find(((ViewGroup) v).getChildAt(i), words, start);
                if (k != null) return k;
            }
        }
        return null;
    }

    private static boolean fits(CharSequence s, String words, boolean start) {
        return s != null && (start ? s.toString().startsWith(words) : words.contentEquals(s));
    }

    // ---- the take's clock

    /** Seconds in a "0:12", -1 without one. */
    static int seconds(View v) {
        if (!(v instanceof TextView)) return -1;
        Matcher m = CLOCK.matcher(main(() -> ((TextView) v).getText().toString()));
        return m.find() ? Integer.parseInt(m.group(1)) * 60 + Integer.parseInt(m.group(2)) : -1;
    }

    /** What the pill on Capture's picture says. */
    int clock() {
        View pill = byId(R.id.capture_time_pill);
        return shown(pill) ? seconds(pill) : -1;
    }

    /** A take stopped by the finger: what the clock on the picture said just then, and what the app had counted when Stop reached it. */
    static final class Stop {
        int pill;
        float app;
    }

    /**
     * The finger on the record button, and the take's end. The clock is read as the finger comes down: read before the button was
     * looked for, it was 1 to 4 s old when Stop arrived.
     *
     * @param full on the whole screen, where a touch brings the buttons first
     */
    Stop stopTake(boolean screen, boolean full) {
        Rect r = null;
        for (int i = 0; r == null; i++) {
            if (full) awake();
            until("the record button", 10_000, () -> shown(byId(R.id.capture_record)));
            Rect at = HoverRig.settled(byId(R.id.capture_record));
            if (shown(byId(R.id.capture_record))) r = at;
            else assertTrue("LOST: the record button leaves before the finger comes", i < 2);
        }
        SharedPreferences p = prefs.sharedPreferences;
        String key = screen ? "screen_recording_start_time" : Constants.PREF_RECORDING_START_TIME;
        long began = p.getLong(key, 0), rested = screen ? 0 : p.getLong(Constants.PREF_RECORDING_ACCUMULATED_PAUSED_DURATION, 0);
        long rests = screen ? 0 : p.getLong(Constants.PREF_RECORDING_PAUSE_STARTED_AT, 0);       // a take that waits counts no further
        assertTrue("the app keeps no time of the take", began > 0);
        // The camera's recorder forgets its start as Stop reaches it. The screen's does so only once the film is closed: there the click counts.
        long[] end = {0};
        SharedPreferences.OnSharedPreferenceChangeListener forgets = (of, k) -> {
            if (key.equals(k) && !of.contains(key) && end[0] == 0) end[0] = SystemClock.elapsedRealtime();
        };
        if (!screen) main(() -> { p.registerOnSharedPreferenceChangeListener(forgets); return null; });
        Stop s = new Stop();
        try {
            s.pill = clock();
            long t = SystemClock.uptimeMillis(), down = SystemClock.elapsedRealtime();
            HoverRig.event(t, MotionEvent.ACTION_DOWN, r.centerX(), r.centerY());
            sleep(50);
            HoverRig.event(t, MotionEvent.ACTION_UP, r.centerX(), r.centerY());
            if (screen) end[0] = main(SystemClock::elapsedRealtime);       // the click ran before this
            until("stopped", 30_000, () -> !(screen ? prefs.isScreenRecordingInProgress() : prefs.isRecordingInProgress())
                    && !shown(byId(R.id.capture_time_pill)) && main(() -> end[0]) > 0);
            s.app = ((rests > 0 ? rests : end[0]) - began - rested) / 1000f;
            Log.i(TAG, "the clock: " + s.pill + " s at the finger, where the app had counted " + (down - began - rested) / 1000f
                    + " s; " + s.app + " s when Stop reached it");
        } finally {
            if (!screen) main(() -> { p.unregisterOnSharedPreferenceChangeListener(forgets); return null; });
        }
        return s;
    }

    void pauseAndGoOn() {
        hit(R.id.capture_pause);
        until("paused: the button says carry on", 10_000, () -> said(R.id.capture_pause, R.string.capture_ui_resume));
        sleep(1500);
        int at = clock();
        sleep(6000);
        assertEquals("the clock stands while paused", at, clock());
        hit(R.id.capture_pause);
        until("going again: the button says pause", 10_000, () -> said(R.id.capture_pause, R.string.capture_ui_pause));
        until("the clock goes on", 10_000, () -> clock() >= at + 2);
        assertTrue("the pause was added to the clock: " + at + " s, then " + clock() + " s", clock() <= at + 5);
    }

    // ---- the film

    File only() {
        assertEquals("one new film", 1, fresh().size());
        return fresh().iterator().next();
    }

    /**
     * The film once nothing writes to it any more, its length measured.
     * The Library measures a film with FFprobe; that ARM library ends the app on the Intel emulator. So the length is told to
     * the Library beforehand, as if it had measured it: a card's running time proves nothing here.
     */
    int finished(File film, Stop stop) throws Exception { return finished(film, stop, true, 5); }

    /**
     * @param heard the film is one with sound
     * @param few   it has more pictures than this
     */
    int finished(File film, Stop stop, boolean heard, int few) throws Exception {
        long[] last = {-1, 0};
        until("the film is finished", 40_000, () -> {
            boolean same = film.length() == last[0];
            last[1] = same ? last[1] + 1 : 0;
            last[0] = film.length();
            sleep(400);
            return last[1] > 8 && film.length() > 0;
        });
        // the film itself comes away with the pictures: what a player says of it can be read again outside; not called .mp4, or it is one more new film
        File films = new File(rig.app.getFilesDir(), "avatar-emu/films");
        films.mkdirs();
        java.nio.file.Files.copy(film.toPath(), new File(films, getClass().getSimpleName() + "-" + film.getName().replace(' ', '_') + ".film").toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        long ms = 0, picture = 0;
        float sound = 0;
        int pictures = 0;
        MediaExtractor x = new MediaExtractor();
        x.setDataSource(film.getAbsolutePath());
        StringBuilder in = new StringBuilder();
        for (int i = 0; i < x.getTrackCount(); i++) {
            MediaFormat f = x.getTrackFormat(i);
            String kind = String.valueOf(f.getString(MediaFormat.KEY_MIME));
            x.selectTrack(i);
            long end = 0;
            int n = 0;
            for (long t; (t = x.getSampleTime()) >= 0; n++) {
                end = Math.max(end, t / 1000);
                if (!x.advance()) { n++; break; }
            }
            x.unselectTrack(i);
            x.seekTo(0, MediaExtractor.SEEK_TO_CLOSEST_SYNC);
            in.append(kind).append(' ').append(n).append(" to ").append(end).append(" ms; ");
            if (kind.startsWith("video")) {
                pictures = n;
                picture = end;
            }
            // counted, not read off the last piece's time: with holes in it the sound still ends where the picture does
            if (kind.startsWith("audio")) sound = n * 1024f / f.getInteger(MediaFormat.KEY_SAMPLE_RATE);
            ms = Math.max(ms, end);
        }
        x.release();
        Log.i(TAG, film.getName() + " (" + film.length() + " bytes): " + in + "the clock said " + stop.pill + " s, the app " + stop.app + " s; sound held " + sound + " s");
        if (heard && picture / 1000f - sound > SOUND_NEAR) {
            wrong("the film's sound is shorter than its picture: " + Math.round(sound * 10) / 10f + " s of " + Math.round(picture / 100f) / 10f + " s");
        }
        assertTrue("no picture in the film", pictures > 0);
        if (pictures <= few) wrong("pictures in the film: " + pictures);     // told at the end too: what comes after this film is walked all the same
        measured(film, ms);
        if (Math.abs(ms / 1000f - stop.pill) > PILL_NEAR) wrong("the film lasts " + ms + " ms and the clock said " + stop.pill + " s at the finger");
        if (Math.abs(ms / 1000f - stop.app) > APP_NEAR) wrong("the film lasts " + ms + " ms and the app had counted " + stop.app + " s at Stop");
        return Math.round(ms / 1000f);
    }

    void measured(File film, long ms) throws Exception {
        Log.i(TAG, "SKIPPED: the Library's own measuring of the film's length: FFprobe is an ARM library and does not run on the emulator");
        String uri = Uri.fromFile(film).toString();
        VideoIndexRepository.getInstance(rig.app).persistDurationToDb(uri, ms, film.length(), film.lastModified());
        Class<?> tried = Class.forName("com.fadcam.ui.library.VideoLengths$Tried");
        java.lang.reflect.Constructor<?> c = tried.getDeclaredConstructor(long.class, long.class);
        c.setAccessible(true);
        java.lang.reflect.Field all = Class.forName("com.fadcam.ui.library.VideoLengths").getDeclaredField("TRIED");
        all.setAccessible(true);
        @SuppressWarnings("unchecked") Map<String, Object> m = (Map<String, Object>) all.get(null);
        m.put(uri, c.newInstance(film.length(), ms));
    }

    /** Wide or upright as a person sees it, and its shape: the longer side over the shorter, less than 0 when upright. */
    static float shape(File film) throws Exception {
        MediaExtractor x = new MediaExtractor();
        x.setDataSource(film.getAbsolutePath());
        try {
            for (int i = 0; i < x.getTrackCount(); i++) {
                MediaFormat f = x.getTrackFormat(i);
                if (!String.valueOf(f.getString(MediaFormat.KEY_MIME)).startsWith("video")) continue;
                float w = f.getInteger(MediaFormat.KEY_WIDTH), h = f.getInteger(MediaFormat.KEY_HEIGHT);
                boolean turned = f.containsKey(MediaFormat.KEY_ROTATION) && f.getInteger(MediaFormat.KEY_ROTATION) % 180 != 0;
                if (turned) { float t = w; w = h; h = t; }
                Log.i(TAG, film.getName() + " is seen " + w + "x" + h);
                return w >= h ? w / h : -h / w;
            }
        } finally {
            x.release();
        }
        throw new AssertionError("no picture in " + film);
    }

    // ---- where a person looks for it

    /** From Capture to the lobby, by its Library button to the Library, and there to one kind of thing. */
    void library(int kind) {
        captureToLobby();
        tap(byId(R.id.lobby_library_door));
        until("the Library", 15_000, () -> shown(byId(R.id.library_root)));
        sleep(3000);
        chip(word(kind) + ": ");
    }

    /** A chip of the Library's two rows, by what it says before its number. */
    void chip(String label) {
        until("the Library's chip " + label, 10_000, () -> startsWith(label) != null);
        View v = startsWith(label);
        tap(v);
        until(label + " is chosen", 6000, () -> { View now = startsWith(label); return now != null && now.isSelected(); });
        sleep(1500);
    }

    /** Its card in the Library, opened. */
    void open(String name) {
        until("a card for " + name, 25_000, () -> startsWith(name + ". ") != null);
        sleep(1500);
        rig.shot(shot("library"));
        tap(startsWith(name + ". "));
    }

    static String bare(File f) {
        int dot = f.getName().lastIndexOf('.');
        return dot < 0 ? f.getName() : f.getName().substring(0, dot);
    }

    /** The player on what was opened: it starts, says how long it is, shows a picture, pauses, and runs to its end. */
    void plays(int length, boolean picture) {
        until("the player", 15_000, () -> shown(byId(R.id.player_root)));
        calm(true);
        until("it plays", 30_000, () -> seconds(byId(R.id.player_time)) >= 1);
        controls();
        tap(byId(R.id.player_play));
        until("it pauses", 6000, () -> says(word(R.string.player_play)) != null);
        int at = seconds(byId(R.id.player_time));
        sleep(2500);
        rig.shot(shot("player"));
        assertEquals("paused, its time stands", at, seconds(byId(R.id.player_time)));
        int said = seconds(byId(R.id.player_length));
        if (picture) assertTrue("the player shows one flat colour", colours() > 4);
        controls();
        tap(byId(R.id.player_play));
        until("it runs to its end", length * 3000L + 30_000L, () -> seconds(byId(R.id.player_time)) >= length - NEAR);
        sleep(2500);
        rig.shot(shot("player_end"));
        Log.i(TAG, "the player's length: " + said + " s when paused, " + seconds(byId(R.id.player_length)) + " s at the end; the film's " + length + " s");
        assertTrue("the player says it lasts " + said + " s, and it lasts " + length + " s", Math.abs(said - length) <= NEAR);
        controls();
        tap(byId(R.id.player_back));
        until("the Library again", 10_000, () -> !shown(byId(R.id.player_root)) && shown(byId(R.id.library_root)));
        sleep(1000);
        calm(false);
    }

    private static void controls() {
        for (int i = 0; i < 4 && !steady(); i++) {
            Rect r = place(byId(R.id.player_touch));
            quickTap(r.exactCenterX(), r.top + r.height() * 0.4f);
            sleep(900);
        }
        until("a tap brings the player's buttons", 4000, StateWalkTakeCase::steady);
    }

    private static boolean steady() {
        View c = byId(R.id.player_controls);
        return shown(c) && c.getAlpha() > 0.9f;
    }

    /** Different colours in the middle of the screen, coarsely. */
    private static int colours() {
        Bitmap b = HoverRig.screen();
        Set<Integer> seen = new HashSet<>();
        for (int i = 0; i < 1600; i++) {
            int x = (int) (b.getWidth() * (0.2f + 0.6f * (i % 40) / 40f)), y = (int) (b.getHeight() * (0.38f + 0.24f * (i / 40) / 40f));
            seen.add(b.getPixel(x, y) & 0xF0F0F0);
        }
        Log.i(TAG, "colours in the player's picture: " + seen.size());
        return seen.size();
    }

    /** The Library closed by its own button. */
    void outOfTheLibrary() {
        tap(byId(R.id.library_back));
        until("the lobby again", 10_000, () -> !shown(byId(R.id.library_root)) && shown(byId(R.id.lobby_new_row)));
        sleep(1500);
    }

    private int pictures;

    /** walk_StateWalkCameraTakeTest_ours_3_player */
    String shot(String what) {
        return "walk_" + getClass().getSimpleName().replace("StateWalk", "").replace("Test", "") + "_"
                + (com.fadcam.media.OldRecorder.on(rig.app) ? "old" : "ours") + "_" + (++pictures) + "_" + what;
    }
}