package com.fadcam.ui.capture.voice;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.Nullable;

import com.fadcam.R;
import com.fadcam.ui.custom.AudioWaveformView;
import com.fadcam.ui.dialogkit.JoyToast;
import com.fadcam.ui.faditor.Studio;

import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * The voice recorder's saved view (REB-CAM step 5), Samsung-style in the house look: the place
 * and length, the video player's waveform bar with bookmark flags (scrub it), skip silences,
 * A-B repeat, speed and a bookmark drop, the bookmarks as pills or a list (the LIST / BOOKMARK
 * toggle), back/forward 1 s and 3 s around a big play/pause, and Record more (appends). Step 6:
 * "Record from here", from the play line or a bookmark's row, records over behind the warning card
 * ({@link VoiceOverwriteCard}). The rules are pure: {@link VoicePlayGuide}, {@link VoiceAb},
 * {@link VoicePlayMap}, {@link VoiceLevels}.
 */
public final class VoicePlayView extends LinearLayout implements VoiceEngine.Listener, VoicePlayer.Listener {
    private static final int WAVE_BARS = 120;

    private final VoiceEngine engine;
    private final VoicePlayer player;
    private final ExecutorService reader = Executors.newSingleThreadExecutor();
    private final TextView listToggle, marksToggle, clock, total, silences, abPill, speedPill;
    private final ImageButton undo, play;
    private final AudioWaveformView wave;
    private final VoicePlayFlags flags;
    private final VoiceMarkList marks;
    private Runnable onRecordMore;
    private VoiceAb ab = VoiceAb.OFF;
    private boolean skipSilences, shown;
    private List<long[]> quiet = Collections.emptyList();
    @Nullable private VoiceTake measured;

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            if (!shown) return;
            follow();
            if (player.isPlaying()) postDelayed(this, 40);
        }
    };

    public VoicePlayView(Context c) {
        super(c);
        engine = VoiceEngine.get(c);
        player = new VoicePlayer(c, this);
        setOrientation(VERTICAL);
        setBackgroundColor(Studio.GROUND);
        int gap = VoiceUi.dp(c, 12), small = VoiceUi.dp(c, 44);

        // top: LIST | BOOKMARK, then New and Undo
        LinearLayout top = row(c);
        top.setPadding(gap, gap, gap, 0);
        listToggle = VoiceUi.pill(c, R.string.voice_play_list_tip);
        listToggle.setText(R.string.voice_play_list);
        listToggle.setOnClickListener(v -> setListMode(true));
        top.addView(listToggle, wrap());
        marksToggle = VoiceUi.pill(c, R.string.voice_play_marks_tip);
        marksToggle.setText(R.string.voice_play_marks);
        marksToggle.setOnClickListener(v -> setListMode(false));
        LayoutParams mp = wrap();
        mp.leftMargin = VoiceUi.dp(c, 6);
        top.addView(marksToggle, mp);
        top.addView(new View(c), new LayoutParams(0, 1, 1f));
        TextView newPill = VoiceUi.pill(c, R.string.voice_new_tip);
        newPill.setText(R.string.voice_new);
        newPill.setOnClickListener(v -> {
            player.pause();
            engine.newRecording();
            JoyToast.done(c, R.string.voice_new_done, Toast.LENGTH_SHORT).show();
        });
        LayoutParams np = wrap();
        np.rightMargin = gap;
        top.addView(newPill, np);
        undo = VoiceUi.iconButton(c, R.drawable.undo_24px, R.string.voice_undo);
        undo.setOnClickListener(v -> engine.undo());
        top.addView(undo, new LayoutParams(small, small));
        for (TextView p : new TextView[]{listToggle, marksToggle, newPill}) com.fadcam.ui.WordFit.bigWhileKeeping(p, undo, 11f);
        addView(top, matchWrap());

        // the place, large, and the length under it
        clock = new TextView(c);
        clock.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 48);   // large as drawn, on one line
        clock.setSingleLine(true);
        clock.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
        clock.setFontFeatureSettings("tnum");
        clock.setGravity(Gravity.CENTER);
        clock.setTextColor(Studio.INK);
        LayoutParams cp = matchWrap();
        cp.topMargin = gap;
        addView(clock, cp);
        total = new TextView(c);
        total.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        total.setFontFeatureSettings("tnum");
        total.setGravity(Gravity.CENTER);
        total.setTextColor(Studio.INK_DIM);
        addView(total, matchWrap());

        // the player's waveform bar with the flags on top; drag anywhere on it to scrub
        FrameLayout bar = new FrameLayout(c);
        wave = new AudioWaveformView(c);
        wave.useJoyColours();
        wave.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        bar.addView(wave, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        flags = new VoicePlayFlags(c);
        flags.setPad(wave.barPaddingPx());
        bar.addView(flags, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        VoiceUi.label(bar, c.getString(R.string.voice_play_seek));
        wireScrub(bar);
        LayoutParams bp = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, VoiceUi.dp(c, 72));
        bp.setMargins(gap, gap * 2, gap, gap);
        addView(bar, bp);

        // skip silences | A-B | speed | bookmark
        LinearLayout tools = row(c);
        tools.setGravity(Gravity.CENTER);
        silences = VoiceUi.pill(c, R.string.voice_play_silences_tip);
        silences.setText(R.string.voice_play_silences);
        silences.setOnClickListener(v -> { skipSilences = !skipSilences; refresh(); kick(); });
        tools.addView(silences, spaced(c));
        abPill = VoiceUi.pill(c, R.string.voice_play_ab_tip);
        abPill.setOnClickListener(v -> { ab = ab.press(player.position()); refresh(); kick(); });
        tools.addView(abPill, spaced(c));
        speedPill = VoiceUi.pill(c, R.string.voice_play_speed_tip);
        speedPill.setOnClickListener(v -> { player.setSpeed(VoiceRules.nextSpeed(player.speed())); refresh(); });
        tools.addView(speedPill, spaced(c));
        ImageButton bookmark = VoiceUi.iconButton(c, R.drawable.ic_tl_tab_flag, R.string.voice_bookmark);
        bookmark.setOnClickListener(v -> dropBookmark(false));
        bookmark.setOnLongClickListener(v -> { dropBookmark(true); return true; });
        tools.addView(bookmark, new LayoutParams(small, small));
        addView(tools, matchWrap());

        // the bookmarks: pills or a list
        marks = new VoiceMarkList(c);
        marks.setActions(new VoiceMarkList.Actions() {
            @Override public void jump(VoiceBookmark b) { seek(b.atMs); }

            @Override public void rename(VoiceBookmark b) { VoiceNameDialog.show(c, b, engine); }

            @Override public void recordFrom(VoiceBookmark b) {
                player.pause();
                seek(b.atMs);
                VoiceOverwriteCard.show(c, engine, b.atMs, b.id, VoicePlayView.this::recordMore);
            }
        });
        LayoutParams lp = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        lp.topMargin = gap;
        addView(marks, lp);

        // -3 s | -1 s | play / pause | +1 s | +3 s
        LinearLayout transport = row(c);
        transport.setGravity(Gravity.CENTER);
        int side = VoiceUi.dp(c, 48), big = VoiceUi.dp(c, 76);
        transport.addView(skipButton(c, -VoiceRules.SKIP_BIG_MS), skipParams(side));
        transport.addView(skipButton(c, -VoiceRules.SKIP_SMALL_MS), skipParams(side));
        play = VoiceUi.iconButton(c, R.drawable.ic_play, R.string.voice_play_play);
        int pp = VoiceUi.dp(c, 22);
        play.setPadding(pp, pp, pp, pp);
        ((GradientDrawable) play.getBackground()).setColor(Studio.ARMED);
        VoiceUi.tint(play, Studio.GROUND);
        play.setOnClickListener(v -> togglePlay());
        LayoutParams playP = new LayoutParams(big, big);
        playP.setMargins(VoiceUi.dp(c, 14), 0, VoiceUi.dp(c, 14), 0);
        transport.addView(play, playP);
        transport.addView(skipButton(c, VoiceRules.SKIP_SMALL_MS), skipParams(side));
        transport.addView(skipButton(c, VoiceRules.SKIP_BIG_MS), skipParams(side));
        LayoutParams tp = matchWrap();
        tp.topMargin = gap;
        addView(transport, tp);

        // Record from here (records over, behind the warning card) | Record more (appends: the default)
        LinearLayout records = row(c);
        records.setGravity(Gravity.CENTER);
        TextView here = VoiceUi.pill(c, R.string.voice_here_tip);
        here.setText(R.string.voice_here);
        here.setTextColor(Studio.CAREFUL);
        here.setOnClickListener(v -> {
            player.pause();
            VoiceOverwriteCard.show(c, engine, player.position(), -1, this::recordMore);
        });
        records.addView(here, spaced(c));
        TextView more = VoiceUi.pill(c, R.string.voice_play_record_more_tip);
        more.setText(R.string.voice_play_record_more);
        more.setTextColor(Studio.LIVE);
        more.setOnClickListener(v -> recordMore());
        records.addView(more, wrap());
        LayoutParams rp = matchWrap();
        rp.setMargins(0, gap, 0, gap);
        addView(records, rp);

        // LIB-v1: Share | Studio | Library, right where the recording ends
        LayoutParams sp = matchWrap();
        sp.setMargins(0, 0, 0, gap * 2);
        addView(VoiceShareRow.make(c, engine, player::pause), sp);

        refresh();
    }

    // ------------------------------------------------------------------ the pane's calls

    /** Record more was pressed: the pane switches to the recording view and records. */
    public void setOnRecordMore(Runnable r) { onRecordMore = r; }

    public void onShown() {
        if (shown) return;
        shown = true;
        engine.addListener(this);
        onVoiceChanged();
    }

    /** Pauses playback and stops drawing. */
    public void onHidden() {
        if (!shown) return;
        shown = false;
        removeCallbacks(tick);
        engine.removeListener(this);
        player.pause();
    }

    public void release() {
        onHidden();
        player.release();
        reader.shutdownNow();
        wave.cleanup();
    }

    // ------------------------------------------------------------------ listening

    @Override
    public void onVoiceChanged() {
        VoiceRecording r = engine.recording();
        VoiceStore s = engine.store();
        if (r != null && s != null) {
            player.load(r.take(), s);
            measure(r.take(), s);
        }
        refresh();
    }

    @Override
    public void onPlayChanged() {
        if (player.ended() && ab.looping()) {   // a loop whose B is the very end carries on from A
            player.seek(ab.a);
            player.play();
        }
        refresh();
        kick();
    }

    // ------------------------------------------------------------------ actions

    private void recordMore() {
        player.pause();
        if (onRecordMore != null) onRecordMore.run();
    }

    private void togglePlay() {
        if (player.isPlaying()) player.pause(); else player.play();
    }

    private void seek(long ms) {
        player.seek(ms);
        follow();
    }

    private void dropBookmark(boolean thenName) {
        long id = engine.dropBookmarkAt(player.position());
        VoiceBookmark b = id < 0 ? null : engine.bookmarks().byId(id);
        if (b == null) return;
        if (thenName) {
            VoiceNameDialog.show(getContext(), b, engine);
        } else {
            JoyToast.makeText(getContext(), getContext().getString(R.string.voice_bookmark_dropped, VoiceRules.clock(b.atMs)),
                    Toast.LENGTH_SHORT).show();
        }
    }

    private void setListMode(boolean list) {
        marks.setListMode(list);
        refresh();
    }

    @SuppressLint("ClickableViewAccessibility")
    private void wireScrub(View bar) {
        bar.setOnTouchListener((v, e) -> {
            long len = player.lengthMs();
            if (len <= 0) return true;
            int a = e.getActionMasked();
            if (a == MotionEvent.ACTION_DOWN) v.getParent().requestDisallowInterceptTouchEvent(true);
            if (a == MotionEvent.ACTION_DOWN || a == MotionEvent.ACTION_MOVE || a == MotionEvent.ACTION_UP) {
                float pad = wave.barPaddingPx();
                seek(VoiceStrip.timeAt(e.getX(), len, pad, v.getWidth() - pad * 2));
            }
            if (a == MotionEvent.ACTION_UP) v.performClick();
            return true;
        });
    }

    // ------------------------------------------------------------------ following playback

    /** Keeps A-B and skip silences honest, then shows where playback is. */
    private void follow() {
        long pos = player.position(), len = player.lengthMs();
        long to = VoicePlayGuide.where(pos, ab, quiet, skipSilences, len);
        if (player.isPlaying() && VoicePlayGuide.shouldSeek(pos, to)) {
            player.seek(to);
            pos = to;
        }
        clock.setText(VoiceRules.clock(pos));
        wave.setProgress(len > 0 ? pos / (float) len : 0f);
        flags.show(engine.bookmarks().all(), len, pos, ab);
        marks.show(engine.bookmarks().all());
    }

    private void kick() {
        removeCallbacks(tick);
        if (shown) post(tick);
    }

    /** Reads the parts' loudness off the main thread: the waveform's bars and the quiet spans. */
    private void measure(VoiceTake take, VoiceStore store) {
        if (take.equals(measured)) return;
        measured = take;
        reader.execute(() -> {
            float[] lv = VoiceLevels.read(take, store::resolve);
            List<long[]> q = VoiceSilence.quietSpans(lv, VoiceLevels.FRAME_MS, VoiceLevels.quietThreshold(lv),
                    VoiceSilence.MIN_SILENCE_MS);
            float[] bars = VoiceLevels.bins(lv, WAVE_BARS);
            post(() -> {
                if (!take.equals(measured)) return;
                quiet = q;
                wave.setLevels(bars);
            });
        });
    }

    private void refresh() {
        boolean playing = player.isPlaying();
        play.setImageResource(playing ? R.drawable.ic_pause : R.drawable.ic_play);
        VoiceUi.label(play, getContext().getString(playing ? R.string.voice_play_pause : R.string.voice_play_play));
        total.setText(getContext().getString(R.string.voice_take_total, VoiceRules.clock(player.lengthMs())));
        on(listToggle, marks.listMode());
        on(marksToggle, !marks.listMode());
        on(silences, skipSilences);
        abPill.setText(ab.looping() ? R.string.voice_play_ab_on : ab.hasA() ? R.string.voice_play_ab_a : R.string.voice_play_ab);
        on(abPill, ab.hasA());
        speedPill.setText(String.format(Locale.ROOT, "%s×", speedWords(player.speed())));
        on(speedPill, Math.abs(player.speed() - 1f) > 1e-3f);
        undo.setEnabled(engine.canUndo());
        undo.setAlpha(engine.canUndo() ? 1f : 0.4f);
        follow();
    }

    // ------------------------------------------------------------------ building blocks

    /** ON = solid cyan with dark words; off = the raised zinc pill. */
    private static void on(TextView pill, boolean on) {
        ((GradientDrawable) pill.getBackground()).setColor(on ? Studio.ARMED : Studio.RAISED);
        pill.setTextColor(on ? Studio.GROUND : Studio.INK);
        pill.setSelected(on);
    }

    private static String speedWords(float s) {
        String t = String.format(Locale.ROOT, "%.2f", s);
        return t.replaceAll("0+$", "").replaceAll("\\.$", "");
    }

    private TextView skipButton(Context c, long deltaMs) {
        TextView t = new TextView(c);
        int secs = (int) (Math.abs(deltaMs) / 1000);
        t.setText(String.format(Locale.ROOT, "%s%d", deltaMs < 0 ? "−" : "+", secs));
        t.setTextColor(Studio.INK);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        t.setGravity(Gravity.CENTER);
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.OVAL);
        bg.setColor(Studio.RAISED);
        t.setBackground(bg);
        VoiceUi.label(t, c.getString(deltaMs < 0 ? R.string.voice_play_back : R.string.voice_play_forward, secs));
        t.setOnClickListener(v -> seek(VoiceRules.skip(player.position(), deltaMs, player.lengthMs())));
        return t;
    }

    private static LayoutParams skipParams(int side) {
        LayoutParams p = new LayoutParams(side, side);
        p.setMargins(side / 8, 0, side / 8, 0);
        return p;
    }

    private static LinearLayout row(Context c) {
        LinearLayout r = new LinearLayout(c);
        r.setGravity(Gravity.CENTER_VERTICAL);
        return r;
    }

    private static LayoutParams spaced(Context c) {
        LayoutParams p = wrap();
        p.rightMargin = VoiceUi.dp(c, 8);
        return p;
    }

    private static LayoutParams wrap() {
        return new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private static LayoutParams matchWrap() {
        return new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }
}
