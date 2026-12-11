package com.fadcam.ui.nav;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.appcompat.widget.TooltipCompat;
import androidx.core.content.res.ResourcesCompat;
import androidx.fragment.app.Fragment;

import com.fadcam.ui.faditor.util.GlyphArt;
import com.fadcam.R;
import com.fadcam.ui.faditor.Studio;
import com.fadcam.ui.faditor.tools.DrawerFill;
import com.fadcam.ui.motion.Motion;
import com.fadcam.ui.type.Type;

import java.util.ArrayList;
import java.util.List;

/**
 * HOLD-TO-FAN on the lobby's floor words (NAV_SPEC P4). A tap still goes where the word always
 * went. Hold it and its children arc out above the thumb; slide onto one and let go to open it,
 * let go anywhere else (or back on the word) and nothing happens. Tap is the daily route, hold
 * the rare one, so going deeper never costs the everyday tap anything.
 *
 * <p>The children are NAV_SPEC §5's homes for each word: Detect fans Smart Detection, the Story
 * Board and Motion Lab; Remote fans its camera settings, the Remote screen and Capture; Bits fans
 * the gadgets; Packs fans the Library's supplies, sheets and characters; Setup fans its groups.
 * The one you would want most sits in the middle, nearest the thumb's straight-up reach.</p>
 *
 * <p>Where the children sit and which one the finger is over is {@link FanGeometry} (host-tested);
 * this class draws them and follows the finger. Motion tokens: the press sinks in 140ms, the fan
 * and each change of the lit child take 170ms.</p>
 */
public final class FloorFan {

    /** One child: a short label under its disc, a hover label, a glyph (or a room's art), and where it goes. */
    static final class Child {
        @StringRes final int label, hover;
        final String glyph;
        /** ICON-a: a child that IS a room, or a room's settings, wears that room's art; 0 keeps the glyph. */
        @DrawableRes final int art;
        final NavTarget target;

        Child(@StringRes int label, @StringRes int hover, String glyph, NavTarget target) {
            this(label, hover, glyph, 0, target);
        }

        Child(@StringRes int label, @StringRes int hover, String glyph, @DrawableRes int art, NavTarget target) {
            this.label = label;
            this.hover = hover;
            this.glyph = glyph;
            this.art = art;
            this.target = target;
        }
    }

    /** The children of the floor word with launch key {@code key}, left to right; empty for an unknown word. */
    @NonNull
    static List<Child> children(@NonNull String key) {
        List<Child> c = new ArrayList<>();
        switch (key) {
            case "floor_detect":
                c.add(new Child(R.string.nav_fan_detection, R.string.nav_fan_hover_detection, "psychology", NavTarget.setting("SMART_DETECTION")));
                c.add(new Child(R.string.nav_fan_story, R.string.nav_fan_hover_story, "travel_explore", NavTarget.tab(5)));
                c.add(new Child(R.string.nav_fan_motion, R.string.nav_fan_hover_motion, "motion_photos_on", NavTarget.setting("MOTION_LAB")));
                break;
            case "floor_remote":
                c.add(new Child(R.string.nav_fan_camera, R.string.nav_fan_hover_camera, "videocam", NavTarget.setting("CAMERA_VIDEO")));
                c.add(new Child(R.string.nav_fan_remote, R.string.nav_fan_hover_remote, "cast", NavTarget.tab(2)));
                c.add(new Child(R.string.nav_fan_record, R.string.nav_fan_hover_record, "fiber_manual_record", com.fadcam.studiokit.R.drawable.ic_room_capture, NavTarget.tab(0)));
                break;
            case "floor_bits":
                c.add(new Child(R.string.nav_fan_qr, R.string.nav_fan_hover_qr, "qr_code_scanner", NavTarget.setting("QR_SCANNER")));
                c.add(new Child(R.string.nav_fan_torch, R.string.nav_fan_hover_torch, "flashlight_on", NavTarget.setting("TORCH")));
                c.add(new Child(R.string.nav_fan_shortcuts, R.string.nav_fan_hover_shortcuts, "shortcut", NavTarget.setting("SHORTCUTS")));
                break;
            case "floor_packs":
                c.add(new Child(R.string.nav_fan_sheets, R.string.nav_fan_hover_sheets, "grid_view", com.fadcam.studiokit.R.drawable.ic_room_spritelab, NavTarget.library("SPRITE_SHEETS")));
                c.add(new Child(R.string.nav_fan_supplies, R.string.nav_fan_hover_supplies, "inventory_2", NavTarget.library("SUPPLIES")));
                c.add(new Child(R.string.nav_fan_characters, R.string.nav_fan_hover_characters, "face", com.fadcam.studiokit.R.drawable.ic_room_avatar, NavTarget.library("AVATARS")));
                break;
            case "floor_setup":
                c.add(new Child(R.string.nav_fan_recording, R.string.nav_fan_hover_recording, "videocam", com.fadcam.studiokit.R.drawable.ic_room_capture, NavTarget.settingsAt("CAMERA_VIDEO")));
                c.add(new Child(R.string.nav_fan_studio, R.string.nav_fan_hover_studio, "movie_edit", com.fadcam.studiokit.R.drawable.ic_room_studio, NavTarget.settingsAt("EDITOR")));
                c.add(new Child(R.string.nav_fan_look, R.string.nav_fan_hover_look, "palette", NavTarget.settingsAt("APPEARANCE")));
                c.add(new Child(R.string.nav_fan_folder, R.string.nav_fan_hover_folder, "folder", NavTarget.settingsAt("JOY_FOLDER")));
                break;
            default:
                break;
        }
        return c;
    }

    private FloorFan() {}

    /**
     * Give a floor word its fan. Replaces the word's press feel (the same 3% sink, 140ms) with one
     * that also follows a hold; its tap and its hover label are untouched.
     */
    @SuppressLint("ClickableViewAccessibility")
    public static void attach(@NonNull View cell, @NonNull String key, @NonNull Fragment host,
                              @NonNull NavRouter.Rooms rooms) {
        List<Child> all = children(key);
        List<Child> kids = new ArrayList<>();
        for (Child ch : all) if (NavRouter.available(cell.getContext(), ch.target)) kids.add(ch);
        if (kids.isEmpty()) return;
        Holder h = new Holder(cell, kids, host, rooms);
        cell.setOnTouchListener(h);
        // Handling the long press ourselves also keeps the system from showing the hover label on a
        // hold; a stylus or mouse hovering still shows it.
        cell.setOnLongClickListener(h);
    }

    /** One word's touch: the press feel, the hold, and the finger while the fan is out. */
    private static final class Holder implements View.OnTouchListener, View.OnLongClickListener {
        final View cell;
        final List<Child> kids;
        final Fragment host;
        final NavRouter.Rooms rooms;
        float downX, downY;
        @Nullable Layer layer;

        Holder(View cell, List<Child> kids, Fragment host, NavRouter.Rooms rooms) {
            this.cell = cell;
            this.kids = kids;
            this.host = host;
            this.rooms = rooms;
        }

        @Override
        public boolean onTouch(View v, MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downX = e.getRawX();
                    downY = e.getRawY();
                    sink(v, true);
                    break;
                case MotionEvent.ACTION_MOVE:
                    if (layer != null) layer.track(e.getRawX(), e.getRawY());
                    break;
                case MotionEvent.ACTION_UP:
                    sink(v, false);
                    if (layer != null) { layer.release(e.getRawX(), e.getRawY()); layer = null; }
                    break;
                case MotionEvent.ACTION_CANCEL:
                    sink(v, false);
                    if (layer != null) { layer.close(-1); layer = null; }
                    break;
                default:
                    break;
            }
            return false;   // never consume: the word's own tap still fires on a plain tap
        }

        @Override
        public boolean onLongClick(View v) {
            if (layer != null || host.getActivity() == null) return true;
            ViewGroup content = host.getActivity().findViewById(android.R.id.content);
            if (content == null) return false;
            layer = new Layer(content, kids, host, rooms, cell);
            layer.open(downX, downY);
            if (v.getParent() != null) v.getParent().requestDisallowInterceptTouchEvent(true);
            return true;
        }

        private void sink(View v, boolean down) {
            if (Motion.reduced(v.getContext())) {
                v.animate().alpha(down ? 0.72f : 1f).setDuration(Motion.PRESS).setInterpolator(Motion.EASE_OUT).start();
            } else {
                float s = down ? Motion.PRESS_SCALE : 1f;
                v.animate().scaleX(s).scaleY(s).setDuration(Motion.PRESS).setInterpolator(Motion.EASE_OUT).start();
            }
        }
    }

    /** The fan itself: a see-through scrim over the screen and the children on their arc. */
    private static final class Layer {
        final ViewGroup content;
        final List<Child> kids;
        final Fragment host;
        final NavRouter.Rooms rooms;
        final View cell;
        final Context c;
        final float d;
        final FrameLayout root;
        final List<LinearLayout> views = new ArrayList<>();
        final List<TextView> discs = new ArrayList<>();
        final List<TextView> labels = new ArrayList<>();
        float[] centres;
        float ax, ay;
        int originX, originY;
        int lit = -1;

        Layer(ViewGroup content, List<Child> kids, Fragment host, NavRouter.Rooms rooms, View cell) {
            this.content = content;
            this.kids = kids;
            this.host = host;
            this.rooms = rooms;
            this.cell = cell;
            this.c = content.getContext();
            this.d = c.getResources().getDisplayMetrics().density;
            this.root = new FrameLayout(c);
        }

        int dp(float v) { return Math.round(v * d); }

        void open(float rawX, float rawY) {
            int[] at = new int[2];
            content.getLocationOnScreen(at);
            originX = at[0];
            originY = at[1];
            ax = rawX - originX;
            ay = rawY - originY;
            centres = FanGeometry.layout(kids.size(), ax, ay, content.getWidth(), content.getHeight(), d);

            // The same see-through fill as every drawer; Frost blurs the lobby under it, never a solid fill.
            View scrim = new View(c);
            scrim.setBackgroundColor(DrawerFill.fill(c));
            root.addView(scrim, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            Typeface icons = ResourcesCompat.getFont(c, R.font.materialicons);
            boolean still = Motion.reduced(c);
            for (int i = 0; i < kids.size(); i++) {
                Child k = kids.get(i);
                LinearLayout item = new LinearLayout(c);
                item.setOrientation(LinearLayout.VERTICAL);
                item.setGravity(Gravity.CENTER_HORIZONTAL);
                TextView disc = new TextView(c);
                disc.setTypeface(icons);
                disc.setGravity(Gravity.CENTER);
                disc.setTextSize(TypedValue.COMPLEX_UNIT_SP, 19f);
                GlyphArt.show(disc, k.art, k.glyph);
                disc.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                item.addView(disc, new LinearLayout.LayoutParams(dp(40), dp(40)));
                TextView label = new TextView(c);
                label.setText(k.label);
                label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
                Type.display(label, Type.SEMIBOLD);
                label.setGravity(Gravity.CENTER);
                label.setSingleLine(true);
                label.setEllipsize(TextUtils.TruncateAt.END);
                LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT);
                llp.topMargin = dp(4);
                item.addView(label, llp);
                String hover = c.getString(k.hover);
                item.setContentDescription(c.getString(k.label) + ". " + hover);
                TooltipCompat.setTooltipText(item, hover);
                int w = dp(FanGeometry.ITEM_W_DP), h = dp(FanGeometry.ITEM_H_DP);
                FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(w, h);
                lp.leftMargin = Math.round(centres[2 * i] - w / 2f);
                lp.topMargin = Math.round(centres[2 * i + 1] - h / 2f);
                root.addView(item, lp);
                views.add(item);
                discs.add(disc);
                labels.add(label);
                paint(i, false);

                // Out from under the thumb along its own line (swap, 170ms), each a beat after the last.
                item.setAlpha(0f);
                if (!still) {
                    item.setTranslationX(ax - centres[2 * i]);
                    item.setTranslationY(ay - centres[2 * i + 1]);
                    item.setScaleX(0.6f);
                    item.setScaleY(0.6f);
                }
                item.animate().alpha(1f).translationX(0f).translationY(0f).scaleX(1f).scaleY(1f)
                        .setStartDelay(i * 20L).setDuration(Motion.SWAP).setInterpolator(Motion.EASE_OUT).start();
            }
            scrim.setAlpha(0f);
            scrim.animate().alpha(1f).setDuration(Motion.SWAP).setInterpolator(Motion.EASE_OUT).start();
            content.addView(root, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            frost(true);
            cell.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        }

        /** The finger moved: light the child under it. */
        void track(float rawX, float rawY) {
            int i = FanGeometry.hit(centres, ax, ay, rawX - originX, rawY - originY, d);
            if (i == lit) return;
            if (lit >= 0) paint(lit, false);
            lit = i;
            if (lit >= 0) {
                paint(lit, true);
                cell.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            }
        }

        void release(float rawX, float rawY) {
            close(FanGeometry.hit(centres, ax, ay, rawX - originX, rawY - originY, d));
        }

        /** Take the fan away; open child {@code pick} if it is one. */
        void close(int pick) {
            frost(false);
            root.animate().alpha(0f).setDuration(Motion.PRESS).setInterpolator(Motion.EASE_OUT)
                    .withEndAction(() -> content.removeView(root)).start();
            if (pick >= 0 && pick < kids.size()) {
                NavTarget t = kids.get(pick).target;
                content.post(() -> NavRouter.go(host, rooms, t));
            }
        }

        /** Lit = ON: a solid cyan disc with the glyph punched out. Otherwise a quiet see-through disc. */
        void paint(int i, boolean on) {
            GradientDrawable bg = new GradientDrawable();
            bg.setShape(GradientDrawable.OVAL);
            if (on) {
                bg.setColor(Studio.ARMED);
            } else {
                bg.setColor(Studio.alpha(Studio.RAISED, 0xE6));
                bg.setStroke(Math.max(1, dp(1)), Studio.LINE);
            }
            TextView disc = discs.get(i);
            disc.setBackground(bg);
            disc.setTextColor(on ? Studio.GROUND : Studio.DRAWER_INK);
            GlyphArt.retint(disc);
            labels.get(i).setTextColor(on ? Studio.DRAWER_INK : Studio.DRAWER_DIM);
            float s = on ? 1.08f : 1f;
            disc.animate().scaleX(s).scaleY(s).setDuration(Motion.SWAP).setInterpolator(Motion.EASE_OUT).start();
        }

        private void frost(boolean on) {
            if (Build.VERSION.SDK_INT < 31 || !DrawerFill.frostOn(c)) return;
            View lobby = host.getView();
            if (lobby == null) return;
            lobby.setRenderEffect(on ? android.graphics.RenderEffect.createBlurEffect(dp(12), dp(12),
                    android.graphics.Shader.TileMode.CLAMP) : null);
        }
    }
}
