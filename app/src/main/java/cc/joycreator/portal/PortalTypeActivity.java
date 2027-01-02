package cc.joycreator.portal;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.inputmethod.InputMethodManager;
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

import org.json.JSONArray;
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
 * Under the trackpad stands the same omnibar as over a computer's screen: every key goes at once, or into its box first. A
 * computer too old for that gets the plain box and its few keys.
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

    /** The omnibar, its page and what lies over it; null on the plain page. */
    @Nullable private PortalOmniDesk desk;
    private PortalBarView.Top top;
    private PortalJump jump;
    private View outside;
    private boolean watched, writing;
    /** The button a key as "Orbit" holds while a finger turns the view, or nothing. */
    private String turns = "";
    private double turnX, turnY;
    /** What stood in the box of a computer when he left it, unsent. Never a password. */
    private static final java.util.Map<String, String> LEFT = new java.util.HashMap<>();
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
        hiddenByField = getIntent().getBooleanExtra(SECRET, false);
        omnibar();
        loud = new PortalFarVolume(this, (command, then) -> ask(command, reply -> then.with(reply.optBoolean("ok") ? reply.optJSONObject("data") : null)));
        hub.engine.addListener(events);
        devices();
    }

    // ---------------------------------------------------------------- with the omnibar

    private void omnibar() {
        desk = new PortalOmniDesk(this, computer, new PortalOmniDesk.Place() {
            @Override public void carry(List<JSONObject> list, String words) {
                PortalTypeActivity.this.carry(list, words);
            }

            @Override public void keyboard(boolean out_) {
                InputMethodManager m = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
                if (m == null) return;
                desk.bar.box.requestFocus();
                if (out_) m.showSoftInput(desk.bar.box, 0);
                else m.hideSoftInputFromWindow(desk.bar.box.getWindowToken(), 0);
            }

            @Override public boolean writing() {
                return writing;
            }
        });
        top = new PortalBarView.Top(this, () -> { });
        top.setBackground(null);                // it lies on the wall, not over a picture
        top.sign(R.drawable.ic_portal_back, R.string.portal_live_back, v -> finish());
        top.title();
        top.name.setText(computer);
        PortalSkin.Pad surface = new PortalSkin.Pad(this);
        touch(surface);
        PortalTypeRoom room = new PortalTypeRoom(this, top, surface, desk.bar,
                PortalOmniDesk.wishes(this).getBoolean("omni_right", false));

        android.widget.FrameLayout root = new android.widget.FrameLayout(this);
        root.setBackground(PortalSkin.wall(this));
        root.addView(room);
        outside = new View(this);
        outside.setContentDescription(getString(R.string.portal_live_close));
        outside.setOnClickListener(v -> names(false));
        outside.setVisibility(View.GONE);
        root.addView(outside);
        jump = new PortalJump(this, this::jump);
        jump.setVisibility(View.GONE);
        android.widget.FrameLayout.LayoutParams j = new android.widget.FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.START);
        j.setMargins(dp(40), dp(48), dp(8), dp(8));
        root.addView(jump, j);
        setContentView(root);
        ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
            Insets i = insets.getInsets(WindowInsetsCompat.Type.systemBars()
                    | WindowInsetsCompat.Type.displayCutout() | WindowInsetsCompat.Type.ime());
            v.setPadding(i.left, i.top, i.right, i.bottom);
            boolean now = insets.isVisible(WindowInsetsCompat.Type.ime());
            if (now != writing) {
                writing = now;
                if (desk != null) desk.bar.show();
            }
            return WindowInsetsCompat.CONSUMED;
        });
        getOnBackPressedDispatcher().addCallback(this, new androidx.activity.OnBackPressedCallback(true) {
            @Override public void handleOnBackPressed() {
                if (jump != null && jump.getVisibility() == View.VISIBLE) names(false);
                else finish();
            }
        });
        secret(hiddenByField);
        String before = LEFT.remove(to);
        if (before != null && !hiddenByField) desk.keys.draft(before);
        desk.bar.show();
        desk.bar.box.requestFocus();
    }

    /** Ask the computer to tell of its windows. One too old for that gets the plain page; one that is away is asked when it is back. */
    private void watch() {
        ask("{\"cmd\":\"bar_watch\",\"args\":{\"to\":" + JSONObject.quote(to) + ",\"on\":true}}", reply -> {
            watched = reply.optBoolean("ok");
            if (watched || desk == null) return;
            String why = reply.optString("error");
            if (why.contains("needs the newest")) plain();
            else if (!why.contains("be reached")) wrong(why);         // that it is away, the list of devices says
        });
    }

    /** The phone's volume buttons turn the computer. */
    @Nullable private PortalFarVolume loud;

    @Override public boolean dispatchKeyEvent(@NonNull android.view.KeyEvent e) {
        return loud != null && loud.key(e, !watched) || super.dispatchKeyEvent(e);
    }

    private void devices() {
        ask("{\"cmd\":\"devices\"}", reply -> devices(reply.optJSONArray("data")));
    }

    private interface Told {
        void with(JSONObject reply);
    }

    private void ask(String command, Told then) {
        if (out.isShutdown()) return;
        PortalEngine engine = hub.engine;
        out.execute(() -> {
            try {
                JSONObject reply = new JSONObject(engine.command(command));
                main.post(() -> {
                    if (!isDestroyed()) then.with(reply);
                });
            } catch (JSONException | RuntimeException e) {
                com.fadcam.FLog.w("Portal", "a command failed");
            }
        });
    }

    private void devices(@Nullable JSONArray list) {
        if (list == null || desk == null) return;
        List<PortalJump.Other> others = new java.util.ArrayList<>();
        for (PortalJump.Other o : PortalJump.others(list, to)) if (!o.phone) others.add(o);     // one types into a computer
        top.named(getString(R.string.portal_jump, computer), others.isEmpty() ? null : v -> {
            boolean open = jump.getVisibility() != View.VISIBLE;
            jump.show(others);
            names(open);
        });
        if (jump.getVisibility() == View.VISIBLE) jump.show(others);
        for (int i = 0; i < list.length(); i++) {
            JSONObject d = list.optJSONObject(i);
            if (d == null || !to.equals(d.optString("id"))) continue;
            int[] own = PortalJump.colours(d);
            if (own.length > 0) {
                top.name.setTextColor(own[own.length / 2]);
                desk.bar.colours(own);
            }
            if (!"online".equals(d.optString("state"))) {
                if (watched) desk.keys.lost();
                watched = false;
                top.word.setText("asleep".equals(d.optString("state")) ? R.string.portal_jump_asleep : R.string.portal_jump_away);
            } else if (!watched) {
                top.word.setText("");
                watch();
            }
        }
    }

    private void names(boolean open) {
        jump.setVisibility(open ? View.VISIBLE : View.GONE);
        outside.setVisibility(open ? View.VISIBLE : View.GONE);
        if (open) jump.drop();
    }

    private void jump(PortalJump.Other other) {
        startActivity(intent(this, other.id, other.name));
        finish();
        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
    }

    /** While "Orbit" or "Pan" is lit, a finger on the trackpad holds that button and turns the view. */
    private boolean turned(MotionEvent e, float density) {
        int action = e.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN && desk != null && desk.keys.dragging() != null) {
            turns = desk.keys.dragStart();
            turnX = e.getX();
            turnY = e.getY();
            waiting.button(turns, true);
            return true;
        }
        if (turns.isEmpty()) return false;
        if (action == MotionEvent.ACTION_MOVE) {
            waiting.move((e.getX() - turnX) / density * 1.6, (e.getY() - turnY) / density * 1.6);
            turnX = e.getX();
            turnY = e.getY();
        } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            turnEnd();
        }
        return true;
    }

    private void turnEnd() {
        if (turns.isEmpty() || desk == null) return;
        waiting.button(turns, false);
        turns = "";
        desk.keys.dragEnd();
        desk.keys.clicked();
    }

    // ---------------------------------------------------------------- the plain page

    private void plain() {
        desk.bar.close();
        desk = null;
        build(computer);
        typing.hide(hiddenByField);
        box.requestFocus();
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

    /** How fast he has it for this computer. */
    private double paced = 1;

    /** The touchpad stays usable while the keyboard is open. A click first sends what was said, then locks it. */
    private void touch(PortalSkin.Pad surface) {
        double start = PortalPace.start(PortalPace.wide(this, to), false);
        pad = new PortalPad(new PortalPad.Out() {
            @Override public void move(double dx, double dy) {
                waiting.move(dx, dy);
            }

            @Override public void pace(@Nullable Double dx) {
                if (dx == null) {
                    PortalPace.keep(PortalTypeActivity.this, to, false, paced);
                    pad.pace = start * PortalPace.of(PortalTypeActivity.this, to, false);
                    surface.postDelayed(() -> surface.say(""), 900);
                    return;
                }
                paced = PortalPace.slid(paced, dx);
                pad.pace = start * paced;
                surface.say(getString(R.string.portal_pace_now, PortalPace.percent(paced)));
            }

            @Override public void scroll(int dx, int dy) {
                waiting.scroll(dx, dy);
            }

            @Override public void button(String which, boolean down) {
                if (down) {
                    if (typing != null) typing.leaveSpot();         // it goes where the pointer was typing
                }
                waiting.button(which, down);
                if (!down && desk != null) desk.keys.clicked();
            }
        });
        paced = PortalPace.of(this, to, false);
        pad.pace = start * paced;
        float density = getResources().getDisplayMetrics().density;
        PortalGlow glow = new PortalGlow(surface);
        surface.setOnTouchListener((v, e) -> {
            glow.attached();
            glow.touch(e);
            int action = e.getActionMasked(), i = e.getActionIndex();
            long t = e.getEventTime();
            if (turned(e, density)) {
                v.getParent().requestDisallowInterceptTouchEvent(true);
                surface.at(e.getX(), e.getY());
                if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) surface.at(-1, -1);
                return true;
            }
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
                if (!isDestroyed()) wrong(getString(R.string.portal_type_pad_failed, computer, why));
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
                wrong(getString(R.string.portal_type_failed, why));
                if (desk == null) typing.failed(words);
                else if (!words.isEmpty() && desk.keys.draft().isEmpty()) desk.keys.draft(words);
            });
        });
    }

    private void wrong(String words) {
        if (desk == null) {
            status.setText(words);
            return;
        }
        top.word.setText(words);
        main.removeCallbacks(quiet);
        main.postDelayed(quiet, 5000);
    }

    private final Runnable quiet = () -> top.word.setText("");

    @Override public void say(int words) {
        status.setText(words);
    }

    /** What is hidden is not screenshotted either. */
    @Override public void secret(boolean on) {
        if (desk != null) {
            desk.bar.secret(on);
        } else {
            secretKey.setSelected(on);
            secretKey.setText(on ? R.string.portal_type_hidden_on : R.string.portal_type_hidden);
            status.setText(on ? R.string.portal_type_hint_hidden : R.string.portal_type_hint);
        }
        if (on) getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SECURE);
    }

    /** Another program came in front over there, or the computer went away. UI thread. */
    private void event(String json) {
        if (isDestroyed()) return;
        try {
            JSONObject in = new JSONObject(json);
            if (desk != null) {
                omnibar(in);
                return;
            }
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

    private void omnibar(JSONObject in) {
        String name = in.optString("name");
        if ("devices".equals(name)) {
            devices(in.optJSONArray("data"));
            return;
        }
        JSONObject d = in.optJSONObject("data");
        if (d == null || desk == null) return;
        if ("media".equals(name)) loud.heard(d);
        else if ("field".equals(name) && to.equals(d.optString("id"))) {
            String field = d.optString("field");
            if ("none".equals(field)) {
                // The field was left: the keyboard goes too.
                if (auto && desk.keys.draft().isEmpty() && !desk.keys.armed()) finish();
            } else if ("password".equals(field) != hiddenByField) {
                hiddenByField = !hiddenByField;
                secret(hiddenByField);
            }
        } else if (name.startsWith("bar") && to.equals(d.optString("to"))) {
            String why = PortalOmniDesk.heard(desk, name, d);
            if (why != null) wrong(why);
        }
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (desk == null) return;
        LEFT.remove(to);                        // it still stands in the box
        if (!watched) watch();
        loud.to(to, computer);
    }

    /** Out of sight nothing is held over there, and it need not tell of its windows. */
    @Override
    protected void onStop() {
        if (desk != null) {
            loud.to("", "");
            turnEnd();
            desk.keys.letGo();
            String words = desk.keys.draft();
            if (!words.isEmpty() && !hiddenByField) LEFT.put(to, words);
            watched = false;
            ask("{\"cmd\":\"bar_watch\",\"args\":{\"to\":" + JSONObject.quote(to) + ",\"on\":false}}", reply -> { });
        }
        super.onStop();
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
        if (desk != null) desk.bar.close();
        main.removeCallbacksAndMessages(null);
        out.shutdown();                         // what was handed over still goes
        if (hub != null) {
            hub.engine.removeListener(events);
            hub.release();
        }
        super.onDestroy();
    }
}
