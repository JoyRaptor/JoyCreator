package com.fadcam.ui.faditor.export;

import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaCodecList;
import android.media.MediaFormat;

import com.fadcam.FLog;

/**
 * Can this phone write 5.1 AAC (W1-P019)? Asked twice:
 * <ul>
 *   <li>{@link #encoderListsSixChannels()} - the export sheet hides the "5.1 surround sound" tick
 *       box when no AAC encoder lists six input channels (no dead control);</li>
 *   <li>{@link #encoderConfiguresSixChannels()} - right before an export in 5.1, a real AAC
 *       encoder is configured for 6 channels at 48 kHz and released. If that fails the export
 *       runs in stereo and finishes, instead of failing at the encoder half-way.</li>
 * </ul>
 * Only Android's own software encoders count: {@link SurroundUpmix} writes the channel order
 * they read, and a vendor's encoder may read another. Such a phone exports stereo.
 *
 * Both answers are the device's, so each is worked out once per process.
 */
public final class SurroundSupport {

    private static final String TAG = "SurroundSupport";
    private static final String AAC = MediaFormat.MIMETYPE_AUDIO_AAC;   // audio/mp4a-latm

    private SurroundSupport() {}

    private static Boolean listed;
    private static Boolean configured;
    private static int maxBitrate = -1;

    /** True when some AAC encoder lists at least six input channels. */
    public static synchronized boolean encoderListsSixChannels() {
        if (listed != null) return listed;
        boolean ok = false;
        try {
            for (MediaCodecInfo info : new MediaCodecList(MediaCodecList.REGULAR_CODECS).getCodecInfos()) {
                if (!info.isEncoder() || !knownOrder(info.getName())) continue;
                for (String type : info.getSupportedTypes()) {
                    if (!AAC.equalsIgnoreCase(type)) continue;
                    MediaCodecInfo.AudioCapabilities a =
                            info.getCapabilitiesForType(type).getAudioCapabilities();
                    if (a != null && a.getMaxInputChannelCount() >= SurroundUpmix.OUT) {
                        ok = true;
                        int top = a.getBitrateRange().getUpper();
                        if (top > maxBitrate) maxBitrate = top;
                    }
                }
            }
        } catch (Throwable t) {
            FLog.w(TAG, "codec list failed; 5.1 off", t);
            ok = false;
        }
        listed = ok;
        return ok;
    }

    /** Android's software AAC encoders, whose input order {@link SurroundUpmix} writes. */
    static boolean knownOrder(String encoder) {
        return encoder.startsWith("OMX.google.") || encoder.startsWith("c2.android.");
    }

    /** The 5.1 bitrate to ask for on this phone (384 kbps or its encoder's top). */
    public static synchronized int bitrate() {
        encoderListsSixChannels();
        return SurroundUpmix.bitrate(maxBitrate);
    }

    /** True when an AAC encoder really configures for 6 channels, 48 kHz, {@link #bitrate()}. */
    public static synchronized boolean encoderConfiguresSixChannels() {
        if (configured != null) return configured;
        boolean ok = false;
        if (encoderListsSixChannels()) {
            MediaCodec codec = null;
            try {
                MediaFormat f = MediaFormat.createAudioFormat(AAC,
                        ExportManager.EXPORT_AUDIO_SAMPLE_RATE, SurroundUpmix.OUT);
                f.setInteger(MediaFormat.KEY_BIT_RATE, bitrate());
                f.setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC);
                codec = MediaCodec.createEncoderByType(AAC);
                codec.configure(f, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
                // The export takes the phone's default AAC encoder: it must be one we know.
                ok = knownOrder(codec.getName());
                FLog.i(TAG, "5.1 encoder " + codec.getName() + (ok ? "" : ": order unknown, stereo"));
            } catch (Throwable t) {
                FLog.w(TAG, "6-channel AAC encoder would not configure; exporting stereo", t);
            } finally {
                if (codec != null) {
                    try { codec.release(); } catch (Throwable ignored) { }
                }
            }
        }
        configured = ok;
        return ok;
    }
}
