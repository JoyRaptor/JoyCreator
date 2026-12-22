package com.fadcam.debug;

import android.app.Activity;
import android.graphics.Color;
import android.os.Bundle;
import android.os.Handler;
import android.os.HandlerThread;
import android.util.Log;
import android.view.FrameMetrics;
import android.view.Gravity;
import android.view.Window;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.fadcam.ui.faditor.Studio;
import com.fadcam.ui.faditor.rendering.RenderingFilmView;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * DEBUG ONLY. The Rendering animation ({@link RenderingFilmView}) on a black screen with a stand-in percentage,
 * so it can be watched and its cost read without starting an export:
 * <pre>adb shell am start -n com.fadcam.beta/com.fadcam.debug.RenderingLookActivity [--ei dp 200] [--ei fps 20] [--ei secs 12] [--ez force true]</pre>
 * After {@code secs} seconds it logs to {@code RenderingLook}: whether it moved, frames drawn, the view's own
 * recording time per frame, and Android's frame metrics (draw + sync + command) for the whole window.
 */
public final class RenderingLookActivity extends Activity {

    private static final String TAG = "RenderingLook";
    private final List<double[]> frames = new ArrayList<>();
    private HandlerThread metricsThread;
    private Window.OnFrameMetricsAvailableListener listener;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        float d = getResources().getDisplayMetrics().density;
        int dp = getIntent().getIntExtra("dp", 200);
        int fps = getIntent().getIntExtra("fps", 20);
        int secs = getIntent().getIntExtra("secs", 12);

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER);
        col.setBackgroundColor(Color.BLACK);
        RenderingFilmView film = new RenderingFilmView(this);
        film.setFramesPerSecond(fps);
        film.setMoveEvenWhenAnimationsOff(getIntent().getBooleanExtra("force", false));   // the test phone has them off
        col.addView(film, new LinearLayout.LayoutParams(Math.round(dp * d), LinearLayout.LayoutParams.WRAP_CONTENT));
        TextView percent = new TextView(this);
        percent.setText("42%");
        percent.setTextSize(40);
        percent.setTextColor(Studio.INK);
        percent.setGravity(Gravity.CENTER);
        col.addView(percent);
        setContentView(col);

        metricsThread = new HandlerThread("rendering-look-metrics");
        metricsThread.start();
        listener = (window, m, dropped) -> {
            double work = (m.getMetric(FrameMetrics.DRAW_DURATION) + m.getMetric(FrameMetrics.SYNC_DURATION)
                    + m.getMetric(FrameMetrics.COMMAND_ISSUE_DURATION)) / 1e6;
            double total = m.getMetric(FrameMetrics.TOTAL_DURATION) / 1e6;
            synchronized (frames) { frames.add(new double[] {work, total}); }
        };
        getWindow().addOnFrameMetricsAvailableListener(listener, new Handler(metricsThread.getLooper()));

        col.postDelayed(() -> {
            long[] own = film.drawStats();
            double[][] f;
            synchronized (frames) { f = frames.toArray(new double[0][]); }
            int skip = Math.min(10, f.length);                       // the first frames are the screen opening
            double[] work = new double[f.length - skip], total = new double[f.length - skip];
            for (int i = skip; i < f.length; i++) { work[i - skip] = f[i][0]; total[i - skip] = f[i][1]; }
            Log.w(TAG, String.format(Locale.ROOT,
                    "LOOK moving=%s size=%dx%dpx (%ddp) fps_asked=%d secs=%d view_frames=%d view_record_ms_avg=%.3f",
                    film.isMoving(), film.getWidth(), film.getHeight(), dp, fps, secs, own[0],
                    own[0] == 0 ? 0.0 : own[1] / 1e6 / own[0]));
            Log.w(TAG, String.format(Locale.ROOT,
                    "LOOK window_frames=%d (%.1f a second) work(draw+sync+command) median=%.2fms p95=%.2fms max=%.2fms total median=%.2fms",
                    work.length, work.length / (double) secs, at(work, 0.5), at(work, 0.95), at(work, 1.0), at(total, 0.5)));
        }, secs * 1000L);
    }

    private static double at(double[] a, double share) {
        if (a.length == 0) return 0;
        double[] s = a.clone();
        Arrays.sort(s);
        return s[Math.min(s.length - 1, (int) (s.length * share))];
    }

    @Override
    protected void onDestroy() {
        if (listener != null) getWindow().removeOnFrameMetricsAvailableListener(listener);
        if (metricsThread != null) metricsThread.quitSafely();
        super.onDestroy();
    }
}
