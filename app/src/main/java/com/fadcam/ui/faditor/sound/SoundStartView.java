package com.fadcam.ui.faditor.sound;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;

import com.fadcam.R;
import com.fadcam.ui.faditor.SheetKit;
import com.fadcam.ui.faditor.Studio;
import com.fadcam.ui.type.Type;

import java.util.Locale;

/**
 * Starting from sound (W1-P014): one big Record, or bring in a sound, where the picture would be. While it records, the
 * same button stops it and the time and the loudness show that it hears.
 */
@SuppressLint("ViewConstructor")
public final class SoundStartView extends LinearLayout {

    public interface Host {
        void record();
        void stopRecording();
        void openSound();
        boolean recording();
        long recordedMs();
        /** 0 to 1. */
        float level();
    }

    private final Host host;
    private final Rec rec;
    private final TextView time;
    private final TextView open;
    private final Runnable tick = this::tick;

    public SoundStartView(@NonNull Context c, @NonNull Host host) {
        super(c);
        this.host = host;
        setOrientation(VERTICAL);
        setGravity(Gravity.CENTER);
        setBackgroundColor(Studio.SURFACE);
        setClickable(true);
        time = new TextView(c);
        time.setTextColor(Studio.INK);
        time.setTextSize(28);
        time.setGravity(Gravity.CENTER);
        time.setFontFeatureSettings("tnum");
        Type.display(time, Type.BOLD);
        addView(time, new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        rec = new Rec(c);
        LayoutParams lp = new LayoutParams(SheetKit.dp(c, 168), SheetKit.dp(c, 168));
        addView(rec, lp);
        open = SheetKit.pillButton(c, c.getString(R.string.sound_start_open), false, v -> host.openSound());
        open.setMinHeight(SheetKit.dp(c, 48));
        LayoutParams ol = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ol.gravity = Gravity.CENTER_HORIZONTAL;
        addView(open, ol);
        refresh();
    }

    /** Reads again whether it is recording. */
    public void refresh() {
        boolean on = host.recording();
        time.setVisibility(on ? VISIBLE : GONE);
        open.setVisibility(on ? GONE : VISIBLE);
        SheetKit.label(rec, getContext().getString(on ? R.string.sound_start_stop : R.string.sound_start_record));
        rec.invalidate();
        removeCallbacks(tick);
        if (on) tick();
    }

    private void tick() {
        if (!host.recording()) { refresh(); return; }
        long s = host.recordedMs() / 1000;
        time.setText(s >= 3600 ? String.format(Locale.US, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60)
                : String.format(Locale.US, "%d:%02d", s / 60, s % 60));
        rec.hear(host.level());
        postDelayed(tick, 33);
    }

    @Override
    protected void onDetachedFromWindow() {
        removeCallbacks(tick);
        super.onDetachedFromWindow();
    }

    /** The round button. A ring around it swells with the voice. */
    private final class Rec extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG), t = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        private float shown;

        Rec(@NonNull Context c) {
            super(c);
            setFocusable(true);
            t.setTypeface(Type.body(c, Type.BOLD));
            t.setTextAlign(Paint.Align.CENTER);
            t.setTextSize(19 * c.getResources().getDisplayMetrics().scaledDensity);
            t.setColor(0xFFFFFFFF);
            setOnClickListener(v -> { if (host.recording()) host.stopRecording(); else host.record(); });
            SheetKit.press(this);
        }

        void hear(float level) {
            float to = (float) Math.sqrt(Math.max(0f, Math.min(1f, level * 3f)));   // speech is far under full loudness
            shown = to > shown ? to : shown * 0.86f + to * 0.14f;
            invalidate();
        }

        @Override
        protected void onDraw(@NonNull Canvas c) {
            float x = getWidth() / 2f, y = getHeight() / 2f, d = getResources().getDisplayMetrics().density, big = 60 * d;
            boolean on = host.recording();
            if (on) {
                p.setColor(Studio.alpha(Studio.ROOM_CAPTURE, 0x4D));
                c.drawCircle(x, y, big + 3 * d + shown * 19 * d, p);
            }
            p.setColor(Studio.ROOM_CAPTURE);
            c.drawCircle(x, y, big, p);
            if (on) {
                p.setColor(0xFFFFFFFF);
                r.set(x - 16 * d, y - 16 * d, x + 16 * d, y + 16 * d);
                c.drawRoundRect(r, 6 * d, 6 * d, p);
            } else {
                c.drawText(getContext().getString(R.string.sound_start_record), x, y - (t.ascent() + t.descent()) / 2f, t);
            }
        }
    }
}
