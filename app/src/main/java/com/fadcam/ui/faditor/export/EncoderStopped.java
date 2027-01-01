package com.fadcam.ui.faditor.export;

import androidx.annotation.Nullable;
import androidx.annotation.OptIn;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.transformer.ExportException;

/** STU-exportretry: the one fault an export is tried again for: the phone's VIDEO encoder stopped while it was running. */
@OptIn(markerClass = UnstableApi.class)
final class EncoderStopped {
    private EncoderStopped() { }

    /** A long film's part wraps the fault, so the causes are walked. A format the phone cannot encode has another code. */
    static boolean in(@Nullable Throwable error) {
        if (ExportSpace.NoRoom.in(error) != null) return false;
        Throwable t = error;
        for (int i = 0; t != null && i < 12; i++, t = t.getCause()) {
            if (!(t instanceof ExportException)) continue;
            ExportException e = (ExportException) t;
            if (e.errorCode == ExportException.ERROR_CODE_ENCODING_FAILED
                    && e.codecInfo != null && e.codecInfo.isVideo && !e.codecInfo.isDecoder) return true;
        }
        return false;
    }
}
