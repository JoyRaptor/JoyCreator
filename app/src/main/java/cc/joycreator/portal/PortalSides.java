package cc.joycreator.portal;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.appcompat.widget.TooltipCompat;
import androidx.core.content.ContextCompat;

import com.fadcam.R;

/**
 * The live screen on its side: everything stands beside the picture, on the wall, and nothing lies over it (the owner, 2027-01-01).
 * On the one side, from the top: Joybot, the ear with how loud it is, touch or touchpad, and at the bottom the keys. On the other:
 * Back and the name, and three places of one's own. Left-handed, the two change sides. No backing and no cards.
 */
@SuppressLint("ViewConstructor")
final class PortalSides extends FrameLayout {

    interface Act {
        void back();

        void name(View from);

        void joybot(View from);

        void ear();

        void glass();

        void keys();

        /** One of the three places was tapped, or held to choose what it does. */
        void zone(int place);

        void choose(int place);

        /** A finger is on them. */
        void touched();
    }

    final TextView name;
    final PortalWedge wedge;
    final Sign ear, glass, joybot;
    private final Act act;
    private final LinearLayout signs, places;
    private final Zone[] zones = new Zone[3];
    private final View slow;
    private final PortalGlow glow = new PortalGlow(this);
    private boolean shown = true, keys;

    PortalSides(Context c, PortalVolume.Ear hears, Act act) {
        super(c);
        this.act = act;
        signs = column(c);
        places = column(c);

        joybot = sign(signs, R.drawable.joybot_neutral, R.string.portal_side_joybot, act::joybot);
        joybot.small(28);
        wedge = new PortalWedge(c, hears);
        LinearLayout.LayoutParams w = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1);
        signs.addView(wedge, w);
        ear = sign(signs, R.drawable.ic_portal_ear_off, R.string.portal_live_sound_off, v -> act.ear());
        wedge.on(ear);
        if (!wedge.works()) wedge.setVisibility(INVISIBLE);
        glass = sign(signs, R.drawable.ic_portal_touch, R.string.portal_omni_touch, v -> act.glass());
        sign(signs, R.drawable.ic_portal_keys, R.string.portal_side_keys, v -> act.keys());

        sign(places, R.drawable.ic_portal_back, R.string.portal_live_back, v -> act.back());
        name = new Name(c);
        name.setTypeface(PortalSkin.archivo(c));
        name.setTextColor(PortalSkin.INK);
        name.setGravity(Gravity.CENTER_HORIZONTAL | Gravity.TOP);
        name.setMinHeight(dp(44));
        name.setShadowLayer(dp(3), 0, 0, Color.BLACK);
        name.setOnClickListener(act::name);
        places.addView(name, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        slow = new Slow(c);
        slow.setContentDescription(c.getString(R.string.portal_live_slow));
        slow.setVisibility(GONE);
        places.addView(slow, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(20)));
        room(places, 1);
        for (int i = 0; i < 3; i++) {
            int at = i;
            zones[i] = new Zone(c);
            zones[i].setOnClickListener(v -> {
                v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                act.zone(at);
                zones[at].tell(1400);
            });
            zones[i].setOnLongClickListener(v -> {
                act.choose(at);
                return true;
            });
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 3.4f);
            places.addView(zones[i], p);
        }
        lefty(false);
    }

    private static LinearLayout column(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setGravity(Gravity.CENTER_HORIZONTAL);
        l.setPadding(0, PortalSkin.dp(c, 4), 0, PortalSkin.dp(c, 6));
        return l;
    }

    private static void room(LinearLayout in, float share) {
        in.addView(new android.widget.Space(in.getContext()), new LinearLayout.LayoutParams(1, 0, share));
    }

    private int dp(int n) {
        return PortalSkin.dp(getContext(), n);
    }

    private Sign sign(LinearLayout in, int picture, int words, OnClickListener does) {
        Sign s = new Sign(getContext());
        s.says(picture, words);
        s.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
            glow.flash(v);
            does.onClick(v);
        });
        in.addView(s, new LinearLayout.LayoutParams(dp(48), dp(48)));
        return s;
    }

    /** All of it the other way round. */
    void lefty(boolean on) {
        int wide = dp(PortalZones.COL);
        signs.setLayoutParams(new LayoutParams(wide, ViewGroup.LayoutParams.MATCH_PARENT, on ? Gravity.LEFT : Gravity.RIGHT));
        places.setLayoutParams(new LayoutParams(wide, ViewGroup.LayoutParams.MATCH_PARENT, on ? Gravity.RIGHT : Gravity.LEFT));
        if (signs.getParent() == null) {
            addView(places);
            addView(signs);
        }
    }

    void slow(boolean on) {
        slow.setVisibility(on ? VISIBLE : GONE);
    }

    void zone(int at, String words, String says, int lit) {
        zones[at].set(words, says, lit);
    }

    /**
     * @param on    they may be seen: always beside the picture, over it only while asked for
     * @param keys  the keys stand where the signs are, and the picture where the places are
     */
    void show(boolean on, boolean keys, boolean still) {
        if (shown == on && this.keys == keys) return;
        shown = on;
        this.keys = keys;
        fade(signs, on && !keys, still);
        fade(places, on && !keys, still);
    }

    /** The three places say what they are for a moment; at rest they are only three faint marks. */
    void tell() {
        for (Zone z : zones) z.tell(4000);
    }

    private static void fade(View v, boolean on, boolean still) {
        v.animate().cancel();
        if (still) {
            v.setAlpha(on ? 1 : 0);
            v.setVisibility(on ? VISIBLE : INVISIBLE);
            return;
        }
        if (on) {
            if (v.getVisibility() != VISIBLE) v.setAlpha(0);
            v.setVisibility(VISIBLE);
            v.animate().alpha(1).setDuration(160).withEndAction(null);
        } else {
            v.animate().alpha(0).setDuration(140).withEndAction(() -> v.setVisibility(INVISIBLE));
        }
    }

    @Override public boolean dispatchTouchEvent(MotionEvent e) {
        boolean taken = super.dispatchTouchEvent(e);
        if (taken) {
            glow.touch(e);
            act.touched();
        }
        return taken;
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        glow.attached();
    }

    @Override protected void onDetachedFromWindow() {
        glow.detached();
        super.onDetachedFromWindow();
    }

    /** A computer's name in a narrow place: two lines broken where a name has a joint, and smaller before it breaks inside a word. */
    private static final class Name extends TextView {
        Name(Context c) {
            super(c);
            setMaxLines(2);
            setEllipsize(TextUtils.TruncateAt.END);
            setPadding(PortalSkin.dp(c, 2), PortalSkin.dp(c, 2), PortalSkin.dp(c, 2), 0);
        }

        @Override public void setText(CharSequence words, BufferType type) {
            String all = String.valueOf(words), said = PortalZones.twoLines(all);
            Paint p = new Paint(getPaint());
            float sp = getResources().getDisplayMetrics().scaledDensity, longest = 1;
            p.setTextSize(10 * sp);
            for (String l : said.split("\n")) longest = Math.max(longest, p.measureText(l));
            setTextSize(TypedValue.COMPLEX_UNIT_SP, Math.max(7.5f, Math.min(10, 10 * PortalSkin.dp(getContext(), PortalZones.COL - 5) / longest)));
            setContentDescription(all);
            super.setText(said, type);
        }
    }

    /** One sign, all of them of one white: a dark edge keeps it readable should it ever lie on a bright picture. */
    static final class Sign extends View {
        private int side = 24;
        private Drawable picture, edge;

        Sign(Context c) {
            super(c);
            setFocusable(true);
            setAlpha(.86f);
        }

        void small(int dp) {
            side = dp;
            picture.setTint(0xFFDCD9EC);                // he is all one surface, and would be brighter than thin lines
        }

        void says(int id, int words) {
            picture = ContextCompat.getDrawable(getContext(), id).mutate();
            edge = ContextCompat.getDrawable(getContext(), id).mutate();
            edge.setTint(0x70000000);
            String said = getContext().getString(words);
            setContentDescription(said);
            TooltipCompat.setTooltipText(this, said);
            invalidate();
        }

        @Override protected void drawableStateChanged() {
            super.drawableStateChanged();
            setAlpha(isPressed() ? 1 : .86f);
        }

        @Override public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
            super.onInitializeAccessibilityNodeInfo(info);
            info.setClassName("android.widget.Button");
        }

        @Override protected void onDraw(@NonNull Canvas c) {
            int w = picture.getIntrinsicWidth(), h = picture.getIntrinsicHeight();
            float k = PortalSkin.dp(getContext(), side) / (float) Math.max(w, h);
            int halfW = Math.round(w * k / 2), halfH = Math.round(h * k / 2), x = getWidth() / 2, y = getHeight() / 2;
            int o = Math.max(1, PortalSkin.dp(getContext(), 1));
            for (int i = 0; i < 4; i++) {
                int dx = i == 0 ? o : i == 1 ? -o : 0, dy = i == 2 ? o : i == 3 ? -o : 0;
                edge.setBounds(x - halfW + dx, y - halfH + dy, x + halfW + dx, y + halfH + dy);
                edge.draw(c);
            }
            picture.setBounds(x - halfW, y - halfH, x + halfW, y + halfH);
            picture.draw(c);
        }
    }

    /**
     * A place of one's own: a faint mark. Its word comes when it was tapped, to say what happened, and stays while it waits for a
     * click or holds a key (the owner, 2027-01-02: "real subtle or not there at all").
     */
    private static final class Zone extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private String[] words = {""};
        private int lit;
        private float told;
        private long until, seen;

        Zone(Context c) {
            super(c);
            paint.setTypeface(PortalSkin.archivo(c));
            paint.setTextAlign(Paint.Align.CENTER);
            setClickable(true);
            setFocusable(true);
        }

        void tell(long ms) {
            until = android.os.SystemClock.uptimeMillis() + ms;
            told = 1;
            seen = 0;
            invalidate();
        }

        void set(String say, String says, int on) {
            words = say.split(" ", 2);
            lit = on;
            setContentDescription(says);
            invalidate();
        }

        @Override protected void drawableStateChanged() {
            super.drawableStateChanged();
            invalidate();
        }

        @Override public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
            super.onInitializeAccessibilityNodeInfo(info);
            info.setClassName("android.widget.Button");
            info.setSelected(lit > 0);
        }

        @Override protected void onDraw(@NonNull Canvas c) {
            float dp = getResources().getDisplayMetrics().density, sp = getResources().getDisplayMetrics().scaledDensity;
            float x = getWidth() / 2f, y = getHeight() / 2f;
            long now = android.os.SystemClock.uptimeMillis();
            boolean on = lit > 0 || isPressed();
            if (on) told = 1;
            else if (now >= until && told > 0) told = Math.max(0, told - (seen == 0 ? 0 : (now - seen) / 300f));
            seen = now >= until ? now : 0;
            if (told > 0 && !on) {
                if (now < until) postInvalidateDelayed(until - now);
                else postInvalidateOnAnimation();
            }
            if (told < 1) {
                paint.setColor(Color.argb(Math.round(64 * (1 - told)), 255, 255, 255));
                c.drawRoundRect(x - 6 * dp, y - dp, x + 6 * dp, y + dp, dp, dp, paint);
            }
            if (told <= 0) return;
            paint.setTextSize(Math.min(11.5f * sp, 14 * dp));
            float longest = 1;
            for (String w : words) longest = Math.max(longest, paint.measureText(w));
            float room = getWidth() - 4 * dp;
            if (longest > room) paint.setTextSize(paint.getTextSize() * room / longest);
            paint.setShadowLayer(3 * dp, 0, 0, Color.BLACK);
            float step = paint.getTextSize() * 1.15f, base = y - (words.length - 1) * step / 2 - (paint.ascent() + paint.descent()) / 2;
            paint.setColor(Color.argb(Math.round(255 * told), 255, 255, 255));
            for (int i = 0; i < words.length; i++) c.drawText(words[i], x, base + i * step, paint);
            paint.clearShadowLayer();
            if (lit <= 0) return;
            // Under it a line of his colors; whole when it stays on.
            float half = (lit > 1 ? 20 : 11) * dp, at = base + (words.length - 1) * step + 9 * dp;
            paint.setColor(Color.BLACK);
            paint.setShader(new LinearGradient(x - half, at, x + half, at, PortalLook.back(), null, Shader.TileMode.CLAMP));
            c.drawRoundRect(x - half, at, x + half, at + 3 * dp, 1.5f * dp, 1.5f * dp, paint);
            paint.setShader(null);
        }
    }

    /** Few bars of four: the link is slow. */
    private static final class Slow extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        Slow(Context c) {
            super(c);
        }

        @Override protected void onDraw(@NonNull Canvas c) {
            float dp = getResources().getDisplayMetrics().density, x = getWidth() / 2f - 10 * dp, foot = getHeight() - 3 * dp;
            for (int i = 0; i < 4; i++) {
                paint.setColor(i == 0 ? 0xFFFFC94D : 0x55FFFFFF);
                c.drawRoundRect(x + i * 5.5f * dp, foot - (4 + 3 * i) * dp, x + (i * 5.5f + 3.5f) * dp, foot, dp, dp, paint);
            }
        }
    }
}
