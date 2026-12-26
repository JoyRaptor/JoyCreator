package cc.joycreator.portal;

import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.inputmethod.BaseInputConnection;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InputConnectionWrapper;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.LinearLayout;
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

import java.util.ArrayList;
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
    private static final long LOOK_MS = 150;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService out = Executors.newSingleThreadExecutor();
    private final TextSettler settler = new TextSettler();
    private final Runnable look = this::look;
    private PortalHub hub;
    private String to;
    private Box box;
    private TextView status;
    private boolean quiet;
    private boolean hidden;
    private String front = "";
    private final PortalEngine.Listener events = json -> main.post(() -> event(json));

    public static Intent intent(@NonNull Context c, @NonNull String to, @NonNull String name) {
        return new Intent(c, PortalTypeActivity.class).putExtra(TO, to).putExtra(NAME, name);
    }

    /** Says what the keyboard does that a text watcher does not hear. */
    private final class Box extends AppCompatEditText {
        Box(Context c) {
            super(c);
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
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE
                | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);

        LinearLayout root = column(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.rgb(5, 3, 15));
        root.setPadding(dp(12), dp(8), dp(12), dp(8));
        TextView title = new TextView(this);
        title.setText(getString(R.string.portal_type_into, name));
        title.setTextColor(Color.WHITE);
        title.setTextSize(20);
        root.addView(title);
        status = new TextView(this);
        status.setTextColor(Color.rgb(195, 191, 218));
        status.setText(R.string.portal_type_hint);
        root.addView(status);

        box = new Box(this);
        box.setTextColor(Color.WHITE);
        box.setHintTextColor(Color.rgb(120, 116, 145));
        box.setHint(R.string.portal_type_box);
        box.setGravity(Gravity.TOP | Gravity.START);
        box.setTextSize(18);
        box.setSaveEnabled(false);              // never written to a saved state
        kind();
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
        root.addView(box, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));

        CheckBox secret = new CheckBox(this);
        secret.setText(R.string.portal_type_hidden);
        secret.setTextColor(Color.WHITE);
        secret.setOnCheckedChangeListener((b, on) -> {
            lock();
            hidden = on;
            kind();
        });
        root.addView(secret);

        LinearLayout arrows = column(LinearLayout.HORIZONTAL);
        button(arrows, "←", R.string.portal_key_left, v -> key("left"));
        button(arrows, "↑", R.string.portal_key_up, v -> key("up"));
        button(arrows, "↓", R.string.portal_key_down, v -> key("down"));
        button(arrows, "→", R.string.portal_key_right, v -> key("right"));
        root.addView(arrows);
        LinearLayout actions = column(LinearLayout.HORIZONTAL);
        button(actions, "⌫", R.string.portal_key_backspace, v -> backspace());
        button(actions, getString(R.string.portal_type_send), R.string.portal_type_send, v -> send(settler.flush()));
        button(actions, getString(R.string.portal_type_enter), R.string.portal_type_enter, v -> enter());
        root.addView(actions);
        setContentView(root);
        ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
            Insets i = insets.getInsets(WindowInsetsCompat.Type.systemBars()
                    | WindowInsetsCompat.Type.displayCutout() | WindowInsetsCompat.Type.ime());
            v.setPadding(i.left + dp(12), i.top + dp(8), i.right + dp(12), i.bottom + dp(8));
            return WindowInsetsCompat.CONSUMED;
        });
        box.requestFocus();
        hub.engine.addListener(events);
    }

    private int dp(int n) {
        return Math.round(n * getResources().getDisplayMetrics().density);
    }

    private LinearLayout column(int orientation) {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(orientation);
        return l;
    }

    private void button(LinearLayout row, String text, int label, View.OnClickListener act) {
        Button b = new Button(this);
        b.setText(text);
        b.setContentDescription(getString(label));
        b.setTooltipText(getString(label));
        b.setOnClickListener(act);
        row.addView(b, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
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

    /** Read the box as it really is, composing or not. */
    private void changed() {
        if (quiet) return;
        Editable text = box.getText();
        if (text == null) return;
        int from = BaseInputConnection.getComposingSpanStart(text);
        int end = BaseInputConnection.getComposingSpanEnd(text);
        settler.feed(text.toString(), from >= 0 && end > from, SystemClock.elapsedRealtime());
        main.removeCallbacks(look);
        main.postDelayed(look, LOOK_MS);
    }

    private void look() {
        changed();
        long now = SystemClock.elapsedRealtime();
        if (!hidden) send(settler.poll(now));
        if (settler.stale(now)) lock();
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
        List<String> letters = TextSettler.letters(text.toString());
        text.delete(text.length() - letters.get(letters.size() - 1).length(), text.length());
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
        Editable text = box.getText();
        String now = text == null ? "" : text.toString();
        String keep = now.contains(words) ? now : words + now;
        quiet = true;
        box.setText(keep);
        box.setSelection(keep.length());
        quiet = false;
        settler.failed(keep);
    }

    private void lock() {
        String rest = settler.lock();
        Editable text = box.getText();
        if (text == null || text.toString().equals(rest)) return;
        quiet = true;
        box.setText(rest);
        box.setSelection(rest.length());
        quiet = false;
        changed();
    }

    /** Another program came in front over there, or the computer went away. UI thread. */
    private void event(String json) {
        if (isDestroyed()) return;
        try {
            JSONObject in = new JSONObject(json);
            if ("focus".equals(in.optString("name"))) {
                JSONObject d = in.getJSONObject("data");
                if (!to.equals(d.optString("id"))) return;
                String app = d.optString("app");
                if (!front.equals(app)) lock();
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
