package cc.joycreator.avatar.ui;

import android.app.Dialog;
import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.widget.TooltipCompat;

import com.fadcam.R;
import com.fadcam.ui.faditor.Studio;

import org.json.JSONObject;

import java.util.List;

/**
 * Joybot's sheet (checklist 7): his round button in the room opens the pilot's bottom sheet of tips, things to do from where
 * you are, each one tap that takes you there. The pilot's #sheet: "Joybot" with a close button, a raised card per tip (bold title,
 * dim sentence), a quiet note. His full chat stays one tap away: "Talk to Joybot" at the foot of the sheet opens it out of his
 * button, as before. The ground, blur, grab pill and rise are the Menu's ({@link RoomMenu}); which tips, in which order, is
 * {@link JoybotTipList}.
 */
public final class JoybotTips {
    private JoybotTips() {
    }

    /** What the tips reach in the room. */
    public interface Host {
        void openMenu();

        /** The menu button in the top bar (the "new character" tip nudges it before the menu opens). */
        View menuButton();

        void selectStage(int index);

        void openPart(String id);

        /** The id of the part with this role, or null. */
        String roleId(String role);

        /** Motion or Perform: the character is alive. */
        boolean live();

        /** Joybot's chat about this room, out of his button. */
        void openChat(View from);

        /** The scene in hand, or null on the empty scene. */
        SceneRoom scenes();

        SceneUi sceneUi();
    }

    public static void show(Context c, Host host, View orb) {
        float dp = c.getResources().getDisplayMetrics().density;
        Dialog d = new Dialog(c, android.R.style.Theme_Translucent_NoTitleBar);
        LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(px(dp, 16), 0, px(dp, 16), px(dp, 18));
        box.setBackground(RoomMenu.sheetGround(c, dp));
        SheetFrost.apply(c, box, dp);                                           // (checklist 19: frost where the window cannot blur)
        box.addView(com.fadcam.ui.faditor.SheetKit.grab(c));

        LinearLayout head = new LinearLayout(c);                                 // the pilot's sheet header: the title, then the X
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(0, px(dp, 4), 0, px(dp, 8));
        TextView title = RoomType.heading(text(c, c.getString(R.string.avatar_joy_title), 17, Studio.DRAWER_INK));
        head.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        head.addView(closeButton(c, dp, v -> d.dismiss()));
        box.addView(head);

        SceneRoom sc = host.scenes();
        boolean inScene = sc != null && sc.isOpen();
        List<JSONObject> cast = inScene ? sc.scene().cast() : null;
        List<String> ids = inScene ? JoybotTipList.scene(cast.size())
                : JoybotTipList.character(host.live(), host.roleId("body") != null || host.roleId("torso") != null);
        for (String id : ids) {
            int[] words = words(id);
            box.addView(card(c, dp, c.getString(words[0]), c.getString(words[1]), v -> {
                d.dismiss();
                act(c, host, id);
            }));
        }
        TextView note = RoomType.body(text(c, c.getString(R.string.avatar_joy_note), 12.5f, Studio.INK_FAINT));
        note.setPadding(0, px(dp, 6), 0, px(dp, 10));
        box.addView(note);
        box.addView(chatButton(c, dp, v -> {
            d.dismiss();
            host.openChat(orb);
        }));

        android.widget.ScrollView sheet = new android.widget.ScrollView(c);
        sheet.addView(box);
        d.setContentView(sheet);
        RoomAnim.sheetUp(sheet);                                                  // it rises from the bottom edge, as the Menu
        Window w = d.getWindow();
        if (w != null) {
            w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            w.setGravity(Gravity.BOTTOM);
            w.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            RoomMenu.blurBehind(w);
        }
        com.fadcam.ui.faditor.util.HoverLabels.watch(d);
        d.show();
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

    // ── the sheet's pieces ──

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

    /** "Talk to Joybot": his orb and the words, a raised pill; his chat opens out of his button in the top bar. */
    private static View chatButton(Context c, float dp, View.OnClickListener tap) {
        LinearLayout b = new LinearLayout(c);
        b.setGravity(Gravity.CENTER_VERTICAL);
        b.setPadding(px(dp, 6), px(dp, 6), px(dp, 16), px(dp, 6));
        GradientDrawable g = new GradientDrawable();
        g.setColor(Studio.RAISED);
        g.setCornerRadius(22 * dp);
        b.setBackground(new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(Studio.PRESSED), g, null));
        android.widget.ImageView orb = new android.widget.ImageView(c);
        orb.setImageResource(R.drawable.joybot_neutral);
        orb.setBackgroundResource(R.drawable.joybot_orb);
        orb.setImageTintList(android.content.res.ColorStateList.valueOf(Studio.INK));
        orb.setPadding(px(dp, 3), px(dp, 3), px(dp, 3), px(dp, 3));
        b.addView(orb, new LinearLayout.LayoutParams(px(dp, 32), px(dp, 32)));
        TextView t = RoomType.control(text(c, c.getString(R.string.avatar_joy_chat), 14, Studio.DRAWER_INK));
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tl.leftMargin = px(dp, 10);
        b.addView(t, tl);
        b.setOnClickListener(tap);
        String hover = c.getString(R.string.avatar_hover_joy_chat);
        TooltipCompat.setTooltipText(b, hover);
        b.setContentDescription(hover);
        com.fadcam.ui.faditor.SheetKit.press(b);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.gravity = Gravity.START;
        b.setLayoutParams(lp);
        return b;
    }

    /** The header's X (44 dp round, the drawer's dim ink), as the Menu's. */
    private static View closeButton(Context c, float dp, View.OnClickListener tap) {
        TextView t = new TextView(c);
        t.setTypeface(com.fadcam.ui.faditor.SheetKit.icons(c));
        t.setText("close");
        t.setTextSize(20);
        t.setTextColor(Studio.DRAWER_DIM);
        t.setGravity(Gravity.CENTER);
        t.setIncludeFontPadding(false);
        android.util.TypedValue tv = new android.util.TypedValue();
        if (c.getTheme().resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, tv, true)) t.setBackgroundResource(tv.resourceId);
        t.setOnClickListener(tap);
        String hover = c.getString(R.string.avatar_hover_joy_close);
        TooltipCompat.setTooltipText(t, hover);
        t.setContentDescription(hover);
        t.setLayoutParams(new LinearLayout.LayoutParams(px(dp, 44), px(dp, 44)));
        return t;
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
