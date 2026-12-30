package cc.joycreator.avatar.emu;

import android.content.Context;
import android.content.Intent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inspector.WindowInspector;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.ui.faditor.ai.ChatAssistantActivity;

import org.junit.Assert;
import org.junit.Test;
import org.junit.runner.RunWith;

import cc.joycreator.joybot.JoybotLook;

/** "Joybot's look" in his settings: the choices are there as he is in them, a tap rings one and keeps it, and he wears it when the chat opens next. */
@RunWith(AndroidJUnit4.class)
public class JoybotLookTest extends EdgeChecks {

    private static ViewGroup row() throws Exception {
        return ui(() -> {
            for (View w : WindowInspector.getGlobalWindowViews()) {
                View v = w.findViewById(R.id.joybot_look_row);
                if (v != null && v.isShown()) return (ViewGroup) v;
            }
            return null;
        });
    }

    private void settings(ChatAssistantActivity a) throws Exception {
        ui(() -> a.findViewById(R.id.chat_settings).performClick());
        check(until(20_000, () -> { try { return row() != null; } catch (Exception e) { return false; } }), "his settings have the look row");
        ViewGroup row = row();
        ui(() -> { row.requestRectangleOnScreen(new android.graphics.Rect(0, 0, row.getWidth(), row.getHeight() + 200), true); return null; });
        Emu.sleep(5000);   // the clay figure's pictures are opened off the main thread
    }

    private static View card(JoybotLook l) throws Exception {
        ViewGroup row = row();
        return ui(() -> row.findViewWithTag(l));
    }

    private static boolean ringed(JoybotLook l) throws Exception {
        View v = card(l);
        return v != null && ui(v::isSelected);
    }

    @Test
    public void aLookIsPicked() throws Exception {
        out = Emu.dir("joybot-look");
        half();
        android.content.SharedPreferences kept = app.getSharedPreferences("joybot_look", Context.MODE_PRIVATE);
        String was = kept.getString("look", null);
        try {
            kept.edit().clear().commit();
            ChatAssistantActivity a = open(ChatAssistantActivity.class, new Intent());
            Emu.sleep(3000);
            settings(a);
            check(ringed(JoybotLook.CLAY) && !ringed(JoybotLook.DRAWN), "nobody picked: he is the clay figure");
            shot("1-clay");
            View drawn = card(JoybotLook.DRAWN);
            ui(drawn::performClick);
            Emu.sleep(800);
            check(ringed(JoybotLook.DRAWN) && !ringed(JoybotLook.CLAY), "a tap rings his line drawing");
            check(JoybotLook.now(app) == JoybotLook.DRAWN, "and it is kept");
            shot("2-line-drawing");
            ui(() -> { a.finish(); return null; });
            Emu.sleep(2500);

            ChatAssistantActivity b = open(ChatAssistantActivity.class, new Intent());
            Emu.sleep(4000);
            shot("3-the-chat-in-line-drawing");
            settings(b);
            check(ringed(JoybotLook.DRAWN), "opened again, his line drawing is the ringed one");
            View clay = card(JoybotLook.CLAY);
            ui(clay::performClick);
            Emu.sleep(500);
            check(JoybotLook.now(app) == JoybotLook.CLAY, "and he can be clay again");
            ui(() -> { b.finish(); return null; });
        } finally {
            if (was == null) kept.edit().clear().commit(); else kept.edit().putString("look", was).commit();
        }
        Assert.assertEquals(log.toString(), 0, fails);
    }
}
