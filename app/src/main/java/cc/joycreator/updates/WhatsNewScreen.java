package cc.joycreator.updates;

import android.content.Intent;
import android.content.res.AssetManager;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;

import com.fadcam.BuildConfig;
import com.fadcam.MainActivity;
import com.fadcam.R;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.ui.faditor.SheetKit;
import com.fadcam.ui.faditor.Studio;
import com.fadcam.ui.size.ContentColumn;
import com.fadcam.ui.type.Type;

/** "What's New": the release notes shipped with this version, and one way on. */
public class WhatsNewScreen extends AppCompatActivity {

    private ScrollView scroll;
    private ReadBar readBar;
    private BackgroundLoad<LoadedNotes> loading;
    private boolean left;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        paintBars();

        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        column.addView(titleRow());
        column.addView(line(R.string.legacyv2_whatsnew_intro, 12.5f, Studio.INK_DIM, Gravity.START, 0, 10));

        readBar = new ReadBar(this);
        readBar.setContentDescription(getString(R.string.legacyv2_whatsnew_progress_desc));
        column.addView(readBar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(3)));

        scroll = new ScrollView(this);
        FrameLayout page = new FrameLayout(this);
        page.setPadding(dp(16), dp(6), dp(16), dp(16));
        scroll.addView(page);
        column.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        scroll.setOnScrollChangeListener((v, x, y, oldX, oldY) -> showProgress());
        // Fires when the notes arrive and whenever the window changes size.
        View.OnLayoutChangeListener resized = (v, l, t, r, b, ol, ot, or, ob) -> showProgress();
        scroll.addOnLayoutChangeListener(resized);
        page.addOnLayoutChangeListener(resized);

        column.addView(line(R.string.legacyv2_whatsnew_reenable, 11f, Studio.INK_FAINT,
                Gravity.CENTER_HORIZONTAL, 8, 8));
        TextView gotIt = SheetKit.pillButton(this, getString(R.string.legacyv2_whatsnew_got_it), true,
                v -> leave());
        LinearLayout.LayoutParams buttonLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        buttonLp.setMargins(dp(16), 0, dp(16), dp(12));
        column.addView(gotIt, buttonLp);

        FrameLayout ground = new FrameLayout(this);
        ground.setBackgroundColor(Studio.GROUND);
        ground.addView(column, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        ViewCompat.setOnApplyWindowInsetsListener(ground, (v, insets) -> {
            Insets bars = insets.getInsets(
                    WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return WindowInsetsCompat.CONSUMED;
        });
        ContentColumn.keep(column);
        setContentView(ground);

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                leave();
            }
        });

        AssetManager assets = getApplicationContext().getAssets();
        loading = BackgroundLoad.start(() -> LoadedNotes.offline(assets),
                notes -> page.addView(NotesView.build(this, notes)));
        if (BuildConfig.DEBUG && savedInstanceState == null) previewPrompt();
    }

    /**
     * Test builds only: shows the update prompt over this page, since the real one appears only once a
     * newer release exists. {@code am start ... --es preview_update stable|beta} (the activity is not
     * exported, so only a rooted shell, as on the test emulator, can send it).
     */
    private void previewPrompt() {
        String kind = getIntent().getStringExtra("preview_update");
        if (kind == null) return;
        String url = "https://github.com/JoyRaptor/JoyCreator/releases/latest";
        UpdateSheet sheet = "beta".equals(kind) ? UpdateSheet.beta("99.0.0-beta1", url)
                : UpdateSheet.stable("99.0.0", url);
        sheet.show(getSupportFragmentManager(), "UpdatePreview");
    }

    @Override
    protected void onDestroy() {
        if (loading != null) loading.cancel();
        super.onDestroy();
    }

    private void paintBars() {
        Window window = getWindow();
        WindowCompat.setDecorFitsSystemWindows(window, false);
        window.setStatusBarColor(Studio.GROUND);
        window.setNavigationBarColor(Studio.GROUND);
        WindowInsetsControllerCompat bars = WindowCompat.getInsetsController(window, window.getDecorView());
        bars.setAppearanceLightStatusBars(false);
        bars.setAppearanceLightNavigationBars(false);
    }

    private View titleRow() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(16), dp(8), dp(8), dp(2));
        TextView title = new TextView(this);
        title.setText(R.string.legacyv2_whatsnew_title);
        title.setTextColor(Studio.INK);
        title.setTextSize(20f);
        Type.display(title, Type.EXTRA);
        row.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView close = SheetKit.iconButton(this, "close", Studio.INK_DIM, getString(R.string.desc_close));
        close.setOnClickListener(v -> leave());
        row.addView(close);
        return row;
    }

    private TextView line(int text, float sp, int colour, int gravity, int topDp, int bottomDp) {
        TextView view = new TextView(this);
        view.setText(text);
        view.setTextSize(sp);
        view.setTextColor(colour);
        view.setGravity(gravity);
        Type.body(view, Type.REGULAR);
        view.setPadding(dp(16), dp(topDp), dp(16), dp(bottomDp));
        return view;
    }

    private void showProgress() {
        View page = scroll.getChildAt(0);
        readBar.setFraction(ReadProgress.fraction(scroll.getScrollY(), scroll.getHeight(),
                page == null ? 0 : page.getHeight()));
    }

    /** X, Got it and Back all come here. */
    private void leave() {
        if (left) return;
        left = true;
        SharedPreferencesManager.getInstance(this).setShowOnboarding(false);
        // As the task's only screen (opened after an app update) there is nothing underneath to return to.
        if (isTaskRoot()) {
            startActivity(new Intent(this, MainActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
        }
        finish();
    }

    private int dp(float value) {
        return SheetKit.dp(this, value);
    }
}
