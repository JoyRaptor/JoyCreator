package cc.joycreator.portal;

import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.media.AudioManager;
import android.os.Bundle;
import android.util.Log;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageButton;

import com.fadcam.R;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.List;

/**
 * The live screen's top bar on its own, no computer: the names under the name, and the ear with its volume. "hint" yes: the
 * light comes by itself with its words, as the first time. "loud" 0 to 15: the phone's volume at the start. While the glass is
 * touched a thumb is drawn there, for what it hides. The volume buttons turn a pretended computer.
 */
public final class LiveBarLookActivity extends Activity {
    private static final String DEVICES = "[{'id':'a','name':'Studio','mine':true,'kind':'computer','state':'online','color':{'stops':['#ff4f9a','#b14dff']}},"
            + "{'id':'b','name':'Bedroom Laptop','mine':true,'kind':'computer','state':'online','color':{'stops':['#1fd6a5','#22b8d8','#38c8ff']}},"
            + "{'id':'c','name':'Old Desktop','mine':true,'kind':'computer','state':'offline','color':{'stops':['#ffb14d','#ff6a4d']}},"
            + "{'id':'d','name':'Tablet','mine':true,'kind':'phone','state':'online','color':{'stops':['#ffd34d','#ff8a4d']}},"
            + "{'id':'e','name':'Not his','mine':false,'kind':'computer','state':'online'}]";
    private boolean hears;
    private PortalFarVolume loud;
    private int far = 46;
    private Thumb thumb;

    @Override public boolean dispatchKeyEvent(android.view.KeyEvent e) {
        return loud.key(e, hears) || super.dispatchKeyEvent(e);
    }

    @Override public boolean dispatchTouchEvent(MotionEvent e) {
        boolean up = e.getActionMasked() == MotionEvent.ACTION_UP || e.getActionMasked() == MotionEvent.ACTION_CANCEL;
        thumb.at(up ? -1 : e.getX(), e.getY());
        return super.dispatchTouchEvent(e);
    }

    /** A thumb, from below and from the right; "hand" left: from the left. */
    private static final class Thumb extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int side;
        private float x = -1, y;

        Thumb(Context c, boolean left) {
            super(c);
            side = left ? -1 : 1;
            paint.setColor(0xF2B98068);
            paint.setStrokeCap(Paint.Cap.ROUND);
        }

        void at(float x, float y) {
            this.x = x;
            this.y = y;
            invalidate();
        }

        @Override protected void onDraw(Canvas c) {
            float dp = getResources().getDisplayMetrics().density;
            paint.setStrokeWidth(62 * dp);
            if (x >= 0) c.drawLine(x + side * 4 * dp, y + 6 * dp, x + side * 130 * dp, y + 240 * dp, paint);
        }
    }

    @Override protected void onCreate(Bundle saved) {
        setTheme(R.style.Theme_FadCam_JoyCreator);
        super.onCreate(saved);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        PortalSkin.night(getWindow());
        String start = getIntent().getStringExtra("loud");
        if (start != null) getSystemService(AudioManager.class).setStreamVolume(AudioManager.STREAM_MUSIC, Integer.parseInt(start), 0);
        FrameLayout stage = new FrameLayout(this);
        stage.setFitsSystemWindows(true);
        stage.setBackground(PortalSkin.wall(this));
        setContentView(stage);
        View screen = new View(this);
        screen.setBackgroundColor(0xFF6B7078);
        stage.addView(screen, new FrameLayout.LayoutParams(-1, PortalSkin.dp(this, 210), Gravity.CENTER));

        PortalBarView.Top top = new PortalBarView.Top(this, () -> { });
        PortalJump jump = new PortalJump(this, o -> Log.i("LiveBarLook", "to " + o.name));
        jump.setVisibility(View.GONE);
        top.sign(R.drawable.ic_portal_back, R.string.portal_live_back, v -> finish());
        top.title();
        top.name.setText("Studio");
        top.name.setTextColor(Color.parseColor("#ff4f9a"));
        ImageButton[] ear = {null};
        PortalVolume[] volume = {null};
        ear[0] = top.sign(R.drawable.ic_portal_ear_off, R.string.portal_live_sound_off, v -> {
            hear(ear[0], !hears);
            if (hears) volume[0].heard(ear[0]);
        });
        volume[0] = new PortalVolume(this, new PortalVolume.Ear() {
            @Override public boolean hears() {
                return hears;
            }

            @Override public void hear() {
                LiveBarLookActivity.this.hear(ear[0], true);
            }

            @Override public void hush() {
                LiveBarLookActivity.this.hear(ear[0], false);
            }
        });
        volume[0].on(ear[0]);
        top.sign(R.drawable.ic_portal_touch, R.string.portal_omni_touch, v -> { });
        top.sign(R.drawable.ic_portal_keys, R.string.portal_live_type, v -> { });
        top.sign(R.drawable.ic_portal_frame, R.string.portal_live_full, v -> { });
        top.sign(R.drawable.ic_portal_more, R.string.portal_live_more, v -> { });
        stage.addView(top, new FrameLayout.LayoutParams(-1, PortalSkin.dp(this, 48), Gravity.TOP));
        stage.addView(volume[0], new FrameLayout.LayoutParams(-1, PortalSkin.dp(this, PortalVolume.TALL), Gravity.TOP));
        loud = new PortalFarVolume(this, (command, then) -> {
            Log.i("LiveBarLook", command);
            try {
                JSONObject args = new JSONObject(command).getJSONObject("args");
                far = args.optInt("volume", far);
                JSONObject data = new JSONObject().put("volume", far);
                stage.postDelayed(() -> then.with(data), 60);
            } catch (JSONException e) {
                throw new IllegalStateException(e);
            }
        });
        loud.to("a", "Studio");
        FrameLayout.LayoutParams j = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.START);
        j.setMargins(PortalSkin.dp(this, 40), PortalSkin.dp(this, 48), PortalSkin.dp(this, 8), 0);
        stage.addView(jump, j);
        try {
            List<PortalJump.Other> others = PortalJump.others(new JSONArray(DEVICES.replace('\'', '"')), "a");
            top.named(getString(R.string.portal_jump, "Studio"), v -> {
                boolean open = jump.getVisibility() != View.VISIBLE;
                jump.show(others);
                jump.setVisibility(open ? View.VISIBLE : View.GONE);
                if (open) jump.drop();
            });
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
        thumb = new Thumb(this, getIntent().hasExtra("hand"));
        addContentView(thumb, new FrameLayout.LayoutParams(-1, -1));
        if (getIntent().hasExtra("hint")) stage.postDelayed(() -> {
            hear(ear[0], true);
            volume[0].hint(ear[0]);
        }, 2500);
    }

    private void hear(ImageButton ear, boolean on) {
        hears = on;
        ear.setImageResource(on ? R.drawable.ic_portal_ear : R.drawable.ic_portal_ear_off);
        ear.setContentDescription(getString(on ? R.string.portal_live_sound_on : R.string.portal_live_sound_off));
    }
}
