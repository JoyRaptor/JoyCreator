package cc.joycreator.portal;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.text.InputType;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.BaseInputConnection;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InputMethodManager;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.graphics.PathParser;

import com.fadcam.R;

import java.util.ArrayList;
import java.util.List;

/**
 * What stands under the picture of a locked computer (portal/LOCKSCREEN.md): number keys of our own, so that no keyboard app
 * ever sees the PIN; "ABC" brings the phone's keyboard for a password. Each key goes at once and nothing is kept: this knows how
 * many were pressed, not which. When one cannot type there, one line says why and one button does what helps.
 */
@SuppressLint("ViewConstructor")
final class PortalLockBox extends ViewGroup {

    interface Out {
        /** One character, sealed and sent at once. */
        void typed(String character);

        void backspace();

        void enter();

        /** Windows' own "Sign-in options". */
        void other();

        /** The one button of a state without keys. */
        void help(At at);
    }

    /** Keys to press / someone else sits there / a permission box shows / this phone was not allowed / two quiet minutes / the link broke. */
    enum At {OPEN, TAKEN, ASKING, UNTICKED, QUIET, LOST}

    private static final String[] FACES = {"1", "2", "3", "back", "4", "5", "6", "abc", "7", "8", "9", "other", "0", "enter"};
    private static final int KEY = 52, GAP = 6, LINE = 44, MOST = 440;
    private final Out out;
    private final String computer;
    private final Dots dots;
    private final List<Key> keys = new ArrayList<>();
    private final TextView words, help;
    private final float dp;
    private At at = At.OPEN;
    private boolean letters;

    PortalLockBox(Context c, String computer, Out out) {
        super(c);
        this.out = out;
        this.computer = computer;
        dp = c.getResources().getDisplayMetrics().density;
        dots = new Dots(c);
        addView(dots);
        for (String face : FACES) {
            Key k = new Key(c, face);
            k.setOnClickListener(v -> press(face));
            keys.add(k);
            addView(k);
        }
        words = new TextView(c);
        words.setTypeface(PortalSkin.plex(c));
        words.setTextColor(PortalSkin.INK);
        words.setTextSize(16);
        words.setGravity(Gravity.CENTER);
        words.setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_POLITE);
        addView(words);
        help = new TextView(c);
        help.setTypeface(PortalSkin.plex(c));
        help.setTextColor(0xFFFFFFFF);
        help.setTextSize(16);
        help.setGravity(Gravity.CENTER);
        help.setPadding(Math.round(28 * dp), 0, Math.round(28 * dp), 0);
        android.graphics.drawable.GradientDrawable lit = new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TL_BR, new int[]{0xFFFF4F9A, 0xFF7A3CF0});
        lit.setCornerRadius(24 * dp);
        help.setBackground(lit);
        help.setOnClickListener(v -> out.help(at));
        addView(help);
        setPadding(Math.round(8 * dp), 0, Math.round(8 * dp), Math.round(8 * dp));
        show(At.OPEN);
    }

    void show(At now) {
        at = now;
        if (now != At.OPEN) letters(false);
        dots.count(0);
        int say = now == At.TAKEN ? R.string.portal_lock_taken : now == At.ASKING ? R.string.portal_lock_asking
                : now == At.UNTICKED ? R.string.portal_lock_unticked : now == At.QUIET ? R.string.portal_lock_quiet : R.string.portal_lock_lost;
        int does = now == At.UNTICKED ? R.string.portal_lock_set_up : now == At.QUIET ? R.string.portal_lock_again
                : now == At.LOST ? R.string.portal_lock_retry : 0;
        words.setText(now == At.OPEN ? "" : getContext().getString(say, computer));
        if (does != 0) help.setText(does);
        words.setVisibility(now == At.OPEN ? GONE : VISIBLE);
        help.setVisibility(does == 0 ? GONE : VISIBLE);
        requestLayout();
    }

    private void press(String face) {
        switch (face) {
            case "back":
                dots.count(dots.count - 1);
                out.backspace();
                break;
            case "enter":
                dots.count(0);
                out.enter();
                break;
            case "other":
                dots.count(0);
                out.other();
                break;
            case "abc":
                letters(!letters);
                break;
            default:
                dots.count(dots.count + 1);
                out.typed(face);
        }
    }

    /** The phone's own keyboard, for a password. */
    private void letters(boolean on) {
        if (letters == on) return;
        letters = on;
        InputMethodManager m = (InputMethodManager) getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
        if (on) {
            dots.requestFocus();
            dots.post(() -> {
                if (letters && m != null) m.showSoftInput(dots, 0);
            });
        } else {
            if (m != null) m.hideSoftInputFromWindow(getWindowToken(), 0);
            dots.clearFocus();
        }
        requestLayout();
    }

    /** The keyboard went away: the number keys come back. */
    void keyboard(boolean out_) {
        if (!out_) letters(false);
    }

    boolean writing() {
        return letters;
    }

    private Key key(String face) {
        for (Key k : keys) if (k.face.equals(face)) return k;
        throw new IllegalArgumentException(face);
    }

    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        int w = Math.min(MeasureSpec.getSize(widthSpec), Math.round(MOST * dp));
        float high = at == At.OPEN ? letters ? LINE + 4 : LINE + 4 * KEY + 3 * GAP : 0;
        words.measure(MeasureSpec.makeMeasureSpec(w - Math.round(40 * dp), MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
        help.measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.AT_MOST), MeasureSpec.makeMeasureSpec(Math.round(48 * dp), MeasureSpec.EXACTLY));
        if (at != At.OPEN) high = (words.getMeasuredHeight() + (help.getVisibility() == VISIBLE ? help.getMeasuredHeight() : 0)) / dp + 32;
        setMeasuredDimension(w, Math.round(high * dp) + getPaddingBottom());
    }

    private static void put(View v, float x, float y, float w, float h) {
        v.measure(MeasureSpec.makeMeasureSpec(Math.round(w), MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(Math.round(h), MeasureSpec.EXACTLY));
        v.layout(Math.round(x), Math.round(y), Math.round(x) + v.getMeasuredWidth(), Math.round(y) + v.getMeasuredHeight());
    }

    @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
        float x = getPaddingLeft(), w = r - l - x - getPaddingRight(), gap = GAP * dp, high = KEY * dp, each = (w - 3 * gap) / 4;
        boolean open = at == At.OPEN;
        dots.setVisibility(open ? VISIBLE : GONE);
        for (Key k : keys) k.setVisibility(open && (!letters || k.face.equals("abc")) ? VISIBLE : GONE);
        if (!open) {
            put(words, x + 12 * dp, 8 * dp, w - 24 * dp, words.getMeasuredHeight());
            if (help.getVisibility() == VISIBLE) put(help, x + (w - help.getMeasuredWidth()) / 2, words.getMeasuredHeight() + 20 * dp, help.getMeasuredWidth(), help.getMeasuredHeight());
            return;
        }
        if (letters) {
            put(dots, x, 0, w - 64 * dp, LINE * dp);
            put(key("abc"), x + w - 56 * dp, 0, 56 * dp, LINE * dp);
            return;
        }
        put(dots, x, 0, w, LINE * dp);
        float y = LINE * dp;
        for (int i = 0; i < 12; i++) put(key(FACES[i]), x + i % 4 * (each + gap), y + i / 4 * (high + gap), each, high);
        put(key("0"), x, y + 3 * (high + gap), 3 * each + 2 * gap, high);
        put(key("enter"), x + 3 * (each + gap), y + 3 * (high + gap), each, high);
    }

    /** How many were pressed, as lights. It is also what the phone's keyboard writes to; it holds no text. */
    private final class Dots extends View {
        int count;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        Dots(Context c) {
            super(c);
            setFocusable(true);
            setFocusableInTouchMode(true);
            if (android.os.Build.VERSION.SDK_INT >= 26) setImportantForAutofill(IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
            paint.setTypeface(PortalSkin.plex(c));
            paint.setTextAlign(Paint.Align.CENTER);
            setContentDescription(c.getString(R.string.portal_lock_pin));
        }

        void count(int n) {
            count = Math.max(0, n);
            invalidate();
        }

        @Override public boolean onCheckIsTextEditor() {
            return letters;
        }

        @Override public InputConnection onCreateInputConnection(@NonNull EditorInfo info) {
            if (!letters) return null;
            info.inputType = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS;
            info.imeOptions = EditorInfo.IME_ACTION_GO | EditorInfo.IME_FLAG_NO_EXTRACT_UI | EditorInfo.IME_FLAG_NO_FULLSCREEN
                    | EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING;
            PortalKeyFeed feed = new PortalKeyFeed(new PortalKeyFeed.Out() {
                @Override public void typed(String character) {
                    count(count + 1);
                    out.typed(character);
                }

                /** Pasted or filled in: not here. */
                @Override public void text(String all) { }

                @Override public void backspace() {
                    press("back");
                }
            });
            return new BaseInputConnection(this, false) {
                @Override public boolean commitText(CharSequence text, int cursor) {
                    feed.commit(text.toString());
                    return true;
                }

                @Override public boolean setComposingText(CharSequence text, int cursor) {
                    feed.composing(text.toString());
                    return true;
                }

                @Override public boolean finishComposingText() {
                    feed.finish();
                    return true;
                }

                @Override public boolean deleteSurroundingText(int before, int after) {
                    feed.delete(before);
                    return true;
                }

                @Override public boolean performEditorAction(int action) {
                    press("enter");
                    return true;
                }
            };
        }

        /** A keyboard one plugs in, and phone keyboards that send keys. */
        @Override public boolean onKeyDown(int code, KeyEvent e) {
            if (at != At.OPEN) return super.onKeyDown(code, e);
            if (code == KeyEvent.KEYCODE_DEL) {
                press("back");
                return true;
            }
            if (code == KeyEvent.KEYCODE_ENTER || code == KeyEvent.KEYCODE_NUMPAD_ENTER) {
                press("enter");
                return true;
            }
            int c = e.getUnicodeChar();
            if (c <= 0 || Character.isISOControl(c)) return super.onKeyDown(code, e);
            count(count + 1);
            out.typed(new String(Character.toChars(c)));
            return true;
        }

        @Override protected void onDraw(@NonNull Canvas c) {
            float x = getWidth() / 2f, y = getHeight() / 2f;
            if (count == 0) {
                paint.setShader(null);
                paint.setColor(PortalSkin.DIM);
                paint.setTextSize(Math.min(15 * getResources().getDisplayMetrics().scaledDensity, 20 * dp));
                paint.setShadowLayer(3 * dp, 0, 0, 0xFF000000);
                c.drawText(getContext().getString(R.string.portal_lock_pin), x, y - (paint.ascent() + paint.descent()) / 2, paint);
                paint.clearShadowLayer();
                return;
            }
            int n = Math.min(count, 14);
            float step = Math.min(20 * dp, getWidth() / (n + 1f)), from = x - (n - 1) * step / 2;
            paint.setColor(0xFFFFFFFF);
            paint.setShader(new LinearGradient(x - 90 * dp, 0, x + 90 * dp, 0, 0xFFFF4F9A, 0xFF9A66FF, Shader.TileMode.CLAMP));
            for (int i = 0; i < n; i++) {
                paint.setAlpha(60);
                c.drawCircle(from + i * step, y, 8 * dp, paint);
                paint.setAlpha(255);
                c.drawCircle(from + i * step, y, 4.5f * dp, paint);
            }
        }
    }

    /** A key as on the omnibar: dark glass with light from above, Enter in its own gradient. */
    private final class Key extends View {
        final String face;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF box = new RectF();
        private Path sign;

        Key(Context c, String face) {
            super(c);
            this.face = face;
            setClickable(true);
            setFocusable(false);
            paint.setTypeface(PortalSkin.plex(c));
            paint.setTextAlign(Paint.Align.CENTER);
            setContentDescription(face.equals("back") ? "Backspace" : face.equals("enter") ? "Enter"
                    : face.equals("abc") ? c.getString(R.string.portal_lock_letters) : face.equals("other") ? c.getString(R.string.portal_lock_other) : face);
        }

        /** Its name is on it. */
        @Override public void setTooltipText(CharSequence words) { }

        @Override protected void dispatchSetPressed(boolean pressed) {
            super.dispatchSetPressed(pressed);
            if (pressed) performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
            invalidate();
        }

        @Override protected void onDraw(@NonNull Canvas c) {
            boolean go = face.equals("enter"), down = isPressed();
            float in = (down ? 1.5f : .5f) * dp, round = 15 * dp;
            box.set(in, in, getWidth() - in, getHeight() - in);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0xFF000000);
            // A digit does not light up under the finger: someone may be looking on.
            paint.setShader(new LinearGradient(box.left, box.top, go ? box.right : box.left, box.bottom, go ? 0xFF7A3CD8 : 0xFF2A2345,
                    go ? 0xFF2F5FD0 : 0xFF120F22, Shader.TileMode.CLAMP));
            c.drawRoundRect(box, round, round, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp);
            paint.setShader(new LinearGradient(0, box.top, 0, box.bottom, go ? 0x80FFFFFF : 0x59FFFFFF, 0x14FFFFFF, Shader.TileMode.CLAMP));
            c.drawRoundRect(box, round, round, paint);
            paint.setShader(null);
            paint.setColor(0xFFFFFFFF);
            float x = getWidth() / 2f, y = getHeight() / 2f;
            if (go || face.equals("back")) {
                if (sign == null) sign = PathParser.createPathFromPathData(go ? "M19.500 5.500v5.500a2.500 2.500 0 0 1-2.500 2.500H5M9 9.500l-4 4 4 4"
                        : "M8.800 5.500H19a2.500 2.500 0 0 1 2.500 2.500v8a2.500 2.500 0 0 1-2.500 2.500H8.800L2.800 12zM12 9.500l5 5M17 9.500l-5 5");
                c.save();
                c.translate(x - 12 * dp, y - 12 * dp);
                c.scale(dp, dp);
                paint.setStrokeWidth(2);
                paint.setStrokeCap(Paint.Cap.ROUND);
                paint.setStrokeJoin(Paint.Join.ROUND);
                c.drawPath(sign, paint);
                c.restore();
                return;
            }
            paint.setStyle(Paint.Style.FILL);
            boolean digit = face.length() == 1;
            float sp = getResources().getDisplayMetrics().scaledDensity;
            paint.setTextSize(digit ? Math.min(24 * sp, 30 * dp) : Math.min(14 * sp, 17 * dp));
            paint.setColor(digit ? PortalSkin.INK : PortalSkin.DIM);
            if (!face.equals("other")) {
                String says = face.equals("abc") ? letters ? "123" : "ABC" : face;
                c.drawText(says, x, y - (paint.ascent() + paint.descent()) / 2, paint);
                return;
            }
            String[] two = getContext().getString(R.string.portal_lock_other_short).split("\n");
            paint.setTextSize(Math.min(12 * sp, 14 * dp));
            for (int i = 0; i < two.length; i++) {
                float wide = paint.measureText(two[i]), room = getWidth() - 8 * dp;
                if (wide > room) paint.setTextSize(paint.getTextSize() * room / wide);
            }
            float line = paint.getTextSize() * 1.15f, first = y - line * (two.length - 1) / 2 - (paint.ascent() + paint.descent()) / 2;
            for (int i = 0; i < two.length; i++) c.drawText(two[i], x, first + i * line, paint);
        }
    }
}
