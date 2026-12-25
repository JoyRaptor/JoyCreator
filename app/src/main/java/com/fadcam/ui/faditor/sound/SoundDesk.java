package com.fadcam.ui.faditor.sound;

import android.app.Activity;
import android.graphics.Canvas;
import android.graphics.RectF;
import android.graphics.Rect;
import android.graphics.drawable.ColorDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.util.Consumer;

import com.fadcam.R;
import com.fadcam.ui.dialogkit.JoyToast;
import com.fadcam.ui.faditor.SheetKit;
import com.fadcam.ui.faditor.Studio;
import com.fadcam.ui.faditor.audio.PipsAlong;
import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.RippleCheck;
import com.fadcam.ui.faditor.model.Timeline;
import com.fadcam.ui.faditor.tools.DrawerPlace;
import com.fadcam.ui.faditor.tools.RippleAnswerLine;
import com.fadcam.ui.faditor.transcript.Transcript;
import com.fadcam.ui.faditor.transcript.TranscriptPanelView;
import com.fadcam.ui.faditor.undo.EditActions;
import com.fadcam.ui.faditor.waveform.BandedTimelineWaveformCache;
import com.fadcam.ui.faditor.waveform.TapeWaveformStyle;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;

/**
 * Editing sound (W1-P014): what the close-up, the transcript, the timeline and the bar share, and what their buttons do.
 * Every cut is one Undo.
 */
public final class SoundDesk {

    /** What the desk needs from the editor. */
    public interface Host {
        @Nullable Timeline timeline();
        void record(@NonNull EditActions.LambdaAction step);
        @Nullable AudioClip selected();
        long playheadMs();
        long endMs();
        void seek(long ms);
        /** Picking several things ends: one row of buttons by the thumb at a time. */
        void endPicking();
        /** Playback stops before an edit. */
        void pause();
        /** The sounds were swapped for others: everything that shows or plays them reads again. */
        void soundsChanged(@Nullable String select);
        /** The parts of the clip's whole file that are heard, on the main thread. */
        void hear(@NonNull AudioClip clip, @NonNull Consumer<List<long[]>> then, @NonNull Runnable failed);
        @NonNull RippleAnswerLine.Host ripple();
        @Nullable BandedTimelineWaveformCache.Shaped tape(@NonNull AudioClip a);
        @NonNull TapeWaveformStyle style();
        void redrawTimeline();
        /** Whether the transcript is open. */
        boolean wordsOpen();
        /** The transcript shows a sound's words (or no longer); {@code struck} = some are still to be taken out the old way. */
        void wordsAreSound(boolean on, boolean struck);
        void openWords();
        /** The word's own drawer. */
        void fixWord(int index);
        /** Only sounds in the project: the close-up may have the picture's whole place. */
        boolean nothingToSee();
        boolean recording();
        /** Whether these pieces of one recording can be cleaned: not cleaned yet, and all from one file. */
        boolean canClean(@NonNull List<AudioClip> pieces);
        /** Cleans them (noise, echo, hum, even loudness) as one step, and says whether it did. */
        void clean(@NonNull List<AudioClip> pieces, @NonNull Consumer<Boolean> done);
        /** Who talks when in the clip's whole file, and how loud, on the main thread; {@code people} = who has which part. */
        void turns(@NonNull AudioClip clip, @NonNull List<com.fadcam.ui.faditor.audio.fx.VoiceTurns.Turn> people,
                   @NonNull Consumer<List<com.fadcam.ui.faditor.audio.fx.VoiceTurns.Turn>> then, @NonNull Runnable failed);
        /** These sounds' cards are others now: the players, the wave and the save. */
        void cardsChanged(@NonNull List<AudioClip> of);
        /** Asks who says words {@code from} to {@code to}, and puts the name on them. */
        void askWho(@NonNull Transcript of, int from, int to);
        /** Make the project's sound into this file, then ask where to send it. */
        void send(@NonNull com.fadcam.ui.faditor.export.SoundFile file);
        /** The next step remembered belongs to the one before it: one Undo for both. */
        void joinNextStep();
        /** The picture's small floating window in {@code root}, on a phone on its side; null while the picture is in its place. */
        @Nullable Rect smallPicture();
        void closeWords();
        /** Its place in the preview's stacking order. */
        float closeUpElevation();
        /** The close-up stands somewhere else, or is there again: a drawer dropped over the top may lie on it. */
        void makeRoom();
    }

    private final Activity a;
    private final Host host;
    private final FrameLayout root, stage, tools;
    private final SoundFocus focus = new SoundFocus();
    private final SoundPainter painter;

    private final LinearLayout closeUp;
    private final CloseUpView wave;
    private final TextView mark, wordsButton;
    private final View close;
    private final SoundBar bar;
    private final FindPanel panel;
    private final TidyPanel tidy;
    private final SendPanel sending;
    private final VoicesDesk voices;
    /** What Tidy found; null while it listens. */
    @Nullable private Found found;
    private boolean tidying;
    @Nullable private StretchCards cards;

    @Nullable private String voiceId;
    @Nullable private AudioClip voice;
    @NonNull private String signature = "";
    @NonNull private List<AudioClip> lane = Collections.emptyList();
    @NonNull private List<Seams.Seam> seams = Collections.emptyList(), allSeams = Collections.emptyList();
    @Nullable private SoundWords words;
    @Nullable private Transcript wordsOf;
    private int wordsCount;
    /** The Close-up button was pressed. */
    private boolean asked;
    @Nullable private TranscriptPanelView transcript;

    /** What is heard in a whole file, by its address; null = it cannot be read. */
    private final Map<String, List<long[]>> heard = new HashMap<>();
    /** The last search met a sound it could not read. */
    private boolean unread;
    private boolean listening, prelistening;

    public SoundDesk(@NonNull Activity a, @NonNull FrameLayout root, @NonNull FrameLayout stage, @NonNull FrameLayout tools,
                     @NonNull Host host) {
        this.a = a;
        this.root = root;
        this.stage = stage;
        this.tools = tools;
        this.host = host;
        painter = new SoundPainter(a);
        wave = new CloseUpView(a, source(), focus);
        closeUp = new LinearLayout(a);
        closeUp.setOrientation(LinearLayout.VERTICAL);
        closeUp.setClickable(true);
        LinearLayout row = new LinearLayout(a);
        row.setGravity(Gravity.CENTER_VERTICAL);
        int side = SheetKit.dp(a, 8);
        row.setPadding(side, side, side, side / 2);
        mark = small(row, R.string.sound_mark, this::mark);
        small(row, R.string.sound_find, this::find);
        small(row, R.string.sound_tidy, this::openTidy);
        small(row, R.string.sound_voices, this::openVoices);
        wordsButton = small(row, R.string.sound_words, host::openWords);
        small(row, R.string.sound_send, this::openSend);
        HorizontalScrollView s = new HorizontalScrollView(a);
        s.setHorizontalScrollBarEnabled(false);
        s.addView(row);
        LinearLayout top = new LinearLayout(a);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.addView(s, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        close = SheetKit.closeButton(a, () -> show(false));
        SheetKit.label(close, a.getString(R.string.sound_closeup_close));
        top.addView(close);
        closeUp.addView(top);
        closeUp.addView(wave, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        closeUp.setVisibility(View.GONE);
        closeUp.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> { if (t != ot || b != ob) v.post(host::makeRoom); });
        stage.addView(closeUp, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT, Gravity.BOTTOM));
        bar = new SoundBar(a, new SoundBar.Actions() {
            @Override public void cut() { cutPicked(); }
            @Override public void card(@NonNull String kind) { addCard(kind); }
            @Override public void fixWord() {
                int w = focus.oneWord();
                focus.dropPick();
                if (w >= 0) host.fixWord(w);
            }
            @Override public void who() { askWho(); }
            @Override public void done() { focus.dropPick(); }
        });
        panel = new FindPanel(a, focus, new FindPanel.Actions() {
            @Override public void cut() { cutFound(); }
            @Override public void close() { focus.stopFinding(); }
            @Override public void writeWords() { focus.stopFinding(); host.openWords(); }
        });
        tidy = new TidyPanel(a, new TidyPanel.Actions() {
            @Override public void go(@NonNull boolean[] want) { tidyUp(want); }
            @Override public void close() { closeTidy(); }
        });
        sending = new SendPanel(a, new SendPanel.Actions() {
            @Override public void send(@NonNull com.fadcam.ui.faditor.export.SoundFile file) {
                closeSend();
                host.pause();
                host.send(file);
            }
            @Override public void close() { closeSend(); }
        });
        voices = new VoicesDesk(a, host, this::closeVoices, this::locked);
        focus.addListener(this::focusChanged);
        stage.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (b - t != ob - ot || r - l != or - ol) v.post(this::placeCloseUp);
        });
    }

    @NonNull
    private TextView small(@NonNull LinearLayout in, int what, @NonNull Runnable go) {
        TextView t = SheetKit.chip(a, a.getString(what));
        t.setMinHeight(SheetKit.dp(a, 40));
        t.setTextColor(Studio.INK);
        t.setTextSize(13);
        t.setOnClickListener(v -> go.run());
        in.addView(t);
        return t;
    }

    /** For the preview's stacking order. */
    @NonNull public View closeUp() { return closeUp; }

    @NonNull public SoundFocus focus() { return focus; }

    /** A sound was read in full. */
    public void tapeCame() { if (isShown()) wave.invalidate(); }

    /** Cards on a stretch, once there are any. */
    public void setCards(@Nullable StretchCards c) { cards = c; }

    // ── what is being edited ─────────────────────────────────────────────────────────────────────────────────────

    /** Looks again at which recording is meant: the selected one, else the one from before, else the talk that is there. */
    public void look() {
        Timeline tl = host.timeline();
        List<AudioClip> all = tl == null ? Collections.emptyList() : tl.getAudioClips();
        AudioClip v = host.selected();
        if (v == null) for (AudioClip c : all) if (c.getId().equals(voiceId)) v = c;
        if (v == null) {
            long at = host.playheadMs();
            for (AudioClip c : all) {
                if (c.hasTranscript() && at >= c.getOffsetMs() && at < c.getEndOnTimelineMs()) { v = c; break; }
            }
        }
        if (v == null) {
            for (AudioClip c : all) {
                if (v == null || c.hasTranscript() && !v.hasTranscript()
                        || c.hasTranscript() == v.hasTranscript() && c.getTrimmedDurationMs() > v.getTrimmedDurationMs()) v = c;
            }
        }
        boolean moved = v != null && voice != null && !Seams.sameLane(v, voice);
        voice = v;
        voiceId = v == null ? null : v.getId();
        lane = v == null ? Collections.emptyList() : Seams.lane(all, v);
        StringBuilder b = new StringBuilder();
        for (AudioClip c : all) {
            b.append(c.getId()).append(' ').append(c.getOffsetMs()).append(' ').append(c.getInPointMs()).append(' ')
                    .append(c.getOutPointMs()).append(' ').append(c.getSpeed()).append(' ').append(c.getLayerId()).append(';');
        }
        Timeline now = host.timeline();
        if (now != null) for (Clip c : now.getOverlayClips()) {   // one that talks is cut too: a plan is off when it moved
            b.append(c.getId()).append(' ').append(c.getOverlayStartMs()).append(' ').append(c.getInPointMs()).append(' ')
                    .append(c.getOutPointMs()).append(' ').append(c.getSpeedMultiplier()).append(';');
        }
        boolean changed = !b.toString().equals(signature);
        if (changed) {
            signature = b.toString();
            allSeams = Seams.of(all, null);
        }
        List<Seams.Seam> mine = new ArrayList<>();
        for (Seams.Seam s : allSeams) if (v != null && Seams.sameLane(s.left, v)) mine.add(s);
        seams = mine;
        words = null;
        if (changed || moved) {
            focus.clear();
            closeTidy();
        }
        if (moved || v == null) closeVoices();
        voices.check();
        placeCloseUp();
        tellWords();
        wave.invalidate();
    }

    @NonNull
    private SoundWords words() {
        AudioClip v = voice;
        Transcript t = v == null ? null : v.getTranscript();
        int n = t == null ? 0 : t.words.size();
        if (words == null || t != wordsOf || n != wordsCount) {
            Timeline tl = host.timeline();
            words = v == null || tl == null ? SoundWords.NONE : SoundWords.of(tl.getAudioClips(), v);
            wordsOf = t;
            wordsCount = n;
        }
        return words;
    }

    /** A word was struck, corrected or given a speaker. */
    public void wordsChanged() {
        words = null;
        tellWords();
        voices.check();
        wave.invalidate();
    }

    @NonNull
    private CloseUpView.Source source() {
        return new CloseUpView.Source() {
            @Nullable @Override public AudioClip voice() { return voice; }
            @NonNull @Override public List<AudioClip> lane() { return lane; }
            @NonNull @Override public SoundWords words() { return SoundDesk.this.words(); }
            @NonNull @Override public List<Seams.Seam> seams() { return seams; }
            @NonNull @Override public List<StretchCards.Making> making() { return SoundDesk.this.making(); }
            @Override public long playheadMs() { return host.playheadMs(); }
            @Override public long endMs() { return host.endMs(); }
            @Nullable @Override public BandedTimelineWaveformCache.Shaped tape(@NonNull AudioClip c) { return host.tape(c); }
            @NonNull @Override public TapeWaveformStyle style() { return host.style(); }
            @Override public long quietEdge(long ms) { return SoundDesk.this.quietEdge(ms); }
            @Override public void scrub(long ms, boolean done) { host.seek(ms); }
            @Override public void putBack(@NonNull Seams.Seam s) { SoundDesk.this.putBack(s); }
        };
    }

    private long quietEdge(long ms) {
        AudioClip at = null;
        for (AudioClip c : lane) if (ms >= c.getOffsetMs() && ms < c.getEndOnTimelineMs()) at = c;
        return SoundMarks.quietEdge(ms, words(), at, at == null ? null : heardIn(at), 280);
    }

    /** Several things are being picked now: a stretch, marks and Tidy make room. */
    public void pickingStarted() {
        focus.clear();
        closeTidy();
        closeVoices();
    }

    public void playheadMoved() {
        if (isShown()) wave.invalidate();
        if (focus.markedAt() >= 0) host.redrawTimeline();
        if (transcript != null && transcript.inSoundMode()) transcript.setActiveSourceMs(0);
    }

    // ── the close-up ─────────────────────────────────────────────────────────────────────────────────────────────

    public boolean isShown() { return closeUp.getVisibility() == View.VISIBLE; }

    /** The Close-up button: opens it over the picture's foot, or closes it. */
    public void toggle() {
        look();
        if (voice == null) {
            JoyToast.selectFirst(a, R.string.studio_toast_select_an_audio_clip_first, Toast.LENGTH_SHORT).show();
            return;
        }
        if (host.wordsOpen() && host.smallPicture() != null) { host.closeWords(); show(true); return; }   // one of them at a time
        show(!isShown());
    }

    public void show(boolean on) {
        asked = on;
        if (on) host.endPicking();
        else {
            focus.clear();
            closeSend();
            closeVoices();
            closeTidy();
        }
        placeCloseUp();
    }

    /** Shows, hides and sizes the close-up. */
    public void placeCloseUp() {
        boolean whole = host.nothingToSee();
        Rect small = whole ? null : host.smallPicture();
        boolean on = voice != null && (whole || asked) && !(whole && host.recording())
                && !((whole || small != null) && host.wordsOpen());
        if (!on) {
            if (closeUp.getVisibility() != View.GONE) closeUp.setVisibility(View.GONE);
            return;
        }
        close.setVisibility(whole ? View.GONE : View.VISIBLE);
        int h = whole ? ViewGroup.LayoutParams.MATCH_PARENT
                : Math.min(SheetKit.dp(a, 264), Math.max(SheetKit.dp(a, 170), Math.round(stage.getHeight() * 0.72f)));
        if (small != null) besidePicture(small);
        else {
            standIn(stage);
            ViewGroup.LayoutParams lp = closeUp.getLayoutParams();
            if (lp.height != h) { lp.height = h; closeUp.setLayoutParams(lp); }
        }
        closeUp.setBackgroundColor(whole ? Studio.SURFACE : Studio.alpha(Studio.GROUND, 0x8C));
        closeUp.setVisibility(View.VISIBLE);
        wordsButton.setText(voice.hasTranscript() ? R.string.sound_words : R.string.sound_write_words);
        SheetKit.label(wordsButton, wordsButton.getText());
        host.makeRoom();
        wave.invalidate();
        prelisten();
    }

    /**
     * The small picture of a phone on its side is far too narrow to touch a sound in: the close-up stands beside it, on the
     * roomier side, as wide as a drawer, and the rest of the timeline stays free.
     */
    private void besidePicture(@NonNull Rect small) {
        standIn(root);
        int all = root.getWidth(), gap = SheetKit.dp(a, 4), low = root.getHeight() - SheetKit.dp(a, 72);   // the tool row
        boolean left = small.left >= all - small.right;
        int w = Math.min(SheetKit.dp(a, DrawerPlace.PANEL_DP), (left ? small.left : all - small.right) - gap);
        int h = Math.min(SheetKit.dp(a, 264), Math.max(SheetKit.dp(a, 190), small.height()));
        FrameLayout.LayoutParams was = (FrameLayout.LayoutParams) closeUp.getLayoutParams();
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(w, h, Gravity.TOP | Gravity.LEFT);
        lp.leftMargin = left ? small.left - gap - w : small.right + gap;
        lp.topMargin = Math.max(0, Math.min(small.top, low - h));
        if (was.width != w || was.height != h || was.leftMargin != lp.leftMargin || was.topMargin != lp.topMargin) closeUp.setLayoutParams(lp);
    }

    private void standIn(@NonNull FrameLayout in) {
        if (closeUp.getParent() == in) return;
        ((ViewGroup) closeUp.getParent()).removeView(closeUp);
        closeUp.setElevation(in == root ? 0f : host.closeUpElevation());
        in.addView(closeUp, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, Gravity.BOTTOM));
    }

    /** Back closes the newest thing first. */
    public boolean back() {
        if (waiting != null) { notCut(); return true; }   // it listens for a cut: Back means never mind
        if (sending.getParent() != null) { closeSend(); return true; }
        if (voices.isOpen()) { closeVoices(); return true; }
        if (tidying) { closeTidy(); return true; }
        if (focus.finding()) { focus.stopFinding(); return true; }
        if (focus.picked() || focus.markedAt() >= 0) { focus.dropPick(); return true; }
        if (isShown() && !host.nothingToSee()) { show(false); return true; }
        return false;
    }

    private void focusChanged() {
        if (focus.finding() || focus.picked()) { closeTidy(); closeSend(); closeVoices(); }
        boolean marking = focus.markedAt() >= 0;
        if (marking || focus.finding() || focus.picked()) host.endPicking();
        mark.setText(marking ? R.string.sound_mark_end : R.string.sound_mark);
        SheetKit.label(mark, mark.getText());
        SheetKit.setChipSelected(mark, marking);
        if (!marking) mark.setTextColor(Studio.INK);
        put(bar, tools, focus.picked(), true);
        if (focus.picked()) {
            showBar();
        }
        put(panel, root, focus.finding(), false);
        if (focus.finding()) panel.show(!words().words.isEmpty(), listening, unread);
        host.redrawTimeline();
        if (transcript != null) transcript.soundChanged(false);
    }

    private void showBar() {
        List<StretchCards.Part> parts = parts();
        float cleaning = -1;
        for (StretchCards.Making m : making()) for (StretchCards.Part p : parts) if (m.in(p.clip) && m.from < p.to && m.to > p.from) cleaning = m.done;
        bar.show(focus, k -> cards != null && !parts.isEmpty() && cards.can(k), k -> cards != null && cards.on(k, parts), cleaning,
                focus.oneWord() >= 0 && host.wordsOpen(), pickedWords() != null);
    }

    @NonNull
    private List<StretchCards.Making> making() { return cards == null ? Collections.emptyList() : cards.making(); }

    /** A sound's cards were changed, or a stretch being cleaned got further. */
    public void cardsChanged() {
        if (focus.picked()) showBar();
        wave.invalidate();
        host.redrawTimeline();
    }

    /** In the tool row's place, or standing on its foot when it is taller. */
    private void put(@NonNull View v, @NonNull FrameLayout in, boolean on, boolean fill) {
        if (!on) {
            if (v.getParent() != null) ((ViewGroup) v.getParent()).removeView(v);
            return;
        }
        if (v.getParent() != null) return;
        v.setBackground(new ColorDrawable(Studio.PANEL));
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                fill ? ViewGroup.LayoutParams.MATCH_PARENT : ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM);
        if (!fill) {
            int[] at = new int[2];
            tools.getLocationInWindow(at);
            int foot = at[1] + tools.getHeight();
            in.getLocationInWindow(at);
            lp.bottomMargin = Math.max(0, at[1] + in.getHeight() - foot);
        }
        in.addView(v, lp);
    }

    // ── what the buttons do ──────────────────────────────────────────────────────────────────────────────────────

    private void mark() {
        long at = host.playheadMs();
        if (focus.markedAt() < 0) { focus.markStart(at); return; }
        if (Math.abs(at - focus.markedAt()) < SoundFocus.LEAST_MS) {
            JoyToast.warn(a, R.string.sound_mark_same, Toast.LENGTH_SHORT).show();
            return;
        }
        focus.pick(focus.markedAt(), at);
    }

    private void cutPicked() {
        if (!focus.picked()) return;
        cut(Collections.singletonList(new long[]{focus.from(), focus.to()}), a.getString(R.string.sound_cut),
                c -> a.getString(R.string.sound_cut_done, seconds(c.savedMs)));
    }

    private void cutFound() {
        List<long[]> going = focus.going();
        int n = going.size();
        if (n == 0) return;
        cut(going, a.getString(R.string.sound_find_step),
                c -> a.getResources().getQuantityString(R.plurals.sound_find_done, n, n, seconds(c.savedMs)));
    }

    private void cut(@NonNull List<long[]> spans, @NonNull String step, @NonNull Function<StretchCut, String> say) {
        cut(spans, step, say, false);
    }

    /** @param joined it belongs to the step before: one Undo for both */
    private void cut(@NonNull List<long[]> spans, @NonNull String step, @NonNull Function<StretchCut, String> say, boolean joined) {
        Timeline tl = host.timeline();
        AudioClip v = voice;
        if (tl == null || v == null) return;
        boolean alone = "gap".equals(tl.getRippleMode());
        PipsAlong pips = alone ? PipsAlong.none() : PipsAlong.heard(tl, false);
        List<AudioClip> all = pips.among(tl.getAudioClips());
        List<AudioClip> across = alone ? new ArrayList<>() : StretchCut.across(all, v, spans);
        List<AudioClip> ask = new ArrayList<>();
        for (AudioClip c : across) if (!c.hasTranscript()) ask.addAll(Seams.whole(all, c));
        String was = signature;
        tryAgain(ask);
        if (!allHeard(ask)) JoyToast.makeText(a, R.string.sound_find_listening, Toast.LENGTH_SHORT).show();
        Object me = waiting = new Object();   // a second press while it listens takes the place of the first
        listen(ask, () -> {
            if (waiting != me) return;
            waiting = null;
            if (host.timeline() != tl || !was.equals(signature)) { notCut(); return; }   // changed while listening
            List<AudioClip> with = across.isEmpty() ? across : StretchCut.together(all, v, spans, heardIn(ask));
            for (AudioClip c : lane) if (c.isLocked() && hit(c, spans)) { locked(); return; }
            for (AudioClip c : with) if (c.isLocked()) { locked(); return; }
            host.pause();
            StretchCut c = StretchCut.cut(tl, v, spans, with, pips);
            if (c == null) {
                JoyToast.warn(a, R.string.sound_cut_nothing, Toast.LENGTH_SHORT).show();
                return;
            }
            if (joined) host.joinNextStep();
            took(c, v, step, say.apply(c), spans.get(0)[0]);
        });
    }

    /** The cut that waits until the other sounds are listened to; null when none does. */
    @Nullable private Object waiting;

    /** A cut that was asked for and does not come is never dropped without a word. */
    private void notCut() {
        waiting = null;
        JoyToast.warn(a, R.string.sound_cut_off, Toast.LENGTH_LONG).show();
    }

    /** The editor goes: what still waits will not be done. */
    public void leaving() { if (waiting != null) notCut(); }

    private static boolean hit(@NonNull AudioClip c, @NonNull List<long[]> spans) {
        for (long[] s : spans) if (c.getOffsetMs() < s[1] && c.getEndOnTimelineMs() > s[0]) return true;
        return false;
    }

    private void locked() { JoyToast.warn(a, R.string.sound_locked, Toast.LENGTH_SHORT).show(); }

    private void putBack(@NonNull Seams.Seam s) {
        Timeline tl = host.timeline();
        if (tl == null) return;
        if (s.left.isLocked() || s.right.isLocked()) { locked(); return; }
        host.pause();
        StretchCut c = StretchCut.back(tl, s);
        took(c, s.left, a.getString(R.string.sound_back_step), a.getString(R.string.sound_back_done, seconds(s.goneMs)), s.atMs);
    }

    /** The edit is done: remember it as one step, show it, and offer the layers' other answer. */
    private void took(@NonNull StretchCut c, @NonNull AudioClip before, @NonNull String step, @NonNull String said, long at) {
        String next = c.next == null ? null : c.next.getId();
        host.record(new EditActions.LambdaAction(step, () -> {
            c.apply();
            host.soundsChanged(next);
        }, () -> {
            c.undo();
            host.soundsChanged(before.getId());
        }));
        voiceId = next;
        host.soundsChanged(next);
        host.seek(Math.min(at, host.endMs()));
        look();
        JoyToast.done(a, said, Toast.LENGTH_LONG).show();
        if (RippleCheck.ENABLED && c.layers.layersThatDiffer() > 0) {
            RippleAnswerLine.offer(a, host.ripple(), c.layers, -c.savedMs);
        }
    }

    @NonNull
    private static String seconds(long ms) {   // never "0.0": a click is gone too
        return String.format(Locale.getDefault(), Math.abs(ms) < 100 ? "%.2f" : "%.1f", Math.abs(ms) / 1000f);
    }

    private void addCard(@NonNull String kind) {
        if (cards == null || !focus.picked()) return;
        List<StretchCards.Part> parts = parts();
        for (StretchCards.Part p : parts) if (p.clip.isLocked()) { locked(); return; }
        if (!parts.isEmpty()) cards.press(kind, parts);
    }

    /** The picked stretch in each piece it runs over: across a cut it is two. */
    @NonNull
    private List<StretchCards.Part> parts() {
        List<StretchCards.Part> out = new ArrayList<>();
        for (AudioClip c : lane) {
            long from = Math.max(focus.from(), c.getOffsetMs()), to = Math.min(focus.to(), c.getEndOnTimelineMs());
            if (to - from >= 10) out.add(new StretchCards.Part(c, c.timelineToSourceMs(from), c.timelineToSourceMs(to)));
        }
        return out;
    }

    // ── ums and gaps ─────────────────────────────────────────────────────────────────────────────────────────────

    private static final class Found {
        List<SoundMarks.Mark> marks = new ArrayList<>();
        List<long[]> ends = Collections.emptyList();
        /** A sound here could not be read, so nothing was called quiet. */
        boolean unread;

        int count(@NonNull SoundMarks.Kind k) {
            int n = 0;
            for (SoundMarks.Mark m : marks) if (m.kind == k) n++;
            return n;
        }
    }

    /** Marks the ums, the gaps and what was said twice. */
    public void find() {
        search(() -> focus.find(SoundMarks.words(words())), f -> {
            if (focus.finding()) focus.find(f.marks);
        });
    }

    /** Listens to everybody who talks, then says what could go; {@code first} runs before, when it may take a while. */
    private void search(@NonNull Runnable first, @NonNull Consumer<Found> then) {
        Timeline tl = host.timeline();
        AudioClip v = voice;
        if (tl == null || v == null) return;
        List<AudioClip> pieces = Seams.whole(tl.getAudioClips(), v);
        List<AudioClip> sounds = PipsAlong.heard(tl, false).among(tl.getAudioClips());
        List<long[]> all = Collections.singletonList(new long[]{pieces.get(0).getOffsetMs(),
                pieces.get(pieces.size() - 1).getEndOnTimelineMs()});
        List<AudioClip> ask = new ArrayList<>(pieces);
        for (AudioClip c : StretchCut.across(sounds, v, all)) ask.addAll(Seams.whole(sounds, c));
        String was = signature;
        tryAgain(ask);
        unread = false;
        listening = !allHeard(ask);
        first.run();
        listen(ask, () -> {
            listening = false;
            if (host.timeline() != tl || !was.equals(signature)) return;
            Map<AudioClip, List<long[]>> h = heardIn(ask);
            List<AudioClip> others = StretchCut.together(sounds, v, all, h);
            Found f = new Found();
            for (AudioClip c : ask) f.unread |= !h.containsKey(c);
            unread = f.unread;
            f.marks.addAll(SoundMarks.words(words()));
            f.marks.addAll(SoundMarks.gaps(tl.getAudioClips(), v, others, h));
            f.ends = SoundMarks.ends(tl.getAudioClips(), v, others, h);
            then.accept(f);
        });
    }

    // ── tidy ─────────────────────────────────────────────────────────────────────────────────────────────────────

    private void openTidy() {
        if (voice == null) return;
        focus.clear();
        closeSend();
        closeVoices();
        host.endPicking();
        tidying = true;
        found = null;
        tidy.reset();
        search(this::showTidy, f -> {
            found = f;
            if (tidying) showTidy();
        });
    }

    private void showTidy() {
        put(tidy, root, true, false);
        Timeline tl = host.timeline();
        tidy.show(tl != null && host.canClean(Seams.whole(tl.getAudioClips(), voice)),
                found == null ? null : new int[]{0, found.ends.size(), found.count(SoundMarks.Kind.GAP), found.count(SoundMarks.Kind.UM)},
                !words().words.isEmpty(), found != null && found.unread);
    }

    private void openSend() {
        focus.clear();
        closeTidy();
        closeVoices();
        host.endPicking();
        sending.show(host.endMs());
        put(sending, root, true, false);
    }

    // ── voices ───────────────────────────────────────────────────────────────────────────────────────────────────

    private void openVoices() {
        if (voice == null) return;
        focus.clear();
        closeTidy();
        closeSend();
        host.endPicking();
        voices.open(voice);
        put(voices.panel(), root, true, false);
    }

    private void closeVoices() {
        voices.close();
        put(voices.panel(), root, false, false);
    }

    /** The first and the last of the picked words; null when none is picked. */
    @Nullable
    private int[] pickedWords() {
        int[] r = null;
        for (SoundWords.Word w : words().words) {
            long mid = (w.from + w.to) / 2;
            if (!w.plays() || mid < focus.from() || mid >= focus.to()) continue;
            if (r == null) r = new int[]{w.index, w.index};
            r[1] = Math.max(r[1], w.index);
        }
        return r;
    }

    private void askWho() {
        int[] w = pickedWords();
        Transcript t = voice == null ? null : voice.getTranscript();
        if (w == null || t == null) return;
        focus.dropPick();
        host.askWho(t, w[0], w[1]);
    }

    /** The words a name goes on: those of every piece of the recording {@code t} belongs to. */
    @NonNull
    public List<Transcript> sameWords(@NonNull Transcript t) {
        Timeline tl = host.timeline();
        return VoicesDesk.transcripts(tl == null ? Collections.emptyList() : tl.getAudioClips(), t);
    }

    private void closeSend() { put(sending, root, false, false); }

    private void closeTidy() {
        if (!tidying) return;
        tidying = false;
        put(tidy, root, false, false);
    }

    /** Everything that is ticked, in one go and one Undo. */
    private void tidyUp(@NonNull boolean[] want) {
        Timeline tl = host.timeline();
        Found f = found;
        if (tl == null || voice == null || f == null) return;
        List<long[]> spans = new ArrayList<>();
        if (want[TidyPanel.ENDS]) spans.addAll(f.ends);
        for (SoundMarks.Mark m : f.marks) {
            if (m.kind == SoundMarks.Kind.GAP && want[TidyPanel.GAPS] || m.kind == SoundMarks.Kind.UM && want[TidyPanel.UMS]) {
                spans.add(new long[]{m.from, m.to});
            }
        }
        spans.sort(java.util.Comparator.comparingLong(s -> s[0]));
        closeTidy();
        if (!want[TidyPanel.CLEAN]) {
            if (!spans.isEmpty()) cutTidy(spans, false);
            return;
        }
        String was = signature;
        host.pause();
        host.clean(Seams.whole(tl.getAudioClips(), voice), did -> {
            look();
            if (spans.isEmpty()) return;
            if (host.timeline() == tl && was.equals(signature)) cutTidy(spans, did);
            else notCut();
        });
    }

    private void cutTidy(@NonNull List<long[]> spans, boolean joined) {
        cut(spans, a.getString(R.string.sound_tidy), c -> a.getString(R.string.sound_tidy_done, seconds(c.savedMs)), joined);
    }

    /** A file that could not be read a while ago may be back (a card put in again, a folder let in): this press listens again. */
    private void tryAgain(@NonNull List<AudioClip> clips) {
        for (AudioClip c : clips) if (heard.get(file(c)) == null) heard.remove(file(c));
    }

    private boolean allHeard(@NonNull List<AudioClip> clips) {
        for (AudioClip c : clips) if (!heard.containsKey(file(c))) return false;
        return true;
    }

    @NonNull private static String file(@NonNull AudioClip c) { return String.valueOf(c.getSourceUri()); }

    /** What is heard in each of these pieces; one that is missing could not be read. */
    @NonNull
    private Map<AudioClip, List<long[]>> heardIn(@NonNull List<AudioClip> clips) {
        Map<AudioClip, List<long[]>> out = new HashMap<>();
        for (AudioClip c : clips) {
            List<long[]> h = heardIn(c);
            if (h != null) out.put(c, h);
        }
        return out;
    }

    /** What is heard in this piece; null when its file was not listened to, or cannot be read. */
    @Nullable
    private List<long[]> heardIn(@NonNull AudioClip c) {
        List<long[]> k = heard.get(file(c));
        if (k == null) return null;
        List<long[]> out = new ArrayList<>();
        for (long[] r : k) {
            long from = Math.max(r[0], c.getInPointMs()), to = Math.min(r[1], c.getOutPointMs());
            if (to > from) out.add(new long[]{from, to});
        }
        return out;
    }

    /** Listens to the files of these sounds that were not listened to yet, one after the other, then goes on. */
    private void listen(@NonNull List<AudioClip> clips, @NonNull Runnable then) {
        for (AudioClip c : clips) {
            if (heard.containsKey(file(c))) continue;
            host.hear(c, k -> {
                heard.put(file(c), k);
                listen(clips, then);
            }, () -> {
                heard.put(file(c), null);
                listen(clips, then);
            });
            return;
        }
        then.run();
    }

    /** The voice is listened to ahead, so edges find the quiet and Ums, gaps answers at once. */
    private void prelisten() {
        AudioClip v = voice;
        if (v == null || prelistening || heard.containsKey(file(v))) return;
        prelistening = true;
        listen(Collections.singletonList(v), () -> prelistening = false);
    }

    // ── on the timeline ──────────────────────────────────────────────────────────────────────────────────────────

    private interface Row { boolean on(@NonNull List<Seams.Seam> seams, @NonNull RectF row); }

    /** Each lane's seams with its row, until one says it is done. */
    private void rows(@NonNull Function<String, RectF> body, @NonNull Row each) {
        List<Seams.Seam> one = new ArrayList<>();
        for (int i = 0; i < allSeams.size(); i++) {
            Seams.Seam s = allSeams.get(i);
            one.add(s);
            if (i + 1 < allSeams.size() && Seams.sameLane(s.left, allSeams.get(i + 1).left)) continue;
            RectF r = body.apply(s.right.getId());   // null: the row is folded, hidden or locked
            if (r != null && each.on(one, r)) return;
            one = new ArrayList<>();
        }
    }

    /** Draws the seams, the marks and the picked stretch on the timeline's rows. */
    public void drawOnTimeline(@NonNull Canvas c, @NonNull Function<String, RectF> body, @NonNull SoundPainter.X x,
                               float left, float right) {
        Timeline tl = host.timeline();
        if (tl != null) for (AudioClip s : tl.getAudioClips()) {
            boolean steps = com.fadcam.ui.faditor.audio.StepBack.card(s) != null;
            if (StretchEdit.bars(s).isEmpty() && making().isEmpty() && !steps) continue;
            RectF r = body.apply(s.getId());
            if (r != null && steps) painter.steps(c, s, x, left, right, r.top, r.bottom);
            if (r != null) painter.stretches(c, s, making(), x, left, right, r.top, r.bottom, false);
        }
        rows(body, (s, r) -> {
            painter.seams(c, s, x, left, right, r.top, r.bottom, false);
            return false;
        });
        if (voice == null || !(focus.picked() || focus.finding() || focus.markedAt() >= 0)) return;
        RectF r = body.apply(voice.getId());
        if (r == null) return;
        float top = r.top, bottom = r.bottom;
        painter.marks(c, focus, x, left, right, top, bottom, false);
        painter.picked(c, focus, x, host.playheadMs(), top, bottom, false);
    }

    /** The seam whose + is under a finger on the timeline; null when there is none. */
    @Nullable
    public Seams.Seam seamOnTimeline(@NonNull Function<String, RectF> body, @NonNull SoundPainter.X x, float px, float py) {
        Seams.Seam[] hit = {null};
        float reach = SheetKit.dp(a, 24);
        rows(body, (s, r) -> {
            if (py > r.bottom || py < Math.max(r.top, r.bottom - reach)) return false;
            hit[0] = painter.seamAt(s, x, px, false);
            return true;
        });
        return hit[0];
    }

    public void tapSeam(@NonNull Seams.Seam s) {
        Timeline tl = host.timeline();
        if (tl != null && tl.getAudioClips().contains(s.left) && tl.getAudioClips().contains(s.right)) putBack(s);
    }

    // ── in the transcript ────────────────────────────────────────────────────────────────────────────────────────

    /** The transcript: while it shows a sound's words it reads as sound, and a sweep in it picks a stretch. */
    public void setTranscript(@NonNull TranscriptPanelView view) {
        transcript = view;
        view.setOnWords(this::wordsChanged);
        tellWords();
    }

    /** Who talks in colour, ums, gaps and cuts, when the words on show are this recording's; else as a film's words. */
    private void tellWords() {
        if (transcript == null) return;
        Transcript t = transcript.getTranscript();
        Timeline tl = host.timeline();
        AudioClip of = null;
        if (t != null && tl != null) for (AudioClip c : tl.getAudioClips()) if (c.getTranscript() == t) of = c;
        if (of != null && host.selected() == null && !ofVoice(of) && !turning) {
            turning = true;   // the words opened for another sound: that one is meant
            voiceId = of.getId();
            look();
            turning = false;
            return;
        }
        boolean on = of != null && ofVoice(of) && t.words.size() == words().words.size();
        transcript.setSoundMode(on ? inWords : null);
        boolean struck = false;
        if (on) for (SoundWords.Word k : words().words) struck |= k.struck && !k.gone;
        host.wordsAreSound(on, struck);
    }

    private boolean turning;

    private boolean ofVoice(@NonNull AudioClip c) {
        return voice != null && Seams.sameLane(c, voice) && Seams.recording(c).equals(Seams.recording(voice));
    }

    private final TranscriptPanelView.SoundMode inWords = new TranscriptPanelView.SoundMode() {
        @Nullable private SoundWords.Word w(int i) {
            List<SoundWords.Word> l = words().words;
            return i >= 0 && i < l.size() ? l.get(i) : null;
        }

        @Override public int colour(int i) {
            SoundWords.Word k = w(i);
            return k == null || k.speaker == null ? 0 : TranscriptPanelView.getSpeakerColor(k.speaker, words().people);
        }

        @Override public boolean gone(int i) {
            SoundWords.Word k = w(i);
            return k != null && !k.plays();
        }

        @Override public int look(int i) {
            SoundWords.Word k = w(i);
            if (k == null || !k.plays()) return PLAIN;
            if (focus.picked() && k.to - 20 > focus.from() && k.from + 20 < focus.to()) return PICKED;
            SoundMarks.Mark m = focus.finding() ? focus.markAt((k.from + k.to) / 2, 0) : null;
            if (m != null && !focus.keeps(m)) return GOING;
            return words().ums.contains(i) ? UM : PLAIN;
        }

        @Override public long gapAfter(int i) {
            SoundWords.Word k = w(i);
            if (k == null || !k.plays()) return 0;
            for (int n = i + 1; ; n++) {
                SoundWords.Word next = w(n);
                if (next == null) return 0;
                if (!next.plays()) continue;
                long gap = next.from - k.to;
                return gap >= SoundMarks.GAP_MS ? gap : 0;
            }
        }

        @Override public void pickGap(int i) {
            SoundWords.Word k = w(i);
            long gap = gapAfter(i);
            if (k != null && gap > 0) focus.pick(k.to + SoundMarks.LEFT_MS, k.to + gap - SoundMarks.LEFT_MS);
        }

        @Override public void sweep(int one, int other) {
            SoundWords.Word from = null, to = null;
            for (int i = Math.min(one, other); i <= Math.max(one, other); i++) {
                SoundWords.Word k = w(i);
                if (k == null || !k.plays()) continue;
                if (from == null) from = k;
                to = k;
            }
            if (from != null) focus.pickWords(from.from - 30, to.to + 30, from.index, to.index);
        }

        @Override public boolean dropPick() {
            boolean was = focus.picked();
            focus.dropPick();
            return was;
        }

        @Override public int playing() {
            SoundWords.Word k = words().playingAt(host.playheadMs(), 400);
            return k == null ? -1 : k.index;
        }

        @Override public void go(int i) {
            SoundWords.Word k = w(i);
            if (k != null) host.seek(k.from + Math.min(25L, (k.to - k.from) / 3L));
        }

        @Override public boolean toggleMark(int i) {
            SoundWords.Word k = w(i);
            SoundMarks.Mark m = k == null || !focus.finding() ? null : focus.markAt((k.from + k.to) / 2, 0);
            if (m == null) return false;
            focus.toggleKeep(m);
            return true;
        }

        @Override public void putBack(int i) {
            SoundWords.Word k = w(i);
            if (k == null) return;
            if (!k.gone) { host.seek(k.from); return; }   // struck in another piece: its words come on show
            for (Seams.Seam s : seams) {
                if (Math.abs(s.atMs - k.from) <= Seams.TOUCH_MS) { SoundDesk.this.putBack(s); return; }
            }
        }
    };
}
