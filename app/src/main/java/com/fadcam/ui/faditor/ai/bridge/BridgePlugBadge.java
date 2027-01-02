package com.fadcam.ui.faditor.ai.bridge;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.view.MotionEvent;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.widget.TooltipCompat;
import androidx.core.view.ViewCompat;

import com.fadcam.R;
import com.fadcam.ui.faditor.Studio;
import com.fadcam.ui.joybot.JoybotRecords;
import com.fadcam.ui.faditor.StudioDialog;
import com.fadcam.ui.faditor.ai.joybot.IdeaEngine;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.WeakHashMap;
import com.fadcam.ui.dialogkit.DialogKind;

/**
 * The plug on Joybot's orb while a computer is connected through the bridge (BOT6-e, owner's pick A5,
 * 12-10: a badge on the orb rather than a green bar over the chat).
 *
 * <p>Every room marks its orb with {@code JoybotOpen.markButton}, which hands it here, so every orb wears the
 * plug. It is drawn in the view's overlay (no layout change, nothing for the room to do): a small disc in the
 * Studio gradient at the orb's upper right, ringed in the ground, the plug cut out of it. A tap on the plug
 * (not the rest of the orb, which still opens his chat) asks who is connected and offers Stop, the pairing
 * screen, or keep it on; screen readers get the same as an action on the orb, and the orb's hover label says
 * the plug is there.</p>
 */
public final class BridgePlugBadge {
    private BridgePlugBadge() { }

    /** The disc across, as drawn; the touch target round it. */
    private static final float DISC_DP = 15f;
    private static final float RING_DP = 1.5f;
    private static final float TOUCH_DP = 24f;

    private static final WeakHashMap<View, Badge> ORBS = new WeakHashMap<>();

    /** Give {@code orb} the plug (shown only while a computer is connected). Main thread; safe to call again. */
    public static void attach(@Nullable View orb) {
        if (orb == null || ORBS.containsKey(orb)) return;
        Badge b = new Badge(orb);
        ORBS.put(orb, b);
        b.show(BridgeService.state());
    }

    /** The bridge changed: every orb shows or hides its plug. Main thread (BridgeService tells on it). */
    static void refreshAll(@NonNull BridgeService.State s) {
        for (Badge b : new ArrayList<>(ORBS.values())) b.show(s);
    }

    /** One orb's plug. Holds the orb weakly: the map's value must not keep its key alive. */
    private static final class Badge extends Drawable {
        private final WeakReference<View> orb;
        private final float density;
        private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint disc = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint cut = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        private boolean shown;
        private boolean grabbed;
        @Nullable private String who;
        @Nullable private CharSequence plainDescription;
        @Nullable private CharSequence plainTooltip;
        private int actionId = View.NO_ID;

        @SuppressLint("ClickableViewAccessibility")
        Badge(@NonNull View v) {
            orb = new WeakReference<>(v);
            density = v.getResources().getDisplayMetrics().density;
            ring.setColor(BridgePairViews.GROUND);
            cut.setColor(Studio.ON_GO);
            v.getOverlay().add(this);
            setBounds(0, 0, v.getWidth(), v.getHeight());
            v.addOnLayoutChangeListener((x, l, t, rt, b, ol, ot, or, ob) -> setBounds(0, 0, rt - l, b - t));
            // Returns false for everything off the plug, so the orb's own tap, long press and press look still work.
            v.setOnTouchListener((x, e) -> touch(x, e));
        }

        void show(@NonNull BridgeService.State s) {
            View v = orb.get();
            if (v == null) return;
            boolean now = s.on && s.connectedTo != null;
            String name = now ? s.connectedTo : null;
            if (now == shown && (name == null ? who == null : name.equals(who))) return;
            if (now && !shown) {
                plainDescription = v.getContentDescription();
                plainTooltip = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O ? v.getTooltipText() : plainDescription;
            }
            shown = now;
            who = name;
            if (actionId != View.NO_ID) {
                ViewCompat.removeAccessibilityAction(v, actionId);
                actionId = View.NO_ID;
            }
            if (now) {
                String plug = v.getContext().getString(R.string.bridge_badge_hover, name);
                v.setContentDescription(join(plainDescription, plug));
                TooltipCompat.setTooltipText(v, join(plainTooltip, plug));
                actionId = ViewCompat.addAccessibilityAction(v, v.getContext().getString(R.string.bridge_badge_action),
                        (view, args) -> { offerStop(view); return true; });
            } else {
                v.setContentDescription(plainDescription);
                TooltipCompat.setTooltipText(v, plainTooltip);
            }
            invalidateSelf();
            v.invalidate();
        }

        private boolean touch(@NonNull View v, @NonNull MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    grabbed = shown && !JoybotRecords.covers(v) && onPlug(v, e.getX(), e.getY());
                    return grabbed;
                case MotionEvent.ACTION_MOVE:
                    return grabbed;
                case MotionEvent.ACTION_UP:
                    if (!grabbed) return false;
                    grabbed = false;
                    if (onPlug(v, e.getX(), e.getY())) offerStop(v);
                    return true;
                case MotionEvent.ACTION_CANCEL:
                    boolean was = grabbed;
                    grabbed = false;
                    return was;
                default:
                    return grabbed;
            }
        }

        /** Within the touch square round the disc. */
        private boolean onPlug(@NonNull View v, float x, float y) {
            float[] c = centre(v.getWidth(), v.getHeight());
            float half = TOUCH_DP * density / 2f;
            return Math.abs(x - c[0]) <= half && Math.abs(y - c[1]) <= half;
        }

        /** Who is connected, and Stop. */
        private void offerStop(@NonNull View v) {
            Context c = v.getContext();
            Activity a = activity(c);
            if (a == null || a.isFinishing()) return;
            String name = who == null ? "Your computer" : who;
            StudioDialog.builder(a).kind(DialogKind.FORK)
                    .setTitle(a.getString(R.string.bridge_badge_title, name))
                    .setMessage(a.getString(R.string.bridge_badge_message, name))
                    .setPositiveButton(R.string.bridge_badge_stop, (d, w) -> BridgeService.stop(a))
                    .setNeutralButton(R.string.bridge_badge_screen,
                            (d, w) -> a.startActivity(BridgeActivity.intent(a, null, IdeaEngine.Room.LOBBY)))
                    .setNegativeButton(R.string.bridge_badge_keep, null)
                    .show();
        }

        /** The disc's centre: on the orb's round edge at its upper right, kept inside the view so nothing clips it. */
        @NonNull
        private float[] centre(int w, int h) {
            float rad = DISC_DP * density / 2f;
            float half = Math.min(w, h) / 2f;
            float cx = w / 2f + half * 0.7071f, cy = h / 2f - half * 0.7071f;
            return new float[]{Math.min(cx, w - rad), Math.max(cy, rad)};
        }

        @Override
        public void draw(@NonNull Canvas canvas) {
            View v = orb.get();
            if (!shown || v != null && JoybotRecords.covers(v)) return;      // a recording comes before it
            Rect b = getBounds();
            if (b.width() <= 0 || b.height() <= 0) return;
            float[] c = centre(b.width(), b.height());
            float cx = b.left + c[0], cy = b.top + c[1];
            float rad = DISC_DP * density / 2f;
            float in = rad - RING_DP * density;
            canvas.drawCircle(cx, cy, rad, ring);
            disc.setShader(new LinearGradient(cx - in, cy - in, cx + in, cy + in, Studio.GO, Studio.GO_END, Shader.TileMode.CLAMP));
            canvas.drawCircle(cx, cy, in, disc);
            // The plug, cut out of the disc in the ground: two prongs, the body, the cord.
            float s = in;
            r.set(cx - 0.34f * s, cy - 0.64f * s, cx - 0.16f * s, cy - 0.20f * s);
            canvas.drawRoundRect(r, 0.06f * s, 0.06f * s, cut);
            r.set(cx + 0.16f * s, cy - 0.64f * s, cx + 0.34f * s, cy - 0.20f * s);
            canvas.drawRoundRect(r, 0.06f * s, 0.06f * s, cut);
            r.set(cx - 0.46f * s, cy - 0.26f * s, cx + 0.46f * s, cy + 0.22f * s);
            canvas.drawRoundRect(r, 0.16f * s, 0.16f * s, cut);
            r.set(cx - 0.09f * s, cy + 0.12f * s, cx + 0.09f * s, cy + 0.66f * s);
            canvas.drawRect(r, cut);
        }

        @Override public void setAlpha(int alpha) { }
        @Override public void setColorFilter(@Nullable ColorFilter cf) { }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }

        @Nullable
        private static CharSequence join(@Nullable CharSequence plain, @NonNull String plug) {
            return plain == null || plain.length() == 0 ? plug : plain + ". " + plug;
        }

        @Nullable
        private static Activity activity(@Nullable Context c) {
            while (c instanceof ContextWrapper) {
                if (c instanceof Activity) return (Activity) c;
                c = ((ContextWrapper) c).getBaseContext();
            }
            return null;
        }
    }
}
