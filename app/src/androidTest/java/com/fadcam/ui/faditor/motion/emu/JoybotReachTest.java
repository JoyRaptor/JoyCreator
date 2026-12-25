package com.fadcam.ui.faditor.motion.emu;

import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.activity;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.field;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.onMain;

import static org.junit.Assert.assertEquals;

import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Rect;
import android.os.SystemClock;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.ui.faditor.FaditorEditorActivity;
import com.fadcam.ui.faditor.ai.AIChatState;
import com.fadcam.ui.faditor.ai.AiService;
import com.fadcam.ui.faditor.ai.ChatAssistantActivity;
import com.fadcam.ui.faditor.ai.joybot.DirectRunner;
import com.fadcam.ui.faditor.ai.joybot.Idea;
import com.fadcam.ui.faditor.ai.joybot.MarkBook;
import com.fadcam.ui.faditor.markers.MarkerWorkspace;
import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.model.Timeline;
import com.fadcam.ui.faditor.project.ProjectStorage;
import com.fadcam.ui.faditor.sound.StretchCards;
import com.fadcam.ui.faditor.sound.StretchEdit;
import com.fadcam.ui.faditor.undo.UndoManager;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * What Joybot learned to do in the Studio (R-ST3 to R-ST10): each with his real tool on a real project, then a finger on the
 * button that names it. The project must be, to the letter, what it was. Once in the chat, and once with the Studio open,
 * where the Studio's own Undo takes it back. No AI is asked.
 */
@RunWith(AndroidJUnit4.class)
public final class JoybotReachTest {
    private interface Look { boolean at(Timeline tl); }

    /** One thing he can do: what his Undo says, how the project looks after it, his tool and what it is told. */
    private static final class Can {
        final String undo, tool;
        final Look look;
        final Object[] args;

        Can(String undo, Look look, String tool, Object... args) { this.undo = undo; this.look = look; this.tool = tool; this.args = args; }
    }

    private final Context app = MotionEmu.ins().getTargetContext();
    private final ProjectStorage storage = new ProjectStorage(app);
    private final List<String> made = new ArrayList<>();
    private final StringBuilder wrong = new StringBuilder();
    private int n;

    /** A person's phone has their own AI: these talks must not reach it. */
    @Before public void noAi() { AiService.standIn(""); }

    @After public void tidy() {
        AiService.standIn(null);
        AIChatState.clearModified();
        for (String id : made) {
            AIChatState.drainSteps(id);
            storage.delete(id);
        }
        assertEquals("", wrong.toString());
    }

    private static JSONArray words() throws Exception {
        JSONArray words = new JSONArray();
        String[] say = {"well", "the", "old", "house", "um", "the", "damn", "dog"};
        for (int i = 0; i < 20; i++) words.put(new JSONObject().put("t", i < say.length ? say[i] : "word" + i).put("s", 200 + i * 450).put("e", 550 + i * 450));
        return words;
    }

    /** Two clips with words in them, one with captions; a title "Hat"; a sound "voice" from 2 s, with the same words. */
    private String project() throws Exception {
        FaditorProject p = new FaditorProject("TEST his reach");
        TextOverlayItem t = new TextOverlayItem("Hat", -1, 0.5f, 0.3f, 0.1f, 0f);
        t.setTimeRange(0, 8000);
        p.getTimeline().addTextOverlay(t);
        AudioClip a = new AudioClip("voice", android.net.Uri.parse("file:///none/voice.wav"), 10000);
        a.setLabel("voice");
        a.setOffsetMs(2000);
        p.getTimeline().addAudioClip(a, false);
        JSONObject j = new JSONObject(storage.toJson(p));
        JSONArray clips = new JSONArray();
        for (String c : new String[]{"Beach", "Harbour"}) {
            clips.put(new JSONObject().put("id", c).put("sourceUri", "file:///none/" + c + ".mp4").put("inPointMs", 0).put("outPointMs", 10000)
                    .put("sourceDurationMs", 10000).put("speedMultiplier", 1.0).put("volumeLevel", 1.0).put("cropPreset", "none")
                    .put("cropRight", 1.0).put("cropBottom", 1.0).put("displayName", c).put("captionsEnabled", false).put("captionStyleId", "pop")
                    .put("activeTranscript", 0).put("transcripts", new JSONArray().put(new JSONObject().put("id", c + "-t").put("label", "First")
                            .put("engine", "vosk").put("words", words()))));
        }
        j.getJSONObject("timeline").put("clips", clips);
        p = storage.fromJson(j.toString());
        Clip beach = p.getTimeline().getClip(0);
        beach.setCaptionBindings(Collections.singletonList(new Clip.CaptionBinding("Beach-t", "pop", true, 0.5f, 0.82f, 0.06f, "Track 1")));
        check("the project is kept", storage.save(p), "");
        made.add(p.getId());
        return p.getId();
    }

    private static Clip clip(Timeline tl, int i) { return tl.getClip(i); }

    private static AudioClip voice(Timeline tl) { return tl.getAudioClips().get(0); }

    private static List<Can> all() {
        List<Can> l = new ArrayList<>();
        // words and the sound close-up
        l.add(new Can("Undo Joybot's transcript change on “Beach”", tl -> clip(tl, 0).getTranscript().words.get(3).struck, "strike_words", "on", "Beach", "words", "old house"));
        l.add(new Can("Undo Joybot's transcript change on “Beach”", tl -> clip(tl, 0).getTranscript().words.get(2).bold, "style_words", "on", "Beach", "words", "old", "bold", true));
        l.add(new Can("Undo Joybot's speaker change on “Harbour”", tl -> "Ann".equals(clip(tl, 1).getTranscript().getParagraphSpeaker(0)), "set_speaker", "on", "Harbour", "words", "well the", "name", "Ann"));
        l.add(new Can("Undo Joybot's transcript “From paper”", tl -> clip(tl, 1).getTranscripts().size() == 2, "add_transcript", "on", "Harbour", "name", "From paper", "text", "[00:01] The very old house\n[00:04] The end"));
        l.add(new Can("Undo Joybot's new name for “First”", tl -> clip(tl, 1).getTranscripts().get(0).label.equals("Rough"), "transcript_version", "on", "Harbour", "version", "First", "name", "Rough"));
        l.add(new Can("Undo Joybot's bleep on “Beach”", tl -> com.fadcam.ui.faditor.audio.fx.Bleep.at(clip(tl, 0).getAudioFx(), 3050), "treat_stretch", "on", "Beach", "words", "damn", "what", "BLEEP"));
        l.add(new Can("Undo Joybot's quiet stretch on “voice”", tl -> StretchEdit.on(voice(tl).getAudioFx(), StretchCards.QUIET, 1000, 2000), "treat_stretch", "on", "voice", "from", 3000, "to", 4000, "what", "QUIET"));
        // captions
        l.add(new Can("Undo Joybot's caption track “English”", tl -> clip(tl, 1).getEnabledCaptionBindings().size() == 1, "set_caption_track", "on", "Harbour", "name", "English"));
        l.add(new Can("Undo Joybot's caption change on “Beach”", tl -> !clip(tl, 0).getCaptionBindings().get(0).enabled, "set_caption_track", "on", "Beach", "track", "1", "visible", false));
        l.add(new Can("Undo Joybot's caption track delete of “Track 1”", tl -> clip(tl, 0).getEnabledCaptionBindings().isEmpty(), "delete_caption_track", "on", "Beach", "track", "1"));
        l.add(new Can("Undo Joybot's caption change on “Beach”", tl -> !clip(tl, 0).getCaptionBindings().get(0).styleId.equals("pop"), "set_caption_look", "clip", "Beach", "color", "#FF0000"));
        // looks
        l.add(new Can("Undo Joybot's filter on “Beach”", tl -> "warm".equals(clip(tl, 0).getEffectStack().getLutId()), "set_filter", "clip", "Beach", "name", "warm"));
        l.add(new Can("Undo Joybot's opacity change on “Beach”", tl -> clip(tl, 0).opacityAtClipMs(500) == 0.5f, "set_clip_opacity", "clip", "Beach", "opacity", 50));
        // rows, marks and the small ones
        l.add(new Can("Undo Joybot's new row", tl -> tl.getExtraLayerTracks().size() == 1, "add_row", "kind", "AUDIO"));
        l.add(new Can("Undo Joybot's solo row", tl -> clip(tl, 0).isAudioMuted(), "hear_rows", "row", "voice"));
        l.add(new Can("Undo Joybot's line change on “Hat”", tl -> tl.getTextOverlays().get(0).getWrapEm() == 8f, "set_text_wrap", "text", "Hat", "width", 8));
        l.add(new Can("Undo Joybot's timer change on “Hat”", tl -> tl.getTextOverlays().get(0).getTimerSpec() != null, "set_timer", "text", "Hat", "count", "UP"));
        l.add(new Can("Undo Joybot's project name", tl -> true, "set_project_options", "name", "TEST Beach day"));
        l.add(new Can("Undo Joybot's region “Best bit”", tl -> true, "set_region", "from", 1000, "to", 3000, "name", "Best bit"));
        l.add(new Can("Undo Joybot's marker", tl -> true, "add_marker", "at", 2000));
        l.add(new Can("Undo Joybot's clip", tl -> tl.getClipCount() == 3, "add_colour_clip", "colour", "#204060", "length", 2000));
        return l;
    }

    // ── in the chat ──

    @Test public void inTheChat() throws Exception {
        for (Can c : all()) {
            String pid = project(), was = json(pid);
            if (!he(pid, c)) continue;
            check(c.tool + ": it is done", c.look.at(storage.load(pid).getTimeline()) && !json(pid).equals(was), "");
            try (ActivityScenario<ChatAssistantActivity> s = ActivityScenario.launch(new Intent(app, ChatAssistantActivity.class)
                    .putExtra(ChatAssistantActivity.EXTRA_ROOM, "STUDIO").putExtra(ChatAssistantActivity.EXTRA_PROJECT_ID, pid))) {
                TextView[] b = {null};
                StringBuilder there = new StringBuilder();
                for (int i = 0; i < 16 && b[0] == null; i++) {
                    Thread.sleep(500);
                    there.setLength(0);
                    s.onActivity(a -> {
                        for (TextView t : texts(a.findViewById(R.id.chat_messages), new ArrayList<>())) {
                            there.append(t.getText()).append('|');
                            if (t.isClickable() && t.isEnabled() && t.getText().toString().equals(c.undo)) b[0] = t;
                        }
                    });
                }
                check(c.tool + ": a button “" + c.undo + "”", b[0] != null, there.toString());
                if (b[0] == null) { shot("no-" + c.tool); continue; }
                Thread.sleep(700);
                s.onActivity(a -> b[0].requestRectangleOnScreen(new Rect(0, 0, b[0].getWidth(), b[0].getHeight()), true));
                Thread.sleep(500);
                finger(b[0], s);
                for (int i = 0; i < 12 && !json(pid).equals(was); i++) Thread.sleep(500);
                check(c.tool + ": a finger on it puts everything back", json(pid).equals(was), apart(was, json(pid)));
                if (c.tool.equals("strike_words")) shot("undone");
            }
        }
    }

    // ── with the Studio open ──

    @Test public void withTheStudioOpen() throws Exception {
        String pid = project();
        try (ActivityScenario<FaditorEditorActivity> sc = ActivityScenario.launch(new Intent(app, FaditorEditorActivity.class)
                .putExtra(FaditorEditorActivity.EXTRA_PROJECT_ID, pid))) {
            Thread.sleep(6000);
            FaditorEditorActivity a = activity(sc);
            for (int i = 0; i < 3 && !a.hasWindowFocus(); i++) {   // the list of missing films (these have none) lies over it
                MotionEmu.ins().getUiAutomation().performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK);
                Thread.sleep(1500);
            }
            UndoManager undo = (UndoManager) field(a, "undoManager");
            for (Can c : all()) {
                String was = live(a);
                if (!he(pid, c)) continue;
                Thread.sleep(1500);
                boolean[] ok = {false};
                onMain(() -> ok[0] = c.look.at(((FaditorProject) field(a, "project")).getTimeline()));
                check(c.tool + ", Studio open: it is done", ok[0] && !live(a).equals(was), "");
                List<UndoManager.HistoryEntry> h = undo.getUndoHistory();
                String step = h.isEmpty() ? "" : h.get(0).getDescription();
                check(c.tool + ", Studio open: the step has its name", ("Undo " + step).equals(c.undo), step);
                View b = a.findViewById(R.id.btn_undo);
                if (!b.isShown()) { check("the Studio's Undo is on screen", false, ""); return; }
                finger(b, null);
                for (int i = 0; i < 8 && !live(a).equals(was); i++) Thread.sleep(500);
                check(c.tool + ", Studio open: the Studio's Undo puts everything back", live(a).equals(was), apart(was, live(a)));
            }
            shot("studio");
        }
    }

    /** The open Studio's own copy, with its marks. */
    private String live(FaditorEditorActivity a) {
        String[] s = {""};
        onMain(() -> s[0] = plain(storage.toJson((FaditorProject) field(a, "project"))));
        return s[0] + marks(((FaditorProject) field(a, "project")).getId());
    }

    // ── small ones ──

    private boolean he(String pid, Can c) {
        AIChatState.liveWriteRequest = "reach-" + (++n) + "-" + c.tool;
        AIChatState.liveWriteLabel = "Joybot: “make it nice”";
        DirectRunner.Result r = DirectRunner.run(app, pid, Collections.singletonList(Idea.Step.of(c.tool, c.args)), "Joybot: “make it nice”", null, null);
        AIChatState.liveWriteRequest = "";
        check("he could " + c.tool, r.error == null && r.changed, r.error + " / " + r.details);
        return r.error == null && r.changed;
    }

    private String json(String pid) { return plain(storage.toJson(storage.load(pid))) + marks(pid); }

    private static String plain(String json) { return json.replaceAll("\"lastModified\":\\s*\\d+", "").replaceAll("\"thumbnail[A-Za-z]*\":\\s*\"[^\"]*\",?", ""); }

    private String marks(String pid) {
        StringBuilder b = new StringBuilder("\nmarks ");
        MarkerWorkspace.State s = MarkBook.load(storage.projectDir(pid));
        for (MarkerWorkspace.Point p : s.sortedPoints()) b.append(p.name).append('@').append(p.timeMs).append(' ');
        for (MarkerWorkspace.Region r : s.sortedRegions()) b.append(r.name).append('@').append(r.inMs).append('-').append(r.outMs).append(' ');
        return b.toString();
    }

    private static String apart(String a, String b) {
        int i = 0;
        while (i < Math.min(a.length(), b.length()) && a.charAt(i) == b.charAt(i)) i++;
        return "was " + a.substring(Math.max(0, i - 80), Math.min(a.length(), i + 120)) + " IS " + b.substring(Math.max(0, i - 80), Math.min(b.length(), i + 120));
    }

    private static List<TextView> texts(View v, List<TextView> to) {
        if (v.getVisibility() != View.VISIBLE) return to;
        if (v instanceof TextView) to.add((TextView) v);
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) texts(((ViewGroup) v).getChildAt(i), to);
        return to;
    }

    /** A real touch in its middle. */
    private static void finger(View b, ActivityScenario<?> s) throws Exception {
        int[] at = new int[2];
        onMain(() -> b.getLocationOnScreen(at));
        long t = SystemClock.uptimeMillis();
        for (int i = 0; i < 2; i++) {
            MotionEvent e = MotionEvent.obtain(t, SystemClock.uptimeMillis(), i, at[0] + b.getWidth() / 2f, at[1] + b.getHeight() / 2f, 0);
            e.setSource(InputDevice.SOURCE_TOUCHSCREEN);
            MotionEmu.ins().getUiAutomation().injectInputEvent(e, true);
            e.recycle();
            Thread.sleep(60);
        }
    }

    private void check(String what, boolean ok, String detail) {
        MotionEmu.log((ok ? "PASS  " : "FAIL  ") + what + (ok ? "" : "   [" + detail.replace('\n', '|') + "]"));
        if (!ok) wrong.append(what).append("; ");
    }

    private static void shot(String name) {
        try {
            Thread.sleep(400);
            Bitmap b = MotionEmu.ins().getUiAutomation().takeScreenshot();
            if (b != null) MotionEmu.save(b, new File(MotionEmu.dir("joybot-reach"), name + ".png"));
        } catch (Exception e) {
            MotionEmu.log("INFO  no picture: " + e);
        }
    }
}
