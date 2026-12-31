package cc.joycreator.portal;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.media.AudioManager;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.accessibility.AccessibilityManager;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.json.JSONObject;

/**
 * The phone's volume buttons turn the computer in use, and a column of light at the edge says how loud it is over there. They stay
 * the phone's own as soon as anything is heard on the phone, or it rings.
 */
final class PortalFarVolume {

    interface Line {
        /** @param then hears the answer on the screen's own thread, or null when it failed */
        void ask(String command, Then then);
    }

    interface Then {
        void with(@Nullable JSONObject data);
    }

    /** One press, and each step while the button is held. */
    static final int PRESS = 4, HELD = 2;

    private final Activity activity;
    private final Line line;
    private final AudioManager phone;
    @Nullable private Light light;
    private String to = "", name = "";
    /** How loud it is over there, or -1 when it has not said. */
    private int level = -1;
    /** One wish on its way at a time; only the newest follows it. */
    private int wish = -1;
    private boolean asking, mine;

    PortalFarVolume(Activity activity, Line line) {
        this.activity = activity;
        this.line = line;
        phone = (AudioManager) activity.getSystemService(Context.AUDIO_SERVICE);
    }

    /** The computer these buttons turn from now on; empty: none, they are the phone's. */
    void to(String id, String called) {
        name = called;
        if (id.equals(to)) return;
        to = id;
        level = wish = -1;
        if (!to.isEmpty()) line.ask(command("media", null, null), this::learn);
    }

    /** News of what plays over there. */
    void heard(JSONObject d) {
        if (to.equals(d.optString("to"))) learn(d);
    }

    private void learn(@Nullable JSONObject d) {
        if (d != null && wish < 0 && !d.isNull("volume")) level = d.optInt("volume", level);
        tell();
    }

    /** @param ear the computer is heard on this phone */
    boolean key(KeyEvent e, boolean ear) {
        int code = e.getKeyCode();
        if (code != KeyEvent.KEYCODE_VOLUME_UP && code != KeyEvent.KEYCODE_VOLUME_DOWN) return false;
        if (e.getAction() != KeyEvent.ACTION_DOWN) return mine;
        if (e.getRepeatCount() == 0) mine = !to.isEmpty() && !ear && quiet();
        if (mine) turn(code == KeyEvent.KEYCODE_VOLUME_UP, e.getRepeatCount() == 0 ? PRESS : HELD);
        return mine;
    }

    /** Nothing sounds here, no call and no ringing, and nobody holds both buttons for a screen reader. */
    private boolean quiet() {
        AccessibilityManager help = (AccessibilityManager) activity.getSystemService(Context.ACCESSIBILITY_SERVICE);
        return phone != null && phone.getMode() == AudioManager.MODE_NORMAL && !phone.isMusicActive()
                && (help == null || !help.isTouchExplorationEnabled());
    }

    static int turned(int from, boolean up, int by) {
        return Math.max(0, Math.min(100, from + (up ? by : -by)));
    }

    private void turn(boolean up, int by) {
        if (level < 0) {                            // it has not said how loud it is: its own steps
            line.ask(command("media", "do", up ? "louder" : "quieter"), this::learn);
        } else {
            wish = level = turned(level, up, by);
            say();
        }
        if (light == null) light = new Light(activity);
        light.show(name, level);
    }

    /** What it says while the light is still there. */
    private void tell() {
        if (light == null || light.level == level) return;
        light.level = level;
        light.invalidate();
    }

    private void say() {
        if (asking || wish < 0) return;
        asking = true;
        int sent = wish;
        String at = to;
        line.ask(command("media", "volume", sent), d -> {
            asking = false;
            if (!at.equals(to)) return;
            if (d == null) {
                level = wish = -1;
                tell();
            } else if (wish != sent) say();
            else wish = -1;
        });
    }

    private String command(String cmd, @Nullable String what, @Nullable Object value) {
        return "{\"cmd\":\"" + cmd + "\",\"args\":{\"to\":" + JSONObject.quote(to) + (what == null ? "" : ",\"" + what + "\":"
                + (value instanceof String ? JSONObject.quote((String) value) : value)) + "}}";
    }

    /** The column at the edge, where Android shows its own: how loud, and which computer. */
    @SuppressLint("ViewConstructor")
    private static final class Light extends View {
        private static final int WIDE = 34, TALL = 206;
        private final float dp = getResources().getDisplayMetrics().density;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF at = new RectF();
        private final Runnable leave = () -> animate().alpha(0).setDuration(260).withEndAction(() -> setVisibility(GONE));
        private String name = "";
        private int level;

        Light(Activity a) {
            super(a);
            paint.setTypeface(PortalSkin.archivo(a));
            setVisibility(GONE);
            setAlpha(0);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            FrameLayout.LayoutParams p = new FrameLayout.LayoutParams((int) (260 * dp), (int) (TALL * dp),
                    Gravity.END | Gravity.CENTER_VERTICAL);
            p.setMarginEnd((int) (12 * dp));
            a.addContentView(this, p);
        }

        void show(String name, int level) {
            this.name = name;
            this.level = level;
            removeCallbacks(leave);
            animate().cancel();
            setVisibility(VISIBLE);
            animate().alpha(1).setDuration(120).withEndAction(null);
            invalidate();
            postDelayed(leave, 1400);
        }

        private void ground(Canvas c, float left, float top, float right, float bottom, float round) {
            at.set(left, top, right, bottom);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0xF0120F22);
            c.drawRoundRect(at, round, round, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp);
            paint.setColor(0x40FFFFFF);
            c.drawRoundRect(at, round, round, paint);
            paint.setStyle(Paint.Style.FILL);
        }

        @Override protected void onDraw(@NonNull Canvas c) {
            float right = getWidth() - dp, left = right - WIDE * dp, bottom = getHeight() - dp, x = (left + right) / 2;
            ground(c, left, dp, right, bottom, (right - left) / 2);
            boolean known = level >= 0;
            PortalVolume.light(c, paint, x, bottom - 15 * dp, x, 40 * dp, 0, 1, Math.max(0, level) / 100f, dp);
            paint.setColor(PortalSkin.INK);
            paint.setTextAlign(Paint.Align.CENTER);
            float sp = getResources().getDisplayMetrics().scaledDensity;
            paint.setTextSize(Math.min(13 * sp, 16 * dp));
            if (!known) paint.setColor(PortalSkin.DIM);     // it has not said, which is not silence
            c.drawText(known ? String.valueOf(level) : "…", x, 26 * dp, paint);
            paint.setColor(PortalSkin.INK);
            paint.setTextSize(Math.min(14 * sp, 19 * dp));
            String words = android.text.TextUtils.ellipsize(name, new android.text.TextPaint(paint), left - 40 * dp,
                    android.text.TextUtils.TruncateAt.END).toString();
            float wide = paint.measureText(words), end = left - 8 * dp;
            float tall = paint.descent() - paint.ascent() + 12 * dp;
            ground(c, end - wide - 24 * dp, 4 * dp, end, 4 * dp + tall, tall / 2);
            paint.setColor(PortalSkin.INK);
            c.drawText(words, end - 12 * dp - wide / 2, 4 * dp + tall / 2 - (paint.ascent() + paint.descent()) / 2, paint);
        }
    }
}
