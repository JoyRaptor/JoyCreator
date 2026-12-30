package com.fadcam.ui.miniapps;

import android.Manifest;
import android.annotation.SuppressLint;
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
import android.os.Handler;
import android.os.Looper;
import android.os.PersistableBundle;
import android.provider.Settings;
import android.util.Size;
import android.view.HapticFeedbackConstants;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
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
import androidx.camera.core.CameraState;
import androidx.camera.core.ImageAnalysis;
import androidx.camera.core.ImageProxy;
import androidx.camera.core.Preview;
import androidx.camera.core.ZoomState;
import androidx.camera.lifecycle.ProcessCameraProvider;
import androidx.camera.view.PreviewView;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;

import com.fadcam.FLog;
import com.fadcam.R;
import com.fadcam.ui.dialogkit.JoyToast;
import com.fadcam.ui.dialogkit.NoFilePicker;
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

import cc.joycreator.filming.Filming;
import cc.joycreator.scan.CodeDoes;
import cc.joycreator.scan.CodeKind;
import cc.joycreator.scan.CodeReader;
import cc.joycreator.scan.CodeWords;
import cc.joycreator.scan.ScanFrame;
import cc.joycreator.scan.ScanKeep;

/** Reads a QR code or barcode with the camera or from a picture, says what is in it, and keeps it for the Library. */
public class QRScannerActivity extends AppCompatActivity {

    /** Set to true to get the first code back as {@link #EXTRA_CODE} and nothing else: not shown, not kept. */
    public static final String EXTRA_WANT_CODE = "want_code";
    public static final String EXTRA_CODE = "code";

    private static final String TAG = "Scanner";
    private static final Size FINE = new Size(1280, 720);
    /** A picture is read no larger than this: small codes stay sharp, and any phone has the memory. */
    private static final int MOST_DOTS = 3000;
    private static final long LOOK_MS = 500, REST_MS = 1500;
    private static final int TRIES = 3;

    /** Answers "no" for the person: a test cannot take a permission away without ending the app. */
    @VisibleForTesting public static volatile boolean refuses;

    private final ExecutorService work = Executors.newSingleThreadExecutor();
    /** False from the moment a code is found until "Scan again". */
    private final AtomicBoolean looking = new AtomicBoolean(true);
    private ActivityResultLauncher<String> gallery, permission;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable look = this::look, tick = this::tick;
    private Filming filming;
    /** Null while it is not ours, with what we asked of it. */
    @Nullable private Camera camera;
    private ProcessCameraProvider cameras;
    private Preview see;
    private ImageAnalysis eyes;
    /** In front; a recorder has the camera; the camera is being asked for; somebody else had it a moment ago. */
    private boolean up, taken, opening, resting;
    private int tries, ticks, hint;
    /** Pictures of the camera; counted on the reader's own thread. */
    private long nth;
    private boolean torch;
    private ScanFrame frame;
    private View tools, card;
    private TextView lamp;

    @Override protected void onCreate(@Nullable Bundle state) {
        super.onCreate(state);
        gallery = registerForActivityResult(new ActivityResultContracts.GetContent(), this::picked);
        permission = registerForActivityResult(new ActivityResultContracts.RequestPermission(), this::answered);
        filming = Filming.of(this);
        setContentView(R.layout.activity_scan);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        frame = findViewById(R.id.qr_frame);
        pinch();
        findViewById(R.id.qr_hint_text).setOnClickListener(v -> askAgain());
        tools = findViewById(R.id.qr_tools);
        card = findViewById(R.id.qr_result_container);
        card.setBackground(SheetKit.sheetBackground(this));
        lamp = button(R.id.qr_torch, R.string.torch_press_on, () -> torch(!torch));
        lamp.setBackground(SheetKit.pillBackground(this, Studio.RAISED));
        button(R.id.qr_gallery, R.string.qr_hv_gallery, () -> NoFilePicker.ask(this, gallery, "image/*"))
                .setBackground(SheetKit.pillBackground(this, Studio.RAISED));
        button(R.id.qr_close, R.string.button_close, this::finish);
        edges();
        if (refuses) answered(false);
        else if (!allowed() && state == null) permission.launch(Manifest.permission.CAMERA);
    }

    private void answered(boolean yes) {
        if (yes) {
            look();
            return;
        }
        shows();
    }

    /** A tap on the words that say why there is no camera. */
    private void askAgain() {
        if (camera != null || taken) return;
        if (allowed()) {
            tries = 0;
            look();
        } else if (ActivityCompat.shouldShowRequestPermissionRationale(this, Manifest.permission.CAMERA)) {
            permission.launch(Manifest.permission.CAMERA);
        } else {                                    // Android does not ask a third time
            try {
                startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", getPackageName(), null)));
            } catch (ActivityNotFoundException e) {
                JoyToast.warn(this, R.string.no_app_settings_page, JoyToast.LENGTH_LONG).show();
            }
        }
    }

    /** Two fingers bring a far code closer. */
    @SuppressLint("ClickableViewAccessibility")
    private void pinch() {
        ScaleGestureDetector fingers = new ScaleGestureDetector(this, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override public boolean onScale(@NonNull ScaleGestureDetector d) {
                ZoomState now = camera == null ? null : camera.getCameraInfo().getZoomState().getValue();
                if (now == null) return false;
                camera.getCameraControl().setZoomRatio(Math.max(now.getMinZoomRatio(), Math.min(now.getMaxZoomRatio(), now.getZoomRatio() * d.getScaleFactor())));
                return true;
            }
        });
        frame.setOnTouchListener((v, e) -> fingers.onTouchEvent(e));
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

    /** One of our recorders has it, or it is free: looked at often, since a take can begin from outside the app. */
    private void tick() {
        if (ticks++ % 4 == 0) filming.ask();
        look();
        main.postDelayed(tick, LOOK_MS);
    }

    @Override protected void onResume() {
        super.onResume();
        up = true;
        resting = false;
        tries = ticks = 0;
        filming.listen(look);
        tick();
    }

    /** Whatever covers the scanner may want the camera: a take started from the home screen does. */
    @Override protected void onPause() {
        up = false;
        filming.leave(look);
        main.removeCallbacksAndMessages(null);
        letGo();
        super.onPause();
    }

    private boolean allowed() {
        return !refuses && ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED;
    }

    private void look() {
        if (!up) return;
        boolean was = taken;
        taken = filming.taken();
        if (was && !taken) tries = 0;
        if (taken) letGo();
        else if (camera == null && !opening && !resting && tries < TRIES && allowed()) start();
        shows();
    }

    /** What stands on the screen: the camera with its frame, or why there is none. */
    private void shows() {
        boolean may = allowed(), sees = !taken && may && tries < TRIES;
        findViewById(R.id.qr_preview).setVisibility(sees ? View.VISIBLE : View.INVISIBLE);
        frame.setVisibility(sees ? View.VISIBLE : View.INVISIBLE);
        frame.look(looking.get());
        int words = taken ? R.string.scan_camera_filming : !may ? R.string.scan_needs_camera : sees ? R.string.qr_scanner_hint : R.string.scan_no_camera;
        if (words != hint) ((TextView) findViewById(R.id.qr_hint_text)).setText(hint = words);      // said once, not twice a second
        boolean light = camera != null ? camera.getCameraInfo().hasFlashUnit()
                : sees && getPackageManager().hasSystemFeature(PackageManager.FEATURE_CAMERA_FLASH);
        lamp.setVisibility(light ? View.VISIBLE : View.GONE);
    }

    private void start() {
        opening = true;
        ListenableFuture<ProcessCameraProvider> soon = ProcessCameraProvider.getInstance(this);
        soon.addListener(() -> {
            opening = false;
            if (!up || filming.taken()) return;             // a take began meanwhile
            try {
                cameras = soon.get();
                see = new Preview.Builder().setTargetResolution(FINE).build();
                see.setSurfaceProvider(((PreviewView) findViewById(R.id.qr_preview)).getSurfaceProvider());
                eyes = new ImageAnalysis.Builder().setTargetResolution(FINE)
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build();
                eyes.setAnalyzer(work, this::read);
                CameraSelector back = CameraSelector.DEFAULT_BACK_CAMERA;      // some tablets have only the other one
                camera = cameras.bindToLifecycle(this, cameras.hasCamera(back) ? back : CameraSelector.DEFAULT_FRONT_CAMERA, see, eyes);
                camera.getCameraInfo().getCameraState().observe(this, this::changed);
            } catch (Exception e) {                                     // the gallery still works
                FLog.e(TAG, "the camera would not open", e);
                tries = TRIES;
            }
            shows();
        }, ContextCompat.getMainExecutor(this));
    }

    /**
     * Somebody else has the camera. CameraX would go on taking it back; that somebody may be a take, so it is let go of, and
     * tried again a few times after a rest: the room we came from may only be closing it.
     */
    private void changed(CameraState s) {
        CameraState.StateError e = s.getError();
        if (s.getType() == CameraState.Type.CLOSED || s.getType() == CameraState.Type.CLOSING) return;      // the last time's
        if (e == null || e.getCode() != CameraState.ERROR_CAMERA_IN_USE && e.getCode() != CameraState.ERROR_MAX_CAMERAS_IN_USE) return;
        main.post(() -> {
            if (camera == null) return;
            FLog.i(TAG, "somebody else has the camera");
            letGo();
            tries++;
            resting = true;
            filming.ask();
            shows();
            main.postDelayed(() -> resting = false, REST_MS);
        });
    }

    /** Only what is ours: a face-tracked puppet over another app may have its own camera open in this process. */
    private void letGo() {
        if (camera == null) return;
        if (torch) torch(false);
        camera.getCameraInfo().getCameraState().removeObservers(this);
        cameras.unbind(see, eyes);
        camera = null;
    }

    @WorkerThread
    private void read(@NonNull ImageProxy image) {
        try (ImageProxy i = image) {
            if (!looking.get()) return;
            int turn = i.getImageInfo().getRotationDegrees(), w = i.getWidth(), h = i.getHeight();
            ImageProxy.PlaneProxy light = i.getPlanes()[0];
            byte[] up = CodeReader.upright(light.getBuffer(), light.getRowStride(), w, h, turn);
            Result r = turn % 180 == 0 ? CodeReader.frame(up, w, h, nth++) : CodeReader.frame(up, h, w, nth++);
            if (r == null || !looking.compareAndSet(true, false)) return;
            Bitmap seen = null;
            try {
                seen = upright(i.toBitmap(), turn);
            } catch (RuntimeException | OutOfMemoryError e) {           // its words are shown all the same
                FLog.w(TAG, "no picture of the code", e);
            }
            found(r, seen);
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
        if (camera == null) return;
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
        JoyToast.warn(getApplicationContext(), words, JoyToast.LENGTH_SHORT).show();      // on whatever screen is there by now
    }

    // ---- what it says

    @WorkerThread
    private void found(@NonNull Result r, @Nullable Bitmap picture) {
        String words = r.getText(), format = r.getBarcodeFormat().name();
        if (getIntent().getBooleanExtra(EXTRA_WANT_CODE, false)) {
            runOnUiThread(() -> {
                setResult(RESULT_OK, new android.content.Intent().putExtra(EXTRA_CODE, words));
                finish();
            });
            return;
        }
        runOnUiThread(() -> {
            if (!isDestroyed()) say(words, format);
        });
        if (ScanKeep.keep(getApplicationContext(), words, format, picture)) return;
        runOnUiThread(() -> {
            // on the card: its words and "Copy" are all that is left of this scan
            if (isFinishing() || isDestroyed()) trouble(R.string.scan_not_kept);
            else findViewById(R.id.qr_result_not_kept).setVisibility(View.VISIBLE);
        });
    }

    private void say(String words, String format) {
        frame.performHapticFeedback(HapticFeedbackConstants.CONFIRM);
        beep();
        frame.look(false);
        if (torch) torch(false);
        ((TextView) findViewById(R.id.qr_result_format)).setText(CodeWords.badge(format));
        ((TextView) findViewById(R.id.qr_result_text)).setText(words);
        findViewById(R.id.qr_result_not_kept).setVisibility(View.GONE);
        View scroll = findViewById(R.id.qr_result_scroll);
        scroll.scrollTo(0, 0);

        ChipGroup row = findViewById(R.id.qr_result_buttons);
        row.setChipSpacing(SheetKit.dp(this, 8));
        row.removeAllViews();
        CodeKind is = CodeKind.of(words, format);
        int name = CodeDoes.name(is), does = CodeDoes.words(is);
        TextView kind = findViewById(R.id.qr_result_kind), big = findViewById(R.id.qr_result_big), all = findViewById(R.id.qr_result_text);
        kind.setVisibility(name == 0 ? View.GONE : View.VISIBLE);
        if (name != 0) kind.setText(name);
        big.setVisibility(is.big == null ? View.GONE : View.VISIBLE);
        big.setText(is.big);
        all.setTextSize(is.big == null ? 17 : 13);              // the whole of it, smaller under what matters
        all.setTextColor(is.big == null ? Studio.INK : Studio.INK_DIM);
        if (does != 0) add(row, R.id.qr_btn_open, does, true, () -> open(is, words));
        if (is.password() != null) add(row, R.id.qr_btn_password, R.string.scan_copy_password, false, () -> {
            copy(is.password(), true);
            JoyToast.done(this, R.string.qr_scanner_copied, JoyToast.LENGTH_SHORT).show();
        });
        add(row, R.id.qr_btn_copy, R.string.button_copy, does == 0, () -> {
            copy(words, is.password() != null);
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

    private void open(CodeKind is, String words) {
        try {
            startActivity(CodeDoes.page(is, words));
        } catch (ActivityNotFoundException | SecurityException e) {
            JoyToast.warn(this, is.kind == CodeKind.Kind.LINK ? R.string.scan_no_browser : R.string.scan_no_app, JoyToast.LENGTH_SHORT).show();
            return;
        }
        if (!CodeDoes.byHand(is) || is.password() == null) return;
        copy(is.password(), true);
        JoyToast.done(getApplicationContext(), getString(R.string.scan_wifi_pick, is.big), JoyToast.LENGTH_LONG).show();
    }

    /** {@code secret}: Android does not show a password on the screen as it is copied. */
    private void copy(String words, boolean secret) {
        ClipData c = ClipData.newPlainText(getString(R.string.qr_result_scanned_label), words);
        if (secret) {
            PersistableBundle b = new PersistableBundle();
            b.putBoolean("android.content.extra.IS_SENSITIVE", true);
            c.getDescription().setExtras(b);
        }
        getSystemService(ClipboardManager.class).setPrimaryClip(c);
    }

    private void again() {
        card.animate().alpha(0f).setDuration(160).withEndAction(() -> {
            card.setVisibility(View.GONE);
            tools.setVisibility(View.VISIBLE);
            looking.set(true);
            shows();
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
