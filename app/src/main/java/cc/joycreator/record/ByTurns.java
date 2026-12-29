package cc.joycreator.record;

import android.annotation.SuppressLint;
import android.content.Context;
import android.hardware.camera2.CameraCaptureSession;
import android.hardware.camera2.CameraDevice;
import android.hardware.camera2.CameraManager;
import android.hardware.camera2.CameraMetadata;
import android.hardware.camera2.CaptureRequest;
import android.hardware.camera2.TotalCaptureResult;
import android.os.Handler;
import android.view.Surface;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.FLog;

import java.util.Collections;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * The second camera of a phone that cannot run two at once: every few seconds it is opened, takes one picture into the
 * small corner of the film, and is closed again. The first camera films all the while. A turn that fails costs nothing:
 * the corner keeps its last picture and the next turn is tried.
 *
 * <p>Everything happens on the handler's thread.</p>
 */
@SuppressLint("MissingPermission")  // whoever films has looked; a refusal lands in the catch
public final class ByTurns {

    private static final String TAG = "ByTurns";
    /** The film is given this long to settle before the first turn; then one turn follows the last after this long. */
    static final long FIRST_AFTER_MS = 2000, EVERY_MS = 3000;
    /** A turn that has not ended by then is given up, so one stuck camera does not end all the turns. */
    static final long TURN_AT_MOST_MS = 8000;

    /** Tests only: pictures taken by turns since the app began. */
    public static final AtomicInteger turnsForTest = new AtomicInteger();

    private final CameraManager cameras;
    private final Handler h;
    private final String id;
    private final Surface into;
    private boolean on;
    /** The turn that runs; a late word from an older one is not listened to. */
    private int turn;
    @Nullable private CameraDevice open;

    /** @param into where the small picture is drawn; it must outlive {@link #stop} */
    public ByTurns(@NonNull Context c, @NonNull Handler h, @NonNull String id, @NonNull Surface into) {
        cameras = c.getSystemService(CameraManager.class);
        this.h = h;
        this.id = id;
        this.into = into;
    }

    public void start() {
        if (on) return;
        on = true;
        h.postDelayed(next, FIRST_AFTER_MS);
    }

    /** No more turns; a camera that is open for one is closed. */
    public void stop() {
        on = false;
        turn++;
        h.removeCallbacks(next);
        h.removeCallbacks(tooLong);
        close();
    }

    private final Runnable next = this::take;

    private final Runnable tooLong = this::tookTooLong;

    private void tookTooLong() {
        FLog.w(TAG, "a turn of camera " + id + " did not end");
        over(turn);
    }

    private void take() {
        if (!on || !into.isValid()) return;
        final int mine = ++turn;
        h.postDelayed(tooLong, TURN_AT_MOST_MS);
        try {
            cameras.openCamera(id, new CameraDevice.StateCallback() {
                @Override public void onOpened(@NonNull CameraDevice camera) {
                    if (!on || mine != turn) {
                        camera.close();
                        return;
                    }
                    open = camera;
                    picture(camera, mine);
                }

                @Override public void onDisconnected(@NonNull CameraDevice camera) {
                    camera.close();
                    over(mine);
                }

                @Override public void onError(@NonNull CameraDevice camera, int error) {
                    FLog.w(TAG, "camera " + id + " had no turn: error " + error);
                    camera.close();
                    over(mine);
                }
            }, h);
        } catch (Exception e) {
            FLog.w(TAG, "camera " + id + " had no turn", e);
            over(mine);
        }
    }

    private void picture(CameraDevice camera, int mine) {
        try {
            CaptureRequest.Builder ask = camera.createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE);
            ask.addTarget(into);
            ask.set(CaptureRequest.CONTROL_AE_MODE, CameraMetadata.CONTROL_AE_MODE_ON);
            camera.createCaptureSession(Collections.singletonList(into), new CameraCaptureSession.StateCallback() {
                @Override public void onConfigured(@NonNull CameraCaptureSession s) {
                    if (!on || mine != turn) return;
                    try {
                        s.capture(ask.build(), new CameraCaptureSession.CaptureCallback() {
                            @Override public void onCaptureCompleted(@NonNull CameraCaptureSession s2, @NonNull CaptureRequest r,
                                                                     @NonNull TotalCaptureResult result) {
                                if (mine == turn) turnsForTest.incrementAndGet();
                                over(mine);
                            }

                            @Override public void onCaptureFailed(@NonNull CameraCaptureSession s2, @NonNull CaptureRequest r,
                                                                  @NonNull android.hardware.camera2.CaptureFailure failure) {
                                over(mine);
                            }
                        }, h);
                    } catch (Exception e) {
                        FLog.w(TAG, "camera " + id + " took no picture", e);
                        over(mine);
                    }
                }

                @Override public void onConfigureFailed(@NonNull CameraCaptureSession s) {
                    FLog.w(TAG, "camera " + id + " cannot draw into the corner");
                    over(mine);
                }
            }, h);
        } catch (Exception e) {
            FLog.w(TAG, "camera " + id + " took no picture", e);
            over(mine);
        }
    }

    /** This turn is over, well or not: the camera is closed and the next turn is due. */
    private void over(int which) {
        if (which != turn) return;
        turn++;
        h.removeCallbacks(tooLong);
        close();
        if (on) h.postDelayed(next, EVERY_MS);
    }

    private void close() {
        CameraDevice d = open;
        open = null;
        try {
            if (d != null) d.close();
        } catch (Exception e) {
            FLog.w(TAG, "camera " + id + " did not close well", e);
        }
    }
}
