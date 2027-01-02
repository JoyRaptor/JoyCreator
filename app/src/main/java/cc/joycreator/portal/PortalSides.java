package cc.joycreator.portal;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.RadialGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.FrameLayout;
import android.widget.LinearLayout;

import androidx.annotation.NonNull;
import androidx.appcompat.widget.TooltipCompat;
import androidx.core.content.ContextCompat;

import com.fadcam.R;

/**
 * The live screen on its side: everything stands beside the picture, on the wall, and nothing lies over it (the owner, 2027-01-01).
 * On the one side, from the top: Joybot, the ear with how loud it is, touch or touchpad, and at the bottom the keys. On the other:
 * Back, and three places of one's own. Left-handed, the two change sides. No backing and no cards.
 */
@SuppressLint("ViewConstructor")
final class PortalSides extends FrameLayout {

    interface Act {
        void back();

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

    final PortalWedge wedge;
    final Sign ear, glass, joybot;
    private final Sign keysSign;
    private final Act act;
    private final LinearLayout signs, places;
    private final Zone[] zones = new Zone[3];
    private final View slow;
    private final PortalGlow glow = new PortalGlow(this);
    private final android.widget.TextView note;
    private final Runnable hush;
    private boolean sliding;
    private String later = "";
    private boolean shown = true, keys, lefty;
    private int wide;

    PortalSides(Context c, PortalVolume.Ear hears, Act act) {
        super(c);
        this.act = act;
        signs = column(c);
        places = column(c);

        note = new android.widget.TextView(c);
        note.setTypeface(PortalSkin.archivo(c));
        note.setTextColor(PortalSkin.INK);
        note.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 11.5f);
        note.setGravity(Gravity.CENTER_HORIZONTAL);
        note.setMaxLines(4);
        note.setEllipsize(android.text.TextUtils.TruncateAt.END);
        note.setShadowLayer(dp(4), 0, 0, Color.BLACK);
        note.setVisibility(INVISIBLE);
        note.setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_POLITE);
        hush = () -> note.animate().alpha(0).setDuration(200).withEndAction(() -> note.setVisibility(INVISIBLE));

        joybot = sign(signs, R.drawable.joybot_neutral, R.string.portal_side_joybot, act::joybot);
        joybot.small(38);
        room(signs, 1);
        ear = sign(signs, R.drawable.ic_side_ear_off, R.string.portal_live_sound_off, v -> act.ear());
        room(signs, 1);
        glass = sign(signs, R.drawable.ic_side_touch, R.string.portal_omni_touch, v -> act.glass());
        room(signs, 1);
        keysSign = sign(signs, R.drawable.ic_side_keys, R.string.portal_side_keys, v -> act.keys());
        wedge = new PortalWedge(c, hears, on -> {
            sliding = on;
            if (on) {
                hushNow();
            } else if (!later.isEmpty()) {
                String words = later;
                later = "";
                postDelayed(() -> say(words), 250);
            }
            for (View v : new View[]{joybot, ear, glass, keysSign}) v.animate().alpha(on ? 0 : Sign.REST).setDuration(PortalOmniNames.still(c) ? 0 : 140);
        });
        wedge.on(ear);

        sign(places, R.drawable.ic_side_back, R.string.portal_live_back, v -> act.back());
        slow = new Slow(c);
        slow.setContentDescription(c.getString(R.string.portal_live_slow));
        slow.setVisibility(INVISIBLE);
        places.addView(slow, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(18)));
        for (int i = 0; i < 3; i++) {
            int at = i;
            zones[i] = new Zone(c);
            zones[i].setOnClickListener(v -> {
                v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                act.zone(at);
                zones[at].tell(800, true);
            });
            zones[i].setOnLongClickListener(v -> {
                act.choose(at);
                return true;
            });
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1);
            places.addView(zones[i], p);
        }
        places.setClipChildren(false);
        places.setClipToPadding(false);
        wide = dp(PortalZones.COL);
        lefty(false);
    }

    private static LinearLayout column(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setGravity(Gravity.CENTER_HORIZONTAL);
        l.setPadding(0, PortalSkin.dp(c, 22), 0, PortalSkin.dp(c, 20));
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
        lefty = on;
        columns();
    }

    /** As wide as what is beside the picture. */
    void wide(double dp) {
        int px = PortalSkin.dp(getContext(), (int) Math.round(dp));
        if (px == wide) return;
        wide = px;
        columns();
    }

    private void columns() {
        boolean on = lefty;
        signs.setLayoutParams(new LayoutParams(wide, ViewGroup.LayoutParams.MATCH_PARENT, on ? Gravity.LEFT : Gravity.RIGHT));
        places.setLayoutParams(new LayoutParams(wide, ViewGroup.LayoutParams.MATCH_PARENT, on ? Gravity.RIGHT : Gravity.LEFT));
        LayoutParams n = new LayoutParams(wide - dp(8), ViewGroup.LayoutParams.WRAP_CONTENT, on ? Gravity.LEFT : Gravity.RIGHT);
        n.leftMargin = n.rightMargin = dp(4);
        n.topMargin = dp(176);
        note.setLayoutParams(n);
        wedge.setLayoutParams(new LayoutParams(wide, ViewGroup.LayoutParams.MATCH_PARENT, on ? Gravity.LEFT : Gravity.RIGHT));
        if (signs.getParent() == null) {
            addView(places);
            addView(signs);
            addView(wedge);
            addView(note);
        }
    }

    void slow(boolean on) {
        slow.setVisibility(on ? VISIBLE : INVISIBLE);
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
        for (Zone z : zones) z.tell(4000, false);
    }

    private void hushNow() {
        removeCallbacks(hush);
        note.setVisibility(INVISIBLE);
    }

    /** Something has to be said: under the ear for a moment, on the wall. */
    void say(String words) {
        if (sliding) {                              // the volume stands there: after it
            later = words;
            return;
        }
        note.setText(words);
        note.animate().cancel();
        note.setVisibility(VISIBLE);
        note.setAlpha(1);
        removeCallbacks(hush);
        postDelayed(hush, 4000);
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

    /** One sign, all of them of one white: a dark edge keeps it readable should it ever lie on a bright picture. */
    static final class Sign extends View {
        static final float REST = .9f;
        private int side = 27;
        private Drawable picture, edge;

        Sign(Context c) {
            super(c);
            setFocusable(true);
            setAlpha(REST);
        }

        void small(int dp) {
            side = dp;
            picture.setTint(0xFFDCD9EC);                // he is all one surface, and would be brighter than thin lines
        }

        /** Joybot is glad for a moment. */
        void laugh() {
            picture(R.drawable.joybot_smile);
            postDelayed(() -> picture(R.drawable.joybot_neutral), 1500);
        }

        private void picture(int id) {
            picture = ContextCompat.getDrawable(getContext(), id).mutate();
            edge = ContextCompat.getDrawable(getContext(), id).mutate();
            edge.setTint(0x70000000);
            small(side);
            invalidate();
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
            setAlpha(isPressed() ? 1 : REST);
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
     * A place of one's own: nothing is to be seen there. Light from the edge and its word come when it was tapped, and stay while it waits for a
     * click or holds a key (the owner, 2027-01-02: "real subtle or not there at all").
     */
    private static final class Zone extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private String[] words = {""};
        private int lit;
        private boolean lights;
        private float told;
        private long until, seen;

        Zone(Context c) {
            super(c);
            paint.setTypeface(PortalSkin.archivo(c));
            paint.setFontVariationSettings("'wdth' 104, 'wght' 620");
            paint.setTextAlign(Paint.Align.CENTER);
            setClickable(true);
            setFocusable(true);
        }

        /** @param light it was tapped; else its word alone says that it is there. */
        void tell(long ms, boolean light) {
            lights = light;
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
            if (told <= 0) return;
            if (on || lights) light(c, dp, y);
            String whole = String.join(" ", words);
            float room = getWidth() - 4 * dp, size = Math.min(13.5f * sp, 16 * dp);
            paint.setTextSize(size);
            boolean one = words.length == 1 || paint.measureText(whole) * .88f <= room;
            String[] lines = one ? new String[]{whole} : words;
            float longest = 1;
            for (String w : lines) longest = Math.max(longest, paint.measureText(w));
            if (longest > room) paint.setTextSize(size * room / longest);
            paint.setShadowLayer(5 * dp, 0, 0, Color.BLACK);
            float step = paint.getTextSize() * 1.15f, base = y - (lines.length - 1) * step / 2 - (paint.ascent() + paint.descent()) / 2;
            paint.setColor(Color.argb(Math.round(255 * told), 255, 255, 255));
            for (int i = 0; i < lines.length; i++) c.drawText(lines[i], x, base + i * step, paint);
            paint.clearShadowLayer();
            if (lit <= 1) return;
            // It stays on until it is tapped again: a line under it.
            float half = 20 * dp, at = base + (lines.length - 1) * step + 9 * dp;
            paint.setColor(Color.BLACK);
            paint.setShader(new LinearGradient(x - half, at, x + half, at, PortalLook.tones(), null, Shader.TileMode.CLAMP));
            c.drawRoundRect(x - half, at, x + half, at + 3 * dp, 1.5f * dp, 1.5f * dp, paint);
            paint.setShader(null);
        }

        /** It comes in from the edge of the glass, on whichever side this stands. */
        private void light(Canvas c, float dp, float y) {
            int[] tones = PortalLook.tones();
            boolean right = ((View) getParent()).getLeft() > 0;
            float r = 75 * dp;
            paint.setColor(Color.argb(Math.round(255 * told), 0, 0, 0));
            paint.setShader(new RadialGradient(0, 0, r, new int[]{0x80000000 | tones[0] & 0xFFFFFF, 0x38000000 | tones[1] & 0xFFFFFF, tones[1] & 0xFFFFFF},
                    new float[]{0, .55f, 1}, Shader.TileMode.CLAMP));
            c.save();
            c.translate(right ? getWidth() - 15 * dp : 15 * dp, y);
            c.scale(1, 70f / 75);
            c.drawCircle(0, 0, r, paint);
            c.restore();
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
