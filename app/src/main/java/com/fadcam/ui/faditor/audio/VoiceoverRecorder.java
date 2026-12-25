package com.fadcam.ui.faditor.audio;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioRecord;
import android.media.MediaRecorder;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.fadcam.FLog;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;

/**
 * B5.E — punch-in voiceover capture against playback.
 *
 * <p>Mirrors the capture infra on the recording side of this app ({@code fadrec} —
 * {@link com.fadcam.audio.NoiseMonitor} and {@code ScreenRecordingPipeline}): open
 * {@link AudioRecord} at 44.1k mono 16-bit with {@link AudioRecord#getMinBufferSize},
 * guard {@code STATE_INITIALIZED}, drain in a dedicated thread, release on stop.
 * The file is a plain WAV (PCM 16-bit) in {@code getFilesDir()/faditor_audio} —
 * the durable location road_map already mandates (not cache), so a voiceover
 * survives reinstall and is playable by every MediaPlayer path that already
 * handles extracted audio.
 *
 * <p><b>Monitoring / feedback decision (spec §B5):</b> this engine mutes
 * playback output while armed. If the user is on speakers, recording while the
 * timeline plays would capture its own output as an audible echo/feedback loop
 * — a take ruined only after the fact. The activity checks
 * {@link AudioManager#isWiredHeadsetOn()} / {@code isBluetoothA2dpOn()}:
 * on speakers it <i>mutes</i> the live players and shows a toast
 * "Playback muted to prevent feedback — use headphones to hear the timeline
 * while recording". On headphones it leaves playback audible. This is the
 * "mute output while armed" half of the spec's "warn, or mute" — warning
 * alone would still let the loop be recorded; muting is the only guaranteed
 * prevention, and warning without muting would be theatre.
 *
 * <p>Threading: {@link #start} creates the file and starts the drain thread;
 * {@link #stop} joins it, patches the WAV header, and returns the file.
 * No-op and idempotent.
 */
public class VoiceoverRecorder {

    private static final String TAG = "VoiceoverRecorder";
    private static final int SAMPLE_RATE = 44100;
    private static final int CHANNEL_CONFIG = AudioFormat.CHANNEL_IN_MONO;
    private static final int AUDIO_FORMAT = AudioFormat.ENCODING_PCM_16BIT;

    /** Why a take ended by itself. */
    public enum End {
        /** The phone is full: ended while there was still room to save the project. */
        FULL,
        /** Another app or a call has the microphone: only silence came. */
        TAKEN,
        /** The microphone stopped giving sound. */
        GONE
    }

    /** Hears, on the recorder's own thread, that a take ended by itself. {@link #stop} still gives the file. */
    public interface EndListener { void onEnded(@NonNull End why); }

    /** Below that much room a take that is listened to ends by itself. */
    private static final long LEAST_ROOM = 12L << 20;
    private static final long LOOK_EVERY_MS = 500, SILENCED_MS = 1500;

    private AudioRecord audioRecord;
    private Thread recordingThread;
    private volatile boolean isRecording = false;
    private File outputFile;
    private FileOutputStream outputStream;
    private volatile long totalSamples = 0; // mono samples written
    private volatile long startPlayheadMs = 0;
    @Nullable private volatile EndListener endListener;
    /** When the first sample was heard (System.nanoTime), as near as can be told; 0: nothing yet. */
    private volatile long beganNs;
    @Nullable private volatile PcmBlocks.PcmListener pcmListener;
    @Nullable private volatile PcmBlocks pump;

    /**
     * X4 (Avatar build): hear every block of samples while recording, on the recorder's thread (Avatar Studio's lip
     * sync reads the one microphone stream instead of opening a second one). Null stops listening. May be set before
     * {@link #start} or during a recording.
     */
    public void setPcmListener(@Nullable PcmBlocks.PcmListener listener) {
        pcmListener = listener;
        PcmBlocks p = pump;
        if (p != null) p.setListener(listener);
    }

    /** With a listener the recorder also looks at the room on the phone and at who has the microphone. Set before {@link #start}. */
    public void setEndListener(@Nullable EndListener listener) { endListener = listener; }

    /** The file being written, or null. */
    @Nullable public synchronized File getFile() { return outputFile; }

    /** How much has been said until this very moment; {@link #getDurationMs} is what has reached the file. */
    public long getHeardMs() {
        long b = beganNs;
        return b == 0 ? 0 : Math.max(0, (System.nanoTime() - b) / 1_000_000);
    }

    /** X4: the loudness of the last block heard, 0 to 1 (0 when not recording). */
    public float getLevel() {
        PcmBlocks p = pump;
        return isRecording && p != null ? p.level() : 0f;
    }

    /** Samples a second of the recording (and of what the listener hears). */
    public static int sampleRate() {
        return SAMPLE_RATE;
    }

    public synchronized boolean start(@NonNull Context context, long playheadMs) {
        if (isRecording) return true;
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO)
                != PackageManager.PERMISSION_GRANTED) {
            FLog.w(TAG, "RECORD_AUDIO not granted");
            return false;
        }
        File audioDir = new File(context.getFilesDir(), "faditor_audio");
        if (!audioDir.exists() && !audioDir.mkdirs()) {
            FLog.e(TAG, "Failed to create faditor_audio dir");
            return false;
        }
        long ts = System.currentTimeMillis();
        outputFile = new File(audioDir, "voiceover_" + ts + ".wav");
        startPlayheadMs = playheadMs;
        int bufferSize = AudioRecord.getMinBufferSize(SAMPLE_RATE, CHANNEL_CONFIG, AUDIO_FORMAT);
        if (bufferSize == AudioRecord.ERROR || bufferSize == AudioRecord.ERROR_BAD_VALUE) {
            FLog.e(TAG, "Invalid buffer size");
            return false;
        }
        bufferSize = Math.max(bufferSize, SAMPLE_RATE / 10);
        try {
            audioRecord = new AudioRecord(
                    MediaRecorder.AudioSource.MIC,
                    SAMPLE_RATE,
                    CHANNEL_CONFIG,
                    AUDIO_FORMAT,
                    bufferSize
            );
            if (audioRecord.getState() != AudioRecord.STATE_INITIALIZED) {
                FLog.e(TAG, "AudioRecord not initialized");
                release();
                return false;
            }
            outputStream = new FileOutputStream(outputFile);
            // a head that can be played as it is; the true length is put in on stop
            outputStream.write(VoiceWav.head(-1, SAMPLE_RATE));
            totalSamples = 0;
            beganNs = 0;
            audioRecord.startRecording();
            if (audioRecord.getRecordingState() != AudioRecord.RECORDSTATE_RECORDING) {
                FLog.e(TAG, "The microphone did not start");
                release();
                return false;
            }
            isRecording = true;
            final int localBufferSize = bufferSize;
            final AudioRecord rec = audioRecord;
            // X4 (Avatar build): the block handling lives in PcmBlocks so a listener (lip sync) and a level can
            // ride the same stream; the bytes still reach the file first, exactly as before.
            // once stopped, what the microphone still holds is read out without waiting for more: the last word is in it
            final PcmBlocks blocks = new PcmBlocks((b, off, len) -> rec.read(b, off, len,
                    isRecording ? AudioRecord.READ_BLOCKING : AudioRecord.READ_NON_BLOCKING), new OutputStream() {
                @Override public void write(int b) throws IOException {
                    if (outputStream != null) outputStream.write(b);
                }
                @Override public void write(@NonNull byte[] b, int off, int len) throws IOException {
                    if (outputStream != null) outputStream.write(b, off, len);
                }
            }, new Object(), SAMPLE_RATE, localBufferSize / 2);
            blocks.setListener(pcmListener);
            pump = blocks;
            final File file = outputFile;
            recordingThread = new Thread(() -> {
                End end = null;
                long looked = 0, silencedAt = 0;
                while (end == null) {
                    boolean last = !isRecording;
                    int read;
                    try {
                        read = blocks.step();
                    } catch (IOException e) {
                        FLog.e(TAG, "Write failed", e);
                        end = End.FULL;
                        break;
                    }
                    if (read > 0) {
                        totalSamples += read;
                        began(rec);
                    } else if (read < 0) {
                        FLog.e(TAG, "AudioRecord read error: " + read);
                        end = End.GONE;
                        break;
                    }
                    if (last && read <= 0) return;   // stopped, and nothing left in the microphone
                    long now = System.nanoTime() / 1_000_000;
                    if (last || endListener == null || now - looked < LOOK_EVERY_MS) continue;
                    looked = now;
                    if (file.getUsableSpace() < LEAST_ROOM) end = End.FULL;
                    if (!silenced(rec)) silencedAt = 0;
                    else if (silencedAt == 0) silencedAt = now;
                    else if (now - silencedAt >= SILENCED_MS) end = End.TAKEN;
                }
                EndListener l = endListener;
                if (isRecording && l != null) l.onEnded(end);
            }, "VoiceoverRecorderThread");
            recordingThread.start();
            FLog.d(TAG, "Voiceover started at playhead " + playheadMs + "ms -> " + outputFile.getName()
                    + " buffer=" + localBufferSize);
            return true;
        } catch (Exception e) {
            FLog.e(TAG, "Error starting VoiceoverRecorder", e);
            release();
            return false;
        }
    }

    /** The first sample's moment: by the microphone's own clock where it tells one, else by the block that came soonest. */
    private void began(AudioRecord rec) {
        long now = System.nanoTime(), least = now - totalSamples * 1_000_000_000L / SAMPLE_RATE;
        android.media.AudioTimestamp t = new android.media.AudioTimestamp();
        if (rec.getTimestamp(t, android.media.AudioTimestamp.TIMEBASE_MONOTONIC) == AudioRecord.SUCCESS && t.framePosition > 0) {
            long b = t.nanoTime - t.framePosition * 1_000_000_000L / SAMPLE_RATE;
            if (Math.abs(b - least) < 400_000_000L) {   // some phones tell nonsense
                beganNs = b;
                return;
            }
        }
        beganNs = beganNs == 0 ? least : Math.min(beganNs, least);
    }

    /** Whether the phone gives us silence because someone else has the microphone (Android 10 and later can say so). */
    private static boolean silenced(AudioRecord rec) {
        if (android.os.Build.VERSION.SDK_INT < 29) return false;
        try {
            android.media.AudioRecordingConfiguration c = rec.getActiveRecordingConfiguration();
            return c != null && c.isClientSilenced();
        } catch (RuntimeException e) {
            return false;
        }
    }

    /**
     * Stop recording, patch the WAV header, and return the file.
     * Returns null if nothing was recorded or the file is too short (<100ms).
     */
    @Nullable
    public synchronized File stop() {
        if (!isRecording) return null;
        isRecording = false;
        pump = null;
        if (recordingThread != null) {
            try {
                recordingThread.join(1000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            recordingThread = null;
        }
        // Close stream before patching header
        if (outputStream != null) {
            try {
                outputStream.flush();
                outputStream.close();
            } catch (IOException e) {
                FLog.e(TAG, "Error closing stream", e);
            }
            outputStream = null;
        }
        if (audioRecord != null) {
            try {
                if (audioRecord.getState() == AudioRecord.STATE_INITIALIZED) {
                    audioRecord.stop();
                }
            } catch (Exception e) {
                FLog.e(TAG, "Error stopping AudioRecord", e);
            }
            try {
                audioRecord.release();
            } catch (Exception e) {
                FLog.e(TAG, "Error releasing AudioRecord", e);
            }
            audioRecord = null;
        }
        if (outputFile == null || totalSamples == 0) {
            if (outputFile != null) outputFile.delete();
            outputFile = null;
            return null;
        }
        long durationMs = (totalSamples * 1000) / SAMPLE_RATE;
        if (durationMs < 100) { // too short — discard
            outputFile.delete();
            outputFile = null;
            FLog.w(TAG, "Voiceover too short (" + durationMs + "ms), discarded");
            return null;
        }
        try {
            VoiceWav.mend(outputFile, SAMPLE_RATE);
        } catch (IOException e) {
            FLog.e(TAG, "The head keeps no length", e);   // it plays to the end of the file all the same: never thrown away
        }
        File result = outputFile;
        outputFile = null;
        FLog.i(TAG, "Voiceover stopped: " + result.getName() + " " + durationMs + "ms");
        return result;
    }

    public boolean isRecording() {
        return isRecording;
    }

    public long getStartPlayheadMs() {
        return startPlayheadMs;
    }

    public long getDurationMs() {
        return (totalSamples * 1000) / SAMPLE_RATE;
    }

    /** Whether playback should be audible while recording (headphones connected). */
    public static boolean shouldKeepPlaybackAudible(@NonNull Context context) {
        AudioManager am = (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
        if (am == null) return false;
        // Wired headset or bluetooth A2DP/SCO
        if (am.isWiredHeadsetOn()) return true;
        if (am.isBluetoothA2dpOn()) return true;
        // isBluetoothScoOn is deprecated but still useful for headset profile
        try {
            if (am.isBluetoothScoOn()) return true;
        } catch (Exception ignore) {}
        return false;
    }

    private void release() {
        isRecording = false;
        if (outputStream != null) {
            try { outputStream.close(); } catch (Exception ignored) {}
            outputStream = null;
        }
        if (audioRecord != null) {
            try { audioRecord.release(); } catch (Exception ignored) {}
            audioRecord = null;
        }
        if (outputFile != null && outputFile.exists() && totalSamples == 0) {
            outputFile.delete();
        }
    }
}
