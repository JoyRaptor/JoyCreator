package com.fadcam.ui.capture.voice;

import android.content.Context;
import android.view.View;

import com.fadcam.FLog;
import com.fadcam.vislab.audio.LiveAnalyzer;
import com.fadcam.vislab.audio.PcmRing;
import com.fadcam.vislab.model.VisScene;
import com.fadcam.vislab.room.VisLabSession;
import com.fadcam.vislab.view.VisTextureView;

/**
 * A VisLab look, hosted as the floating VisLab window does it ({@code VisOverlayService}): a
 * {@link VisTextureView} drawing the look, a {@link LiveAnalyzer} turning sound into what the
 * look reacts to. The sound is the recorder's own: its samples go into the ring here, so the
 * microphone is never opened twice.
 */
final class VoiceVisLabLook implements VoiceLookSurface {
    private static final String TAG = "VoiceVisLabLook";

    private final VisTextureView view;
    private final PcmRing ring = new PcmRing(96000, 44100);
    private final LiveAnalyzer analyzer = new LiveAnalyzer(ring);
    private final String lookId;
    private boolean released;

    VoiceVisLabLook(Context c, String lookId) {
        this.lookId = lookId;
        ring.setFormat(44100, false);
        view = new VisTextureView(c);
        view.setFeatureSource(dt -> analyzer.step(dt));
        VisLabSession s = VisLabSession.get(c);
        show(s);
        if (!s.isLoaded()) s.whenLoaded(() -> { if (!released) show(s); });   // the person's own looks, once read
    }

    private void show(VisLabSession s) {
        String json = s.lookJson(lookId);
        if (json == null) return;
        try {
            view.setScene(VisScene.parse(json));
            view.renderer().setBrandPalette(s.brand());
        } catch (RuntimeException e) {
            FLog.e(TAG, "look would not open: " + lookId, e);
        }
    }

    @Override public View view() { return view; }

    @Override
    public void onPcm(short[] samples, int count, int rate) {
        if (rate != ring.sampleRate()) ring.setFormat(rate, false);
        ring.write16(samples, 0, count, 1);
    }

    @Override public void setRunning(boolean on) { view.setPaused(!on); }

    @Override
    public void release() {
        released = true;
        view.setPaused(true);   // its GL thread ends when the view leaves the window
    }
}
