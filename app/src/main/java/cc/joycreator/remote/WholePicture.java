package cc.joycreator.remote;

import android.media.MediaCodec;
import android.os.Bundle;

import com.fadcam.FLog;
import com.fadcam.streaming.RemoteStreamManager;

/** The recorders' one line for Remote: a browser that joins in the middle of a take needs a whole picture to begin with. */
public final class WholePicture {

    private WholePicture() {}

    /** Called for every encoded picture. Does nothing unless a browser is waiting, and never harms the take. */
    public static void serve(MediaCodec encoder) {
        try {
            if (encoder == null || !RemoteStreamManager.getInstance().takeWholePictureAsk()) return;
            Bundle ask = new Bundle();
            ask.putInt(MediaCodec.PARAMETER_KEY_REQUEST_SYNC_FRAME, 0);
            encoder.setParameters(ask);
        } catch (RuntimeException e) {
            FLog.w("WholePicture", "The encoder would not give a whole picture: " + e);
        }
    }
}
