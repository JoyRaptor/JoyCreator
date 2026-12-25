package cc.joycreator.scan;

import android.Manifest;
import android.annotation.SuppressLint;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Matrix;
import android.media.AudioManager;
import android.media.ToneGenerator;
import android.net.Uri;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.PickVisualMediaRequest;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
import androidx.appcompat.app.AppCompatActivity;
import androidx.camera.core.CameraSelector;
import androidx.camera.core.ImageProxy;
import androidx.camera.core.TorchState;
import androidx.camera.view.CameraController;
import androidx.camera.view.LifecycleCameraController;
import androidx.camera.view.PreviewView;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.fadcam.FLog;
import com.fadcam.R;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.ui.dialogkit.JoyToast;
import com.fadcam.ui.faditor.SheetKit;
import com.fadcam.ui.faditor.Studio;
import com.fadcam.ui.livepage.LivePage;
import com.google.android.material.bottomsheet.BottomSheetDialog;

import java.nio.ByteBuffer;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * The code scanner: the camera's picture from edge to edge; point, and what the code says comes up with a button that does
 * it. Pinch to come nearer. A picture from the phone is read as well. While a take has the camera it is left alone.
 */
public final class QRScannerActivity extends AppCompatActivity {

    private static final String TAG = "QRScanner";
    /** The same code is not read at once again when its card is closed with the phone still held over it. */
    private static final long REST_MS = 2500;

    private final ExecutorService reader = Executors.newSingleThreadExecutor(r -> new Thread(r, "scan-reader"));
    private final ActivityResultLauncher<String> ask = registerForActivityResult(new ActivityResultContracts.RequestPermission(), ok -> look());
    private final ActivityResultLauncher<PickVisualMediaRequest> pick = registerForActivityResult(new ActivityResultContracts.PickVisualMedia(), this::fromPicture);

    private PreviewView view;
    private ScanFrame frame;
    private TextView hint, torch;
    @Nullable private LifecycleCameraController camera;
    @Nullable private BottomSheetDialog card;
    private volatile boolean busy;
    private volatile String last = "";
    private volatile long closedAt;
    private int seen;

    @Override
    protected void onCreate(@Nullable Bundle state) {
        super.onCreate(state);
        EdgeToEdge.enable(this);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Studio.GROUND);
        view = new PreviewView(this);
        view.setImplementationMode(PreviewView.ImplementationMode.COMPATIBLE);
        root.addView(view, new FrameLayout.LayoutParams(-1, -1));
        frame = new ScanFrame(this);
        root.addView(frame, new FrameLayout.LayoutParams(-1, -1));

        FrameLayout over = new FrameLayout(this);
        TextView back = round("arrow_back", R.string.back, v -> finish());
        back.setId(R.id.scan_back);
        over.addView(back, at(Gravity.TOP | Gravity.START));
        torch = round("flashlight_on", R.string.mini_app_torch_title, v -> {
            if (camera != null) camera.enableTorch(!Integer.valueOf(TorchState.ON).equals(camera.getTorchState().getValue()));
        });
        torch.setId(R.id.scan_torch);
        torch.setVisibility(View.GONE);
        over.addView(torch, at(Gravity.TOP | Gravity.END));

        LinearLayout foot = new LinearLayout(this);
        foot.setOrientation(LinearLayout.VERTICAL);
        foot.setGravity(Gravity.CENTER_HORIZONTAL);
        hint = LivePage.glass(this, "", false);
        hint.setId(R.id.scan_hint);
        foot.addView(hint, new LinearLayout.LayoutParams(-2, -2));
        TextView picture = SheetKit.pillButton(this, getString(R.string.scan_from_picture), false, v -> pick.launch(
                new PickVisualMediaRequest.Builder().setMediaType(ActivityResultContracts.PickVisualMedia.ImageOnly.INSTANCE).build()));
        picture.setId(R.id.scan_picture);
        SheetKit.label(picture, getString(R.string.qr_hv_gallery));
        LinearLayout.LayoutParams pp = new LinearLayout.LayoutParams(-2, dp(46));
        pp.topMargin = dp(12);
        foot.addView(picture, pp);
        FrameLayout.LayoutParams fp = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM);
        fp.bottomMargin = dp(18);
        over.addView(foot, fp);
        root.addView(over, new FrameLayout.LayoutParams(-1, -1));
        ViewCompat.setOnApplyWindowInsetsListener(over, (v, all) -> {
            Insets in = all.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
            v.setPadding(in.left, in.top, in.right, in.bottom);
            return all;
        });
        setContentView(root);
        com.fadcam.ui.faditor.util.HoverLabels.watch(root);
        if (allowed()) look(); else ask.launch(Manifest.permission.CAMERA);
    }

    private FrameLayout.LayoutParams at(int corner) {
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(dp(48), dp(48), corner);
        lp.setMargins(dp(10), dp(8), dp(10), 0);
        return lp;
    }

    private TextView round(String icon, int says, View.OnClickListener does) {
        TextView t = SheetKit.iconButton(this, icon, Studio.INK, getString(says));
        t.setBackground(SheetKit.pillBackground(this, 0x99000000));
        t.setOnClickListener(does);
        return t;
    }

    private boolean allowed() { return ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED; }

    // ---- the camera ----------------------------------------------------------------------------------

    private void look() {
        if (!allowed()) {
            say(R.string.scan_needs_camera);
            hint.setOnClickListener(v -> ask.launch(Manifest.permission.CAMERA));
            return;
        }
        hint.setOnClickListener(null);
        hint.setClickable(false);
        if (SharedPreferencesManager.getInstance(this).isRecordingInProgress()) {      // opening it would end the film
            say(R.string.scan_camera_filming);
            return;
        }
        LifecycleCameraController cam = new LifecycleCameraController(this);
        cam.setEnabledUseCases(CameraController.IMAGE_ANALYSIS);
        cam.setImageAnalysisAnalyzer(reader, this::analyse);
        cam.getInitializationFuture().addListener(() -> {
            if (isDestroyed()) return;
            try {
                if (!cam.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA)) cam.setCameraSelector(CameraSelector.DEFAULT_FRONT_CAMERA);
                cam.bindToLifecycle(this);
                camera = cam;
                view.setController(cam);
                say(R.string.qr_scanner_hint);
                frame.looking(true);
            } catch (RuntimeException e) {
                FLog.w(TAG, "no camera: " + e);
                say(R.string.scan_no_camera);
            }
        }, ContextCompat.getMainExecutor(this));
        cam.getTorchState().observe(this, on -> {
            boolean lit = Integer.valueOf(TorchState.ON).equals(on);
            torch.setTextColor(lit ? Studio.ON_GO : Studio.INK);
            torch.setBackground(SheetKit.pillBackground(this, lit ? Studio.ARMED : 0x99000000));
            torch.setSelected(lit);
        });
    }

    private void say(int words) { hint.setText(words); }

    /** Off the main thread; a dozen times a second. */
    private void analyse(@NonNull ImageProxy p) {
        try {
            if (seen == 0) runOnUiThread(() -> torch.setVisibility(camera != null && camera.getCameraInfo() != null && camera.getCameraInfo().hasFlashUnit() ? View.VISIBLE : View.GONE));
            if (busy) return;
            int turn = p.getImageInfo().getRotationDegrees();
            Code code = Code.read(light(p.getPlanes()[0].getBuffer(), p.getPlanes()[0].getRowStride(), p.getWidth(), p.getHeight()),
                    p.getWidth(), p.getHeight(), turn, seen++);
            if (code == null || (code.text.equals(last) && SystemClock.elapsedRealtime() - closedAt < REST_MS)) return;
            busy = true;
            Bitmap b = p.toBitmap();
            if (turn != 0) {
                Matrix m = new Matrix();
                m.postRotate(turn);
                b = Bitmap.createBitmap(b, 0, 0, b.getWidth(), b.getHeight(), m, true);
            }
            keep(code, b);
        } catch (RuntimeException e) {
            FLog.w(TAG, "a picture was not read: " + e);
            busy = false;
        } finally {
            p.close();
        }
    }

    /** The brightness without what the camera adds at the end of its lines. */
    @VisibleForTesting
    @NonNull
    static byte[] light(@NonNull ByteBuffer from, int stride, int w, int h) {
        byte[] out = new byte[w * h];
        for (int y = 0; y < h; y++) {
            from.position(y * stride);
            from.get(out, y * w, w);
        }
        return out;
    }

    // ---- found ---------------------------------------------------------------------------------------

    private void fromPicture(@Nullable Uri of) {
        if (of == null) return;
        busy = true;
        reader.execute(() -> {
            Bitmap b = ScanStore.picture(this, of);
            Code code = b == null ? null : Code.read(b);
            if (code != null) keep(code, b);
            else runOnUiThread(() -> {
                busy = false;
                JoyToast.warn(this, b == null ? R.string.qr_scanner_could_not_load : R.string.qr_scanner_no_barcode, Toast.LENGTH_LONG).show();
            });
        });
    }

    /** On the reader's thread: shown at once, kept right after. */
    @VisibleForTesting
    void keep(@NonNull Code code, @NonNull Bitmap picture) {
        runOnUiThread(() -> found(code));
        if (ScanStore.keep(this, code, picture) == null) runOnUiThread(() -> JoyToast.warn(this, R.string.scan_not_kept, Toast.LENGTH_LONG).show());
    }

    @SuppressLint("InlinedApi")
    private void found(Code code) {
        if (isFinishing() || isDestroyed()) return;
        busy = true;
        last = code.text;
        view.performHapticFeedback(HapticFeedbackConstants.CONFIRM);
        beep();
        frame.found();
        if (camera != null) camera.enableTorch(false);
        if (card != null && card.isShowing()) {
            card.setOnDismissListener(null);
            card.dismiss();
        }
        card = ScanCard.show(this, code, getString(R.string.qr_info_banner_text), () -> {
            closedAt = SystemClock.elapsedRealtime();
            busy = false;
            frame.looking(camera != null);
        });
    }

    /** With the phone's own sounds: silent when they are. */
    private void beep() {
        try {
            ToneGenerator t = new ToneGenerator(AudioManager.STREAM_SYSTEM, 70);
            t.startTone(ToneGenerator.TONE_PROP_BEEP, 90);
            view.postDelayed(t::release, 300);
        } catch (RuntimeException ignored) { }          // no sound left to play it with
    }

    @Override
    protected void onDestroy() {
        if (card != null) {
            card.setOnDismissListener(null);
            card.dismiss();
        }
        reader.shutdown();
        super.onDestroy();
    }

    private int dp(float v) { return SheetKit.dp(this, v); }
}
