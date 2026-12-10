package com.fadcam.ui.capture.prompter;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.FLog;
import com.fadcam.doc.AndroidTextMeasurer;
import com.fadcam.doc.DocDrawer;
import com.fadcam.doc.DocPage;
import com.fadcam.markdoc.DocLook;
import com.fadcam.markdoc.DocLooks;
import com.fadcam.markdoc.TextMeasurer;

/**
 * DOC-1d/e/q: the teleprompter's words, a normal view over the camera picture (never in the recording: the recorder draws
 * the camera, not the screen). It draws the script through the shared document drawer (DOC-1 A1: strips painted once,
 * scrolling only places them), a reading line, optionally mirrored for prompter glass; a finger scrubs the words with
 * momentum, keys from a remote come through {@link PrompterKeys}, and auto-scroll runs on {@link PrompterMotion}.
 *
 * <p>Touches outside the column fall through to the picture (E3: focus, zoom, brightness keep working there).</p>
 */
public final class PrompterView extends View {

    /** What the host hears: the speed setting changed (strip, fling, key), a key did something, the place moved. */
    public interface Listener {
        void onSpeedChanged(float lps, boolean running);

        void onKeyAct(@NonNull PrompterKeys.Act act, int keyCode);

        void onSettled(float progress);
    }

    private static final String TAG = "Prompter";
    private static final long FLASH_MS = 1400;
    private static final long LOG_EVERY_MS = 1000;

    private final AndroidTextMeasurer measurer = new AndroidTextMeasurer();
    private final DocDrawer drawer = new DocDrawer(DocDrawer.DEFAULT_STRIP_PX);
    private final PrompterMotion motion = new PrompterMotion();
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG), flashPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint flashBack = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path mark = new Path();
    @Nullable private Listener listener;
    @Nullable private DocPage page;
    @Nullable private String text;
    private String lookId = DocLooks.CLEAN_DARK;
    private float size = 1f, share = PrompterPlace.DEFAULT_WIDTH, lensX = -1f;
    private boolean mirror;
    private float colLeft, colW, linePx = 40f;
    private long lastFrame, lastLog;
    @Nullable private String flash;
    private long flashUntil;
    private float pendingProgress = -1f;

    // the finger
    @Nullable private VelocityTracker velocity;
    private float lastY;
    private boolean scrubbing;

    public PrompterView(@NonNull Context c) {
        super(c);
        setFocusable(true);
        setFocusableInTouchMode(true);   // keeps a remote's keys while the prompter shows (buttons do not take focus)
        setWillNotDraw(false);
        line.setStyle(Paint.Style.FILL);
        flashPaint.setTextSize(13f * getResources().getDisplayMetrics().scaledDensity);
        flashPaint.setTextAlign(Paint.Align.CENTER);
        flashPaint.setColor(0xFFFFFFFF);
        flashBack.setColor(0xCC000000);
    }

    public void setListener(@Nullable Listener l) {
        listener = l;
    }

    public PrompterMotion motion() {
        return motion;
    }

    // ── what it shows ──────────────────────────────────────────────────────────

    /** A new script; {@code progress} (0..1) is where to open it (its remembered place). */
    public void setText(@Nullable String body, float progress) {
        text = body;
        pendingProgress = progress;
        rebuild();
    }

    public void setLook(@NonNull String id, float sizeK, float widthShare, boolean mirrored) {
        boolean relayout = !id.equals(lookId) || sizeK != size || widthShare != share;
        float p = progress();
        lookId = id;
        size = sizeK;
        share = widthShare;
        mirror = mirrored;
        if (relayout) {
            pendingProgress = p;
            rebuild();
        } else {
            invalidate();
        }
    }

    /** The lens's x in this view's px (a cutout), or negative when the phone does not say. */
    public void setLensX(float x) {
        if (x != lensX) {
            lensX = x;
            requestLayout();
            rebuild();
        }
    }

    @NonNull
    public String lookId() {
        return lookId;
    }

    /** Where the reader is, 0..1 of the way through. */
    public float progress() {
        if (page == null) return Math.max(0f, pendingProgress);
        float max = maxScroll();
        return max <= 0f ? 0f : motion.scroll / max;
    }

    private float maxScroll() {
        return page == null ? 0f : PrompterPlace.maxScroll(page.layout.height, getHeight());
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        if (w != ow) {
            if (page != null) pendingProgress = progress();
            rebuild();
        }
    }

    private void rebuild() {
        int w = getWidth();
        if (w <= 0 || text == null) {
            if (text == null) {
                page = null;
                drawer.release();
            }
            invalidate();
            return;
        }
        float[] col = PrompterPlace.column(w, lensX, share);
        colLeft = col[0];
        colW = col[1];
        DocLook look = DocLooks.byId(lookId);
        // a look is proportions; on the prompter its body starts at 18 dp at size 1 (the engine's default is px of width)
        float base = look.style(colW).base / look.bodyScale;
        look.bodyScale *= size * (18f * getResources().getDisplayMetrics().density) / Math.max(1f, base);
        page = DocPage.of(text, colW, look, measurer);
        drawer.setDocument(page);
        TextMeasurer.Font body = new TextMeasurer.Font(page.style.base, false, false, false, page.style.bodyFace);
        linePx = Math.max(1f, measurer.lineHeight(body) * look.lineSpacing);
        if (pendingProgress >= 0f && getHeight() > 0) {
            motion.scroll = Math.max(0f, Math.min(1f, pendingProgress)) * maxScroll();
            pendingProgress = -1f;
        }
        motion.scroll = PrompterMotion.clampScroll(motion.scroll, maxScroll());
        String said = text.replaceAll("\\s+", " ").trim();                  // one line: the screen reader's summary
        setContentDescription(getContext().getString(com.fadcam.R.string.capture_prompter_words,
                said.length() > 120 ? said.substring(0, 120) : said));
        FLog.i(TAG, "shown look=" + lookId + " lines=" + page.layout.lines.size() + " height=" + Math.round(page.layout.height)
                + " col=" + Math.round(colLeft) + "+" + Math.round(colW) + " line=" + Math.round(linePx));
        invalidate();
    }

    // ── drawing ──────────────────────────────────────────────────────────────

    @Override
    protected void onDraw(@NonNull Canvas c) {
        super.onDraw(c);
        DocPage p = page;
        int h = getHeight();
        if (p == null || h <= 0) return;
        if (pendingProgress >= 0f) {
            motion.scroll = Math.max(0f, Math.min(1f, pendingProgress)) * maxScroll();
            pendingProgress = -1f;
        }
        long t = System.nanoTime();
        float dt = lastFrame == 0 ? 0f : Math.min(0.1f, (t - lastFrame) / 1e9f);
        lastFrame = t;
        boolean moving = motion.tick(dt, linePx, maxScroll());

        c.save();
        if (mirror) c.scale(-1f, 1f, colLeft + colW / 2f, 0f);
        c.translate(colLeft, 0f);
        line.setColor(p.look.background);
        c.drawRect(0f, 0f, colW, h, line);                                   // past the script's end: the page goes on
        drawer.draw(c, motion.scroll, h);
        c.restore();
        readingLine(c, p.look, h);
        drawFlash(c, h);

        if (moving) {
            postInvalidateOnAnimation();
            long now = android.os.SystemClock.uptimeMillis();
            if (now - lastLog > LOG_EVERY_MS) {
                lastLog = now;
                FLog.i(TAG, "scroll=" + Math.round(motion.scroll) + " lps=" + motion.lps + " running=" + motion.running);
            }
        } else {
            lastFrame = 0;
        }
    }

    /** The faint line where the eyes rest, with a small mark at each end of the column. */
    private void readingLine(Canvas c, DocLook look, int h) {
        float y = h * PrompterPlace.READING_LINE, d = getResources().getDisplayMetrics().density;
        line.setColor((look.link & 0x00FFFFFF) | 0x55000000);
        c.drawRect(colLeft, y - d * 0.75f, colLeft + colW, y + d * 0.75f, line);
        line.setColor((look.link & 0x00FFFFFF) | 0xCC000000);
        float s = 6f * d;
        mark.reset();
        mark.moveTo(colLeft, y - s);
        mark.lineTo(colLeft + s, y);
        mark.lineTo(colLeft, y + s);
        mark.close();
        mark.moveTo(colLeft + colW, y - s);
        mark.lineTo(colLeft + colW - s, y);
        mark.lineTo(colLeft + colW, y + s);
        mark.close();
        c.drawPath(mark, line);
    }

    private void drawFlash(Canvas c, int h) {
        if (flash == null) return;
        long now = android.os.SystemClock.uptimeMillis();
        if (now > flashUntil) {
            flash = null;
            return;
        }
        float d = getResources().getDisplayMetrics().density;
        float w = flashPaint.measureText(flash) + 20f * d, cx = colLeft + colW / 2f, y = h - 14f * d;
        c.drawRoundRect(cx - w / 2f, y - 18f * d, cx + w / 2f, y + 6f * d, 12f * d, 12f * d, flashBack);
        c.drawText(flash, cx, y, flashPaint);
        postInvalidateDelayed(flashUntil - now + 16);
    }

    /** Show briefly which key did what ("Volume up: faster"). */
    public void flash(@NonNull String words) {
        flash = words;
        flashUntil = android.os.SystemClock.uptimeMillis() + FLASH_MS;
        invalidate();
    }

    // ── actions (buttons, strip, keys) ───────────────────────────────────────

    public void playPause() {
        motion.playPause();
        changed();
    }

    public void play(boolean on) {
        motion.play(on);
        changed();
    }

    public void step(int dir) {
        motion.step(dir);
        changed();
    }

    public void setSpeed(float lps) {
        motion.setSpeed(lps);
        changed();
    }

    public void toTop() {
        motion.toTop();
        changed();
        settled();
    }

    private void jump(int dir) {
        motion.jump(dir * getHeight() * 0.5f, maxScroll());
        invalidate();
        settled();
    }

    private void changed() {
        FLog.i(TAG, "speed lps=" + motion.lps + " running=" + motion.running);
        if (listener != null) listener.onSpeedChanged(motion.lps, motion.running);
        invalidate();
    }

    private void settled() {
        if (listener != null) listener.onSettled(progress());
    }

    // ── the finger (DOC-1q): scrub with momentum, fling sets the speed ─────────

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(@NonNull MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                if (page == null || e.getX() < colLeft || e.getX() > colLeft + colW) return false;   // the picture's
                requestFocus();
                getParent().requestDisallowInterceptTouchEvent(true);
                if (velocity == null) velocity = VelocityTracker.obtain();
                velocity.clear();
                velocity.addMovement(e);
                lastY = e.getY();
                scrubbing = true;
                motion.hold(true);
                return true;
            case MotionEvent.ACTION_MOVE:
                if (!scrubbing || velocity == null) return false;
                velocity.addMovement(e);
                motion.dragBy(lastY - e.getY(), maxScroll());                 // the words follow the finger
                lastY = e.getY();
                invalidate();
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (!scrubbing) return false;
                scrubbing = false;
                float vy = 0f;
                if (velocity != null) {
                    velocity.addMovement(e);
                    velocity.computeCurrentVelocity(1000);
                    vy = velocity.getYVelocity();
                    velocity.recycle();
                    velocity = null;
                }
                boolean flung = e.getActionMasked() == MotionEvent.ACTION_UP && motion.fling(-vy, linePx);
                motion.hold(false);
                if (flung) {
                    FLog.i(TAG, "fling lps=" + motion.lps);
                    changed();
                } else {
                    settled();
                }
                lastFrame = 0;
                invalidate();
                return true;
            default:
                return scrubbing;
        }
    }

    // ── a remote's keys (DOC-1e) ──────────────────────────────────────────────

    @Override
    public boolean onKeyDown(int keyCode, @NonNull KeyEvent e) {
        PrompterKeys.Act a = PrompterKeys.of(keyCode);
        if (a == PrompterKeys.Act.NONE || page == null) return super.onKeyDown(keyCode, e);
        if (e.getRepeatCount() > 0 && !PrompterKeys.repeats(a)) return true;
        switch (a) {
            case FASTER: step(1); break;
            case SLOWER: step(-1); break;
            case AHEAD: jump(1); break;
            case BACK: jump(-1); break;
            case PLAY_PAUSE: playPause(); break;
            case PLAY: play(true); break;
            case PAUSE: play(false); break;
            case TOP: toTop(); break;
            default: break;
        }
        FLog.i(TAG, "key " + KeyEvent.keyCodeToString(keyCode) + " -> " + a + " lps=" + motion.lps);
        if (listener != null) listener.onKeyAct(a, keyCode);
        return true;
    }

    @Override
    public boolean onKeyUp(int keyCode, @NonNull KeyEvent e) {
        if (page != null && PrompterKeys.of(keyCode) != PrompterKeys.Act.NONE) return true;   // volume: never the volume too
        return super.onKeyUp(keyCode, e);
    }

    @Override
    protected void onDetachedFromWindow() {
        drawer.release();
        if (velocity != null) {
            velocity.recycle();
            velocity = null;
        }
        super.onDetachedFromWindow();
    }

    /** The host is going away or the prompter closed: drop the painted strips. */
    public void releaseStrips() {
        drawer.release();
    }
}
