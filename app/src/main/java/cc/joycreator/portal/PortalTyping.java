package cc.joycreator.portal;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.inputmethod.BaseInputConnection;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InputConnectionWrapper;

import androidx.annotation.Nullable;
import androidx.appcompat.widget.AppCompatEditText;

import com.fadcam.R;

import org.json.JSONObject;

import java.util.List;

/**
 * The box one types or speaks into, for a computer: the typing screen and the live screen both hold one. It reads what
 * the keyboard does, {@link TextSettler} decides what goes, and the {@link Host} carries it there. UI thread.
 */
final class PortalTyping {

    interface Host {
        /** Send these in order. When they do not all arrive, call {@link #failed} with the words. */
        void carry(List<JSONObject> events, String words);

        /** A word on how it stands, from the strings. */
        void say(int words);

        /** The box became a hidden one, or an ordinary one again. */
        void secret(boolean on);
    }

    private static final long LOOK_MS = 150;
    /** What a keyboard's cursor can move through: it is never sent (see {@link TextSettler}). */
    private static final String LEAD = "                                        ";
    private static final String TAIL = "\n\n\n\n\n\n\n\n\n\n\n\n\n\n\n\n\n\n\n\n";

    final AppCompatEditText box;
    private final Host host;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final TextSettler settler = new TextSettler();
    private final Runnable look = this::look;
    private boolean quiet, hidden, ready;

    PortalTyping(Context c, Host host) {
        this.host = host;
        box = new Box(c);
        box.setTypeface(PortalSkin.plex(c));
        box.setTextColor(PortalSkin.INK);
        box.setHintTextColor(PortalSkin.FAINT);
        box.setGravity(Gravity.TOP | Gravity.START);
        box.setTextSize(18);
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
        ready = true;
    }

    boolean hidden() {
        return hidden;
    }

    boolean pending() {
        return settler.pending();
    }

    /** What stands in the box goes now. */
    void send() {
        send(settler.flush());
    }

    /** A click over there: what was typed goes first, and is never corrected after. */
    void leaveSpot() {
        send(settler.flush());
        lock();
    }

    /** The place to type over there is gone: words not sent stay here and go only on Enter. */
    void keep() {
        failed(words(settler.lock()));
    }

    /** Leaving or a call: finished words go, composing ones stay in the box. No ticking while nobody looks. */
    void rest() {
        changed();
        if (!hidden && !composingNow()) send(settler.flush());
        main.removeCallbacks(look);
    }

    void close() {
        main.removeCallbacks(look);
    }

    /** Says what the keyboard does that a text watcher does not hear. */
    private final class Box extends AppCompatEditText {
        Box(Context c) {
            super(c);
        }

        @Override
        protected void onSelectionChanged(int from, int to_) {
            super.onSelectionChanged(from, to_);
            if (ready) changed();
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
            PortalTyping.this.key(name);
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
            c.drawText(getContext().getString(R.string.portal_type_box), getPaddingLeft(), getPaddingTop() - p.ascent(), p);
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
    }

    /** Switch between the ordinary box and the hidden one. Words not yet sent stay in the box. */
    void hide(boolean on) {
        String words = words(settler.lock());
        hidden = on;
        host.secret(on);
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
    void changed() {
        if (quiet) return;
        Editable text = box.getText();
        if (text == null) return;
        int from = BaseInputConnection.getComposingSpanStart(text);
        int end = BaseInputConnection.getComposingSpanEnd(text);
        int anchor = android.text.Selection.getSelectionStart(text), cursor = android.text.Selection.getSelectionEnd(text);
        if (anchor < 0 || cursor < 0) anchor = cursor = text.length();
        settler.feed(text.toString(), anchor, cursor, from >= 0 && end > from, SystemClock.elapsedRealtime());
        if (!hidden && settler.pending()) host.say(R.string.portal_type_hint);
        main.removeCallbacks(look);
        main.postDelayed(look, LOOK_MS);
    }

    private void look() {
        changed();
        long now = SystemClock.elapsedRealtime();
        if (!hidden) send(settler.poll(now));
        if (settler.stale(now) || settler.worn(now)) lock();
    }

    void enter() {
        key("enter");
    }

    void backspace() {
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
    void key(String name) {
        send(settler.flush());
        host.carry(PortalTyper.key(name), "");
        lock();
    }

    private void send(@Nullable TextSettler.Edit edit) {
        if (edit == null) return;
        host.carry(PortalTyper.events(edit), edit.text);
        host.say(R.string.portal_type_sent);
    }

    /** The computer may have part of it: keep the words here, send nothing by itself, correct nothing over there. */
    void failed(String words) {
        String now = words(settler.lock());
        String keep = now.contains(words) ? now : words + now;
        settler.failed(keep);
        String lead = hidden ? "" : LEAD;
        show(lead + keep + (hidden ? "" : TAIL), lead.length() + keep.length());
    }

    void lock() {
        String rest = settler.lock();
        int cursor = settler.startCaret() + words(rest).length();
        Editable text = box.getText();
        if (text == null || text.toString().equals(rest) && box.getSelectionEnd() == cursor) return;
        show(rest, cursor);
        changed();
    }

    private boolean composingNow() {
        Editable text = box.getText();
        return text != null && BaseInputConnection.getComposingSpanStart(text) >= 0
                && BaseInputConnection.getComposingSpanEnd(text) > BaseInputConnection.getComposingSpanStart(text);
    }
}
