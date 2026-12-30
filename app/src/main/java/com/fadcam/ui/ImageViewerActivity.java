package com.fadcam.ui;

import android.app.ActivityManager;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;

import com.bumptech.glide.Glide;
import com.bumptech.glide.RequestBuilder;
import com.bumptech.glide.load.DataSource;
import com.bumptech.glide.load.engine.GlideException;
import com.bumptech.glide.load.resource.bitmap.DownsampleStrategy;
import com.bumptech.glide.request.RequestListener;
import com.bumptech.glide.request.target.Target;
import com.fadcam.Constants;
import com.fadcam.FLog;
import com.fadcam.R;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.forensics.ui.MomentInfo;
import com.fadcam.forensics.ui.view.MomentStrip;
import com.fadcam.ui.faditor.SheetKit;
import com.fadcam.ui.library.LibraryItem;
import com.fadcam.ui.library.LibraryVideoActions;
import com.fadcam.ui.theme.ThemeChoices;

import java.text.DateFormat;
import java.util.Date;

import cc.joycreator.look.PictureCaption;
import cc.joycreator.look.PictureView;

/**
 * A picture on its own: the Library's photos and drawings, a scan, a picture Detect found, one another app hands over.
 * It looks and moves like our video player ({@link com.fadcam.ui.player.PlayerActivity}). Its class name and extras are
 * what every room, and the emulator scripts, call it by.
 */
public class ImageViewerActivity extends AppCompatActivity implements PictureView.Room {

    public static final String EXTRA_SOURCE_VIDEO_URI = "com.fadcam.extra.SOURCE_VIDEO_URI";
    public static final String EXTRA_OPEN_AT_MS = "com.fadcam.extra.OPEN_AT_MS";
    public static final String EXTRA_EVENT_TYPE = "com.fadcam.extra.EVENT_TYPE";
    public static final String EXTRA_CLASS_NAME = "com.fadcam.extra.CLASS_NAME";
    public static final String EXTRA_CONFIDENCE = "com.fadcam.extra.CONFIDENCE";
    public static final String EXTRA_CAPTURED_AT = "com.fadcam.extra.CAPTURED_AT";
    /** One of Detect's moments: its other pictures are shown in a row. */
    public static final String EXTRA_MOMENT = "com.fadcam.extra.MOMENT";
    public static final String EXTRA_SOURCE_LABEL = "com.fadcam.extra.SOURCE_LABEL";

    private static final String SHOWN = "shown";
    /** Sharp when you come close, and still small enough for any phone to draw. */
    private static final int MOST_DOTS = 3072;
    /** For a phone with little memory; and when even that was too much, the last try. */
    private static final int FEWER_DOTS = 2048, LEAST_DOTS = 1024;

    /** The picture on screen, and what Detect knows of it (another one of its moment brings its own). */
    private Uri shown;
    private float sure;
    private long takenAt, atInFilm;

    private String kind, event, name, category;
    @Nullable private Uri film;
    private View controls;
    private boolean bare;

    @Override
    protected void onCreate(@Nullable Bundle was) {
        // the sheets it opens wear the app's theme
        String theme = SharedPreferencesManager.getInstance(this).sharedPreferences.getString(Constants.PREF_APP_THEME, null);
        setTheme(ThemeChoices.DARK.equals(ThemeChoices.migrate(theme)) ? R.style.Theme_FadCam_Amoled : R.style.Theme_FadCam_JoyCreator);
        super.onCreate(was);
        Intent asked = getIntent();
        if (asked.getData() == null) {
            FLog.w("Pictures", "opened without a picture");
            com.fadcam.ui.dialogkit.JoyToast.error(this, R.string.look_cannot_open, android.widget.Toast.LENGTH_SHORT).show();
            finish();
            return;
        }
        read(asked, was != null ? was : Bundle.EMPTY);
        setContentView(R.layout.activity_picture);
        controls = findViewById(R.id.look_controls);
        ((PictureView) findViewById(R.id.look_picture)).setRoom(this);
        if (name != null && !name.isEmpty()) ((TextView) findViewById(R.id.look_name)).setText(name);
        edges();

        button(R.id.look_close, R.string.universal_close, this::finish);
        button(R.id.look_share, R.string.library_action_share, () -> LibraryVideoActions.share(this, card()));
        button(R.id.look_details, R.string.library_action_details, this::details);
        String moment = asked.getStringExtra(EXTRA_MOMENT);
        if (film != null && moment != null && !moment.isEmpty()) {
            button(R.id.look_film, R.string.detect_play_from_here, this::playFilm);
            findViewById(R.id.look_film).setVisibility(View.VISIBLE);
        }
        MomentStrip others = findViewById(R.id.look_moment);
        others.show(moment, shown, p -> {
            shown = Uri.parse(p.imageUri);
            atInFilm = Math.max(0L, p.timelineMs);
            sure = p.confidence;
            takenAt = p.capturedEpochMs;
            picture();
        });
        // the row comes in its own time, and the shade under it with it
        controls.getViewTreeObserver().addOnGlobalLayoutListener(this::shade);
        picture();
    }

    private void read(Intent asked, Bundle was) {
        kind = asked.getStringExtra(EXTRA_CLASS_NAME);
        event = asked.getStringExtra(EXTRA_EVENT_TYPE);
        name = asked.getStringExtra("item_display_name");
        category = asked.getStringExtra("item_category");
        String from = asked.getStringExtra(EXTRA_SOURCE_VIDEO_URI);
        film = from == null || from.isEmpty() ? null : Uri.parse(from);
        // the phone was turned: the one of the moment you had picked
        Uri picked = was.getParcelable(SHOWN);
        shown = picked != null ? picked : asked.getData();
        sure = was.getFloat(EXTRA_CONFIDENCE, asked.getFloatExtra(EXTRA_CONFIDENCE, 0f));
        takenAt = was.getLong(EXTRA_CAPTURED_AT, asked.getLongExtra(EXTRA_CAPTURED_AT, 0L));
        atInFilm = was.getLong(EXTRA_OPEN_AT_MS, Math.max(0L, asked.getLongExtra(EXTRA_OPEN_AT_MS, 0L)));
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle out) {
        super.onSaveInstanceState(out);
        out.putParcelable(SHOWN, shown);
        out.putFloat(EXTRA_CONFIDENCE, sure);
        out.putLong(EXTRA_CAPTURED_AT, takenAt);
        out.putLong(EXTRA_OPEN_AT_MS, atInFilm);
    }

    private void picture() {
        ((TextView) findViewById(R.id.imageViewerMeta)).setText(caption());
        trouble(false);
        boolean little = getSystemService(ActivityManager.class).isLowRamDevice();
        read(little ? FEWER_DOTS : MOST_DOTS).error(read(LEAST_DOTS).listener(new RequestListener<Drawable>() {
            @Override public boolean onLoadFailed(@Nullable GlideException e, Object model, @NonNull Target<Drawable> target, boolean first) {
                FLog.w("Pictures", "not opened: " + model, e);
                trouble(true);
                return false;
            }

            @Override public boolean onResourceReady(@NonNull Drawable d, @NonNull Object model, Target<Drawable> target,
                                                     @NonNull DataSource source, boolean first) {
                return false;
            }
        })).into((PictureView) findViewById(R.id.look_picture));
    }

    private RequestBuilder<Drawable> read(int most) {
        return Glide.with(this).load(shown).override(most).downsample(DownsampleStrategy.CENTER_INSIDE);
    }

    private void trouble(boolean yes) {
        findViewById(R.id.look_trouble).setVisibility(yes ? View.VISIBLE : View.GONE);
    }

    private String caption() {
        String when = takenAt <= 0L ? null
                : DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(new Date(takenAt));
        return PictureCaption.line(kind, event, sure, when, getString(R.string.look_found), getString(R.string.look_sure),
                getString(R.string.forensics_unknown_time));
    }

    // ---- the controls

    private void button(int id, int words, Runnable does) {
        View v = findViewById(id);
        SheetKit.label(v, getString(words));
        SheetKit.press(v);
        v.setOnClickListener(x -> does.run());
    }

    /** Clear of the phone's own bars; the shades and the picture go under them. */
    private void edges() {
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        getWindow().setStatusBarColor(Color.TRANSPARENT);
        getWindow().setNavigationBarColor(Color.TRANSPARENT);
        WindowInsetsControllerCompat bars = WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView());
        bars.setAppearanceLightStatusBars(false);
        bars.setAppearanceLightNavigationBars(false);
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.look_edges), (v, w) -> {
            Insets in = w.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
            v.setPadding(in.left, in.top, in.right, in.bottom);
            return w;
        });
    }

    /** The shade below is there for words or the row of pictures only. */
    private void shade() {
        boolean any = ((TextView) findViewById(R.id.imageViewerMeta)).length() > 0
                || findViewById(R.id.look_moment).getVisibility() == View.VISIBLE;
        View below = findViewById(R.id.look_shade);
        int now = any ? View.VISIBLE : View.GONE;
        if (below.getVisibility() != now) below.setVisibility(now);
    }

    @Override public void tapped() {
        bare = !bare;
        controls.animate().cancel();
        if (!bare) controls.setVisibility(View.VISIBLE);
        controls.animate().alpha(bare ? 0f : 1f).setDuration(bare ? 220 : 160).withEndAction(() -> {
            if (bare) controls.setVisibility(View.INVISIBLE);
        }).start();
    }

    @Override public void putAway() { finish(); }

    // ---- what the buttons do

    private LibraryItem card() { return LibraryVideoActions.item(shown, name, category, "image/*"); }

    private void details() {
        if ("MINIAPPS".equals(category)) {
            ScanInfoBottomSheet.newInstance(shown.toString(), name != null ? name : shown.getLastPathSegment())
                    .show(getSupportFragmentManager(), "scan_info");
        } else if ((film != null || PictureCaption.found(kind, event, sure)) && com.fadcam.forensics.ui.DetectChoice.classicPages(this)) {
            // The classic details sheet, while the classic pages are chosen (the owner's yes is needed before it goes).
            com.fadcam.forensics.ui.ForensicsEvidenceInfoBottomSheet.newInstance(kind, event, sure, takenAt, atInFilm,
                            getIntent().getStringExtra(EXTRA_SOURCE_LABEL), film == null ? null : film.toString(), shown.toString())
                    .show(getSupportFragmentManager(), "ForensicsEvidenceInfoBottomSheet");
        } else if (film != null || PictureCaption.found(kind, event, sure)) {
            MomentInfo.of(kind, event, sure, takenAt, atInFilm, getIntent().getStringExtra(EXTRA_SOURCE_LABEL), film, shown)
                    .show(getSupportFragmentManager(), "MomentInfo");
        } else {
            LibraryVideoActions.showDetails(this, card());
        }
    }

    private void playFilm() {
        startActivity(com.fadcam.ui.player.PlayerChoice.film(this, film).putExtra(EXTRA_OPEN_AT_MS, atInFilm));
    }
}
