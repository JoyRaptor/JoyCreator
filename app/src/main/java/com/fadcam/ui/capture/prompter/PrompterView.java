package com.fadcam.ui.capture.prompter;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Shader;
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
 * DOC-1f: the same view draws the top ticker ({@link TickerPainter}); {@link PrompterWords} keeps the word at the reading
 * point when the shape changes. DOC-1g: it shows the 3-2-1 and the rehearsing badge.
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
    { drawer.setPaintAhead(true); }                       // DOC-1b: no strip painted inside a frame while it rolls
    private final PrompterMotion motion = new PrompterMotion();
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG), flashPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint flashBack = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path mark = new Path();
    @Nullable private Listener listener;
    @Nullable private DocPage page;
    @Nullable private String text;
    @NonNull private com.fadcam.doc.DocPictures pictures = com.fadcam.doc.DocPictures.NONE;
    /** The script's words changed while it shows: the next layout keeps the line under the reader's eyes. */
    private boolean keepLine;
    private String lookId = DocLooks.CLEAN_DARK;
    private float size = 1f, share = PrompterPlace.DEFAULT_WIDTH, lensX = -1f;
    private boolean mirror;
    /** How solid the page behind the words is: 0 none of it, 1 hides the picture. */
    private float backing = PrompterPlace.DEFAULT_BACKING;
    private final Paint back = new Paint(), soft = new Paint();
    { soft.setXfermode(new android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.DST_IN)); }
    private int softFor = -1, backFor;
    private float backW = -1f, backSide;
    private float colLeft, colW, linePx = 40f;
    private long lastFrame, lastLog;
    @Nullable private String flash;
    private long flashUntil;
    private float pendingProgress = -1f;
    // DOC-1f: the shape, the words in reading order (both shapes ask them), a word to bring to the reading point once
    // the new shape is laid out; DOC-1g: the 3-2-1 on show (0 none) and the "rehearsing" badge
    private Prompter.Shape shape = Prompter.Shape.COLUMN;
    @Nullable private PrompterWords words;
    private final TickerPainter ticker = new TickerPainter();
    private int pendingWord = -1;
    private int count;
    @Nullable private String badge;
    private final Paint countPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    // the finger
    @Nullable private VelocityTracker velocity;
    private float lastY, lastX;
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
        countPaint.setTextAlign(Paint.Align.CENTER);
        countPaint.setColor(0xFFFFFFFF);
        countPaint.setFakeBoldText(true);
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
        setText(body, progress, com.fadcam.doc.DocPictures.NONE);
    }

    /** The script showing was changed in another app: its new words, the line being read where it was, still rolling. */
    public void changeText(@NonNull String body, @NonNull com.fadcam.doc.DocPictures pics) {
        if (page == null || getHeight() <= 0) { setText(body, progress(), pics); return; }
        if (body.equals(text) && pics == pictures) return;
        text = body;
        pictures = pics;
        keepLine = true;
        rebuild();
    }

    public void setText(@Nullable String body, float progress, @NonNull com.fadcam.doc.DocPictures pics) {
        pictures = pics;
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
        boolean turned = mirror != mirrored;
        mirror = mirrored;
        if (relayout) {
            pendingProgress = p;
            rebuild();
        } else {
            if (turned && words != null) {                                // the room ahead of the lens is on the other side now
                if (shape == Prompter.Shape.TICKER && pendingWord < 0 && pendingProgress < 0f) pendingWord = wordNow();
                words.measure(measurer, tickerRoom(words));
            }
            invalidate();
        }
    }

    /** How much of the page shows behind the words, 0 to 1. */
    public void setBacking(float k) {
        if (k == backing) return;
        backing = k;
        if (page != null) pendingProgress = progress();
        rebuild();
    }

    /** The page's colour as see-through as it is set. */
    private int backColour(DocLook look) {
        return (look.background & 0x00FFFFFF) | Math.round(255 * backing) << 24;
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
        if (page == null) return 0f;
        if (shape == Prompter.Shape.TICKER) return words == null ? 0f : words.tickerMax();
        return PrompterPlace.maxScroll(page.layout.height, getHeight());
    }

    /** Px the words move for one line of speed: a column line, or its share of the ticker (the same reading pace). */
    private float stepPx() {
        return shape == Prompter.Shape.TICKER && words != null ? words.tickerLinePx() : linePx;
    }

    /** Go to a place, 0..1 of the way through (a rehearsal's start). */
    public void goTo(float progress) {
        float p = Math.max(0f, Math.min(1f, progress));
        if (page != null && getHeight() > 0) {
            motion.scroll = p * maxScroll();
            motion.jump(0f, maxScroll());                                // and no momentum left over
            pendingWord = -1;
        } else {
            pendingProgress = p;
        }
        invalidate();
    }

    /** A script is laid out and showing. */
    public boolean hasScript() {
        return page != null;
    }

    // ── DOC-1f: the two shapes ─────────────────────────────────────────────────

    @NonNull
    public Prompter.Shape shape() {
        return shape;
    }

    /** Switch shape, keeping the word at the reading point (it is put there once the new shape is laid out). */
    public void setShape(@NonNull Prompter.Shape s) {
        if (s == shape) return;
        if (words == null) {                                             // nothing laid out yet: its place comes with the script
            shape = s;
            return;
        }
        int w = pendingWord >= 0 ? pendingWord : wordNow();
        FLog.i(TAG, "shape " + shape + " at word " + w + " (" + wordText(w) + ") -> " + s);
        shape = s;
        pendingWord = w;
        lastFrame = 0;
        invalidate();
    }

    /** The word at the reading point now. */
    public int wordNow() {
        if (words == null || getHeight() <= 0) return 0;
        return shape == Prompter.Shape.TICKER ? words.wordAtTicker(motion.scroll)
                : words.wordAtColumn(motion.scroll, getHeight());
    }

    @NonNull
    private String wordText(int w) {
        return words == null || w < 0 || w >= words.count() ? "" : words.words[w];
    }

    /** The ticker's reading point as it is drawn, before the mirror turns it round: on screen it is under the lens. */
    private float tickerReadX() {
        float x = lensX >= 0f && lensX <= getWidth() ? lensX : getWidth() / 2f;
        return mirror ? getWidth() - x : x;
    }

    /** How much of the ticker is in sight ahead of the reading point, less a little so a phrase never touches the edge. */
    private float tickerRoom(PrompterWords pw) {
        return 0.94f * (pw.flowsRight() ? tickerReadX() : getWidth() - tickerReadX());
    }

    /** 1 when the ticker's words move left as they roll, -1 when they move right (a Hebrew script, or a mirrored one). */
    private float tickerWay() {
        return words != null && words.flowsRight() != mirror ? -1f : 1f;
    }

    /** The ticker's height for the words' size: one line with room above and below. */
    public int tickerHeight() {
        float d = getResources().getDisplayMetrics().density;
        return page == null ? Math.round(48f * d) : Math.round(Math.max(36f * d, linePx * 1.5f));
    }

    private void resolvePendingWord() {
        if (pendingWord < 0 || words == null || getHeight() <= 0) return;
        int w = pendingWord;
        pendingWord = -1;
        pendingProgress = -1f;
        float s = shape == Prompter.Shape.TICKER ? words.tickerScroll(w) : words.columnScroll(w, getHeight());
        motion.scroll = PrompterMotion.clampScroll(s, maxScroll());
        FLog.i(TAG, "shape " + shape + " now at word " + wordNow() + " (" + wordText(wordNow()) + ") asked " + w);
    }

    // ── DOC-1g: the countdown and the rehearsing badge ─────────────────────────

    /** Show 3, 2 or 1 big over the words; 0 clears it. */
    public void setCountdown(int n) {
        if (n != count) {
            count = n;
            invalidate();
        }
    }

    public void setBadge(@Nullable String words) {
        badge = words;
        invalidate();
    }

    private void drawCount(Canvas c, int h) {
        float d = getResources().getDisplayMetrics().density;
        float cx = shape == Prompter.Shape.TICKER ? getWidth() / 2f : colLeft + colW / 2f;
        if (badge != null) {                                  // the column: top centre; the ticker: its left end
            float w = flashPaint.measureText(badge) + 20f * d;
            float bx = shape == Prompter.Shape.TICKER ? w / 2f + 4f * d : cx;
            float y = shape == Prompter.Shape.TICKER ? h / 2f + 6f * d : 22f * d;
            c.drawRoundRect(bx - w / 2f, y - 17f * d, bx + w / 2f, y + 5f * d, 12f * d, 12f * d, flashBack);
            c.drawText(badge, bx, y, flashPaint);
        }
        if (count <= 0) return;
        float size = Math.min(h * 0.7f, 96f * d);
        countPaint.setTextSize(size);
        float r = size * 0.62f, cy = h / 2f;
        c.drawCircle(cx, cy, r, flashBack);
        c.drawText(String.valueOf(count), cx, cy - (countPaint.ascent() + countPaint.descent()) / 2f, countPaint);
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
                words = null;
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
        if (backing < PrompterPlace.PAGE_FROM && look.light()) {
            // dark words need their paper behind them; without it they are lost on a picture, so they turn to the paper's colour
            int paper = 0xFF000000 | look.background, ink = 0xFF000000 | look.text;
            look.background = look.codeBg = look.tableHeaderBg = ink;
            look.text = look.heading = look.quoteText = look.codeText = paper;
            look.muted = (paper & 0x00FFFFFF) | 0xB4000000;
        }
        // the strips hold the words only: the page behind them is drawn here, as see-through as it is set
        look.background &= 0x00FFFFFF;
        if (backing < 1f) {
            look.halo = 0xFF000000 | look.background;
            look.codeBg = (look.codeBg & 0x00FFFFFF) | Math.round(255 * Math.max(0.45f, backing)) << 24;
            look.tableHeaderBg = (look.tableHeaderBg & 0x00FFFFFF) | Math.round(255 * Math.max(0.45f, backing)) << 24;
        }
        int keep = pendingWord >= 0 ? pendingWord : (words != null && pendingProgress < 0f ? wordNow() : -1);
        DocPage was = keepLine ? page : null;
        PrompterWords wasWords = words;
        keepLine = false;
        page = DocPage.of(text, colW, look, measurer, pictures);
        drawer.setDocument(page);
        TextMeasurer.Font body = new TextMeasurer.Font(page.style.base, false, false, false, page.style.bodyFace);
        linePx = Math.max(1f, measurer.lineHeight(body) * look.lineSpacing);
        words = PrompterWords.of(page.layout, page.style.base);
        words.measure(measurer, tickerRoom(words));
        if (was != null && wasWords != null) {
            boolean tick = shape == Prompter.Shape.TICKER;
            int w0 = tick ? wasWords.wordAtTicker(motion.scroll) : 0;
            // the ticker's place is a word: go by where that word stands in the column
            float s = tick ? wasWords.columnScroll(w0, getHeight()) : motion.scroll;
            float eyes = PrompterWords.readingY(s, getHeight()) - s;
            float to = Math.max(0f, com.fadcam.markdoc.DocScroll.carry(was.layout, page.layout, s, eyes));
            if (tick) pendingWord = Math.max(0, Math.min(words.count() - 1,
                    words.wordAtColumn(to, getHeight()) + w0 - wasWords.wordAtColumn(s, getHeight())));
            else motion.scroll = to;
            keep = -1;
            pendingProgress = -1f;
        }
        if (shape == Prompter.Shape.TICKER && keep >= 0) pendingWord = keep;   // a new look or size: the same word
        if (pendingWord < 0 && pendingProgress >= 0f && getHeight() > 0) {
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
        resolvePendingWord();
        if (pendingProgress >= 0f) {
            motion.scroll = Math.max(0f, Math.min(1f, pendingProgress)) * maxScroll();
            pendingProgress = -1f;
        }
        long t = System.nanoTime();
        float dt = lastFrame == 0 ? 0f : Math.min(0.1f, (t - lastFrame) / 1e9f);
        lastFrame = t;
        boolean moving = motion.tick(dt, stepPx(), maxScroll());

        if (shape == Prompter.Shape.TICKER && words != null) {
            float d = getResources().getDisplayMetrics().density;
            ticker.draw(c, words, measurer, p.look, motion.scroll, getWidth(), h, tickerReadX(), mirror, d, backColour(p.look));
        } else {
            int whole = c.saveLayer(colLeft, 0f, colLeft + colW, h, null);
            if (mirror) c.scale(-1f, 1f, colLeft + colW / 2f, 0f);
            c.translate(colLeft, 0f);
            pageBehind(p.look);
            c.drawRect(0f, 0f, colW, h, back);                               // past the script's end: the page goes on
            drawer.draw(c, motion.scroll, h);
            softEnds(h);
            c.drawRect(0f, 0f, colW, h, soft);
            c.restoreToCount(whole);
            readingLine(c, p.look, h);
        }
        drawCount(c, h);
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

    /** The page's colour; a column narrower than the picture has soft sides too. */
    private void pageBehind(DocLook look) {
        int k = backColour(look);
        float side = colW < getWidth() - 1f ? Math.min(0.5f, 20f * getResources().getDisplayMetrics().density / colW) : 0f;
        if (k == backFor && colW == backW && side == backSide) return;
        backFor = k;
        backW = colW;
        backSide = side;
        back.setColor(0xFF000000);
        back.setShader(side <= 0f ? new LinearGradient(0f, 0f, colW, 0f, k, k, Shader.TileMode.CLAMP)
                : new LinearGradient(0f, 0f, colW, 0f, new int[]{k & 0x00FFFFFF, k, k, k & 0x00FFFFFF},
                        new float[]{0f, side, 1f - side, 1f}, Shader.TileMode.CLAMP));
    }

    /** Words fade in from the bottom and out at the top: no hard edge across the face (owner, 1-1). */
    private void softEnds(int h) {
        if (softFor == h) return;
        softFor = h;
        soft.setShader(new LinearGradient(0f, 0f, 0f, h, new int[]{0, 0xFF000000, 0xFF000000, 0},
                new float[]{0f, PrompterPlace.FADE_TOP, 1f - PrompterPlace.FADE_BOTTOM, 1f}, Shader.TileMode.CLAMP));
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
        float span = shape == Prompter.Shape.TICKER ? getWidth() : getHeight();
        motion.jump(dir * span * 0.5f, maxScroll());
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

    /** The ticker is dragged sideways: such a drag is the words', never a change of room (MainActivity asks first). */
    public boolean goesSideways() {
        return shape == Prompter.Shape.TICKER && page != null;
    }

    // ── the finger (DOC-1q): scrub with momentum, fling sets the speed ─────────

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(@NonNull MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                boolean tick = shape == Prompter.Shape.TICKER;            // the ticker takes its whole line
                if (page == null || (!tick && (e.getX() < colLeft || e.getX() > colLeft + colW))) return false;
                requestFocus();
                getParent().requestDisallowInterceptTouchEvent(true);
                if (velocity == null) velocity = VelocityTracker.obtain();
                velocity.clear();
                velocity.addMovement(e);
                lastY = e.getY();
                lastX = e.getX();
                scrubbing = true;
                motion.hold(true);
                return true;
            case MotionEvent.ACTION_MOVE:
                if (!scrubbing || velocity == null) return false;
                velocity.addMovement(e);
                float by = shape == Prompter.Shape.TICKER ? lastX - e.getX() : lastY - e.getY();
                if (shape == Prompter.Shape.TICKER) by *= tickerWay();
                motion.dragBy(by, maxScroll());                               // the words follow the finger
                lastY = e.getY();
                lastX = e.getX();
                invalidate();
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (!scrubbing) return false;
                scrubbing = false;
                float v = 0f;
                if (velocity != null) {
                    velocity.addMovement(e);
                    velocity.computeCurrentVelocity(1000);
                    v = shape == Prompter.Shape.TICKER ? velocity.getXVelocity() * tickerWay()
                            : velocity.getYVelocity();
                    velocity.recycle();
                    velocity = null;
                }
                boolean flung = e.getActionMasked() == MotionEvent.ACTION_UP && motion.fling(-v, stepPx());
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
