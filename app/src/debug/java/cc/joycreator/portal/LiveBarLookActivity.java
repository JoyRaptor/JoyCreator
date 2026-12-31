package cc.joycreator.portal;

import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.os.Bundle;
import android.os.SystemClock;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.inputmethod.InputMethodManager;
import android.widget.FrameLayout;
import android.widget.ImageButton;

import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.fadcam.R;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Collections;
import java.util.List;

/**
 * The live screen's top bar without a computer: the names under the name, and the ear with its volume. "hint" yes: the light
 * comes by itself with its words, as the first time. Upright the bar stands on the real omnibar, with the real keyboard under
 * that; "omni" no: at the very foot. The far screen is grey with a line being typed near its lower end. "over" yes: a tall one.
 * The volume buttons turn a pretended computer.
 */
public final class LiveBarLookActivity extends Activity {
    private static final String DEVICES = "[{'id':'a','name':'Studio','mine':true,'kind':'computer','state':'online','color':{'stops':['#ff4f9a','#b14dff']}},"
            + "{'id':'b','name':'Bedroom Laptop','mine':true,'kind':'computer','state':'online','color':{'stops':['#1fd6a5','#22b8d8','#38c8ff']}},"
            + "{'id':'c','name':'Old Desktop','mine':true,'kind':'computer','state':'offline','color':{'stops':['#ffb14d','#ff6a4d']}},"
            + "{'id':'d','name':'Tablet','mine':true,'kind':'phone','state':'online','color':{'stops':['#ffd34d','#ff8a4d']}},"
            + "{'id':'e','name':'Not his','mine':false,'kind':'computer','state':'online'}]";
    private boolean hears;
    private PortalFarVolume loud;
    private int far = 46, keysTall;
    private FrameLayout stage;
    private View screen, jump, volume;
    private PortalBarView.Top top;
    private PortalOmnibar omni;
    private final PortalSight sight = new PortalSight(new PortalSight.Out() {
        @Override public void moved() { }

        @Override public void point(double u, double v) { }

        @Override public void button(String name, boolean down) { }

        @Override public void scroll(int dx, int dy) { }
    }, 2);

    @Override public boolean dispatchKeyEvent(android.view.KeyEvent e) {
        return loud.key(e, hears) || super.dispatchKeyEvent(e);
    }

    @Override protected void onCreate(Bundle saved) {
        setTheme(R.style.Theme_FadCam_JoyCreator);
        super.onCreate(saved);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        PortalSkin.night(getWindow());
        androidx.core.view.WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        FrameLayout root = new FrameLayout(this);
        root.setBackground(PortalSkin.wall(this));
        setContentView(root);
        stage = new FrameLayout(this);
        root.addView(stage, new FrameLayout.LayoutParams(-1, -1));
        ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
            Insets i = insets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
            v.setPadding(i.left, i.top, i.right, i.bottom);
            keysTall = Math.max(0, insets.getInsets(WindowInsetsCompat.Type.ime()).bottom - i.bottom);
            stage.post(this::place);
            return WindowInsetsCompat.CONSUMED;
        });
        screen = new Far(this);
        stage.addView(screen, new FrameLayout.LayoutParams(1, 1));

        top = new PortalBarView.Top(this, () -> { });
        PortalJump jump = new PortalJump(this, o -> Log.i("LiveBarLook", "to " + o.name));
        jump.setVisibility(View.GONE);
        this.jump = jump;
        top.sign(R.drawable.ic_portal_back, R.string.portal_live_back, v -> finish());
        top.title();
        top.name.setText("Studio");
        top.name.setTextColor(Color.parseColor("#ff4f9a"));
        ImageButton[] ear = {null};
        ear[0] = top.sign(R.drawable.ic_portal_ear_off, R.string.portal_live_sound_off, v -> hear(ear[0], !hears));
        PortalVolume volume = new PortalVolume(this, new PortalVolume.Ear() {
            @Override public boolean hears() {
                return hears;
            }

            @Override public void hear() {
                LiveBarLookActivity.this.hear(ear[0], true);
            }
        });
        volume.on(ear[0]);
        this.volume = volume;
        top.sign(R.drawable.ic_portal_touch, R.string.portal_omni_touch, v -> { });
        top.sign(R.drawable.ic_portal_keys, R.string.portal_live_type, v -> { });
        top.sign(R.drawable.ic_portal_frame, R.string.portal_live_full, v -> { });
        top.sign(R.drawable.ic_portal_more, R.string.portal_live_more, v -> { });
        boolean low = getResources().getConfiguration().screenHeightDp > getResources().getConfiguration().screenWidthDp;
        if (low && !getIntent().hasExtra("omni")) omni();
        stage.addView(top, new FrameLayout.LayoutParams(-1, PortalSkin.dp(this, 48), low ? Gravity.BOTTOM : Gravity.TOP));
        loud = new PortalFarVolume(this, (command, then) -> {
            Log.i("LiveBarLook", command);
            try {
                org.json.JSONObject args = new org.json.JSONObject(command).getJSONObject("args");
                far = args.optInt("volume", far);
                org.json.JSONObject data = new org.json.JSONObject().put("volume", far);
                stage.postDelayed(() -> then.with(data), 60);
            } catch (JSONException e) {
                throw new IllegalStateException(e);
            }
        });
        loud.to("a", "Studio");
        stage.addView(volume, new FrameLayout.LayoutParams(PortalSkin.dp(this, PortalVolume.WIDE + 2 * PortalVolume.SIDE),
                PortalSkin.dp(this, PortalVolume.TALL), Gravity.TOP | Gravity.START));
        FrameLayout.LayoutParams j = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, (low ? Gravity.BOTTOM : Gravity.TOP) | Gravity.START);
        j.setMargins(PortalSkin.dp(this, low ? 8 : 40), PortalSkin.dp(this, low ? 8 : 48), PortalSkin.dp(this, 8), 0);
        stage.addView(jump, j);
        stage.addOnLayoutChangeListener((v, l, t, r, bottom, ol, ot, or, ob) -> stage.post(this::place));
        try {
            List<PortalJump.Other> others = PortalJump.others(new JSONArray(DEVICES.replace('\'', '"')), "a");
            top.named(getString(R.string.portal_jump, "Studio"), v -> {
                boolean open = jump.getVisibility() != View.VISIBLE;
                jump.show(others);
                jump.setVisibility(open ? View.VISIBLE : View.GONE);
                if (open) jump.drop(low);
            });
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
        if (getIntent().hasExtra("hint")) stage.postDelayed(() -> {
            hear(ear[0], true);
            volume.hint(ear[0]);
        }, 2500);
    }

    /** The omnibar itself, with a program's keys. */
    private void omni() {
        String profiles;
        try (InputStream in = getAssets().open("portalui/keybar-profiles.json")) {
            ByteArrayOutputStream all = new ByteArrayOutputStream();
            byte[] piece = new byte[16384];
            for (int n; (n = in.read(piece)) > 0; ) all.write(piece, 0, n);
            profiles = all.toString("UTF-8");
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        PortalProfiles all;
        try {
            all = new PortalProfiles(profiles, "");
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
        PortalKeys keys = new PortalKeys(all, new PortalKeys.Out() {
            @Override public void carry(List<JSONObject> events) { }

            @Override public void changed() {
                if (omni != null) omni.show();
            }
        });
        omni = new PortalOmnibar(this, keys, new PortalOmnibar.Host() {
            @Override public void keyboard(boolean out) {
                InputMethodManager m = getSystemService(InputMethodManager.class);
                omni.box.requestFocus();
                if (out) m.showSoftInput(omni.box, 0);
                else m.hideSoftInputFromWindow(omni.box.getWindowToken(), 0);
            }

            @Override public void more(PortalKeys.Key key) { }

            @Override public void addKey() { }

            @Override public void addFavorite() { }

            @Override public void pick() { }

            @Override public void keep() { }

            @Override public boolean writing() {
                return keysTall > 0;
            }
        });
        keys.front("w0", "blender", "Blender", "blender", Collections.singletonList(new PortalKeys.Window("w0", "blender", "Blender", "Blender")),
                SystemClock.uptimeMillis());
        keys.go(PortalKeys.Page.KEYS);
        omni.light("circuit");
        omni.show();
        stage.addView(omni, new FrameLayout.LayoutParams(-1, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM));
        omni.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> stage.post(this::place));
    }

    /** As PortalScreenActivity: lifted, barPlace and place. */
    private void place() {
        if (stage.getWidth() == 0 || jump == null) return;
        boolean low = stage.getHeight() > stage.getWidth();
        int bar = PortalSkin.dp(this, 48), lift = low && omni != null ? omni.getHeight() + keysTall : 0;
        sight.view(stage.getWidth(), stage.getHeight());
        sight.picture(1600, getIntent().hasExtra("over") ? 3200 : 900);
        if (keysTall > 0) sight.focus(Far.LINE);
        sight.cover(lift + (lift > 0 ? bar : 0));
        ViewGroup.LayoutParams p = screen.getLayoutParams();
        int w = (int) sight.width(), h = (int) sight.height();
        if (p.width != w || p.height != h) {
            p.width = w;
            p.height = h;
            screen.setLayoutParams(p);
        }
        screen.setTranslationX((float) sight.left());
        screen.setTranslationY((float) sight.top());
        if (omni != null) omni.setTranslationY(-keysTall);
        top.setTranslationY(-lift);
        jump.setTranslationY(low ? -lift - bar : 0);
        top.ground(!low ? PortalBarView.Top.Ground.CLOCK : sight.top() + sight.height() > stage.getHeight() - lift - bar
                ? PortalBarView.Top.Ground.BAND : PortalBarView.Top.Ground.NONE);
        Log.i("LiveBarLook", "stage " + stage.getHeight() + " omnibar " + (omni == null ? 0 : omni.getHeight()) + " keyboard " + keysTall
                + " bar from " + (stage.getHeight() - lift - bar) + " line at " + (int) (sight.top() + Far.LINE * sight.height()));
    }

    /** A far screen of grey, with a field near its lower end that is being typed in. */
    private static final class Far extends View {
        static final float LINE = 0.9f;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        Far(Context c) {
            super(c);
        }

        @Override protected void onDraw(Canvas c) {
            float dp = getResources().getDisplayMetrics().density, y = getHeight() * LINE;
            c.drawColor(0xFF6B7078);
            paint.setColor(Color.WHITE);
            c.drawRect(20 * dp, y - 8 * dp, getWidth() - 20 * dp, y + 8 * dp, paint);
            paint.setColor(0xFF222222);
            paint.setTextSize(10 * dp);
            c.drawText("This line is being typed|", 26 * dp, y + 4 * dp, paint);
        }
    }

    private void hear(ImageButton ear, boolean on) {
        hears = on;
        ear.setImageResource(on ? R.drawable.ic_portal_ear : R.drawable.ic_portal_ear_off);
        ear.setContentDescription(getString(on ? R.string.portal_live_sound_on : R.string.portal_live_sound_off));
    }
}
