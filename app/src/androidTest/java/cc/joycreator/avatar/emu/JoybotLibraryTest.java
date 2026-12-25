package cc.joycreator.avatar.emu;

import android.content.Intent;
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
import com.fadcam.joyfolder.StoryBoard;
import com.fadcam.joyfolder.StoryBoards;
import com.fadcam.ui.faditor.ai.AIChatState;
import com.fadcam.ui.faditor.ai.AiService;
import com.fadcam.ui.faditor.ai.ChatAssistantActivity;
import com.fadcam.ui.faditor.ai.actions.AppActions;
import com.fadcam.ui.faditor.ai.joybot.his.AppUndo;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.project.ProjectStorage;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Assert;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Joybot in the Library (R-LI1, R-LI2), on real files in a real Joy Creator folder: each thing done by his own tool, then a
 * finger on the button that names it in his chat, and everything must be back. No AI is asked.
 */
@RunWith(AndroidJUnit4.class)
public class JoybotLibraryTest extends EdgeChecks {
    private static final String DIR = "Recordings", OTHER = "Pictures";
    private int asked;
    private String project;

    @After
    public void tidy() {
        AiService.standIn(null);
        AIChatState.liveWriteRequest = "";
        AIChatState.liveAsk = "";
        AIChatState.liveReplyBefore = "";
        AppUndo.takeWaiting();
        if (project != null) new ProjectStorage(app).delete(project);
    }

    private String he(String tool, JSONObject args) {
        AIChatState.liveWriteRequest = "library-" + (++asked);
        String r = AppActions.execute(app, null, tool, args);
        android.util.Log.i(Emu.TAG, tool + " " + args + " -> " + r);
        return r;
    }

    private static JSONObject on(String... items) throws Exception { return new JSONObject().put("items", new JSONArray(Arrays.asList(items))); }

    private boolean there(String rel) throws Exception {
        folderDone();
        return folder().fs.stat(rel) != null;
    }

    private void file(String rel, String text) throws Exception {
        folder().writeAtomic(rel, text.getBytes("UTF-8"));
        folderDone();
    }

    private StoryBoard board() throws Exception {
        folderDone();
        List<StoryBoard> l = StoryBoards.read(folder());
        return l.isEmpty() ? null : l.get(l.size() - 1);
    }

    /** Opens his chat, puts a finger on {@code words}, and gives what the chat says after it. */
    private String press(String words) throws Exception {
        try (ActivityScenario<ChatAssistantActivity> s = ActivityScenario.launch(new Intent(app, ChatAssistantActivity.class).putExtra(ChatAssistantActivity.EXTRA_ROOM, "LIBRARY"))) {
            TextView[] b = {null};
            StringBuilder on = new StringBuilder();
            for (int i = 0; i < 30 && b[0] == null; i++) {
                Emu.sleep(500);
                on.setLength(0);
                s.onActivity(a -> {
                    for (TextView t : texts(a.findViewById(R.id.chat_messages), new ArrayList<>())) {
                        on.append(t.getText()).append('|');
                        if (t.isClickable() && t.isEnabled() && t.getText().toString().equals(words)) b[0] = t;
                    }
                });
            }
            check(b[0] != null, "his chat has the button “" + words + "”" + (b[0] == null ? " (" + on + ")" : ""));
            if (b[0] == null) { shot("no-button-" + asked); return ""; }
            Emu.sleep(700);
            s.onActivity(a -> b[0].requestRectangleOnScreen(new Rect(0, 0, b[0].getWidth(), b[0].getHeight()), true));
            Emu.sleep(500);
            int[] at = new int[2];
            s.onActivity(a -> b[0].getLocationOnScreen(at));
            long t = SystemClock.uptimeMillis();
            for (int i = 0; i < 2; i++) {
                MotionEvent e = MotionEvent.obtain(t, SystemClock.uptimeMillis(), i, at[0] + b[0].getWidth() / 2f, at[1] + b[0].getHeight() / 2f, 0);
                e.setSource(InputDevice.SOURCE_TOUCHSCREEN);
                Emu.ins().getUiAutomation().injectInputEvent(e, true);
                e.recycle();
                Emu.sleep(60);
            }
            until(60_000, () -> !b[0].isEnabled());
            check(!b[0].isEnabled(), "a finger on it is heard");
            StringBuilder said = new StringBuilder();
            s.onActivity(a -> { for (TextView v : texts(a.findViewById(R.id.chat_messages), new ArrayList<>())) said.append(v.getText()).append('|'); });
            if (asked == 1) shot("undone");
            return said.toString();
        }
    }

    private static List<TextView> texts(View v, List<TextView> to) {
        if (v.getVisibility() != View.VISIBLE) return to;
        if (v instanceof TextView) to.add((TextView) v);
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) texts(((ViewGroup) v).getChildAt(i), to);
        return to;
    }

    private String name() { return new ProjectStorage(app).load(project).getName(); }

    private void call(String name) {
        FaditorProject q = new ProjectStorage(app).load(project);
        q.setName(name);
        new ProjectStorage(app).save(q);
    }

    @Test
    public void eachDoneAndTakenBack() throws Exception {
        out = Emu.dir("joybot-library");
        AiService.standIn("");
        AppUndo.takeWaiting();
        AvatarSendToStudioTest.chooseFolder(app, out, new StringBuilder());
        half();
        file(DIR + "/TEST beach.md", "# Beach");
        file(DIR + "/TEST boat.md", "# Boat");
        file(OTHER + "/TEST keep.md", "# Keep");
        folder().index.scan(folder().fs);
        FaditorProject p = new FaditorProject("TEST reef");
        check(new ProjectStorage(app).save(p), "a project is made");
        project = p.getId();
        folderDone();

        step("rename a file", () -> {
            String r = he("rename_library_item", new JSONObject().put("item", "TEST beach").put("name", "TEST shore"));
            check(there(DIR + "/TEST shore.md") && !there(DIR + "/TEST beach.md"), "a file has its new name (" + r + ")");
            press("Undo Joybot's new name for “TEST beach”");
            check(there(DIR + "/TEST beach.md") && !there(DIR + "/TEST shore.md"), "and its old one back");
        });
        step("rename a project", () -> {
            String r = he("rename_library_item", new JSONObject().put("item", "TEST reef").put("name", "TEST coral"));
            check(name().equals("TEST coral"), "a project has its new name (" + r + ")");
            press("Undo Joybot's new name for “TEST reef”");
            check(name().equals("TEST reef"), "and its old one back");
        });
        step("not over what the person did since", () -> {
            he("rename_library_item", new JSONObject().put("item", "TEST reef").put("name", "TEST coral"));
            call("TEST theirs");
            String said = press("Undo Joybot's new name for “TEST reef”");
            check(name().equals("TEST theirs") && said.contains("changed since"), "their own later name stays, and he says so (" + said + ")");
            call("TEST reef");
        });
        step("move two", () -> {
            String r = he("move_library_items", on("TEST beach", "TEST boat").put("folder", "nowhere"));
            check(r.startsWith("Error") && r.contains(OTHER) && there(DIR + "/TEST boat.md"), "a folder that isn't there: he says which are (" + r + ")");
            r = he("move_library_items", on("TEST beach", "TEST boat").put("folder", OTHER.toLowerCase(Locale.ROOT)));
            check(there(OTHER + "/TEST beach.md") && there(OTHER + "/TEST boat.md") && !there(DIR + "/TEST boat.md"), "two files moved (" + r + ")");
            press("Undo Joybot's move of 2 things");
            check(there(DIR + "/TEST beach.md") && there(DIR + "/TEST boat.md") && !there(OTHER + "/TEST boat.md"), "and both back");
        });
        step("Trash", () -> {
            String r = he("trash_library_items", on("TEST beach", "TEST boat").put("sure", true));
            check(r.startsWith("Error") && r.contains("to Trash?") && there(DIR + "/TEST beach.md"), "never before they were asked (" + r + ")");
            r = he("trash_library_items", on("TEST beach", "TEST boat").put("sure", true));
            check(!there(DIR + "/TEST beach.md") && !there(DIR + "/TEST boat.md"), "after a yes they go (" + r + ")");
            press("Undo Joybot's move to Trash of 2 things");
            check(there(DIR + "/TEST beach.md") && there(DIR + "/TEST boat.md"), "and come back");
        });
        step("pin and unpin", () -> {
            String r = he("pin_library_items", on("TEST beach", "TEST boat"));
            check(board() != null && board().isPinned(DIR + "/TEST beach.md") && board().isPinned(DIR + "/TEST boat.md"), "both are on the Story Board (" + r + ")");
            press("Undo Joybot's pin of 2 things");
            check(board() == null || !board().isPinned(DIR + "/TEST beach.md"), "and off it");
            he("pin_library_items", on("TEST beach", "TEST boat"));
            AppUndo.takeWaiting();
            StoryBoard b = board();
            String card = b.cardFor(DIR + "/TEST beach.md").id;
            int place = b.placeOf(card);
            b.setNote(card, "opening shot");
            StoryBoards.save(folder(), b);
            r = he("pin_library_items", on("TEST beach").put("on", false));
            check(!board().isPinned(DIR + "/TEST beach.md"), "one taken off (" + r + ")");
            press("Undo Joybot's unpinning of “TEST beach”");
            StoryBoard now = board();
            StoryBoard.Card c = now.cardFor(DIR + "/TEST beach.md");
            check(c != null && "opening shot".equals(c.note) && now.placeOf(c.id) == place, "it is back in its place, with its note");
        });
        step("tags", () -> {
            String r = he("tag_project", new JSONObject().put("item", "TEST reef").put("add", new JSONArray().put("sea")));
            check(there("Tags.json") && read("Tags.json").contains("\"sea\""), "a project is tagged (" + r + ")");
            press("Undo Joybot's tag change on “TEST reef”");
            folderDone();
            check(!read("Tags.json").contains("\"sea\""), "and not any more");
        });
        step("order", () -> {
            String r = he("sort_library", new JSONObject().put("by", "NAME"));
            check(app.getSharedPreferences("library_prefs", 0).getAll().toString().contains("NAME"), "the Library goes by name (" + r + ")");
            press("Undo Joybot's Library order");
            check(!app.getSharedPreferences("library_prefs", 0).getAll().toString().contains("NAME"), "and by what it was");
        });
        step("earlier copies", () -> {
            String r = he("earlier_copies", new JSONObject().put("item", "TEST beach"));
            check(r.contains("No earlier copies") || r.contains("1."), "he lists them (" + r + ")");
        });
        android.util.Log.i(Emu.TAG, fails == 0 ? "all checks passed" : fails + " checks failed");
        Assert.assertEquals(log.toString(), 0, fails);
    }
}
