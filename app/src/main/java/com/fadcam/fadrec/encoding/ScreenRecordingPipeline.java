package com.fadcam.fadrec.encoding;

import com.fadcam.Log;
import com.fadcam.FLog;
import android.content.Context;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioPlaybackCaptureConfiguration;
import android.media.AudioRecord;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaCodecList;
import android.media.MediaFormat;
import android.media.MediaRecorder;
import android.media.projection.MediaProjection;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.view.Surface;
import com.fadcam.opengl.GLWatermarkRenderer;
import androidx.annotation.Nullable;

import com.fadcam.Constants;
import com.fadcam.VideoCodec;
import com.fadcam.media.FragmentedMp4MuxerWrapper;
import com.fadcam.opengl.WatermarkInfoProvider;

import java.io.FileDescriptor;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * ScreenRecordingPipeline manages screen recording with OpenGL watermarking via
 * {@link com.fadcam.opengl.GLWatermarkRenderer} and fragmented MP4 output.
 *
 * Architecture: MediaProjection → VirtualDisplay → GLWatermarkRenderer
 *               → MediaCodec encoder (watermarked recording) + preview TextureView
 *
 * Supports auto-splitting via SegmentCallback — when maxFileSizeBytes is set, the pipeline
 * will roll over to a new output file when the size limit is reached, recreating the muxer
 * and re-adding cached tracks without stopping the encoders.
 */
public class ScreenRecordingPipeline {

    /** Callback for segment rollover — provides the next output file/descriptor. */
    public interface SegmentCallback {
        void onSegmentRollover(int nextSegmentNumber);
    }

    private static final String TAG = "ScreenRecPipeline";
    private static final String VIDEO_MIME_TYPE = "video/avc";
    // 2s GOP: halves the encoder's average keyframe rate vs the previous 1s default (fewer full
    // I-frames = lower average bitrate/CPU for the same visual quality most of the time); 2s is
    // still short enough for prompt seeking in the player/editor. Overridable via the
    // "iframe_interval_s" SharedPreferences int (escape hatch for support/debugging without a
    // rebuild — no settings UI wired to it), default 2s. See #resolveIFrameInterval().
    private static final int VIDEO_IFRAME_INTERVAL_DEFAULT = 2;
    private static final String PREF_KEY_IFRAME_INTERVAL_S = "iframe_interval_s";
    private static volatile boolean preferSoftwareAvcEncoder = false;

    public static boolean isPreferringSoftwareAvcEncoder() {
        return preferSoftwareAvcEncoder;
    }
    
    private final Context context;
    private final WatermarkInfoProvider watermarkInfoProvider;
    
    // Screen dimensions (actual device screen - used for VirtualDisplay)
    private final int displayWidth;
    private final int displayHeight;
    
    // Encoder dimensions (optimized for codec - may differ from display)
    private int screenWidth;
    private int screenHeight;
    private final int screenDensity;
    private final int videoFramerate;
    private final int videoBitrate;
    private final boolean enableAudio;
    private final String audioSource;
    private boolean isBtSco = false;
    private final String outputFilePath;
    private final FileDescriptor outputFd;

    // Auto-splitting (segment rollover) fields
    private long maxFileSizeBytes = Long.MAX_VALUE;
    private int segmentNumber = 1;
    private SegmentCallback segmentCallback;
    private long segmentBytesWritten = 0L;
    private long lastVideoSegmentBytes = 0L;
    private long lastAudioSegmentBytes = 0L;
    private static final double ROLLOVER_PREEMPT_THRESHOLD_RATIO = 0.95;
    private boolean awaitingKeyframeForRollover = false;
    private boolean rolloverInProgress = false;

    // Cached formats for muxer recreation during segment rollover
    private MediaFormat cachedVideoFormat;
    private MediaFormat cachedAudioFormat;

    // Current output path/descriptor (mutable for rollover)
    private String currentOutputFilePath;
    private FileDescriptor currentOutputFd;

    // The screen turning while it is recorded (owner, 12-16; com.fadcam.fadrec.TurnedScreen): captured at full size and
    // laid sideways, never shrunk into the file with black bars; a file sideways for most of its length is tagged to
    // play turned when it is finished.
    private DisplayManager.DisplayListener turnListener;
    private final com.fadcam.fadrec.TurnedScreen.Tally turnTally = new com.fadcam.fadrec.TurnedScreen.Tally();
    private Boolean screenSideways;   // null until the first look
    /** The film is filled: what does not fit in its shape is cut off. */
    private final boolean fill;
    /** What the screen is captured at; null until the first look. */
    @Nullable private volatile int[] captured;

    // MediaProjection components
    private MediaProjection mediaProjection;
    private VirtualDisplay virtualDisplay;
    // Video encoding components
    private MediaCodec videoEncoder;
    private Surface encoderInputSurface;
    private Surface previewSurface;
    private int previewSurfaceWidth = -1;
    private int previewSurfaceHeight = -1;
    private FragmentedMp4MuxerWrapper mediaMuxer;
    private volatile Runnable writeFailureListener;

    /**
     * Ask to be told when the file being recorded can no longer be written (storage full or gone;
     * work-loss audit F5). It is carried to every muxer this pipeline makes, including the next
     * segment's. The file keeps everything up to its last whole piece.
     */
    public void setWriteFailureListener(Runnable listener) {
        this.writeFailureListener = listener;
        FragmentedMp4MuxerWrapper m = mediaMuxer;
        if (m != null) m.setWriteFailureListener(listener);
    }
    private int videoTrackIndex = -1;
    
    // OpenGL watermarking pipeline: GLWatermarkRenderer handles watermarks + preview for all Android versions
    private GLWatermarkRenderer glWatermarkRenderer;
    private HandlerThread glRenderThread;
    private Handler glRenderHandler;
    private final AtomicBoolean renderRunnableQueued = new AtomicBoolean(false);
    private volatile boolean glInitialized = false;
    /** Surface that VirtualDisplay writes screen frames into (GLWatermarkRenderer's camera input). */
    private Surface glScreenInputSurface;

    /**
     * Render runnable posted to glRenderHandler whenever a new screen frame is available.
     * Calls GLWatermarkRenderer.renderFrame() which renders watermarks to the encoder surface
     * and to the preview surface if one is attached.
     */
    private final Runnable renderRunnable = new Runnable() {
        private int frameCount = 0;

        @Override
        public void run() {
            try {
                if (isStopped || !isRecording) {
                    return;
                }
                // Refresh watermark text periodically (every ~30 frames ≈ 1 s at 30 fps)
                if (++frameCount % 30 == 0 && watermarkInfoProvider != null && glWatermarkRenderer != null) {
                    try {
                        String text = watermarkInfoProvider.getWatermarkText();
                        if (text != null) {
                            glWatermarkRenderer.setWatermarkText(text);
                        }
                    } catch (Exception e) {
                        FLog.w(TAG, "Watermark text refresh failed", e);
                    }
                }
                if (glWatermarkRenderer != null) {
                    glWatermarkRenderer.renderFrame();
                }
            } catch (Exception e) {
                FLog.e(TAG, "Error in GL render loop", e);
            } finally {
                renderRunnableQueued.set(false);
            }
        }
    };

    /** Serialises drainVideoEncoder() calls from the video-encoding poll thread and stop thread. */
    private final Object encoderDrainLock = new Object();

    // Audio recording components
    private volatile AudioRecord audioRecord;
    private volatile com.fadcam.media.MicReader mic;
    /** The microphone the person plugged in and chose; null: the phone's own. */
    @Nullable private android.media.AudioDeviceInfo preferredMic;
    private MediaCodec audioEncoder;
    private int audioTrackIndex = -1;
    private Thread audioRecordingThread;
    
    // Threading
    private HandlerThread videoEncodingThread;
    private Handler videoEncodingHandler;
    private HandlerThread audioEncodingThread;
    private Handler audioEncodingHandler;
    
    // State management
    private volatile boolean isRecording = false;
    private volatile boolean isStopped = false;
    private volatile boolean muxerStarted = false;
    /** Pictures from before the file could open: it waits for the sound to begin, and a still screen sends no others. */
    private final java.util.ArrayDeque<HeldPicture> held = new java.util.ArrayDeque<>();
    private static final int MOST_HELD = 240;
    private volatile long picturesWritten;
    /** Tests only: this take gets no picture into its file. */
    private boolean filmless;
    /** Longer than any healthy renderer needs to let go of its encoder. */
    private static final long STUCK_MS = 2000;

    private static final class HeldPicture {
        final ByteBuffer data;
        final MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();

        HeldPicture(ByteBuffer from, MediaCodec.BufferInfo i) {
            data = ByteBuffer.allocateDirect(i.size);
            data.put(from);
            data.flip();
            info.set(0, i.size, i.presentationTimeUs, i.flags);
        }
    }
    private volatile boolean audioMuted = false;
    private final TakeFile file = new TakeFile();
    @Nullable private com.fadcam.media.SoundFeed feed;
    /**
     * The phone's own sound is handed to us before its way to the speaker, but every app times its picture by when it is heard
     * there: 73 ms later on a Note 9 (12-23), and much later over Bluetooth. 0 for a microphone.
     */
    private long onItsWayNanos;
    /** Samples the sound encoder puts in front: taken off, or the sound is late by them. In microseconds. */
    private long soundRunUpUs;
    /** Pictures were left out in a pause: what follows them can be shown only from the next whole one on. */
    private boolean needsWhole;

    // Timestamp management — the pause/rebase math now lives in RecordingClock
    // (spec Decision 3). This pipeline OWNS/drives the clock (start/pause/resume)
    // and reads PTS from its primary stream. For a plain screen recording the
    // clock is a private instance and behavior is byte-identical to the pre-
    // refactor code; for dual-stream the service injects a shared clock so the
    // webcam pipeline rides the same pause timeline.
    private final RecordingClock recordingClock;

    // Optional PCM tap (Decision 4 audio duplication): the raw mic buffer is
    // handed to this listener AFTER it is queued to the screen audio encoder, so
    // the webcam pipeline can encode the same audio into its own file.
    public interface AudioTap {
        /** @param pcm buffer positioned/limited to the readable PCM; @param size bytes; @param heardAt when its first sample was heard ({@code System.nanoTime}) */
        void onPcm(ByteBuffer pcm, int size, long heardAt);
    }
    private volatile AudioTap audioTap;

    // Second, independent PCM tap for the live recording visualizer (spec Phase 4). Kept separate
    // from audioTap (which the dual-stream webcam pipeline uses) so both can run at once. The
    // buffer is read through a duplicate on the sampler side, so tap order is irrelevant.
    private volatile LookTap visualizerAudioTap;

    /** The sound for a look drawn while recording: when it was heard does not matter to it. */
    public interface LookTap { void onPcm(ByteBuffer pcm, int size); }

    /**
     * Builder for ScreenRecordingPipeline
     */
    public static class Builder {
        private Context context;
        private WatermarkInfoProvider watermarkInfoProvider;
        private int screenWidth;
        private int screenHeight;
        private int screenDensity;
        private boolean fill;
        private int videoFramerate = Constants.DEFAULT_SCREEN_RECORDING_FPS;
        private int videoBitrate;
        private boolean enableAudio = false;
        private String audioSource = Constants.AUDIO_SOURCE_MIC;
        private String outputFilePath;
        private FileDescriptor outputFd;
        private MediaProjection mediaProjection;
        private long maxFileSizeBytes = Long.MAX_VALUE;
        private SegmentCallback segmentCallback;
        private RecordingClock recordingClock;
        @Nullable private VirtualDisplay display;

        /** The screen as an earlier pipeline had it: Android lets a permission make only one. */
        public Builder setDisplay(@Nullable VirtualDisplay display) {
            this.display = display;
            return this;
        }

        public Builder(Context context) {
            this.context = context.getApplicationContext();
        }
        
        public Builder setWatermarkInfoProvider(WatermarkInfoProvider provider) {
            this.watermarkInfoProvider = provider;
            return this;
        }
        
        public Builder setScreenDimensions(int width, int height, int density) {
            this.screenWidth = width;
            this.screenHeight = height;
            this.screenDensity = density;
            return this;
        }
        
        /** Fill a film of another shape than the screen, cutting off what does not fit; else all of the screen, black around it. */
        public Builder setFill(boolean fill) {
            this.fill = fill;
            return this;
        }

        public Builder setVideoConfig(int framerate, int bitrate) {
            this.videoFramerate = framerate;
            this.videoBitrate = bitrate;
            return this;
        }
        
        public Builder setEnableAudio(boolean enable) {
            this.enableAudio = enable;
            return this;
        }
        
        /**
         * Set the audio source type for recording.
         * @param source One of Constants.AUDIO_SOURCE_MIC, AUDIO_SOURCE_INTERNAL, or AUDIO_SOURCE_NONE
         */
        public Builder setAudioSource(String source) {
            this.audioSource = source;
            return this;
        }
        
        public Builder setOutputFile(String filePath) {
            this.outputFilePath = filePath;
            return this;
        }
        
        public Builder setOutputFileDescriptor(FileDescriptor fd) {
            this.outputFd = fd;
            return this;
        }
        
        public Builder setMediaProjection(MediaProjection projection) {
            this.mediaProjection = projection;
            return this;
        }

        /**
         * Enable auto-splitting when file size reaches this limit.
         * @param maxBytes Maximum bytes per segment. Set to 0 or negative to disable.
         * @param callback Called to provide the next output file when rollover is needed.
         */
        public Builder setMaxFileSize(long maxBytes, SegmentCallback callback) {
            this.maxFileSizeBytes = maxBytes;
            this.segmentCallback = callback;
            return this;
        }

        /**
         * Injects the shared {@link RecordingClock} (dual-stream). When omitted the
         * pipeline creates its own private clock and behaves exactly as before.
         */
        public Builder setRecordingClock(RecordingClock clock) {
            this.recordingClock = clock;
            return this;
        }

        public ScreenRecordingPipeline build() throws IOException {
            if (screenWidth <= 0 || screenHeight <= 0) {
                throw new IllegalArgumentException("Screen dimensions must be positive");
            }
            if (mediaProjection == null) {
                throw new IllegalArgumentException("MediaProjection is required");
            }
            if (outputFilePath == null && outputFd == null) {
                throw new IllegalArgumentException("Output file path or descriptor required");
            }
            
            return new ScreenRecordingPipeline(this);
        }
    }
    
    private ScreenRecordingPipeline(Builder builder) throws IOException {
        this.context = builder.context;
        this.watermarkInfoProvider = builder.watermarkInfoProvider;
        
        // Store original screen dimensions for VirtualDisplay (to avoid black bars)
        this.displayWidth = builder.screenWidth;
        this.displayHeight = builder.screenHeight;
        
        // Start with a same-as-screen-aspect encoder size; actual size may be adjusted
        // during encoder initialization based on codec capabilities.
        int[] initialEncoder = computeScaledSizeMaintainingAspect(displayWidth, displayHeight, 1.0f);
        this.screenWidth = initialEncoder[0];
        this.screenHeight = initialEncoder[1];
        
        // FLog.d(TAG, "Display dimensions: " + this.displayWidth + "x" + this.displayHeight);
        // FLog.d(TAG, "Encoder dimensions: " + this.screenWidth + "x" + this.screenHeight);
        
        this.screenDensity = builder.screenDensity;
        this.fill = builder.fill;
        this.videoFramerate = builder.videoFramerate;
        this.videoBitrate = builder.videoBitrate;
        this.enableAudio = builder.enableAudio;
        this.audioSource = builder.audioSource;
        this.outputFilePath = builder.outputFilePath;
        this.outputFd = builder.outputFd;
        this.mediaProjection = builder.mediaProjection;
        this.maxFileSizeBytes = builder.maxFileSizeBytes;
        this.segmentCallback = builder.segmentCallback;
        this.currentOutputFilePath = builder.outputFilePath;
        this.currentOutputFd = builder.outputFd;
        this.virtualDisplay = builder.display;
        this.recordingClock = builder.recordingClock != null
                ? builder.recordingClock
                : new RecordingClock();

        initialize();
    }
    
    /**
     * Round dimension to nearest multiple of 16 (required for H.264 encoding)
     */
    private static int roundToMultipleOf16(int dimension) {
        return com.fadcam.fadrec.RecordingGeometry.wholeBlocks(dimension);
    }
    
    /**
     * Returns an encoder size that maintains the screen aspect ratio.
     * This prevents letterboxing/pillarboxing caused by aspect mismatch.
     */
    private static int[] computeScaledSizeMaintainingAspect(int displayWidth, int displayHeight, float scale) {
        int width = roundToMultipleOf16(Math.max(16, Math.round(displayWidth * scale)));
        int height = roundToMultipleOf16(Math.max(16, Math.round(displayHeight * scale)));

        // Clamp to a minimum reasonable size.
        width = Math.max(320, width);
        height = Math.max(320, height);

        return new int[]{width, height};
    }

    /**
     * Candidate encoder sizes to try for hardware codec. We keep aspect ratio identical,
     * and scale down progressively for devices with strict HW limits.
     */
    private static int[][] buildEncoderSizeCandidates(int displayWidth, int displayHeight) {
        float[] scales = new float[]{1.0f, 0.9f, 0.8f, 0.7f, 0.6f, 0.5f};
        int[][] candidates = new int[scales.length][2];
        for (int i = 0; i < scales.length; i++) {
            candidates[i] = computeScaledSizeMaintainingAspect(displayWidth, displayHeight, scales[i]);
        }
        return candidates;
    }
    
    /**     * Initialize all encoding components
     */
    private void initialize() throws IOException {
        // FLog.d(TAG, "Initializing ScreenRecordingPipeline: " + screenWidth + "x" + screenHeight + 
        //     "@" + videoFramerate + "fps, bitrate=" + videoBitrate);
        
        // Create encoding threads
        videoEncodingThread = new HandlerThread("ScreenVideoEncoding");
        videoEncodingThread.start();
        videoEncodingHandler = new Handler(videoEncodingThread.getLooper());
        
        if (enableAudio) {
            audioEncodingThread = new HandlerThread("ScreenAudioEncoding");
            audioEncodingThread.start();
            audioEncodingHandler = new Handler(audioEncodingThread.getLooper());
        }
        
        // Initialize muxer
        initializeMuxer();
        
        // Initialize video encoder (must run before GL init — encoderInputSurface required)
        initializeVideoEncoder();

        // Initialize GL watermark renderer (uses encoderInputSurface as the GL output target)
        initializeGLRenderer();

        // Initialize audio encoder if enabled
        if (enableAudio) {
            initializeAudioEncoder();
        }
        
        // FLog.d(TAG, "ScreenRecordingPipeline initialized successfully");
    }
    
    /**
     * Initialize FragmentedMp4Muxer for crash-safe recording
     */
    private void initializeMuxer() throws IOException {
        if (currentOutputFd != null) {
            mediaMuxer = new FragmentedMp4MuxerWrapper(currentOutputFd);
        } else {
            mediaMuxer = new FragmentedMp4MuxerWrapper(currentOutputFilePath);
        }
        mediaMuxer.leads(recordingClock.zero());
        if (segmentNumber > 1) mediaMuxer.goesOn();
        mediaMuxer.setWriteFailureListener(writeFailureListener);
    }
    
    /**
     * Initialize MediaCodec video encoder
     */
    private void initializeVideoEncoder() throws IOException {
        IOException lastException = null;

        int[][] candidates = buildEncoderSizeCandidates(displayWidth, displayHeight);
        FLog.i(TAG, "Encoder init start: display=" + displayWidth + "x" + displayHeight
                + " preferSoftware=" + preferSoftwareAvcEncoder);

        if (!preferSoftwareAvcEncoder) {
            // First-start churn was coming from retrying hardware across many resolutions.
            // Try hardware only once at the native-sized target. If it fails, prefer software
            // for the rest of this process lifetime.
            int candidateWidth = candidates[0][0];
            int candidateHeight = candidates[0][1];
            MediaCodec encoder = null;
            try {
                encoder = MediaCodec.createEncoderByType(VIDEO_MIME_TYPE);
                configureVideoEncoder(encoder, false, candidateWidth, candidateHeight);

                videoEncoder = encoder;
                screenWidth = candidateWidth;
                screenHeight = candidateHeight;

                FLog.i(TAG, "Hardware H.264 encoder initialized: " + screenWidth + "x" + screenHeight);
                return;
            } catch (Exception e) {
                if (encoder != null) encoder.release();
                lastException = new IOException("Hardware encoder failed for " + candidateWidth + "x" + candidateHeight, e);
                preferSoftwareAvcEncoder = true;
                FLog.w(TAG, "Hardware encoder failed for " + candidateWidth + "x" + candidateHeight + ": " + e.getMessage());
            }
        }

        // Fallback to software encoder (more flexible). Prefer the largest (scale 1.0) size.
        String softwareCodecName = findSoftwareAvcEncoderName();
        FLog.i(TAG, "Falling back to software AVC encoder: " + softwareCodecName);
        for (int i = 0; i < candidates.length; i++) {
            int candidateWidth = candidates[i][0];
            int candidateHeight = candidates[i][1];
            MediaCodec encoder = null;
            try {
                encoder = softwareCodecName != null
                        ? MediaCodec.createByCodecName(softwareCodecName)
                        : MediaCodec.createEncoderByType(VIDEO_MIME_TYPE);
                configureVideoEncoder(encoder, true, candidateWidth, candidateHeight);

                videoEncoder = encoder;
                screenWidth = candidateWidth;
                screenHeight = candidateHeight;

                FLog.i(TAG, "Software H.264 encoder initialized: " + screenWidth + "x" + screenHeight);
                return;
            } catch (Exception e) {
                if (encoder != null) encoder.release();
                lastException = new IOException("Software encoder failed for " + candidateWidth + "x" + candidateHeight, e);
                FLog.w(TAG, "Software encoder failed for " + candidateWidth + "x" + candidateHeight + ": " + e.getMessage());
            }
        }

        throw new IOException("Failed to initialize video encoder (tried hardware and software)", lastException);
    }

    @Nullable
    private String findSoftwareAvcEncoderName() {
        try {
            MediaCodecList codecList = new MediaCodecList(MediaCodecList.ALL_CODECS);
            for (MediaCodecInfo info : codecList.getCodecInfos()) {
                if (!info.isEncoder()) {
                    continue;
                }
                for (String type : info.getSupportedTypes()) {
                    if (VIDEO_MIME_TYPE.equalsIgnoreCase(type) && info.isSoftwareOnly()) {
                        return info.getName();
                    }
                }
            }
        } catch (Exception e) {
            FLog.w(TAG, "Failed to enumerate software AVC encoders: " + e.getMessage());
        }
        return "OMX.google.h264.encoder";
    }
    
    /**
     * Resolves the encoder GOP length in seconds: {@link #PREF_KEY_IFRAME_INTERVAL_S} if the
     * user/support has set an override in SharedPreferences, else {@link #VIDEO_IFRAME_INTERVAL_DEFAULT}.
     * Clamped to a sane range so a bad override can't produce a degenerate GOP.
     */
    private int resolveIFrameInterval() {
        try {
            int v = context.getSharedPreferences(Constants.PREFS_NAME, Context.MODE_PRIVATE)
                    .getInt(PREF_KEY_IFRAME_INTERVAL_S, VIDEO_IFRAME_INTERVAL_DEFAULT);
            return Math.max(1, Math.min(10, v));
        } catch (Exception e) {
            return VIDEO_IFRAME_INTERVAL_DEFAULT;
        }
    }

    /**
     * Configure video encoder with proper settings
     */
    private void configureVideoEncoder(MediaCodec encoder, boolean isSoftware, int width, int height) throws IOException {
        long displayPixels = (long) displayWidth * (long) displayHeight;
        long encoderPixels = (long) width * (long) height;
        int effectiveBitrate = videoBitrate;
        if (displayPixels > 0 && encoderPixels > 0) {
            effectiveBitrate = (int) Math.max(500_000L, (videoBitrate * encoderPixels) / displayPixels);
        }

        MediaFormat format = MediaFormat.createVideoFormat(VIDEO_MIME_TYPE, width, height);
        format.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface);
        format.setInteger(MediaFormat.KEY_BIT_RATE, effectiveBitrate);
        format.setInteger(MediaFormat.KEY_FRAME_RATE, videoFramerate);
        format.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, resolveIFrameInterval());

        // Baseline profile for maximum compatibility
        format.setInteger(MediaFormat.KEY_PROFILE, MediaCodecInfo.CodecProfileLevel.AVCProfileBaseline);

        // Bitrate mode: VBR for quality, CBR for consistent bitrate
        format.setInteger(MediaFormat.KEY_BITRATE_MODE, MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_VBR);

        // FLog.d(TAG, String.format("Configuring %s encoder: %dx%d @%dfps, bitrate=%d, mode=VBR",
        //     isSoftware ? "software" : "hardware", width, height, videoFramerate, effectiveBitrate));

        try {
            encoder.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
        } catch (RuntimeException refused) {
            // Android 11 and older refuse a profile that comes without a level, some phones the bitrate mode: ask plainly.
            FLog.w(TAG, "Encoder refused the full format at " + width + "x" + height + ", asking plainly: " + refused.getMessage());
            encoder.reset();
            MediaFormat plain = MediaFormat.createVideoFormat(VIDEO_MIME_TYPE, width, height);
            plain.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface);
            plain.setInteger(MediaFormat.KEY_BIT_RATE, effectiveBitrate);
            plain.setInteger(MediaFormat.KEY_FRAME_RATE, videoFramerate);
            plain.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, resolveIFrameInterval());
            encoder.configure(plain, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
        }
        encoderInputSurface = encoder.createInputSurface();
    }
    
    /**
     * Initialize OpenGL watermark renderer pipeline.
     * <p>
     * Creates a GL thread, initialises {@link GLWatermarkRenderer} with the encoder input
     * surface, and obtains the surface that {@link VirtualDisplay} should write screen frames
     * into ({@link #glScreenInputSurface}).  The renderer then applies watermarks on every
     * frame and outputs the composited result to the MediaCodec encoder surface.
     * <p>
     * Falls back gracefully to direct encoding (without watermarks) if GL setup fails.
     */
    private void initializeGLRenderer() {
        glRenderThread = new HandlerThread("ScreenGLRender");
        glRenderThread.start();
        glRenderHandler = new Handler(glRenderThread.getLooper());

        final CountDownLatch initLatch = new CountDownLatch(1);
        final Throwable[] initError = new Throwable[1];

        glRenderHandler.post(() -> {
            try {
                // orientation="portrait", sensorOrientation=0:
                // For screen capture the VirtualDisplay SurfaceTexture already provides the
                // correct coordinate transform via getTransformMatrix().  The "portrait" path
                // in GLWatermarkRenderer uses that texMatrix as-is, which is exactly what we
                // need — no extra rotation or flip should be applied to screen content.
                glWatermarkRenderer = new GLWatermarkRenderer(
                        context, encoderInputSurface, "portrait", 0, screenWidth, screenHeight, true);

                glWatermarkRenderer.setStamps(recordingClock::stamp);
                glWatermarkRenderer.initializeEGL();
                DisplayManager dm = (DisplayManager) context.getSystemService(Context.DISPLAY_SERVICE);
                if (dm != null) followScreenShape(dm);      // so that the very first picture is laid in right

                // The surface returned here is backed by GLWatermarkRenderer's internal
                // SurfaceTexture (cameraSurfaceTexture). VirtualDisplay will write compressed
                // screen frames into it, and the GL render loop reads them back via
                // updateTexImage(), applies watermarks, and pushes the result to the encoder.
                glScreenInputSurface = glWatermarkRenderer.getCameraInputSurface();
                if (glScreenInputSurface == null || !glScreenInputSurface.isValid()) {
                    throw new RuntimeException("GLWatermarkRenderer returned an invalid camera input surface");
                }

                // Apply initial watermark text so the first frame is already watermarked.
                if (watermarkInfoProvider != null) {
                    try {
                        String text = watermarkInfoProvider.getWatermarkText();
                        glWatermarkRenderer.setWatermarkText(text != null ? text : "");
                    } catch (Exception e) {
                        FLog.w(TAG, "Failed to apply initial watermark text", e);
                    }
                }

                // Frame-available callback is invoked on the GL handler thread (same Looper
                // that GLWatermarkRenderer's SurfaceTexture listener uses).  We post
                // renderRunnable via the same handler to keep all GL operations serial.
                glWatermarkRenderer.setOnFrameAvailableListener(() -> {
                    if (!isStopped && isRecording
                            && renderRunnableQueued.compareAndSet(false, true)) {
                        glRenderHandler.post(renderRunnable);
                    }
                });

                glInitialized = true;
                FLog.d(TAG, "GL watermark renderer ready: " + screenWidth + "x" + screenHeight);
            } catch (Throwable t) {
                initError[0] = t;
                FLog.e(TAG, "GL renderer init failed — falling back to direct encoding", t);
            } finally {
                initLatch.countDown();
            }
        });

        try {
            // It goes on the moment it is ready. A busy phone may need seconds; giving up means a film without Fill, without
            // turning and without a watermark. This is the recorder's own thread, nobody's touch waits for it.
            if (!initLatch.await(10, TimeUnit.SECONDS)) {
                FLog.e(TAG, "GL renderer init timed out — falling back to direct encoding");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            FLog.w(TAG, "GL renderer init interrupted");
        }

        if (!glInitialized) {
            cleanupGLRenderer();
        }
    }

    /**
     * Release GL renderer resources. Safe to call even if GL was never fully initialised.
     */
    private void cleanupGLRenderer() {
        glInitialized = false;
        glScreenInputSurface = null;
        if (glWatermarkRenderer != null) {
            try {
                glWatermarkRenderer.release();
            } catch (Exception e) {
                FLog.w(TAG, "Error releasing GL renderer", e);
            }
            glWatermarkRenderer = null;
        }
        if (glRenderThread != null) {
            glRenderThread.quitSafely();
            glRenderThread = null;
        }
        glRenderHandler = null;
    }

    /**
     * Initialize audio recording and encoding
     */
    private void initializeAudioEncoder() throws IOException {
        try {
            // Audio format configuration
            int sampleRate = Constants.DEFAULT_AUDIO_SAMPLING_RATE;
            int channelConfig = AudioFormat.CHANNEL_IN_MONO;
            int audioFormat = AudioFormat.ENCODING_PCM_16BIT;
            
            // Calculate buffer size
            int minBufferSize = AudioRecord.getMinBufferSize(sampleRate, channelConfig, audioFormat);
            int bufferSize = Math.max(minBufferSize * 2, sampleRate * 2);     // a second
            
            // Create AudioRecord based on audio source type
            if (Constants.AUDIO_SOURCE_INTERNAL.equals(audioSource)
                    && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                // Internal/device audio via AudioPlaybackCapture (API 29+)
                AudioPlaybackCaptureConfiguration playbackConfig =
                    new AudioPlaybackCaptureConfiguration.Builder(mediaProjection)
                        .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
                        .addMatchingUsage(AudioAttributes.USAGE_GAME)
                        .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN)
                        .build();
                
                audioRecord = new AudioRecord.Builder()
                    .setAudioPlaybackCaptureConfig(playbackConfig)
                    .setAudioFormat(new AudioFormat.Builder()
                        .setEncoding(audioFormat)
                        .setSampleRate(sampleRate)
                        .setChannelMask(AudioFormat.CHANNEL_IN_MONO)
                        .build())
                    .setBufferSizeInBytes(bufferSize)
                    .build();
                
                onItsWayNanos = 60_000_000L + ("Bluetooth".equals(com.fadcam.ui.faditor.audio.AudioLatency.activeRouteName(context)) ? 180_000_000L : 0);
                FLog.d(TAG, "AudioRecord initialized with AudioPlaybackCapture (internal audio)");
            } else {
                preferredMic = com.fadcam.media.Microphone.chosen(context);
                isBtSco = com.fadcam.media.Microphone.bluetooth(preferredMic);
                android.media.AudioManager am = (android.media.AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
                if (isBtSco && am != null) {
                    am.startBluetoothSco();
                    am.setBluetoothScoOn(true);
                    FLog.i(TAG, "FadRec: BT SCO started for external mic");
                }
                audioRecord = openMic(false);
            }
            
            if (audioRecord.getState() != AudioRecord.STATE_INITIALIZED) {
                throw new IOException("AudioRecord not initialized - source: " + audioSource);
            }
            
            // Create audio encoder (AAC)
            MediaFormat audioFormat_encoder = MediaFormat.createAudioFormat(
                MediaFormat.MIMETYPE_AUDIO_AAC, sampleRate, 1);
            audioFormat_encoder.setInteger(MediaFormat.KEY_AAC_PROFILE, 
                MediaCodecInfo.CodecProfileLevel.AACObjectLC);
            audioFormat_encoder.setInteger(MediaFormat.KEY_BIT_RATE, Constants.DEFAULT_AUDIO_BITRATE);
            audioFormat_encoder.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384);
            
            audioEncoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC);
            audioEncoder.configure(audioFormat_encoder, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
            soundRunUpUs = com.fadcam.ui.faditor.export.EncoderDelay.known(context, audioEncoder.getName(), Constants.DEFAULT_AUDIO_SAMPLING_RATE, 1)
                    * 1_000_000L / Constants.DEFAULT_AUDIO_SAMPLING_RATE;
            
            FLog.d(TAG, "Audio encoder initialized: AAC, " + sampleRate + "Hz, source=" + audioSource);
            
        } catch (IOException e) {
            FLog.e(TAG, "Failed to initialize audio encoder (source: " + audioSource + ")", e);
            throw e;
        }
    }
    
    
    /** @param any not only the microphone the person chose: that one gives nothing */
    private AudioRecord openMic(boolean any) {
        int rate = Constants.DEFAULT_AUDIO_SAMPLING_RATE;
        int least = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
        AudioRecord mic = new AudioRecord.Builder()
                .setAudioSource(MediaRecorder.AudioSource.MIC)
                .setAudioFormat(new AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(rate)
                        .setChannelMask(AudioFormat.CHANNEL_IN_MONO)
                        .build())
                .setBufferSizeInBytes(Math.max(least * 2, rate * 2))     // a second
                .build();
        android.media.AudioDeviceInfo chosen = any ? null : preferredMic;
        if (chosen != null) {
            boolean routed = mic.setPreferredDevice(chosen);
            FLog.i(TAG, "Microphone " + chosen.getProductName() + ": " + (routed ? "chosen" : "could not be chosen"));
        } else {
            FLog.i(TAG, "Using the phone's own microphone");
        }
        return mic;
    }

    /** The sound thread's second try: lets go of the microphone that gives nothing and opens one afresh. */
    private AudioRecord reopenMic(boolean any) {
        AudioRecord old = audioRecord;
        audioRecord = null;
        if (old != null) old.release();
        AudioRecord fresh = openMic(any);
        audioRecord = fresh;
        fresh.startRecording();
        return fresh;
    }

    /** How many pictures have been handed to this recording's file. */
    public long picturesWritten() {
        return picturesWritten;
    }

    /** Hands over the screen, so that a take begun again after this one stops can go on showing it. */
    @Nullable public VirtualDisplay giveUpDisplay() {
        VirtualDisplay d = virtualDisplay;
        virtualDisplay = null;
        if (d != null) d.setSurface(null);
        return d;
    }

    /**
     * Start recording
     */
    public void startRecording() throws IOException {
        if (isRecording) {
            FLog.w(TAG, "Already recording");
            return;
        }
        
        // FLog.d(TAG, "Starting screen recording");
        
        // Start encoders
        videoEncoder.start();
        if (enableAudio && audioEncoder != null) {
            audioEncoder.start();
            audioRecord.startRecording();
        }
        
        // Create VirtualDisplay
        createVirtualDisplay();
        refreshPreviewVirtualDisplay();
        startFollowingTurns();
        
        // Start timestamp tracking — drives the shared clock's primary stream.
        recordingClock.start();

        isRecording = true;
        isStopped = false;
        filmless = com.fadcam.media.FilmWatch.filmless();
        
        // Start encoding loops
        startVideoEncodingLoop();
        if (enableAudio) {
            startAudioRecordingLoop();
            startAudioEncodingLoop();
        }
        if (glInitialized) glRenderHandler.postDelayed(stillScreen, STILL_MS);
        
        // FLog.d(TAG, "Screen recording started");
    }
    
    private static final long STILL_MS = 1000L;

    /**
     * A still screen gives no pictures. It is drawn again after a second without one, or the film has pieces with nothing to see:
     * Android's own player takes such a piece for the end of the film, and the last picture says nothing of how long it stood.
     */
    private final Runnable stillScreen = new Runnable() {
        @Override public void run() {
            GLWatermarkRenderer r = glWatermarkRenderer;
            Handler h = glRenderHandler;       // the take may be stopped, and both let go of, while this draws
            if (isStopped || !isRecording || r == null || h == null) return;
            long still = recordingClock.sinceDrawnMs();
            if (still >= STILL_MS && !recordingClock.isPaused()) {
                try {
                    r.renderFrame(true);
                } catch (RuntimeException e) {
                    FLog.w(TAG, "The still screen could not be drawn again", e);
                }
                still = 0;
            }
            h.postDelayed(this, Math.max(100, STILL_MS - still));
        }
    };

    /**
     * Follow the screen turning: each time its shape stops (or starts again) matching the file's, the capture is resized
     * to the screen's shape at the file's own pixels and laid sideways into the file. Needs the GL renderer (the direct
     * path cannot turn a picture); without it the old behaviour stays.
     */
    private void startFollowingTurns() {
        if (!glInitialized || glRenderHandler == null || glWatermarkRenderer == null) {
            FLog.w(TAG, "Turned screen: no GL renderer, a turned screen will be fitted as before");
            return;
        }
        final DisplayManager dm = (DisplayManager) context.getSystemService(Context.DISPLAY_SERVICE);
        if (dm == null) return;
        turnListener = new DisplayManager.DisplayListener() {
            @Override public void onDisplayAdded(int displayId) {}
            @Override public void onDisplayRemoved(int displayId) {}
            @Override public void onDisplayChanged(int displayId) {
                if (displayId == android.view.Display.DEFAULT_DISPLAY) followScreenShape(dm);
            }
        };
        dm.registerDisplayListener(turnListener, glRenderHandler);
        // The change notice can come while the screen still reads upright, with none after it (emulator run of
        // 941a41904): a look every half second as well, which costs one small read when nothing changed.
        final Handler h = glRenderHandler;
        turnPoll = new Runnable() {
            @Override public void run() {
                if (turnPoll != this) return;
                followScreenShape(dm);
                h.postDelayed(this, TURN_POLL_MS);
            }
        };
        h.post(turnPoll);
    }

    private static final long TURN_POLL_MS = 500L;
    @Nullable private volatile Runnable turnPoll;   // set on the recording thread, read on the GL thread

    /** On the GL thread: match the capture to the screen's current shape. */
    private void followScreenShape(DisplayManager dm) {
        if (isStopped || glWatermarkRenderer == null) return;
        android.view.Display d = dm.getDisplay(android.view.Display.DEFAULT_DISPLAY);
        if (d == null) return;
        android.util.DisplayMetrics m = new android.util.DisplayMetrics();
        d.getRealMetrics(m);
        boolean sideways = com.fadcam.fadrec.TurnedScreen.sideways(screenWidth, screenHeight, m.widthPixels, m.heightPixels);
        int[] cap = com.fadcam.fadrec.TurnedScreen.captureSize(screenWidth, screenHeight, m.widthPixels, m.heightPixels, fill);
        // A phone that unfolds has another shape without being turned.
        if (screenSideways != null && screenSideways == sideways && java.util.Arrays.equals(cap, captured)) return;
        screenSideways = sideways;
        captured = cap;
        turnTally.at(System.currentTimeMillis(), sideways);
        glWatermarkRenderer.setScreenTurned(sideways, cap[0], cap[1]);
        try {
            if (virtualDisplay != null) reshape(cap[0], cap[1]);
        } catch (Exception e) {
            FLog.w(TAG, "Turned screen: could not resize the capture", e);
        }
        FLog.i(TAG, "Turned screen: screen " + m.widthPixels + "x" + m.heightPixels + " in a " + screenWidth + "x"
                + screenHeight + " file: " + "captured at " + cap[0] + "x" + cap[1]
                + (sideways ? ", laid sideways" : ", upright") + (fill ? ", filled" : ""));
    }

    /**
     * The running capture gets another shape. Up to Android 12 the system goes on drawing in the space both shapes share,
     * so a turned screen was squeezed into half of the film with black beside it (seen on Android 11). A capture that is let
     * go for a moment is set up afresh in its new shape; Android 13 does it right by itself.
     */
    private void reshape(int w, int h) {
        VirtualDisplay v = virtualDisplay;
        boolean afresh = android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.TIRAMISU && glScreenInputSurface != null;
        if (afresh) v.setSurface(null);
        v.resize(w, h, screenDensity);
        if (!afresh) return;
        glRenderHandler.postDelayed(() -> {
            // Not when the take has ended or rests meanwhile: then the capture is somebody else's.
            if (isStopped || virtualDisplay != v || glScreenInputSurface == null) return;
            try {
                v.setSurface(glScreenInputSurface);
            } catch (Exception e) {
                FLog.w(TAG, "Turned screen: could not take the capture up again", e);
            }
        }, LET_GO_MS);
    }

    /** Long enough for the system to see the capture let go; two changes at once it takes for none. */
    private static final long LET_GO_MS = 80L;

    private void stopFollowingTurns() {
        if (turnPoll != null && glRenderHandler != null) glRenderHandler.removeCallbacks(turnPoll);
        turnPoll = null;
        if (turnListener == null) return;
        DisplayManager dm = (DisplayManager) context.getSystemService(Context.DISPLAY_SERVICE);
        if (dm != null) dm.unregisterDisplayListener(turnListener);
        turnListener = null;
    }

    /**
     * A finished file (or segment) that was sideways for most of its length gets the rotation tag, so it plays upright.
     * Runs after its muxer has stopped. The descriptor stays open (it belongs to the service).
     */
    private void tagIfMostlySideways(int turn, @Nullable String path, @Nullable FileDescriptor fd) {
        if (turn == 0) return;
        try {
            int n;
            if (path != null) {
                try (java.io.RandomAccessFile f = new java.io.RandomAccessFile(path, "rw")) {
                    n = com.fadcam.fadrec.Mp4Rotation.setRotation(f.getChannel(), turn);
                }
            } else if (fd != null) {
                // Not closed: closing a stream made from a descriptor would close the service's descriptor.
                java.io.FileInputStream in = new java.io.FileInputStream(fd);
                java.io.FileOutputStream out = new java.io.FileOutputStream(fd);
                n = com.fadcam.fadrec.Mp4Rotation.setRotation(in.getChannel(), out.getChannel(), turn);
            } else {
                return;
            }
            FLog.i(TAG, "Turned screen: mostly sideways (" + turnTally.sidewaysMs() + " ms sideways, " + turnTally.uprightMs()
                    + " ms upright): tagged to play turned " + turn + " (" + n + " track)");
        } catch (Exception e) {
            FLog.w(TAG, "Turned screen: could not tag the file to play turned", e);
        }
    }

    /**
     * Create VirtualDisplay for screen capture.
     * <p>
     * When the GL watermark renderer is active, frames are sent to
     * {@link #glScreenInputSurface} (the renderer's internal SurfaceTexture).  The renderer
     * then composites watermarks and pushes the result to the MediaCodec encoder surface.
     * If GL initialisation failed we fall back to writing directly to the encoder surface.
     */
    private void createVirtualDisplay() {
        // Route screen frames through the GL watermark renderer when available.
        Surface targetSurface = (glInitialized && glScreenInputSurface != null
                && glScreenInputSurface.isValid())
                ? glScreenInputSurface
                : encoderInputSurface;

        int[] cap = glInitialized ? captured : null;
        int across = cap != null ? cap[0] : screenWidth, down = cap != null ? cap[1] : screenHeight;
        if (virtualDisplay != null) {
            virtualDisplay.resize(across, down, screenDensity);
            virtualDisplay.setSurface(targetSurface);
            return;
        }
        virtualDisplay = mediaProjection.createVirtualDisplay(
                "ScreenRecording",
                across,
                down,
                screenDensity,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                targetSurface,
                null,
                null);

        FLog.d(TAG, "VirtualDisplay created: " + across + "x" + down
                + " (GL=" + glInitialized + ")");
    }

    /**
     * Attach or detach the live-preview surface.
     * <p>
     * Delegates to {@link GLWatermarkRenderer#setPreviewSurface(Surface)} on the GL thread
     * so every watermarked frame is written to both the encoder surface and the preview
     * TextureView.
     *
     * @param surface preview surface, or {@code null} to stop preview
     * @param width   surface width (informational)
     * @param height  surface height (informational)
     */
    public synchronized void setPreviewSurface(@Nullable Surface surface, int width, int height) {
        previewSurface = surface;
        previewSurfaceWidth = width;
        previewSurfaceHeight = height;

        if (glRenderHandler != null) {
            final Surface surf = surface;
            glRenderHandler.post(() -> {
                if (glWatermarkRenderer != null) {
                    glWatermarkRenderer.setPreviewSurface(surf);
                }
            });
        }
    }

    /**
     * No-op: the VirtualDisplay always writes to {@link #glScreenInputSurface}.
     * Preview is rendered as a side-output by {@link GLWatermarkRenderer}.
     */
    private void refreshPreviewVirtualDisplay() {
        // GL pipeline: nothing to switch.
    }
    
    /**
     * Start video encoding loop
     */
    private void startVideoEncodingLoop() {
        videoEncodingHandler.post(new Runnable() {
            @Override
            public void run() {
                if (isStopped || !isRecording) {
                    return;
                }
                
                drainVideoEncoder(false);
                
                // Continue loop
                if (isRecording && !isStopped) {
                    videoEncodingHandler.postDelayed(this, 10);
                }
            }
        });
    }
    
    /**
     * Drain video encoder output.
     * <p>
     * Synchronised on {@link #encoderDrainLock} to prevent concurrent access from the
     * video-encoding poll thread and the stop / release thread.
     */
    private void drainVideoEncoder(boolean endOfStream) {
        synchronized (encoderDrainLock) {
        if (filmless) return;
        if (endOfStream) {
            videoEncoder.signalEndOfInputStream();
        }

        MediaCodec.BufferInfo bufferInfo = new MediaCodec.BufferInfo();

        while (true) {
            int outputBufferIndex = videoEncoder.dequeueOutputBuffer(bufferInfo, 0);

            if (outputBufferIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                // Muxer setup
                MediaFormat newFormat = videoEncoder.getOutputFormat();
                cachedVideoFormat = newFormat; // Cache for rollover
                file.lock.lock();
                try {
                    videoTrackIndex = mediaMuxer.addTrack(newFormat);
                    tryStartMuxer();
                } finally {
                    file.lock.unlock();
                }

            } else if (outputBufferIndex >= 0) {
                ByteBuffer outputBuffer = videoEncoder.getOutputBuffer(outputBufferIndex);

                if ((bufferInfo.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0) {
                    bufferInfo.size = 0;
                }

                boolean whole = (bufferInfo.flags & MediaCodec.BUFFER_FLAG_KEY_FRAME) != 0;
                long at = bufferInfo.size > 0 ? recordingClock.videoPtsUs(bufferInfo.presentationTimeUs) : -1;
                if (at >= 0 && needsWhole && !whole) {
                    askForWhole();
                    at = -1;
                } else if (at >= 0) needsWhole = false;
                else if (bufferInfo.size > 0) needsWhole = true;
                if (at >= 0) {
                    bufferInfo.presentationTimeUs = at;

                    outputBuffer.position(bufferInfo.offset);
                    outputBuffer.limit(bufferInfo.offset + bufferInfo.size);

                    if (!muxerStarted) {
                        if (held.size() < MOST_HELD) held.add(new HeldPicture(outputBuffer, bufferInfo));
                        videoEncoder.releaseOutputBuffer(outputBufferIndex, false);
                        if ((bufferInfo.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break;
                        continue;
                    }
                    writeHeld();
                    if (whole && awaitingKeyframeForRollover) {     // this picture begins the next file
                        FLog.d(TAG, "Size limit reached, rolling over segment");
                        awaitingKeyframeForRollover = false;
                        rolloverSegment();
                    }
                    file.lock.lock();
                    try {
                        if (muxerStarted) mediaMuxer.writeSampleData(videoTrackIndex, outputBuffer, bufferInfo);
                    } finally {
                        file.lock.unlock();
                    }
                    picturesWritten++;

                    // Track segment bytes for auto-splitting
                    segmentBytesWritten += bufferInfo.size;
                    lastVideoSegmentBytes += bufferInfo.size;

                    // Check if we need to split the segment due to size
                    if (shouldSplitSegment()) {
                        awaitingKeyframeForRollover = true;
                        askForWhole();
                    }
                }

                videoEncoder.releaseOutputBuffer(outputBufferIndex, false);

                if ((bufferInfo.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                    break;
                }
            } else {
                break;
            }
        }
        writeHeld();
        } // end synchronized (encoderDrainLock)
    }

    /** The next picture the encoder makes can be shown without the ones before it. */
    private void askForWhole() {
        try {
            android.os.Bundle ask = new android.os.Bundle();
            ask.putInt(MediaCodec.PARAMETER_KEY_REQUEST_SYNC_FRAME, 0);
            videoEncoder.setParameters(ask);
        } catch (RuntimeException e) {
            FLog.w(TAG, "Could not ask for a whole picture; the next regular one will do", e);
        }
    }

    /** Once the file is open: the pictures that waited for it. */
    private void writeHeld() {
        while (muxerStarted && !held.isEmpty()) {
            HeldPicture p = held.poll();
            file.lock.lock();
            try {
                mediaMuxer.writeSampleData(videoTrackIndex, p.data, p.info);
            } finally {
                file.lock.unlock();
            }
            picturesWritten++;
            segmentBytesWritten += p.info.size;
            lastVideoSegmentBytes += p.info.size;
        }
    }
    
    /**
     * Start audio recording loop
     */
    private void startAudioRecordingLoop() {
        audioRecordingThread = new Thread(() -> {
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_URGENT_AUDIO);
            
            ByteBuffer audioBuffer = ByteBuffer.allocateDirect(16384);
            byte[] sound = new byte[16384];
            boolean fromMic = !Constants.AUDIO_SOURCE_INTERNAL.equals(audioSource) || Build.VERSION.SDK_INT < Build.VERSION_CODES.Q;
            com.fadcam.media.MicReader mic = new com.fadcam.media.MicReader(audioRecord, Constants.DEFAULT_AUDIO_SAMPLING_RATE, 1,
                    fromMic ? this::reopenMic : null, fromMic ? com.fadcam.media.RecorderSays.microphone(context) : null);
            mic.muted = audioMuted;
            this.mic = mic;
            
            while (isRecording && !isStopped) {
                if (recordingClock.isPaused()) {
                    // The microphone stays open: it is emptied, or what it heard in the pause would come after it.
                    if (mic.read(sound, 2048, () -> isRecording && !isStopped && recordingClock.isPaused()) <= 0) mic.rest();
                    continue;
                }
                
                audioBuffer.clear();
                int bytesRead = mic.read(sound, 4096, () -> isRecording && !isStopped && !recordingClock.isPaused());

                if (bytesRead > 0 && isRecording) {
                    audioBuffer.put(sound, 0, bytesRead);
                    audioBuffer.position(0);
                    if (audioMuted) {
                        zeroAudioBuffer(audioBuffer, bytesRead);
                    }
                    audioBuffer.limit(bytesRead);
                    queueAudioData(audioBuffer, bytesRead, mic.heardAt() + onItsWayNanos);
                }
            }
            if (mic.endedInSilence() && !audioMuted) com.fadcam.media.RecorderSays.warn(context, com.fadcam.R.string.mic_gave_nothing);
        });
        audioRecordingThread.start();
    }

    private void zeroAudioBuffer(ByteBuffer buffer, int size) {
        for (int i = 0; i < size; i++) {
            buffer.put(i, (byte) 0);
        }
    }
    
    private void queueAudioData(ByteBuffer audioData, int size, long heardAt) {
        if (feed == null) feed = new com.fadcam.media.SoundFeed(audioEncoder, Constants.DEFAULT_AUDIO_SAMPLING_RATE, 1, recordingClock.take());
        feed.feed(audioData, size, heardAt, () -> isRecording && !isStopped);

        // Decision 4: tee the SAME PCM to the webcam pipeline. Reset the buffer's
        // position (the put() above advanced it) so the tap reads from the start.
        AudioTap tap = audioTap;
        if (tap != null) {
            audioData.position(0);
            audioData.limit(size);
            try {
                tap.onPcm(audioData, size, heardAt);
            } catch (Exception e) {
                FLog.w(TAG, "Audio tap failed", e);
            }
        }

        // Phase 4 live visualizer: feed the SAME PCM to the sampler (never a second AudioRecord).
        LookTap vizTap = visualizerAudioTap;
        if (vizTap != null) {
            audioData.position(0);
            audioData.limit(size);
            try {
                vizTap.onPcm(audioData, size);
            } catch (Exception e) {
                FLog.w(TAG, "Visualizer audio tap failed", e);
            }
        }

        // VisLab's floating visualiser hears exactly what is recorded (no second AudioRecord).
        // With the visualiser off this only notes the time.
        audioData.position(0);
        audioData.limit(size);
        com.fadcam.vislab.audio.RecordingTap.offer(audioData, size, Constants.DEFAULT_AUDIO_SAMPLING_RATE);
    }

    /** Registers a PCM tap for audio duplication (Decision 4). Null clears it. */
    public void setAudioTap(@Nullable AudioTap tap) {
        this.audioTap = tap;
    }

    /**
     * Arms the live recording visualizer (spec Phase 4): registers its PCM sink and hands its
     * frame source to the GL compositor so the visualizer is drawn in the same pass as the
     * watermark. Pass {@code source == null} to disarm. The GL call is posted to the render thread.
     */
    public void setLiveVisualizer(@Nullable GLWatermarkRenderer.OverlayFrameSource source,
                                  @Nullable LookTap pcmTap) {
        this.visualizerAudioTap = pcmTap;
        final GLWatermarkRenderer.OverlayFrameSource src = source;
        if (glRenderHandler != null) {
            glRenderHandler.post(() -> {
                if (glWatermarkRenderer != null) {
                    glWatermarkRenderer.setVisualizerSource(src, src != null);
                }
            });
        } else if (glWatermarkRenderer != null) {
            glWatermarkRenderer.setVisualizerSource(src, src != null);
        }
    }

    /** @return the clock this pipeline drives, for sharing with the webcam pipeline. */
    public RecordingClock getRecordingClock() {
        return recordingClock;
    }
    
    /**
     * Start audio encoding loop
     */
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
        mediaMuxer.writeSampleData(audioTrackIndex, data, info);
        segmentBytesWritten += info.size;
        lastAudioSegmentBytes += info.size;
    }

    /**
     * Drain audio encoder output
     */
    private void drainAudioEncoder(boolean endOfStream) {
        if (endOfStream) {
            int inputBufferIndex = audioEncoder.dequeueInputBuffer(10000);
            if (inputBufferIndex >= 0) {
                audioEncoder.queueInputBuffer(inputBufferIndex, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
            }
        }
        
        MediaCodec.BufferInfo bufferInfo = new MediaCodec.BufferInfo();
        
        while (true) {
            int outputBufferIndex = audioEncoder.dequeueOutputBuffer(bufferInfo, 0);
            
            if (outputBufferIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                MediaFormat newFormat = audioEncoder.getOutputFormat();
                cachedAudioFormat = newFormat; // Cache for rollover
                file.lock.lock();
                try {
                    audioTrackIndex = mediaMuxer.addTrack(newFormat);
                    tryStartMuxer();
                } finally {
                    file.lock.unlock();
                }
                
            } else if (outputBufferIndex >= 0) {
                ByteBuffer outputBuffer = audioEncoder.getOutputBuffer(outputBufferIndex);
                
                if ((bufferInfo.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0) {
                    bufferInfo.size = 0;
                }
                
                if (bufferInfo.size > 0) {
                    bufferInfo.presentationTimeUs = Math.max(0, bufferInfo.presentationTimeUs - soundRunUpUs);
                    outputBuffer.position(bufferInfo.offset);
                    outputBuffer.limit(bufferInfo.offset + bufferInfo.size);
                    file.sound(outputBuffer, bufferInfo, this::writeSound);
                }
                
                audioEncoder.releaseOutputBuffer(outputBufferIndex, false);
                
                if ((bufferInfo.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                    break;
                }
            } else {
                break;
            }
        }
    }
    
    /**
     * Sets the next output file or FileDescriptor for segment rollover.
     * Call this from the segment callback to update the output destination before
     * the new muxer is created.
     */
    public void setNextOutputPath(String filePath, FileDescriptor fd) {
        this.currentOutputFilePath = filePath;
        this.currentOutputFd = fd;
    }

    /**
     * Try to start muxer when all tracks are ready
     */
    private void tryStartMuxer() {
        boolean videoReady = videoTrackIndex >= 0;
        boolean audioReady = !enableAudio || audioTrackIndex >= 0;

        if (!muxerStarted && videoReady && audioReady) {
            mediaMuxer.start();
            muxerStarted = true;
            // FLog.d(TAG, "Muxer started");
        }
    }

    // ── Segment rollover (auto-splitting) ──

    private boolean shouldSplitSegment() {
        if (maxFileSizeBytes <= 0) return false;
        if (awaitingKeyframeForRollover || rolloverInProgress) return false;
        return segmentBytesWritten >= maxFileSizeBytes;
    }

    /**
     * Rolls over to a new output file segment. Stops the current muxer, requests
     * the next file from the callback, creates a new muxer, re-adds cached tracks,
     * and starts writing to the new file. Encoders keep running without interruption.
     */
    private void rolloverSegment() {
        file.lock.lock();
        try {
            rollOver();
        } finally {
            file.lock.unlock();
        }
    }

    private void stayInThisFile(@Nullable String path, @Nullable FileDescriptor fd) {
        currentOutputFilePath = path;
        currentOutputFd = fd;
        segmentNumber--;
        segmentBytesWritten = 0L;
    }

    /** True when a screen on which nothing moves still gives pictures: then none at all is a fault. */
    public boolean drawsStillScreens() {
        return glInitialized;
    }

    private void rollOver() {
        try {
            FLog.i(TAG, "Auto-splitting: segment size limit reached, rolling over to next segment");
            FLog.d(TAG, "Current segment number: " + segmentNumber + ", rolling over to " + (segmentNumber + 1));
            if (rolloverInProgress) {
                FLog.w(TAG, "Rollover already in progress; skipping");
                return;
            }
            rolloverInProgress = true;

            // The segment being finished, before the callback replaces the output with the next one.
            final String finishingPath = currentOutputFilePath;
            final FileDescriptor finishingFd = currentOutputFd;

            // Request the next segment file/descriptor from callback. Not with the old one still set: opened again it would
            // be wiped. With no next file the take goes on in this one, and asks again after as much film.
            segmentNumber++;
            currentOutputFilePath = null;
            currentOutputFd = null;
            if (segmentCallback != null) {
                segmentCallback.onSegmentRollover(segmentNumber);
            } else {
                stayInThisFile(finishingPath, finishingFd);
                FLog.e(TAG, "Segment callback is null, cannot continue rollover");
                rolloverInProgress = false;
                return;
            }

            // Check if callback set the new output
            if (currentOutputFilePath == null && currentOutputFd == null) {
                FLog.e(TAG, "Segment callback did not set new output path or descriptor");
                stayInThisFile(finishingPath, finishingFd);
                rolloverInProgress = false;
                return;
            }

            // Validate output path exists and is writable
            if (currentOutputFilePath != null) {
                try {
                    java.io.File segFile = new java.io.File(currentOutputFilePath);
                    java.io.File parentDir = segFile.getParentFile();
                    if (parentDir != null && !parentDir.exists()) {
                        if (!parentDir.mkdirs()) {
                            FLog.e(TAG, "Failed to create segment directory: " + parentDir.getAbsolutePath());
                            stayInThisFile(finishingPath, finishingFd);
                            rolloverInProgress = false;
                            return;
                        }
                    }
                } catch (Exception e) {
                    FLog.e(TAG, "Invalid segment path: " + currentOutputFilePath, e);
                    stayInThisFile(finishingPath, finishingFd);
                    rolloverInProgress = false;
                    return;
                }
            }

            // Stop and release the current muxer
            if (mediaMuxer != null) {
                try {
                    if (muxerStarted) {
                        mediaMuxer.stop();
                    }
                    mediaMuxer.release();
                } catch (Exception e) {
                    FLog.e(TAG, "Error releasing muxer during rollover", e);
                }
                mediaMuxer = null;
                muxerStarted = false;
            }
            long turnNow = System.currentTimeMillis();
            tagIfMostlySideways(turnTally.savedTurn(turnNow), finishingPath, finishingFd);
            turnTally.restart(turnNow);

            // Reset track indices
            audioTrackIndex = -1;
            videoTrackIndex = -1;

            // Reset byte counters for new segment
            segmentBytesWritten = 0L;
            lastVideoSegmentBytes = 0L;
            lastAudioSegmentBytes = 0L;

            // Create new muxer for the next segment
            initializeMuxer();

            // Re-add cached tracks because encoder will NOT emit format changed again
            if (cachedVideoFormat != null) {
                videoTrackIndex = mediaMuxer.addTrack(cachedVideoFormat);
                FLog.d(TAG, "Added cached video track to new muxer. index=" + videoTrackIndex);
            } else {
                FLog.w(TAG, "Video format not cached; new segment will wait for format change");
            }

            if (enableAudio && cachedAudioFormat != null) {
                try {
                    audioTrackIndex = mediaMuxer.addTrack(cachedAudioFormat);
                    FLog.d(TAG, "Added cached audio track to new muxer. index=" + audioTrackIndex);
                } catch (Exception e) {
                    FLog.e(TAG, "Failed adding cached audio track to new muxer", e);
                }
            }

            // Start muxer if conditions met
            tryStartMuxer();

            FLog.i(TAG, "Started new segment: " + segmentNumber +
                    (currentOutputFilePath != null ? " at path: " + currentOutputFilePath
                            : " with file descriptor"));
            rolloverInProgress = false;
        } catch (Exception e) {
            FLog.e(TAG, "Error during segment rollover — stopping recording", e);
            rolloverInProgress = false;
        }
    }
    
    /**
     * Pause recording
     */
    public void pauseRecording() {
        if (!isRecording || recordingClock.isPaused()) {
            return;
        }
        recordingClock.pause();
        if (!glInitialized) RecordingClock.rest(videoEncoder, true);     // what is drawn asks the clock itself
        // FLog.d(TAG, "Recording paused");
    }

    /**
     * Resume recording
     */
    public void resumeRecording() {
        if (!isRecording || !recordingClock.isPaused()) {
            return;
        }
        recordingClock.resume();
        if (glInitialized) {
            // The screen may have changed in the pause and stand still now: the film goes on with what is on it.
            glRenderHandler.post(() -> {
                GLWatermarkRenderer r = glWatermarkRenderer;
                if (r != null && isRecording && !isStopped) r.renderFrame(true);
            });
        } else {
            RecordingClock.rest(videoEncoder, false);
            askForWhole();
        }
        FLog.d(TAG, "Recording resumed");
    }

    /**
     * Runtime mute toggle for screen-recording audio.
     * Keeps encoder timestamps continuous by feeding silent PCM while muted.
     */
    public void setAudioMuted(boolean muted) {
        this.audioMuted = muted;
        com.fadcam.media.MicReader m = mic;
        if (m != null) m.muted = muted;
    }
    
    /**
     * Stop recording and release resources
     */
    public synchronized void stopRecording() {
        if (isStopped) {
            return;
        }
        
        FLog.d(TAG, "Stopping screen recording");
        isStopped = true;
        isRecording = false;
        
        // Stop audio recording
        if (audioRecord != null) {
            try {
                audioRecord.stop();
            } catch (Exception e) {
                FLog.e(TAG, "Error stopping AudioRecord", e);
            }
        }
        
        // Drain encoders with EOS
        drainVideoEncoder(true);
        if (enableAudio && audioEncoder != null) {
            drainAudioEncoder(true);
            file.end(this::writeSound);
        }
        synchronized (encoderDrainLock) {
            if (!muxerStarted && videoTrackIndex >= 0 && !held.isEmpty()) {     // the sound never began: the film is kept without it
                mediaMuxer.start();
                muxerStarted = true;
            }
            writeHeld();
        }

        // Release resources (the muxer finishes the file), then tag a mostly-sideways file to play turned.
        stopFollowingTurns();
        int turn = turnTally.savedTurn(System.currentTimeMillis());
        String lastPath = currentOutputFilePath;
        FileDescriptor lastFd = currentOutputFd;
        release();
        tagIfMostlySideways(turn, lastPath, lastFd);
        
        // Stop BT SCO if it was started
        if (isBtSco) {
            try {
                android.media.AudioManager am = (android.media.AudioManager)
                        context.getSystemService(Context.AUDIO_SERVICE);
                if (am != null) {
                    am.stopBluetoothSco();
                    am.setBluetoothScoOn(false);
                    FLog.i(TAG, "FadRec: BT SCO stopped");
                }
            } catch (Exception e) {
                FLog.w(TAG, "FadRec: Error stopping BT SCO", e);
            }
        }

        FLog.d(TAG, "Screen recording stopped");
    }
    
    /**
     * Release all resources
     */
    public synchronized void release() {
        stopFollowingTurns();
        // Release GL renderer first — this stops frame callbacks and clears the GL thread.
        // Must happen before releasing the encoder surface (GLWatermarkRenderer holds a
        // reference to encoderInputSurface via its EGL window surface).
        // An encoder that takes no more pictures keeps the drawing thread waiting on it for ever, with the renderer's lock in
        // its hand: letting the encoder go wakes it. Otherwise a take without film could never be stopped or started again.
        final MediaCodec encoder = videoEncoder;
        final java.util.concurrent.CountDownLatch letGo = new java.util.concurrent.CountDownLatch(1);
        if (encoder != null && glWatermarkRenderer != null) {
            new Thread(() -> {
                try {
                    if (letGo.await(STUCK_MS, java.util.concurrent.TimeUnit.MILLISECONDS)) return;
                    FLog.w(TAG, "the video encoder is stuck: let go of before the renderer");
                    encoder.release();
                } catch (InterruptedException | RuntimeException e) {
                    FLog.w(TAG, "a stuck encoder would not be let go of", e);
                }
            }, "StuckEncoder").start();
        }
        cleanupGLRenderer();
        letGo.countDown();

        // Release VirtualDisplay
        if (virtualDisplay != null) {
            virtualDisplay.release();
            virtualDisplay = null;
        }
        
        // Release video encoder
        if (videoEncoder != null) {
            try {
                videoEncoder.stop();
            } catch (Exception e) {
                FLog.w(TAG, "Error stopping video encoder", e);
            }
            try {
                videoEncoder.release();
            } catch (Exception e) {
                FLog.e(TAG, "Error releasing video encoder", e);
            }
            videoEncoder = null;
        }
        
        // Release audio encoder
        if (audioEncoder != null) {
            try {
                audioEncoder.stop();
                audioEncoder.release();
            } catch (Exception e) {
                FLog.e(TAG, "Error releasing audio encoder", e);
            }
            audioEncoder = null;
        }
        
        // Release AudioRecord
        if (audioRecord != null) {
            try {
                audioRecord.release();
            } catch (Exception e) {
                FLog.e(TAG, "Error releasing AudioRecord", e);
            }
            audioRecord = null;
        }
        
        // Release muxer
        if (mediaMuxer != null) {
            try {
                if (muxerStarted) {
                    mediaMuxer.stop();
                }
                mediaMuxer.release();
            } catch (Exception e) {
                FLog.e(TAG, "Error releasing muxer", e);
            }
            mediaMuxer = null;
        }
        
        // Stop encoding threads
        if (videoEncodingThread != null) {
            videoEncodingThread.quitSafely();
            videoEncodingThread = null;
        }
        
        if (audioEncodingThread != null) {
            audioEncodingThread.quitSafely();
            audioEncodingThread = null;
        }
    }
    
}
