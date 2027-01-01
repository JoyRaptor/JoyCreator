package com.fadcam.ui.faditor.transcript;

import com.fadcam.ui.faditor.Studio;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.text.TextPaint;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Efficient, self-drawn transcript view: wraps words into lines, hit-tests each
 * word, and supports the mobile editing gestures:
 *
 * <ul>
 *   <li>Tap a word → seek there.</li>
 *   <li>Long-press a word → toggle its strikethrough (delete / restore).</li>
 *   <li>Long-press then drag → "paint" the strike across many words.</li>
 *   <li>Vertical drag (without a long-press) → scroll.</li>
 * </ul>
 *
 * Struck words stay visible (grey, lined out) so editing is lossless.
 */
public class TranscriptPanelView extends View {

    public interface Listener {
        /** User tapped a word — seek the player to this source time. */
        void onSeekToMs(long sourceMs);
        /** Strike state changed — re-derive the timeline / persist. */
        void onStrikesChanged();
        /**
         * User long-pressed a word (without dragging) — open the manual edit dialog so
         * they can correct the word's text (the manual companion to the AI
         * {@code correct_transcript} tool). The host shows a dialog and calls
         * {@link #editWord(int, String)} with the result.
         */
        default void onEditWord(int index, @NonNull String currentText) {}
        /** A forced line-break flag changed — host should schedule an auto-save. */
        default void onLineBreaksChanged() {}
        /** The currently-highlighted word changed (playback advanced). */
        default void onActiveWordChanged(int index) {}
        /**
         * User TAPPED a word in the panel (a real tap — not a drag, not a long-press, not a
         * double-tap line-break, and not a navigation tap on a word owned by another clip).
         *
         * <p>Fired IN ADDITION to {@link #onSeekToMs(long)}, never instead of it, so the tap
         * keeps its existing meaning. The host uses it to point the word-edit drawer at this
         * word — the panel's equivalent of tapping a word on the timeline tape — so the
         * owner can tap a word, tap ALL CAPS, tap the next word, tap ALL CAPS, without
         * zooming the tape to find the word he can already read here.</p>
         */
        default void onWordTapped(int index) {}
        /** Paragraph reordered by dragging the gutter rail. */
        default void onParagraphReordered(int fromIndex, int toIndex) {}
        /** User tapped a collapsed paragraph's label — rename it to become a chapter. */
        default void onParagraphRenameRequested(int paraIndex, @NonNull String currentTitle) {}
        /** User requested to export chapters as YouTube text. */
        default void onExportChaptersRequested() {}
        /** User wants to assign a speaker to a paragraph. */
        default void onParagraphSpeakerRequested(int paraIndex, @Nullable String currentSpeaker) {}
    }

    /**
     * The words of a sound (W1-P014): who talks in colour, ums, long gaps and cuts shown, and a sweep picks a stretch
     * instead of striking words. Words are asked for by their place in the transcript.
     */
    public interface SoundMode {
        int PLAIN = 0, UM = 1, GOING = 2, PICKED = 3;

        /** The colour of who says it, or 0. */
        int colour(int index);
        /** Cut out or struck. */
        boolean gone(int index);
        /** PLAIN, UM, GOING (about to be cut) or PICKED. */
        int look(int index);
        /** A long quiet after this word in ms, or 0. */
        long gapAfter(int index);
        void pickGap(int index);
        void sweep(int from, int to);
        /** True when something was picked. */
        boolean dropPick();
        /** The word at the playhead, or -1. */
        int playing();
        void go(int index);
        /** Keep or give up a find this word is in; false when it is in none. */
        boolean toggleMark(int index);
        /** A word that was cut out comes back. */
        void putBack(int index);
    }

    @Nullable private SoundMode sound;
    private float[] gapX = new float[0], gapW = new float[0];

    public void setSoundMode(@Nullable SoundMode mode) {
        boolean relay = sound != mode || mode != null;
        sound = mode;
        if (relay) soundChanged(true);
    }

    public boolean inSoundMode() { return sound != null; }

    /** Other words are on show, or these were changed. */
    public void setOnWords(@Nullable Runnable r) { onWords = r; }

    /** Something about the words changed that this view does not know of, such as who says them. */
    public void wordsChanged() {
        invalidate();
        tellWords();
    }

    @Nullable private Runnable onWords;

    @Nullable private WordsQuestion question;
    /** The words its line is about, marked while it stands. */
    private final java.util.Set<Integer> asked = new java.util.HashSet<>();

    /** Asks about words the page and the film disagree on; made once, when words are first opened. */
    public void ask(@NonNull java.util.function.Supplier<WordsQuestion> q) {
        if (question == null) question = q.get();
        question.opened();
    }

    void setAsked(@NonNull java.util.List<Integer> words) {
        if (words.isEmpty() && asked.isEmpty()) return;
        asked.clear();
        asked.addAll(words);
        if (!words.isEmpty()) scrollToWordCentered(words.get(0));
        invalidate();
    }

    private void tellWords() { if (onWords != null) onWords.run(); }

    /** What is picked or marked changed; {@code laidOut}: the gaps too. */
    public void soundChanged(boolean laidOut) {
        if (laidOut) laidOutForWidth = -1;
        invalidate();
    }

    private boolean soundOn() { return sound != null && (wordSyncMode == null || !wordSyncMode.isActive()); }

    /** A tap in the words of a sound that is more than going there. */
    private boolean soundTap(float x, float contentY) {
        for (int i = 0; i < gapW.length; i++) {
            if (gapW[i] > 0 && contentY >= wordY[i] && contentY <= gapY(i) + lineHeight && contentY >= gapY(i)
                    && x >= gapX[i] && x <= gapX[i] + gapW[i]) {
                sound.pickGap(i);
                return true;
            }
        }
        int i = wordAt(x, contentY);
        if (i >= 0 && sound.gone(i)) {
            TranscriptWord w = transcript.words.get(i);
            if (w.struck) {   // the struck words around it come back with it: they were one strike
                for (int k = i; k >= 0 && transcript.words.get(k).struck; k--) transcript.words.get(k).struck = false;
                for (int k = i + 1; k < transcript.words.size() && transcript.words.get(k).struck; k++) transcript.words.get(k).struck = false;
                if (listener != null) listener.onStrikesChanged();
            } else {
                sound.putBack(i);
            }
            invalidate();
            return true;
        }
        if (i >= 0 && sound.toggleMark(i)) return true;
        return sound.dropPick();
    }

    /** The line a gap's pill is on: its word's, or the next when it did not fit. */
    private float gapY(int i) { return gapX[i] > wordX[i] ? wordY[i] : wordY[i] + lineHeight; }

    /**
     * Source-time window of the clip the panel is currently titled with. Every clip cut
     * from one source keeps the WHOLE source transcript (see Timeline.partitionAfterSplit),
     * so the panel is a map of the whole recording: words inside this window belong to the
     * current clip, words outside belong to a sibling clip of the same source and are drawn
     * dimmed. The default window is unbounded, so a caller that never sets one sees the old
     * all-full-strength rendering.
     */
    private long clipWindowInMs = Long.MIN_VALUE;
    private long clipWindowOutMs = Long.MAX_VALUE;

    @Nullable private Transcript transcript;
    @Nullable private Listener listener;

    private final TextPaint textPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Paint strikePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint activePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint searchPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint searchCurrentPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint breakPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    /** Fills under and beside words in the sound mode. */
    private final Paint breakFill = new Paint(Paint.ANTI_ALIAS_FLAG);

    // ── record 06 §02, the transcript panel (.tsc / .tscb) ──────────────────────────────
    // The panel sits on the same dark scrim as the object drawer (transcript_panel_bg), so
    // every word on it is DRAWER ink — the ramp record 06 raised for text over moving video.
    // It was screen ink before, the ramp for opaque surfaces.
    /** {@code .tscb}: body words are {@code --ddim}. */
    private static final int WORD = Studio.DRAWER_DIM;
    /**
     * {@code .tscb u}: a struck (filler / removed) word. The record draws #8a8a97; the drawer
     * label at 70% over the dark scrim lands on the same grey (~#89898F) without a new hex,
     * and stays readable so a struck word can still be found and restored.
     */
    private static final int WORD_STRUCK = Studio.alpha(Studio.DRAWER_LABEL, 0xB3);
    /** Another clip's word: dimmer again, still legible, still tappable (it navigates). */
    private static final int WORD_OUTSIDE = Studio.alpha(Studio.DRAWER_LABEL, 0x73);
    /** A collapsed paragraph's one-line summary. */
    private static final int SUMMARY = Studio.DRAWER_LABEL;
    /**
     * {@code .tscb mark}: the word being spoken is filled LIVE pink with dark ink — "pink =
     * playing" (grand design §13). LIVE is the state token for "playing, the playhead".
     * It was a translucent cyan wash, which is the SELECTED colour and not a playing one.
     */
    private static final int PLAYING_FILL = Studio.LIVE;
    /** The record's #050507 on the live fill, which is {@link Studio#ON_GO}. */
    private static final int PLAYING_INK = Studio.ON_GO;

    private static final int DOUBLE_TAP_TIMEOUT_MS = 300;
    private long lastTapTime;
    private int lastTapIndex = -1;

    // Search highlighting
    private final java.util.Set<Integer> searchMatchSet = new java.util.HashSet<>();
    private java.util.List<Integer> searchMatches = new java.util.ArrayList<>();
    private int searchCurrent = -1;

    private final float density;
    private float padX, padY, lineHeight, spaceW, baselineOffset;

    private static final float GUTTER_WIDTH_DP = 20f;
    private static final float GUTTER_GAP_DP = 6f;
    private float gutterWidthPx;
    private float gutterGapPx;
    private final Paint gutterPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint gutterSelectedPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    @androidx.annotation.Nullable private TranscriptParagraphs paragraphData;
    private int selectedParagraph = -1;
    private int downGutterParagraph = -1;
    private boolean gutterDown;
    private final java.util.Set<Integer> collapsedParagraphs = new java.util.HashSet<>();
    private long lastGutterTapTime;
    private int lastGutterTapIndex = -1;
    private boolean gutterReorderDragging;
    private int draggedParagraph = -1;
    private int dragTargetParagraph = -1;
    private float dragStartRawY;
    private float dragCurrentRawY;
    private final Runnable gutterLongPressRunnable = this::onGutterLongPress;

    // Per-word layout (parallel arrays, indexed like transcript.words)
    private float[] wordX = new float[0];
    private float[] wordY = new float[0]; // top of the word's line
    private float[] wordW = new float[0];
    private int laidOutForWidth = -1;
    private float totalHeight;

    private int scrollY;
    private int maxScrollY;
    private int activeIndex = -1;

    // Gesture state
    private final Handler handler = new Handler(Looper.getMainLooper());
    private float downX, downY;
    private int downIndex = -1;
    private boolean longPressFired;
    private boolean painting;
    private boolean paintTargetStruck;
    /** True once a long-press has begun actually painting strikes via a drag. */
    private boolean strikeStarted;
    private boolean scrolling;
    private int scrollStartY;
    private float touchSlop;
    private final Runnable longPressRunnable = this::onLongPress;

    // SPEC_20260829_WORD_SYNC — Word Sync mode (bulk fixing). While active, horizontal
    // drag on a word moves its start time (with snap + ripple/stretch handled in
    // WordSyncMode), not strike-painting. Vertical drag still scrolls when not over a word.
    @Nullable private WordSyncMode wordSyncMode;
    private boolean wordSyncDragging = false;
    private long wordSyncDownStartMs = 0;
    private float wordSyncDownX = 0f;

    public TranscriptPanelView(Context context) { this(context, null); }

    public TranscriptPanelView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        density = getResources().getDisplayMetrics().density;
        padX = 14 * density;
        padY = 12 * density;
        textPaint.setColor(WORD);
        // Kept at 17sp, NOT the record's 11px: every word is a tap target (seek, strike,
        // edit), and at 11sp a line is ~19dp tall — under the 28dp floor. See the lane report.
        textPaint.setTextSize(17 * density);
        // IBM Plex Sans — the record's body face (--f-body), "for anything meant to be READ".
        Typeface body = com.fadcam.ui.type.Type.body(context, com.fadcam.ui.type.Type.REGULAR);
        textPaint.setTypeface(body != null ? body : Typeface.DEFAULT);
        strikePaint.setColor(WORD_STRUCK);
        strikePaint.setStrokeWidth(2 * density);
        activePaint.setColor(PLAYING_FILL);
        searchPaint.setColor(Studio.alpha(Studio.CAREFUL, 0x55));        // yellow for search matches
        searchCurrentPaint.setColor(Studio.alpha(Studio.CAREFUL, 0xAA)); // amber for the current match
        breakPaint.setColor(Studio.ARMED);         // cyan break indicator
        breakPaint.setStrokeWidth(2 * density);
        gutterWidthPx = GUTTER_WIDTH_DP * density;
        gutterGapPx = GUTTER_GAP_DP * density;
        // Paragraph rails: record 06's grab rail (.tscgrab) is white at 30% on the scrim.
        gutterPaint.setColor(Studio.alpha(Studio.DRAWER_INK, 0x4D));
        gutterPaint.setStyle(Paint.Style.FILL);
        gutterSelectedPaint.setColor(Studio.alpha(Studio.DRAWER_INK, 0xAA));
        gutterSelectedPaint.setStyle(Paint.Style.FILL);
        touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
        setClickable(true);
        // A self-drawn view has no text of its own for a screen reader or a hover to announce.
        setContentDescription(context.getString(com.fadcam.R.string.lane_b_transcript_panel));
    }

    public void setListener(@NonNull Listener l) { this.listener = l; }

    // SPEC_20260829_WORD_SYNC
    public void setWordSyncMode(@Nullable WordSyncMode m) { this.wordSyncMode = m; invalidate(); }
    @Nullable public WordSyncMode getWordSyncMode() { return wordSyncMode; }
    @Nullable public Transcript getTranscript() { return transcript; }

    public void setTranscript(@Nullable Transcript t) {
        // Another piece of the same recording has its own copy of the words: the page stays where it was.
        boolean same = sound != null && transcript != null && t != null && t.words.size() == transcript.words.size();
        if (t != transcript) setAsked(java.util.Collections.emptyList());
        if (question != null) question.opened();
        this.transcript = t;
        this.paragraphData = TranscriptParagraphs.of(t);
        this.selectedParagraph = -1;
        this.collapsedParagraphs.clear();
        lastGutterTapIndex = -1;
        lastGutterTapTime = 0;
        laidOutForWidth = -1;
        if (!same) scrollY = 0;
        requestLayout();
        invalidate();
        tellWords();
    }

    /**
     * Set the source-time range owned by the clip on screen. Words outside it are drawn
     * dimmed (they belong to another clip of the same source). Pass an unbounded range to
     * clear. No-ops when unchanged so the 50ms playhead updater can call this freely.
     */
    public void setClipWindow(long inMs, long outMs) {
        if (inMs == clipWindowInMs && outMs == clipWindowOutMs) return;
        clipWindowInMs = inMs;
        clipWindowOutMs = outMs;
        invalidate();
    }

    public void clearClipWindow() {
        setClipWindow(Long.MIN_VALUE, Long.MAX_VALUE);
    }

    /** Whether this word's source time falls inside the current clip's trim. */
    private boolean inClipWindow(@NonNull TranscriptWord w) {
        return w.startMs >= clipWindowInMs && w.startMs <= clipWindowOutMs;
    }

    /** True if the word at {@code index} belongs to a DIFFERENT clip of the same source. */
    public boolean isOutsideClipWindow(int index) {
        TranscriptWord w = getWord(index);
        return w != null && !inClipWindow(w);
    }

    /** Highlight the currently-playing word, scrolling only if it's off-screen. */
    public void setActiveSourceMs(long sourceMs) {
        if (transcript == null) return;
        int idx = soundOn() ? sound.playing() : transcript.indexAtOrBeforeTime(sourceMs);
        if (idx == activeIndex) return;
        activeIndex = idx;
        ensureWordVisible(idx);
        invalidate();
        if (listener != null) listener.onActiveWordChanged(activeIndex);
    }

    /** Index of the word currently highlighted by playback, or -1. */
    public int getActiveIndex() {
        return activeIndex;
    }

    /**
     * Scrolls just enough to bring the word into view IF it's near/over an edge.
     * If it's already comfortably visible, the view does NOT move — this avoids
     * the disorienting "centre on every word" jump.
     */
    private void ensureWordVisible(int idx) {
        if (idx < 0 || idx >= wordY.length || laidOutForWidth != getWidth()) return;
        float top = wordY[idx];
        float bottom = top + lineHeight;
        int h = getHeight();
        int margin = (int) lineHeight;
        if (top - scrollY < margin) {
            scrollY = Math.max(0, (int) (top - margin));
        } else if (bottom - scrollY > h - margin) {
            scrollY = Math.min(maxScrollY, (int) (bottom - h + margin));
        }
    }

    // ── Search ───────────────────────────────────────────────────────

    /**
     * Find words containing {@code query} (case-insensitive). Returns the match
     * count. The first match becomes current and is scrolled into view.
     */
    public int search(@Nullable String query) {
        searchMatches = new java.util.ArrayList<>();
        searchMatchSet.clear();
        searchCurrent = -1;
        if (transcript != null && query != null && !query.trim().isEmpty()) {
            String q = query.trim().toLowerCase();
            for (int i = 0; i < transcript.words.size(); i++) {
                if (transcript.words.get(i).text.toLowerCase().contains(q)) {
                    searchMatches.add(i);
                    searchMatchSet.add(i);
                }
            }
            if (!searchMatches.isEmpty()) {
                searchCurrent = 0;
                scrollToWordCentered(searchMatches.get(0));
            }
        }
        invalidate();
        return searchMatches.size();
    }

    /** Move to the next/previous search match (wraps). Returns the 1-based index. */
    public int moveSearch(int dir) {
        if (searchMatches.isEmpty()) return 0;
        searchCurrent = (searchCurrent + dir + searchMatches.size()) % searchMatches.size();
        scrollToWordCentered(searchMatches.get(searchCurrent));
        invalidate();
        return searchCurrent + 1;
    }

    public int getSearchCurrentOneBased() {
        return searchCurrent + 1;
    }

    /** Live view of the matched word indices (for mirroring hits on the timeline tape). */
    @NonNull
    public java.util.Set<Integer> getSearchMatchSet() {
        return searchMatchSet;
    }

    public int getSearchTotal() {
        return searchMatches.size();
    }

    public void clearSearch() {
        searchMatches = new java.util.ArrayList<>();
        searchMatchSet.clear();
        searchCurrent = -1;
        invalidate();
    }

    private void scrollToWordCentered(int idx) {
        if (idx < 0 || idx >= wordY.length || laidOutForWidth != getWidth()) return;
        int desired = (int) (wordY[idx] - getHeight() * 0.4f);
        scrollY = Math.max(0, Math.min(desired, maxScrollY));
    }

    // ── Layout ───────────────────────────────────────────────────────

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        layoutWords(w);
    }

    private void layoutWords(int width) {
        if (transcript == null || width <= 0) {
            wordX = wordY = wordW = new float[0];
            totalHeight = 0;
            maxScrollY = 0;
            laidOutForWidth = width;
            return;
        }
        int n = transcript.words.size();
        wordX = new float[n];
        wordY = new float[n];
        wordW = new float[n];
        gapX = new float[sound == null ? 0 : n];
        gapW = new float[gapX.length];

        Paint.FontMetrics fm = textPaint.getFontMetrics();
        lineHeight = (fm.descent - fm.ascent) + 6 * density;
        baselineOffset = -fm.ascent + 3 * density;
        spaceW = textPaint.measureText(" ");

        float gutterRight = gutterWidthPx + gutterGapPx + padX;
        float maxRight = width - padX;
        float x = gutterRight, y = padY;
        if (paragraphData != null && paragraphData.paragraphCount() > 0) {
            for (int p = 0; p < paragraphData.paragraphCount(); p++) {
                int[] range = paragraphData.paragraphs.get(p);
                int s = range[0], e = range[1];
                if (s < 0 || e >= n) continue;
                boolean collapsed = collapsedParagraphs.contains(p);
                if (collapsed) {
                    if (x != gutterRight) { y += lineHeight; x = gutterRight; }
                    String summary = buildParagraphSummary(p);
                    float wW = textPaint.measureText(summary);
                    wordX[s] = x;
                    wordY[s] = y;
                    wordW[s] = wW;
                    for (int w = s + 1; w <= e; w++) { wordX[w] = -10000; wordY[w] = y; wordW[w] = 0; }
                    y += lineHeight;
                    x = gutterRight;
                } else {
                    for (int w = s; w <= e; w++) {
                        String text = transcript.words.get(w).text;
                        float wW = textPaint.measureText(text);
                        if (x > gutterRight && x + wW > maxRight) {
                            x = gutterRight;
                            y += lineHeight;
                        }
                        wordX[w] = x;
                        wordY[w] = y;
                        wordW[w] = wW;
                        x += wW + spaceW;
                        float gap = gapPill(w);
                        if (gap > 0) {
                            if (x + gap > maxRight) { x = gutterRight; y += lineHeight; }
                            gapX[w] = x;
                            gapW[w] = gap;
                            x += gap + spaceW;
                        }
                        if (transcript.words.get(w).forceLineBreakAfter && w != e) {
                            x = gutterRight;
                            y += lineHeight;
                        }
                    }
                }
            }
        } else {
            for (int i = 0; i < n; i++) {
                String text = transcript.words.get(i).text;
                float wW = textPaint.measureText(text);
                if (x > gutterRight && x + wW > maxRight) {
                    x = gutterRight;
                    y += lineHeight;
                }
                wordX[i] = x;
                wordY[i] = y;
                wordW[i] = wW;
                x += wW + spaceW;
                float gap = gapPill(i);
                if (gap > 0) {
                    if (x + gap > maxRight) { x = gutterRight; y += lineHeight; }
                    gapX[i] = x;
                    gapW[i] = gap;
                    x += gap + spaceW;
                }
            }
        }
        totalHeight = y + lineHeight + padY;
        maxScrollY = (int) Math.max(0, totalHeight - getHeight());
        laidOutForWidth = width;
    }

    /** How wide the pill for the quiet after a word is; 0 = none. */
    private float gapPill(int i) {
        long ms = sound == null ? 0 : sound.gapAfter(i);
        return ms <= 0 ? 0 : gapPaint().measureText(gapText(ms)) + 14 * density;
    }

    private String gapText(long ms) {
        return getContext().getString(com.fadcam.R.string.sound_seconds, String.format(java.util.Locale.getDefault(), "%.1f", ms / 1000f));
    }

    private final TextPaint gapPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);

    private TextPaint gapPaint() {
        gapPaint.setTypeface(textPaint.getTypeface());
        gapPaint.setTextSize(textPaint.getTextSize() * 0.76f);
        gapPaint.setFontFeatureSettings("tnum");
        return gapPaint;
    }

    private String buildParagraphSummary(int paraIdx) {
        if (transcript == null || paragraphData == null) return "";
        // D5 — speaker prefix, if any
        String speaker = transcript.getParagraphSpeaker(paraIdx);
        String prefix = (speaker != null && !speaker.trim().isEmpty()) ? speaker.trim() + ": " : "";
        // D4 — a named paragraph IS a chapter; show its title when present
        String chapter = transcript.getChapterTitle(paraIdx);
        if (chapter != null && !chapter.trim().isEmpty()) {
            int[] range = paragraphData.paragraphs.get(paraIdx);
            int s = range[0], e = range[1];
            long durMs = transcript.words.get(e).endMs - transcript.words.get(s).startMs;
            if (durMs < 0) durMs = 0;
            return prefix + chapter.trim() + "  (" + formatParagraphDuration(durMs) + ")";
        }
        int[] range = paragraphData.paragraphs.get(paraIdx);
        int s = range[0], e = range[1];
        int take = Math.min(6, e - s + 1);
        StringBuilder sb = new StringBuilder();
        sb.append(prefix);
        for (int i = 0; i < take; i++) {
            if (i > 0) sb.append(' ');
            sb.append(transcript.words.get(s + i).text);
        }
        if (take < e - s + 1) sb.append(" …");
        long durMs = transcript.words.get(e).endMs - transcript.words.get(s).startMs;
        if (durMs < 0) durMs = 0;
        sb.append("  (").append(formatParagraphDuration(durMs)).append(")");
        return sb.toString();
    }

    /** D4 — YouTube chapter export for this transcript. */
    @NonNull
    public String getYoutubeChaptersText() {
        if (transcript == null || paragraphData == null) return "";
        return Transcript.toYoutubeChapters(transcript, paragraphData);
    }

    /** Far apart, and none of them the playhead's or the chosen one's: gold, violet, green, orange, blue, rose. */
    private static final float[] PEOPLE_HUES = {45, 265, 145, 20, 215, 335};

    /** D5: a person's colour. By their place among {@code all}, so two people never look alike (by the name alone they did). */
    public static int getSpeakerColor(@NonNull String speaker, @NonNull java.util.List<String> all) {
        int i = Math.max(0, all.indexOf(speaker.trim()));
        return android.graphics.Color.HSVToColor(new float[]{PEOPLE_HUES[i % PEOPLE_HUES.length], i % 12 < 6 ? 0.55f : 0.3f, 0.95f});
    }

    private static String formatParagraphDuration(long ms) {
        long sec = ms / 1000;
        long m = sec / 60;
        long s = sec % 60;
        if (m > 0) return m + ":" + String.format(java.util.Locale.US, "%02d", s);
        return s + "s";
    }

    public boolean isParagraphCollapsed(int paraIdx) { return collapsedParagraphs.contains(paraIdx); }

    // ── Draw ─────────────────────────────────────────────────────────

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        if (transcript == null) return;
        if (laidOutForWidth != getWidth()) layoutWords(getWidth());

        if (paragraphData != null && paragraphData.paragraphCount() > 0 && wordY.length > 0) {
            float railW = 4f * density;
            float railR = 2f * density;
            float cx = gutterWidthPx / 2f;
            int vh = getHeight();
            java.util.List<String> people = PeopleNames.in(transcript);
            for (int p = 0; p < paragraphData.paragraphCount(); p++) {
                int[] range = paragraphData.paragraphs.get(p);
                int s = range[0];
                int e = range[1];
                if (s < 0 || e >= wordY.length) continue;
                float top = wordY[s] - scrollY;
                float bottom = wordY[e] - scrollY + lineHeight;
                if (bottom < 0 || top > vh) continue;
                float t = Math.max(0, top);
                float b = Math.min(vh, bottom);
                if (b - t < 2f * density) continue;
                RectF r = new RectF(cx - railW / 2f, t, cx + railW / 2f, b);
                boolean isSelected = (p == selectedParagraph) || (gutterReorderDragging && p == draggedParagraph);
                Paint pp;
                String spk = transcript.getParagraphSpeaker(p);
                if (spk != null && !spk.trim().isEmpty()) {
                    int col = getSpeakerColor(spk, people);
                    Paint spPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
                    spPaint.setStyle(Paint.Style.FILL);
                    // Selected speaker rail is brighter, unselected slightly dimmed but still coloured
                    spPaint.setColor(col);
                    spPaint.setAlpha(isSelected ? 220 : 170);
                    pp = isSelected ? spPaint : spPaint;
                    // Keep a white outline for selected speaker rail so it still pops
                    if (isSelected) {
                        Paint outline = new Paint(Paint.ANTI_ALIAS_FLAG);
                        outline.setStyle(Paint.Style.STROKE);
                        outline.setStrokeWidth(1.5f * density);
                        outline.setColor(Studio.DRAWER_INK);
                        outline.setAlpha(120);
                        canvas.drawRoundRect(r, railR, railR, pp);
                        canvas.drawRoundRect(r, railR, railR, outline);
                        if (gutterReorderDragging && p == draggedParagraph) pp.setAlpha(120);
                        continue;
                    }
                } else {
                    // G16: selected paragraph rail changes colour so its extent is obvious (not just white)
                    if (isSelected) {
                        Paint sel = new Paint(Paint.ANTI_ALIAS_FLAG);
                        sel.setStyle(Paint.Style.FILL);
                        sel.setColor(Studio.ARMED);
                        sel.setAlpha(210);
                        pp = sel;
                    } else {
                        pp = gutterPaint;
                    }
                }
                if (gutterReorderDragging && p == draggedParagraph) pp.setAlpha(120);
                canvas.drawRoundRect(r, railR, railR, pp);
                if (gutterReorderDragging && p == draggedParagraph) pp.setAlpha(255);
            }
            if (gutterReorderDragging && dragTargetParagraph >= 0) {
                int count = paragraphData.paragraphCount();
                int target = dragTargetParagraph;
                if (target != draggedParagraph) {
                    float lineY;
                    if (target >= count) {
                        int[] last = paragraphData.paragraphs.get(count - 1);
                        lineY = wordY[last[1]] + lineHeight - scrollY;
                    } else if (target <= 0) {
                        int[] first = paragraphData.paragraphs.get(0);
                        lineY = wordY[first[0]] - scrollY;
                    } else {
                        int[] r = paragraphData.paragraphs.get(target);
                        lineY = wordY[r[0]] - scrollY;
                    }
                    Paint lp = new Paint(Paint.ANTI_ALIAS_FLAG);
                    // "Drop here" is a hint about geometry — GUIDE's role. It wore a ROOM
                    // colour (Avatar's deep violet), which is an identity, not a hint.
                    lp.setColor(Studio.GUIDE);
                    lp.setStrokeWidth(3f * density);
                    float left = gutterWidthPx + gutterGapPx;
                    canvas.drawLine(left, lineY, getWidth() - padX, lineY, lp);
                }
            }
        }

        int n = transcript.words.size();
        int h = getHeight();
        for (int i = 0; i < n; i++) {
            float wy = wordY[i] - scrollY;
            if (wy + lineHeight < 0 || wy > h) continue; // offscreen
            TranscriptWord w = transcript.words.get(i);
            int para = paragraphData != null ? paragraphData.paragraphOf(i) : -1;
            boolean collapsed = para >= 0 && collapsedParagraphs.contains(para);
            if (collapsed) {
                int[] range = paragraphData.paragraphs.get(para);
                if (i != range[0]) continue;
                String summary = buildParagraphSummary(para);
                textPaint.setColor(SUMMARY);
                float baseY = wy + baselineOffset;
                float maxW = getWidth() - (gutterWidthPx + gutterGapPx + padX) - padX;
                String draw = summary;
                if (textPaint.measureText(draw) > maxW) {
                    while (draw.length() > 0 && textPaint.measureText(draw + "…") > maxW) draw = draw.substring(0, draw.length() - 1);
                    draw = draw + "…";
                }
                canvas.drawText(draw, wordX[i], baseY, textPaint);
                continue;
            }
            boolean outside = sound == null && !inClipWindow(w);
            boolean struck = w.struck || sound != null && sound.gone(i);
            int look = sound == null ? SoundMode.PLAIN : sound.look(i);

            boolean playing = i == activeIndex && !struck;
            if (playing) {
                // .tscb mark: radius 3, padding 0 3px.
                RectF bg = new RectF(wordX[i] - 3 * density, wy,
                        wordX[i] + wordW[i] + 3 * density, wy + lineHeight);
                canvas.drawRoundRect(bg, 3 * density, 3 * density, activePaint);
            }
            if (searchMatchSet.contains(i)) {
                RectF hl = new RectF(wordX[i] - 2 * density, wy,
                        wordX[i] + wordW[i] + 2 * density, wy + lineHeight);
                boolean isCurrent = searchCurrent >= 0
                        && i == searchMatches.get(searchCurrent);
                canvas.drawRoundRect(hl, 4 * density, 4 * density,
                        isCurrent ? searchCurrentPaint : searchPaint);
            }

            boolean inQuestion = asked.contains(i);
            boolean filled = inQuestion || look == SoundMode.PICKED || look == SoundMode.GOING;
            if (filled) {
                playing = false;
                breakFill.setColor(look == SoundMode.PICKED ? Studio.ARMED : Studio.CAREFUL);
                // Picked words next to each other read as one stretch.
                boolean on = look == SoundMode.PICKED && i + 1 < n && wordY[i + 1] == wordY[i] && sound.look(i + 1) == look;
                canvas.drawRoundRect(new RectF(wordX[i] - 3 * density, wy, wordX[i] + wordW[i] + (on ? spaceW : 3 * density), wy + lineHeight),
                        3 * density, 3 * density, breakFill);
            }
            if (i < gapW.length && gapW[i] > 0) {
                float gy = gapY(i) - scrollY;
                breakFill.setColor(Studio.alpha(Studio.CAREFUL, 0x33));
                canvas.drawRoundRect(new RectF(gapX[i], gy + 2 * density, gapX[i] + gapW[i], gy + lineHeight - 2 * density),
                        lineHeight / 2f, lineHeight / 2f, breakFill);
                TextPaint gp = gapPaint();
                gp.setColor(Studio.CAREFUL);
                canvas.drawText(gapText(sound.gapAfter(i)), gapX[i] + 7 * density,
                        gy + lineHeight / 2f - (gp.ascent() + gp.descent()) / 2f, gp);
            }
            // Outside the current clip's trim = another clip's words: dimmed, still legible
            // and still tappable (a tap there navigates to that clip).
            // The playing word takes dark ink on its pink fill — unless a search highlight has
            // just been painted over it, where the normal ink still reads.
            int who = sound == null || struck ? 0 : sound.colour(i);
            textPaint.setColor(filled ? Studio.ON_GO
                    : playing && !searchMatchSet.contains(i) ? PLAYING_INK
                    : outside ? WORD_OUTSIDE
                    : (struck ? WORD_STRUCK : who != 0 ? who : WORD));
            float baseY = wy + baselineOffset;
            // W1-P016: a word set bold in captions reads bold here too (drawn heavier in place, so the layout stays).
            textPaint.setFakeBoldText(w.bold);
            canvas.drawText(w.text, wordX[i], baseY, textPaint);
            textPaint.setFakeBoldText(false);
            if (look == SoundMode.UM) {
                breakFill.setColor(Studio.CAREFUL);
                canvas.drawRect(wordX[i], baseY + 3 * density, wordX[i] + wordW[i], baseY + 5 * density, breakFill);
            }
            if (struck) {
                strikePaint.setColor(outside ? WORD_OUTSIDE : WORD_STRUCK);
                float midY = wy + lineHeight / 2f;
                canvas.drawLine(wordX[i], midY, wordX[i] + wordW[i], midY, strikePaint);
            }
            if (w.forceLineBreakAfter) {
                float cx = wordX[i] + wordW[i] + spaceW * 0.4f;
                float cy = wy + lineHeight * 0.65f;
                float s = 3 * density;
                // small downward-pointing triangle
                canvas.drawLine(cx - s, cy - s, cx, cy + s, breakPaint);
                canvas.drawLine(cx, cy + s, cx + s, cy - s, breakPaint);
            }
            // SPEC_20260829_WORD_SYNC — pinned anchor for STRETCH (long-press to pin).
            if (wordSyncMode != null && wordSyncMode.isActive() && wordSyncMode.isPinned(i)) {
                float px = wordX[i] + wordW[i] / 2f;
                float py = wy - 2f * density;
                // Small filled pin dot above the word
                Paint pinPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
                pinPaint.setColor(Studio.CAREFUL);
                pinPaint.setStyle(Paint.Style.FILL);
                canvas.drawCircle(px, py, 3.5f * density, pinPaint);
                pinPaint.setStyle(Paint.Style.STROKE);
                pinPaint.setStrokeWidth(1f * density);
                pinPaint.setColor(Studio.GROUND);
                pinPaint.setAlpha(90);
                canvas.drawCircle(px, py, 3.5f * density, pinPaint);
            }
        }
    }

    // ── Touch / gestures ─────────────────────────────────────────────

    private boolean isGutterHit(float x) {
        return x < gutterWidthPx + gutterGapPx + 8f * density;
    }

    private int paragraphAt(float contentY) {
        if (paragraphData == null || wordY.length == 0) return -1;
        for (int p = 0; p < paragraphData.paragraphCount(); p++) {
            int[] r = paragraphData.paragraphs.get(p);
            int s = r[0];
            int e = r[1];
            if (s < 0 || e >= wordY.length) continue;
            float top = wordY[s];
            float bottom = wordY[e] + lineHeight;
            if (contentY >= top && contentY <= bottom) return p;
        }
        return -1;
    }

    public int getSelectedParagraph() { return selectedParagraph; }

    public void setSelectedParagraph(int p) {
        if (paragraphData == null) return;
        if (p < -1 || p >= paragraphData.paragraphCount()) return;
        selectedParagraph = p;
        invalidate();
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = e.getX();
                downY = e.getY();
                touchSlop = com.fadcam.ui.faditor.pick.HoldSlop.px(e, density);
                downIndex = -1;
                downGutterParagraph = -1;
                gutterDown = isGutterHit(downX);
                if (gutterDown) {
                    downGutterParagraph = paragraphAt(downY + scrollY);
                    longPressFired = false;
                    painting = false;
                    scrolling = false;
                    scrollStartY = scrollY;
                    if (downGutterParagraph >= 0) {
                        handler.postDelayed(gutterLongPressRunnable, ViewConfiguration.getLongPressTimeout());
                    }
                    return true;
                }
                downIndex = wordAt(downX, downY + scrollY);
                longPressFired = false;
                painting = false;
                scrolling = false;
                scrollStartY = scrollY;
                // SPEC_20260829_WORD_SYNC — while active, long-press pins for STRETCH anchor,
                // horizontal drag moves timing (with snap+ripple). Vertical drag still scrolls if not over a word.
                // Keep long-press alive for pin toggle (see onLongPress), suppress strike-painting there.
                if (wordSyncMode != null && wordSyncMode.isActive() && downIndex >= 0 && transcript != null) {
                    // Allow long-press to toggle pin; drag will start on MOVE beyond slop.
                    handler.postDelayed(longPressRunnable, ViewConfiguration.getLongPressTimeout());
                    return true;
                }
                if (downIndex >= 0) {
                    handler.postDelayed(longPressRunnable,
                            ViewConfiguration.getLongPressTimeout());
                }
                return true;

            case MotionEvent.ACTION_MOVE: {
                // SPEC_20260829_WORD_SYNC — horizontal word-timing drag (with snap + ripple/stretch).
                if (wordSyncDragging && wordSyncMode != null && wordSyncMode.isActive()) {
                    float dxWord = e.getX() - wordSyncDownX;
                    double msPerPx = wordSyncMode.getMsPerPixel();
                    long desired = wordSyncDownStartMs + (long) (dxWord * msPerPx);
                    wordSyncMode.dragTo(desired);
                    invalidate();
                    return true;
                }
                // Word Sync: if finger is on a word and moves horizontally, start timing drag (not scroll).
                if (wordSyncMode != null && wordSyncMode.isActive() && downIndex >= 0 && !wordSyncDragging
                        && !painting && !longPressFired && transcript != null) {
                    float dxWord = e.getX() - downX;
                    float dyWord = e.getY() - downY;
                    if (Math.abs(dxWord) > touchSlop && Math.abs(dxWord) > Math.abs(dyWord)) {
                        handler.removeCallbacks(longPressRunnable);
                        wordSyncDragging = true;
                        wordSyncDownX = downX;
                        wordSyncDownStartMs = transcript.words.get(downIndex).startMs;
                        wordSyncMode.beginDrag(downIndex);
                        // Now treat this MOVE as first drag delta.
                        double msPerPx = wordSyncMode.getMsPerPixel();
                        long desired = wordSyncDownStartMs + (long) (dxWord * msPerPx);
                        wordSyncMode.dragTo(desired);
                        invalidate();
                        return true;
                    } else if (Math.abs(dyWord) > touchSlop && Math.abs(dyWord) > Math.abs(dxWord)) {
                        handler.removeCallbacks(longPressRunnable);
                        // Vertical dominates — fall through to scrolling below.
                    }
                }
                float dx = e.getX() - downX;
                float dy = e.getY() - downY;
                if (gutterDown) {
                    if (gutterReorderDragging) {
                        dragCurrentRawY = e.getY();
                        float contentY = dragCurrentRawY + scrollY;
                        int target = insertionIndexForY(contentY);
                        if (target < 0) target = draggedParagraph;
                        if (target == draggedParagraph || target == draggedParagraph + 1) {
                            dragTargetParagraph = draggedParagraph;
                        } else {
                            dragTargetParagraph = target;
                        }
                        float y = e.getY();
                        int h = getHeight();
                        if (y < 60 && scrollY > 0) { scrollY = Math.max(0, scrollY - 14); postInvalidateOnAnimation(); }
                        else if (y > h - 60 && scrollY < maxScrollY) { scrollY = Math.min(maxScrollY, scrollY + 14); postInvalidateOnAnimation(); }
                        invalidate();
                        return true;
                    }
                    if (!scrolling && (Math.abs(dx) > touchSlop || Math.abs(dy) > touchSlop)) {
                        handler.removeCallbacks(gutterLongPressRunnable);
                        handler.removeCallbacks(longPressRunnable);
                        scrolling = true;
                    }
                    if (scrolling) {
                        scrollY = Math.max(0, Math.min(maxScrollY, scrollStartY - (int) dy));
                        invalidate();
                    }
                    return true;
                }
                if (painting) {
                    // Ignore tiny jitter so a still long-press → edit dialog (not a strike).
                    if (!strikeStarted && Math.hypot(dx, dy) < touchSlop) return true;
                    int idx = wordAt(e.getX(), e.getY() + scrollY);
                    if (soundOn()) {
                        float edge = 48 * density;
                        if (e.getY() < edge) scrollY = Math.max(0, scrollY - Math.round(8 * density));
                        else if (e.getY() > getHeight() - edge) scrollY = Math.min(maxScrollY, scrollY + Math.round(8 * density));
                        if (idx >= 0) sound.sweep(downIndex, idx);
                        strikeStarted = true;
                        invalidate();
                        return true;
                    }
                    if (idx >= 0 && transcript != null) {
                        if (!strikeStarted) {
                            // First real drag begins strike-painting: toggle the pressed
                            // word and paint that state across the drag (power gesture).
                            strikeStarted = true;
                            TranscriptWord dw = transcript.words.get(downIndex);
                            dw.struck = !dw.struck;
                            paintTargetStruck = dw.struck;
                        }
                        transcript.words.get(idx).struck = paintTargetStruck;
                        invalidate();
                    }
                    return true;
                }
                if (!longPressFired && (Math.abs(dx) > touchSlop || Math.abs(dy) > touchSlop)) {
                    handler.removeCallbacks(longPressRunnable);
                    scrolling = true;
                }
                if (scrolling) {
                    scrollY = Math.max(0, Math.min(maxScrollY, scrollStartY - (int) dy));
                    invalidate();
                }
                return true;
            }

            case MotionEvent.ACTION_UP:
                handler.removeCallbacks(longPressRunnable);
                // SPEC_20260829_WORD_SYNC — end the timing drag (one undo step, however many words moved).
                if (wordSyncDragging) {
                    float dxWord = Math.abs(e.getX() - wordSyncDownX);
                    float dyWord = Math.abs(e.getY() - downY);
                    boolean wasTap = dxWord < touchSlop && dyWord < touchSlop;
                    wordSyncDragging = false;
                    if (wasTap) {
                        if (wordSyncMode != null) wordSyncMode.cancelDrag();
                        // Fall through to tap handling — tap a word still opens the retype editor
                        // in Word Sync (SPEC §3.2), and you can move between words without Done.
                    } else {
                        if (wordSyncMode != null) wordSyncMode.endDrag();
                        invalidate();
                        gutterDown = false;
                        downGutterParagraph = -1;
                        return true;
                    }
                }
                if (gutterDown) {
                    handler.removeCallbacks(gutterLongPressRunnable);
                    if (gutterReorderDragging) {
                        int from = draggedParagraph;
                        int to = dragTargetParagraph;
                        gutterReorderDragging = false;
                        draggedParagraph = -1;
                        dragTargetParagraph = -1;
                        gutterDown = false;
                        downGutterParagraph = -1;
                        if (from >= 0 && to >= 0 && from != to && listener != null) {
                            int adjTo = to > from ? to - 1 : to;
                            int count = paragraphData != null ? paragraphData.paragraphCount() : 0;
                            if (adjTo < 0) adjTo = 0;
                            if (adjTo >= count) adjTo = count - 1;
                            if (from != adjTo) listener.onParagraphReordered(from, adjTo);
                        }
                        invalidate();
                        return true;
                    }
                    if (!scrolling) {
                        int gp = paragraphAt(e.getY() + scrollY);
                        if (gp < 0) gp = downGutterParagraph;
                        if (gp >= 0) {
                            long now = e.getEventTime();   // when the finger lifted, not when a busy app got to it
                            if (gp == lastGutterTapIndex && now - lastGutterTapTime <= DOUBLE_TAP_TIMEOUT_MS) {
                                if (collapsedParagraphs.contains(gp)) collapsedParagraphs.remove(gp);
                                else collapsedParagraphs.add(gp);
                                laidOutForWidth = -1;
                                requestLayout();
                                invalidate();
                                performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
                                lastGutterTapIndex = -1;
                                lastGutterTapTime = 0;
                            } else {
                                selectedParagraph = gp;
                                invalidate();
                                performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY);
                                lastGutterTapIndex = gp;
                                lastGutterTapTime = now;
                            }
                        } else {
                            lastGutterTapIndex = -1;
                            lastGutterTapTime = 0;
                        }
                    } else {
                        lastGutterTapIndex = -1;
                        lastGutterTapTime = 0;
                    }
                    gutterDown = false;
                    downGutterParagraph = -1;
                    return true;
                }
                if (painting && soundOn()) return true;   // the stretch stays picked: the bar has what can be done with it
                if (painting) {
                    if (strikeStarted) {
                        if (listener != null) listener.onStrikesChanged();
                    } else if (downIndex >= 0 && transcript != null && listener != null) {
                        // Long-press without a drag → open the manual word-edit dialog.
                        listener.onEditWord(downIndex, transcript.words.get(downIndex).text);
                    }
                } else if (!longPressFired && !scrolling) {
                    // D4 — tap a collapsed paragraph's label to rename it → chapter
                    int para = collapsedParagraphAt(e.getY() + scrollY);
                    if (para >= 0 && transcript != null && listener != null) {
                        String cur = transcript.getChapterTitle(para);
                        if (cur == null) cur = "";
                        listener.onParagraphRenameRequested(para, cur);
                        lastTapIndex = -1;
                        lastTapTime = 0;
                        return true;
                    }
                    // Tap → highlight THIS word immediately (it stays put under the
                    // finger; no scroll) and seek the player to it.
                    // Double-tap → toggle a forced caption line break after the word.
                    if (soundOn() && transcript != null && soundTap(e.getX(), e.getY() + scrollY)) {
                        lastTapIndex = -1;
                        lastTapTime = 0;
                        return true;
                    }
                    int idx = wordAt(e.getX(), e.getY() + scrollY);
                    if (idx >= 0 && transcript != null && listener != null) {
                        long now = e.getEventTime();   // when the finger lifted, not when a busy app got to it
                        boolean outside = sound == null && isOutsideClipWindow(idx);
                        if (outside) {
                            // Another clip's word: this tap is NAVIGATION. The host re-homes
                            // the source time onto whichever clip owns it and selects it, so
                            // don't consume the tap as a caption line-break instead.
                            lastTapIndex = -1;
                            lastTapTime = 0;
                            listener.onSeekToMs(seekTargetMsFor(idx));
                        } else if (idx == lastTapIndex
                                && now - lastTapTime <= DOUBLE_TAP_TIMEOUT_MS) {
                            transcript.words.get(idx).forceLineBreakAfter =
                                    !transcript.words.get(idx).forceLineBreakAfter;
                            paragraphData = TranscriptParagraphs.of(transcript);
                            collapsedParagraphs.clear();
                            layoutWords(getWidth());
                            invalidate();
                            listener.onLineBreaksChanged();
                            lastTapIndex = -1;
                            lastTapTime = 0;
                        } else {
                            lastTapIndex = idx;
                            lastTapTime = now;
                            activeIndex = idx;
                            invalidate();
                            // Retarget BEFORE the seek: the drawer must follow the word the
                            // user can see under his finger, and the seek can re-home the
                            // panel onto a neighbouring clip, which would make this index
                            // mean a different word. The host ignores this entirely while
                            // the drawer is closed, so a plain tap is unchanged.
                            listener.onWordTapped(idx);
                            if (soundOn()) sound.go(idx);
                            else listener.onSeekToMs(seekTargetMsFor(idx));
                        }
                    }
                }
                return true;

            case MotionEvent.ACTION_CANCEL:
                handler.removeCallbacks(longPressRunnable);
                handler.removeCallbacks(gutterLongPressRunnable);
                if (wordSyncDragging) {
                    wordSyncDragging = false;
                    if (wordSyncMode != null) wordSyncMode.cancelDrag();
                }
                gutterDown = false;
                downGutterParagraph = -1;
                gutterReorderDragging = false;
                draggedParagraph = -1;
                dragTargetParagraph = -1;
                return true;
        }
        return super.onTouchEvent(e);
    }

    private void onLongPress() {
        if (downIndex < 0 || transcript == null) return;
        // SPEC_20260829_WORD_SYNC — long-press while Word Sync is ON toggles STRETCH pin, not strike.
        if (wordSyncMode != null && wordSyncMode.isActive()) {
            boolean nowPinned = !wordSyncMode.isPinned(downIndex);
            wordSyncMode.setPinned(downIndex, nowPinned);
            longPressFired = true;
            painting = false;
            strikeStarted = false;
            performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
            invalidate();
            // Small toast so user learns the gesture (quietly, not every time).
            if (nowPinned) performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP);
            return;
        }
        longPressFired = true;
        painting = true;
        strikeStarted = false;
        if (soundOn()) sound.sweep(downIndex, downIndex);
        // Do NOT toggle yet: a release without a drag opens the edit dialog; a drag
        // begins strike-painting (see ACTION_MOVE).
        performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
    }

    private void onGutterLongPress() {
        if (downGutterParagraph < 0 || transcript == null || paragraphData == null) return;
        if (collapsedParagraphs.contains(downGutterParagraph)) return;
        gutterReorderDragging = true;
        draggedParagraph = downGutterParagraph;
        dragTargetParagraph = draggedParagraph;
        dragStartRawY = downY;
        dragCurrentRawY = downY;
        performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
        invalidate();
    }

    private int insertionIndexForY(float contentY) {
        if (paragraphData == null || wordY.length == 0) return -1;
        int count = paragraphData.paragraphCount();
        if (count == 0) return -1;
        int[] first = paragraphData.paragraphs.get(0);
        if (first[0] >=0 && first[0] < wordY.length && contentY < wordY[first[0]]) return 0;
        int[] last = paragraphData.paragraphs.get(count - 1);
        int le = last[1];
        if (le >=0 && le < wordY.length) {
            float lastBottom = wordY[le] + lineHeight;
            if (contentY > lastBottom) return count;
        }
        for (int p = 0; p < count; p++) {
            int[] r = paragraphData.paragraphs.get(p);
            int s = r[0], e = r[1];
            if (s < 0 || e >= wordY.length) continue;
            float top = wordY[s];
            float bottom = wordY[e] + lineHeight;
            if (contentY >= top && contentY <= bottom) {
                float mid = (top + bottom) / 2f;
                return contentY < mid ? p : p + 1;
            }
            if (contentY < top) return p;
        }
        return count;
    }

    /**
     * Replace the word at {@code index} with {@code newText}, splitting on whitespace
     * and distributing the original word's time span across the new words proportionally
     * by character length (mirrors the AI {@code correct_transcript} tool). Empty text
     * deletes the word. The struck state is preserved. Caller persists afterward.
     */
    /** The word at {@code index}, or null. */
    @Nullable
    public TranscriptWord getWord(int index) {
        if (transcript == null || index < 0 || index >= transcript.words.size()) return null;
        return transcript.words.get(index);
    }

    public int getWordCount() {
        return transcript != null ? transcript.words.size() : 0;
    }

    /**
     * Move the word at {@code index} to a new SOURCE start time, preserving its duration and
     * struck state. Re-lays-out + redraws so the change is visible immediately. Caller persists.
     */
    public void setWordStart(int index, long newStartMs) {
        if (transcript == null || index < 0 || index >= transcript.words.size()) return;
        TranscriptWord old = transcript.words.get(index);
        long dur = Math.max(0, old.endMs - old.startMs);
        long ns = Math.max(0, newStartMs);
        transcript.words.set(index, new TranscriptWord(old.text, ns, ns + dur,
                old.struck, old.forceLineBreakAfter, old.bold));
        paragraphData = TranscriptParagraphs.of(transcript);
        collapsedParagraphs.clear();
        laidOutForWidth = -1;
        requestLayout();
        invalidate();
        tellWords();
    }

    /**
     * Replace the {@code count} entries starting at {@code index} with ONE entry carrying the
     * whole text — spaces do NOT split. The merged entry keeps the span's existing start
     * (first entry's start) and end (last entry's end), so a slide keeps its slot exactly.
     *
     * <p>This is the "one block" half of the BLOCK/KARAOKE commit. Editing a slide-format
     * entry — a whole Bible verse sitting in one time slot — used to run through
     * {@link #editWord} and shatter into one timed word per space, destroying the slide.
     * Blank text deletes the span, matching editWord.</p>
     */
    public void editWordSpanAsBlock(int index, int count, @NonNull String newText) {
        if (transcript == null || index < 0 || index >= transcript.words.size()) return;
        int n = Math.max(1, Math.min(count, transcript.words.size() - index));
        TranscriptWord first = transcript.words.get(index);
        TranscriptWord last = transcript.words.get(index + n - 1);
        long spanStart = first.startMs;
        long spanEnd = Math.max(spanStart, last.endMs);
        // Collapse the whole run of internal whitespace so a pasted verse with newlines or
        // double spaces becomes one clean line, but never split on it.
        String block = newText.trim().replaceAll("\\s+", " ");
        java.util.List<TranscriptWord> replacement = new java.util.ArrayList<>();
        if (!block.isEmpty()) {
            replacement.add(new TranscriptWord(block, spanStart, spanEnd,
                    first.struck, last.forceLineBreakAfter, first.bold));
        }
        for (int i = 0; i < n; i++) transcript.words.remove(index);
        transcript.words.addAll(index, replacement);
        refreshWordLayout();
    }

    /**
     * Replace the {@code count} entries starting at {@code index} by splitting {@code newText}
     * on whitespace, distributing the span's time across the resulting words (karaoke commit).
     */
    public void editWordSpan(int index, int count, @NonNull String newText) {
        if (transcript == null || index < 0 || index >= transcript.words.size()) return;
        int n = Math.max(1, Math.min(count, transcript.words.size() - index));
        if (n > 1) {
            // Collapse the run into one entry spanning the same time, then let editWord split it.
            editWordSpanAsBlock(index, n, "placeholder");
            if (index >= transcript.words.size()) return;
        }
        editWord(index, newText);
    }

    /** Rebuild paragraph data + layout after words were replaced (also used by undo/redo). */
    public void refreshWordLayout() {
        if (transcript == null) return;
        paragraphData = TranscriptParagraphs.of(transcript);
        collapsedParagraphs.clear();
        laidOutForWidth = -1;
        requestLayout();
        invalidate();
        tellWords();
    }

    public void editWord(int index, @NonNull String newText) {
        if (transcript == null || index < 0 || index >= transcript.words.size()) return;
        TranscriptWord old = transcript.words.get(index);
        long spanStart = old.startMs;
        long spanEnd = old.endMs;
        String trimmed = newText.trim();
        java.util.List<TranscriptWord> replacement = new java.util.ArrayList<>();
        if (!trimmed.isEmpty()) {
            String[] toks = trimmed.split("\\s+");
            long total = Math.max(1, spanEnd - spanStart);
            int totalChars = 0;
            for (String t : toks) totalChars += Math.max(1, t.length());
            long cursor = spanStart;
            for (int x = 0; x < toks.length; x++) {
                long dur = (x == toks.length - 1) ? (spanEnd - cursor)
                        : Math.max(1, total * Math.max(1, toks[x].length()) / totalChars);
                long wEnd = Math.min(spanEnd, cursor + dur);
                boolean breakAfter = old.forceLineBreakAfter && x == toks.length - 1;
                replacement.add(new TranscriptWord(toks[x], cursor, wEnd, old.struck, breakAfter, old.bold));
                cursor = wEnd;
            }
        }
        transcript.words.remove(index);
        transcript.words.addAll(index, replacement);
        paragraphData = TranscriptParagraphs.of(transcript);
        collapsedParagraphs.clear();
        laidOutForWidth = -1;
        requestLayout();
        invalidate();
        tellWords();
    }

    /** Returns the word index at content coordinates (y already includes scroll), or -1. */
    /**
     * Where a tap on word {@code idx} should put the playhead — just INSIDE the word, not
     * exactly on its first millisecond.
     *
     * <p>Seeking to {@code startMs} exactly lands on a knife edge. The position that comes back
     * from the player can be a millisecond or two shy of what was asked for, and every consumer
     * of "which word is active" tests {@code startMs <= now}. One millisecond short and the
     * answer is the PREVIOUS word, so the highlight does not move — which reads as the tap
     * having done nothing at all, in the panel, on the timeline tape and in the caption
     * overlay at once. JoyRaptor: tapping "dreams" moved the playhead to dreams and highlighted
     * nothing, and "scrubbing ever so slightly to the right will trigger it".
     *
     * <p>The nudge is bounded by the word's own length, so a very short word cannot be skipped
     * past, and is under one frame at 30fps either way — invisible in the picture, decisive for
     * every one of those comparisons.
     */
    private long seekTargetMsFor(int idx) {
        if (transcript == null || idx < 0 || idx >= transcript.words.size()) return 0L;
        TranscriptWord w = transcript.words.get(idx);
        long span = Math.max(0L, w.endMs - w.startMs);
        return w.startMs + Math.min(25L, span / 3L);
    }

    /** The collapsed paragraph whose label row is at {@code contentY}, or -1. wordAt skips these. */
    private int collapsedParagraphAt(float contentY) {
        if (paragraphData == null) return -1;
        for (int p : collapsedParagraphs) {
            int first = paragraphData.paragraphs.get(p)[0];
            if (first >= 0 && first < wordY.length
                    && contentY >= wordY[first] && contentY <= wordY[first] + lineHeight) {
                return p;
            }
        }
        return -1;
    }

    private int wordAt(float x, float contentY) {
        for (int i = 0; i < wordX.length; i++) {
            int para = paragraphData != null ? paragraphData.paragraphOf(i) : -1;
            if (para >= 0 && collapsedParagraphs.contains(para)) continue;
            if (contentY >= wordY[i] && contentY <= wordY[i] + lineHeight
                    && x >= wordX[i] - spaceW / 2 && x <= wordX[i] + wordW[i] + spaceW / 2) {
                return i;
            }
        }
        return -1;
    }
}
