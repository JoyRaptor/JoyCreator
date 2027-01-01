package cc.joycreator.avatar.emu;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.TextView;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry;
import androidx.test.runner.lifecycle.Stage;

import com.fadcam.R;
import com.fadcam.ui.faditor.ai.AIChatState;
import com.fadcam.ui.faditor.ai.ChatAssistantActivity;
import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.project.ProjectStorage;
import com.fadcam.ui.faditor.transcript.NamedTranscript;
import com.fadcam.ui.faditor.transcript.Transcript;
import com.fadcam.ui.faditor.transcript.TranscriptWord;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * Joybot leaves a cut undone because a second microphone is locked or can't be heard (STU-botlanes): his chat shows the ways on as
 * buttons, real taps on a real card, the AI's side scripted ({@link ScriptedAi}). Unlocking counts as the person's own word; "Cut
 * without it" says what comes of it; two quick taps cut once; a card whose moment is past does nothing.
 */
@RunWith(AndroidJUnit4.class)
public final class JoybotCutAskTest {
    private static final String LEAVE = "Cut without it", ON = "Unlock it and cut", AGAIN = "Listen again", OUT_OF_STEP = "out of step with the film";

    private final Context app = InstrumentationRegistry.getInstrumentation().getTargetContext();
    private final ProjectStorage storage = new ProjectStorage(app);
    private final List<String> made = new ArrayList<>();

    @After public void tidy() {
        AIChatState.clearModified();
        for (String id : made) {
            AIChatState.drainSteps(id);
            storage.delete(id);
        }
    }

    /** One clip of 10 s and a microphone as long; {@code heard}: it has words, so nobody need listen to it. */
    private String project(boolean heard, boolean locked) throws Exception {
        FaditorProject p = new FaditorProject("TEST cut ask");
        JSONObject j = new JSONObject(storage.toJson(p));
        j.getJSONObject("timeline").put("clips", new JSONArray().put(new JSONObject().put("id", "Beach").put("sourceUri", "file:///none/Beach.mp4")
                .put("inPointMs", 0).put("outPointMs", 10000).put("sourceDurationMs", 10000).put("speedMultiplier", 1.0).put("volumeLevel", 1.0)
                .put("cropPreset", "none").put("cropRight", 1.0).put("cropBottom", 1.0).put("displayName", "Beach")));
        p = storage.fromJson(j.toString());
        AudioClip mic = new AudioClip("guest", Uri.parse("file:///none/guest.wav"), 10000);
        mic.setLayerId("guest");
        mic.setLocked(locked);
        if (heard) {
            Transcript t = new Transcript();
            for (int i = 0; i < 20; i++) t.words.add(new TranscriptWord("word" + i, 200 + i * 450, 550 + i * 450));
            mic.addTranscript(new NamedTranscript("First", "vosk", t));
        }
        p.getTimeline().addAudioClip(mic, false);
        assertTrue("the project is kept", storage.save(p));
        made.add(p.getId());
        return p.getId();
    }

    private static JSONObject cut(String... leave) throws Exception {
        JSONObject a = new JSONObject().put("clipId", "Beach").put("startMs", 2000).put("endMs", 3000);
        if (leave.length > 0) a.put("leaveAsIs", new JSONArray().put(leave[0]));
        return ScriptedAi.calls("remove_span", a);
    }

    private long film(String pid) { return storage.load(pid).getTimeline().getTotalDurationMs(); }
    private List<AudioClip> mics(String pid) { return storage.load(pid).getTimeline().getAudioClips(); }

    @Test public void unlocksAndCutsBoth() throws Exception {
        String pid = project(true, true), id = mics(pid).get(0).getId();
        try (ScriptedAi ai = new ScriptedAi(); Chat s = open(pid)) {
            refused(s, ai, pid, ON);
            shot("cut-ask-locked");
            ai.script("Done, and the guest is cut along.", ScriptedAi.calls("set_layer_flags", new JSONObject().put("layer", id).put("locked", false)), cut());
            tap(s, ON, 2);                                            // a second tap before he begins
            over(s, "Done, and the guest is cut along.");
            assertEquals("the tap is the person's yes: " + ai.said(), 9000, film(pid));
            assertEquals("the microphone is cut at the same place: " + ai.said(), 2, mics(pid).size());
            assertEquals("the person said it once", 1, times(all(s), ON + "\n") - 1);   // (the button, and their own bubble)
            assertEquals("the card can't be pressed again", 0, live(s, ON) + live(s, LEAVE));
        }
    }

    @Test public void cutsWithoutIt() throws Exception {
        String pid = project(false, false), id = mics(pid).get(0).getId();
        try (ScriptedAi ai = new ScriptedAi(); Chat s = open(pid)) {
            refused(s, ai, pid, AGAIN);
            shot("cut-ask-unheard");
            ai.script("Cut, the guest is as it was.", cut(id));
            tap(s, LEAVE, 1);
            over(s, "Cut, the guest is as it was.");
            assertEquals(ai.said(), 9000, film(pid));
            assertEquals("the microphone is whole: " + ai.said(), 1, mics(pid).size());
        }
    }

    /** The person asks for something else: the old card lets go, and nothing is cut. */
    @Test public void itsMomentIsPast() throws Exception {
        String pid = project(true, true);
        try (ScriptedAi ai = new ScriptedAi(); Chat s = open(pid)) {
            refused(s, ai, pid, ON);
            ai.script("It is ten seconds long.");
            type(s, "carry on with the second thing we spoke of");
            over(s, "It is ten seconds long.");
            assertEquals("the card let go", 0, live(s, ON) + live(s, LEAVE));
            assertTrue("and says so: " + all(s), all(s).contains("Not cut."));
            tap(s, LEAVE, 1);
            Emu.sleep(2500);
            assertEquals("nothing was cut", 10000, film(pid));
        }
    }

    /** He is asked for the cut, and can't: the card is there, with what comes of each way. */
    private void refused(Chat s, ScriptedAi ai, String pid, String first) throws Exception {
        ai.script("The guest's microphone stops me.", cut());
        type(s, "do the first thing we spoke of");
        over(s, "The guest's microphone stops me.");
        assertEquals("nothing is cut yet: " + ai.said(), 10000, film(pid));
        assertEquals("both ways are buttons: " + all(s), 2, live(s, first) + live(s, LEAVE));
        assertTrue("and it says what comes of leaving it: " + all(s), all(s).contains(OUT_OF_STEP));
    }

    private static void shot(String name) throws Exception { Emu.save(Emu.screen(), new File(Emu.dir("cut-ask"), name + ".png")); }

    private Chat open(String pid) {
        ActivityScenario<ChatAssistantActivity> s = ActivityScenario.launch(new Intent(app, ChatAssistantActivity.class)
                .putExtra(ChatAssistantActivity.EXTRA_ROOM, "STUDIO").putExtra(ChatAssistantActivity.EXTRA_PROJECT_ID, pid));
        Emu.sleep(3500);
        return new Chat(s);
    }

    /**
     * The open chat. ActivityScenario's own onActivity first waits for a screen that stands still, and Joybot goes on moving in the chat,
     * so on a slow machine that never comes: here the chat is read between two pictures, and the tests wait for its words.
     */
    private static final class Chat implements AutoCloseable {
        private final ActivityScenario<ChatAssistantActivity> its;

        Chat(ActivityScenario<ChatAssistantActivity> its) { this.its = its; }

        private static void onMain(Runnable r) {
            Throwable[] t = {null};
            InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> { try { r.run(); } catch (Throwable e) { t[0] = e; } });
            if (t[0] != null) throw new AssertionError(t[0].getMessage(), t[0]);
        }

        void onActivity(ActivityScenario.ActivityAction<ChatAssistantActivity> does) {
            onMain(() -> {
                ChatAssistantActivity open = null;
                for (Activity a : ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)) {
                    if (a instanceof ChatAssistantActivity) open = (ChatAssistantActivity) a;
                }
                if (open == null) throw new AssertionError("the chat is not in front");
                does.perform(open);
            });
        }

        /** Left first, so that nothing moves any more when the scenario waits for that. */
        @Override public void close() {
            onMain(() -> {
                for (Stage g : new Stage[]{Stage.RESUMED, Stage.PAUSED, Stage.STOPPED}) {
                    for (Activity a : new ArrayList<>(ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(g))) {
                        if (a instanceof ChatAssistantActivity) a.finish();
                    }
                }
            });
            Emu.sleep(1500);
            its.close();
        }
    }

    private static void type(Chat s, String say) {
        s.onActivity(a -> {
            ((EditText) a.findViewById(R.id.chat_input)).setText(say);
            a.findViewById(R.id.chat_send).performClick();
        });
    }

    private static void over(Chat s, String last) {
        for (int i = 0; i < 80 && !all(s).contains(last); i++) Emu.sleep(500);
        Emu.sleep(1500);
        assertTrue("he never came to “" + last + "”: " + all(s), all(s).contains(last));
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

    private static int times(String in, String what) {
        int n = 0;
        for (int at = -1; (at = in.indexOf(what, at + 1)) >= 0; ) n++;
        return n;
    }

    private static int live(Chat s, String words) {
        int[] n = {0};
        s.onActivity(a -> { for (TextView t : chat(a)) if (t.isClickable() && t.isEnabled() && t.getText().toString().equals(words)) n[0]++; });
        return n[0];
    }

    private static void tap(Chat s, String words, int times) {
        TextView[] b = {null};
        s.onActivity(a -> {
            for (TextView t : chat(a)) if (t.isClickable() && t.getText().toString().equals(words)) b[0] = t;
            for (int i = 0; b[0] != null && i < times; i++) b[0].performClick();
        });
        assertNotNull("a button " + words, b[0]);
    }
}
