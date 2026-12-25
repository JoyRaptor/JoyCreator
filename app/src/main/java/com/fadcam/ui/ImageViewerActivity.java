package com.fadcam.ui;

import android.app.ActivityManager;
import android.content.Intent;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.text.TextUtils;
import android.text.format.DateUtils;
import android.view.View;
import android.view.WindowManager;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.TooltipCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;

import com.bumptech.glide.Glide;
import com.bumptech.glide.load.DataSource;
import com.bumptech.glide.load.engine.GlideException;
import com.bumptech.glide.load.resource.bitmap.DownsampleStrategy;
import com.bumptech.glide.request.RequestListener;
import com.bumptech.glide.request.target.Target;
import com.fadcam.FLog;
import com.fadcam.R;
import com.fadcam.forensics.ui.ForensicsEvidenceInfoBottomSheet;
import com.fadcam.forensics.ui.view.MomentStrip;
import com.fadcam.ui.library.LibraryItem;
import com.fadcam.ui.library.LibraryVideoActions;

import java.util.Locale;

import cc.joycreator.photo.PhotoPlane;

/**
 * Joy Creator's own photo viewer, the video player's twin: the whole screen for the picture, its name and buttons on a
 * soft shade that a tap takes away, pull down or Back to close. A picture Detect took also says what was seen and when,
 * shows the other pictures of its moment and opens the video there.
 */
public final class ImageViewerActivity extends AppCompatActivity implements PhotoPlane.Host {

    public static final String EXTRA_SOURCE_VIDEO_URI = "com.fadcam.extra.SOURCE_VIDEO_URI";
    public static final String EXTRA_OPEN_AT_MS = "com.fadcam.extra.OPEN_AT_MS";
    public static final String EXTRA_EVENT_TYPE = "com.fadcam.extra.EVENT_TYPE";
    public static final String EXTRA_CLASS_NAME = "com.fadcam.extra.CLASS_NAME";
    public static final String EXTRA_CONFIDENCE = "com.fadcam.extra.CONFIDENCE";
    public static final String EXTRA_CAPTURED_AT = "com.fadcam.extra.CAPTURED_AT";
    /** The moment (its event) this picture belongs to: its other pictures are shown in a row. */
    public static final String EXTRA_MOMENT = "com.fadcam.extra.MOMENT";
    public static final String EXTRA_SOURCE_LABEL = "com.fadcam.extra.SOURCE_LABEL";

    /** The longest side read, so zooming in finds detail and not a stretched screenful; and the least worth trying. */
    private static final int LONGEST = 4096, SMALL = 1024;

    private PhotoPlane plane;
    private View controls;
    private boolean controlsShown = true;
    private Uri shown;
    private String name, category, moment;

    @Nullable private Uri film;
    private long atMs, takenAt;
    private float sure;
    private String thing, event, label;

    @Override
    protected void onCreate(@Nullable Bundle state) {
        super.onCreate(state);
        Intent in = getIntent();
        shown = in.getData();
        if (shown == null) { finish(); return; }
        String link = in.getStringExtra(EXTRA_SOURCE_VIDEO_URI);
        film = TextUtils.isEmpty(link) ? null : Uri.parse(link);
        atMs = Math.max(0L, in.getLongExtra(EXTRA_OPEN_AT_MS, 0L));
        event = in.getStringExtra(EXTRA_EVENT_TYPE);
        thing = in.getStringExtra(EXTRA_CLASS_NAME);
        sure = in.getFloatExtra(EXTRA_CONFIDENCE, 0f);
        takenAt = in.getLongExtra(EXTRA_CAPTURED_AT, 0L);
        label = in.getStringExtra(EXTRA_SOURCE_LABEL);
        moment = in.getStringExtra(EXTRA_MOMENT);
        category = in.getStringExtra("item_category");
        name = in.getStringExtra("item_display_name");

        setContentView(R.layout.activity_image_viewer);
        wholeScreen();
        plane = findViewById(R.id.imageViewerImage);
        controls = findViewById(R.id.photo_controls);
        if (!TextUtils.isEmpty(name)) ((TextView) findViewById(R.id.imageViewerTitle)).setText(name);
        plane.setHost(this);
        button(R.id.imageViewerBack, R.string.close, this::finish);
        button(R.id.photo_share, R.string.library_action_share, () -> LibraryVideoActions.share(this, card()));
        button(R.id.imageViewerMore, R.string.library_action_details, this::details);
        if (film != null && !TextUtils.isEmpty(moment)) {
            button(R.id.imageViewerFilm, R.string.detect_play_from_here, this::playFilm);
            findViewById(R.id.imageViewerFilm).setVisibility(View.VISIBLE);
        }
        ((MomentStrip) findViewById(R.id.imageViewerMoment)).show(moment, shown, p -> {
            shown = Uri.parse(p.imageUri);
            atMs = Math.max(0L, p.timelineMs);
            sure = p.confidence;
            takenAt = p.capturedEpochMs;
            saySeen();
            load(LONGEST);
        });
        saySeen();
        load(LONGEST);
    }

    private void button(int id, int words, @NonNull Runnable act) {
        View v = findViewById(id);
        v.setContentDescription(getString(words));
        TooltipCompat.setTooltipText(v, getString(words));
        v.setOnClickListener(x -> act.run());
    }

    private void load(int longest) {
        ActivityManager am = (ActivityManager) getSystemService(ACTIVITY_SERVICE);
        int most = am != null && am.isLowRamDevice() ? Math.min(longest, LONGEST / 2) : longest;
        Uri what = shown;
        findViewById(R.id.photo_trouble).setVisibility(View.GONE);
        Glide.with(this).load(what).override(most).downsample(DownsampleStrategy.CENTER_INSIDE).listener(new RequestListener<Drawable>() {
            @Override
            public boolean onLoadFailed(@Nullable GlideException e, @Nullable Object model, @NonNull Target<Drawable> t, boolean first) {
                FLog.w("PhotoViewer", "could not show " + what + " at " + most + ": " + e);
                plane.post(() -> {
                    if (isFinishing() || isDestroyed() || !what.equals(shown)) return;
                    if (most > SMALL) load(SMALL);        // no memory for the large one: a small one is still the photo
                    else findViewById(R.id.photo_trouble).setVisibility(View.VISIBLE);
                });
                return false;
            }

            @Override
            public boolean onResourceReady(@NonNull Drawable d, @NonNull Object model, Target<Drawable> t, @NonNull DataSource s, boolean first) {
                return false;
            }
        }).into(plane);
    }

    /** What Detect saw, how sure it was and when; nothing under an ordinary photo. */
    private void saySeen() {
        String when = takenAt <= 0L ? null : DateUtils.formatDateTime(this, takenAt, DateUtils.FORMAT_SHOW_DATE
                | DateUtils.FORMAT_SHOW_YEAR | DateUtils.FORMAT_ABBREV_MONTH | DateUtils.FORMAT_SHOW_TIME);
        String what = !TextUtils.isEmpty(thing) ? thing : event;
        String words = when;
        if (!TextUtils.isEmpty(what) || sure > 0f) {
            words = getString(R.string.photo_seen,
                    TextUtils.isEmpty(what) ? getString(R.string.photo_something) : what.toUpperCase(Locale.getDefault()),
                    Math.round(sure * 100f), when == null ? getString(R.string.forensics_unknown_time) : when);
        }
        TextView v = findViewById(R.id.imageViewerMeta);
        v.setText(words);
        v.setVisibility(words == null ? View.INVISIBLE : View.VISIBLE);   // its place keeps the buttons to the right
    }

    @NonNull
    private LibraryItem card() { return LibraryVideoActions.item(shown, name, category, "image/*"); }

    private void details() {
        if ("MINIAPPS".equals(category)) {
            ScanInfoBottomSheet.newInstance(shown.toString(), name != null ? name : shown.getLastPathSegment())
                    .show(getSupportFragmentManager(), "scan_info");
        } else if (film != null || !TextUtils.isEmpty(moment) || !TextUtils.isEmpty(thing) || !TextUtils.isEmpty(event)) {
            ForensicsEvidenceInfoBottomSheet.newInstance(thing, event, sure, takenAt, atMs, label,
                    film != null ? film.toString() : null, shown.toString()).show(getSupportFragmentManager(), "seen_info");
        } else {
            LibraryVideoActions.showDetails(this, card());
        }
    }

    private void playFilm() {
        startActivity(new Intent(this, VideoPlayerActivity.class).setData(film).putExtra(EXTRA_OPEN_AT_MS, atMs)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
    }

    // ---- the picture's own touches ------------------------------------------------------------------

    @Override
    public void tapped() {
        controlsShown = !controlsShown;
        controls.animate().cancel();
        if (controlsShown) controls.setVisibility(View.VISIBLE);
        controls.animate().alpha(controlsShown ? 1f : 0f).setDuration(controlsShown ? 160 : 220)
                .withEndAction(() -> { if (!controlsShown) controls.setVisibility(View.INVISIBLE); }).start();
    }

    @Override
    public void pulled(float down) {
        if (down > 0f) {
            float share = Math.min(1f, down / Math.max(1f, plane.getHeight()));
            plane.animate().cancel();
            plane.setTranslationY(down);
            plane.setScaleX(1f - share * 0.25f);
            plane.setScaleY(1f - share * 0.25f);
            plane.setAlpha(1f - share * 0.7f);
            if (controlsShown) controls.setAlpha(Math.max(0f, 1f - share * 5f));
        } else {
            plane.animate().translationY(0f).scaleX(1f).scaleY(1f).alpha(1f).setDuration(180).start();
            if (controlsShown) controls.animate().alpha(1f).setDuration(180).start();
        }
    }

    @Override
    public void pulledAway() {
        finish();
        overridePendingTransition(0, android.R.anim.fade_out);
    }

    private void wholeScreen() {
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        WindowInsetsControllerCompat c = WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView());
        c.hide(WindowInsetsCompat.Type.systemBars());
        c.setSystemBarsBehavior(WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            getWindow().getAttributes().layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        }
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.photo_bars), (v, all) -> {
            Insets hole = all.getInsets(WindowInsetsCompat.Type.displayCutout());
            v.setPadding(hole.left, hole.top, hole.right, hole.bottom);
            return all;
        });
    }
}
