package cc.joycreator.avatar.emu;

import android.content.Intent;
import android.graphics.Rect;
import android.os.SystemClock;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import com.fadcam.R;
import com.fadcam.ui.faditor.ai.AIChatState;
import com.fadcam.ui.faditor.ai.AiService;
import com.fadcam.ui.faditor.ai.ChatAssistantActivity;
import com.fadcam.ui.faditor.ai.actions.AppActions;
import com.fadcam.ui.faditor.ai.joybot.his.AppUndo;

import org.json.JSONObject;
import org.junit.After;

import java.util.ArrayList;
import java.util.List;

/** Joybot's own tools in the rooms outside a project: used as he uses them, and taken back by a finger on the button in his chat. No AI is asked. */
abstract class JoybotRoomChecks extends EdgeChecks {
    int asked;

    @After
    public void nobodyAsks() {
        AiService.standIn(null);
        AIChatState.liveWriteRequest = "";
        AIChatState.liveAsk = "";
        AIChatState.liveReplyBefore = "";
        AppUndo.takeWaiting();
    }

    String he(String tool, JSONObject args) {
        AIChatState.liveWriteRequest = "room-" + (++asked);
        String r = AppActions.execute(app, null, tool, args);
        for (int i = 0; i < 4 && r.contains("is busy; try again"); i++) r = AppActions.execute(app, null, tool, args);      // nothing was done: as he says
        android.util.Log.i(Emu.TAG, tool + " " + args + " -> " + r);
        return r;
    }

    /** Opens his chat, puts a finger on {@code words}, and gives what the chat says after it. */
    String press(String room, String words) throws Exception {
        try (OnScreen<ChatAssistantActivity> s = OnScreen.open(ChatAssistantActivity.class, new Intent(app, ChatAssistantActivity.class).putExtra(ChatAssistantActivity.EXTRA_ROOM, room))) {
            TextView[] b = {null};
            StringBuilder on = new StringBuilder();
            for (int i = 0; i < 30 && b[0] == null; i++) {
                Emu.sleep(500);
                on.setLength(0);
                s.main(() -> {
                    for (TextView t : texts(s.it.findViewById(R.id.chat_messages), new ArrayList<>())) {
                        on.append(t.getText()).append('|');
                        if (t.isClickable() && t.isEnabled() && t.getText().toString().equals(words)) b[0] = t;
                    }
                });
            }
            check(b[0] != null, "his chat has the button “" + words + "”" + (b[0] == null ? " (" + on + ")" : ""));
            if (b[0] == null) { shot("no-button-" + asked); return ""; }
            Emu.sleep(700);
            s.main(() -> b[0].requestRectangleOnScreen(new Rect(0, 0, b[0].getWidth(), b[0].getHeight()), true));
            Emu.sleep(500);
            int[] at = new int[2];
            s.main(() -> b[0].getLocationOnScreen(at));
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
            s.main(() -> { for (TextView v : texts(s.it.findViewById(R.id.chat_messages), new ArrayList<>())) said.append(v.getText()).append('|'); });
            if (asked == 1) shot("undone");
            return said.toString();
        }
    }

    static List<TextView> texts(View v, List<TextView> to) {
        if (v.getVisibility() != View.VISIBLE) return to;
        if (v instanceof TextView) to.add((TextView) v);
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) texts(((ViewGroup) v).getChildAt(i), to);
        return to;
    }
}
