package cc.joycreator.portal;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.view.inputmethod.BaseInputConnection;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InputConnectionWrapper;
import android.widget.Button;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.AppCompatEditText;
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
public final class PortalTypeActivity extends AppCompatActivity {

    private static final String TO = "to";
    private static final String NAME = "name";
    /** Opened because a text field was tapped over there; and that field is a password. */
    private static final String AUTO = "auto";
    private static final String SECRET = "secret";
    private static final long LOOK_MS = 150;
    /** What a keyboard's cursor can move through: it is never sent (see {@link TextSettler}). */
    private static final String LEAD = "                                        ";
    private static final String TAIL = "\n\n\n\n\n\n\n\n\n\n\n\n\n\n\n\n\n\n\n\n";

    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService out = Executors.newSingleThreadExecutor();
    private final TextSettler settler = new TextSettler();
    private final Runnable look = this::look;
    private final PortalPad.Queue waiting = new PortalPad.Queue(work -> {
        if (!out.isShutdown()) out.execute(work);
    }, this::pointer);
    private PortalPad pad;
    private String computer = "";
    private PortalHub hub;
    private String to;
    private Box box;
    private TextView status;
    private boolean quiet;
    private boolean hidden;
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

    /** Says what the keyboard does that a text watcher does not hear. */
    private final class Box extends AppCompatEditText {
        Box(Context c) {
            super(c);
        }

        @Override
        protected void onSelectionChanged(int from, int to_) {
            super.onSelectionChanged(from, to_);
            if (box != null) changed();
        }

        /** Up and down mean the computer's own lines; so does a sideways move that runs out of room here. */
        @Override
        public boolean onKeyDown(int code, KeyEvent e) {
            if (!hidden) {
                if (code == KeyEvent.KEYCODE_DPAD_UP) return arrow("up");
                if (code == KeyEvent.KEYCODE_DPAD_DOWN) return arrow("down");
                if (code == KeyEvent.KEYCODE_DPAD_LEFT && getSelectionEnd() <= 0) return arrow("left");
                if (code == KeyEvent.KEYCODE_DPAD_RIGHT && getSelectionEnd() >= length()) return arrow("right");
            }
            return super.onKeyDown(code, e);
        }

        private boolean arrow(String name) {
            PortalTypeActivity.this.key(name);
            return true;
        }

        /** The box is never empty (filler), so its own hint would not show. */
        @Override
        protected void onDraw(android.graphics.Canvas c) {
            super.onDraw(c);
            CharSequence text = getText();
            if (hidden || text == null || !text.toString().equals(settler.start()) || getScrollY() != 0) return;
            android.graphics.Paint p = getPaint();
            int was = p.getColor();
            p.setColor(PortalSkin.FAINT);
            c.drawText(getString(R.string.portal_type_box), getPaddingLeft(), getPaddingTop() - p.ascent(), p);
            p.setColor(was);
        }

        @Override
        public InputConnection onCreateInputConnection(EditorInfo info) {
            InputConnection in = super.onCreateInputConnection(info);
            if (in == null) return null;
            return new InputConnectionWrapper(in, true) {
                @Override public boolean finishComposingText() {
                    boolean done = super.finishComposingText();
                    changed();
                    return done;
                }

                @Override public boolean setComposingRegion(int start, int end) {
                    boolean done = super.setComposingRegion(start, end);
                    changed();
                    return done;
                }

                @Override public boolean deleteSurroundingText(int before, int after) {
                    if (before > 0 && length() == 0) {
                        key("backspace");
                        return true;
                    }
                    return super.deleteSurroundingText(before, after);
                }

                @Override public boolean sendKeyEvent(KeyEvent e) {
                    if (e.getKeyCode() == KeyEvent.KEYCODE_DEL && length() == 0) {
                        if (e.getAction() == KeyEvent.ACTION_DOWN) key("backspace");
                        return true;
                    }
                    return super.sendKeyEvent(e);
                }
            };
        }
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
        WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView()).setAppearanceLightStatusBars(false);
        WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView()).setAppearanceLightNavigationBars(false);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE
                | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        computer = name;
        auto = getIntent().getBooleanExtra(AUTO, false);
        build(name);
        hiddenByField = getIntent().getBooleanExtra(SECRET, false);
        hide(hiddenByField);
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

        box = new Box(this);
        box.setTypeface(PortalSkin.plex(this));
        box.setTextColor(PortalSkin.INK);
        box.setHintTextColor(PortalSkin.FAINT);
        box.setGravity(Gravity.TOP | Gravity.START);
        box.setTextSize(18);
        PortalSkin.Lines edge = new PortalSkin.Lines(this, PortalSkin.Icon.NONE, false);
        edge.field = true;
        box.setBackground(edge);
        box.setPadding(dp(16), dp(10), dp(16), dp(10));
        box.setSaveEnabled(false);              // never written to a saved state
        box.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(Editable s) {
                changed();
            }
        });
        box.setOnEditorActionListener((v, action, e) -> {
            if (e != null && e.getAction() != KeyEvent.ACTION_DOWN) return true;
            enter();
            return true;
        });

        View[] keys = {
                key(R.string.portal_key_left, PortalSkin.Icon.LEFT, v -> key("left")),
                key(R.string.portal_key_up, PortalSkin.Icon.UP, v -> key("up")),
                key(R.string.portal_key_down, PortalSkin.Icon.DOWN, v -> key("down")),
                key(R.string.portal_key_right, PortalSkin.Icon.RIGHT, v -> key("right")),
                key(R.string.portal_key_backspace, PortalSkin.Icon.BACKSPACE, v -> backspace())};
        Button secret = PortalSkin.button(this, getString(R.string.portal_type_hidden), PortalSkin.Icon.NONE, false);
        secret.setContentDescription(getString(R.string.portal_type_hidden_long));
        secretKey = secret;
        secret.setOnClickListener(v -> {
            hiddenByField = false;
            hide(!hidden);
        });
        Button enterKey = PortalSkin.button(this, getString(R.string.portal_type_enter), PortalSkin.Icon.NONE, false);
        enterKey.setOnClickListener(v -> enter());
        Button sendKey = PortalSkin.button(this, getString(R.string.portal_type_send), PortalSkin.Icon.NONE, true);
        sendKey.setOnClickListener(v -> send(settler.flush()));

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
                    send(settler.flush());      // it goes where the pointer was typing
                    lock();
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

    /** A hidden field is not learned from, not shown, not screenshotted, and goes only on Send or Enter. */
    private void kind() {
        int type = hidden ? InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD
                : InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
                | InputType.TYPE_TEXT_FLAG_AUTO_CORRECT | InputType.TYPE_TEXT_FLAG_MULTI_LINE;
        box.setInputType(type);
        box.setSingleLine(false);
        box.setImeOptions(EditorInfo.IME_ACTION_SEND | EditorInfo.IME_FLAG_NO_EXTRACT_UI
                | (hidden ? EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING : 0));
        box.setRawInputType(type & ~InputType.TYPE_TEXT_FLAG_MULTI_LINE);   // so the keyboard shows Send
        if (hidden) getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SECURE);
    }

    /** Switch between the ordinary box and the hidden one. Words not yet sent stay in the box. */
    private void hide(boolean on) {
        String words = words(settler.lock());
        hidden = on;
        secretKey.setSelected(on);
        secretKey.setText(on ? R.string.portal_type_hidden_on : R.string.portal_type_hidden);
        status.setText(on ? R.string.portal_type_hint_hidden : R.string.portal_type_hint);
        kind();
        settler.pad(on ? "" : LEAD, on ? "" : TAIL);
        show((on ? "" : LEAD) + words + (on ? "" : TAIL), settler.startCaret() + words.length());
        changed();
    }

    /** The words in a locked box, without the filler around them. */
    private String words(String locked) {
        int from = settler.startCaret(), to = locked.length() - (settler.start().length() - from);
        return locked.substring(Math.min(from, to), to);
    }

    /** Put this in the box without it counting as typing. The filler before is drawn all but flat. */
    private void show(String text, int cursor) {
        android.text.SpannableString s = new android.text.SpannableString(text);
        int lead = Math.min(settler.startCaret(), text.length());
        if (lead > 0) s.setSpan(new android.text.style.ScaleXSpan(0.02f), 0, lead, 0);
        quiet = true;
        box.setText(s);
        box.setSelection(Math.min(cursor, text.length()));
        quiet = false;
        box.invalidate();
    }

    /** Read the box as it really is, composing or not. */
    private void changed() {
        if (quiet) return;
        Editable text = box.getText();
        if (text == null) return;
        int from = BaseInputConnection.getComposingSpanStart(text);
        int end = BaseInputConnection.getComposingSpanEnd(text);
        int anchor = android.text.Selection.getSelectionStart(text), cursor = android.text.Selection.getSelectionEnd(text);
        if (anchor < 0 || cursor < 0) anchor = cursor = text.length();
        settler.feed(text.toString(), anchor, cursor, from >= 0 && end > from, SystemClock.elapsedRealtime());
        if (!hidden && settler.pending()) status.setText(R.string.portal_type_hint);
        main.removeCallbacks(look);
        main.postDelayed(look, LOOK_MS);
    }

    private void look() {
        changed();
        long now = SystemClock.elapsedRealtime();
        if (!hidden) send(settler.poll(now));
        if (settler.stale(now) || settler.worn(now)) lock();
    }

    private void enter() {
        key("enter");
    }

    private void backspace() {
        Editable text = box.getText();
        if (text == null || text.length() == 0) {
            key("backspace");
            return;
        }
        int a = box.getSelectionStart(), b = box.getSelectionEnd();
        if (a != b) {
            text.delete(Math.min(a, b), Math.max(a, b));
        } else if (b > 0) {
            List<String> letters = TextSettler.letters(text.subSequence(0, b).toString());
            text.delete(b - letters.get(letters.size() - 1).length(), b);
        }
    }

    /** A key that goes through: what stands in the box goes first, and nothing before it is corrected after. */
    private void key(String name) {
        send(settler.flush());
        carry(PortalTyper.key(name), "");
        lock();
    }

    private void send(@Nullable TextSettler.Edit edit) {
        if (edit == null) return;
        carry(PortalTyper.events(edit), edit.text);
        status.setText(R.string.portal_type_sent);
    }

    private void carry(List<JSONObject> list, String words) {
        if (out.isShutdown()) return;
        waiting.seal();                         // what the touchpad does next stays behind these
        PortalEngine engine = hub.engine;
        out.execute(() -> {
            String why = PortalTyper.send(engine::command, to, list, Thread::sleep);
            if (!why.isEmpty()) main.post(() -> failed(words, why));
        });
    }

    /** The computer may have part of it: keep the words here, send nothing by itself, correct nothing over there. */
    private void failed(String words, String why) {
        if (isDestroyed()) return;
        status.setText(getString(R.string.portal_type_failed, why));
        String now = words(settler.lock());
        String keep = now.contains(words) ? now : words + now;
        settler.failed(keep);
        String lead = hidden ? "" : LEAD;
        show(lead + keep + (hidden ? "" : TAIL), lead.length() + keep.length());
    }

    private void lock() {
        String rest = settler.lock();
        int cursor = settler.startCaret() + words(rest).length();
        Editable text = box.getText();
        if (text == null || text.toString().equals(rest) && box.getSelectionEnd() == cursor) return;
        show(rest, cursor);
        changed();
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
                if ("password".equals(field) && !hidden) {
                    hiddenByField = true;
                    hide(true);
                } else if ("text".equals(field) && hiddenByField) {
                    hiddenByField = false;
                    hide(false);
                } else if ("none".equals(field) && auto && !settler.pending()) {
                    finish();                   // the field was left: the keyboard goes too
                }
            } else if ("focus".equals(in.optString("name"))) {
                JSONObject d = in.getJSONObject("data");
                if (!to.equals(d.optString("id"))) return;
                String app = d.optString("app");
                if (!front.isEmpty() && !front.equals(app)) lock();   // the first word of it changes nothing
                front = app;
            }
        } catch (JSONException e) {
            com.fadcam.FLog.w("Portal", "an event could not be read");
        }
    }

    @Override
    protected void onPause() {
        // Leaving or a call: finished words go, composing ones stay in the box, nothing is held down.
        if (box != null) {
            changed();
            if (!hidden && !composingNow()) send(settler.flush());
        }
        main.removeCallbacks(look);             // no ticking while nobody looks
        if (pad != null) pad.cancel();          // nothing stays held over there
        super.onPause();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (box != null) changed();
    }

    private boolean composingNow() {
        Editable text = box.getText();
        return text != null && BaseInputConnection.getComposingSpanStart(text) >= 0
                && BaseInputConnection.getComposingSpanEnd(text) > BaseInputConnection.getComposingSpanStart(text);
    }

    @Override
    protected void onDestroy() {
        main.removeCallbacks(look);
        out.shutdown();                         // what was handed over still goes
        if (hub != null) {
            hub.engine.removeListener(events);
            hub.release();
        }
        super.onDestroy();
    }
}
