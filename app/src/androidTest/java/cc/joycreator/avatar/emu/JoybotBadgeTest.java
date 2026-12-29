package cc.joycreator.avatar.emu;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Rect;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.TextView;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.ui.faditor.ai.ChatAssistantActivity;
import com.fadcam.ui.lobby.arrival.JoybotOpen;

import org.junit.After;
import org.junit.Assert;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.lang.reflect.Field;
import java.util.function.BooleanSupplier;

import cc.joycreator.avatar.AvatarRoomActivity;
import cc.joycreator.avatar.ui.SceneRoom;
import cc.joycreator.joybrush.android.JoyBrushActivity;

/**
 * BOT-g1 (owner 12-27): a finger on Joybot's badge opens his one chat, in every room, and what used to be a list of its own in front
 * of him (Avatar Studio's tips, JoyBrush's menu) is a part of that conversation: every entry is there, and does what it did.
 * Settings it changes are put back. No AI is asked.
 */
@RunWith(AndroidJUnit4.class)
public class JoybotBadgeTest {
    private final Context app = Emu.ins().getTargetContext();
    private final StringBuilder bad = new StringBuilder();
    private Activity room;

    private void check(boolean ok, String what) {
        if (ok) { Log.i(Emu.TAG, "PASS  " + what); return; }
        Log.e(Emu.TAG, "FAIL  " + what);
        bad.append("\n").append(what);
    }

    @After
    public void away() {
        for (int i = 0; i < 3 && Emu.resumed() instanceof ChatAssistantActivity; i++) { closeChat(); Emu.sleep(1500); }
        Activity r = room;
        if (r != null) Emu.ins().runOnMainSync(r::finish);
        Emu.sleep(1500);
    }

    // ── the rooms ──

    @Test public void avatarStudio() throws Exception {
        enter(AvatarRoomActivity.class, 5000);
        badge("Avatar Studio");
        entries("Start a new character", "Put a piece in the right place");
        shot("avatar");
        press("Put a piece in the right place");
        check(until(15_000, () -> Emu.resumed() == room), "Avatar Studio: an entry puts the chat away");
        check(until(8000, () -> Integer.valueOf(1).equals(field(room, "stageIndex"))), "Avatar Studio: … and goes to Arrange (" + field(room, "stageIndex") + ")");
        badge("Avatar Studio, building");
        entries("See it alive");                                                 // while performing it is "Go back to building"
        closeChat();
        check(until(15_000, () -> Emu.resumed() == room), "Avatar Studio: ✕ puts the chat away");
        SceneRoom scenes = (SceneRoom) field(room, "sceneRoom");
        Emu.ins().runOnMainSync(() -> scenes.create("meadow", "TEST badge"));
        Emu.sleep(4000);
        badge("a scene");
        entries("Put something on the stage", "Make it upright for a phone");
        shot("scene");
        done();
    }

    @Test public void joyBrush() throws Exception {
        enter(JoyBrushActivity.class, 7000);
        badge("JoyBrush");
        shot("joybrush");
        group("Fingers and pen: ", "Stabilizer…", "Smoothing", "PEN BUTTONS", "Draw", "Kids");
        shot("joybrush-pen");
        group("Tilt: ", "Tilt pad");
        group("Files: ", "Share a picture…", "Save a copy…", "Open…", "Bring in pictures…", "Paste a picture", "Crop or resize the page…", "New drawing", "New at size…", "Export…");
        group("Layers: ", "Hidden layers on Flatten", "Clear drawing");
        group("Screen: ", "Put everything back");
        group("Look: ", "Headings", "Advanced");
        group("Paint physics: ", "Water detail: ", "Water speed: ", "Paint detail: ", "Running water: ", "Drip detail: ");
        shot("joybrush-paint");
        // one that changes in place: the chat stays, the row says the new choice; again puts it back
        String was = said("Water detail: ");
        press("Water detail: ");
        check(until(5000, () -> said("Water detail: ") != null && !said("Water detail: ").equals(was)), "JoyBrush: a setting changes in the chat (" + was + " -> " + said("Water detail: ") + ")");
        check(chatUp(), "JoyBrush: … and the chat stays");
        press("Water detail: ");
        check(until(5000, () -> was != null && was.equals(said("Water detail: "))), "JoyBrush: … and once more puts it back");
        // his words for the finger settings open them here too
        typed("finger settings");
        check(until(8000, () -> chatUp() && find("Stabilizer…") != null), "JoyBrush: “finger settings” shows them in the chat");
        // one that is on the drawing: the chat goes away and it happens there
        group("Tilt: ", "Tilt pad");
        String tilt = said("Tilt pad");
        press("Tilt pad");
        check(until(15_000, () -> Emu.resumed() == room), "JoyBrush: Tilt pad puts the chat away");
        Emu.sleep(2500);
        badge("JoyBrush, again");
        group("Tilt: ", "Tilt pad");
        check(said("Tilt pad") != null && !said("Tilt pad").equals(tilt), "JoyBrush: … and the pad was switched (" + tilt + " -> " + said("Tilt pad") + ")");
        press("Tilt pad");
        until(15_000, () -> Emu.resumed() == room);
        Emu.sleep(2500);
        done();
    }

    @Test public void theOtherRooms() throws Exception {
        // MusicScape last: drawn without a graphics chip it holds a cloud phone up for half a minute, and Android then ends the room after it.
        for (String name : new String[]{"cc.joycreator.textlab.TextLabActivity", "com.fadcam.ui.library.StoryBoardActivity", "com.fadcam.vislab.room.VisLabActivity"}) {
            enter(Class.forName(name).asSubclass(Activity.class), 5000);
            badge(name.substring(name.lastIndexOf('.') + 1));
            away();
            room = null;
        }
        done();
    }

    // ── a person's hands and eyes ──

    private void enter(Class<? extends Activity> type, long settle) {
        app.startActivity(new Intent(app, type).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        Emu.sleep(3000);
        room = Emu.resumed(type, 60_000);
        Emu.sleep(settle);
    }

    /** One finger on his badge: his chat, and no list of its own with a door to him. */
    private void badge(String where) {
        View b = look(room.getWindow().getDecorView(), v -> JoybotOpen.BUTTON_TAG.equals(v.getTag()) && v.isShown());
        Emu.tap(b);
        check(until(15_000, this::chatUp), where + ": the badge opens Joybot's chat");
        check(Emu.find("Talk to Joybot", 500) == null && Emu.find("Open Joybot's chat with these words", 500) == null, where + ": no list with a door to him");
        if (!chatUp()) { shot("no-chat"); done(); }
        Emu.sleep(2500);                                                         // he arrives, his words and the entries settle
    }

    private void entries(String... words) {
        for (String w : words) check(until(4000, () -> find(w) != null), "in the chat: “" + w + "”");
    }

    private void group(String tile, String... rows) {
        press(tile);
        entries(rows);
    }

    private void press(String words) {
        View v = find(words);
        check(v != null, "to press: “" + words + "”");
        if (v == null) return;
        Emu.ins().runOnMainSync(() -> v.requestRectangleOnScreen(new Rect(0, 0, v.getWidth(), v.getHeight()), true));
        Emu.sleep(700);
        Emu.tap(v);
        Emu.sleep(900);
    }

    private void typed(String words) {
        Emu.ins().runOnMainSync(() -> {
            View d = top().getWindow().getDecorView();
            ((EditText) d.findViewById(R.id.chat_input)).setText(words);
            d.findViewById(R.id.chat_send).performClick();
        });
    }

    /** On the main thread: the screen in front. */
    private Activity top() {
        for (Activity a : androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry.getInstance()
                .getActivitiesInStage(androidx.test.runner.lifecycle.Stage.RESUMED)) return a;
        return room;
    }

    private void closeChat() {
        Emu.ins().runOnMainSync(() -> {
            View b = top().findViewById(R.id.chat_back);
            if (b != null) b.performClick();
        });
    }

    private boolean chatUp() {
        boolean[] up = {false};
        Emu.ins().runOnMainSync(() -> {
            View m = top().getWindow().getDecorView().findViewById(R.id.chat_messages);
            up[0] = m != null && m.isShown() && m.getWidth() > 0;
        });
        return up[0];
    }

    /** The newest thing in his chat that says, or is labelled with, these words; or null. */
    private View find(String words) {
        View[] v = {null};
        Emu.ins().runOnMainSync(() -> {
            ViewGroup m = top().getWindow().getDecorView().findViewById(R.id.chat_messages);
            for (int i = m == null ? -1 : m.getChildCount() - 1; i >= 0 && v[0] == null; i--) {
                v[0] = in(m.getChildAt(i), x -> x.isShown() && x.getHeight() > 0 && (starts(x.getContentDescription(), words) && x.isClickable()
                        || x instanceof TextView && starts(((TextView) x).getText(), words)));
            }
        });
        return v[0];
    }

    private String said(String words) {
        View v = find(words);
        return v instanceof TextView ? ((TextView) v).getText().toString() : null;
    }

    private static boolean starts(CharSequence s, String words) { return s != null && s.toString().startsWith(words); }

    interface Is { boolean it(View v); }

    private static View look(View root, Is is) {
        View[] v = {null};
        Emu.ins().runOnMainSync(() -> v[0] = in(root, is));
        return v[0];
    }

    private static View in(View v, Is is) {
        if (is.it(v)) return v;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) {
            View f = in(((ViewGroup) v).getChildAt(i), is);
            if (f != null) return f;
        }
        return null;
    }

    private static boolean until(long ms, BooleanSupplier so) {
        long end = android.os.SystemClock.uptimeMillis() + ms;
        while (!so.getAsBoolean()) {
            if (android.os.SystemClock.uptimeMillis() > end) return false;
            Emu.sleep(250);
        }
        return true;
    }

    private static Object field(Object o, String name) {
        for (Class<?> c = o.getClass(); c != null; c = c.getSuperclass()) try {
            Field f = c.getDeclaredField(name);
            f.setAccessible(true);
            return f.get(o);
        } catch (ReflectiveOperationException e) { /* the class above */ }
        return null;
    }

    private void shot(String name) {
        try {
            Bitmap s = Emu.screen();
            if (s != null) { Emu.save(s, new File(Emu.dir("joybot-badge"), name + ".png")); s.recycle(); }
        } catch (Exception e) { Log.w(Emu.TAG, "no picture " + name, e); }
    }

    private void done() { Assert.assertTrue("not as it should be:" + bad, bad.length() == 0); }
}
