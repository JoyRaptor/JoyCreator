package com.fadcam.ui.miniapps;

import android.Manifest;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.AssetFileDescriptor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Matrix;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Bundle;
import android.util.Size;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.widget.TextView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
import androidx.annotation.WorkerThread;
import androidx.appcompat.app.AppCompatActivity;
import androidx.camera.core.Camera;
import androidx.camera.core.CameraSelector;
import androidx.camera.core.ImageAnalysis;
import androidx.camera.core.ImageProxy;
import androidx.camera.core.Preview;
import androidx.camera.lifecycle.ProcessCameraProvider;
import androidx.camera.view.PreviewView;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;

import com.fadcam.FLog;
import com.fadcam.R;
import com.fadcam.ui.dialogkit.JoyToast;
import com.fadcam.ui.faditor.SheetKit;
import com.fadcam.ui.faditor.Studio;
import com.google.android.material.chip.ChipGroup;
import com.google.common.util.concurrent.ListenableFuture;
import com.google.zxing.Result;

import java.io.IOException;
import java.io.InputStream;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

import cc.joycreator.scan.CodeReader;
import cc.joycreator.scan.CodeWords;
import cc.joycreator.scan.ScanFrame;
import cc.joycreator.scan.ScanKeep;

/** Reads a QR code or barcode with the camera or from a picture, says what is in it, and keeps it for the Library. */
public class QRScannerActivity extends AppCompatActivity {

    private static final String TAG = "Scanner";
    private static final Size FINE = new Size(1280, 720);
    /** A picture is read no larger than this: small codes stay sharp, and any phone has the memory. */
    private static final int MOST_DOTS = 3000;

    /** Answers "no" for the person: a test cannot take a permission away without ending the app. */
    @VisibleForTesting public static volatile boolean refuses;

    private final ExecutorService work = Executors.newSingleThreadExecutor();
    /** False from the moment a code is found until "Scan again". */
    private final AtomicBoolean looking = new AtomicBoolean(true);
    private ActivityResultLauncher<String> gallery, permission;
    @Nullable private Camera camera;
    private boolean torch;
    private ScanFrame frame;
    private View tools, card;
    private TextView lamp;

    @Override protected void onCreate(@Nullable Bundle state) {
        super.onCreate(state);
        gallery = registerForActivityResult(new ActivityResultContracts.GetContent(), this::picked);
        permission = registerForActivityResult(new ActivityResultContracts.RequestPermission(), this::answered);
        setContentView(R.layout.activity_scan);
        frame = findViewById(R.id.qr_frame);
        tools = findViewById(R.id.qr_tools);
        card = findViewById(R.id.qr_result_container);
        card.setBackground(SheetKit.sheetBackground(this));
        lamp = button(R.id.qr_torch, R.string.torch_press_on, () -> torch(!torch));
        lamp.setBackground(SheetKit.pillBackground(this, Studio.RAISED));
        button(R.id.qr_gallery, R.string.qr_hv_gallery, () -> gallery.launch("image/*"))
                .setBackground(SheetKit.pillBackground(this, Studio.RAISED));
        button(R.id.qr_close, R.string.button_close, this::finish);
        edges();
        frame.look(true);
        if (refuses) answered(false);
        else if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) start();
        else if (state == null) permission.launch(Manifest.permission.CAMERA);
    }

    private void answered(boolean yes) {
        if (yes) {
            start();
            return;
        }
        JoyToast.warn(this, R.string.qr_scanner_camera_permission_required, JoyToast.LENGTH_SHORT).show();
        finish();
    }

    private TextView button(int id, int label, Runnable what) {
        TextView v = findViewById(id);
        SheetKit.label(v, getString(label));
        SheetKit.press(v);
        v.setOnClickListener(x -> what.run());
        return v;
    }

    private void edges() {
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        getWindow().setStatusBarColor(Color.TRANSPARENT);
        getWindow().setNavigationBarColor(Color.TRANSPARENT);
        WindowInsetsControllerCompat bars = WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView());
        bars.setAppearanceLightStatusBars(false);
        bars.setAppearanceLightNavigationBars(false);
        // the wall brings its own padding, so the sheet's is given here and not in the layout
        int side = SheetKit.dp(this, 20), high = SheetKit.dp(this, 26), low = SheetKit.dp(this, 20);
        card.setPadding(side, high, side, low);
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(android.R.id.content), (v, w) -> {
            Insets in = w.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
            findViewById(R.id.qr_edges).setPadding(in.left, in.top, in.right, in.bottom);
            card.setPadding(side + in.left, high, side + in.right, low + in.bottom);
            return w;
        });
    }

    // ---- the camera

    private void start() {
        ListenableFuture<ProcessCameraProvider> soon = ProcessCameraProvider.getInstance(this);
        soon.addListener(() -> {
            if (isDestroyed()) return;
            try {
                ProcessCameraProvider all = soon.get();
                Preview see = new Preview.Builder().setTargetResolution(FINE).build();
                see.setSurfaceProvider(((PreviewView) findViewById(R.id.qr_preview)).getSurfaceProvider());
                ImageAnalysis read = new ImageAnalysis.Builder().setTargetResolution(FINE)
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build();
                read.setAnalyzer(work, this::read);
                all.unbindAll();
                camera = all.bindToLifecycle(this, CameraSelector.DEFAULT_BACK_CAMERA, see, read);
            } catch (Exception e) {                                     // the gallery still works
                FLog.e(TAG, "the camera would not open", e);
                ((TextView) findViewById(R.id.qr_hint_text)).setText(R.string.scan_no_camera);
                frame.look(false);
            }
        }, ContextCompat.getMainExecutor(this));
    }

    @WorkerThread
    private void read(@NonNull ImageProxy image) {
        try (ImageProxy i = image) {
            if (!looking.get()) return;
            int turn = i.getImageInfo().getRotationDegrees(), w = i.getWidth(), h = i.getHeight();
            ImageProxy.PlaneProxy light = i.getPlanes()[0];
            byte[] up = CodeReader.upright(light.getBuffer(), light.getRowStride(), w, h, turn);
            Result r = turn % 180 == 0 ? CodeReader.frame(up, w, h) : CodeReader.frame(up, h, w);
            if (r != null && looking.compareAndSet(true, false)) found(r, upright(i.toBitmap(), turn));
        } catch (RuntimeException e) {
            FLog.w(TAG, "one picture of the camera could not be read", e);
        }
    }

    private static Bitmap upright(Bitmap b, int turn) {
        if (turn == 0) return b;
        Matrix m = new Matrix();
        m.postRotate(turn);
        return Bitmap.createBitmap(b, 0, 0, b.getWidth(), b.getHeight(), m, true);
    }

    private void torch(boolean on) {
        if (camera == null || !camera.getCameraInfo().hasFlashUnit()) {
            if (on) JoyToast.warn(this, R.string.torch_unavailable, JoyToast.LENGTH_SHORT).show();
            return;
        }
        torch = on;
        camera.getCameraControl().enableTorch(on);
        lamp.setText(on ? "flashlight_on" : "flashlight_off");
        lamp.setTextColor(on ? Studio.ON_GO : Studio.INK);
        lamp.setBackground(SheetKit.pillBackground(this, on ? Studio.ARMED : Studio.RAISED));
        SheetKit.label(lamp, getString(on ? R.string.torch_press_off : R.string.torch_press_on));
    }

    // ---- a picture

    private void picked(@Nullable Uri uri) {
        if (uri == null) return;
        work.execute(() -> {
            try {
                Bitmap b = open(uri);
                if (b == null) {
                    trouble(R.string.qr_scanner_could_not_load);
                    return;
                }
                int w = b.getWidth(), h = b.getHeight();
                int[] dots = new int[w * h];
                b.getPixels(dots, 0, w, 0, 0, w, h);
                Result r = CodeReader.picture(dots, w, h);
                if (r == null) trouble(R.string.qr_scanner_no_barcode);
                else if (looking.compareAndSet(true, false)) found(r, b);   // what you picked, not what the camera sees next
            } catch (IOException | RuntimeException | OutOfMemoryError e) {
                FLog.e(TAG, "the picture could not be read", e);
                trouble(R.string.qr_scanner_failed_process);
            }
        });
    }

    @Nullable private Bitmap open(Uri uri) throws IOException {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        try (InputStream in = getContentResolver().openInputStream(uri)) { BitmapFactory.decodeStream(in, null, o); }
        o.inJustDecodeBounds = false;
        o.inSampleSize = 1;
        while (Math.max(o.outWidth, o.outHeight) / o.inSampleSize > MOST_DOTS) o.inSampleSize *= 2;
        try (InputStream in = getContentResolver().openInputStream(uri)) { return BitmapFactory.decodeStream(in, null, o); }
    }

    private void trouble(int words) {
        runOnUiThread(() -> {
            if (!isDestroyed()) JoyToast.warn(this, words, JoyToast.LENGTH_SHORT).show();
        });
    }

    // ---- what it says

    @WorkerThread
    private void found(@NonNull Result r, @Nullable Bitmap picture) {
        String words = r.getText(), format = r.getBarcodeFormat().name();
        runOnUiThread(() -> {
            if (!isDestroyed()) say(words, format);
        });
        ScanKeep.keep(getApplicationContext(), words, format, picture);
    }

    private void say(String words, String format) {
        frame.performHapticFeedback(HapticFeedbackConstants.CONFIRM);
        beep();
        frame.look(false);
        if (torch) torch(false);
        ((TextView) findViewById(R.id.qr_result_format)).setText(CodeWords.badge(format));
        ((TextView) findViewById(R.id.qr_result_text)).setText(words);
        View scroll = findViewById(R.id.qr_result_scroll);
        scroll.scrollTo(0, 0);

        ChipGroup row = findViewById(R.id.qr_result_buttons);
        row.setChipSpacing(SheetKit.dp(this, 8));
        row.removeAllViews();
        String link = CodeWords.link(words);
        if (link != null) add(row, R.id.qr_btn_open, R.string.scan_open_link, true, () -> open(link));
        add(row, R.id.qr_btn_copy, R.string.button_copy, link == null, () -> {
            getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText(getString(R.string.qr_result_scanned_label), words));
            JoyToast.done(this, R.string.qr_scanner_copied, JoyToast.LENGTH_SHORT).show();
        });
        add(row, R.id.qr_btn_share, R.string.button_share, false, () -> startActivity(Intent.createChooser(
                new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, words), null)));
        add(row, R.id.qr_btn_scan_again, R.string.button_scan_again, false, this::again);

        tools.setVisibility(View.INVISIBLE);
        card.animate().cancel();
        card.setAlpha(1f);
        card.setVisibility(View.VISIBLE);
        card.post(() -> {
            // long words scroll, so that the buttons stay on the screen
            int most = getResources().getDisplayMetrics().heightPixels * 2 / 5;
            ViewGroup.LayoutParams lp = scroll.getLayoutParams();
            int tall = ((ViewGroup) scroll).getChildAt(0).getHeight();
            lp.height = tall > most ? most : ViewGroup.LayoutParams.WRAP_CONTENT;
            scroll.setLayoutParams(lp);
        });
        card.setTranslationY(SheetKit.dp(this, 280));
        card.animate().translationY(0).setDuration(260).setInterpolator(new DecelerateInterpolator()).start();
    }

    private void add(ChipGroup row, int id, int words, boolean first, Runnable what) {
        TextView b = SheetKit.pillButton(this, getString(words), first, v -> what.run());
        b.setId(id);
        row.addView(b, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    private void open(String link) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(link)));
        } catch (ActivityNotFoundException e) {
            JoyToast.warn(this, R.string.scan_no_browser, JoyToast.LENGTH_SHORT).show();
        }
    }

    private void again() {
        card.animate().alpha(0f).setDuration(160).withEndAction(() -> {
            card.setVisibility(View.GONE);
            tools.setVisibility(View.VISIBLE);
            frame.look(camera != null);
            looking.set(true);
        }).start();
    }

    private void beep() {
        MediaPlayer p = new MediaPlayer();
        try (AssetFileDescriptor f = getAssets().openFd("audio/qrscanner_beep.mp3")) {
            p.setDataSource(f.getFileDescriptor(), f.getStartOffset(), f.getLength());
            p.setOnCompletionListener(MediaPlayer::release);
            p.prepare();
            p.start();
        } catch (IOException | RuntimeException e) {
            FLog.w(TAG, "no beep", e);
            p.release();
        }
    }

    @Override protected void onDestroy() {
        work.shutdown();
        super.onDestroy();
    }
}
