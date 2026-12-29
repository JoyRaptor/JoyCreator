package cc.joycreator.avatar.ui;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.widget.TooltipCompat;

import com.fadcam.R;
import com.fadcam.ui.faditor.Studio;

import org.json.JSONObject;

import java.util.List;

/**
 * Joybot's tips (checklist 7): things to do from where you are, each one tap that takes you there. They stand in his chat, a bold
 * title over a dim sentence each (BOT-g1, owner 12-27; before, a sheet of their own came up in front of him). Which tips, in which
 * order, is {@link JoybotTipList}.
 */
public final class JoybotTips {
    private JoybotTips() {
    }

    /** What the tips reach in the room. */
    public interface Host {
        /** The room itself. */
        Context room();

        void openMenu();

        /** The menu button in the top bar (the "new character" tip nudges it before the menu opens). */
        View menuButton();

        void selectStage(int index);

        void openPart(String id);

        /** The id of the part with this role, or null. */
        String roleId(String role);

        /** Motion or Perform: the character is alive. */
        boolean live();

        /** The scene in hand, or null on the empty scene. */
        SceneRoom scenes();

        SceneUi sceneUi();
    }

    /** The tips for where the person stands now, for his chat {@code c}; one puts the chat away ({@code leave}) and goes there. */
    public static View rows(Context c, Host host, com.fadcam.ui.faditor.ai.RoomCard.Leave leave) {
        float dp = c.getResources().getDisplayMetrics().density;
        LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(0, px(dp, 8), 0, 0);
        SceneRoom sc = host.scenes();
        boolean inScene = sc != null && sc.isOpen();
        List<JSONObject> cast = inScene ? sc.scene().cast() : null;
        List<String> ids = inScene ? JoybotTipList.scene(cast.size())
                : JoybotTipList.character(host.live(), host.roleId("body") != null || host.roleId("torso") != null);
        for (String id : ids) {
            int[] words = words(id);
            box.addView(card(c, dp, c.getString(words[0]), c.getString(words[1]), v -> leave.then(() -> act(host.room(), host, id))));
        }
        return box;
    }

    /** Title and sentence of a tip. */
    static int[] words(String id) {
        switch (id) {
            case JoybotTipList.NEW: return new int[]{R.string.avatar_joy_new, R.string.avatar_joy_new_text};
            case JoybotTipList.PIECE: return new int[]{R.string.avatar_joy_piece, R.string.avatar_joy_piece_text};
            case JoybotTipList.FOURS: return new int[]{R.string.avatar_joy_fours, R.string.avatar_joy_fours_text};
            case JoybotTipList.COLOURS: return new int[]{R.string.avatar_joy_colours, R.string.avatar_joy_colours_text};
            case JoybotTipList.ALIVE: return new int[]{R.string.avatar_joy_alive, R.string.avatar_joy_alive_text};
            case JoybotTipList.BUILD: return new int[]{R.string.avatar_joy_build, R.string.avatar_joy_build_text};
            case JoybotTipList.CAST_FIRST: return new int[]{R.string.avatar_joy_cast_first, R.string.avatar_joy_talk_text};
            case JoybotTipList.TALK: return new int[]{R.string.avatar_joy_talk, R.string.avatar_joy_talk_text};
            case JoybotTipList.OBJECT: return new int[]{R.string.avatar_joy_object, R.string.avatar_joy_object_text};
            case JoybotTipList.CLOSE: return new int[]{R.string.avatar_joy_close, R.string.avatar_joy_close_text};
            case JoybotTipList.UPRIGHT: return new int[]{R.string.avatar_joy_upright, R.string.avatar_joy_upright_text};
            default: return new int[]{R.string.avatar_joy_everyone, R.string.avatar_joy_everyone_text};
        }
    }

    /** Where a tip takes you (the pilot's tip actions, on the phone's own controls). */
    static void act(Context c, Host host, String id) {
        SceneRoom sc = host.scenes();
        SceneUi ui = host.sceneUi();
        switch (id) {
            case JoybotTipList.NEW:
                View m = host.menuButton();
                if (m == null) host.openMenu();
                else nudge(m, host::openMenu);
                break;
            case JoybotTipList.PIECE:                                             // Arrange: tap a piece, the box moves, turns and resizes it
                host.selectStage(1);
                toast(c, R.string.avatar_joy_piece_toast);
                break;
            case JoybotTipList.FOURS:                                             // the stances are on the body's Arrange card
                host.selectStage(1);
                host.openPart(body(host));
                break;
            case JoybotTipList.COLOURS:                                           // the colour sets are on the body's Set up card
                host.selectStage(0);
                host.openPart(body(host));
                break;
            case JoybotTipList.ALIVE:
                host.selectStage(3);
                break;
            case JoybotTipList.BUILD:
                host.selectStage(0);
                break;
            case JoybotTipList.CAST_FIRST:
            case JoybotTipList.TALK:
                if (sc != null) sc.addCharacterSheet();
                break;
            case JoybotTipList.OBJECT:
                if (sc == null) break;
                if (sc.stage() != 0) sc.setStage(0);
                sc.pick("obj");
                break;
            case JoybotTipList.CLOSE: {                                           // Perform, the strip's Shots, a close-up on the one in hand
                if (sc == null || ui == null) break;
                sc.setStage(3);
                ui.prefs().setFrame(true);                                       // (a shot is a view through the frame)
                ui.prefs().setPart("sh", true);
                ui.prefsChanged();
                String who = sc.hand();
                if (who == null && !sc.scene().cast().isEmpty()) who = sc.scene().cast().get(0).optString("id");
                if (who != null) sc.goShot("close:" + who, 0.9);
                break;
            }
            case JoybotTipList.UPRIGHT:
                if (sc == null || ui == null) break;
                ui.prefs().emptyShape = JoybotTipList.uprightShape(sc.scene().shape());
                ui.prefs().setFrame(true);
                ui.prefsChanged();                                               // (the scene takes the shape: one step)
                break;
            default:                                                              // record everyone: Perform with the Character strip up
                if (sc == null || ui == null) break;
                sc.setStage(3);
                ui.prefs().setPart("ch", true);
                ui.prefsChanged();
                toast(c, R.string.avatar_joy_everyone_toast);
                break;
        }
    }

    private static String body(Host host) {
        String b = host.roleId("body");
        return b != null ? b : host.roleId("torso");
    }

    /**
     * The pilot's nudge (#bmenu.nudge, joynudge .5 s ease-in-out three times, a 2 px Avatar-violet ring), then {@code then} at
     * 1.5 s, as the pilot's tip opens the menu.
     */
    static void nudge(View v, Runnable then) {
        float dp = v.getResources().getDisplayMetrics().density;
        android.graphics.drawable.Drawable was = v.getForeground();
        GradientDrawable ring = new GradientDrawable();
        ring.setShape(GradientDrawable.OVAL);
        ring.setStroke(Math.max(1, Math.round(2 * dp)), Studio.ROOM_AVATAR);
        v.setForeground(ring);
        android.animation.ObjectAnimator a = android.animation.ObjectAnimator.ofPropertyValuesHolder(v,
                android.animation.PropertyValuesHolder.ofKeyframe(View.SCALE_X, android.animation.Keyframe.ofFloat(0, 1), android.animation.Keyframe.ofFloat(0.5f, JoybotTipList.NUDGE_SCALE), android.animation.Keyframe.ofFloat(1, 1)),
                android.animation.PropertyValuesHolder.ofKeyframe(View.SCALE_Y, android.animation.Keyframe.ofFloat(0, 1), android.animation.Keyframe.ofFloat(0.5f, JoybotTipList.NUDGE_SCALE), android.animation.Keyframe.ofFloat(1, 1)));
        a.setDuration(JoybotTipList.NUDGE_MS);
        a.setRepeatCount((int) JoybotTipList.NUDGE_TIMES - 1);
        a.setInterpolator(new android.view.animation.AccelerateDecelerateInterpolator());
        a.start();
        v.postDelayed(() -> {
            a.cancel();
            v.setScaleX(1);
            v.setScaleY(1);
            v.setForeground(was);
            then.run();
        }, JoybotTipList.NUDGE_OPEN_MS);
    }

    // ── the pieces ──

    /** A tip: the pilot's .joytips button (raised ground, 14 dp corners, bold 14 sp title over a dim 12.5 sp sentence). */
    private static View card(Context c, float dp, String title, String sentence, View.OnClickListener tap) {
        LinearLayout b = new LinearLayout(c);
        b.setOrientation(LinearLayout.VERTICAL);
        b.setPadding(px(dp, 12), px(dp, 10), px(dp, 12), px(dp, 10));
        GradientDrawable g = new GradientDrawable();
        g.setColor(Studio.RAISED);
        g.setCornerRadius(14 * dp);
        b.setBackground(new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(Studio.PRESSED), g, null));
        TextView t = RoomType.heading(text(c, title, 14, Studio.DRAWER_INK));
        b.addView(t);
        TextView s = RoomType.body(text(c, sentence, 12.5f, Studio.INK_DIM));
        s.setPadding(0, px(dp, 2), 0, 0);
        b.addView(s);
        b.setOnClickListener(tap);
        TooltipCompat.setTooltipText(b, title);
        b.setContentDescription(title + ". " + sentence);
        com.fadcam.ui.faditor.SheetKit.press(b);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = px(dp, 8);
        b.setLayoutParams(lp);
        return b;
    }

    private static void toast(Context c, int words) {
        com.fadcam.ui.dialogkit.JoyToast.makeText(c, words, Toast.LENGTH_SHORT).show();
    }

    private static TextView text(Context c, String s, float sp, int color) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        return t;
    }

    private static int px(float dp, float v) {
        return Math.round(v * dp);
    }
}
