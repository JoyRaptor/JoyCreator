package com.fadcam.ui.player;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.core.content.res.ResourcesCompat;

import com.fadcam.R;
import com.fadcam.ui.player.edit.QuickEdit;
import com.fadcam.ui.player.edit.QuickEditRunner;
import com.fadcam.ui.player.edit.QuickEdits;

import java.util.HashMap;

/**
 * The player's strip of quick-edit buttons (PTK-1, owner 12-17: "each one is a button in the player"), behind the
 * scissors button, which shows once the person asks Joybot for it (owner's pick 12-29: editing is with Joybot). A one-tap tool makes its copy at once; a tool with a value opens Joybot's chat with
 * its slider. Every button has a hover label; the scissors are solid cyan with the icon cut out while the strip shows.
 */
final class PlayerEditStrip {

    private final PlayerActivity a;
    private final TextView toggle;
    private final HorizontalScrollView scroll;
    private final LinearLayout row;
    private boolean open;
    private boolean builtForPicture, builtForSound;
    private boolean built;

    PlayerEditStrip(@NonNull PlayerActivity a) {
        this.a = a;
        toggle = a.findViewById(R.id.player_edit);
        scroll = a.findViewById(R.id.player_tools_scroll);
        row = a.findViewById(R.id.player_tools);
        PlayerActivity.label(toggle, a.getString(R.string.ptk_tools_button));
        toggle.setOnClickListener(v -> show(!open));
        paint();
    }

    boolean isOpen() { return open; }

    /** The scissors on the player, or only with Joybot. */
    void offer(boolean on) {
        toggle.setVisibility(on ? View.VISIBLE : View.GONE);
        if (!on && open) show(false);
    }

    void show(boolean on) {
        open = on;
        if (on) build(!a.item.isAudio());
        scroll.setVisibility(on ? View.VISIBLE : View.GONE);
        paint();
    }

    /** The file changed (a new copy is playing) or its sound was found: its tools, sound or picture, follow. */
    void refresh() {
        if (built && (builtForPicture != !a.item.isAudio() || builtForSound != a.hasSound())) { built = false; if (open) build(!a.item.isAudio()); }
    }

    private void paint() {
        int cyan = ContextCompat.getColor(a, R.color.s_armed), ground = ContextCompat.getColor(a, R.color.s_ground);
        if (open) {
            GradientDrawable on = new GradientDrawable();
            on.setShape(GradientDrawable.OVAL);
            on.setColor(cyan);
            toggle.setBackground(on);
            toggle.setTextColor(ground);                 // the icon punched out of the cyan
        } else {
            toggle.setBackground(null);
            toggle.setTextColor(ContextCompat.getColor(a, R.color.s_ink));
        }
        toggle.setContentDescription(a.getString(open ? R.string.ptk_tools_hide : R.string.ptk_tools_button));
        androidx.appcompat.widget.TooltipCompat.setTooltipText(toggle, toggle.getContentDescription());
    }

    private void build(boolean picture) {
        boolean sound = a.hasSound();
        if (built && builtForPicture == picture && builtForSound == sound) return;
        row.removeAllViews();
        for (QuickEdit e : QuickEdits.forFile(picture, sound)) row.addView(button(e));
        if (picture) {
            // LIB-m's keepers (a picture or the sound out of the video, beside it), hosted here so the player keeps one
            // row of tools; JPG and MP3 are a word to Joybot ("save the sound as MP3")
            row.addView(pill("photo_camera", a.getString(R.string.keep_save_frame),
                    a.getString(R.string.keep_save_frame_png), false, v -> keep(true)));
            if (sound) row.addView(pill("music_note", a.getString(R.string.keep_save_sound),
                    a.getString(R.string.keep_save_sound_m4a), false, v -> keep(false)));
        }
        built = true;
        builtForPicture = picture;
        builtForSound = sound;
    }

    private View button(@NonNull QuickEdit e) {
        return pill(e.icon, e.label, e.label + " — " + e.hint, QuickEdits.CUT_AFTER.equals(e.id), v -> tap(e));
    }

    private View pill(@NonNull String iconName, @NonNull String label, @NonNull String hint, boolean mirror,
                      @NonNull View.OnClickListener click) {
        Context c = a;
        float dp = c.getResources().getDisplayMetrics().density;
        LinearLayout b = new LinearLayout(c);
        b.setOrientation(LinearLayout.HORIZONTAL);
        b.setGravity(Gravity.CENTER_VERTICAL);
        int ph = Math.round(12 * dp), pv = Math.round(7 * dp);
        b.setPadding(ph, pv, ph, pv);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xB3111114);
        bg.setCornerRadius(18 * dp);
        bg.setStroke(Math.max(1, Math.round(dp)), ContextCompat.getColor(c, R.color.s_raised));
        b.setBackground(bg);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMarginEnd(Math.round(8 * dp));
        b.setLayoutParams(lp);

        TextView icon = new TextView(c);
        Typeface icons = ResourcesCompat.getFont(c, R.font.materialicons);
        icon.setTypeface(icons);
        icon.setText(iconName);
        icon.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        icon.setTextColor(ContextCompat.getColor(c, R.color.s_ink));
        if (mirror) icon.setScaleX(-1f);    // the two flags face each other
        icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        b.addView(icon);

        TextView words = new TextView(c);
        words.setText(label);
        words.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        words.setTextColor(ContextCompat.getColor(c, R.color.s_ink));
        Typeface body = ResourcesCompat.getFont(c, R.font.joy_body);
        if (body != null) words.setTypeface(body);
        words.setPadding(Math.round(6 * dp), 0, 0, 0);
        words.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        b.addView(words);

        PlayerActivity.label(b, hint);
        b.setOnClickListener(click);
        return b;
    }

    /** Save this frame (PNG) or the sound (M4A) beside the video; the undo puts it in Recently deleted. */
    void keep(boolean frame) {
        PlayerHands.Video v = PlayerHands.open();
        if (v == null) return;
        PlayerHands.Then then = r -> {
            if (r.undo != null) PlayerHands.remember(r.undo);
            a.say(r.said, 3000L);
        };
        if (frame) v.saveFrame(com.fadcam.ui.library.VideoKeep.Picture.PNG, then);
        else { a.say(a.getString(R.string.keep_sound_working), 1500L); v.saveSound(com.fadcam.ui.library.VideoKeep.Sound.M4A, then); }
    }

    private void tap(@NonNull QuickEdit e) {
        if (QuickEditRunner.busy()) { a.say(a.getString(R.string.ptk_still_working), 1600L); return; }
        if (e.asks() && !e.atPlayhead()) {
            // its slider shows in Joybot's chat; the chat goes see-through while you drag it
            PlayerHands.followUp(PlayerHands.FollowUp.slider(e.id));
            a.openJoybot();
            return;
        }
        PlayerHands.Video v = PlayerHands.open();
        if (v == null) return;
        v.quickEdit(e, new HashMap<>(), new HashMap<>(), r -> {
            if (r.undo != null) PlayerHands.remember(r.undo);
            a.say(r.said, 3500L);
            // after a few edits Joybot asks about tidying the copies: he opens to ask
            PlayerHands.FollowUp f = PlayerHands.takeFollowUp();
            if (f != null) {
                PlayerHands.followUp(f);
                a.openJoybot();
            }
        });
    }
}
