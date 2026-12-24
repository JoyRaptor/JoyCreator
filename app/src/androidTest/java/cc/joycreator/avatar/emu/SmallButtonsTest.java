package cc.joycreator.avatar.emu;

import static org.junit.Assert.assertEquals;

import android.content.ClipboardManager;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Rect;
import android.net.Uri;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.ai.ChatAssistantActivity;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.project.ProjectStorage;
import com.fadcam.ui.faditor.sprite.SpriteSheet;
import com.fadcam.ui.faditor.sprite.SpriteSheetEditorActivity;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;

/**
 * ACC-1d: a finger that lands just beside a small button still works it, the drawing unchanged. Sprite Lab's own bars and
 * Joybot's copy and report, touched where nothing is drawn. Pictures: files/avatar-emu/small-buttons.
 */
@RunWith(AndroidJUnit4.class)
public class SmallButtonsTest extends EdgeChecks {
    @Test public void aNearMissStillWorks() throws Exception {
        out = Emu.dir("small-buttons");
        Emu.turn();
        ProjectStorage storage = new ProjectStorage(app);
        FaditorProject p = new FaditorProject("TEST small buttons (agent)");
        try {
            File assets = new File(storage.projectDir(p.getId()), "assets");
            assets.mkdirs();
            Bitmap b = Bitmap.createBitmap(384, 192, Bitmap.Config.ARGB_8888);
            for (int i = 0; i < 8; i++) for (int y = 8; y < 88; y++) for (int x = 8; x < 88; x++)
                b.setPixel(i % 4 * 96 + x, i / 4 * 96 + y, Color.HSVToColor(new float[]{i * 40, .8f, .9f}));
            File png = new File(assets, "dots.png");
            try (FileOutputStream o = new FileOutputStream(png)) { b.compress(Bitmap.CompressFormat.PNG, 100, o); }
            SpriteSheet sheet = SpriteSheet.create("TEST dots", Uri.fromFile(png).toString());
            sheet.setGrid(4, 2);
            p.getSpriteSheets().add(sheet);
            check(storage.save(p), "a TEST project with one sheet");
            step("Sprite Lab's bars", () -> bars(p.getId(), sheet.getId()));
            step("Joybot's copy and report", this::bubble);
        } finally {
            storage.delete(p.getId());
        }
        assertEquals(log.toString(), 0, fails);
    }

    private void bars(String project, String sheet) throws Exception {
        SpriteSheetEditorActivity a = open(SpriteSheetEditorActivity.class, new Intent()
                .putExtra(SpriteSheetEditorActivity.EXTRA_PROJECT_ID, project).putExtra(SpriteSheetEditorActivity.EXTRA_SHEET_ID, sheet));
        Emu.sleep(2500);
        ui(() -> call(a, "showSection", "play"));
        Emu.sleep(1500);
        View root = a.getWindow().getDecorView();
        shot("sprite_lab");
        View onion = byDesc(root, d -> d.startsWith("Onion skin"));
        boolean was = (Boolean) get(a, "onionMode");
        touch(beside(root, onion));
        check((Boolean) get(a, "onionMode") != was, "a touch just beside Onion skin turns it " + (was ? "off" : "on"));
        View play = byDesc(root, d -> d.startsWith("Play the sequence"));
        touch(beside(root, play));
        check((Boolean) call(get(a, "preview"), "isPlaying"), "a touch just beside Play plays");
        Emu.tap(play);
        Emu.sleep(900);
        // The touch in the middle of a button is its own, whatever lies near it.
        View clips = byDesc(root, d -> d.startsWith("Clips"));
        Emu.tap(clips);
        Emu.sleep(900);
        check("clips".equals(get(a, "labSection")), "a touch on Clips opens Clips, not a neighbour: " + get(a, "labSection"));
        shot("sprite_lab_clips");
        ui(() -> { a.finish(); return null; });
        Emu.sleep(1500);
    }

    /** By its exact name: listing the screen's methods needs a class Android 11 does not have. */
    private static void say(Object a, String how, String words) throws Exception {
        for (Class<?> k = a.getClass(); k != null; k = k.getSuperclass()) {
            java.lang.reflect.Method m;
            try { m = k.getDeclaredMethod(how, String.class); } catch (NoSuchMethodException e) { continue; }
            m.setAccessible(true);
            m.invoke(a, words);
            return;
        }
        throw new NoSuchMethodException(how);
    }

    private void bubble() throws Exception {
        ChatAssistantActivity a = open(ChatAssistantActivity.class, new Intent().putExtra(ChatAssistantActivity.EXTRA_ROOM, "LIBRARY"));
        Emu.sleep(2500);
        Object chat = get(a, "pane");
        ui(() -> { say(chat, "addUserMessage", "TEST yours"); say(chat, "addBotMessage", "TEST his"); return null; });
        Emu.sleep(2500);
        shot("joybot");
        View list = (View) get(chat, "messagesContainer");
        float dp = app.getResources().getDisplayMetrics().density;
        for (String word : new String[]{"TEST yours", "TEST his"}) {
            ViewGroup holder = (ViewGroup) find(list, v -> v instanceof ViewGroup && ((ViewGroup) v).getChildCount() > 1
                    && ((ViewGroup) v).getChildAt(0) instanceof android.widget.TextView
                    && word.contentEquals(((android.widget.TextView) ((ViewGroup) v).getChildAt(0)).getText()));
            for (int i = 1; i < holder.getChildCount(); i++) {
                View s = holder.getChildAt(i);
                Rect seen = new Rect();
                s.getGlobalVisibleRect(seen);
                check(seen.width() >= 47 * dp && seen.height() >= 47 * dp, word + ", " + (i == 1 ? "copy" : "report") + ": "
                        + Math.round(seen.width() / dp) + " x " + Math.round(seen.height() / dp) + " dp to touch");
            }
            Rect r = new Rect();
            holder.getChildAt(1).getGlobalVisibleRect(r);
            ClipboardManager cm = app.getSystemService(ClipboardManager.class);
            ui(() -> { cm.setPrimaryClip(android.content.ClipData.newPlainText("", "nothing")); return null; });
            touch(new float[]{r.right - 3 * dp, r.top + 3 * dp});
            CharSequence got = ui(() -> cm.getPrimaryClip().getItemAt(0).getText());
            check(word.contentEquals(String.valueOf(got)), "the corner of Copy copies: " + got);
        }
        shot("joybot_after");
        ui(() -> { a.finish(); return null; });
    }

    /** A point near {@code v} that no button covers, within the 48 dp a finger is owed. */
    private float[] beside(View root, View v) {
        float dp = v.getResources().getDisplayMetrics().density;
        Rect r = new Rect();
        v.getGlobalVisibleRect(r);
        float ey = (48 * dp - r.height()) / 2, ex = (48 * dp - r.width()) / 2, step = Math.max(1, dp);
        float[][] tries = {{r.centerX(), r.bottom + step}, {r.centerX(), r.top - step}, {r.left - step, r.centerY()}, {r.right + step, r.centerY()}};
        for (float[] t : tries) {
            if (find(root, o -> covers(o, t)) == null) {
                check(true, "touching " + t[0] + "," + t[1] + " beside " + r.toShortString() + " (room " + ex + " x " + ey + ")");
                return t;
            }
        }
        throw new AssertionError("no empty place beside " + r.toShortString());
    }

    private static boolean covers(View o, float[] t) {
        Rect r = new Rect();
        return o.isShown() && o.isClickable() && o.getGlobalVisibleRect(r) && r.contains((int) t[0], (int) t[1]);
    }

    private static void touch(float[] at) {
        long t = SystemClock.uptimeMillis();
        for (int act : new int[]{MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP}) {
            MotionEvent e = MotionEvent.obtain(t, SystemClock.uptimeMillis(), act, at[0], at[1], 0);
            e.setSource(android.view.InputDevice.SOURCE_TOUCHSCREEN);
            Emu.ins().getUiAutomation().injectInputEvent(e, true);
            e.recycle();
            Emu.sleep(60);
        }
        Emu.sleep(1200);
    }
}
