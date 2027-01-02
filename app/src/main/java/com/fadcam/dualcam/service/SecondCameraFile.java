package com.fadcam.dualcam.service;

import android.content.Context;
import android.graphics.SurfaceTexture;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.hardware.camera2.params.StreamConfigurationMap;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.util.Size;
import android.view.Surface;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.documentfile.provider.DocumentFile;

import com.fadcam.Constants;
import com.fadcam.FLog;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.dualcam.SecondCameraPlan;
import com.fadcam.fadrec.encoding.RecordingClock;
import com.fadcam.fadrec.encoding.WebcamEncoderPipeline;
import com.fadcam.utils.RecordingStoragePaths;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * The second camera's own video file during a front-and-back recording (FOLD-1): picture only (the sound
 * is in the main file), same pauses as the main file, saved beside it.
 */
final class SecondCameraFile {

    private static final String TAG = "SecondCameraFile";
    private static final int FRAME_RATE = 30;
    private static final int BITRATE = 6_000_000;

    private final Context context;
    private final RecordingClock clock;
    private WebcamEncoderPipeline encoder;
    private File file;
    private Uri uri;
    private ParcelFileDescriptor pfd;
    private boolean started;

    private SecondCameraFile(Context context, RecordingClock clock) {
        this.context = context;
        this.clock = clock;
    }

    /**
     * Gets the file and encoder ready, or null if this phone cannot. {@code mainFile} is the main
     * recording inside the app ({@code mainClock} its clock: both begin and pause together), or null with {@code mainName} set when it is in the chosen folder.
     */
    @Nullable
    static SecondCameraFile open(@NonNull Context context, @NonNull RecordingClock mainClock, @NonNull SharedPreferencesManager prefs,
            @NonNull CameraManager cameras, @NonNull String cameraId,
            @NonNull Size film, @Nullable File mainFile, @Nullable String mainName, @NonNull Runnable writeFailed) {
        SecondCameraFile out = new SecondCameraFile(context.getApplicationContext(), mainClock);
        try {
            CameraCharacteristics about = cameras.getCameraCharacteristics(cameraId);
            StreamConfigurationMap map = about.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP);
            if (map == null) return null;
            List<int[]> offered = new ArrayList<>();
            Size[] sizes = map.getOutputSizes(SurfaceTexture.class);
            if (sizes != null) {
                for (Size s : sizes) offered.add(new int[]{s.getWidth(), s.getHeight()});
            }
            int[] size = SecondCameraPlan.pickSize(offered, film.getWidth(), film.getHeight());
            if (size == null) return null;
            Integer turn = about.get(CameraCharacteristics.SENSOR_ORIENTATION);
            Integer facing = about.get(CameraCharacteristics.LENS_FACING);
            // A sideways film follows the hand, and so does this one, level beside it.
            int hold = SharedPreferencesManager.ORIENTATION_LANDSCAPE.equals(prefs.getVideoOrientation())
                    ? com.fadcam.opengl.PhoneHold.lastRead() : 0;
            WebcamEncoderPipeline.Builder builder = new WebcamEncoderPipeline.Builder()
                    .setSize(size[0], size[1])
                    .setVideoConfig(FRAME_RATE, BITRATE)
                    .setEnableAudio(false, Constants.DEFAULT_AUDIO_SAMPLING_RATE)
                    .setOrientationHint(com.fadcam.media.FilmTurn.hint(turn == null ? 0 : turn,
                            facing != null && facing == CameraCharacteristics.LENS_FACING_FRONT, hold))
                    .setRecordingClock(out.clock);
            if (!out.place(builder, prefs, mainFile, mainName)) {
                out.discard();
                return null;
            }
            out.encoder = builder.build();
            out.encoder.setWriteFailureListener(writeFailed);
            out.encoder.setPicturesStoppedListener(() -> com.fadcam.media.RecorderSays.warn(out.context, com.fadcam.R.string.second_camera_stopped));
            return out;
        } catch (Exception e) {
            FLog.e(TAG, "Cannot make the second camera's file", e);
            out.discard();
            return null;
        }
    }

    private boolean place(WebcamEncoderPipeline.Builder builder, SharedPreferencesManager prefs,
            @Nullable File mainFile, @Nullable String mainName) throws Exception {
        if (mainFile != null) {
            file = new File(mainFile.getParentFile(), SecondCameraPlan.fileName(mainFile.getName(), false));
            builder.setOutputFile(file.getAbsolutePath());
            return true;
        }
        String tree = prefs.getCustomStorageUri();
        if (mainName == null || tree == null) return false;
        DocumentFile dir = RecordingStoragePaths.getSafCameraSourceDir(
                context, tree, RecordingStoragePaths.CameraSource.DUAL, true);
        if (dir == null) return false;
        DocumentFile made = dir.createFile("video/mp4",
                SecondCameraPlan.fileName(mainName, RecordingStoragePaths.isJoyFolder(context, tree)));
        if (made == null) return false;
        uri = made.getUri();
        pfd = context.getContentResolver().openFileDescriptor(uri, "w");
        if (pfd == null) return false;
        builder.setOutputFileDescriptor(pfd.getFileDescriptor());
        return true;
    }

    /** What the second camera draws into, beside the picture on screen. */
    Surface surface() {
        return encoder.getInputSurface();
    }

    void start() {
        clock.start();
        encoder.startRecording();
        started = true;
    }

    void pause() {
        clock.pause();
    }

    void resume() {
        clock.resume();
    }

    /** Ends the file and keeps it; a file that never started is removed. */
    void finish() {
        if (!started) {
            discard();
            return;
        }
        try {
            encoder.stopRecording();
        } catch (Exception e) {
            FLog.e(TAG, "Error closing the second camera's file", e);
        }
        close();
    }

    /** Gives up on a file that holds nothing. */
    void discard() {
        if (encoder != null) encoder.release();
        close();
        try {
            if (file != null && file.exists() && !file.delete()) FLog.w(TAG, "Empty file left behind");
            if (uri != null) {
                DocumentFile empty = DocumentFile.fromSingleUri(context, uri);
                if (empty != null) empty.delete();
            }
        } catch (Exception e) {
            FLog.w(TAG, "Could not remove the empty second file", e);
        }
    }

    private void close() {
        if (pfd == null) return;
        try {
            com.fadcam.media.FileLine.closeWhenWritten(pfd);
        } catch (Exception e) {
            FLog.w(TAG, "Error closing the second file", e);
        }
        pfd = null;
    }
}
