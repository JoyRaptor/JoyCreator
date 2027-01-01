package com.fadcam.ui.faditor.export;

import com.fadcam.ui.faditor.motion.MotionShutter;

import android.app.Activity;
import android.content.Intent;
import android.content.Context;
import android.os.Build;
import android.os.Bundle;

import com.fadcam.FLog;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.project.ProjectStorage;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;

/**
 * DEBUG BUILDS ONLY: start an export of a saved project from adb, exactly as the editor's
 * Export button does (a snapshot file handed to {@link ExportService}), so an agent can prove
 * an export fix on the device without JoyRaptor tapping through it again ("I am so sick and
 * tired of doing the same export testing", 2026-09-23). Extras:
 * {@code project_id} (required), {@code range_start_ms}/{@code range_end_ms} (optional range
 * export), {@code audio_only} (optional), {@code keep_awake} (default true: stay open, dimmed,
 * holding the screen on until the export ends - the editor's "Keep screen on" box; with the
 * screen off Samsung moves the export to the little cores and it runs ~4x slower). Progress
 * and results land in the export trace and the usual notifications. The editor's slide
 * pre-pass is not run here.
 */
public class ExportDebugActivity extends Activity {

    private static final String TAG = "ExportDebug";

    private final android.os.Handler handler = new android.os.Handler(android.os.Looper.getMainLooper());
    private long startedAt;
    private com.fadcam.ui.faditor.rendering.RenderingFilmView film;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        boolean started = false;
        try {
            started = start(getIntent());
        } catch (Exception e) {
            FLog.e(TAG, "debug export failed to start", e);
        }
        if (!started || !getIntent().getBooleanExtra("keep_awake", true)) {
            finish();
            return;
        }
        getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        android.view.WindowManager.LayoutParams lp = getWindow().getAttributes();
        lp.screenBrightness = 0.02f;
        getWindow().setAttributes(lp);
        android.widget.TextView tv = new android.widget.TextView(this);
        tv.setText("Debug export running - screen held on until it ends");
        tv.setTextColor(0xFF888888);
        tv.setBackgroundColor(0xFF000000);
        tv.setGravity(android.view.Gravity.CENTER);
        if (getIntent().getBooleanExtra("film", false)) {
            // VOX-3f cost check: the Rendering animation moving in front of this export (the same export without
            // the extra is the other half of the pair). Moves even with the phone's animations off, to be measured.
            film = new com.fadcam.ui.faditor.rendering.RenderingFilmView(this);
            film.setMoveEvenWhenAnimationsOff(true);
            film.setFramesPerSecond(getIntent().getIntExtra("film_fps", 20));
            android.widget.FrameLayout box = new android.widget.FrameLayout(this);
            box.setBackgroundColor(0xFF000000);
            int w = Math.round(getIntent().getIntExtra("film_dp", 200) * getResources().getDisplayMetrics().density);
            box.addView(film, new android.widget.FrameLayout.LayoutParams(w,
                    android.view.ViewGroup.LayoutParams.WRAP_CONTENT, android.view.Gravity.CENTER));
            setContentView(box);
        } else {
            setContentView(tv);
        }
        startedAt = System.currentTimeMillis();
        handler.postDelayed(this::checkDone, 15_000L);
    }

    /** Close once the export's ongoing notification is gone (done, failed or cancelled). */
    private void checkDone() {
        if (isFinishing()) return;
        if (!ExportService.isRunning(this) && System.currentTimeMillis() - startedAt > 15_000L) {
            if (film != null) {
                long[] drawn = film.drawStats();
                FLog.i(TAG, "film frames=" + drawn[0] + " record_ms_avg="
                        + (drawn[0] == 0 ? 0 : drawn[1] / 1e6 / drawn[0]) + " moving=" + film.isMoving());
            }
            FLog.i(TAG, "export no longer running - releasing the screen");
            finish();
            return;
        }
        handler.postDelayed(this::checkDone, 5_000L);
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    private boolean start(Intent in) throws Exception {
        if (in.getBooleanExtra("motion_spine_fixture", false)) {
            boolean enabled = in.getBooleanExtra("motion_enabled", true);
            boolean animated = in.getBooleanExtra("motion_animated", true);
            boolean transparentArt = in.getBooleanExtra("motion_transparent_art", false);
            boolean doubleSpeed = !transparentArt && in.getBooleanExtra("motion_double_speed", false);
            String presetName = in.getStringExtra("motion_preset");
            var preset = presetName == null ? MotionShutter.Preset.NATURAL
                    : MotionShutter.Preset.valueOf(presetName);
            var controls = new MotionShutter.Controls(
                    preset.angle, preset.timing, 0, in.getIntExtra("motion_mix", 100));
            FaditorProject fixture = MotionRouteFixture.createSpine(
                    this, enabled, animated, transparentArt, doubleSpeed, controls,
                    in.getBooleanExtra("motion_master_off", false));
            in.putExtra("project_id", fixture.getId());
            FLog.i(TAG, "C2 spine fixture enabled=" + enabled + " animated=" + animated
                    + " art=" + transparentArt + " doubleSpeed=" + doubleSpeed);
        }
        if (in.getBooleanExtra("motion_lane_fixture", false)) {
            String variant = in.getStringExtra("motion_lane_variant");
            FaditorProject fixture = MotionRouteFixture.createLanePicture(this,
                    in.getBooleanExtra("motion_lane_adjustment_above", true),
                    in.getBooleanExtra("motion_lane_include_pip", false),
                    in.getBooleanExtra("motion_lane_include_title", false),
                    in.getBooleanExtra("motion_lane_include_sprite", false),
                    in.getBooleanExtra("motion_lane_enable_adjustment", true),
                    in.getBooleanExtra("motion_lane_true_order", false),
                    variant == null ? "base" : variant);
            in.putExtra("project_id", fixture.getId());
        }
        if (in.getBooleanExtra("motion_picture_fixture", false)) {
            boolean enabled = in.getBooleanExtra("motion_enabled", true);
            FaditorProject fixture = MotionRouteFixture.createPicture(this, enabled);
            in.putExtra("project_id", fixture.getId());
            FLog.i(TAG, "C2 picture fixture enabled=" + enabled);
        }
        if (in.getBooleanExtra("motion_sprite_fixture", false)) {
            boolean enabled = in.getBooleanExtra("motion_enabled", true);
            FaditorProject fixture = MotionRouteFixture.createSprite(
                    this, enabled, in.getBooleanExtra("motion_master_off", false));
            in.putExtra("project_id", fixture.getId());
            FLog.i(TAG, "C2 sprite fixture enabled=" + enabled);
        }
        if (in.getBooleanExtra("motion_title_fixture", false)) {
            boolean enabled = in.getBooleanExtra("motion_enabled", true);
            FaditorProject fixture = MotionRouteFixture.createTitle(this, enabled);
            in.putExtra("project_id", fixture.getId());
            FLog.i(TAG, "C2 title fixture enabled=" + enabled);
        }
        if (in.getBooleanExtra("motion_pip_fixture", false)) {
            boolean enabled = in.getBooleanExtra("motion_enabled", true);
            FaditorProject fixture = MotionRouteFixture.createPip(this, enabled);
            in.putExtra("project_id", fixture.getId());
            FLog.i(TAG, "C2 pip fixture enabled=" + enabled);
        }
        if (in.getBooleanExtra("txt_transfer_fixture", false)) {
            FaditorProject fixture = TitleTransferFixture.create(this, in.getBooleanExtra("txt_transfer_cut", false));
            in.putExtra("project_id", fixture.getId());
            FLog.i(TAG, "TXT-TRANSFER title fixture project_id=" + fixture.getId());
        }
        if (in.getBooleanExtra("motion_route_fixture", false)) {
            FaditorProject fixture = MotionRouteFixture.create(this);
            in.putExtra("project_id", fixture.getId());
            FLog.i(TAG, "C1 route fixture project_id=" + fixture.getId());
        }
        if (in.getBooleanExtra("prv_look_fixture", false)) {
            FaditorProject fixture = MotionRouteFixture.createPreviewLook(this);
            in.putExtra("project_id", fixture.getId());
            FLog.i(TAG, "PRV-a preview fixture project_id=" + fixture.getId());
        }
        if (in.getBooleanExtra("fixture_only", false)) {
            // Open the saved fixture in Studio instead of exporting it (PRV-a pictures).
            String pid = in.getStringExtra("project_id");
            if (pid == null) { FLog.w(TAG, "fixture_only: no fixture made"); return false; }
            Intent ed = new Intent(this, com.fadcam.ui.faditor.FaditorEditorActivity.class);
            ed.putExtra(com.fadcam.ui.faditor.FaditorEditorActivity.EXTRA_PROJECT_ID, pid);
            ed.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(ed);
            FLog.i(TAG, "fixture_only: opened " + pid + " in Studio");
            return false;
        }
        String id = in.getStringExtra("project_id");
        if (id == null) {
            FLog.w(TAG, "no project_id extra");
            return false;
        }
        if (in.getBooleanExtra("open_preview", false)) {
            Intent preview = new Intent(this, com.fadcam.ui.faditor.FaditorEditorActivity.class);
            preview.putExtra(com.fadcam.ui.faditor.FaditorEditorActivity.EXTRA_PROJECT_ID, id);
            if (in.getBooleanExtra("motion_lane_project_order", false)) {
                FaditorProject saved = new ProjectStorage(this).load(id);
                if (saved == null) return false;
                preview.putExtra(com.fadcam.ui.faditor.compositor.FxLivePreviewController.EXTRA_DEBUG_LANE_ORDER,
                        saved.isTrueLayerOrder() ? "true" : "legacy");
                preview.putExtra("studio_debug_motion_readback_us",
                        in.getLongExtra("motion_preview_readback_us", -1L));
            }
            if (in.getBooleanExtra("motion_spine_fixture", false)
                    || in.getBooleanExtra("motion_picture_fixture", false)
                    || in.getBooleanExtra("motion_sprite_fixture", false)
                    || in.getBooleanExtra("motion_title_fixture", false)
                    || in.getBooleanExtra("motion_pip_fixture", false)) {
                preview.putExtra("studio_debug_motion_readback_us",
                        in.getLongExtra("motion_preview_readback_us", -1L));
            }
            if (in.hasExtra("fx_size_pair_delay_ms")) {   // STU-6a r3 size-pair check
                preview.putExtra("studio_debug_fx_size_pair_delay_ms",
                        in.getLongExtra("fx_size_pair_delay_ms", -1L));
            }
            if (in.getBooleanExtra("motion_preview_timing", false)) {
                preview.putExtra("studio_debug_motion_preview_timing", true);
            }
            startActivity(preview);
            return false;
        }
        ProjectStorage storage = new ProjectStorage(this);
        FaditorProject project = storage.load(id);
        if (project == null) {
            FLog.w(TAG, "no project " + id);
            return false;
        }
        if (in.getBooleanExtra("motion_spine_fixture", false)) {
            FLog.i(TAG, "C2 stored shutter " + project.getTimeline().getClip(0).getRigidMotionShutter()
                    + " master=" + project.isMotionBlurEnabled());
        }
        long inspectMs = in.getLongExtra("motion_inspect_ms", -1L);
        if (inspectMs >= 0) {
            Context app = getApplicationContext();
            new Thread(() -> {
                android.graphics.Bitmap frame = ComposedFrame.render(app, project, inspectMs);
                if (frame == null) {
                    FLog.e(TAG, "C2 Inspect Frame returned no bitmap");
                    return;
                }
                File png = new File(app.getCacheDir(), "motion_inspect_" + project.getId() + ".png");
                try (FileOutputStream out = new FileOutputStream(png)) {
                    if (!frame.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out)) {
                        throw new java.io.IOException("Could not encode inspected frame");
                    }
                    FLog.i(TAG, "C2 inspect frame=" + png.getName() + " at " + inspectMs + "ms");
                } catch (Exception e) {
                    FLog.e(TAG, "C2 Inspect Frame fixture could not save", e);
                } finally {
                    frame.recycle();
                }
            }, "motion-inspect-fixture").start();
            return false;
        }
        File dir = new File(getFilesDir(), "faditor");
        //noinspection ResultOfMethodCallIgnored
        dir.mkdirs();
        File snap = new File(dir, "export_snapshot_" + System.currentTimeMillis() + ".json");
        try (FileOutputStream fos = new FileOutputStream(snap)) {
            fos.write(storage.toJson(project).getBytes(StandardCharsets.UTF_8));
        }
        if (in.getBooleanExtra("spoil_snapshot", false)) {
            // STU-8j check (debug builds only): the export process gets a snapshot it cannot read. Only this
            // throwaway copy is spoiled (cut off half way, as a full disk would leave it); the project is untouched.
            String whole = storage.toJson(project);
            try (FileOutputStream fos = new FileOutputStream(snap)) {
                fos.write(whole.substring(0, whole.length() / 2).getBytes(StandardCharsets.UTF_8));
            }
        }
        Intent si = new Intent(this, ExportService.class);
        si.setAction(ExportService.ACTION_START_EXPORT);
        si.putExtra(ExportService.EXTRA_PROJECT_SNAPSHOT_PATH, snap.getAbsolutePath());
        // W1-P014: send just the sound, as SoundFile names it: m4a, mp3-podcast, wav ...
        si.putExtra(ExportService.EXTRA_AUDIO_ONLY, in.getBooleanExtra("audio_only", false) || in.hasExtra("sound_file"));
        si.putExtra(ExportService.EXTRA_SOUND_FILE, in.getStringExtra("sound_file"));
        // STU-5e: copy_after = the route before it (temporary folder, then a copy), for a before/after timing
        si.putExtra(ExportService.EXTRA_DEBUG_COPY_AFTER, in.getBooleanExtra("copy_after", false));
        // STU-5e: enc_perf = "rate,priority" for the video encoder ("x" leaves one unset), for an A/B timing
        si.putExtra(ExportService.EXTRA_DEBUG_ENC_PERF, in.getStringExtra("enc_perf"));
        // STU-5e: dec_rate = "on"/"off" asks the video decoders for an operating rate (absent = the default)
        si.putExtra(ExportService.EXTRA_DEBUG_DEC_RATE, in.getStringExtra("dec_rate"));
        // STU-exportretry: the video encoder stops at this picture, in both tries or (encoder_fails_once) in the first only
        if (in.hasExtra("encoder_fails")) si.putExtra(ExportService.EXTRA_DEBUG_ENCODER_FAILS, in.getIntExtra("encoder_fails", 0));
        if (in.getBooleanExtra("encoder_fails_once", false)) si.putExtra(ExportService.EXTRA_DEBUG_ENCODER_FAILS_ONCE, true);
        // for a film made in parts: part_ms = their length, encoder_fails_parts = "0:1,2:9@80" (StoppingEncoder.ask)
        if (in.hasExtra("encoder_fails_parts")) si.putExtra(ExportService.EXTRA_DEBUG_ENCODER_FAILS_PARTS, in.getStringExtra("encoder_fails_parts"));
        if (in.hasExtra("part_ms")) si.putExtra(ExportService.EXTRA_DEBUG_PART_MS, in.getLongExtra("part_ms", 0L));
        si.putExtra(ExportService.EXTRA_DEBUG_LANE_COMPOSITOR,
                in.getBooleanExtra("motion_lane_compositor", false));
        si.putExtra(ExportService.EXTRA_DEBUG_PROJECT_LANE_ORDER,
                in.getBooleanExtra("motion_lane_project_order", false));
        long[] laneSamples = in.getLongArrayExtra("motion_lane_sample_us");
        if (laneSamples != null) si.putExtra(ExportService.EXTRA_DEBUG_LANE_SAMPLE_US, laneSamples);
        long a = in.getLongExtra("range_start_ms", -1L);
        long b = in.getLongExtra("range_end_ms", -1L);
        if (a >= 0 && b > a) {
            si.putExtra(ExportService.EXTRA_RANGE_START_MS, a);
            si.putExtra(ExportService.EXTRA_RANGE_END_MS, b);
        }
        si.putExtra("extra_loudness_target", getSharedPreferences("faditor_export",
                MODE_PRIVATE).getString("pending_loudness_target", "OFF"));
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(si);
        } else {
            startService(si);
        }
        FLog.i(TAG, "debug export started for " + id + (a >= 0 && b > a
                ? " range " + a + ".." + b : ""));
        return true;
    }
}
