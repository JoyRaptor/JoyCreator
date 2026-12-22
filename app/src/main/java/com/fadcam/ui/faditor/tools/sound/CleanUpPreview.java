package com.fadcam.ui.faditor.tools.sound;

import android.content.Context;
import android.media.MediaPlayer;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.FLog;
import com.fadcam.R;
import com.fadcam.ui.dialogkit.JoyToast;
import com.fadcam.ui.faditor.audio.BakedAudioCache;
import com.fadcam.ui.faditor.audio.VoiceCleanChains;
import com.fadcam.ui.faditor.model.AudioParams;
import com.fadcam.ui.faditor.tools.ObjectDrawer;

import java.io.File;

/**
 * VOX-3b: hear a voice clean-up before running it on the whole clip (owner, 12-21: he waited 15 minutes on a long clip
 * to find out). Tapping a clean-up renders about 5 s from the playhead through the same code as the full bake
 * ({@link BakedAudioCache#preview}), then loops it. One toggle switches Before / After at the same moment in the loop.
 * Tapping a clean-up again previews wherever the playhead is now. Cancel throws the preview away; Apply runs the full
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
    @Nullable private String error;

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
        CleanUpPreview p = current;
        if (p == null || !p.clipId.equals(clip.getId()) || !p.chain.equals(chain)) {
            end();
            p = new CleanUpPreview(clip.getId(), chain, name);
            current = p;
        } else {
            p.release();
        }
        final CleanUpPreview me = p;
        final int gen = ++me.generation;
        me.error = null;
        long in = t.bakeStartMs(), out = t.bakeEndMs();
        // the playhead's spot in the source, at the clip's own speed
        float speed = clip instanceof com.fadcam.ui.faditor.model.AudioClip
                ? ((com.fadcam.ui.faditor.model.AudioClip) clip).getSpeed()
                : clip instanceof com.fadcam.ui.faditor.model.Clip
                ? ((com.fadcam.ui.faditor.model.Clip) clip).getSpeedMultiplier() : 1f;
        long from = in + com.fadcam.ui.faditor.model.PreviewClock.mediaSpan(speed > 0 ? speed : 1f,
                Math.max(0, host.playheadMs() - clip.getOffsetMs()));
        from = Math.max(in, Math.min(from, Math.max(in, out - 1000)));
        BakedAudioCache.Request req = BakedAudioCache.preview(t.original(), from, out, chain);
        File dir = folder(ctx);
        Handler main = new Handler(Looper.getMainLooper());
        changed.run();
        host.cache().bakeAsync(dir, req, null, (result, err) -> main.post(() -> {
            if (current != me || me.generation != gen) {          // cancelled or replaced meanwhile
                if (result != null) deleteWithBefore(result.bakedFile);
                return;
            }
            if (result == null) {
                me.error = err != null ? err : "?";
                JoyToast.warn(ctx, ctx.getString(R.string.lane_b_audio_bake_failed, me.error),
                        android.widget.Toast.LENGTH_LONG).show();
                end();
                changed.run();
                return;
            }
            me.after = result.bakedFile;
            me.before = BakedAudioCache.previewBefore(result.bakedFile);
            me.play();   // lint: own clock (a 5 s clean-up preview loop, not the film's player)
            changed.run();
        }));
    }

    /** Throw the preview away: players stopped, files deleted. */
    static void end() {
        CleanUpPreview p = current;
        current = null;
        if (p != null) p.release();
    }

    boolean rendering() { return after == null && error == null; }

    private void play() {
        try {
            afterPlayer = loop(after, 1f);
            beforePlayer = loop(before, 0f);
            // started together so the toggle switches at the same moment in the loop
            afterPlayer.start();
            beforePlayer.start();
            hearAfter = true;
        } catch (Exception e) {
            FLog.w(TAG, "preview could not play: " + e);
            release();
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
        for (MediaPlayer mp : new MediaPlayer[]{afterPlayer, beforePlayer}) {
            if (mp == null) continue;
            try { mp.stop(); } catch (IllegalStateException ignored) { }
            mp.release();
        }
        afterPlayer = beforePlayer = null;
        if (after != null) deleteWithBefore(after);
        after = before = null;
    }

    private static void deleteWithBefore(@NonNull File f) {
        BakedAudioCache.previewBefore(f).delete();
        f.delete();
    }

    /** The app's cache folder for previews (Android may also clear it when space runs low). */
    @NonNull
    private static File folder(@NonNull Context ctx) {
        File d = new File(ctx.getCacheDir(), "voice-preview");
        d.mkdirs();
        return d;
    }

    /** The panel shown above the clean-up buttons while a preview is up. */
    @NonNull
    View panel(@NonNull Context ctx, @NonNull Runnable onApply, @NonNull Runnable changed) {
        LinearLayout card = SoundEffectsTab.cardFrame(ctx);   // the drawer's own card face
        card.setPadding(dp(ctx, 10), dp(ctx, 8), dp(ctx, 6), dp(ctx, 8));
        TextView title = new TextView(ctx);
        title.setText(ctx.getString(R.string.vox3_preview_title, name));
        title.setTextColor(0xFFE4E4E7);
        title.setTextSize(14);
        card.addView(title);
        if (rendering()) {
            LinearLayout row = new LinearLayout(ctx);
            row.setGravity(Gravity.CENTER_VERTICAL);
            ProgressBar ring = new ProgressBar(ctx, null, android.R.attr.progressBarStyleSmall);
            ring.setIndeterminate(true);
            row.addView(ring, new LinearLayout.LayoutParams(dp(ctx, 18), dp(ctx, 18)));
            TextView note = new TextView(ctx);
            note.setText(R.string.vox3_rendering);
            note.setTextColor(0xFFA1A1AA);
            note.setPadding(dp(ctx, 8), 0, 0, 0);
            row.addView(note);
            row.setPadding(0, dp(ctx, 8), 0, 0);
            card.addView(row);
        } else {
            String what = what(ctx, chain);
            LinearLayout ab = new LinearLayout(ctx);
            ab.setPadding(0, dp(ctx, 8), 0, 0);
            TextView beforeChip = ObjectDrawer.Kit.chip(ctx, ctx.getString(R.string.vox3_before, what));
            TextView afterChip = ObjectDrawer.Kit.chip(ctx, ctx.getString(R.string.vox3_after, what));
            beforeChip.setTooltipText(ctx.getString(R.string.vox3_before_hover));
            afterChip.setTooltipText(ctx.getString(R.string.vox3_after_hover));
            ObjectDrawer.Kit.setChipOn(beforeChip, !hearAfter);
            ObjectDrawer.Kit.setChipOn(afterChip, hearAfter);
            beforeChip.setOnClickListener(v -> {
                toggle(false);
                ObjectDrawer.Kit.setChipOn(beforeChip, true);
                ObjectDrawer.Kit.setChipOn(afterChip, false);
            });
            afterChip.setOnClickListener(v -> {
                toggle(true);
                ObjectDrawer.Kit.setChipOn(beforeChip, false);
                ObjectDrawer.Kit.setChipOn(afterChip, true);
            });
            ab.addView(beforeChip, ObjectDrawer.Kit.chipLp(ctx));
            ab.addView(afterChip, ObjectDrawer.Kit.chipLp(ctx));
            card.addView(ab);
            TextView hint = new TextView(ctx);
            hint.setText(R.string.vox3_hint);
            hint.setTextColor(0xFF71717A);
            hint.setTextSize(12);
            hint.setPadding(0, dp(ctx, 6), 0, 0);
            card.addView(hint);
        }
        LinearLayout actions = new LinearLayout(ctx);
        actions.setGravity(Gravity.END);
        actions.setPadding(0, dp(ctx, 8), 0, 0);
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
        actions.addView(apply, ObjectDrawer.Kit.chipLp(ctx));
        card.addView(actions);
        return card;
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
