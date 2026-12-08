package com.fadcam.ui.faditor.audio;

import android.os.CancellationSignal;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;

/**
 * Desktop stand-in for the app's native speech cleaner: desktop FFmpeg's arnndn with the same model and
 * mix. On a PC arnndn is correct (the app's native code matches it to 5e-7 on the Note 9), so the
 * harness keeps exercising the real two-pass render and cache logic without the Android library.
 */
final class StudioVoiceDenoiser {
    static final int FRAME = 480;
    interface Progress { void at(long framesDone, long framesTotal); }

    static void processFile(File raw, int channels, File model, float mix, CancellationSignal cancel,
                            Progress progress) throws IOException {
        File out = new File(raw.getPath() + ".clean");
        String m = model.getPath().replace('\\', '/').replace(":", "\\\\:");
        try {
            Process p = new ProcessBuilder("ffmpeg", "-v", "error", "-y", "-f", "f32le", "-ar", "48000",
                    "-ac", Integer.toString(channels), "-i", raw.getPath(), "-af",
                    "arnndn=m=" + m + ":mix=" + mix, "-f", "f32le", out.getPath()).inheritIO().start();
            if (p.waitFor() != 0) throw new IOException("desktop arnndn failed");
        } catch (InterruptedException e) {
            throw new IOException(e);
        }
        Files.move(out.toPath(), raw.toPath(), StandardCopyOption.REPLACE_EXISTING);
        if (progress != null) progress.at(1, 1);
    }

    private StudioVoiceDenoiser() {}
}
