package cc.joycreator.portal;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;

import com.fadcam.R;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Type or dictate on the phone, into the computer. The box is Android's own, not the web page: only a native input
 * connection says reliably what the keyboard is still composing, and a voice keyboard writes and takes back text
 * with calls the page never hears. {@link TextSettler} decides what goes and when.
 */
public final class PortalTypeActivity extends AppCompatActivity implements PortalTyping.Host {

    private static final String TO = "to";
    private static final String NAME = "name";
    /** Opened because a text field was tapped over there; and that field is a password. */
    private static final String AUTO = "auto";
    private static final String SECRET = "secret";

    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService out = Executors.newSingleThreadExecutor();
    private final PortalPad.Queue waiting = new PortalPad.Queue(work -> {
        if (!out.isShutdown()) out.execute(work);
    }, this::pointer);
    private PortalPad pad;
    private String computer = "";
    private PortalHub hub;
    private String to;
    private PortalTyping typing;
    private View box;
    private TextView status;
    private boolean auto, hiddenByField;
    private Button secretKey;
    private String front = "";
    private final PortalEngine.Listener events = json -> main.post(() -> event(json));

    public static Intent intent(@NonNull Context c, @NonNull String to, @NonNull String name) {
        return new Intent(c, PortalTypeActivity.class).putExtra(TO, to).putExtra(NAME, name);
    }

    /** The same, for when a field over there asked for the keyboard. */
    static Intent forField(@NonNull Context c, @NonNull String to, @NonNull String name, boolean password) {
        return intent(c, to, name).putExtra(AUTO, true).putExtra(SECRET, password);
    }

    @Override
    protected void onCreate(@Nullable Bundle state) {
        super.onCreate(state);
        to = getIntent().getStringExtra(TO);
        String name = getIntent().getStringExtra(NAME);
        if (to == null || name == null) {
            finish();
            return;
        }
        hub = PortalHub.of(this);
        hub.acquire();
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        PortalSkin.night(getWindow());
        WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView()).setAppearanceLightStatusBars(false);
        WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView()).setAppearanceLightNavigationBars(false);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE
                | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        computer = name;
        auto = getIntent().getBooleanExtra(AUTO, false);
        build(name);
        hiddenByField = getIntent().getBooleanExtra(SECRET, false);
        typing.hide(hiddenByField);
        box.requestFocus();
        hub.engine.addListener(events);
    }

    private void build(String name) {
        TextView title = new TextView(this);
        PortalSkin.title(title);
        title.setText(getString(R.string.portal_type_into, name).toUpperCase(java.util.Locale.getDefault()));
        title.setMaxLines(2);                   // a long computer name, or large text
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        status = new TextView(this);
        status.setTypeface(PortalSkin.plex(this));
        status.setTextColor(PortalSkin.DIM);
        status.setTextSize(14);
        status.setMaxLines(3);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        status.setText(R.string.portal_type_hint);

        PortalSkin.Pad surface = new PortalSkin.Pad(this);
        touch(surface);

        typing = new PortalTyping(this, this);
        box = typing.box;
        PortalSkin.Lines edge = new PortalSkin.Lines(this, PortalSkin.Icon.NONE, false);
        edge.field = true;
        box.setBackground(edge);
        box.setPadding(dp(16), dp(10), dp(16), dp(10));

        View[] keys = {
                key(R.string.portal_key_left, PortalSkin.Icon.LEFT, v -> typing.key("left")),
                key(R.string.portal_key_up, PortalSkin.Icon.UP, v -> typing.key("up")),
                key(R.string.portal_key_down, PortalSkin.Icon.DOWN, v -> typing.key("down")),
                key(R.string.portal_key_right, PortalSkin.Icon.RIGHT, v -> typing.key("right")),
                key(R.string.portal_key_backspace, PortalSkin.Icon.BACKSPACE, v -> typing.backspace())};
        Button secret = PortalSkin.button(this, getString(R.string.portal_type_hidden), PortalSkin.Icon.NONE, false);
        secret.setContentDescription(getString(R.string.portal_type_hidden_long));
        secretKey = secret;
        secret.setOnClickListener(v -> {
            hiddenByField = false;
            typing.hide(!typing.hidden());
        });
        Button enterKey = PortalSkin.button(this, getString(R.string.portal_type_enter), PortalSkin.Icon.NONE, false);
        enterKey.setOnClickListener(v -> typing.enter());
        Button sendKey = PortalSkin.button(this, getString(R.string.portal_type_send), PortalSkin.Icon.NONE, true);
        sendKey.setOnClickListener(v -> typing.send());

        PortalTypeLayout root = new PortalTypeLayout(this, title, status, surface, box, keys, secret, enterKey,
                sendKey);
        root.setBackground(PortalSkin.wall(this));
        root.setPadding(dp(12), dp(8), dp(12), dp(8));
        setContentView(root);
        ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
            Insets i = insets.getInsets(WindowInsetsCompat.Type.systemBars()
                    | WindowInsetsCompat.Type.displayCutout() | WindowInsetsCompat.Type.ime());
            v.setPadding(i.left + dp(12), i.top + dp(8), i.right + dp(12), i.bottom + dp(8));
            return WindowInsetsCompat.CONSUMED;
        });
    }

    private View key(int label, PortalSkin.Icon icon, View.OnClickListener act) {
        Button b = PortalSkin.button(this, getString(label), icon, false);
        b.setOnClickListener(act);
        return b;
    }

    /** The touchpad stays usable while the keyboard is open. A click first sends what was said, then locks it. */
    private void touch(PortalSkin.Pad surface) {
        pad = new PortalPad(new PortalPad.Out() {
            @Override public void move(double dx, double dy) {
                waiting.move(dx, dy);
            }

            @Override public void scroll(int dx, int dy) {
                waiting.scroll(dx, dy);
            }

            @Override public void button(String which, boolean down) {
                if (down) {
                    typing.leaveSpot();         // it goes where the pointer was typing
                }
                waiting.button(which, down);
            }
        });
        float density = getResources().getDisplayMetrics().density;
        surface.setOnTouchListener((v, e) -> {
            int action = e.getActionMasked(), i = e.getActionIndex();
            long t = e.getEventTime();
            if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_POINTER_DOWN) {
                v.getParent().requestDisallowInterceptTouchEvent(true);
                pad.down(e.getPointerId(i), e.getX(i) / density, e.getY(i) / density, t);
            } else if (action == MotionEvent.ACTION_MOVE) {
                for (int p = 0; p < e.getPointerCount(); p++) {
                    pad.move(e.getPointerId(p), e.getX(p) / density, e.getY(p) / density);
                }
            } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_POINTER_UP) {
                pad.up(e.getPointerId(i), e.getX(i) / density, e.getY(i) / density, t);
            } else if (action == MotionEvent.ACTION_CANCEL) {
                pad.cancel();
            }
            boolean gone = action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL;
            surface.at(gone ? -1 : e.getX(), gone ? -1 : e.getY());
            return true;
        });
    }

    /** One thing from the touchpad, on the sending lane. */
    private void pointer(PortalPad.Queue.Event event) {
        try {
            JSONObject ev = new JSONObject().put("t", event.t);
            if ("button".equals(event.t)) ev.put("b", event.button).put("down", event.down);
            else ev.put("dx", event.dx).put("dy", event.dy);
            String why = PortalTyper.send(hub.engine::command, to, Collections.singletonList(ev), Thread::sleep);
            if (!why.isEmpty()) main.post(() -> {
                if (!isDestroyed()) status.setText(getString(R.string.portal_type_pad_failed, computer, why));
            });
        } catch (JSONException e) {
            com.fadcam.FLog.w("Portal", "a touchpad event could not be made");
        }
    }

    private int dp(int n) {
        return PortalSkin.dp(this, n);
    }

    @Override public void carry(List<JSONObject> list, String words) {
        if (out.isShutdown()) return;
        waiting.seal();                         // what the touchpad does next stays behind these
        PortalEngine engine = hub.engine;
        out.execute(() -> {
            String why = PortalTyper.send(engine::command, to, list, Thread::sleep);
            if (!why.isEmpty()) main.post(() -> {
                if (isDestroyed()) return;
                status.setText(getString(R.string.portal_type_failed, why));
                typing.failed(words);
            });
        });
    }

    @Override public void say(int words) {
        status.setText(words);
    }

    /** What is hidden is not screenshotted either. */
    @Override public void secret(boolean on) {
        secretKey.setSelected(on);
        secretKey.setText(on ? R.string.portal_type_hidden_on : R.string.portal_type_hidden);
        status.setText(on ? R.string.portal_type_hint_hidden : R.string.portal_type_hint);
        if (on) getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SECURE);
    }

    /** Another program came in front over there, or the computer went away. UI thread. */
    private void event(String json) {
        if (isDestroyed()) return;
        try {
            JSONObject in = new JSONObject(json);
            if ("field".equals(in.optString("name"))) {
                JSONObject d = in.getJSONObject("data");
                if (!to.equals(d.optString("id"))) return;
                String field = d.optString("field");
                if ("password".equals(field) && !typing.hidden()) {
                    hiddenByField = true;
                    typing.hide(true);
                } else if ("text".equals(field) && hiddenByField) {
                    hiddenByField = false;
                    typing.hide(false);
                } else if ("none".equals(field) && auto && !typing.pending()) {
                    finish();                   // the field was left: the keyboard goes too
                }
            } else if ("focus".equals(in.optString("name"))) {
                JSONObject d = in.getJSONObject("data");
                if (!to.equals(d.optString("id"))) return;
                String app = d.optString("app");
                if (!front.isEmpty() && !front.equals(app)) typing.lock();   // the first word of it changes nothing
                front = app;
            }
        } catch (JSONException e) {
            com.fadcam.FLog.w("Portal", "an event could not be read");
        }
    }

    @Override
    protected void onPause() {
        // Leaving or a call: finished words go, composing ones stay in the box, nothing is held down.
        if (typing != null) typing.rest();
        if (pad != null) pad.cancel();          // nothing stays held over there
        super.onPause();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (typing != null) typing.changed();
    }

    @Override
    protected void onDestroy() {
        if (typing != null) typing.close();
        out.shutdown();                         // what was handed over still goes
        if (hub != null) {
            hub.engine.removeListener(events);
            hub.release();
        }
        super.onDestroy();
    }
}
