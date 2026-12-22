package com.fadcam.ui.faditor.tools.sound;

import android.content.Context;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.FLog;
import com.fadcam.R;
import com.fadcam.ui.dialogkit.JoyToast;
import com.fadcam.ui.faditor.audio.BakedAudioCache;
import com.fadcam.ui.faditor.audio.VoiceCleanChains;
import com.fadcam.ui.faditor.model.AudioParams;
import com.fadcam.ui.faditor.model.BandedWaveformData;
import com.fadcam.ui.faditor.tools.ObjectDrawer;
import com.fadcam.ui.faditor.waveform.BandWaveformExtractor;
import com.fadcam.ui.faditor.waveform.TapeWaveformStyle;

import java.io.File;

/**
 * VOX-3b: hear a voice clean-up before running it on the whole clip (owner, 12-21: he waited 15 minutes on a long clip
 * to find out). Tapping a clean-up renders about 5 s from the playhead through the same code as the full bake
 * ({@link BakedAudioCache#preview}), then loops it. One toggle switches Before / After at the same moment in the loop.
 * "From playhead" (or the clean-up again) previews wherever the playhead is now. The sound shows as one 4-band tape
 * (VOX-3c), and the whole clip's run time is told from this preview's own speed (VOX-3d). Cancel throws the preview away; Apply runs the full
 * clean-up as before. Preview files live in the app's cache folder and are deleted when the preview ends.
 *
 * <p>One preview at a time, for the whole app. Nothing here is an edit: no undo step, nothing saved.</p>
 */
final class CleanUpPreview {
    private static final String TAG = "CleanUpPreview";

    /** The preview on screen, or null. */
    @Nullable private static CleanUpPreview current;

    final String clipId;
    final String chain;
    final String name;
    private int generation;
    @Nullable private File after, before;
    private boolean hearAfter = true;
    @Nullable private MediaPlayer afterPlayer, beforePlayer;
    /** The file this preview is made into: which spot it is. */
    @Nullable private File file;
    @Nullable private SoundEffectsTab.Host host;
    @Nullable private PreviewTape tape;
    private volatile float fraction;
    private long clipMs, wholeMs = -1;
    /** The loop waits while the timeline plays, so the two are never heard together. */
    private boolean waiting;

    private CleanUpPreview(String clipId, String chain, String name) {
        this.clipId = clipId;
        this.chain = chain;
        this.name = name;
    }

    static boolean handles(@NonNull String chain) { return VoiceCleanChains.handles(chain); }

    @Nullable
    static CleanUpPreview forClip(@NonNull String clipId) {
        CleanUpPreview p = current;
        return p != null && p.clipId.equals(clipId) ? p : null;
    }

    /** Render (again) about 5 s of {@code chain} from the playhead and loop it; {@code changed} redraws the drawer. */
    static void start(@NonNull Context ctx, @NonNull AudioParams clip, @NonNull CleanUpTarget t,
                      @NonNull SoundEffectsTab.Host host, @NonNull String chain, @NonNull String name,
                      @NonNull Runnable changed) {
        host.stopPlayback();
        // Where the clip plays, not where its clean-up starts: a trimmed video is cleaned from the file's start, and a
        // preview measured from there played a part that had been cut out.
        long in = t.playsFromMs(), out = t.playsToMs();
        // the playhead's spot in the source, at the clip's own speed
        float speed = clip instanceof com.fadcam.ui.faditor.model.AudioClip
                ? ((com.fadcam.ui.faditor.model.AudioClip) clip).getSpeed()
                : clip instanceof com.fadcam.ui.faditor.model.Clip
                ? ((com.fadcam.ui.faditor.model.Clip) clip).getSpeedMultiplier() : 1f;
        long from = in + com.fadcam.ui.faditor.model.PreviewClock.mediaSpan(speed > 0 ? speed : 1f,
                Math.max(0, host.playheadMs() - clip.getOffsetMs()));
        from = Math.max(in, Math.min(from, Math.max(in, out - 1000)));
        BakedAudioCache.Request req = BakedAudioCache.preview(t.original(), from, out, chain);
        File dir = folder(ctx), file = host.cache().fileFor(dir, req);
        CleanUpPreview p = current;
        if (p != null && p.clipId.equals(clip.getId()) && file.equals(p.file)) return;   // this spot is up already
        if (p == null || !p.clipId.equals(clip.getId()) || !p.chain.equals(chain)) {
            end();
            p = new CleanUpPreview(clip.getId(), chain, name);
            current = p;
        } else {
            p.release();
        }
        final CleanUpPreview me = p;
        final int gen = ++me.generation;
        me.file = file;
        me.host = host;
        me.clipMs = Math.max(0, t.bakeEndMs() - t.bakeStartMs());   // what Apply will run
        me.fraction = 0f;
        final long spanMs = req.endMs - req.startMs;
        final Context app = ctx.getApplicationContext();
        Handler main = new Handler(Looper.getMainLooper());
        changed.run();
        me.ticket = host.cache().bakeAsync(dir, req, f -> { if (me.generation == gen) me.fraction = Math.max(me.fraction, f); },
                (result, err) -> main.post(() -> {
            if (current != me || me.generation != gen) {          // cancelled or replaced meanwhile
                // the same spot asked for again shares this file: leave it for that preview
                if (result != null && (current == null || !result.bakedFile.equals(current.file))) deleteWithBefore(result.bakedFile);
                return;
            }
            String why = err;
            if (result != null) {
                me.after = result.bakedFile;
                me.before = BakedAudioCache.previewBefore(result.bakedFile);
                me.wholeMs = RunTime.whole(result.workMs, spanMs, me.clipMs);
                if (!result.levelled) JoyToast.warn(ctx, ctx.getString(R.string.vox_not_levelled), android.widget.Toast.LENGTH_LONG).show();
                if (me.startLoop()) {
                    me.readTapes(app, gen, main);
                    changed.run();
                    return;
                }
                why = ctx.getString(R.string.vox3_no_play);
            }
            JoyToast.warn(ctx, ctx.getString(R.string.lane_b_audio_bake_failed, why != null ? why : "?"),
                    android.widget.Toast.LENGTH_LONG).show();
            end();
            changed.run();
        }));
    }

    /** Read both 4-band tapes off the main thread; the well shows them when they are in. */
    private void readTapes(@NonNull Context app, int gen, @NonNull Handler main) {
        final File a = after, b = before;
        TapeWaveformStyle st = new TapeWaveformStyle();
        st.loadFrom(android.preference.PreferenceManager.getDefaultSharedPreferences(app));
        new Thread(() -> {
            BandWaveformExtractor x = new BandWaveformExtractor(app);
            try {
                BandedWaveformData db = x.extract(Uri.fromFile(b), 0, BandWaveformExtractor.FULL_END, st.lowHz, st.presHz,
                        st.highHz, st.presenceOn, null);
                BandedWaveformData da = x.extract(Uri.fromFile(a), 0, BandWaveformExtractor.FULL_END, st.lowHz, st.presHz,
                        st.highHz, st.presenceOn, null);
                PreviewTape made = new PreviewTape(db, da, st.smooth, st.contrast, st.perBandNormalize);
                main.post(() -> { if (generation == gen) tape = made; });
            } catch (Exception e) {
                FLog.w(TAG, "no waveform for the preview: " + e);   // it is still heard
            } finally {
                x.shutdown();
            }
        }, "preview-tape").start();
    }

    /** Throw the preview away: players stopped, files deleted. */
    static void end() {
        CleanUpPreview p = current;
        current = null;
        if (p != null) p.release();
    }

    boolean rendering() { return after == null; }

    private boolean startLoop() {
        try {
            afterPlayer = loop(after, 1f);
            beforePlayer = loop(before, 0f);
            // started together so the toggle switches at the same moment in the loop
            afterPlayer.start();
            beforePlayer.start();
            hearAfter = true;
            waiting = false;
            return true;
        } catch (Exception e) {
            FLog.w(TAG, "preview could not play: " + e);
            return false;
        }
    }

    @NonNull
    private static MediaPlayer loop(@Nullable File f, float volume) throws Exception {
        if (f == null || !f.isFile()) throw new java.io.IOException("no preview file");
        MediaPlayer mp = new MediaPlayer();
        mp.setDataSource(f.getPath());
        mp.setLooping(true);
        mp.setVolume(volume, volume);
        mp.prepare();
        return mp;
    }

    /** What stops this preview's render; null once it is in. */
    @Nullable private BakedAudioCache.Ticket ticket;

    private void toggle(boolean toAfter) {
        hearAfter = toAfter;
        MediaPlayer a = afterPlayer, b = beforePlayer;
        if (a == null || b == null) return;
        try {
            // keep both on the same moment (two players drift a little over many loops)
            MediaPlayer heard = toAfter ? b : a, next = toAfter ? a : b;
            next.seekTo(heard.getCurrentPosition());
            a.setVolume(toAfter ? 1f : 0f, toAfter ? 1f : 0f);
            b.setVolume(toAfter ? 0f : 1f, toAfter ? 0f : 1f);
        } catch (IllegalStateException e) {
            FLog.w(TAG, "toggle: " + e);
        }
    }

    private void release() {
        // One still rendering stops too: left running, it held up the Apply behind it.
        BakedAudioCache.Ticket t = ticket;
        ticket = null;
        if (t != null) t.cancel();
        for (MediaPlayer mp : new MediaPlayer[]{afterPlayer, beforePlayer}) {
            if (mp == null) continue;
            try { mp.stop(); } catch (IllegalStateException ignored) { }
            mp.release();
        }
        afterPlayer = beforePlayer = null;
        if (after != null) deleteWithBefore(after);
        after = before = file = null;
        tape = null;
        wholeMs = -1;
    }

    // ── what the waveform asks ──

    private final PreviewTapeView.Source view = new PreviewTapeView.Source() {
        @Override public float rendering() { return CleanUpPreview.this.rendering() ? fraction : -1f; }
        @Nullable @Override public PreviewTape tape() { return tape; }
        @Override public float position() {
            MediaPlayer mp = hearAfter ? afterPlayer : beforePlayer;
            if (mp == null) return 0f;
            try {
                return Math.max(0f, Math.min(1f, mp.getCurrentPosition() / (float) Math.max(1, mp.getDuration())));
            } catch (IllegalStateException e) { return 0f; }
        }
        @Override public void seek(float at) {
            for (MediaPlayer mp : new MediaPlayer[]{afterPlayer, beforePlayer}) {
                if (mp == null) continue;
                try { mp.seekTo(Math.round(at * mp.getDuration())); } catch (IllegalStateException ignored) { }
            }
        }
        @Override public void tick() {
            if (host == null || afterPlayer == null || beforePlayer == null) return;
            boolean film = host.isPlaying();
            if (film == waiting) return;
            waiting = film;
            try {
                if (film) { afterPlayer.pause(); beforePlayer.pause(); }
                else { afterPlayer.start(); beforePlayer.start(); }
            } catch (IllegalStateException ignored) { }
        }
        @NonNull @Override public String label() { return label; }
        @Override public boolean hearAfter() { return hearAfter; }
    };
    @NonNull private String label = "";

    private static void deleteWithBefore(@NonNull File f) {
        BakedAudioCache.previewBefore(f).delete();
        f.delete();
    }

    /** The app's cache folder for previews (Android may also clear it when space runs low). */
    @NonNull
    private static File folder(@NonNull Context ctx) {
        File d = new File(ctx.getCacheDir(), "voice-preview");
        d.mkdirs();
        // files a killed app left behind
        File bakes = new File(d, "audio_baked");
        File[] old = bakes.listFiles();
        if (old != null) for (File f : old)
            if (System.currentTimeMillis() - f.lastModified() > 60 * 60_000L) f.delete();
        return d;
    }

    /** The panel shown above the clean-up buttons while a preview is up. */
    @NonNull
    View panel(@NonNull Context ctx, @NonNull Runnable again, @NonNull Runnable onApply, @NonNull Runnable changed) {
        LinearLayout card = SoundEffectsTab.cardFrame(ctx);   // the drawer's own card face
        card.setPadding(dp(ctx, 10), dp(ctx, 4), dp(ctx, 10), dp(ctx, 8));
        LinearLayout head = SoundEffectsTab.cardHead(ctx);
        head.addView(SoundEffectsTab.iconTile(ctx, chain, true));
        head.addView(SoundEffectsTab.cardTitle(ctx, name),
                new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        if (!rendering()) {
            TextView here = ObjectDrawer.Kit.chip(ctx, SoundEffectsTab.withIcon(ctx, "my_location", ctx.getString(R.string.vox3_here)));
            here.setTooltipText(ctx.getString(R.string.vox3_here_hover));
            here.setContentDescription(ctx.getString(R.string.vox3_here_hover));
            here.setOnClickListener(v -> again.run());
            head.addView(here);
        }
        card.addView(head);
        String what = what(ctx, chain);
        String was = ctx.getString(R.string.vox3_before, what), now = ctx.getString(R.string.vox3_after, what);
        label = hearAfter ? now : was;
        PreviewTapeView well = new PreviewTapeView(ctx, view);
        well.setContentDescription(rendering() ? ctx.getString(R.string.vox3_rendering) : ctx.getString(R.string.vox3_well_hover));
        LinearLayout.LayoutParams wide = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        card.addView(well, wide);
        if (rendering()) {
            card.addView(renderingNote(ctx));
        } else {
            PairSwitch ab = new PairSwitch(ctx, ctx.getString(R.string.vox3_switch_before), ctx.getString(R.string.vox3_switch_after),
                    hearAfter, right -> {
                toggle(right);
                label = right ? now : was;
                well.follow();
            });
            ab.setTooltipText(ctx.getString(R.string.vox3_switch_hover));
            LinearLayout row = new LinearLayout(ctx);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.addView(art(ctx, com.fadcam.studiokit.R.drawable.ic_fx_before_after));
            row.addView(ab, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.topMargin = dp(ctx, 4);
            card.addView(row, lp);
            if (wholeMs >= 0) card.addView(note(ctx, runTime(ctx, wholeMs, clipMs)));
        }
        LinearLayout actions = new LinearLayout(ctx);
        actions.setGravity(Gravity.CENTER_VERTICAL);
        TextView cancel = ObjectDrawer.Kit.chip(ctx, ctx.getString(R.string.vox3_cancel));
        cancel.setTooltipText(ctx.getString(R.string.vox3_cancel_hover));
        cancel.setOnClickListener(v -> {
            end();
            changed.run();
        });
        actions.addView(cancel, ObjectDrawer.Kit.chipLp(ctx));
        TextView apply = ObjectDrawer.Kit.chip(ctx, ctx.getString(R.string.vox3_apply));
        apply.setTooltipText(ctx.getString(R.string.vox3_apply_hover));
        ObjectDrawer.Kit.setChipOn(apply, true);
        apply.setOnClickListener(v -> {
            end();
            onApply.run();
        });
        actions.addView(apply, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(ctx, 4);
        card.addView(actions, lp);
        return card;
    }

    /** The picked Rendering icon at work beside its words; still where the phone's animations are off. */
    @NonNull
    private static View renderingNote(@NonNull Context ctx) {
        boolean moves = android.animation.ValueAnimator.areAnimatorsEnabled();
        android.widget.ImageView at = art(ctx, moves ? com.fadcam.studiokit.R.drawable.ic_fx_rendering_anim : com.fadcam.studiokit.R.drawable.ic_fx_rendering);
        if (at.getDrawable() instanceof android.graphics.drawable.Animatable) ((android.graphics.drawable.Animatable) at.getDrawable()).start();
        LinearLayout row = new LinearLayout(ctx);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.addView(at);
        row.addView(note(ctx, ctx.getString(R.string.vox3_rendering)));
        return row;
    }

    /** One of the picked drawings at 20 dp in the drawer's quiet ink; the words beside it say what it is. */
    @NonNull
    private static android.widget.ImageView art(@NonNull Context ctx, int drawable) {
        android.widget.ImageView v = new android.widget.ImageView(ctx);
        v.setImageResource(drawable);
        v.setColorFilter(com.fadcam.ui.faditor.Studio.INK_DIM);
        v.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(ctx, 20), dp(ctx, 20));
        lp.setMarginStart(dp(ctx, 2));
        lp.setMarginEnd(dp(ctx, 8));
        v.setLayoutParams(lp);
        return v;
    }

    @NonNull
    private static TextView note(@NonNull Context ctx, @NonNull String s) {
        TextView t = SoundEffectsTab.cardNote(ctx, s);
        t.setPadding(dp(ctx, 2), dp(ctx, 6), 0, dp(ctx, 2));
        return t;
    }

    /** VOX-3d: "The whole clip (54 min) takes about 15 min." */
    @NonNull
    static String runTime(@NonNull Context ctx, long workMs, long clipMs) {
        return ctx.getString(R.string.vox3_run_time, span(ctx, clipMs), RunTime.minutes(workMs) == 0
                ? ctx.getString(R.string.vox3_under_minute) : ctx.getString(R.string.vox3_about, span(ctx, workMs)));
    }

    /** "45 s", "15 min", "1 h 10 min". */
    @NonNull
    static String span(@NonNull Context ctx, long ms) {
        int m = RunTime.minutes(ms);
        if (m == 0) return ctx.getString(R.string.vox3_seconds, Math.max(1, Math.round(ms / 1000f)));
        return m < 60 ? ctx.getString(R.string.vox3_minutes, m) : ctx.getString(R.string.vox3_hours, m / 60, m % 60);
    }

    /** "noise removal", "echo removal"...: what Before / After name. */
    @NonNull
    private static String what(@NonNull Context ctx, @NonNull String chain) {
        if (VoiceCleanChains.NOISE.equals(chain)) return ctx.getString(R.string.vox3_what_noise);
        if (VoiceCleanChains.WIND.equals(chain)) return ctx.getString(R.string.vox3_what_wind);
        if (VoiceCleanChains.ECHO.equals(chain)) return ctx.getString(R.string.vox3_what_echo);
        if (VoiceCleanChains.ROOM.equals(chain)) return ctx.getString(R.string.vox3_what_room);
        if (VoiceCleanChains.MIC.equals(chain)) return ctx.getString(R.string.vox3_what_mic);
        return ctx.getString(R.string.vox3_what_all);
    }

    private static int dp(@NonNull Context ctx, float v) {
        return Math.round(v * ctx.getResources().getDisplayMetrics().density);
    }
}
