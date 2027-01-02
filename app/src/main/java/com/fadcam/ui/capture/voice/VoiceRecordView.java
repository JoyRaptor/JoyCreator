package com.fadcam.ui.capture.voice;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.Nullable;
import androidx.core.app.ActivityCompat;

import com.fadcam.R;
import com.fadcam.ui.capture.RecordButton;
import com.fadcam.ui.dialogkit.JoyToast;
import com.fadcam.ui.faditor.Studio;
import com.fadcam.ui.type.Type;

/**
 * The voice recorder's recording view: the big time, the tape recorder ({@link VoiceReelView}) with the chosen look's
 * sound on it, the bookmark strip, a line of words, and the signs by the red button. The words and signs stand on the
 * wall itself, no pill and no disc under them (the owner, 1-1: "Quiet"; 1-2 for this page). The red button begins and
 * ends the recording and the sign beside it pauses, as with the camera; his Play back, New and Undo are words.
 *
 * <p>While a take is open a line under the time says where it goes when there was something before it: "Adding to the
 * end", or after "Record from here" "Recording over from 0:04" in the careful amber, with the time in amber too. It only
 * shows and asks; {@link VoiceEngine} records, so the recording carries on when this view goes away. Sideways the reels
 * stand left and everything else right.
 */
public final class VoiceRecordView extends LinearLayout implements VoiceEngine.Listener {
    private static final int REQUEST_MIC = 7462, RED = 0xFFFF3B5C;
    /** A permission yes that comes back later than this does not start a recording by surprise. */
    private static final long MIC_ASK_WINDOW_MS = 60_000;

    private final VoiceEngine engine;
    private final TextView look, newTake, undo, clock, mode;
    private final ImageButton bookmark, pause, play;
    private final RecordButton record;
    private final VoiceReelView reels;
    private final VoiceVisualizer visualizer;
    private final VoiceBookmarkStrip strip;
    private final LinearLayout stageSide, wordSide, words;
    private final FrameLayout row;
    private final TextView dot;
    private long roomAskedAt;
    private boolean shown;
    private long micAskedAt = -1;
    @Nullable private Runnable onPlayback;

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            if (!shown) return;
            refreshTime();
            // Only a running take changes the clock: idle, the screen stays still (no redraws, no battery).
            if (engine.isRecording()) postDelayed(this, 40);
        }
    };

    public VoiceRecordView(Context c) {
        super(c);
        engine = VoiceEngine.get(c);
        int gap = VoiceUi.dp(c, 12);

        // the big time: large as drawn, for twice as large it took two lines and Record went off a small phone
        LinearLayout time = new LinearLayout(c);
        time.setGravity(Gravity.CENTER);
        dot = new TextView(c);
        dot.setBackground(VoiceUi.disc(RED));
        dot.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        LayoutParams dp = new LayoutParams(VoiceUi.dp(c, 13), VoiceUi.dp(c, 13));
        dp.rightMargin = VoiceUi.dp(c, 12);
        time.addView(dot, dp);
        clock = new TextView(c);
        clock.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 62);
        clock.setSingleLine(true);
        clock.setIncludeFontPadding(false);
        clock.setTypeface(Type.display(c, Type.BLACK));
        clock.setFontFeatureSettings("tnum");
        clock.setTextColor(Studio.INK);
        time.addView(clock, wrap());
        // where it goes, or how long the whole is
        mode = new TextView(c);
        mode.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        mode.setFontFeatureSettings("tnum");
        mode.setGravity(Gravity.CENTER);
        mode.setTypeface(Type.display(c, Type.SEMIBOLD));

        // the stage: the tape recorder behind, the chosen look in front
        FrameLayout stage = new FrameLayout(c);
        reels = new VoiceReelView(c);
        reels.setLevel(engine::level);
        stage.addView(reels, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        visualizer = new VoiceVisualizer(c);
        stage.addView(visualizer, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        strip = new VoiceBookmarkStrip(c);
        strip.setOnFlag(b -> VoiceNameDialog.show(c, b, engine));

        // the line of words
        look = VoiceUi.word(c, R.string.voice_look_tip);
        look.setOnClickListener(v -> VoiceLookPicker.show(c, o -> {
            visualizer.setLook(o.key);
            showLookName();
        }));
        newTake = VoiceUi.word(c, R.string.voice_new_tip);
        newTake.setText(R.string.voice_new);
        newTake.setOnClickListener(v -> {
            engine.newRecording();
            JoyToast.done(c, R.string.voice_new_done, Toast.LENGTH_SHORT).show();
        });
        undo = VoiceUi.word(c, R.string.voice_undo);
        undo.setText(R.string.voice_undo);
        undo.setOnClickListener(v -> engine.undo());
        words = new LinearLayout(c);
        words.setGravity(Gravity.CENTER_VERTICAL);
        words.setPadding(VoiceUi.dp(c, 6), 0, VoiceUi.dp(c, 6), 0);
        words.addView(look, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        words.addView(newTake, wrap());
        words.addView(undo, wrap());

        // Play back | Bookmark | Record, then Stop | Pause
        row = new FrameLayout(c);
        row.setClipChildren(false);
        play = VoiceUi.sign(c, R.drawable.ic_cap_last_take, R.string.voice_play_show_tip);
        play.setBackground(VoiceUi.lastTake(c));
        play.setOnClickListener(v -> { if (onPlayback != null) onPlayback.run(); });
        bookmark = VoiceUi.sign(c, R.drawable.ic_cap_flag, R.string.voice_bookmark);
        bookmark.setOnClickListener(v -> dropBookmark(false));
        bookmark.setOnLongClickListener(v -> { dropBookmark(true); return true; });
        record = new RecordButton(c);
        record.setOnClickListener(v -> onRecordPressed());
        pause = VoiceUi.sign(c, R.drawable.ic_cap_pause, R.string.voice_pause);
        pause.setOnClickListener(v -> onPausePressed());
        int side = VoiceUi.dp(c, 52), big = VoiceUi.dp(c, 88);
        row.addView(play, centred(VoiceUi.dp(c, 58), VoiceUi.dp(c, 46)));
        row.addView(bookmark, centred(side, side));
        row.addView(record, centred(big, big));
        row.addView(pause, centred(side, side));
        row.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> { if (r - l != or - ol) placeRow(r - l); });

        stageSide = new LinearLayout(c);
        stageSide.setOrientation(VERTICAL);
        wordSide = new LinearLayout(c);
        wordSide.setOrientation(VERTICAL);
        wordSide.setGravity(Gravity.CENTER_VERTICAL);
        stageSide.addView(stage, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        stageSide.addView(strip, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, VoiceUi.dp(c, 40)));
        this.time = time;
        arrange(false);

        showLookName();
        onVoiceChanged();
    }

    private final View time;
    private boolean wide;

    /** Upright all under one another; sideways the reels left and the rest right. */
    private void arrange(boolean sideways) {
        wide = sideways;
        for (ViewGroup g : new ViewGroup[]{this, wordSide}) g.removeAllViews();
        int fill = ViewGroup.LayoutParams.MATCH_PARENT, gap = VoiceUi.dp(getContext(), 12);
        setOrientation(sideways ? HORIZONTAL : VERTICAL);
        LinearLayout into = sideways ? wordSide : this;
        LayoutParams tp = new LayoutParams(fill, ViewGroup.LayoutParams.WRAP_CONTENT);
        tp.topMargin = sideways ? 0 : VoiceUi.dp(getContext(), 14);
        if (sideways) addView(stageSide, new LayoutParams(0, fill, 1f));
        into.addView(time, tp);
        LayoutParams mp = new LayoutParams(fill, ViewGroup.LayoutParams.WRAP_CONTENT);
        mp.topMargin = VoiceUi.dp(getContext(), 4);
        into.addView(mode, mp);
        if (!sideways) addView(stageSide, new LayoutParams(fill, 0, 1f));
        into.addView(words, new LayoutParams(fill, ViewGroup.LayoutParams.WRAP_CONTENT));
        LayoutParams rp = new LayoutParams(fill, VoiceUi.dp(getContext(), 104));
        if (sideways) rp.topMargin = gap;
        into.addView(row, rp);
        if (sideways) addView(wordSide, new LayoutParams(VoiceUi.dp(getContext(), 340), fill));
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        boolean sideways = w > h * 1.15f && w > VoiceUi.dp(getContext(), 520);
        if (sideways != wide) post(() -> { if (sideways != wide) arrange(sideways); });
    }

    /** The places by the red button are the camera's own, so nothing moves from page to page. */
    private void placeRow(int w) {
        float near = Math.min(VoiceUi.dp(getContext(), 86), w * 0.215f), far = Math.min(VoiceUi.dp(getContext(), 160), w * 0.395f);
        play.setTranslationX(-far);
        bookmark.setTranslationX(-near);
        pause.setTranslationX(near);
    }

    private static FrameLayout.LayoutParams centred(int w, int h) { return new FrameLayout.LayoutParams(w, h, Gravity.CENTER); }

    // ------------------------------------------------------------------ the pane's calls

    /** The pane's way back to the saved view; shows a Play back pill while stopped with a take. */
    public void setOnPlayback(@Nullable Runnable r) {
        onPlayback = r;
        onVoiceChanged();
    }

    /** The saved view's Record more: records (appending), asking for the microphone first if needed. */
    public void recordMore() {
        if (!engine.isRecording()) begin();
    }

    public View recordButton() { return record; }

    public void onShown() {
        if (shown) return;
        shown = true;
        engine.addListener(this);
        engine.setPcmSink(visualizer);
        onVoiceChanged();
    }

    /** Stops drawing only; a recording carries on. */
    public void onHidden() {
        if (!shown) return;
        shown = false;
        removeCallbacks(tick);
        engine.removeListener(this);
        engine.setPcmSink(null);
        visualizer.setRunning(false);
        reels.setTurning(false);
    }

    public void release() {
        onHidden();
        visualizer.release();
    }

    // ------------------------------------------------------------------ actions

    private void onRecordPressed() {
        if (engine.isActive()) {
            engine.stop();
            JoyToast.done(getContext(), R.string.voice_saved, Toast.LENGTH_SHORT).show();
            return;
        }
        begin();
    }

    private void onPausePressed() {
        if (engine.isRecording()) engine.pause();
        else begin();
    }

    /** A new recording, or the paused one carried on. */
    private void begin() {
        if (!VoiceEngine.hasMic(getContext())) {
            askForMic();
            return;
        }
        if (!engine.record()) JoyToast.error(getContext(), R.string.voice_mic_busy, Toast.LENGTH_SHORT).show();
    }

    private void askForMic() {
        Activity a = activityOf(getContext());
        if (a != null) {
            ActivityCompat.requestPermissions(a, new String[]{Manifest.permission.RECORD_AUDIO}, REQUEST_MIC);
            micAskedAt = SystemClock.uptimeMillis();
        }
        JoyToast.selectFirst(getContext(), R.string.voice_allow_mic, Toast.LENGTH_LONG).show();
    }

    /** Back from Android's permission question: a yes starts the recording that was asked for. */
    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (!hasFocus || micAskedAt < 0) return;
        boolean fresh = SystemClock.uptimeMillis() - micAskedAt < MIC_ASK_WINDOW_MS;
        micAskedAt = -1;
        if (fresh && shown && VoiceEngine.hasMic(getContext()) && !engine.isRecording()) begin();
    }

    private void dropBookmark(boolean thenName) {
        long id = engine.dropBookmark();
        if (id < 0) return;
        VoiceBookmark b = engine.bookmarks().byId(id);
        if (b == null) return;
        if (thenName) {
            VoiceNameDialog.show(getContext(), b, engine);
        } else {
            JoyToast.makeText(getContext(), getContext().getString(R.string.voice_bookmark_dropped, VoiceRules.clock(b.atMs)),
                    Toast.LENGTH_SHORT).show();
        }
    }

    // ------------------------------------------------------------------ showing

    @Override
    public void onVoiceChanged() {
        boolean recording = engine.isRecording(), active = engine.isActive();
        VoiceRecording r = engine.recording();
        boolean hasTake = r != null && (r.lengthMs() > 0 || recording);
        record.setRecording(active);
        record.setPaused(engine.isPaused());
        record.setLabels(getContext().getString(R.string.voice_record), getContext().getString(R.string.voice_stop));
        pause.setVisibility(active ? VISIBLE : INVISIBLE);
        pause.setImageResource(recording ? R.drawable.ic_cap_pause : R.drawable.ic_cap_go);
        VoiceUi.label(pause, getContext().getString(recording ? R.string.voice_pause : R.string.voice_resume));
        bookmark.setVisibility(hasTake ? VISIBLE : INVISIBLE);
        undo.setVisibility(engine.canUndo() && !recording ? VISIBLE : GONE);
        boolean stopped = !active && r != null && r.lengthMs() > 0;
        newTake.setVisibility(stopped ? VISIBLE : GONE);
        play.setVisibility(onPlayback != null && stopped ? VISIBLE : INVISIBLE);
        strip.setVisibility(engine.bookmarks().all().isEmpty() ? INVISIBLE : VISIBLE);
        boolean over = engine.isOverwriting();
        clock.setTextColor(over || engine.isPaused() ? Studio.CAREFUL : Studio.INK);
        dot.setVisibility(recording ? VISIBLE : GONE);
        boolean before = active && engine.takeMs() > engine.sessionMs() + 200;
        CharSequence says = over ? getContext().getString(R.string.voice_over_label, VoiceRules.clock(engine.overwriteStartMs()))
                : engine.isPaused() ? getContext().getString(R.string.voice_paused)
                : before ? getContext().getString(R.string.voice_adding_label)
                : stopped ? getContext().getString(R.string.voice_take_total, VoiceRules.clock(engine.takeMs())) : "";
        mode.setText(says);
        mode.setTextColor(over || engine.isPaused() ? Studio.CAREFUL : Studio.INK_DIM);
        mode.setContentDescription(says);
        reels.setTurning(recording && shown);
        visualizer.setRunning(recording && shown);   // drawn while a take runs; the bars then settle flat
        removeCallbacks(tick);
        if (shown) post(tick);
    }

    private void refreshTime() {
        long session = engine.sessionMs(), take = engine.takeMs();
        String big = VoiceElapsed.bigClock(session);
        clock.setText(big.substring(0, big.length() - (engine.isActive() || session > 0 ? 1 : 3)));      // tenths: the hundredths only flicker
        askRoom();
        reels.setElapsed(session);
        strip.show(engine.bookmarks().all(), take, engine.isRecording());
    }

    /** The left reel's ring: how long the phone still has room for, asked now and then. */
    private void askRoom() {
        long now = SystemClock.uptimeMillis();
        if (roomAskedAt != 0 && now - roomAskedAt < 20_000) return;
        roomAskedAt = now;
        long bits = com.fadcam.ui.faditor.audio.VoiceoverRecorder.sampleRate() * 16L;
        reels.setSecondsLeft(com.fadcam.ui.capture.CaptureRule.secondsLeft(getContext().getFilesDir().getUsableSpace(), bits));
    }

    private void showLookName() {
        look.setText(getContext().getString(R.string.voice_look_pill, VoiceLooks.chosenName(getContext())));
    }

    private static LayoutParams wrap() {
        return new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    @Nullable
    private static Activity activityOf(Context c) {
        while (c instanceof ContextWrapper) {
            if (c instanceof Activity) return (Activity) c;
            c = ((ContextWrapper) c).getBaseContext();
        }
        return null;
    }
}
