package com.fadcam.ui.faditor.motion.emu;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.Intent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.TextView;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.ui.faditor.ai.AIChatState;
import com.fadcam.ui.faditor.ai.ChatAssistantActivity;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.project.ProjectStorage;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Joybot's real chat, typed into, over a long day (the agent's own forty talks are LongDayE2E, on the PC): "undo that"
 * takes back the newest thing he did and never the person's newer work, and in the Library and the lobby he works on no
 * project the person can't see, and names the one they last had by the name it has now.
 */
@RunWith(AndroidJUnit4.class)
public final class JoybotLongDayTest {
    private final Context app = MotionEmu.ins().getTargetContext();
    private final ProjectStorage storage = new ProjectStorage(app);
    private final SharedPreferencesManager prefs = SharedPreferencesManager.getInstance(app);
    private final List<String> made = new ArrayList<>();

    /** A person's phone has their own AI: these talks must not reach it. */
    @org.junit.Before public void noAi() { com.fadcam.ui.faditor.ai.AiService.standIn(""); }

    @After public void tidy() {
        com.fadcam.ui.faditor.ai.AiService.standIn(null);
        AIChatState.clearModified();
        for (String id : made) { AIChatState.drainSteps(id); storage.delete(id); }
    }

    /** A project where he has just changed "mine" to "his", with the Undo for it waiting. */
    private String changedByHim(String name) throws Exception {
        FaditorProject p = new FaditorProject(name);
        p.getTimeline().addTextOverlay(new TextOverlayItem("mine", -1, 0.5f, 0.5f, 0.1f, 0f));
        assertTrue(storage.save(p));
        made.add(p.getId());
        String before = storage.toJson(storage.load(p.getId()));
        words(p.getId(), "his");
        AIChatState.pushStep(p.getId(), "Joybot: \u201cnew words\u201d", before);
        AIChatState.peekStep(p.getId()).after = shape(p.getId());
        return p.getId();
    }

    private void words(String id, String to) {
        FaditorProject p = storage.load(id);
        p.getTimeline().getTextOverlays().get(0).setText(to);
        assertTrue(storage.save(p));
    }

    private String words(String id) { return storage.load(id).getTimeline().getTextOverlays().get(0).getText(); }

    /** The project's shape as his own step would keep it (package-private there). */
    private String shape(String id) throws Exception {
        java.lang.reflect.Method m = Class.forName("com.fadcam.ui.faditor.ai.joybot.JoybotAgent")
                .getDeclaredMethod("fingerprint", String.class);
        m.setAccessible(true);
        return (String) m.invoke(null, storage.toJson(storage.load(id)));
    }

    private ActivityScenario<ChatAssistantActivity> open(String room, String id) throws Exception {
        ActivityScenario<ChatAssistantActivity> s = ActivityScenario.launch(new Intent(app, ChatAssistantActivity.class)
                .putExtra(ChatAssistantActivity.EXTRA_ROOM, room).putExtra(ChatAssistantActivity.EXTRA_PROJECT_ID, id));
        Thread.sleep(3000);
        return s;
    }

    /** Types it and sends it; what the chat shows after those words of the person's. */
    private String type(ActivityScenario<ChatAssistantActivity> s, String say) throws Exception {
        s.onActivity(a -> {
            ((EditText) a.findViewById(R.id.chat_input)).setText(say);
            a.findViewById(R.id.chat_send).performClick();
        });
        // A slow emulator can take many seconds: until he has answered and is free again.
        AtomicReference<String> all = new AtomicReference<>("");
        AtomicReference<Boolean> free = new AtomicReference<>(false);
        String after = "";
        for (int i = 0; i < 60 && (after.trim().isEmpty() || !free.get()); i++) {
            Thread.sleep(500);
            s.onActivity(a -> {
                StringBuilder b = new StringBuilder();
                read(a.findViewById(R.id.chat_messages), b);
                all.set(b.toString());
                free.set(a.findViewById(R.id.chat_send).getVisibility() == View.VISIBLE);
            });
            int at = all.get().lastIndexOf(say + "\n");
            after = at < 0 ? "" : all.get().substring(at + say.length());
        }
        assertTrue("the words are in the chat: " + all.get(), all.get().contains(say + "\n"));
        return after;
    }

    private static void read(View v, StringBuilder b) {
        if (v.getVisibility() != View.VISIBLE) return;
        if (v instanceof TextView) b.append(((TextView) v).getText()).append('\n');
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) read(((ViewGroup) v).getChildAt(i), b);
    }

    @Test public void undoThatTakesBackTheNewestThingFirst() throws Exception {
        boolean was = prefs.isFaditorSafeZoneOverlayEnabled();
        prefs.setFaditorSafeZoneOverlayEnabled(false);
        String id = changedByHim("Newest first");
        try (ActivityScenario<ChatAssistantActivity> s = open("STUDIO", id)) {
            type(s, "turn the safe zone on");
            assertTrue("the setting is on", prefs.isFaditorSafeZoneOverlayEnabled());
            String said = type(s, "undo that");
            assertFalse("the newest thing, the setting, went back: " + said, prefs.isFaditorSafeZoneOverlayEnabled());
            assertEquals("the older change in the project stays", "his", words(id));
            said = type(s, "undo that");
            assertEquals("said again, the change before it: " + said, "mine", words(id));
        } finally {
            prefs.setFaditorSafeZoneOverlayEnabled(was);
        }
    }

    @Test public void undoThatLeavesNewerWorkAlone() throws Exception {
        String id = changedByHim("Newer work");
        words(id, "newer, by hand");   // the person, from another room
        try (ActivityScenario<ChatAssistantActivity> s = open("STUDIO", id)) {
            String said = type(s, "undo that");
            assertEquals("the person's newer words are still there: " + said, "newer, by hand", words(id));
            assertTrue("and he says why: " + said, said.contains("since"));
        }
    }

    @Test public void inTheLibraryHeWorksOnNoProjectYouCannotSee() throws Exception {
        String id = changedByHim("TEST Zoo Trip");
        AIChatState.drainSteps(id);
        try (ActivityScenario<ChatAssistantActivity> s = open("LIBRARY", id)) {
            String said = type(s, "add a title to my video");
            assertTrue("he asks whether it is that one: " + said, said.contains("TEST Zoo Trip") && said.contains("Open it"));
            assertEquals("and touches nothing", "his", words(id));
        }
    }

    @Test public void theLobbyKnowsWhatTheLastProjectIsCalledNowAndWhetherItIsThere() throws Exception {
        String id = changedByHim("TEST Zoo Trip");
        AIChatState.drainSteps(id);
        try (ActivityScenario<ChatAssistantActivity> s = open("LOBBY", id)) {
            FaditorProject p = storage.load(id);
            p.setName("TEST Farm Trip");
            assertTrue(storage.save(p));
            type(s, "tell me a joke");   // the day goes on
            String said = type(s, "add a title to my video");
            assertTrue("by the name it has now: " + said, said.contains("TEST Farm Trip") && !said.contains("TEST Zoo Trip"));
            assertTrue(storage.delete(id));
            made.remove(id);
            said = type(s, "add captions to my video");
            assertFalse("a deleted project is not offered: " + said, said.contains("Trip"));
        }
    }
}
