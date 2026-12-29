package com.fadcam;

import android.Manifest;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.net.Uri;
import android.util.Size;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.camera.core.AspectRatio;
import androidx.camera.core.CameraSelector;
import androidx.camera.core.ImageCapture;
import androidx.camera.core.ImageCaptureException;
import androidx.camera.core.ImageProxy;
import androidx.camera.core.resolutionselector.AspectRatioStrategy;
import androidx.camera.core.resolutionselector.ResolutionSelector;
import androidx.camera.core.resolutionselector.ResolutionStrategy;
import androidx.camera.lifecycle.ProcessCameraProvider;
import androidx.core.content.ContextCompat;

import com.fadcam.opengl.PhoneHold;
import com.fadcam.utils.PhotoStorageHelper;
import com.google.common.util.concurrent.ListenableFuture;

import java.nio.ByteBuffer;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import cc.joycreator.quick.QuickDoor;
import cc.joycreator.stamp.Stamp;

/**
 * One photo, at once, with nothing on the screen; level however the phone is held, its screen locked upright or not. While
 * a film is made the photo is taken out of it, and the camera left alone.
 */
public final class PhotoCaptureActivity extends QuickDoor {

    public static final String EXTRA_SHORTCUT_PHOTO_CAMERA_MODE = "shortcut_photo_camera_mode";
    public static final String PHOTO_CAMERA_MODE_BACK = "back", PHOTO_CAMERA_MODE_FRONT = "front";
    /** As long as the phone gets to say how it is held; the camera needs longer to wake. */
    private static final long HOLD_MS = 300;
    private static final Size LARGE = new Size(4032, 3024);

    private final ExecutorService after = Executors.newSingleThreadExecutor(r -> new Thread(r, "photo"));
    @Nullable private PhoneHold hold;

    @Override
    protected void open() {
        Class<?> film = filming(this);
        if (film == null) {
            allowed(new String[]{Manifest.permission.CAMERA}, new String[0], this::look);
            return;
        }
        try {
            startService(tell(film, Constants.INTENT_ACTION_CAPTURE_PHOTO));        // it says itself how that went
            finish();
        } catch (RuntimeException e) {
            say(R.string.photo_capture_failed, false);
        }
    }

    private void look() {
        String with = getIntent().getStringExtra(EXTRA_SHORTCUT_PHOTO_CAMERA_MODE);
        boolean front = PHOTO_CAMERA_MODE_FRONT.equals(with)
                || !PHOTO_CAMERA_MODE_BACK.equals(with) && SharedPreferencesManager.getInstance(this).getCameraSelection() == CameraType.FRONT;
        hold = new PhoneHold(this);
        ListenableFuture<ProcessCameraProvider> coming = ProcessCameraProvider.getInstance(this);
        coming.addListener(() -> {
            if (isDestroyed()) return;
            try {
                ImageCapture photo = new ImageCapture.Builder().setJpegQuality(95)
                        .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)          // it waits for the light and the focus
                        .setResolutionSelector(new ResolutionSelector.Builder()
                                .setAspectRatioStrategy(new AspectRatioStrategy(AspectRatio.RATIO_4_3, AspectRatioStrategy.FALLBACK_RULE_AUTO))
                                .setResolutionStrategy(new ResolutionStrategy(LARGE, ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER)).build())
                        .build();
                ProcessCameraProvider cameras = coming.get();
                cameras.unbindAll();
                cameras.bindToLifecycle(this, front ? CameraSelector.DEFAULT_FRONT_CAMERA : CameraSelector.DEFAULT_BACK_CAMERA, photo);
                getWindow().getDecorView().postDelayed(() -> take(photo, front), HOLD_MS);
            } catch (Exception e) {
                FLog.e("QuickPhoto", "no camera", e);
                say(R.string.photo_capture_failed, false);
            }
        }, ContextCompat.getMainExecutor(this));
    }

    private void take(ImageCapture photo, boolean front) {
        if (isDestroyed()) return;
        photo.setTargetRotation(PhoneHold.lastRead() / 90);
        photo.takePicture(after, new ImageCapture.OnImageCapturedCallback() {
            @Override
            public void onCaptureSuccess(@NonNull ImageProxy p) {
                Uri kept = null;
                try {
                    Bitmap b = level(p);
                    kept = b == null ? null : PhotoStorageHelper.saveJpegBitmap(getApplicationContext(), b, true,
                            front ? PhotoStorageHelper.ShotSource.SELFIE : PhotoStorageHelper.ShotSource.BACK, Stamp.once(PhotoCaptureActivity.this));
                } catch (RuntimeException e) {
                    FLog.e("QuickPhoto", "not kept", e);
                }
                if (kept != null) sendBroadcast(new Intent(Constants.ACTION_RECORDING_COMPLETE).putExtra(Constants.EXTRA_RECORDING_SUCCESS, true)
                        .putExtra(Constants.EXTRA_RECORDING_URI_STRING, kept.toString()).setPackage(getPackageName()));
                done(kept != null);
            }

            @Override
            public void onError(@NonNull ImageCaptureException e) {
                FLog.e("QuickPhoto", "no photo", e);
                done(false);
            }
        });
    }

    private void done(boolean well) {
        runOnUiThread(() -> {
            if (well) com.fadcam.ui.RecordsFragment.requestRefresh();
            say(well ? R.string.photo_capture_saved : R.string.photo_capture_failed, well);
        });
    }

    /** The photo the right way up. A phone without the room for all of it gets half as fine a one, not none. */
    @Nullable
    private static Bitmap level(ImageProxy p) {
        int turn = p.getImageInfo().getRotationDegrees();
        ByteBuffer in = p.getPlanes()[0].getBuffer();
        byte[] jpg = new byte[in.remaining()];
        in.get(jpg);
        p.close();
        for (int less = 1; less <= 4; less *= 2) {
            try {
                BitmapFactory.Options o = new BitmapFactory.Options();
                o.inSampleSize = less;
                Bitmap b = BitmapFactory.decodeByteArray(jpg, 0, jpg.length, o);
                if (b == null || turn == 0) return b;
                Matrix m = new Matrix();
                m.postRotate(turn);
                return Bitmap.createBitmap(b, 0, 0, b.getWidth(), b.getHeight(), m, true);
            } catch (OutOfMemoryError e) {
                FLog.w("QuickPhoto", "too large by " + less);
            }
        }
        return null;
    }

    @Override
    protected void onDestroy() {
        if (hold != null) hold.disable();
        after.shutdown();                       // what is being kept is kept
        super.onDestroy();
    }
}
