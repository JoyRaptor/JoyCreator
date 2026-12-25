package com.fadcam.fadrec.ui;

import static com.fadcam.fadrec.ui.HoverRig.main;
import static com.fadcam.fadrec.ui.HoverRig.shown;
import static com.fadcam.fadrec.ui.HoverRig.sleep;
import static com.fadcam.fadrec.ui.HoverRig.tap;
import static com.fadcam.fadrec.ui.HoverRig.until;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.database.Cursor;
import android.graphics.Point;
import android.graphics.Rect;
import android.provider.MediaStore;
import android.text.Spanned;
import android.text.style.BackgroundColorSpan;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.RecyclerView;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.Constants;
import com.fadcam.FLog;
import com.fadcam.Log;
import com.fadcam.R;
import com.fadcam.ui.DebugLogBottomSheetFragment;
import com.fadcam.ui.joybot.JoybotSwitch;
import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;

import cc.joycreator.log.StuckOldLog;

import org.junit.After;
import org.junit.Before;
import org.junit.FixMethodOrder;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.ErrorCollector;
import org.junit.runner.RunWith;
import org.junit.runners.MethodSorters;

import java.util.ArrayList;
import java.util.List;

/** The debug log as a person meets it: the switch on its page, what is then written, and looking through it. */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
@RunWith(AndroidJUnit4.class)
public class LogOnPhoneTest extends CameraRoomCase {

    /** One mistake does not hide the rest: what fails here is told at the end, and the test goes on. */
    @Rule public final ErrorCollector faults = new ErrorCollector();

    private interface Step { void go() throws Exception; }

    private void step(Step s) {
        try {
            s.go();
        } catch (Throwable t) {
            faults.addError(t);
        }
    }

    @Before public void off() {
        if (prefs == null) return;
        prefs.sharedPreferences.edit().putBoolean(Constants.PREF_DEBUG_DATA, false).commit();
        Log.setDebugEnabled(false);
        sleep(600);
        Log.deleteLogs(rig.app, Log.ownLogs(rig.app).keySet());
    }

    @After public void offAgain() { off(); }

    /** One of the lines the app really has (FragmentNav): of any other no word is kept. */
    private static final String LINE = "prewarmFragmentIfMissing: Failed for position ";

    @Test public void a_offWritesNothingAndMakesNoFile() {
        step(() -> assertEquals("no file to begin with", 0, files()));
        room();
        FLog.w("FragmentNav", LINE + 11);
        FLog.e("LogOnPhoneTest", "Camera failed", new IllegalStateException("closed"));
        Log.setRecordingActive(true);
        sheet();
        sleep(1500);
        rig.shot("log_off");
        step(() -> assertFalse("the switch shows it is off", inSheet(JoybotSwitch.class).isChecked()));
        step(() -> assertEquals("nothing is written, and looking at it makes no file", 0, files()));
        step(() -> assertEquals("", Log.readLogAsHtml(rig.app)));
    }

    @Test public void b_theSwitchTurnsItOn() {
        room();                          // today's app: the old Home, which used to start the log, is never opened
        sheet();
        step(() -> tap(inSheet(JoybotSwitch.class)));
        step(() -> until("the choice is kept", 3000, () -> prefs.isDebugLoggingEnabled()));
        if (!prefs.isDebugLoggingEnabled()) on();        // the switch has failed and is told; the rest can still be seen
        FLog.w("FragmentNav", LINE + 11);
        FLog.w("FragmentNav", LINE + "of 'our last film' https://a.example/x?key=1 token=SECRETabc123");
        FLog.w("DocEdit", "could not read our last film");
        FLog.e("LogOnPhoneTest", "Camera failed", new IllegalStateException("closed"));
        for (String s : new String[]{LINE + 11, "could not read", "IllegalStateException", "Debug logging enabled. App="}) {
            step(() -> until("\"" + s + "\" is written", 8000, () -> Log.readLogAsHtml(rig.app).contains(s)));
        }
        String log = Log.readLogAsHtml(rig.app);
        for (String s : new String[]{"our last film", "a.example", "SECRET"}) step(() -> assertFalse(s + " is in the log", log.contains(s)));
        step(() -> assertEquals("one file", 1, files()));

        step(this::close);
        sheet();
        sleep(2500);
        rig.shot("log_on");
        step(() -> assertTrue("the switch shows it is on", inSheet(JoybotSwitch.class).isChecked()));
        step(() -> assertTrue("the page shows the log", rows().stream().anyMatch(r -> r.toString().contains("Debug logging enabled"))));
        step(() -> everyWordCanBeRead("log_words", R.string.debug_log_older));
        step(() -> tap(inSheet(JoybotSwitch.class)));
        step(() -> until("off again", 3000, () -> !prefs.isDebugLoggingEnabled()));
        sleep(1500);
        FLog.w("FragmentNav", LINE + 12);
        sleep(1500);
        step(() -> assertFalse("nothing more is written", Log.readLogAsHtml(rig.app).contains(LINE + 12)));
    }

    /** An old log that cannot be cleaned is not offered, and the page says why; with the usual letters and with the largest. */
    @Test public void c_anOldLogThatStaysSaysWhy() throws Exception {
        String was = HoverRig.shell("settings get system font_scale").trim();
        try {
            StuckOldLog.lay(rig.app);
            for (String letters : new String[]{"1.0", "2.0"}) {
                HoverRig.shell("settings put system font_scale " + letters);
                sleep(1500);
                room();
                sheet();
                String name = "log_not_clean_" + letters.charAt(0);
                String why = rig.app.getString(R.string.debug_log_not_clean, rig.app.getString(R.string.debug_log_delete_title));
                step(() -> until("the page says why", 8000, () -> saying(why).size() > 0));
                rig.shot(name + "_top");
                step(() -> assertEquals("it says so once", 1, saying(why).size()));
                step(() -> {        // nobody has scrolled yet: all of it with the usual letters, its beginning with the largest
                    int[] of = lines(saying(why).get(0));
                    assertTrue("LOST: why Share is off can be seen at once: lines " + of[0] + " to " + of[1] + " of " + of[2],
                            of[0] == 0 && of[1] >= (letters.equals("1.0") ? of[2] : 1));
                });
                step(() -> assertEquals("nothing is offered", 0, rows().size()));
                step(() -> assertTrue("Share is not offered", Log.getSharableLogUri(rig.app) == null));
                step(() -> everyWordCanBeRead(name + "_words", R.string.debug_log_older));
                step(this::close);
            }
        } finally {
            HoverRig.shell("settings put system font_scale " + (was.isEmpty() || was.equals("null") ? "1.0" : was));
            StuckOldLog.free(rig.app);
        }
    }

    /** The page says such a log can be deleted here: it asks by name, No keeps it, Yes takes it and no other file. */
    @Test public void d_deleteTakesTheLogThatStays() throws Exception {
        android.content.ContentValues v = new android.content.ContentValues();
        v.put("_display_name", "log test notes.html");
        v.put("mime_type", "text/html");
        v.put("relative_path", "Download/Joy Creator");
        android.net.Uri notes = rig.app.getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
        try {
            StuckOldLog.lay(rig.app);
            room();
            sheet();
            String title = rig.app.getString(R.string.debug_log_delete_title);
            step(() -> until("Delete is on, Share is not", 8000, () -> row(title).isEnabled() && !row(rig.app.getString(R.string.debug_log_share_title)).isEnabled()));
            rig.shot("log_delete_on");
            for (int button : new int[]{android.R.id.button2, android.R.id.button1}) {
                step(() -> tap(row(title)));
                step(() -> until("it asks", 5000, () -> asked() != null));
                step(() -> assertTrue("it names the file: " + asked(), asked().contains("Download/Joy Creator/JoyCreator_debug")));
                step(() -> assertFalse("and only that", asked().contains("notes")));
                if (button == android.R.id.button2) rig.shot("log_delete_ask");
                step(() -> tap(HoverRig.byId(button)));
                sleep(2000);
                int left = button == android.R.id.button2 ? 1 : 0;
                step(() -> assertEquals("logs left", left, files()));
            }
            step(() -> assertFalse(Log.oldLogLeft(rig.app)));
            try (Cursor c = rig.app.getContentResolver().query(notes, new String[]{"_id"}, null, null, null)) {
                step(() -> assertEquals("the app's other file stays", 1, c.getCount()));
            }
        } finally {
            rig.app.getContentResolver().delete(notes, null, null);
            StuckOldLog.free(rig.app);
        }
    }

    /** What the question on the screen says, or null. */
    private static String asked() {
        View v = HoverRig.byId(android.R.id.message);
        return v == null ? null : ((TextView) v).getText().toString();
    }

    /** The row of the page with this title. */
    private static View row(String title) {
        View v = saying(title).get(0);
        return main(() -> {
            View r = v;
            while (!r.isClickable() && !r.hasOnClickListeners()) r = (View) r.getParent();
            return r;
        });
    }

    /** The places of the words were counted in the bare text, but the row shows it with its spaces drawn together. */
    @Test public void z_lookingForWordsKeepsTheAppOpen() {
        room();
        on();
        Log.w("FragmentNav", LINE + "1                                        222");
        step(() -> until("the row is written", 8000, () -> Log.readLogAsHtml(rig.app).contains("222")));
        sheet();
        sleep(1500);
        step(() -> {
            EditText words = inSheet(EditText.class);
            main(() -> {
                words.setText("position 1 222");         // as the row shows it
                return null;
            });
        });
        sleep(2500);
        rig.shot("log_search");
        step(() -> assertTrue("the page is still there", shown(inSheet(EditText.class))));
        step(() -> assertTrue("the place is marked", rows().stream().anyMatch(r -> r instanceof Spanned
                && ((Spanned) r).getSpans(0, r.length(), BackgroundColorSpan.class).length > 0)));
    }

    /** The words under the buttons: scrolled all the way down, the last line is on the screen and none is cut off. */
    private void everyWordCanBeRead(String picture, int... sentences) {
        TextView words = main(() -> (TextView) inPage(R.id.picker_helper));
        for (int s : sentences) assertTrue("it says: " + rig.app.getString(s), words.getText().toString().contains(rig.app.getString(s)));
        scroll(View.FOCUS_DOWN);
        rig.shot(picture);
        int[] of = main(() -> {
            Rect seen = new Rect();
            Point at = new Point();
            boolean any = words.getGlobalVisibleRect(seen, at);
            int free = words.getRootView().getHeight() - words.getRootWindowInsets().getSystemWindowInsetBottom();        // above the phone's own buttons
            return new int[]{any ? Math.min(seen.bottom, free) - at.y : 0, words.getHeight(),
                    words.getCompoundPaddingTop() + words.getLayout().getHeight()};
        });
        scroll(View.FOCUS_UP);
        // Large letters can fill more than a screen: the rest is above, in the same scrolling part.
        assertTrue("LOST: the last line can be read: down to " + of[0] + " px, " + of[1] + " high, the words end at " + of[2],
                of[0] >= of[2] && of[1] >= of[2]);
    }

    /** The texts on the page that hold these words. */
    private static List<TextView> saying(String words) {
        return main(() -> {
            List<TextView> out = new ArrayList<>();
            gather(activity().getSupportFragmentManager().findFragmentByTag("log_test").requireView(), words, out);
            return out;
        });
    }

    private static void gather(View v, String words, List<TextView> out) {
        if (v instanceof TextView && v.isShown() && ((TextView) v).getText().toString().contains(words)) out.add((TextView) v);
        for (int i = 0; v instanceof ViewGroup && i < ((ViewGroup) v).getChildCount(); i++) gather(((ViewGroup) v).getChildAt(i), words, out);
    }

    /** Which of a text's lines are whole on the screen now, above the phone's own buttons: the first, one past the last, and all it has. */
    private static int[] lines(TextView t) {
        return main(() -> {
            Rect seen = new Rect();
            Point at = new Point();
            int n = t.getLayout().getLineCount(), from = n, to = 0;
            if (!t.getGlobalVisibleRect(seen, at)) return new int[]{from, to, n};
            int free = t.getRootView().getHeight() - t.getRootWindowInsets().getSystemWindowInsetBottom(), top = at.y + t.getCompoundPaddingTop();
            for (int i = 0; i < n; i++) {
                if (top + t.getLayout().getLineTop(i) < seen.top || top + t.getLayout().getLineBottom(i) > Math.min(seen.bottom, free)) continue;
                from = Math.min(from, i);
                to = i + 1;
            }
            return new int[]{from, to, n};
        });
    }

    private void scroll(int where) {
        main(() -> ((ScrollView) inPage(R.id.picker_scroll)).fullScroll(where));
        sleep(1200);
    }

    private static View inPage(int id) {
        return activity().getSupportFragmentManager().findFragmentByTag("log_test").requireView().findViewById(id);
    }

    private void on() {
        prefs.sharedPreferences.edit().putBoolean(Constants.PREF_DEBUG_DATA, true).commit();
        Log.setDebugEnabled(true);
    }

    private void sheet() {
        step(() -> {
            main(() -> {
                DebugLogBottomSheetFragment.newInstance().show(activity().getSupportFragmentManager(), "log_test");
                return null;
            });
            until("the log's page", 8000, () -> inSheet(JoybotSwitch.class) != null);
            main(() -> {        // pulled all the way up: on a wide tablet it opens as a strip at the bottom
                ((BottomSheetDialog) ((DebugLogBottomSheetFragment) activity().getSupportFragmentManager().findFragmentByTag("log_test")).getDialog())
                        .getBehavior().setState(BottomSheetBehavior.STATE_EXPANDED);
                return null;
            });
        });
        sleep(1200);
    }

    /** What the rows of the log say that are on the page now. */
    private List<CharSequence> rows() {
        return main(() -> {
            List<CharSequence> out = new ArrayList<>();
            RecyclerView r = inSheet(RecyclerView.class);
            for (int i = 0; r != null && i < r.getChildCount(); i++) out.add(((TextView) r.getChildAt(i)).getText());
            return out;
        });
    }

    /** On the log's own page, and to be seen: the room under it has switches too, and the page's layout has a hidden one. */
    private <T extends View> T inSheet(Class<T> kind) {
        return main(() -> {
            Fragment f = activity().getSupportFragmentManager().findFragmentByTag("log_test");
            View top = f == null || f.getView() == null ? null : f.getView().getRootView();
            return top == null ? null : first(top, kind);
        });
    }

    private static <T extends View> T first(View v, Class<T> kind) {
        if (kind.isInstance(v) && shown(v)) return kind.cast(v);
        for (int i = 0; v instanceof ViewGroup && i < ((ViewGroup) v).getChildCount(); i++) {
            T t = first(((ViewGroup) v).getChildAt(i), kind);
            if (t != null) return t;
        }
        return null;
    }

    private void close() {
        main(() -> {
            ((DebugLogBottomSheetFragment) activity().getSupportFragmentManager().findFragmentByTag("log_test")).dismissNow();
            return null;
        });
        sleep(800);
    }

    private int files() {
        try (Cursor c = rig.app.getContentResolver().query(MediaStore.Downloads.EXTERNAL_CONTENT_URI, new String[]{"_id"},
                "_display_name LIKE 'JoyCreator_debug%'", null, null)) {
            return c == null ? 0 : c.getCount();
        }
    }
}
