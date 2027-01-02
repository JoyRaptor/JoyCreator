package com.fadcam.vislab.studio;

import android.content.Context;
import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.faditor.waveform.PcmSidecar;
import com.fadcam.vislab.audio.FeatureExtractor;
import com.fadcam.vislab.audio.Features;
import com.fadcam.vislab.audio.HitCounts;
import com.fadcam.vislab.audio.Land;
import com.fadcam.vislab.audio.SongMap;
import com.fadcam.vislab.audio.SpectrumAnalyzer;
import com.fadcam.vislab.gl.VisRenderer;

/**
 * What a VisLab look hears at a moment of a Studio clip: VisLab's own analysis (the one the room
 * and the browser pilot use) run over Studio's PCM copy of the source ({@link PcmSidecar}, 22050
 * Hz mono), on a fixed 60 Hz grid of SOURCE time. Playing or exporting, it steps forward a
 * frame or two at a time; after a jump (a scrub) it starts fresh 2.2 s before the new time and
 * replays up to it, which fills the 64-row history and settles the beat tracking. So a frame
 * looks the same in preview and in export. What only adds up from the sound's start (the bar, the travel) comes from
 * {@link HitCounts} for a look's clock (one with an {@code onReady}).
 *
 * <p>It also keeps what it heard on its last steps ({@link SoundPast}), for the ticks a look runs between two frames
 * and before a jump ({@link #reach}: after a jump the past is analysed too, once, and only for a look that asks).</p>
 *
 * <p>Not thread-safe: one clock per item on the {@link OffscreenGl} thread, or under
 * {@link StudioEars}' lock.</p>
 */
final class SoundClock implements VisRenderer.HitCounter, VisRenderer.TickSound, VisRenderer.LandSource,
        VisRenderer.SongSource {

    private static final int FFT = 2048;
    private static final double STEP = 1.0 / 60.0;
    private static final double PREROLL = 2.2;   // seconds replayed after a jump
    private static final double AHEAD = 0.5;     // further than this ahead = a jump

    private final Context app;
    private final Uri uri;
    private final SpectrumAnalyzer spectrum = new SpectrumAnalyzer(FFT);
    private final float[] mono = new float[FFT], wave = new float[FFT];
    @Nullable private PcmSidecar.Handle pcm;
    @Nullable private FeatureExtractor extractor;
    private boolean baking;
    private double at = Double.NaN;   // source seconds of the last analysed step
    private final Features last = new Features();
    private boolean heard;   // a sound has been reported once (StudioEars' log)
    private double now;      // the moment last asked for
    private final SoundPast past = new SoundPast();
    private float rate = 1f; // song seconds per second of the film

    /** Told (any thread) when a sound that was not there yet can be heard, and when all of it has been. */
    @Nullable private final Runnable onReady;
    /** The whole sound's running totals, once in use; never taken up in mid-play, where a look would leap. */
    @Nullable private HitCounts whole;
    private boolean askedWhole, tookUp;

    SoundClock(@NonNull Context context, @NonNull Uri uri) {
        this(context, uri, null);
    }

    SoundClock(@NonNull Context context, @NonNull Uri uri, @Nullable Runnable onReady) {
        this.onReady = onReady;
        this.app = context.getApplicationContext();
        this.uri = uri;
    }

    /** The features at source time {@code sourceSec}. Silence until Studio's PCM copy exists. */
    @NonNull
    Features at(double sourceSec) {
        boolean again = sourceSec == now;
        now = sourceSec;
        PcmSidecar.Handle h = handle();
        if (h == null) return last;
        boolean jump = false;
        if (extractor == null || Double.isNaN(at) || sourceSec < at || sourceSec - at > AHEAD) {
            extractor = new FeatureExtractor(PcmSidecar.RATE, FFT);
            at = Math.max(0, sourceSec - PREROLL) - STEP;
            past.clear();
            jump = true;
        }
        Features f = null;
        while (at + STEP <= sourceSec + 1e-9) {
            at += STEP;
            f = analyse(h, extractor, at);
            past.add(f);
        }
        if (jump) past.settle(1);
        // The extractor reuses one Features object: copy once, after the last step.
        if (f != null) f.copyTo(last);
        if (onReady != null && whole == null && (jump || again)) {
            whole = counts();
            tookUp = whole != null && !jump;
            if (whole == null && !askedWhole) {
                askedWhole = true;
                SoundHits.whenKnown(uri, onReady);
            }
        }
        if (whole != null) whole.place(last, sourceSec);
        return last;
    }

    /** True once, when a moment drawn before now has the whole sound's totals: draw it afresh. */
    boolean tookUpTotals() {
        boolean t = tookUp;
        tookUp = false;
        return t;
    }

    void setRate(float songSecondsPerSecond) {
        rate = songSecondsPerSecond > 0 ? songSecondsPerSecond : 1f;
    }

    @Override
    public boolean reach(int ticks) {
        PcmSidecar.Handle h = handle();
        if (h == null || extractor == null) return false;
        int need = Math.min(SoundPast.STEPS - 1, (int) Math.ceil(ticks * (double) rate));
        if (past.settled() > need) return true;
        // After a jump: hear the stretch before it, from 2.2 s earlier, on the same steps as the jump's own.
        int lead = (int) Math.round(PREROLL / STEP);
        int steps = (int) Math.min(need + lead, Math.max(0, Math.floor(at / STEP + 1e-6)));
        FeatureExtractor ex = new FeatureExtractor(PcmSidecar.RATE, FFT);
        past.clear();
        for (int i = steps; i >= 0; i--) past.add(analyse(h, ex, at - i * STEP));
        past.endAt(last.bassAcc, last.levelAcc);
        past.settle(steps < need + lead ? SoundPast.STEPS : need + 1);   // from the song's start: silence before it
        return true;
    }

    @Override
    public void at(int ticksBack, @NonNull Features out) {
        past.at((int) Math.round(ticksBack * (double) rate), out);
        if (whole != null) whole.place(out, now - ticksBack * STEP * rate);
    }

    /** The land the whole sound has made by now; until all of it is heard, the look goes by what it hears. */
    @Override
    public boolean land(@NonNull Land out, double lookSeconds) {
        if (whole == null) return false;
        whole.land(out, now, rate);
        return true;
    }

    /** The whole sound's map, in use at the same moments as its land. */
    @Nullable
    @Override
    public SongMap map() {
        return whole != null ? whole.map() : null;
    }

    @Override
    public double seconds(double lookSeconds) {
        return now;
    }

    /** The source's sound can be read (until then {@link #at} is silence). */
    boolean listening() {
        return handle() != null;
    }

    @Override
    public long beats() {
        HitCounts h = counts();
        return h != null ? h.beatsAt(now) : -1;
    }

    @Override
    public long kicks() {
        HitCounts h = counts();
        return h != null ? h.kicksAt(now) : -1;
    }

    @Nullable
    private HitCounts counts() {
        return handle() != null ? SoundHits.of(app, uri) : null;
    }

    /** True the first time this clock hears anything ({@code level} above silence), once. */
    boolean firstSound(float level) {
        if (heard || level <= 0f) return false;
        heard = true;
        return true;
    }

    @NonNull
    private Features analyse(@NonNull PcmSidecar.Handle h, @NonNull FeatureExtractor ex, double t) {
        int end = (int) Math.round(t * PcmSidecar.RATE);
        int start = end - FFT;
        for (int i = 0; i < FFT; i++) {
            int s = start + i;
            mono[i] = s >= 0 && s < h.frames ? h.frameAt(s) : 0f;
            wave[i] = mono[i];   // the spectrum may window its input in place
        }
        float[] db = spectrum.analyze(mono);
        return ex.update(db, wave, null, STEP);
    }

    @Nullable
    private PcmSidecar.Handle handle() {
        if (pcm != null) return pcm;
        if (PcmSidecar.isBaked(app, uri)) {
            pcm = PcmSidecar.open(app, uri);
            if (pcm == null) com.fadcam.FLog.w("StudioEars", "sound copy exists but would not open");
            return pcm;
        }
        if (!baking) {
            baking = true;
            PcmSidecar.bakeAsync(app, uri, new PcmSidecar.BakeCallback() {
                @Override public void onBaked(@NonNull java.io.File file) {
                    if (onReady != null) onReady.run();   // opened on next use
                }
                @Override public void onFailed(@NonNull String message) { /* stays silent */ }
            });
        }
        return null;
    }
}
