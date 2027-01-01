package com.fadcam.ui.faditor.motion.emu;

import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.activity;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.field;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.invoke;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.onMain;

import static org.junit.Assert.assertEquals;

import android.app.UiAutomation;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.os.ParcelFileDescriptor;
import android.text.Layout;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.TextView;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry;
import androidx.test.runner.lifecycle.Stage;

import com.fadcam.R;
import com.fadcam.ui.faditor.FaditorEditorActivity;
import com.fadcam.ui.faditor.ai.AIChatState;
import com.fadcam.ui.faditor.ai.ChatAssistantActivity;
import com.fadcam.ui.faditor.ai.joybot.DirectRunner;
import com.fadcam.ui.faditor.ai.joybot.Idea;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.project.ProjectStorage;
import com.fadcam.ui.faditor.undo.EditAction;
import com.fadcam.ui.faditor.undo.UndoManager;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileInputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Joybot's Undo says what it takes back, his own history lists only his changes, the Studio's history marks them, and he
 * links things by name (the owner, 12-23). Every named button is read whole at the phone's own width and on a narrow screen
 * with big text. Real taps on real cards; no AI is asked.
 */
@RunWith(AndroidJUnit4.class)
public final class JoybotUndoNamesTest {
    private static final String LONG = "Undo Joybot's 2 cuts, the title “One good day” and the captions";

    private final Context app = MotionEmu.ins().getTargetContext();
    private final ProjectStorage storage = new ProjectStorage(app);
    private final List<String> made = new ArrayList<>();
    private final StringBuilder wrong = new StringBuilder();
    private int n;

    /** A person's phone has their own AI: these talks must not reach it. */
    @Before public void noAi() { com.fadcam.ui.faditor.ai.AiService.standIn(""); }

    @After public void tidy() {
        com.fadcam.ui.faditor.ai.AiService.standIn(null);
        AIChatState.clearModified();
        for (String id : made) {
            AIChatState.drainSteps(id);
            storage.delete(id);
        }
    }

    // ── What he works on ─────────────────────────────────────────────────────────────────────

    /** Two clips with words in them, a title called Hat and one called Bob. */
    private String project() throws Exception {
        FaditorProject p = new FaditorProject("TEST his undo");
        p.getTimeline().addTextOverlay(mine("Hat", 0.3f));
        p.getTimeline().addTextOverlay(mine("Bob", 0.7f));
        JSONObject j = new JSONObject(storage.toJson(p));
        JSONArray clips = new JSONArray();
        for (String c : new String[]{"Beach", "Harbour"}) {
            JSONArray words = new JSONArray();
            for (int i = 0; i < 20; i++) {
                words.put(new JSONObject().put("t", c.equals("Beach") && (i == 4 || i == 9) ? "um" : "word" + i).put("s", 200 + i * 450).put("e", 550 + i * 450));
            }
            clips.put(new JSONObject().put("id", c).put("sourceUri", "file:///none/" + c + ".mp4").put("inPointMs", 0).put("outPointMs", 10000)
                    .put("sourceDurationMs", 10000).put("speedMultiplier", 1.0).put("volumeLevel", 1.0).put("cropPreset", "none")
                    .put("cropRight", 1.0).put("cropBottom", 1.0).put("displayName", c).put("captionsEnabled", false).put("captionStyleId", "pop")
                    .put("activeTranscript", 0).put("transcripts", new JSONArray().put(new JSONObject().put("id", c + "-t").put("label", "First")
                            .put("engine", "vosk").put("words", words))));
        }
        j.getJSONObject("timeline").put("clips", clips);
        p = storage.fromJson(j.toString());
        check("the project is kept", storage.save(p), "");
        made.add(p.getId());
        return p.getId();
    }

    private static TextOverlayItem mine(String words, float y) {
        TextOverlayItem t = new TextOverlayItem(words, -1, 0.5f, y, 0.1f, 0f);
        t.setTimeRange(0, 8000);
        return t;
    }

    /** One request of his, with his real tools: name, then arguments; a null between tools. */
    private String he(String pid, Object... all) {
        String id = "undo-names-" + (++n);
        List<Idea.Step> steps = new ArrayList<>();
        int at = 0;
        for (int i = 0; i <= all.length; i++) {
            if (i < all.length && all[i] != null) continue;
            Object[] kv = java.util.Arrays.copyOfRange(all, at + 1, i);
            steps.add(Idea.Step.of((String) all[at], kv));
            at = i + 1;
        }
        AIChatState.liveWriteRequest = id;
        AIChatState.liveWriteLabel = "Joybot: “make it nice”";
        for (Idea.Step s : steps) {
            DirectRunner.Result r = DirectRunner.run(app, pid, Collections.singletonList(s), "Joybot: “make it nice”", null, null);
            check("he could " + s.tool, r.error == null && r.changed, r.error + " / " + r.details);
        }
        AIChatState.liveWriteRequest = "";
        return id;
    }

    private String text(String pid, int i) { return storage.load(pid).getTimeline().getTextOverlays().get(i).getText(); }

    private TextOverlayItem title(String pid, String words) {
        for (TextOverlayItem t : storage.load(pid).getTimeline().getTextOverlays()) if (t.getText().equals(words)) return t;
        return null;
    }

    // ── The cards ────────────────────────────────────────────────────────────────────────────

    @Test public void theChatSaysWhatItTakesBack() throws Exception {
        String pid = project();
        String all = he(pid, "cut_all_fillers", "clipId", "Beach", null, "add_text_overlay", "text", "One good day", "startMs", 1000, "endMs", 4000, null,
                "toggle_captions", "clipId", "Harbour", "enabled", true);
        try (Chat s = open(pid)) {
            String said = type(s, "make the hat follow Bob");
            check("he linked them by name", title(pid, "Hat").getSpaceLink() != null, said);
            check("his Undo is that link", button(s, "Undo Joybot's link “Hat follows Bob”") != null, said);
            shot("cards");
            whole(s, "cards");

            type(s, "what did you change?");
            Thread.sleep(1200);
            check("his history has both", count(s, LONG) >= 1 && count(s, "Undo Joybot's link “Hat follows Bob”") == 2, all(s));
            shot("history");
            whole(s, "history");

            // The person works on: his older change goes from under it.
            FaditorProject p = storage.load(pid);
            p.getTimeline().getTextOverlays().get(1).setText("Bobby");
            storage.save(p);
            press(s, LONG, true);
            Thread.sleep(2500);
            said = all(s);
            if (said.contains("Before I take that back")) {
                shot("asks-first");
                whole(s, "asks-first");
                press(s, LONG, true);
                Thread.sleep(2500);
                said = all(s);
            }
            check("he says what went and what stayed", said.contains("are gone. Your edits are still here."), said);
            check("his title and cuts are gone", title(pid, "One good day") == null, "");
            check("the person's words and his newer link stay", "Bobby".equals(text(pid, 1)) && title(pid, "Hat").getSpaceLink() != null, text(pid, 1));
            shot("taken-back");
        }
    }

    @Test public void aNarrowPhoneWithBigTextReadsThemWhole() throws Exception {
        String pid = project();
        // The emulator runs with its animations off; a press must spring back here as on a phone. A phone keeps its own.
        boolean still = android.os.Build.HARDWARE.contains("ranchu") && sh("settings get global animator_duration_scale").trim().startsWith("0");
        if (still) sh("settings put global animator_duration_scale 1");
        String was = sh("settings get system font_scale").trim();
        com.fadcam.SharedPreferencesManager prefs = com.fadcam.SharedPreferencesManager.getInstance(app);
        boolean zone = prefs.isFaditorSafeZoneOverlayEnabled();
        prefs.setFaditorSafeZoneOverlayEnabled(false);
        he(pid, "cut_all_fillers", "clipId", "Beach", null, "add_text_overlay", "text", "One good day", "startMs", 1000, "endMs", 4000, null,
                "toggle_captions", "clipId", "Harbour", "enabled", true);
        sh("settings put system font_scale 1.3");
        try (Chat s = open(pid)) {
            s.onActivity(a -> {
                View v = a.findViewById(R.id.chat_messages);
                v.getLayoutParams().width = Math.round(300 * a.getResources().getDisplayMetrics().density);
                v.requestLayout();
            });
            type(s, "turn the safe zone on");
            type(s, "what did you change?");
            Thread.sleep(1500);
            shot("narrow-big");
            whole(s, "narrow, big text");
            check("the long one is there", count(s, LONG) >= 1, all(s));
            fingerOn(s, "Undo Joybot's safe zone change");
            shot("used");
        } finally {
            if (still) sh("settings put global animator_duration_scale 0");
            prefs.setFaditorSafeZoneOverlayEnabled(zone);
            if (was.isEmpty() || was.equals("null")) sh("settings delete system font_scale");
            else sh("settings put system font_scale " + was);
            Thread.sleep(1500);
        }
    }

    @Test public void changedSinceItSaysWhyAndTheButtonGoes() throws Exception {
        String pid = project();
        he(pid, "add_text_overlay", "text", "One good day", "startMs", 1000, "endMs", 4000);
        try (Chat s = open(pid)) {
            check("his Undo is offered", count(s, "Undo Joybot's title “One good day”") == 1, all(s));
            FaditorProject p = storage.load(pid);
            p.getTimeline().getTextOverlays().get(2).setText("A better day");
            storage.save(p);
            press(s, "Undo Joybot's title “One good day”", false);
            Thread.sleep(2500);
            check("the button went", count(s, "Undo Joybot's title “One good day”") == 0, all(s));
            String why = "“A better day” has been changed since, so this stays.";
            check("and he says why, once", all(s).indexOf(why) >= 0 && all(s).indexOf(why) == all(s).lastIndexOf(why), all(s));
            check("the person's words are there", title(pid, "A better day") != null, "");
            shot("changed-since");
        }
    }

    @Test public void theStudiosHistoryMarksHisSteps() throws Exception {
        String pid = project();
        try (ActivityScenario<FaditorEditorActivity> sc = ActivityScenario.launch(new Intent(app, FaditorEditorActivity.class)
                .putExtra(FaditorEditorActivity.EXTRA_PROJECT_ID, pid))) {
            Thread.sleep(6000);
            FaditorEditorActivity a = activity(sc);
            UndoManager undo = (UndoManager) field(a, "undoManager");
            he(pid, "add_text_overlay", "text", "One good day", "startMs", 1000, "endMs", 4000);
            Thread.sleep(2500);
            onMain(() -> undo.recordAction(new EditAction() {
                @Override public void execute() { }
                @Override public void undo() { }
                @Override public String getDescription() { return "Move title"; }
            }));
            he(pid, "cut_all_fillers", "clipId", "Beach");
            Thread.sleep(2500);
            List<UndoManager.HistoryEntry> h = undo.getUndoHistory();
            check("his steps are named, mine is not his", h.size() == 3 && h.get(0).getDescription().equals("Joybot's title “One good day”") && h.get(0).isAiOrigin()
                    && !h.get(1).isAiOrigin() && h.get(2).getDescription().equals("Joybot's 2 cuts"), describe(h));
            if (!a.hasWindowFocus()) {   // the list of missing films (these have none) lies over it
                sh("input keyevent 4");
                Thread.sleep(1500);
            }
            onMain(() -> invoke(a, "showUndoRedoHistoryPopup", new Class<?>[]{View.class}, a.findViewById(R.id.btn_undo)));
            Thread.sleep(1500);
            shot("studio-history");
        }
        done();
    }

    /** A setting and a job in one sentence: both are done, each with its own Undo. */
    @Test public void twoOrdersInOneBreath() throws Exception {
        String pid = project();
        com.fadcam.SharedPreferencesManager prefs = com.fadcam.SharedPreferencesManager.getInstance(app);
        boolean zone = prefs.isFaditorSafeZoneOverlayEnabled();
        prefs.setFaditorSafeZoneOverlayEnabled(true);
        try (Chat s = open(pid)) {
            String said = type(s, "turn the safe zone off and make the hat follow Bob");
            Thread.sleep(2500);
            check("the setting is done", !prefs.isFaditorSafeZoneOverlayEnabled(), said);
            check("and the other half too", title(pid, "Hat").getSpaceLink() != null, all(s));
            check("each has its Undo", count(s, "Undo Joybot's link “Hat follows Bob”") == 1 && count(s, "Undo Joybot's safe zone change") == 1, all(s));
            shot("two-orders");
        } finally {
            prefs.setFaditorSafeZoneOverlayEnabled(zone);
        }
    }

    /** The person works in the open Studio between two steps of one request: his Undo takes both, never half, and not theirs. */
    @Test public void workedBetweenHisStepsInTheStudio() throws Exception {
        String pid = project();
        try (ActivityScenario<FaditorEditorActivity> sc = ActivityScenario.launch(new Intent(app, FaditorEditorActivity.class)
                .putExtra(FaditorEditorActivity.EXTRA_PROJECT_ID, pid))) {
            Thread.sleep(6000);
            FaditorEditorActivity a = activity(sc);
            UndoManager undo = (UndoManager) field(a, "undoManager");
            String his = he(pid, "add_text_overlay", "text", "One good day", "startMs", 1000, "endMs", 4000);
            Thread.sleep(2000);
            onMain(() -> {
                TextOverlayItem bob = ((FaditorProject) field(a, "project")).getTimeline().getTextOverlays().get(1);
                bob.setText("Bobby");
                undo.recordAction(new EditAction() {
                    @Override public void execute() { bob.setText("Bobby"); }
                    @Override public void undo() { bob.setText("Bob"); }
                    @Override public String getDescription() { return "Words"; }
                });
            });
            n--;   // the same request goes on
            check("it is one request", his.equals(he(pid, "add_text_overlay", "text", "The end", "startMs", 5000, "endMs", 8000)), "");
            Thread.sleep(2000);
            boolean[] top = {false};
            AIChatState.LiveEditor live = AIChatState.liveEditorFor(pid);
            onMain(() -> top[0] = live != null && live.takeBack(his));
            if (!top[0]) check("he can take it back", com.fadcam.ui.faditor.ai.joybot.his.HisBack.takeBack(app, pid, his), "");
            Thread.sleep(2500);
            StringBuilder left = new StringBuilder();
            onMain(() -> { for (TextOverlayItem t : ((FaditorProject) field(a, "project")).getTimeline().getTextOverlays()) left.append(t.getText()).append(", "); });
            check("both of his titles are gone and the person's words stay", left.toString().equals("Hat, Bobby, "), left.toString());
        }
    }

    private static String describe(List<UndoManager.HistoryEntry> h) {
        StringBuilder b = new StringBuilder();
        for (UndoManager.HistoryEntry e : h) b.append(e.getDescription()).append(e.isAiOrigin() ? " (his); " : "; ");
        return b.toString();
    }

    // ── Reading and pressing ─────────────────────────────────────────────────────────────────

    private Chat open(String pid) throws Exception {
        app.startActivity(new Intent(app, ChatAssistantActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                .putExtra(ChatAssistantActivity.EXTRA_ROOM, "STUDIO").putExtra(ChatAssistantActivity.EXTRA_PROJECT_ID, pid));
        for (int i = 0; i < 120 && !Chat.inFront(); i++) Thread.sleep(500);
        Thread.sleep(3500);
        return new Chat();
    }

    /**
     * The open chat. ActivityScenario waits for a screen that stands still, when it opens one and each time it is asked for it, and Joybot
     * goes on moving in the chat, so on a slow machine that never comes: here the chat is opened as the app opens it and read between two
     * pictures, and the tests wait for its words.
     */
    private static final class Chat implements AutoCloseable {
        static boolean inFront() {
            boolean[] is = {false};
            onMain(() -> {
                for (android.app.Activity a : ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)) is[0] |= a instanceof ChatAssistantActivity;
            });
            return is[0];
        }

        void onActivity(ActivityScenario.ActivityAction<ChatAssistantActivity> does) {
            onMain(() -> {
                ChatAssistantActivity open = null;
                for (android.app.Activity a : ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED))
                    if (a instanceof ChatAssistantActivity) open = (ChatAssistantActivity) a;
                if (open == null) throw new AssertionError("the chat is not in front");
                does.perform(open);
            });
        }

        @Override public void close() throws Exception {
            onMain(() -> {
                for (Stage g : new Stage[]{Stage.RESUMED, Stage.PAUSED, Stage.STOPPED})
                    for (android.app.Activity a : new ArrayList<>(ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(g)))
                        if (a instanceof ChatAssistantActivity) a.finish();
            });
            Thread.sleep(1500);
        }
    }

    private String type(Chat s, String say) throws Exception {
        s.onActivity(a -> {
            ((EditText) a.findViewById(R.id.chat_input)).setText(say);
            a.findViewById(R.id.chat_send).performClick();
        });
        for (int i = 0; i < 40; i++) {
            Thread.sleep(500);
            boolean[] free = {false};
            s.onActivity(a -> free[0] = a.findViewById(R.id.chat_send).getVisibility() == View.VISIBLE);
            String all = all(s);
            int at = all.lastIndexOf(say + "\n");
            if (free[0] && at >= 0 && !all.substring(at + say.length()).trim().isEmpty()) break;
        }
        return all(s);
    }

    private static List<TextView> texts(View v, List<TextView> to) {
        if (v.getVisibility() != View.VISIBLE) return to;
        if (v instanceof TextView) to.add((TextView) v);
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) texts(((ViewGroup) v).getChildAt(i), to);
        return to;
    }

    private static List<TextView> chat(ChatAssistantActivity a) { return texts(a.findViewById(R.id.chat_messages), new ArrayList<>()); }

    private static String all(Chat s) {
        StringBuilder b = new StringBuilder();
        s.onActivity(a -> { for (TextView t : chat(a)) b.append(t.getText()).append('\n'); });
        return b.toString();
    }

    private static int count(Chat s, String words) {
        int[] n = {0};
        s.onActivity(a -> { for (TextView t : chat(a)) if (t.isClickable() && t.getText().toString().equals(words)) n[0]++; });
        return n[0];
    }

    private static TextView button(Chat s, String words) {
        TextView[] f = {null};
        s.onActivity(a -> { for (TextView t : chat(a)) if (t.isClickable() && t.isEnabled() && t.getText().toString().equals(words)) f[0] = t; });
        return f[0];
    }

    /** Presses the newest button with these words ({@code list}: the one in his history or question, also the newest). */
    private void press(Chat s, String words, boolean list) {
        TextView b = button(s, words);
        check("a button “" + words + "”" + (list ? " in the list" : ""), b != null, all(s));
        if (b != null) s.onActivity(a -> b.performClick());
    }

    /** A real finger on it: it does its work, and stays greyed out once the press has sprung back. */
    private void fingerOn(Chat s, String words) throws Exception {
        TextView b = button(s, words);
        check("a button \u201c" + words + "\u201d for a finger", b != null, all(s));
        if (b == null) return;
        int[] at = new int[2];
        s.onActivity(a -> b.requestRectangleOnScreen(new android.graphics.Rect(0, 0, b.getWidth(), b.getHeight()), true));
        Thread.sleep(800);
        s.onActivity(a -> b.getLocationOnScreen(at));
        long t = android.os.SystemClock.uptimeMillis();
        for (int i = 0; i < 2; i++) {
            android.view.MotionEvent e = android.view.MotionEvent.obtain(t, android.os.SystemClock.uptimeMillis(), i, at[0] + b.getWidth() / 2f, at[1] + b.getHeight() / 2f, 0);
            e.setSource(android.view.InputDevice.SOURCE_TOUCHSCREEN);
            MotionEmu.ins().getUiAutomation().injectInputEvent(e, true);
            e.recycle();
            Thread.sleep(60);
        }
        Thread.sleep(1500);
        s.onActivity(a -> {
            check("the finger pressed it", !b.isEnabled(), all(a));
            check("used, it stays greyed out", b.getAlpha() < 0.5f, "alpha " + b.getAlpha());
            check("and full size", b.getScaleX() == 1f && b.getScaleY() == 1f, "scale " + b.getScaleX());
        });
    }

    private static String all(ChatAssistantActivity a) {
        StringBuilder b = new StringBuilder();
        for (TextView t : chat(a)) b.append(t.getText()).append('\n');
        return b.toString();
    }

    /** Every Undo of his is read whole: no letter cut, inside the chat, the hover label the same. */
    private void whole(Chat s, String where) {
        s.onActivity(a -> {
            int[] box = new int[2], at = new int[2];
            View chat = a.findViewById(R.id.chat_messages);
            chat.getLocationOnScreen(box);
            int seen = 0;
            for (TextView t : chat(a)) {
                String w = t.getText().toString();
                if (!w.startsWith("Undo Joybot")) continue;
                seen++;
                t.getLocationOnScreen(at);
                Layout l = t.getLayout();
                boolean cut = l == null || l.getLineEnd(l.getLineCount() - 1) < w.length()
                        || l.getHeight() > t.getHeight() - t.getPaddingTop() - t.getPaddingBottom() + 1;
                for (int i = 0; l != null && i < l.getLineCount(); i++) {
                    cut |= l.getEllipsisCount(i) > 0 || l.getLineWidth(i) > t.getWidth() - t.getPaddingLeft() - t.getPaddingRight() + 1;
                    int end = l.getLineEnd(i);
                    cut |= end < w.length() && Character.isLetter(w.charAt(end - 1)) && Character.isLetter(w.charAt(end));   // broken in a word
                }
                check(where + ": “" + w + "” is whole", !cut, l == null ? "not laid out" : l.getLineCount() + " lines, " + t.getWidth() + "x" + t.getHeight());
                check(where + ": “" + w + "” is inside", at[0] >= box[0] && at[0] + t.getWidth() <= box[0] + chat.getWidth(), at[0] + "+" + t.getWidth() + " in " + chat.getWidth());
                check(where + ": hover says the same", w.contentEquals(String.valueOf(t.getContentDescription())), "" + t.getContentDescription());
            }
            check(where + ": there is one", seen > 0, "");
        });
    }

    private void check(String what, boolean ok, String detail) {
        MotionEmu.log((ok ? "PASS  " : "FAIL  ") + what + (ok ? "" : "   [" + detail.replace('\n', '|') + "]"));
        if (!ok) wrong.append(what).append("; ");
    }

    @After public void done() { assertEquals("", wrong.toString()); }

    private static void shot(String name) {
        try {
            Thread.sleep(500);
            Bitmap b = MotionEmu.ins().getUiAutomation().takeScreenshot();
            if (b != null) MotionEmu.save(b, new File(MotionEmu.dir("joybot-undo"), name + ".png"));
        } catch (Exception e) {
            MotionEmu.log("INFO  no picture: " + e);
        }
    }

    private static String sh(String command) throws Exception {
        UiAutomation u = MotionEmu.ins().getUiAutomation();
        StringBuilder b = new StringBuilder();
        try (ParcelFileDescriptor f = u.executeShellCommand(command); FileInputStream in = new FileInputStream(f.getFileDescriptor())) {
            for (int c; (c = in.read()) >= 0; ) b.append((char) c);
        }
        return b.toString();
    }
}
