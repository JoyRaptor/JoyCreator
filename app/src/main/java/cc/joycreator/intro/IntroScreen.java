package cc.joycreator.intro;

import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import androidx.fragment.app.Fragment;
import androidx.viewpager2.adapter.FragmentStateAdapter;
import androidx.viewpager2.widget.ViewPager2;

import com.fadcam.MainActivity;
import com.fadcam.R;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.joyfolder.studio.JoyFolderSetupActivity;
import com.fadcam.ui.faditor.SheetKit;
import com.fadcam.ui.faditor.Studio;
import com.fadcam.ui.size.ContentColumn;

import cc.joycreator.rooms.FirstSteps;
import cc.joycreator.rooms.HomeRoom;

/** What a stranger sees first: what this is, what it promises, and straight on to choosing the folder. Two pages, no questions. */
public final class IntroScreen extends AppCompatActivity {

    private static final int PAGES = 2;

    private ViewPager2 pages;
    private TextView back, next;
    private final View[] dots = new View[PAGES];

    /** Dark whatever the phone is set to. Said before anything is made: later, a light phone builds the screen twice. */
    @Override protected void attachBaseContext(Context base) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) getDelegate().setLocalNightMode(AppCompatDelegate.MODE_NIGHT_YES);
        super.attachBaseContext(base);
    }

    @Override protected void onCreate(@Nullable Bundle state) {
        super.onCreate(state);
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        WindowInsetsControllerCompat bars = WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView());
        bars.setSystemBarsBehavior(WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
        bars.hide(WindowInsetsCompat.Type.systemBars());
        ContentColumn.watch(getSupportFragmentManager());

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Studio.GROUND);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        ViewCompat.setOnApplyWindowInsetsListener(root, (v, in) -> {
            Insets i = in.getInsets(WindowInsetsCompat.Type.navigationBars() | WindowInsetsCompat.Type.displayCutout());
            v.setPadding(i.left, 0, i.right, i.bottom);
            return in;
        });

        pages = new ViewPager2(this);
        pages.setAdapter(new FragmentStateAdapter(this) {
            @NonNull @Override public Fragment createFragment(int i) {
                return i == 0 ? new WelcomePage() : new PromisePage();
            }

            @Override public int getItemCount() { return PAGES; }
        });
        pages.setOffscreenPageLimit(1);
        // One page dissolves into the other where it stands; only its words travel a little.
        pages.setPageTransformer((page, at) -> {
            float seen = Math.max(0, 1 - Math.abs(at) * 1.6f);
            page.setAlpha(seen);
            page.setVisibility(seen > 0 ? View.VISIBLE : View.INVISIBLE);     // unseen, it would still take taps meant for the other
            page.setTranslationX(-at * page.getWidth() * 0.7f);
        });
        root.addView(pages, new FrameLayout.LayoutParams(-1, -1));
        root.addView(bar(), new FrameLayout.LayoutParams(-1, dp(60), Gravity.BOTTOM));
        setContentView(root);

        OnBackPressedCallback toFirst = new OnBackPressedCallback(false) {
            @Override public void handleOnBackPressed() { pages.setCurrentItem(pages.getCurrentItem() - 1); }
        };
        getOnBackPressedDispatcher().addCallback(this, toFirst);
        pages.registerOnPageChangeCallback(new ViewPager2.OnPageChangeCallback() {
            @Override public void onPageSelected(int at) {
                toFirst.setEnabled(at > 0);
                back.setVisibility(at > 0 ? View.VISIBLE : View.INVISIBLE);
                next.setVisibility(at < PAGES - 1 ? View.VISIBLE : View.INVISIBLE);
                for (int i = 0; i < PAGES; i++) dots[i].setAlpha(i == at ? 1f : 0.45f);
            }
        });
    }

    /** The arrows and the dots, over the foot of every page. */
    private View bar() {
        FrameLayout bar = new FrameLayout(this);
        bar.setId(R.id.intro_bar);
        bar.setPadding(dp(14), 0, dp(14), dp(12));
        back = arrow("chevron_left", R.string.intro_back, -1);
        next = arrow("chevron_right", R.string.intro_next, 1);
        bar.addView(back, new FrameLayout.LayoutParams(dp(48), dp(48), Gravity.START));
        bar.addView(next, new FrameLayout.LayoutParams(dp(48), dp(48), Gravity.END));
        LinearLayout row = new LinearLayout(this);
        row.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        for (int i = 0; i < PAGES; i++) {
            dots[i] = new View(this);
            dots[i].setBackground(SheetKit.pillBackground(this, Studio.INK));
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(dp(9), dp(9));
            p.setMargins(dp(3), 0, dp(3), 0);
            row.addView(dots[i], p);
        }
        bar.addView(row, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
        return bar;
    }

    private TextView arrow(String icon, int says, int by) {
        TextView t = SheetKit.iconButton(this, icon, Studio.INK, getString(says));
        t.setTextSize(30);
        t.setOnClickListener(v -> pages.setCurrentItem(pages.getCurrentItem() + by));
        return t;
    }

    void next() {
        pages.setCurrentItem(pages.getCurrentItem() + 1);
    }

    /** Into the app. Where a folder is still to be chosen, that step opens above it in the same go, so the lobby does not flash between. */
    void done() {
        SharedPreferencesManager.getInstance(this).setShowOnboarding(false);
        HomeRoom room = FirstSteps.room(this);
        if (room != null) {                     // they came by a room's icon: on to that room, which asks for the folder on its way
            startActivity(room.door(this));
            overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
            finish();
            return;
        }
        Intent app = new Intent(this, MainActivity.class).setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        Intent folder = JoyFolderSetupActivity.requiredIntent(this);
        startActivities(folder == null ? new Intent[]{app} : new Intent[]{app, folder});
        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
        finish();
    }

    private int dp(float v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
