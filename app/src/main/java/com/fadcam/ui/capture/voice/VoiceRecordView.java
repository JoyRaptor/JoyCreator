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

/**
 * The voice recorder's recording view (REB-CAM step 4): the big elapsed time with the whole
 * take under it, the turning reels with the chosen visualizer in front, the bookmark strip, and
 * Bookmark, Record/Pause and Stop. Undo and the look pill sit on top. While a take runs a line
 * under the time says where it goes: "Adding to the end" (red, the default) or, after "Record from
 * here", "Recording over from 0:04" in the careful amber, with the time in amber too. It only shows and asks;
 * {@link VoiceEngine} records, so the recording carries on when this view goes away.
 */
public final class VoiceRecordView extends LinearLayout implements VoiceEngine.Listener {
    private static final int REQUEST_MIC = 7462;
    /** A permission yes that comes back later than this does not start a recording by surprise. */
    private static final long MIC_ASK_WINDOW_MS = 60_000;

    private final VoiceEngine engine;
    private final TextView lookPill, newPill, playPill, clock, total, mode;
    private final ImageButton undo, bookmark, stop;
    private final RecordButton record;
    private final VoiceReelView reels;
    private final VoiceVisualizer visualizer;
    private final VoiceBookmarkStrip strip;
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
        setOrientation(VERTICAL);
        setBackgroundColor(Studio.GROUND);
        int gap = VoiceUi.dp(c, 12);

        // top: the look pill, then New and Undo
        LinearLayout top = new LinearLayout(c);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(gap, gap, gap, 0);
        lookPill = VoiceUi.pill(c, R.string.voice_look_tip);
        top.addView(lookPill, wrap());
        View spacer = new View(c);
        top.addView(spacer, new LayoutParams(0, 1, 1f));
        playPill = VoiceUi.pill(c, R.string.voice_play_show_tip);
        playPill.setText(R.string.voice_play_show);
        playPill.setOnClickListener(v -> { if (onPlayback != null) onPlayback.run(); });
        LayoutParams pp = wrap();
        pp.rightMargin = gap;
        top.addView(playPill, pp);
        newPill = VoiceUi.pill(c, R.string.voice_new_tip);
        newPill.setText(R.string.voice_new);
        newPill.setOnClickListener(v -> {
            engine.newRecording();
            JoyToast.done(c, R.string.voice_new_done, Toast.LENGTH_SHORT).show();
        });
        LayoutParams np = wrap();
        np.rightMargin = gap;
        top.addView(newPill, np);
        undo = VoiceUi.iconButton(c, R.drawable.undo_24px, R.string.voice_undo);
        undo.setOnClickListener(v -> engine.undo());
        int small = VoiceUi.dp(c, 44);
        top.addView(undo, new LayoutParams(small, small));
        for (TextView p : new TextView[]{lookPill, playPill, newPill}) com.fadcam.ui.WordFit.bigWhileKeeping(p, undo, 11f);
        addView(top, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // the big elapsed time and the whole take under it
        clock = new TextView(c);
        // Large as drawn: twice as large it took two lines, and Record went off the bottom of a small phone.
        clock.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 56);
        clock.setSingleLine(true);
        clock.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
        clock.setFontFeatureSettings("tnum");
        clock.setGravity(Gravity.CENTER);
        clock.setTextColor(Studio.INK);
        addView(clock, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        total = new TextView(c);
        total.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        total.setFontFeatureSettings("tnum");
        total.setGravity(Gravity.CENTER);
        total.setTextColor(Studio.INK_DIM);
        addView(total, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        // appending or recording over: says which while a take is open
        mode = new TextView(c);
        mode.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        mode.setFontFeatureSettings("tnum");
        mode.setGravity(Gravity.CENTER);
        LayoutParams mp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mp.gravity = Gravity.CENTER_HORIZONTAL;
        mp.topMargin = VoiceUi.dp(c, 4);
        addView(mode, mp);

        // the stage: reels behind, the visualizer in front
        FrameLayout stage = new FrameLayout(c);
        reels = new VoiceReelView(c);
        reels.setLevel(engine::level);
        stage.addView(reels, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        visualizer = new VoiceVisualizer(c);
        FrameLayout.LayoutParams vp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        stage.addView(visualizer, vp);
        lookPill.setOnClickListener(v -> VoiceLookPicker.show(c, o -> {
            visualizer.setLook(o.key);
            showLookName();
        }));
        LayoutParams sp = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        sp.topMargin = gap;
        addView(stage, sp);

        strip = new VoiceBookmarkStrip(c);
        strip.setOnFlag(b -> VoiceNameDialog.show(c, b, engine));
        addView(strip, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, VoiceUi.dp(c, 44)));

        // Bookmark | Record / Pause | Stop
        LinearLayout row = new LinearLayout(c);
        row.setGravity(Gravity.CENTER);
        row.setPadding(0, gap, 0, gap * 2);
        int side = VoiceUi.dp(c, 52), big = VoiceUi.dp(c, 76), between = VoiceUi.dp(c, 36);
        bookmark = VoiceUi.iconButton(c, R.drawable.ic_tl_tab_flag, R.string.voice_bookmark);
        bookmark.setOnClickListener(v -> dropBookmark(false));
        bookmark.setOnLongClickListener(v -> { dropBookmark(true); return true; });
        row.addView(bookmark, new LayoutParams(side, side));
        record = new RecordButton(c);
        record.setOnClickListener(v -> onRecordPressed());
        LayoutParams rp = new LayoutParams(big, big);
        rp.leftMargin = between;
        rp.rightMargin = between;
        row.addView(record, rp);
        stop = VoiceUi.iconButton(c, R.drawable.ic_stop, R.string.voice_stop);
        stop.setOnClickListener(v -> {
            engine.stop();
            JoyToast.done(c, R.string.voice_saved, Toast.LENGTH_SHORT).show();
        });
        row.addView(stop, new LayoutParams(side, side));
        addView(row, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        showLookName();
        onVoiceChanged();
    }

    // ------------------------------------------------------------------ the pane's calls

    /** The pane's way back to the saved view; shows a Play back pill while stopped with a take. */
    public void setOnPlayback(@Nullable Runnable r) {
        onPlayback = r;
        onVoiceChanged();
    }

    /** The saved view's Record more: records (appending), asking for the microphone first if needed. */
    public void recordMore() {
        if (!engine.isRecording()) onRecordPressed();
    }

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
        if (engine.isRecording()) {
            engine.pause();
            return;
        }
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
        if (fresh && shown && VoiceEngine.hasMic(getContext()) && !engine.isRecording()) onRecordPressed();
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
        // RecordButton reads "while recording" for paused too (its setRecording is true): say what a press does
        record.setLabels(getContext().getString(R.string.voice_record),
                getContext().getString(recording ? R.string.voice_pause : R.string.voice_resume));
        stop.setVisibility(active ? VISIBLE : INVISIBLE);
        bookmark.setEnabled(hasTake);
        bookmark.setAlpha(hasTake ? 1f : 0.4f);
        VoiceUi.tint(bookmark, recording ? Studio.ARMED : Studio.INK);
        undo.setEnabled(engine.canUndo());
        undo.setAlpha(engine.canUndo() ? 1f : 0.4f);
        newPill.setVisibility(!active && r != null && r.lengthMs() > 0 ? VISIBLE : GONE);
        playPill.setVisibility(onPlayback != null && !active && r != null && r.lengthMs() > 0 ? VISIBLE : GONE);
        boolean over = engine.isOverwriting();
        clock.setTextColor(!recording ? Studio.INK : over ? Studio.CAREFUL : Studio.LIVE);
        mode.setVisibility(active ? VISIBLE : GONE);
        CharSequence modeWords = over
                ? getContext().getString(R.string.voice_over_label, VoiceRules.clock(engine.overwriteStartMs()))
                : getContext().getString(R.string.voice_adding_label);
        mode.setText(modeWords);
        mode.setTextColor(over ? Studio.CAREFUL : Studio.LIVE);
        VoiceUi.label(mode, modeWords);
        reels.setTurning(recording && shown);
        visualizer.setRunning(recording && shown);   // drawn while a take runs; the bars then settle flat
        removeCallbacks(tick);
        if (shown) post(tick);
    }

    private void refreshTime() {
        long session = engine.sessionMs(), take = engine.takeMs();
        clock.setText(VoiceElapsed.bigClock(session));
        total.setText(getContext().getString(R.string.voice_take_total, VoiceRules.clock(take)));
        reels.setElapsed(session);
        strip.show(engine.bookmarks().all(), take, engine.isRecording());
    }

    private void showLookName() {
        lookPill.setText(getContext().getString(R.string.voice_look_pill, VoiceLooks.chosenName(getContext())));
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
