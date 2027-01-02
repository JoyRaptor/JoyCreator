package com.fadcam.fadrec.encoding;

import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaFormat;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.SystemClock;
import android.view.Surface;

import androidx.annotation.Nullable;

import com.fadcam.Constants;
import com.fadcam.FLog;
import com.fadcam.media.FilmFile;

import java.io.FileDescriptor;
import java.io.IOException;
import java.nio.ByteBuffer;

/**
 * Encodes the RAW webcam feed into a second, independent file
 * (<code>&lt;screenfile&gt;_webcam.mp4</code>) for the dual-stream recording
 * feature. Mirrors {@link ScreenRecordingPipeline}'s encoder/muxer shape:
 *
 * <ul>
 *   <li><b>Video:</b> a {@code video/avc} {@link MediaCodec} fed by an input
 *       {@link Surface}. That surface is added as a SECOND capture target on
 *       {@code FloatingWebcamService}'s existing camera session (spec
 *       architecture map) — the camera writes frames straight into the encoder,
 *       no GL/watermark pass (this is the raw feed, by design).</li>
 *   <li><b>Audio:</b> an AAC {@link MediaCodec} fed by the SAME PCM buffer the
 *       screen pipeline records, teed in via {@link #queueAudioData} (Decision 4).
 *       There is no {@code AudioRecord} here — the mic is owned by the screen
 *       pipeline.</li>
 *   <li><b>Muxer:</b> {@link FilmFile}, same wrapper as every
 *       other FadCam recording (keeps Faditor's fMP4 remux behavior consistent).</li>
 * </ul>
 *
 * <p>All presentation timestamps flow through a {@link RecordingClock.Stream}
 * obtained from the shared clock, so this file rides the exact same pause
 * timeline as the screen recording (spec Decision 3) — it starts at PTS 0 and
 * subtracts the same accumulated pause duration, giving matching effective
 * duration and segment boundaries.</p>
 *
 * <p>When the screen file rolls over (auto-splitting), {@link #rollToNext} moves this
 * file on too, at the next key frame, so every screen part has its webcam part.</p>
 */
public class WebcamEncoderPipeline {

    private static final String TAG = "WebcamEncPipeline";
    private static final String VIDEO_MIME_TYPE = "video/avc";
    private static final int VIDEO_IFRAME_INTERVAL = 2;

    private final int width;
    private final int height;
    private final int framerate;
    private final int bitrate;
    private final boolean enableAudio;
    private final int audioSampleRate;
    private final int orientationHint;
    private final String outputFilePath;
    private final FileDescriptor outputFd;

    // Shared clock (pause state) + this file's own timeline baseline.
    private final RecordingClock clock;
    private final RecordingClock.Stream stream;

    private MediaCodec videoEncoder;
    private Surface encoderInputSurface;
    private MediaCodec audioEncoder;
    private FilmFile muxer;
    private final com.fadcam.media.FileLine files = new com.fadcam.media.FileLine();
    private volatile Runnable writeFailureListener;

    /** Ask to be told when the webcam file can no longer be written (work-loss audit F5). */
    public void setWriteFailureListener(Runnable listener) {
        this.writeFailureListener = listener;
        FilmFile m = muxer;
        if (m != null) m.setWriteFailureListener(listener);
    }
    /** CAP-sounddies: the sound's encoder broke. This film goes on without sound. */
    private volatile boolean soundBroke;
    @Nullable private volatile java.util.function.BooleanSupplier soundListener;

    /** Asked when this film has lost its sound, until it says true: the person was told. On the sound's thread. */
    public void setSoundStoppedListener(@Nullable java.util.function.BooleanSupplier tell) { soundListener = tell; }

    /** CAP-webcamdies: the pictures' encoder broke. This film is over, the other one goes on. */
    private volatile boolean picturesBroke;
    private volatile boolean hasPictures;
    @Nullable private volatile Runnable picturesListener;

    /** Told once, on this film's own thread, when it gets no more pictures in the middle of a take; not while it is being stopped. */
    public void setPicturesStoppedListener(@Nullable Runnable tell) { picturesListener = tell; }

    /** Whether any picture ever went into a file of this film. */
    public boolean hasPictures() { return hasPictures; }

    private void picturesStopped(RuntimeException why) {
        if (isStopped) {
            FLog.w(TAG, "The pictures' encoder broke as the webcam's film was closed", why);
            return;
        }
        if (picturesBroke) return;
        picturesBroke = true;
        FLog.e(TAG, "The pictures' encoder broke: the webcam's film ends here", why);
        Runnable tell = picturesListener;
        if (tell != null) tell.run();
    }

    private int videoTrackIndex = -1;
    private int audioTrackIndex = -1;
    private volatile boolean muxerStarted = false;
    private final TakeFile file = new TakeFile();
    @Nullable private volatile com.fadcam.media.SoundFeed feed;
    private volatile long lastPictureUs;
    private long lastSoundBy;
    private volatile boolean hurried;
    private final WebcamSegments.Switch<Output> segments = new WebcamSegments.Switch<>();
    private MediaFormat videoFormat;
    private MediaFormat audioFormat;
    /** Closes the file behind the current muxer once that muxer is finished; null for none. */
    private Runnable closeCurrentOutput;

    /** Where one webcam part goes: a path or an open descriptor, and how to close it afterwards. */
    private static final class Output {
        final String path;
        final FileDescriptor fd;
        final Runnable close;

        Output(String path, FileDescriptor fd, Runnable close) {
            this.path = path;
            this.fd = fd;
            this.close = close;
        }
    }

    private HandlerThread videoEncodingThread;
    private Handler videoEncodingHandler;
    private HandlerThread audioEncodingThread;
    private Handler audioEncodingHandler;

    private volatile boolean isRecording = false;
    private volatile boolean isStopped = false;

    private final Object encoderDrainLock = new Object();

    public static class Builder {
        private int width;
        private int height;
        private int framerate = Constants.DEFAULT_SCREEN_RECORDING_FPS;
        private int bitrate = 6_000_000;
        private boolean enableAudio = false;
        private int audioSampleRate = Constants.DEFAULT_AUDIO_SAMPLING_RATE;
        private int orientationHint = 0;
        private String outputFilePath;
        private FileDescriptor outputFd;
        private RecordingClock clock;

        public Builder setSize(int width, int height) {
            this.width = width;
            this.height = height;
            return this;
        }

        public Builder setVideoConfig(int framerate, int bitrate) {
            this.framerate = framerate;
            this.bitrate = bitrate;
            return this;
        }

        public Builder setEnableAudio(boolean enable, int sampleRate) {
            this.enableAudio = enable;
            this.audioSampleRate = sampleRate;
            return this;
        }

        public Builder setOrientationHint(int degrees) {
            this.orientationHint = degrees;
            return this;
        }

        public Builder setOutputFile(String path) {
            this.outputFilePath = path;
            return this;
        }

        public Builder setOutputFileDescriptor(FileDescriptor fd) {
            this.outputFd = fd;
            return this;
        }

        /** The SHARED clock the screen pipeline drives; a secondary stream is derived from it. */
        public Builder setRecordingClock(RecordingClock clock) {
            this.clock = clock;
            return this;
        }

        public WebcamEncoderPipeline build() throws IOException {
            if (width <= 0 || height <= 0) {
                throw new IllegalArgumentException("Webcam dimensions must be positive");
            }
            if (clock == null) {
                throw new IllegalArgumentException("RecordingClock is required (shared with the screen pipeline)");
            }
            if (outputFilePath == null && outputFd == null) {
                throw new IllegalArgumentException("Output file path or descriptor required");
            }
            return new WebcamEncoderPipeline(this);
        }
    }

    private WebcamEncoderPipeline(Builder b) throws IOException {
        // Dimensions come straight from the camera's chosen preview size, which the
        // encoder input surface must match exactly (Camera2 validates target surface
        // sizes against the supported output list). Camera sizes are already even, so
        // no rounding here — rounding could push us off a supported camera size and
        // fail session configuration.
        this.width = b.width;
        this.height = b.height;
        this.framerate = b.framerate;
        this.bitrate = b.bitrate;
        this.enableAudio = b.enableAudio;
        this.audioSampleRate = b.audioSampleRate;
        this.orientationHint = b.orientationHint;
        this.outputFilePath = b.outputFilePath;
        this.outputFd = b.outputFd;
        this.clock = b.clock;
        this.stream = b.clock.newStream();
        initialize();
    }

    /**
     * Starts the next webcam part at the next key frame (one is asked for at once). {@code closeWhenDone}
     * closes the new part's file after it has been finished, and may be null.
     */
    public void rollToNext(@Nullable String path, @Nullable FileDescriptor fd, @Nullable Runnable closeWhenDone) {
        Output next = new Output(path, fd, closeWhenDone);
        if (!isRecording || isStopped) {
            run(next.close);
            return;
        }
        Output overtaken = segments.ask(next);
        if (overtaken != null) run(overtaken.close);
        askForWhole();
    }

    private static void run(@Nullable Runnable r) {
        if (r == null) return;
        try {
            r.run();
        } catch (Exception e) {
            FLog.w(TAG, "Closing a webcam part failed", e);
        }
    }

    /** Finishes the current part and begins {@code next}; called under {@link TakeFile#lock}. */
    private void changeOver(Output next) {
        try {
            muxer.stop();
            muxer.releaseLater();
        } catch (Exception e) {
            FLog.e(TAG, "Error finishing a webcam part", e);
        }
        final Runnable close = closeCurrentOutput;
        files.then(() -> run(close));
        closeCurrentOutput = next.close;
        muxerStarted = false;
        try {
            muxer = FilmFile.next(files, () -> next.fd != null
                    ? new java.io.FileOutputStream(next.fd) : new java.io.FileOutputStream(next.path));
            muxer.goesOn();
            muxer.setWriteFailureListener(writeFailureListener);
            if (orientationHint != 0) {
                muxer.setOrientationHint(orientationHint);
            }
            videoTrackIndex = muxer.addTrack(videoFormat);
            audioTrackIndex = audioFormat != null && !soundBroke ? muxer.addTrack(audioFormat) : -1;
            muxer.start();
            muxerStarted = true;
            FLog.i(TAG, "Webcam moved on to its next part");
        } catch (Exception e) {
            FLog.e(TAG, "Could not start the next webcam part", e);
            Runnable listener = writeFailureListener;
            if (listener != null) listener.run();
        }
    }

    private void initialize() throws IOException {
        videoEncodingThread = new HandlerThread("WebcamVideoEncoding");
        videoEncodingThread.start();
        videoEncodingHandler = new Handler(videoEncodingThread.getLooper());

        if (enableAudio) {
            audioEncodingThread = new HandlerThread("WebcamAudioEncoding");
            audioEncodingThread.start();
            audioEncodingHandler = new Handler(audioEncodingThread.getLooper());
        }

        initializeMuxer();
        initializeVideoEncoder();
        if (enableAudio) {
            initializeAudioEncoder();
        }
        FLog.d(TAG, "WebcamEncoderPipeline initialized: " + width + "x" + height
                + "@" + framerate + "fps audio=" + enableAudio);
    }

    private void initializeMuxer() throws IOException {
        muxer = outputFd != null
                ? FilmFile.at(outputFd, files)
                : FilmFile.at(outputFilePath, files);
        muxer.follows(clock.zero());
        muxer.setWriteFailureListener(writeFailureListener);
        if (orientationHint != 0) {
            muxer.setOrientationHint(orientationHint);
        }
    }

    private void initializeVideoEncoder() throws IOException {
        try {
            MediaFormat format = MediaFormat.createVideoFormat(VIDEO_MIME_TYPE, width, height);
            format.setInteger(MediaFormat.KEY_COLOR_FORMAT,
                    MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface);
            format.setInteger(MediaFormat.KEY_BIT_RATE, Math.max(500_000, bitrate));
            format.setInteger(MediaFormat.KEY_FRAME_RATE, framerate);
            format.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, VIDEO_IFRAME_INTERVAL);
            // A profile without a level is refused by OMX encoders (Android 10 and older: error -38),
            // so the pair goes together, and an encoder that still refuses gets the plain request.
            format.setInteger(MediaFormat.KEY_PROFILE,
                    MediaCodecInfo.CodecProfileLevel.AVCProfileBaseline);
            format.setInteger(MediaFormat.KEY_LEVEL, MediaCodecInfo.CodecProfileLevel.AVCLevel31);
            format.setInteger(MediaFormat.KEY_BITRATE_MODE,
                    MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_VBR);

            videoEncoder = MediaCodec.createEncoderByType(VIDEO_MIME_TYPE);
            try {
                videoEncoder.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
            } catch (Exception refused) {
                FLog.w(TAG, "Encoder refused the full webcam format, trying the plain one", refused);
                videoEncoder.release();
                MediaFormat plain = MediaFormat.createVideoFormat(VIDEO_MIME_TYPE, width, height);
                plain.setInteger(MediaFormat.KEY_COLOR_FORMAT,
                        MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface);
                plain.setInteger(MediaFormat.KEY_BIT_RATE, Math.max(500_000, bitrate));
                plain.setInteger(MediaFormat.KEY_FRAME_RATE, framerate);
                plain.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, VIDEO_IFRAME_INTERVAL);
                videoEncoder = MediaCodec.createEncoderByType(VIDEO_MIME_TYPE);
                videoEncoder.configure(plain, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
            }
            encoderInputSurface = videoEncoder.createInputSurface();
            FLog.d(TAG, "Webcam video encoder initialized: " + width + "x" + height);
        } catch (Exception e) {
            throw new IOException("Failed to initialize webcam video encoder", e);
        }
    }

    private void initializeAudioEncoder() throws IOException {
        try {
            MediaFormat audioFormat = MediaFormat.createAudioFormat(
                    MediaFormat.MIMETYPE_AUDIO_AAC, audioSampleRate, 1);
            audioFormat.setInteger(MediaFormat.KEY_AAC_PROFILE,
                    MediaCodecInfo.CodecProfileLevel.AACObjectLC);
            audioFormat.setInteger(MediaFormat.KEY_BIT_RATE, Constants.DEFAULT_AUDIO_BITRATE);
            audioFormat.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384);

            audioEncoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC);
            audioEncoder.configure(audioFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
            soundRunUpUs = com.fadcam.ui.faditor.export.EncoderDelay.known(null, audioEncoder.getName(), audioSampleRate, 1) * 1_000_000L / audioSampleRate;
            FLog.d(TAG, "Webcam audio encoder initialized: AAC " + audioSampleRate + "Hz");
        } catch (Exception e) {
            throw new IOException("Failed to initialize webcam audio encoder", e);
        }
    }

    /** The encoder's input surface — add this as a second target on the camera session. */
    public Surface getInputSurface() {
        return encoderInputSurface;
    }

    public void startRecording() {
        if (isRecording) {
            return;
        }
        videoEncoder.start();
        if (enableAudio && audioEncoder != null) {
            audioEncoder.start();
        }
        isRecording = true;
        isStopped = false;
        startVideoEncodingLoop();
        if (enableAudio) {
            startAudioEncodingLoop();
        }
        FLog.d(TAG, "Webcam recording started");
    }

    private void startVideoEncodingLoop() {
        videoEncodingHandler.post(new Runnable() {
            @Override
            public void run() {
                if (isStopped || !isRecording) {
                    return;
                }
                try {
                    if (resting != clock.isPaused()) {
                        resting = !resting;
                        RecordingClock.rest(videoEncoder, resting);
                        if (!resting) askForWhole();
                    }
                    drainVideoEncoder(false);
                } catch (RuntimeException e) {
                    picturesStopped(e);
                    return;
                }
                if (isRecording && !isStopped) {
                    videoEncodingHandler.postDelayed(this, 10);
                }
            }
        });
    }

    /** Samples the sound encoder puts in front: taken off, or the sound is late by them. In microseconds. */
    private long soundRunUpUs;
    /** Pictures were left out in a pause: what follows them can be shown only from the next whole one on. */
    private boolean needsWhole;
    private final com.fadcam.media.WholeDue due = new com.fadcam.media.WholeDue();
    /** The encoder was told to take no pictures: the take is paused. */
    private boolean resting;

    private void askForWhole() {
        try {
            android.os.Bundle sync = new android.os.Bundle();
            sync.putInt(MediaCodec.PARAMETER_KEY_REQUEST_SYNC_FRAME, 0);
            videoEncoder.setParameters(sync);
        } catch (RuntimeException e) {
            FLog.w(TAG, "Could not ask for a key frame; the next regular one will do", e);
        }
    }

    private void drainVideoEncoder(boolean endOfStream) {
        synchronized (encoderDrainLock) {
            if (videoEncoder == null) {
                return;
            }
            if (endOfStream) {
                try {
                    videoEncoder.signalEndOfInputStream();
                } catch (Exception e) {
                    FLog.w(TAG, "signalEndOfInputStream failed", e);
                }
            }
            MediaCodec.BufferInfo bufferInfo = new MediaCodec.BufferInfo();
            while (true) {
                int idx = videoEncoder.dequeueOutputBuffer(bufferInfo, 0);
                if (idx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    file.lock.lock();
                    try {
                        videoFormat = videoEncoder.getOutputFormat();
                        videoTrackIndex = muxer.addTrack(videoFormat);
                        tryStartMuxer();
                    } finally {
                        file.lock.unlock();
                    }
                } else if (idx >= 0) {
                    ByteBuffer outputBuffer = videoEncoder.getOutputBuffer(idx);
                    if ((bufferInfo.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0) {
                        bufferInfo.size = 0;
                    }
                    boolean whole = (bufferInfo.flags & MediaCodec.BUFFER_FLAG_KEY_FRAME) != 0;
                    long at = bufferInfo.size > 0 && muxerStarted ? stream.videoPtsUs(bufferInfo.presentationTimeUs) : -1;
                    if (at >= 0 && needsWhole && !whole) {
                        askForWhole();
                        at = -1;
                    } else if (at >= 0) needsWhole = false;
                    else if (bufferInfo.size > 0) needsWhole = true;
                    if (at >= 0) {
                        bufferInfo.presentationTimeUs = lastPictureUs = at;
                        outputBuffer.position(bufferInfo.offset);
                        outputBuffer.limit(bufferInfo.offset + bufferInfo.size);
                        file.lock.lock();
                        try {
                            com.fadcam.media.SoundFeed f = feed;
                            Output next = segments.takeAt(whole && (f == null || !f.lags()));
                            if (next != null) {
                                changeOver(next);
                                if (f != null) f.begins(at);
                            }
                            if (muxerStarted) {
                                hasPictures = true;     // before it is written: in doubt the file is kept
                                muxer.writeSampleData(videoTrackIndex, outputBuffer, bufferInfo);
                            }
                        } finally {
                            file.lock.unlock();
                        }
                        if (due.picture(at, whole, false)) askForWhole();
                    }
                    videoEncoder.releaseOutputBuffer(idx, false);
                    if ((bufferInfo.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                        break;
                    }
                } else {
                    break;
                }
            }
        }
    }

    /**
     * Feeds a copy of the screen pipeline's PCM into the webcam audio encoder
     * (Decision 4). Called synchronously from the screen audio loop's tap; the
     * buffer is consumed before this returns.
     */
    public void queueAudioData(ByteBuffer pcm, int size, long heardAt) {
        if (!enableAudio || audioEncoder == null || !isRecording || isStopped) {
            return;
        }
        if (soundBroke) {
            java.util.function.BooleanSupplier tell = soundListener;
            if (tell != null && tell.getAsBoolean()) soundListener = null;
            return;
        }
        try {
            if (feed == null) feed = new com.fadcam.media.SoundFeed(audioEncoder, audioSampleRate, 1, clock.take());
            feed.feed(pcm, size, heardAt, () -> isRecording && !isStopped);
        } catch (RuntimeException e) {
            soundStopped(e);
        }
    }

    private void startAudioEncodingLoop() {
        audioEncodingHandler.post(new Runnable() {
            @Override
            public void run() {
                if (isStopped || !isRecording) {
                    return;
                }
                drainAudioEncoder(false);
                if (isRecording && !isStopped) {
                    audioEncodingHandler.postDelayed(this, 10);
                }
            }
        });
    }

    private void writeSound(ByteBuffer data, MediaCodec.BufferInfo info) {
        if (!muxerStarted) return;
        muxer.writeSampleData(audioTrackIndex, data, info);
        due.sound(info.presentationTimeUs);
    }

    private void soundStopped(RuntimeException why) {
        if (!soundBroke) FLog.e(TAG, "The sound's encoder broke: the webcam's film goes on without sound", why);
        soundBroke = true;          // whoever brings the next sound has it told
        file.lock.lock();
        try {
            if (muxer != null && !isStopped) tryStartMuxer();       // the pictures may have been waiting for it
        } catch (RuntimeException e) {
            FLog.e(TAG, "The webcam's film did not begin", e);
        } finally {
            file.lock.unlock();
        }
    }

    private void drainAudioEncoder(boolean endOfStream) {
        if (soundBroke) return;
        try {
            drainSound(endOfStream);
        } catch (RuntimeException e) {
            soundStopped(e);
        }
    }

    private void drainSound(boolean endOfStream) {
        if (audioEncoder == null) {
            return;
        }
        if (endOfStream) {
            try {
                int inputBufferIndex = audioEncoder.dequeueInputBuffer(10000);
                while (inputBufferIndex < 0 && SystemClock.elapsedRealtime() < lastSoundBy) {
                    drainSound(false);
                    inputBufferIndex = audioEncoder.dequeueInputBuffer(10000);
                }
                if (inputBufferIndex >= 0) {
                    audioEncoder.queueInputBuffer(inputBufferIndex, 0, 0, 0,
                            MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                }
            } catch (Exception e) {
                FLog.w(TAG, "Audio EOS queue failed", e);
            }
        }
        MediaCodec.BufferInfo bufferInfo = new MediaCodec.BufferInfo();
        while (true) {
            int idx = audioEncoder.dequeueOutputBuffer(bufferInfo, endOfStream && lastSoundBy > 0 ? 10_000 : 0);
            if (idx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                file.lock.lock();
                try {
                    audioFormat = audioEncoder.getOutputFormat();
                    audioTrackIndex = muxer.addTrack(audioFormat);
                    tryStartMuxer();
                } finally {
                    file.lock.unlock();
                }
            } else if (idx >= 0) {
                ByteBuffer outputBuffer = audioEncoder.getOutputBuffer(idx);
                if ((bufferInfo.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0) {
                    bufferInfo.size = 0;
                }
                if (bufferInfo.size > 0 && muxerStarted) {
                    bufferInfo.presentationTimeUs = Math.max(0, bufferInfo.presentationTimeUs - soundRunUpUs);
                    outputBuffer.position(bufferInfo.offset);
                    outputBuffer.limit(bufferInfo.offset + bufferInfo.size);
                    file.sound(outputBuffer, bufferInfo, this::writeSound);
                }
                audioEncoder.releaseOutputBuffer(idx, false);
                if ((bufferInfo.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                    break;
                }
            } else if (!endOfStream || SystemClock.elapsedRealtime() >= lastSoundBy) {
                break;
            }
        }
    }

    private void tryStartMuxer() {
        boolean videoReady = videoTrackIndex >= 0;
        boolean audioReady = !enableAudio || soundBroke || audioTrackIndex >= 0;
        if (!muxerStarted && videoReady && audioReady) {
            muxer.start();
            muxerStarted = true;
            FLog.d(TAG, "Webcam muxer started");
        }
    }

    /** Android wants the recorder gone. Any thread. */
    public void hurry() {
        hurried = true;
        com.fadcam.media.SoundFeed f = feed;
        if (f != null) f.ends(500, 1000);
    }

    /** As the screen's film does: see there. */
    private void fillSound() {
        com.fadcam.media.SoundFeed f = feed;
        if (f == null || soundBroke) return;
        try {
            if (f.over(lastPictureUs, () -> drainAudioEncoder(false))) lastSoundBy = SystemClock.elapsedRealtime() + (hurried ? 1000 : 3000);
        } catch (RuntimeException e) {
            soundStopped(e);
        }
    }

    public void stopRecording() {
        if (isStopped) {
            return;
        }
        FLog.d(TAG, "Stopping webcam recording");
        isStopped = true;
        isRecording = false;

        try {
            drainVideoEncoder(true);
        } catch (RuntimeException e) {      // what came before is closed all the same
            picturesStopped(e);
        }
        if (enableAudio && audioEncoder != null) {
            fillSound();
            drainAudioEncoder(true);
            file.end(this::writeSound);
        }
        release();
        FLog.d(TAG, "Webcam recording stopped");
    }

    /** One that broke will not stop, and is given back to Android all the same. */
    private static void letGo(MediaCodec encoder) {
        try {
            encoder.stop();
        } catch (RuntimeException e) {
            FLog.w(TAG, "A webcam encoder would not stop", e);
        }
        try {
            encoder.release();
        } catch (RuntimeException e) {
            FLog.w(TAG, "A webcam encoder would not be released", e);
        }
    }

    public void release() {
        if (videoEncodingThread != null) {
            videoEncodingThread.quitSafely();
            videoEncodingThread = null;
        }
        if (audioEncodingThread != null) {
            audioEncodingThread.quitSafely();
            audioEncodingThread = null;
        }
        if (encoderInputSurface != null) {
            try {
                encoderInputSurface.release();
            } catch (Exception e) {
                FLog.w(TAG, "Error releasing webcam input surface", e);
            }
            encoderInputSurface = null;
        }
        if (videoEncoder != null) {
            letGo(videoEncoder);
            videoEncoder = null;
        }
        if (audioEncoder != null) {
            letGo(audioEncoder);
            audioEncoder = null;
        }
        if (muxer != null) {
            try {
                if (muxerStarted) {
                    muxer.stop();
                }
                muxer.release();
            } catch (Exception e) {
                FLog.w(TAG, "Error releasing webcam muxer", e);
            }
            muxer = null;
        }
        Output never = segments.drop();
        if (never != null) run(never.close);
        run(closeCurrentOutput);
        closeCurrentOutput = null;
    }
}
