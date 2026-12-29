package com.fadcam;


import com.fadcam.ui.dialogkit.JoyToast;
import com.fadcam.FLog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ShortcutInfo;
import android.content.pm.ShortcutManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.Icon;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.ViewConfiguration;
import android.widget.Toast;
import android.widget.ImageView;
import com.fadcam.ui.OverlayNavUtil;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.RequiresApi;
import androidx.activity.OnBackPressedCallback;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.fragment.app.Fragment;

import com.fadcam.ui.RecordsFragment;
import com.fadcam.ui.HomeFragment;
import com.fadcam.ui.FaditorMiniFragment;
import com.fadcam.ui.SettingsHomeFragment;
import com.fadcam.forensics.ui.ForensicIntelligenceFragment;
import com.fadcam.ui.utils.NewFeatureManager;
import com.fadcam.utils.RuntimeCompat;
import com.google.android.material.bottomnavigation.BottomNavigationView;
import com.google.android.material.navigation.NavigationBarView;

import java.io.File;
import java.util.Arrays;
import java.util.Collections;
import java.util.Locale;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import androidx.core.splashscreen.SplashScreen; // SplashScreen API
import android.view.WindowManager;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.ViewCompat;

import androidx.recyclerview.widget.RecyclerView;
import android.content.pm.PackageManager;

import android.widget.HorizontalScrollView;

public class MainActivity extends AppCompatActivity implements com.fadcam.ui.faditor.ai.RoomChat.Holder {

    /** Camera and microphone asked for on the way into Capture, not at startup (SHELL-36). */
    private final com.fadcam.ui.permission.CaptureAccess captureAccess =
            new com.fadcam.ui.permission.CaptureAccess(this);

    /**
     * Into Capture from the lobby, a chip or Joybot: asks for the camera and microphone first when they are not
     * allowed yet (a short sheet in plain words, then Android's prompt), and opens Capture once they are.
     */
    public void openCapture() {
        captureAccess.open(() -> switchFragment(0, true));
    }

    /**
     * DOC-1v, "Film this" in the Library: Capture, with nothing left lying over it. The Library stays up until the camera
     * and microphone are allowed, so a No lands back where the person was.
     */
    public void openCaptureFromOverlay() {
        captureAccess.open(() -> {
            androidx.fragment.app.FragmentManager fm = getSupportFragmentManager();
            if (!fm.isStateSaved()) fm.popBackStackImmediate(null, androidx.fragment.app.FragmentManager.POP_BACK_STACK_INCLUSIVE);
            hideOverlayIfNoFragments();
            switchFragment(0, true);
            // Capture was already the page under the Library: nothing tells it that it is back, so it is told here
            getWindow().getDecorView().post(() -> {
                for (androidx.fragment.app.Fragment f : fm.getFragments()) {
                    if (f instanceof com.fadcam.ui.capture.CaptureFragment) ((com.fadcam.ui.capture.CaptureFragment) f).filmAsked();
                }
            });
        });
    }

    /** True when Capture's current mode has what it needs (camera mode: camera and microphone). */
    public boolean captureReady() {
        return captureAccess.ready();
    }

    /** Ask for what Capture needs, then run {@code then} (the record button's safety net). */
    public void askForCapture(@androidx.annotation.NonNull Runnable then) {
        captureAccess.open(then);
    }

    private BottomNavigationView bottomNavigationView;
    /** True while handleTabSelected marks the bar; its listener must not navigate then. */
    private boolean syncingNavSelection = false;
    private int originalBottomNavColor = 0; // Store original bottom nav color

    private boolean doubleBackToExitPressedOnce = false;
    private boolean skipNextBackHandling = false; // New flag to skip toast on next back press
    private com.fadcam.ui.livestrip.LiveStrip liveStrip;
    private Handler backPressHandler = new Handler();
    private static final int BACK_PRESS_DELAY = 2000; // 2 seconds

    // Add SharedPreferencesManager field
    private SharedPreferencesManager sharedPreferencesManager;
    // Cloak overlay view reference
    private View cloakOverlay;
    private android.widget.ImageView cloakIconView;
    private android.widget.TextView cloakTitleView;

    private final Runnable backPressRunnable = new Runnable() {
        @Override
        public void run() {
            doubleBackToExitPressedOnce = false;
        }
    };

    // Tab swipe navigation state (fragment-based navigation, not ViewPager)
    private float swipeDownX = 0f;
    private float swipeDownY = 0f;
    private boolean swipeCandidate = false;
    private boolean swipeHandled = false;
    private int swipeTouchSlop = 0;
    private static final float SWIPE_HORIZONTAL_RATIO = 1.35f;
    private boolean previewGestureInProgress = false;
    // Touch-dispatch view lookups, resolved once. dispatchTouchEvent runs for EVERY motion
    // event - on this display that is ~120 ACTION_MOVEs a second during any drag - and
    // findViewById walks the view tree on each call. A method-sampling trace of a timeline
    // scrub had findViewById + ViewGroup.findViewTraversal at 9% of ALL samples, sitting right
    // next to dispatchTouchEvent. Both containers are inflated once with the layout and never
    // replaced, so a field is the whole fix. Re-resolved lazily if the layout is ever swapped.
    @Nullable private View cachedOverlayContainer;
    @Nullable private View cachedNavContainer;
    private float previewGestureZoomRatio = 1.0f;

    /**
     * Public method to be called from fragments that need to disable the
     * double-back toast temporarily
     * This will prevent the "Press back again to exit" toast from showing on the
     * next back press
     */
    public void skipNextBackExitHandling() {
        skipNextBackHandling = true;
        // Reset automatically after a delay
        backPressHandler.postDelayed(() -> skipNextBackHandling = false, 1000);
    }

    // Removed Trash-specific visibility checks; overlay back handling is unified
    // below.

    /**
     * Utility so child fragments can request overlay dismissal after popping back
     * stack.
     */
    public void hideOverlayIfNoFragments() {
        View overlayContainer = findViewById(R.id.overlay_fragment_container);
        if (overlayContainer != null) {
            if (getSupportFragmentManager().getBackStackEntryCount() == 0) {
                FLog.d("OverlayDebug", "hideOverlayIfNoFragments: back stack empty -> hide overlay");
                overlayContainer.setVisibility(View.GONE);
            } else {
                FLog.d("OverlayDebug", "hideOverlayIfNoFragments: back stack count="
                        + getSupportFragmentManager().getBackStackEntryCount());
            }
        }
    }

    /**
     * Set bottom navigation bar color dynamically.
     * Used by fragments to change bottom nav color (e.g., Remote tab makes it black).
     *
     * @param color Color as integer (e.g., 0xFF000000 for black), or 0 to restore original
     */
    public void setBottomNavColor(int color) {
        if (bottomNavigationView != null) {
            if (color == 0) {
                // Restore original color
                if (originalBottomNavColor != 0) {
                    bottomNavigationView.setBackgroundColor(originalBottomNavColor);
                }
            } else {
                // Set custom color
                bottomNavigationView.setBackgroundColor(color);
            }
        }
    }

    /**
     * Set the status bar (notification bar at top) color dynamically.
     * Used by fragments to change status bar color (e.g., Remote tab makes it black).
     *
     * @param color Color as integer (e.g., 0xFF000000 for black), or 0 to restore original from theme
     */
    public void setStatusBarColor(int color) {
        if (getWindow() != null && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.LOLLIPOP) {
            // Keep status bar transparent so it always blends with dynamic headers/themes.
            getWindow().setStatusBarColor(android.graphics.Color.TRANSPARENT);
        }
        
        // Update the status bar scrim color
        View statusBarScrim = findViewById(R.id.status_bar_scrim);
        if (statusBarScrim != null) {
            if (color == 0) {
                // Restore theme color (resolve TopBar color attribute)
                int colorTopBar = resolveThemeColor(this, R.attr.colorTopBar);
                statusBarScrim.setBackgroundColor(colorTopBar);
                
                // Restore theme-based icon tint (Snow Veil is light theme, others are dark)
                String currentTheme = SharedPreferencesManager.getInstance(this).sharedPreferences
                        .getString(Constants.PREF_APP_THEME, Constants.DEFAULT_APP_THEME);
                if (isLightAppTheme(currentTheme) && Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    // Light theme -> dark icons
                    getWindow().getDecorView().setSystemUiVisibility(
                        getWindow().getDecorView().getSystemUiVisibility() | View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);
                } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    // Dark theme -> light icons
                    getWindow().getDecorView().setSystemUiVisibility(
                        getWindow().getDecorView().getSystemUiVisibility() & ~View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);
                }
            } else {
                // Set custom color (e.g., black for Remote tab)
                statusBarScrim.setBackgroundColor(color);
                
                // For dark backgrounds (like black), ensure icons are light (white)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    getWindow().getDecorView().setSystemUiVisibility(
                        getWindow().getDecorView().getSystemUiVisibility() & ~View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);
                }
            }
        }
    }

    /**
     * Set the system navigation bar (gesture/buttons area at bottom) color.
     *
     * @param color Color as integer (e.g., 0xFF000000 for black), or 0 to restore theme color
     */
    public void setNavigationBarColor(int color) {
        if (getWindow() != null && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.LOLLIPOP) {
            // Keep navigation bar transparent in edge-to-edge mode.
            getWindow().setNavigationBarColor(android.graphics.Color.TRANSPARENT);
        }
        
        // Update root layout background color to affect the navigation/gesture area background.
        // This area is visible because of the fragment_container and nav_container paddings.
        View root = findViewById(R.id.main_root_layout);
        if (root != null) {
            if (color == 0) {
                // Restore original theme background color
                int bgColor = resolveThemeColor(this, android.R.attr.colorBackground);
                root.setBackgroundColor(bgColor);
                
                // Restore theme-based icon tint
                String currentTheme = SharedPreferencesManager.getInstance(this).sharedPreferences
                        .getString(Constants.PREF_APP_THEME, Constants.DEFAULT_APP_THEME);
                if (isLightAppTheme(currentTheme) && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    // Light theme -> dark icons
                    getWindow().getDecorView().setSystemUiVisibility(
                        getWindow().getDecorView().getSystemUiVisibility() | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
                } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    // Dark theme -> light icons
                    getWindow().getDecorView().setSystemUiVisibility(
                        getWindow().getDecorView().getSystemUiVisibility() & ~View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
                }
            } else {
                // Set custom color
                root.setBackgroundColor(color);
                
                // For dark backgrounds (like black), ensure icons are light (white)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    getWindow().getDecorView().setSystemUiVisibility(
                        getWindow().getDecorView().getSystemUiVisibility() & ~View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
                }
            }
        }
    }

    /**
     * Update feature badge visibility based on whether features have been seen.
     * Uses Material Design BadgeDrawable on BottomNavigationView items.
     */
    private void updateFeatureBadgeVisibility() {
        try {
            if (bottomNavigationView == null) {
                return;
            }
            
            // Handle Remote badge
            boolean shouldShowRemoteBadge = NewFeatureManager.shouldShowBadge(this, "remote");
            FLog.d("MainActivity", "updateFeatureBadgeVisibility: shouldShowRemoteBadge=" + shouldShowRemoteBadge);
            
            if (shouldShowRemoteBadge) {
                // Show badge on Remote nav item
                try {
                    com.google.android.material.badge.BadgeDrawable badge = 
                        bottomNavigationView.getOrCreateBadge(R.id.navigation_remote);
                    badge.setVisible(true);
                    badge.setText(getString(com.fadcam.R.string.badge_new)); // Show "NEW" text instead of number
                    badge.setBackgroundColor(0xFF4CAF50); // Green background
                    badge.setBadgeTextColor(0xFFFFFFFF); // White text color
                    FLog.d("MainActivity", "Badge shown for remote");
                } catch (Exception e) {
                    FLog.e("MainActivity", "Error creating badge", e);
                }
            } else {
                // Remove badge from Remote nav item
                try {
                    bottomNavigationView.removeBadge(R.id.navigation_remote);
                    FLog.d("MainActivity", "Badge removed for remote");
                } catch (Exception e) {
                    FLog.e("MainActivity", "Error removing badge", e);
                }
            }
            
            // Handle Settings Nav Badge (separate from watermark option inside settings)
            boolean shouldShowSettingsNavBadge = NewFeatureManager.shouldShowBadge(this, "settings_nav");
            FLog.d("MainActivity", "updateFeatureBadgeVisibility: shouldShowSettingsNavBadge=" + shouldShowSettingsNavBadge);
            
            if (shouldShowSettingsNavBadge) {
                // Show badge on Settings nav item as a small dot (no text, no number)
                try {
                    com.google.android.material.badge.BadgeDrawable badge = 
                        bottomNavigationView.getOrCreateBadge(R.id.navigation_settings);
                    badge.setVisible(true);
                    badge.clearNumber();
                    badge.clearText();
                    badge.setHorizontalPadding(0);
                    badge.setVerticalPadding(0);
                    badge.setBackgroundColor(0xFF4CAF50); // Green background
                    FLog.d("MainActivity", "Badge shown for settings");
                } catch (Exception e) {
                    FLog.e("MainActivity", "Error creating settings badge", e);
                }
            } else {
                // Remove badge from Settings nav item
                try {
                    bottomNavigationView.removeBadge(R.id.navigation_settings);
                    FLog.d("MainActivity", "Badge removed for settings");
                } catch (Exception e) {
                    FLog.e("MainActivity", "Error removing settings badge", e);
                }
            }
        } catch (Exception e) {
            FLog.e("MainActivity", "Error updating badge visibility", e);
        }
    }

    /**
     * Public method to refresh feature badges immediately.
     * Called by fragments after marking features as seen.
     */
    public void refreshFeatureBadges() {
        updateFeatureBadgeVisibility();
    }

    /**
     * Check if Pro feature badge should be shown.
     * Called from HomeFragment to determine badge visibility.
     */
    public boolean shouldShowProBadge() {
        return NewFeatureManager.shouldShowBadge(this, "pro");
    }

    /**
     * Present a fragment in the overlay container, avoiding duplicate dark blank
     * state.
     */
    public void showOverlayFragment(Fragment fragment, String tag) {
        View overlayContainer = findViewById(R.id.overlay_fragment_container);
        if (overlayContainer == null)
            return;
        FLog.d("OverlayDebug", "showOverlayFragment: tag=" + tag + " currentBackStack="
                + getSupportFragmentManager().getBackStackEntryCount());
        overlayContainer.setVisibility(View.VISIBLE);
        overlayContainer.setAlpha(0f);
        getSupportFragmentManager()
                .beginTransaction()
                .replace(R.id.overlay_fragment_container, fragment, tag)
                .addToBackStack(tag)
                .commitAllowingStateLoss();
        overlayContainer.animate().alpha(1f).setDuration(120).start();
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        com.fadcam.ui.lobby.LobbyMemory.warm(this);     // read while this screen is built; also when Android brings it back by itself
        // P094: a chosen theme pack paints through the layout inflater, which must be set before AppCompat's.
        com.fadcam.ui.theme.ThemePackRuntime.installIfChosen(this);
        super.onCreate(savedInstanceState);
        // TAB-1: Settings pages keep a centred reading column on a wide window.
        com.fadcam.ui.size.ContentColumn.watch(getSupportFragmentManager());
        swipeTouchSlop = ViewConfiguration.get(this).getScaledTouchSlop();
        // Install splash screen (shows the themed windowSplashScreenAnimatedIcon)
        SplashScreen.installSplashScreen(this);
        // Apply user-selected theme AFTER splash so postSplashScreenTheme replaced by
        // dynamic choice
        applyTheme();
        String themeNotice = com.fadcam.ui.theme.ThemePackRuntime.takePendingNotice();
        if (themeNotice != null) showNoticeLater(themeNotice);

        // possible)-----------
        try {
            if (this.sharedPreferencesManager == null) {
                this.sharedPreferencesManager = SharedPreferencesManager.getInstance(this);
            }
            boolean cloakEarly = this.sharedPreferencesManager.isCloakRecentsEnabled();
            if (cloakEarly) {
                if (Build.VERSION.SDK_INT >= 34) {
                    try {
                        this.setRecentsScreenshotEnabled(false);
                    } catch (Throwable ignored) {
                    }
                }
                try {
                    getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
                } catch (Throwable ignored) {
                }
            }
        } catch (Throwable t) {
            FLog.w("Cloak", "early cloak apply fail", t);
        }
        // possible)-----------

        // Initialize SharedPreferencesManager instance first
        this.sharedPreferencesManager = SharedPreferencesManager.getInstance(this);

        // Check if this is a first launch by looking for a special flag
        boolean firstInstallChecked = sharedPreferencesManager.sharedPreferences
                .getBoolean(Constants.FIRST_INSTALL_CHECKED_KEY, false);

        if (!firstInstallChecked) {
            // This is definitely a first install or app data was cleared
            // Force onboarding to show by setting the flag to false
            FLog.d("MainActivity", "First install detected! Forcing onboarding to show.");
            sharedPreferencesManager.sharedPreferences.edit()
                    .putBoolean(Constants.COMPLETED_ONBOARDING_KEY, false)
                    .putBoolean(Constants.FIRST_INSTALL_CHECKED_KEY, true)
                    .commit(); // Use commit() for immediate effect
        }

        // Check for onboarding BEFORE applying theme or language
        boolean completedOnboarding = sharedPreferencesManager.sharedPreferences.getBoolean(Constants.COMPLETED_ONBOARDING_KEY, false);
        boolean showOnboarding = sharedPreferencesManager.isShowOnboarding();
        FLog.d("MainActivity", "DEBUG - COMPLETED_ONBOARDING_KEY raw value: " + completedOnboarding);
        FLog.d("MainActivity", "DEBUG - isShowOnboarding() result: " + showOnboarding);
        FLog.d("MainActivity", "Should show onboarding: " + showOnboarding);

        if (showOnboarding) {
            // Check if onboarding was actually completed (user went through it)
            if (!completedOnboarding) {
                // User has NOT completed onboarding yet - show full onboarding first
                Intent intent = new Intent(this, cc.joycreator.intro.IntroScreen.class);
                startActivity(intent);
            } else {
                // User HAS completed onboarding - show What's New screen instead
                // Skip What's New on Wear OS: the screen is made for phones and tablets
                if (!RuntimeCompat.isWatchDevice(this)) {
                    Intent intent = new Intent(this, cc.joycreator.updates.WhatsNewScreen.class);
                    startActivity(intent);
                    finish();
                    return;
                }
            }
            finish(); // Finish this activity so it's not in the back stack
            return;
        }

        // Now that we know we're not showing onboarding, continue with normal
        // initialization

        // Load and apply the saved language preference before anything else
        SharedPreferences prefs = getSharedPreferences(Constants.PREFS_NAME, Context.MODE_PRIVATE);
        // Debug builds only (UI1-g 12-10): adb-only device checks set the app's language at launch, the same
        // preference Appearance > Language writes, instead of tapping through menus by position.
        String debugLanguage = BuildConfig.DEBUG && getIntent() != null ? getIntent().getStringExtra("debug_language") : null;
        if (debugLanguage != null && debugLanguage.matches("[a-z]{2}(-r?[A-Z]{2})?")) {
            prefs.edit().putString(Constants.LANGUAGE_KEY, debugLanguage).commit();
        }
        String savedLanguageCode = prefs.getString(Constants.LANGUAGE_KEY, Locale.getDefault().getLanguage());

        applyLanguage(savedLanguageCode); // Apply the language preference

        // Check if current locale is Pashto
        if (getResources().getConfiguration().locale.getLanguage().equals("ps")) {
            getWindow().getDecorView().setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        }

        // The onboarding check was already done at the beginning of onCreate

        setContentView(R.layout.activity_main);

        // One strip in every room for a running recording or export (SHELL-20).
        liveStrip = com.fadcam.ui.livestrip.LiveStrip.attach(this, this::clockInFront);

        // Enable edge-to-edge display for Android 15 compatibility
        enableEdgeToEdge();

        setupBackPressedHandler();

        // startup)-----------
        try {
            if (this.sharedPreferencesManager == null) {
                this.sharedPreferencesManager = SharedPreferencesManager.getInstance(this);
            }
            boolean cloak = this.sharedPreferencesManager.isCloakRecentsEnabled();
            if (cloak) {
                if (Build.VERSION.SDK_INT >= 34) {
                    try {
                        this.setRecentsScreenshotEnabled(false);
                    } catch (Throwable ignored) {
                    }
                }
                try {
                    getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
                } catch (Throwable ignored) {
                }
            } else {
                if (Build.VERSION.SDK_INT >= 34) {
                    try {
                        this.setRecentsScreenshotEnabled(true);
                    } catch (Throwable ignored) {
                    }
                }
                try {
                    getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SECURE);
                } catch (Throwable ignored) {
                }
            }
        } catch (Throwable t) {
            FLog.w("Cloak", "init cloak state fail", t);
        }
        // startup)-----------

        // Fragment container for tab navigation
        bottomNavigationView = findViewById(R.id.bottom_navigation);
        if (bottomNavigationView != null) {
            // Prevent Material from applying its own window insets to the nav view.
            // The parent nav_container already handles insets; letting Material add its own
            // bottom padding causes icons to shift above-center on gesture-nav devices.
            androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(
                    bottomNavigationView, (v, insets) -> insets);
            bottomNavigationView.setPadding(0, 0, 0, 0);

            // Active-tab label mode: only the selected tab shows its label.
            bottomNavigationView.setLabelVisibilityMode(NavigationBarView.LABEL_VISIBILITY_SELECTED);
            // Joy Creator: the chosen tab is ON, and ON is a solid cyan pill with the icon cut
            // out in black (bottom_nav_icon_tint: checked = s_ground). The other icons fade grey.
            // The pill is sized here because the XML style for it is @null.
            bottomNavigationView.setItemActiveIndicatorEnabled(true);
            // Center content (icon + label) vertically within the 64dp dock.
            bottomNavigationView.setItemGravity(NavigationBarView.ITEM_GRAVITY_CENTER);
            try {
                final float dens = getResources().getDisplayMetrics().density;
                bottomNavigationView.setItemActiveIndicatorWidth(Math.round(48 * dens));
                bottomNavigationView.setItemActiveIndicatorHeight(Math.round(28 * dens));
                bottomNavigationView.setItemActiveIndicatorShapeAppearance(
                        new com.google.android.material.shape.ShapeAppearanceModel.Builder()
                                .setAllCornerSizes(new com.google.android.material.shape.RelativeCornerSize(0.5f))
                                .build());
                bottomNavigationView.setItemActiveIndicatorColor(
                        android.content.res.ColorStateList.valueOf(com.fadcam.ui.faditor.Studio.ARMED));
            } catch (Exception ignored) { }

            // Apply rounded corners (24dp) via ViewOutlineProvider so the background and
            // elevation shadow both follow the rounded pill shape reliably across themes.
            // The background color is resolved from the XML attribute; we only set the shape.
            final float cornerPx = android.util.TypedValue.applyDimension(
                    android.util.TypedValue.COMPLEX_UNIT_DIP, 24,
                    getResources().getDisplayMetrics());
            bottomNavigationView.setOutlineProvider(new android.view.ViewOutlineProvider() {
                @Override
                public void getOutline(android.view.View view, android.graphics.Outline outline) {
                    outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), cornerPx);
                }
            });
            bottomNavigationView.setClipToOutline(true);
        }
        
        // Initialize SharedPreferencesManager before using it in fragments
        sharedPreferencesManager = SharedPreferencesManager.getInstance(this);

        // A simple overlay that we can show/hide to mask the UI before recents
        // snapshot.
        try {
            android.widget.FrameLayout overlay = new android.widget.FrameLayout(this);
            overlay.setLayoutParams(new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT));
            overlay.setBackgroundColor(0xFF000000); // default solid black
            overlay.setClickable(true); // swallow touches while visible
            overlay.setFocusable(true);

            // Centered decoy content
            android.widget.LinearLayout content = new android.widget.LinearLayout(this);
            content.setOrientation(android.widget.LinearLayout.VERTICAL);
            content.setGravity(android.view.Gravity.CENTER);
            android.widget.FrameLayout.LayoutParams clp = new android.widget.FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
            content.setLayoutParams(clp);

            cloakIconView = new android.widget.ImageView(this);
            int iconSize = (int) (72 * getResources().getDisplayMetrics().density);
            android.widget.LinearLayout.LayoutParams ilp = new android.widget.LinearLayout.LayoutParams(iconSize,
                    iconSize);
            cloakIconView.setLayoutParams(ilp);
            cloakIconView.setImageResource(SharedPreferencesManager.getInstance(this).getCurrentAppIconResId());

            cloakTitleView = new android.widget.TextView(this);
            android.widget.LinearLayout.LayoutParams tlp = new android.widget.LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            tlp.topMargin = (int) (12 * getResources().getDisplayMetrics().density);
            cloakTitleView.setLayoutParams(tlp);
            cloakTitleView.setTextColor(0xFFFFFFFF);
            cloakTitleView.setTextSize(18f);
            cloakTitleView.setTypeface(cloakTitleView.getTypeface(), android.graphics.Typeface.BOLD);
            cloakTitleView.setText(SharedPreferencesManager.getInstance(this).getAppIconDisplayName());

            content.addView(cloakIconView);
            content.addView(cloakTitleView);
            overlay.addView(content);

            overlay.setVisibility(View.GONE);
            ViewGroup root = (ViewGroup) findViewById(android.R.id.content);
            if (root != null) {
                root.addView(overlay);
            }
            cloakOverlay = overlay;
        } catch (Exception e) {
            FLog.w("Cloak", "Failed to init cloak overlay", e);
        }

        // Save the original bottom nav background color for restoration later
        try {
            android.util.TypedValue typedValue = new android.util.TypedValue();
            int colorBottomNavAttr = getResources().getIdentifier("colorBottomNav", "attr", getPackageName());
            if (colorBottomNavAttr != 0 && getTheme().resolveAttribute(colorBottomNavAttr, typedValue, true)) {
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.M) {
                    originalBottomNavColor = getColor(typedValue.resourceId);
                } else {
                    originalBottomNavColor = getResources().getColor(typedValue.resourceId);
                }
                FLog.d("MainActivity", "Saved bottom nav color from colorBottomNav: " + Integer.toHexString(originalBottomNavColor));
            }
        } catch (Exception e) {
            FLog.e("MainActivity", "Error getting bottom nav color from colorBottomNav", e);
        }

        // Initialize badge visibility
        updateFeatureBadgeVisibility();

        // Load initial fragment (Home tab) immediately with commitNow()
        // Check if there's already a fragment (e.g., after configuration change)
        FLog.d("FragmentNav", "onCreate: About to load initial fragment (position 0), savedInstanceState=" + (savedInstanceState == null ? "null" : "exists"));
        if (savedInstanceState == null) {
            // Fresh launch — load Home tab
            FLog.d("FragmentNav", "onCreate: No saved state, loading Home fragment");
            switchFragment(TAB_LOBBY, false); // Uses commitNow() for instant, synchronous load
            FLog.d("FragmentNav", "onCreate: Initial fragment load completed");
            scheduleTabPrewarm();
        } else {
            // Configuration change / process death — FragmentManager restores all added fragments
            // We need to find which was the current one and ensure others are hidden
            FLog.d("FragmentNav", "onCreate: Restoring from savedInstanceState");
            // ── THE RESTORE PATH DID NOT KNOW THE LOBBY EXISTED ─────────────
            // Two bugs, and together they are the "abominable mix of the old FadCam with our
            // new stuff stacked on top" that JoyRaptor hit.
            //
            // The default was 0 — the legacy FadCam home — so any restore with no saved
            // position landed there rather than on the front door. And the loop below ran
            // i < 6, which covers tabs 0..5 and NOT the lobby at 6: its fragment was never
            // hidden and never shown, so whatever state it was left in survived. Restore to
            // position 0 with the lobby still visible and you get both at once, which is
            // exactly what he saw.
            int restoredPosition = savedInstanceState.getInt("current_fragment_position", TAB_LOBBY);
            androidx.fragment.app.FragmentManager fm = getSupportFragmentManager();

            // Hide all fragments except the current one, and restore currentFragmentPosition.
            // <= TAB_LOBBY, so the lobby is one of the fragments this loop governs.
            for (int i = 0; i <= TAB_LOBBY; i++) {
                String visibleTag = i == 0 ? getHomeFragmentTagForCurrentMode() : FRAGMENT_TAG_PREFIX + i;
                for (String tag : getFragmentTagsForPosition(i)) {
                    Fragment f = fm.findFragmentByTag(tag);
                    if (f != null) {
                        if (i == restoredPosition && tag.equals(visibleTag)) {
                            fm.beginTransaction().show(f).commitNow();
                            FLog.d("FragmentNav", "onCreate: Showing restored fragment at position " + i + ": " + f.getClass().getSimpleName());
                        } else {
                            fm.beginTransaction().hide(f).commitNow();
                            FLog.d("FragmentNav", "onCreate: Hiding restored fragment at position " + i + ": " + f.getClass().getSimpleName());
                        }
                    }
                }
            }
            currentFragmentPosition = restoredPosition;
            FLog.d("FragmentNav", "onCreate: Restored current position to " + restoredPosition);
            // The restore showed the right fragment but never told the rest of the screen:
            // handleTabSelected is what hides the bottom bar on the lobby and shows it
            // everywhere else. Without it a restore onto the lobby kept the nav bar, which
            // is the second half of the same stacked-chrome complaint.
            handleTabSelected(restoredPosition);
            scheduleTabPrewarm();
        }

        bottomNavigationView.setOnItemSelectedListener(item -> {
            // Only marking the bar to match a switch that already happened: not a tap.
            if (syncingNavSelection) return true;
            int itemId = item.getItemId();
            int targetPosition = -1;
            
            if (itemId == R.id.navigation_home) {
                // The house means THE LOBBY, not the recorder. It is the way back from every
                // room — without it, entering a room would be a one-way trip.
                switchFragment(TAB_LOBBY, true);
                return true;
                // (was: targetPosition = 0;)
            } else if (itemId == R.id.navigation_records) {
                targetPosition = 1;
            } else if (itemId == R.id.navigation_remote) {
                targetPosition = 2;
            } else if (itemId == R.id.navigation_faditor_mini) {
                targetPosition = 3;
            } else if (itemId == R.id.navigation_settings) {
                targetPosition = 4;
            } else if (itemId == R.id.navigation_lab) {
                targetPosition = 5;
            }
            
            if (targetPosition != -1) {
                // Records and the Studio list open the Library over this screen (ClassicTabs):
                // the bar keeps showing where you are, so the tap is not marked as a switch.
                if (com.fadcam.ui.ClassicTabs.isClassic(targetPosition)) {
                    openLibraryFor(targetPosition);
                    return false;
                }
                // Always use instant switch with fade animation
                switchFragment(targetPosition, true);
            }
            return true;
        });

        // Dock reveal animation – only on fresh cold start, not config changes
        if (savedInstanceState == null) {
            View navContainer = findViewById(R.id.nav_container);
            com.fadcam.ui.DockRevealAnimator.reveal(navContainer, bottomNavigationView);
        }

        // Add dynamic shortcut for torch
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N_MR1) {
            // Asking Android takes its time and nobody is waiting for it: once the lobby has settled, off the main thread.
            new Handler(Looper.getMainLooper()).postDelayed(() -> {
                if (isFinishing() || isDestroyed()) return;
                new Thread(() -> {
                    try {
                        createDynamicShortcuts();
                    } catch (RuntimeException e) {
                        FLog.w("MainActivity", "the icon's shortcuts were not set", e);
                    }
                }, "shortcuts").start();
            }, 3000);
        }

        // The initial bar colors and transparency are now handled by switchFragment(0, false) 
        // or restored from saved state via restoreBarColorsForCurrentTab() inside handleTabSelected.

        // theme change)-----------
        try {
            SharedPreferences reopenPrefs = sharedPreferencesManager.sharedPreferences;
            boolean reopenAppearance = reopenPrefs.getBoolean("reopen_appearance_after_theme", false);
            if (reopenAppearance) {
                FLog.d("FragmentNav", "Theme reopen: Switching to Settings tab");
                // Clear flag to avoid loops
                reopenPrefs.edit().putBoolean("reopen_appearance_after_theme", false).apply();
                // Picked from the Settings hub: the recreate restored the hub and Appearance on the
                // overlay stack by themselves. Show them again over the lobby, rather than putting the
                // classic Settings tab under them and a second Appearance on top.
                final Fragment restoredTop = getSupportFragmentManager().findFragmentById(R.id.overlay_fragment_container);
                // Our own page stands wherever it was opened from; it is simply shown again.
                final boolean fromHub = restoredTop instanceof com.fadcam.ui.livepage.LookPageFragment
                        || restoredTop instanceof com.fadcam.ui.AppearanceSettingsFragment
                        && getSupportFragmentManager().findFragmentByTag(com.fadcam.ui.settingshub.SettingsHubFragment.TAG) != null;
                //  Ensure Settings tab selected (index 4)
                if (!fromHub) switchFragment(4, false);
                // Post to allow SettingsHomeFragment attach
                new Handler(Looper.getMainLooper()).postDelayed(() -> {
                    try {
                        final Fragment frag = fromHub ? restoredTop
                                : new com.fadcam.ui.AppearanceSettingsFragment();
                        if (fromHub) {
                            View overlay = findViewById(R.id.overlay_fragment_container);
                            if (overlay != null) { overlay.setAlpha(1f); overlay.setVisibility(View.VISIBLE); }
                        } else {
                            OverlayNavUtil.show(this, frag, "AppearanceSettingsFragment");
                        }
                        boolean reopenSheet = reopenPrefs.getBoolean("reopen_theme_sheet_after_theme", false);
                        if (reopenSheet) {
                            reopenPrefs.edit().putBoolean("reopen_theme_sheet_after_theme", false).apply();
                            frag.getLifecycle().addObserver(new androidx.lifecycle.DefaultLifecycleObserver() {
                                @Override
                                public void onResume(androidx.lifecycle.LifecycleOwner owner) {
                                    View v = frag.getView();
                                    if (v != null) {
                                        View row = v.findViewById(R.id.row_theme);
                                        if (row != null) {
                                            row.postDelayed(row::performClick, 100);
                                        }
                                    }
                                }
                            });
                        }
                    } catch (Exception e) {
                        FLog.e("ThemeReopen", "Failed to reopen appearance fragment", e);
                    }
                }, 100);
            }
        } catch (Exception e) {
            FLog.e("ThemeReopen", "Outer fail", e);
        }
        // theme change)-----------

        // dpad_settings)-----------
        // Register once so every settings sub-fragment gets proper D-pad focus when opened.
        // The helper silently no-ops on non-settings fragments (those without content_scroll).
        getSupportFragmentManager().registerFragmentLifecycleCallbacks(
                new androidx.fragment.app.FragmentManager.FragmentLifecycleCallbacks() {
                    @Override
                    public void onFragmentViewCreated(
                            @androidx.annotation.NonNull androidx.fragment.app.FragmentManager fm,
                            @androidx.annotation.NonNull androidx.fragment.app.Fragment f,
                            @androidx.annotation.NonNull View v,
                            @androidx.annotation.Nullable android.os.Bundle savedInstanceState) {
                        com.fadcam.ui.utils.DpadSettingsFocusHelper.setup(v);
                    }
                }, false /* non-recursive: only direct overlay_fragment_container children */);
        // dpad_settings)-----------

        // shortcuts)-----------
        handleWidgetIntent();
        // shortcuts)-----------
    }

    /**
     * singleTop: a "go to this tab" intent (Joybot's Take me there, a notification) that finds the
     * app already open lands here, not in onCreate, and used to be dropped.
     */
    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleWidgetIntent();
    }

    // ── TAB-1 K7b: Joybot's chat inside the app's screen (the lobby, the Library) on a wide window ──────────

    /**
     * The lobby and the Library beside the chat stay live: their screens move clear of a panel beside them, and read
     * their lists again when Joybot changes something.
     */
    private final com.fadcam.ui.faditor.ai.RoomChat roomChat = new com.fadcam.ui.faditor.ai.RoomChat(this,
            new com.fadcam.ui.faditor.ai.RoomChat.Room() {
                @Nullable @Override public View workArea() { return findViewById(R.id.main_root_layout); }

                @Override public boolean makeRoom(@NonNull int[] in) {
                    // Margins, not padding: these screens' padding is the system bars' (applyInsets).
                    for (int id : new int[]{R.id.fragment_container, R.id.overlay_fragment_container, R.id.nav_container}) {
                        View v = findViewById(id);
                        if (v == null || !(v.getLayoutParams() instanceof ViewGroup.MarginLayoutParams)) continue;
                        ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) v.getLayoutParams();
                        if (lp.leftMargin == in[0] && lp.rightMargin == in[2]) continue;
                        lp.leftMargin = in[0];
                        lp.rightMargin = in[2];
                        v.setLayoutParams(lp);
                    }
                    return true;
                }

                @Override public void afterStep() {
                    for (androidx.fragment.app.Fragment f : getSupportFragmentManager().getFragments()) {
                        if (f instanceof com.fadcam.ui.faditor.ai.RoomChat.StepListener && f.isResumed()) {
                            ((com.fadcam.ui.faditor.ai.RoomChat.StepListener) f).afterJoybot();
                        }
                    }
                }
            });

    @NonNull
    @Override
    public com.fadcam.ui.faditor.ai.RoomChat roomChat() { return roomChat; }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, @Nullable Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        roomChat.onActivityResult(requestCode, resultCode, data);
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        roomChat.onRequestPermissionsResult(requestCode, permissions, grantResults);
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        // With Joybot's chat inside this screen a swipe is the chat's or the screen's own, never a tab change.
        if (roomChat.isOpen()) {
            roomChat.onTouch(ev);
            return super.dispatchTouchEvent(ev);
        }
        // Disable tab swipe when overlay fragment is visible.
        View overlayContainer = cachedOverlayContainer;
        if (overlayContainer == null) {
            overlayContainer = findViewById(R.id.overlay_fragment_container);
            cachedOverlayContainer = overlayContainer;
        }
        boolean overlayVisible = overlayContainer != null && overlayContainer.getVisibility() == View.VISIBLE;
        if (overlayVisible) {
            return super.dispatchTouchEvent(ev);
        }

        final int action = ev.getActionMasked();
        switch (action) {
            case MotionEvent.ACTION_DOWN: {
                swipeDownX = ev.getRawX();
                swipeDownY = ev.getRawY();
                swipeHandled = false;
                View touched = findDeepestViewAt(getWindow().getDecorView(), ev.getRawX(), ev.getRawY());
                // ── THE LOBBY OWNS ITS OWN HORIZONTAL GESTURES ──────────────
                // This activity-level handler swallows horizontal swipes to page between
                // tabs 0-5, and it runs in dispatchTouchEvent — BEFORE any view in the tree
                // gets a look. The lobby is position 6 and is not part of that sequence, so
                // on the lobby the gesture could only ever do something wrong: a swipe right
                // computed target = 6 - 1 = 5 and navigated into a legacy tab.
                //
                // That is what was happening when JoyRaptor tried to drag the hero. The hero's
                // own touch listener was never reached and could not have been — no amount of
                // fixing it inside the fragment would have helped, because the event never
                // arrived. The dial and the room carousel are the lobby's horizontal gestures
                // and they belong to the lobby.
                swipeCandidate = currentFragmentPosition != TAB_LOBBY && !fullPicture
                        && !isSwipeExcludedTarget(touched);
                if (previewGestureInProgress && Math.abs(previewGestureZoomRatio - 0.5f) >= 0.01f) {
                    swipeCandidate = false;
                }
                break;
            }
            case MotionEvent.ACTION_POINTER_DOWN: {
                swipeCandidate = false;      // two fingers pinch; they never turn the page
                break;
            }
            case MotionEvent.ACTION_MOVE: {
                if (!swipeCandidate || swipeHandled) break;
                if (previewGestureInProgress && Math.abs(previewGestureZoomRatio - 0.5f) >= 0.01f) {
                    swipeCandidate = false;
                    break;
                }
                float dx = ev.getRawX() - swipeDownX;
                float dy = ev.getRawY() - swipeDownY;
                if (Math.abs(dy) > Math.abs(dx)) {
                    swipeCandidate = false;
                }
                break;
            }
            case MotionEvent.ACTION_UP: {
                if (!swipeCandidate || swipeHandled) break;
                float dx = ev.getRawX() - swipeDownX;
                float dy = ev.getRawY() - swipeDownY;
                if (Math.abs(dx) > Math.max(swipeTouchSlop * 6f, 180f)
                        && Math.abs(dx) > Math.abs(dy) * SWIPE_HORIZONTAL_RATIO) {
                    // Check layout direction for RTL-aware swipe handling
                    boolean isRtl = getWindow().getDecorView().getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
                    boolean isSwipeBack = isRtl ? (dx < 0) : (dx > 0);
                    
                    // Swipe "back" from home tab opens sidebar instead of navigating
                    if (isSwipeBack && currentFragmentPosition == 0) {
                        openHomeSidebarFromSwipe();
                        swipeHandled = true;
                        swipeCandidate = false;
                        return true;
                    }
                    // RTL-aware tab navigation: reverse direction in RTL layout
                    int direction = isRtl ? (dx > 0 ? 1 : -1) : (dx < 0 ? 1 : -1);
                    int target = currentFragmentPosition + direction;
                    if (target >= 0 && target <= 5) {
                        switchFragment(target, true);
                        swipeHandled = true;
                        swipeCandidate = false;
                        return true;
                    }
                }
                swipeCandidate = false;
                break;
            }
            case MotionEvent.ACTION_CANCEL: {
                swipeCandidate = false;
                swipeHandled = false;
                break;
            }
            default:
                break;
        }
        return super.dispatchTouchEvent(ev);
    }

    /** Opens the home sidebar when the user swipes left from the home tab. */
    private void openHomeSidebarFromSwipe() {
        if (currentFragmentPosition == 0) {
            androidx.fragment.app.FragmentManager fm = getSupportFragmentManager();
            String tag = getFragmentTagForPosition(0);
            androidx.fragment.app.Fragment frag = fm.findFragmentByTag(tag);
            if (frag instanceof com.fadcam.ui.HomeFragment) {
                com.fadcam.ui.HomeSidebarFragment sidebar = com.fadcam.ui.HomeSidebarFragment.newInstance();
                sidebar.show(fm, "HomeSidebar");
            }
        }
    }

    private boolean isSwipeExcludedTarget(View touchedView) {
        if (touchedView == null) return false;

        View navContainer = cachedNavContainer;
        if (navContainer == null) {
            navContainer = findViewById(R.id.nav_container);
            cachedNavContainer = navContainer;
        }
        if (navContainer != null && isDescendantOf(touchedView, navContainer)) {
            return true;
        }

        ViewParent parent = touchedView.getParent();
        View current = touchedView;
        while (current != null) {
            if (current instanceof HorizontalScrollView) return true;
            if (current instanceof com.google.android.material.chip.Chip) return true;
            if (current instanceof com.google.android.material.chip.ChipGroup) return true;
            if (current instanceof BottomNavigationView) return true;
            if (current.getId() == R.id.capture_both_box) return true;
            if (current instanceof com.fadcam.ui.capture.prompter.PrompterView
                    && ((com.fadcam.ui.capture.prompter.PrompterView) current).goesSideways()) return true;
            if (current.getId() == R.id.textureView || current.getId() == R.id.fullscreenTextureView) return true;
            if (current instanceof RecyclerView) {
                RecyclerView rv = (RecyclerView) current;
                if (rv.canScrollHorizontally(-1) || rv.canScrollHorizontally(1)) return true;
            }
            if (!(parent instanceof View)) break;
            current = (View) parent;
            parent = current.getParent();
        }
        return false;
    }

    public void setPreviewGestureInProgress(boolean inProgress, float zoomRatio) {
        previewGestureInProgress = inProgress;
        previewGestureZoomRatio = zoomRatio;
    }

    private boolean isDescendantOf(@NonNull View child, @NonNull View ancestor) {
        ViewParent p = child.getParent();
        while (p instanceof View) {
            if (p == ancestor) return true;
            p = p.getParent();
        }
        return false;
    }

    private View findDeepestViewAt(@NonNull View root, float rawX, float rawY) {
        int[] loc = new int[2];
        root.getLocationOnScreen(loc);
        float x = rawX - loc[0];
        float y = rawY - loc[1];
        return findDeepestViewAtInternal(root, x, y);
    }

    private View findDeepestViewAtInternal(@NonNull View view, float x, float y) {
        if (x < 0 || y < 0 || x > view.getWidth() || y > view.getHeight()) return null;
        if (!(view instanceof ViewGroup)) return view;
        ViewGroup group = (ViewGroup) view;
        for (int i = group.getChildCount() - 1; i >= 0; i--) {
            View child = group.getChildAt(i);
            if (child.getVisibility() != View.VISIBLE) continue;
            float childX = x - child.getLeft();
            float childY = y - child.getTop();
            View target = findDeepestViewAtInternal(child, childX, childY);
            if (target != null) return target;
        }
        return view;
    }

    /** The page asked for while the app was in the background, or -1. */
    private int pageOnReturn = -1;

    @Override
    protected void onResumeFragments() {
        super.onResumeFragments();
        if (pageOnReturn >= 0) switchFragment(pageOnReturn, false);
    }

    private void handleWidgetIntent() {
        Intent intent = getIntent();
        if (intent != null) {
            // Handle navigation to specific tab (e.g., from notification)
            int navigateToTab = intent.getIntExtra("navigate_to_tab", -1);
            if (navigateToTab >= 0) {
                // Use a delay to ensure fragments are properly initialized
                new Handler(Looper.getMainLooper()).postDelayed(() -> {
                    switchFragment(navigateToTab, true); // Use smooth fade
                        
                        // Trigger fragment visibility callback for Records tab
                        if (navigateToTab == 1) {
                            // Add extra delay to ensure fragment is fully visible before refreshing
                            new Handler(Looper.getMainLooper()).postDelayed(() -> {
                                try {
                                    Fragment recordsFragment = getSupportFragmentManager()
                                        .findFragmentByTag(FRAGMENT_TAG_PREFIX + navigateToTab);
                                    if (recordsFragment instanceof RecordsFragment) {
                                        RecordsFragment records = (RecordsFragment) recordsFragment;
                                        records.onFragmentBecameVisible();
                                        // Trigger refresh to show the newly recorded video
                                        records.refreshList();
                                        FLog.d("MainActivity", "Records tab refreshed after notification");
                                    }
                                } catch (Exception e) {
                                    FLog.e("MainActivity", "Error triggering Records refresh", e);
                                }
                            }, 300); // Additional delay for refresh
                        }
                }, 200);
                // Clear the extra so it doesn't trigger again on configuration change
                intent.removeExtra("navigate_to_tab");
            }
            
            // Joybot's "Take me there" and open_room, for screens that live inside this one as overlays:
            // the same screens the Lobby opens (lead, DOOR-1 10-28: library, studio and setup used to land
            // on the classic FadCam tabs).
            final String overlay = intent.getStringExtra("open_overlay");
            if (overlay != null) {
                intent.removeExtra("open_overlay");
                new Handler(Looper.getMainLooper()).postDelayed(() -> {
                    if (isFinishing()) return;
                    switch (overlay) {
                        case "trash":
                            // The same screen the Library's Trash and the Lobby's logo-hold open.
                            com.fadcam.ui.trash.RecentlyDeletedFragment.open(this);
                            break;
                        case "library":
                            com.fadcam.ui.library.LibraryFragment.open(this, false);
                            break;
                        case "projects":
                            com.fadcam.ui.library.LibraryFragment.open(this, com.fadcam.ui.library.LibraryKind.PROJECTS, false);
                            break;
                        case "packs":
                            // Debug builds open the Joy packs sheet over the Library (for phone scripts); release builds just the Library.
                            com.fadcam.ui.library.LibraryFragment.openPacks(this);
                            break;
                        case "settings":
                            com.fadcam.ui.settingshub.SettingsHubFragment.open(this, false);
                            break;
                        // SHELL-04 (11-13): the places Joybot could not take you. Same doors as the
                        // lobby's floor words (Remote, Detect, Packs) and its stat line (Space).
                        case "remote":
                            switchFragment(2, true);
                            break;
                        case "detect":
                            switchFragment(5, true);
                            break;
                        case "avatar":
                            startActivity(new Intent(this, cc.joycreator.avatar.AvatarRoomActivity.class));   // the new room (job 23)
                            break;
                        case "supplies":
                            com.fadcam.ui.library.LibraryFragment.open(this, com.fadcam.ui.library.LibraryKind.SUPPLIES, false);
                            break;
                        case "space":
                            startActivity(com.fadcam.joyfolder.studio.SpaceActivity.intent(this));
                            break;
                        case "appearance":   // the same: Settings, then Appearance over it (UI-1 phone looks: the App icon picker)
                            com.fadcam.ui.settingshub.SettingsHubFragment.open(this, false);
                            new Handler(Looper.getMainLooper()).postDelayed(() -> {
                                if (!isFinishing()) OverlayNavUtil.show(this,
                                        new com.fadcam.ui.livepage.LookPageFragment(), "LookPageFragment");
                            }, 250);
                            break;
                        case "security":   // debug builds export this activity; Settings, then Security over it
                            com.fadcam.ui.settingshub.SettingsHubFragment.open(this, false);
                            new Handler(Looper.getMainLooper()).postDelayed(() -> {
                                if (!isFinishing()) OverlayNavUtil.show(this,
                                        new com.fadcam.ui.livepage.LockPageFragment(), "LockPageFragment");
                            }, 250);
                            break;
                        default:
                            break;
                    }
                }, 250);
            }

            // Handle widget intent to open shortcuts
            if (intent.getBooleanExtra("open_shortcuts_widgets", false)) {
                // The Settings hub, then Shortcuts & Widgets over it (FREE-1, 12-08: this used to put the classic
                // FadCam Settings tab underneath, so Back landed there).
                com.fadcam.ui.settingshub.SettingsHubFragment.open(this, false);
                new Handler(Looper.getMainLooper()).postDelayed(() -> {
                    try {
                        OverlayNavUtil.show(this, new com.fadcam.ui.livepage.HomePageFragment(), "HomePageFragment");
                    } catch (Exception e) {
                        FLog.e("WidgetIntent", "Failed to open shortcuts fragment", e);
                    }
                }, 250);
            }
        }
    }

    @RequiresApi(api = Build.VERSION_CODES.N_MR1)
    private void createDynamicShortcuts() {
        ShortcutManager shortcutManager = getSystemService(ShortcutManager.class);

        // Torch Toggle Shortcut
        Intent torchIntent = new Intent(this, TorchToggleActivity.class);
        torchIntent.setAction(Intent.ACTION_VIEW);

        ShortcutInfo torchShortcut = new ShortcutInfo.Builder(this, "torch_toggle")
                .setShortLabel(getString(R.string.torch_shortcut_short_label))
                .setLongLabel(getString(R.string.torch_shortcut_long_label))
                .setIcon(Icon.createWithResource(this, R.drawable.flashlight_shortcut))
                .setIntent(torchIntent)
                .build();

        // Recording Start Shortcut
        Intent startRecordIntent = new Intent(this, RecordingStartActivity.class);
        startRecordIntent.setAction(Intent.ACTION_VIEW);

        ShortcutInfo startRecordShortcut = new ShortcutInfo.Builder(this, "record_start")
                .setShortLabel(getString(R.string.start_recording))
                .setLongLabel(getString(R.string.start_recording))
                .setIcon(Icon.createWithResource(this, R.drawable.start_back_shortcut))
                .setIntent(startRecordIntent)
                .build();

        // Recording Stop Shortcut
        Intent stopRecordIntent = new Intent(this, RecordingStopActivity.class);
        stopRecordIntent.setAction(Intent.ACTION_VIEW);

        ShortcutInfo stopRecordShortcut = new ShortcutInfo.Builder(this, "record_stop")
                .setShortLabel(getString(R.string.stop_recording))
                .setLongLabel(getString(R.string.stop_recording))
                .setIcon(Icon.createWithResource(this, R.drawable.stop_shortcut))
                .setIntent(stopRecordIntent)
                .build();

        // Set all shortcuts
        shortcutManager.setDynamicShortcuts(Arrays.asList(
                torchShortcut,
                startRecordShortcut,
                stopRecordShortcut));
    }

    public void applyLanguage(String languageCode) {
        if (com.fadcam.ui.AppLanguage.set(this, languageCode)) return;   // the whole app's; this screen is made again
        // Get current app language
        String currentLanguage = getResources().getConfiguration().locale.getLanguage();

        // Only apply language change if it's different from the current language
        if (!new Locale(languageCode).getLanguage().equals(currentLanguage)) {   // "in" and "id" are one language
            FLog.d("MainActivity", "Applying language: " + languageCode);
            Locale locale = new Locale(languageCode);
            Locale.setDefault(locale);

            // Built FROM the configuration already in force, not from a blank one.
            //
            // `new Configuration()` is every field at its default, and fontScale's default
            // is 1.0. Handing that to updateConfiguration does not just set the locale — it
            // REPLACES the app's configuration wholesale, so someone who has enlarged their
            // system text, or is in a particular ui mode or density, silently loses it the
            // moment they pick a language. Their accessibility setting is not ours to spend
            // on a translation.
            android.content.res.Configuration config = new android.content.res.Configuration(
                    getResources().getConfiguration());
            config.setLocale(locale);
            getApplicationContext().createConfigurationContext(config);

            getResources().updateConfiguration(config, getResources().getDisplayMetrics());

            // Recreate the activity to apply the changes
            recreate();
        } else {
            FLog.d("MainActivity", "Language is already set to " + languageCode + "; no need to change.");
        }
    }

    @Override
    protected void onStart() {
        super.onStart();
    }

    @Override
    protected void onStop() {
        super.onStop();
    }

    @Override
    protected void onSaveInstanceState(@androidx.annotation.NonNull android.os.Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putInt("current_fragment_position", currentFragmentPosition);
    }

    /** Shows or hides the cloak overlay based on preference. */
    private void applyCloakIfNeeded(boolean show) {
        try {
            if (cloakOverlay == null)
                return;
            // Refresh decoy visuals from current icon & label
            if (cloakIconView != null)
                cloakIconView.setImageResource(SharedPreferencesManager.getInstance(this).getCurrentAppIconResId());
            if (cloakTitleView != null)
                cloakTitleView.setText(SharedPreferencesManager.getInstance(this).getAppIconDisplayName());
            if (show) {
                cloakOverlay.setAlpha(1f);
                cloakOverlay.setVisibility(View.VISIBLE);
            } else {
                cloakOverlay.setVisibility(View.GONE);
                cloakOverlay.setAlpha(1f);
            }
        } catch (Exception e) {
            FLog.w("Cloak", "applyCloakIfNeeded failed", e);
        }
    }

    /**
     * Immediately applies or removes recents cloaking flags at runtime based on
     * user toggle.
     * This lets the change take effect without restarting the app.
     */
    public void applyCloakPreferenceNow(boolean enable) {
        try {
            if (enable) {
                if (Build.VERSION.SDK_INT >= 34) {
                    try {
                        this.setRecentsScreenshotEnabled(false);
                    } catch (Throwable ignored) {
                    }
                }
                try {
                    getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
                } catch (Throwable ignored) {
                }
            } else {
                if (Build.VERSION.SDK_INT >= 34) {
                    try {
                        this.setRecentsScreenshotEnabled(true);
                    } catch (Throwable ignored) {
                    }
                }
                try {
                    getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SECURE);
                } catch (Throwable ignored) {
                }
            }
            // Ensure decoy overlay is hidden during active use
            applyCloakIfNeeded(false);
        } catch (Exception e) {
            FLog.w("Cloak", "applyCloakPreferenceNow failed", e);
        }
    }

    private boolean fullPicture;

    /** Capture's camera picture fills the window: the phone's bars, the dock and its shades step aside. */
    public void setFullPicture(boolean on) {
        fullPicture = on;
        androidx.core.view.WindowInsetsControllerCompat bars =
                new androidx.core.view.WindowInsetsControllerCompat(getWindow(), getWindow().getDecorView());
        bars.setSystemBarsBehavior(
                androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
        if (on) bars.hide(androidx.core.view.WindowInsetsCompat.Type.systemBars());
        else bars.show(androidx.core.view.WindowInsetsCompat.Type.systemBars());
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            android.view.WindowManager.LayoutParams lp = getWindow().getAttributes();
            lp.layoutInDisplayCutoutMode = on
                    ? android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                    : android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_DEFAULT;
            getWindow().setAttributes(lp);
        }
        // Moved off the window, not hidden: whether they show belongs to the tabs.
        float away = on ? 2f * getResources().getDisplayMetrics().heightPixels : 0f;
        for (int id : new int[]{R.id.nav_container, R.id.dock_focus_gradient_scrim, R.id.status_bar_scrim}) {
            View v = findViewById(id);
            if (v != null) v.setTranslationY(away);
        }
        ViewCompat.requestApplyInsets(getWindow().getDecorView());
    }

    /** Back on the full-screen camera picture goes to the Capture room, not the lobby. */
    private boolean leaveFullPicture() {
        if (!fullPicture) return false;
        for (Fragment f : getSupportFragmentManager().getFragments()) {
            if (f instanceof com.fadcam.ui.capture.CaptureFragment
                    && ((com.fadcam.ui.capture.CaptureFragment) f).leaveFull()) return true;
        }
        return false;
    }

    private void setupBackPressedHandler() {
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                // Unified: handle any visible overlay fragment (trash or settings)
                if (handleOverlayBack()) {
                    FLog.d("OverlayDebug", "onBackPressed: dismissed overlay fragment");
                    return;
                }

                // ── BACK GOES TO THE LOBBY ──────────────────────────────────
                // This said position 0, which is the LEGACY FADCAM HOME. Since the lobby
                // became the front door, backing out of any room landed on the old home
                // screen instead — with its nav bar and its red chrome — while the lobby's
                // own chrome was still in the tree. JoyRaptor: "now it has some sort of
                // abominable mix of the old FadCam with our new stuff stacked on top."
                //
                // Home is the lobby now, so back is the lobby, and the double-press-to-exit
                // belongs there rather than on a screen the user can no longer reach any
                // other way.
                if (getCurrentFragmentPosition() != TAB_LOBBY) {
                    switchFragment(TAB_LOBBY, true);
                } else {
                    // Check if we should skip this back handling
                    if (skipNextBackHandling) {
                        skipNextBackHandling = false;
                        setEnabled(false);
                        getOnBackPressedDispatcher().onBackPressed();
                        return;
                    }

                    // We're on the home tab, implement double back press to exit
                    if (doubleBackToExitPressedOnce) {
                        // Remove the callback to prevent it from executing after app close
                        backPressHandler.removeCallbacks(backPressRunnable);
                        setEnabled(false);
                        getOnBackPressedDispatcher().onBackPressed();
                        return;
                    }

                    // First back press - show toast and set flag
                    doubleBackToExitPressedOnce = true;
                    JoyToast.makeText(MainActivity.this, getString(R.string.press_back_again_exit), Toast.LENGTH_SHORT).show();

                    // Reset the flag after a delay
                    backPressHandler.postDelayed(backPressRunnable, BACK_PRESS_DELAY);
                }
            }
        });
    }

    @Override
    public void onBackPressed() {
        if (roomChat.back()) return;   // Joybot's chat inside this screen closes first
        // Unified: handle any visible overlay fragment (trash or settings)
        if (handleOverlayBack()) {
            FLog.d("OverlayDebug", "onBackPressed: dismissed overlay fragment");
            return;
        }

        // Home is the LOBBY. See the dispatcher callback above for why.
        if (getCurrentFragmentPosition() != TAB_LOBBY) {
            switchFragment(TAB_LOBBY, true);
        } else {
            // Check if we should skip this back handling
            if (skipNextBackHandling) {
                skipNextBackHandling = false;
                super.onBackPressed();
                return;
            }

            // We're on the home tab, implement double back press to exit
            if (doubleBackToExitPressedOnce) {
                // Remove the callback to prevent it from executing after app close
                backPressHandler.removeCallbacks(backPressRunnable);
                super.onBackPressed();
                return;
            }

            // First back press - show toast and set flag
            this.doubleBackToExitPressedOnce = true;
            JoyToast.makeText(this, getString(R.string.press_back_again_exit), Toast.LENGTH_SHORT).show();

            // Reset the flag after a delay
            backPressHandler.postDelayed(backPressRunnable, BACK_PRESS_DELAY);
        }
    }

    /**
     * Handle D-pad navigation for Android TV. Routes DPAD_LEFT/RIGHT to tab switching
     * and passes other keys to current fragment.
     */
    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        Fragment currentFragment = getCurrentFragment();
        int currentPos = getCurrentFragmentPosition();

        // D-pad up/down: move focus explicitly so it always works even after state
        // transitions that disable views (e.g. Start→recording causes buttonPauseResume to
        // be disabled, Android loses the focus chain and DPAD stops working).
        if (keyCode == KeyEvent.KEYCODE_DPAD_UP || keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
            int direction = (keyCode == KeyEvent.KEYCODE_DPAD_UP) ? View.FOCUS_UP : View.FOCUS_DOWN;
            View focused = getCurrentFocus();
            // If a real descendant has focus, try to traverse from it
            if (focused != null && focused.getId() != R.id.main_root_layout) {
                View next = focused.focusSearch(direction);
                if (next != null && next != focused && next.getId() != R.id.main_root_layout) {
                    next.requestFocus();
                    return true;
                }
            }
            // Fallback: focus is lost (root grabbed it or no focused view).
            // Try known anchors first, then fall back to ANY first focusable descendant.
            // Only fall back if focus is truly missing (null or root). If a real view has
            // focus but focusSearch failed, leave it alone so we don't reset the user's position.
            View currentlyFocused = getCurrentFocus();
            boolean focusLost = currentlyFocused == null || currentlyFocused.getId() == R.id.main_root_layout;
            if (focusLost && currentFragment != null && currentFragment.getView() != null) {
                View anchor = currentFragment.getView().findViewById(R.id.btnHamburgerMenu);
                if (anchor == null) anchor = currentFragment.getView().findViewById(R.id.buttonStartStop);
                if (anchor != null && anchor.isEnabled()) {
                    anchor.requestFocus();
                    return true;
                }
                // Generic fallback: find first focusable, visible, enabled descendant
                View first = com.fadcam.ui.utils.DpadSettingsFocusHelper.findFirstFocusable(currentFragment.getView());
                if (first != null) {
                    first.requestFocus();
                    return true;
                }
            }
            return true;
        }
        
        // D-pad right: navigate to next tab
        if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
            if (currentFragment instanceof HomeFragment) {
                HomeFragment homeFragment = (HomeFragment) currentFragment;
                if (homeFragment.onKeyDown(keyCode, event)) {
                    return true; // Fragment consumed it (e.g., dialog navigation)
                }
            }
            // Switch to next tab if not at end
            if (currentPos < 4) {
                switchFragment(currentPos + 1, true);
                return true;
            }
            return true;
        }
        
        // D-pad left: navigate to previous tab or stay on home
        if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT) {
            if (currentFragment instanceof HomeFragment) {
                HomeFragment homeFragment = (HomeFragment) currentFragment;
                if (homeFragment.onKeyDown(keyCode, event)) {
                    return true; // Fragment consumed it
                }
            }
            // Switch to previous tab if not at start
            if (currentPos > 0) {
                switchFragment(currentPos - 1, true);
                return true;
            }
            return true;
        }
        
        // D-pad center/ENTER: let current fragment handle it
        if (keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER) {
            if (currentFragment instanceof HomeFragment) {
                if (((HomeFragment) currentFragment).onKeyDown(keyCode, event)) {
                    return true;
                }
            }
        }
        
        return super.onKeyDown(keyCode, event);
    }

    /**
     * Get current fragment that's visible (not hidden).
     */
    private Fragment getCurrentFragment() {
        androidx.fragment.app.FragmentManager fm = getSupportFragmentManager();
        for (String tag : getFragmentTagsForPosition(currentFragmentPosition)) {
            Fragment fragment = fm.findFragmentByTag(tag);
            if (fragment != null && fragment.isAdded() && !fragment.isHidden()) {
                return fragment;
            }
        }
        return null;
    }

    @Override
    protected void onResume() {
        super.onResume();
        // P094: a pack theme in use whose pack was removed goes back to Joy Creator (checked off the main thread).
        com.fadcam.ui.theme.ThemePackRuntime.verify(this, this::recreate);
        roomChat.onResume();
        // Choosing the Joy Creator folder comes first, so all work lives in one place from day one.
        com.fadcam.joyfolder.studio.JoyFolderSetupActivity.requireChoice(this);
        cc.joycreator.updates.UpdateDaily.opened(this, () -> currentFragmentPosition == TAB_LOBBY);
        // Folder copies that were still owed when the app last closed (once per run; see StudioMirror).
        com.fadcam.joyfolder.studio.StudioMirror.catchUpOwed(this);
        // A rename or a share-in the app was closed in the middle of: finished, and said (once per run; LIB-KILL).
        com.fadcam.joyfolder.studio.HalfDone.lookBack(this);
        // FadCam's old shared folders moved to their Joy Creator names, side-load build only (once per run; SHELL-44).
        com.fadcam.joyfolder.studio.FadCamFolderMove.runOnce(this);
        // Fonts, grades and caption styles from Joy packs, copied where Studio draws from (once per run).
        com.fadcam.joyfolder.studio.PackSuppliesSync.syncOnce(this);
        // state)-----------
        applyCloakIfNeeded(false); // hide decoy overlay while active
        try {
            boolean cloak = SharedPreferencesManager.getInstance(this).isCloakRecentsEnabled();
            if (cloak) {
                if (Build.VERSION.SDK_INT >= 34) {
                    try {
                        this.setRecentsScreenshotEnabled(false);
                    } catch (Throwable ignored) {
                    }
                }
                try {
                    getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
                } catch (Throwable ignored) {
                }
            } else {
                if (Build.VERSION.SDK_INT >= 34) {
                    try {
                        this.setRecentsScreenshotEnabled(true);
                    } catch (Throwable ignored) {
                    }
                }
                try {
                    getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SECURE);
                } catch (Throwable ignored) {
                }
            }
        } catch (Throwable t) {
            FLog.w("Cloak", "onResume preference apply fail", t);
        }
        // state)-----------

        // Restore status/nav bar colors for the current tab
        // With hide/show navigation, fragments stay alive and don't re-trigger color setup
        // So we must restore the correct colors when app returns from background
        restoreBarColorsForCurrentTab();

        // Update badge visibility for new features
        updateFeatureBadgeVisibility();

        // Restore language settings
        this.sharedPreferencesManager = SharedPreferencesManager.getInstance(this);
        String savedLanguageCode = sharedPreferencesManager.sharedPreferences.getString(Constants.LANGUAGE_KEY,
                Locale.getDefault().getLanguage());
        applyLanguage(savedLanguageCode);

        // Handle any pending intents
        Intent intent = getIntent();
        if (intent != null && Constants.ACTION_SHOW_RECORDS.equals(intent.getAction())) {
            switchFragment(1, false); // Navigate to Records tab
        }

        // Set up the back press behavior with the newer API
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
                @Override
                public void handleOnBackPressed() {
                    // Unified: generic overlay back handling (trash & settings)
                    if (handleOverlayBack()) {
                        FLog.d("OverlayDebug", "DispatcherBack: dismissed overlay fragment");
                        return; // handled
                    }

                    // Home is the LOBBY. Third copy of this branch in the file; all three
                    // now agree, which they did not before.
                    if (getCurrentFragmentPosition() != TAB_LOBBY) {
                        switchFragment(TAB_LOBBY, true);
                    } else {
                        // Check if we should skip this back handling
                        if (skipNextBackHandling) {
                            skipNextBackHandling = false;
                            setEnabled(false);
                            getOnBackPressedDispatcher().onBackPressed();
                            return;
                        }

                        // We're on the home tab, implement double back press to exit
                        if (doubleBackToExitPressedOnce) {
                            // Remove the callback to prevent it from executing after app close
                            backPressHandler.removeCallbacks(backPressRunnable);
                            setEnabled(false);
                            getOnBackPressedDispatcher().onBackPressed();
                            return;
                        }

                        // First back press - show toast and set flag
                        doubleBackToExitPressedOnce = true;
                        JoyToast.makeText(MainActivity.this, getString(R.string.press_back_again_exit), Toast.LENGTH_SHORT).show();

                        // Reset the flag after a delay
                        backPressHandler.postDelayed(backPressRunnable, BACK_PRESS_DELAY);
                    }
                }
            });
        }
    }

    @Override
    protected void onPause() {
        roomChat.onPause();
        // Show cloak just before going into background to affect recents snapshot
        try {
            if (sharedPreferencesManager == null) {
                sharedPreferencesManager = SharedPreferencesManager.getInstance(this);
            }
            boolean enabled = sharedPreferencesManager.isCloakRecentsEnabled();
            if (enabled) {
                // secure/recents)-----------
                applyCloakIfNeeded(true);
                // For Android 14+, explicitly disable recents screenshots
                if (Build.VERSION.SDK_INT >= 34) {
                    try {
                        this.setRecentsScreenshotEnabled(false);
                    } catch (Throwable ignored) {
                    }
                }
                // On older devices, set FLAG_SECURE to force a black snapshot in recents
                try {
                    getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
                } catch (Throwable ignored) {
                }
                // secure/recents)-----------
            }
        } catch (Exception e) {
            FLog.w("Cloak", "onPause cloak fail", e);
        }
        super.onPause();
    }

    @Override
    protected void onUserLeaveHint() {
        super.onUserLeaveHint();
        // Additional safeguard when user leaves to recents directly
        try {
            if (sharedPreferencesManager == null) {
                sharedPreferencesManager = SharedPreferencesManager.getInstance(this);
            }
            boolean enabled = sharedPreferencesManager.isCloakRecentsEnabled();
            if (enabled) {
                // secure/recents)-----------
                applyCloakIfNeeded(true);
                if (Build.VERSION.SDK_INT >= 34) {
                    try {
                        this.setRecentsScreenshotEnabled(false);
                    } catch (Throwable ignored) {
                    }
                }
                try {
                    getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
                } catch (Throwable ignored) {
                }
                // secure/recents)-----------
            }
        } catch (Exception e) {
            FLog.w("Cloak", "onUserLeaveHint cloak fail", e);
        }
    }

    /** Handles back press for any visible overlay fragment (settings or trash). */
    private boolean handleOverlayBack() {
        View overlayContainer = findViewById(R.id.overlay_fragment_container);
        if (overlayContainer == null || overlayContainer.getVisibility() != View.VISIBLE)
            return leaveFullPicture();
        Fragment top = getSupportFragmentManager().findFragmentById(R.id.overlay_fragment_container);
        if (top == null)
            return leaveFullPicture();
        // Use popLevel: pops one sub-fragment if stacked, dismisses overlay if only one
        OverlayNavUtil.popLevel(this);
        return true;
    }

    @Override
    protected void onDestroy() {
        roomChat.onDestroy();
        super.onDestroy();
        // Clean up handler callbacks to prevent memory leaks
        backPressHandler.removeCallbacks(backPressRunnable);
        if (liveStrip != null) { liveStrip.detach(); liveStrip = null; }
    }

    /** True when the bars are light and want dark icons (a light theme pack; Snow Veil before P101). */
    private boolean isLightAppTheme(String themeName) {
        com.fadcam.ui.theme.ThemeColors pack = com.fadcam.ui.theme.ThemePackRuntime.active();
        if (pack != null) return pack.light();
        return "Snow Veil".equals(themeName);
    }

    // Helper to resolve theme color attribute
    private int resolveThemeColor(Context context, int attr) {
        com.fadcam.ui.theme.ThemeColors pack = com.fadcam.ui.theme.ThemePackRuntime.active();
        if (pack != null) {   // P094: the bars and the page take the pack's colours
            Integer c = com.fadcam.ui.theme.ThemePackSkin.colourFor(context, pack, attr);
            if (c != null) return c;
        }
        android.util.TypedValue typedValue = new android.util.TypedValue();
        android.content.res.Resources.Theme theme = context.getTheme();
        theme.resolveAttribute(attr, typedValue, true);
        return typedValue.data;
    }

    private void initTheme() {
        // Apply the saved theme if one exists
        sharedPreferencesManager = SharedPreferencesManager.getInstance(this);
        String savedTheme = sharedPreferencesManager.sharedPreferences.getString(Constants.PREF_APP_THEME,
                Constants.DEFAULT_APP_THEME);
        applyTheme(savedTheme);
    }

    private void applyTheme(String themeName) {
        // Use DEFAULT_APP_THEME as fallback if themeName is null
        if (themeName == null) {
            themeName = Constants.DEFAULT_APP_THEME;
        }

        // P101: two themes. The picker only offers kept names; anything else is treated as the default.
        themeName = com.fadcam.ui.theme.ThemeChoices.migrate(themeName);
        if (com.fadcam.ui.theme.ThemeChoices.DARK.equals(themeName)) {
            setTheme(R.style.Theme_FadCam_Amoled);
            getWindow().setNavigationBarColor(getResources().getColor(R.color.amoled_background, getTheme()));
        } else {
            // The product's own theme, and the default. Every value resolves to a token in
            // studio_tokens.xml, so the legacy rooms are painted from the same palette
            // as the Studio and the lobby.
            setTheme(R.style.Theme_FadCam_JoyCreator);
            getWindow().setNavigationBarColor(getResources().getColor(R.color.s_surface, getTheme()));
        }
    }

    /**
     * P101: tell the person, once, that their theme was retired and which one they are on now. Shown after the
     * window is up (the theme is applied before any view exists, so this must not touch the decor view: making it
     * now would fix the window to the old theme).
     */
    private void noticeRetiredTheme(String oldName, String newName) {
        showNoticeLater(getString(R.string.theme_retired_notice, oldName, newName));
    }

    /** A one-time theme notice, shown once the window is up. */
    private void showNoticeLater(final String words) {
        new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(() -> {
            if (isFinishing() || isDestroyed()) return;
            try {
                com.fadcam.ui.dialogkit.JoyToast.makeText(this, words, android.widget.Toast.LENGTH_LONG).show();
            } catch (RuntimeException e) {
                FLog.w("MainActivity", "retired-theme notice not shown", e);
            }
        }, 900);
    }

    /**
     * Apply the selected theme from preferences before any views are created
     * This ensures the theme is consistently applied across the entire app
     */
    private void applyTheme() {
        // Guard: Skip theme application for watch devices
        // Watch uses dedicated WatchMainActivity with Wear OS-optimized themes
        if (isWatchDevice()) {
            FLog.w("MainActivity", "applyTheme() called on watch device - skipping phone theme application");
            return;
        }

        // Get shared preferences and current theme
        SharedPreferencesManager sharedPreferencesManager = SharedPreferencesManager.getInstance(this);
        String themeName = sharedPreferencesManager.sharedPreferences.getString(Constants.PREF_APP_THEME,
                Constants.DEFAULT_APP_THEME);

        // P101 (owner ask: Joy Creator plus one dark alternative). A saved theme that was cut moves to the
        // nearest kept one, once: the preference is rewritten, so the next start finds a kept theme and stays
        // quiet. A real retired theme (not just an old spelling of Faded Night) is said out loud after the
        // window is up, so nobody's setting changes silently.
        String kept = com.fadcam.ui.theme.ThemeChoices.migrate(themeName);
        if (!kept.equals(themeName)) {
            if (com.fadcam.ui.theme.ThemeChoices.wasRemoved(themeName)) noticeRetiredTheme(themeName, kept);
            themeName = kept;
            sharedPreferencesManager.sharedPreferences.edit()
                    .putString(Constants.PREF_APP_THEME, kept)
                    .apply();
        }

        // P094: a pack theme whose colours were not kept (or no longer pass) cannot be drawn: back to the default.
        if (com.fadcam.ui.theme.ThemeChoices.isPack(themeName)
                && com.fadcam.ui.theme.ThemePackRuntime.active() == null) {
            com.fadcam.ui.theme.ThemePackRuntime.dropToDefault(this);
            themeName = com.fadcam.ui.theme.ThemeChoices.JOY;
        }

        // ONE copy of the chain now (applyTheme(String) below uses the same two names). Anything else was moved
        // to a kept theme by the migration above. A pack theme is drawn on Joy Creator's style, and its colours
        // are painted over it (ThemePackSkin, installed before super.onCreate).
        if (com.fadcam.ui.theme.ThemeChoices.DARK.equals(themeName)) {
            setTheme(R.style.Theme_FadCam_Amoled);
        } else {
            setTheme(R.style.Theme_FadCam_JoyCreator);
        }
        com.fadcam.ui.theme.ThemeColors pack = com.fadcam.ui.theme.ThemePackRuntime.active();
        if (pack != null) {
            getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(pack.surface()));
            getWindow().setNavigationBarColor(pack.surface());
        }

        // Update default clock color based on theme
        sharedPreferencesManager.updateDefaultClockColorForTheme();
    }

    /**
     * Public wrapper so settings fragments can request a theme change.
     * Persists preference already written by caller and recreates activity to apply
     * resources.
     */
    public void applyThemeFromSettings(String themeName) {
        applyTheme(themeName);
        recreate();
    }

    @Override
    public void onConfigurationChanged(@NonNull android.content.res.Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        roomChat.onConfigurationChanged(newConfig);

        FLog.d("MainActivity", "Configuration changed - orientation: " +
                (newConfig.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE ? "landscape"
                        : "portrait"));

        // Notify all fragments about the orientation change
        notifyFragmentsOfOrientationChange(newConfig.orientation);

        // The window's bars (and cutout) are different after a turn. The padding on the fragment and
        // overlay containers is only set from the insets listener, so ask for a fresh dispatch now and
        // again once the re-attached fragments have laid out; otherwise a room can keep the sideways
        // padding when upright (thin) or the upright padding when sideways (cropped).
        final View content = findViewById(android.R.id.content);
        if (content != null) {
            androidx.core.view.ViewCompat.requestApplyInsets(content);
            content.post(() -> androidx.core.view.ViewCompat.requestApplyInsets(content));
        }
    }

    /**
     * Handle orientation changes by detaching and re-attaching ALL added fragments in separate transactions.
     * With hide/show navigation, fragments stay alive in memory — their views
     * are never re-inflated on orientation change. We must use TWO separate transactions:
     * 1. Detach all and commit
     * 2. Re-attach all with correct layouts (e.g., layout-land/fragment_home.xml)
     * Using separate transactions prevents FragmentManager from optimizing away the detach+attach.
     */
    private void notifyFragmentsOfOrientationChange(int orientation) {
        try {
            androidx.fragment.app.FragmentManager fm = getSupportFragmentManager();
            
            // TRANSACTION 1: Detach all added fragments.
            // <= TAB_LOBBY, not < 6. The same off-by-one as the restore path: the lobby sits
            // at 6, so a rotation detached and re-attached every tab EXCEPT the one the user
            // is most likely looking at, leaving it in the tree beside whichever tab the
            // re-attach decided to show.
            androidx.fragment.app.FragmentTransaction detachTx = fm.beginTransaction();
            for (int i = 0; i <= TAB_LOBBY; i++) {
                for (String tag : getFragmentTagsForPosition(i)) {
                    Fragment f = fm.findFragmentByTag(tag);
                    if (f != null) {
                        detachTx.detach(f);
                        FLog.d("MainActivity", "Orientation: detaching fragment at position " + i + ": " + f.getClass().getSimpleName());
                    }
                }
            }
            detachTx.commitNow(); // Must commit before re-attaching
            
            // TRANSACTION 2: Re-attach all fragments (they will re-inflate with new orientation's layout)
            androidx.fragment.app.FragmentTransaction attachTx = fm.beginTransaction();
            for (int i = 0; i <= TAB_LOBBY; i++) {
                String visibleTag = i == 0 ? getHomeFragmentTagForCurrentMode() : FRAGMENT_TAG_PREFIX + i;
                for (String tag : getFragmentTagsForPosition(i)) {
                    Fragment f = fm.findFragmentByTag(tag);
                    if (f != null) {
                        attachTx.attach(f);
                        if (i != currentFragmentPosition || !tag.equals(visibleTag)) {
                            attachTx.hide(f);
                        } else {
                            attachTx.show(f);
                        }
                        FLog.d("MainActivity", "Orientation: re-attached fragment at position " + i + ": " + f.getClass().getSimpleName());
                    }
                }
            }
            attachTx.commitNow();
            
            FLog.d("MainActivity", "Orientation changed to " +
                    (orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE ? "landscape" : "portrait") +
                    " — all fragments re-inflated");
        } catch (Exception e) {
            FLog.e("MainActivity", "Error handling orientation change", e);
        }
    }

    /**
     * Restore status bar, navigation bar, and bottom nav colors based on the current tab.
     * Called from onResume to ensure colors are correct when returning from background.
     */
    private void restoreBarColorsForCurrentTab() {
        if (currentFragmentPosition == 2) {
            // Remote tab uses black bars
            setBottomNavColor(0xFF000000);
            setStatusBarColor(0xFF000000);
            setNavigationBarColor(0xFF000000);
        } else {
            // All other tabs use theme default colors
            setBottomNavColor(0);
            setStatusBarColor(0);
            setNavigationBarColor(0);
        }
    }

    /** Capture shows the running take's time itself, filling the screen or not, and no page lies over it. */
    private boolean clockInFront() {
        if (fullPicture) return true;
        View over = findViewById(R.id.overlay_fragment_container), clock = findViewById(R.id.capture_time_pill);
        return clock != null && clock.isShown() && (over == null || over.getVisibility() != View.VISIBLE);
    }

    /**
     * Enable edge-to-edge display following Android 15 guidelines
     */
    private void enableEdgeToEdge() {
        // Enable edge-to-edge display
        androidx.core.view.WindowCompat.setDecorFitsSystemWindows(getWindow(), false);

        // Make system bars transparent
        getWindow().setStatusBarColor(android.graphics.Color.TRANSPARENT);
        getWindow().setNavigationBarColor(android.graphics.Color.TRANSPARENT);
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
            getWindow().setStatusBarContrastEnforced(false);
            getWindow().setNavigationBarContrastEnforced(false);
        }

        // Handle window insets properly
        View rootView = findViewById(android.R.id.content);
        View navContainer = findViewById(R.id.nav_container);
        View statusBarScrim = findViewById(R.id.status_bar_scrim);
        View dockGradientScrim = findViewById(R.id.dock_focus_gradient_scrim);
        final int navBasePaddingStart = navContainer != null ? navContainer.getPaddingStart() : 0;
        final int navBasePaddingTop = navContainer != null ? navContainer.getPaddingTop() : 0;
        final int navBasePaddingEnd = navContainer != null ? navContainer.getPaddingEnd() : 0;
        final int navBasePaddingBottom = navContainer != null ? navContainer.getPaddingBottom() : 0;
        // Base gradient height in pixels (180dp), extended by systemBars.bottom so it always
        // peeks above the nav pill on API 35+ edge-to-edge devices.
        final int dockGradientBaseHeightPx = Math.round(180 * getResources().getDisplayMetrics().density);
        ViewCompat.setOnApplyWindowInsetsListener(rootView, (v, insets) -> {
            androidx.core.graphics.Insets systemBars = insets
                    .getInsets(androidx.core.view.WindowInsetsCompat.Type.systemBars());

            // Check if running on TV form factor (TV or Wear OS smartwatch)
            boolean isTV = getPackageManager().hasSystemFeature(PackageManager.FEATURE_TELEVISION);
            boolean isWear = getPackageManager().hasSystemFeature("android.hardware.type.watch");
            boolean isFormFactorTV = isTV || isWear;

            // While the "Recording" or "Exporting" pill is up, the rooms begin under it.
            int pillRoom = liveStrip == null ? 0 : liveStrip.roomsBegin(insets);

            // Apply insets to main content areas
            View fragmentContainer = findViewById(R.id.fragment_container);
            View overlayContainer = findViewById(R.id.overlay_fragment_container);
            if (fragmentContainer != null) {
                // fragment_container spans the full screen (behind the dock).
                // paddingTop  → pushes content below the floating status_bar_scrim.
                // paddingBottom → reserves space for the dock so layoutControls seats
                //                 just above it; clipToPadding=false allows visual overflow
                //                 behind/below the dock for the gradient and other effects.
                // On TV/Wear: no status bar, no dock → all padding = 0.
                ((ViewGroup) fragmentContainer).setClipToPadding(false);
                ((ViewGroup) fragmentContainer).setClipChildren(false);
                int contentTopPadding = isFormFactorTV ? 0 : Math.max(systemBars.top, pillRoom);
                // Fragment spans full screen (floating dock UX):
                // paddingBottom = only the system gesture bar so the last interactive
                // element is never hidden behind the gesture area.
                // Dock clearance is handled per-fragment via layout_marginBottom=72dp.
                int contentBottomPadding = isFormFactorTV ? 0 : systemBars.bottom;
                com.fadcam.ui.window.BarPadding fp = com.fadcam.ui.window.BarPadding.of(
                        0, 0, 0, 0, systemBars.left, contentTopPadding, systemBars.right, contentBottomPadding, false);
                if (fullPicture) fragmentContainer.setPadding(0, 0, 0, 0);
                else fragmentContainer.setPadding(fp.left, fp.top, fp.right, fp.bottom);
            }
            if (overlayContainer != null) {
                // Apply same insets to overlay container (for Trash, Settings sheets, etc.)
                // These fragments appear on top and need proper padding for system bars.
                // On TV/Wear force top=0 (no status bar) and bottom=0 (no nav bar pill).
                int overlayTop = isFormFactorTV ? 0 : Math.max(systemBars.top, pillRoom);
                int overlayBottom = isFormFactorTV ? 0 : systemBars.bottom;
                com.fadcam.ui.window.BarPadding op = com.fadcam.ui.window.BarPadding.of(
                        0, 0, 0, 0, systemBars.left, overlayTop, systemBars.right, overlayBottom, false);
                overlayContainer.setPadding(op.left, op.top, op.right, op.bottom);
            }

            // Update status bar scrim height directly via LayoutParams.
            // The scrim floats over fragment_container via elevation="11dp".
            // On TV/Wear: hide scrim (GONE). On phones: set to actual status bar height.
            if (statusBarScrim != null) {
                if (isFormFactorTV) {
                    // GONE is definitive — a GONE view never renders regardless of constraints.
                    // Setting height=0 on a MATCH_CONSTRAINT view doesn't reliably suppress it.
                    statusBarScrim.setVisibility(View.GONE);
                    FLog.i("MainActivity", "TV/Wear: status_bar_scrim set to GONE");
                } else {
                    statusBarScrim.setVisibility(View.VISIBLE);
                    int scrimHeight = systemBars.top;
                    ViewGroup.LayoutParams scrimLp = statusBarScrim.getLayoutParams();
                    if (scrimLp != null && scrimLp.height != scrimHeight) {
                        scrimLp.height = scrimHeight;
                        statusBarScrim.setLayoutParams(scrimLp);
                    }
                }
            }

            if (navContainer != null) {
                // In landscape, nav bar shifts to the right (systemBars.right > 0).
                // Apply right inset alongside bottom so dock doesn't clip under the nav bar.
                navContainer.setPadding(
                        navBasePaddingStart + systemBars.left,
                        navBasePaddingTop,
                        navBasePaddingEnd + systemBars.right,
                        navBasePaddingBottom + systemBars.bottom);
            }

            // Extend gradient scrim height by systemBars.bottom so it always peeks above
            // the nav pill even on API 35+ where the window extends behind the nav bar.
            if (dockGradientScrim != null) {
                ViewGroup.LayoutParams lp = dockGradientScrim.getLayoutParams();
                int requiredHeight = dockGradientBaseHeightPx + systemBars.bottom;
                if (lp != null && lp.height != requiredHeight) {
                    lp.height = requiredHeight;
                    dockGradientScrim.setLayoutParams(lp);
                }
            }

            return insets;
        });
    }

    // ========== Fragment-based Navigation System ==========
    
    private int currentFragmentPosition = -1; // -1 means no fragment loaded yet
    /**
     * The lobby's tab position. It has no bottom-nav item on purpose — the lobby IS the
     * navigation, so the bar is hidden while it is showing (see {@link #handleTabSelected}).
     */
    public static final int TAB_LOBBY = 6;

    private static final String FRAGMENT_TAG_PREFIX = "tab_fragment_";
    private static final String HOME_FRAGMENT_TAG_FADCAM = FRAGMENT_TAG_PREFIX + "0_fadcam";
    private static final String HOME_FRAGMENT_TAG_FADREC = FRAGMENT_TAG_PREFIX + "0_fadrec";
    /** REB-CAM: Joy Creator's own Capture screen (CaptureFragment), its own tag beside the classic two. */
    private static final String HOME_FRAGMENT_TAG_CAPTURE = FRAGMENT_TAG_PREFIX + "0_capture";

    private String getHomeFragmentTagForCurrentMode() {
        if (!com.fadcam.ui.capture.CaptureChoice.classic(this)) return HOME_FRAGMENT_TAG_CAPTURE;
        String currentMode = sharedPreferencesManager.getCurrentRecordingMode();
        return Constants.MODE_FADREC.equals(currentMode)
                ? HOME_FRAGMENT_TAG_FADREC
                : HOME_FRAGMENT_TAG_FADCAM;
    }

    private String getFragmentTagForPosition(int position) {
        if (position == 0) {
            return getHomeFragmentTagForCurrentMode();
        }
        return FRAGMENT_TAG_PREFIX + position;
    }

    private java.util.List<String> getFragmentTagsForPosition(int position) {
        if (position == 0) {
            return Arrays.asList(HOME_FRAGMENT_TAG_FADCAM, HOME_FRAGMENT_TAG_FADREC, HOME_FRAGMENT_TAG_CAPTURE);
        }
        return Collections.singletonList(FRAGMENT_TAG_PREFIX + position);
    }

    private Fragment findVisibleFragmentForPosition(androidx.fragment.app.FragmentManager fm, int position) {
        for (String tag : getFragmentTagsForPosition(position)) {
            Fragment fragment = fm.findFragmentByTag(tag);
            if (fragment != null && fragment.isAdded() && !fragment.isHidden()) {
                return fragment;
            }
        }
        return null;
    }

    private void scheduleTabPrewarm() {
        // Tab 1 (the classic Records) used to be built hidden 400 ms after every start. Only the
        // Library's "Classic Records" row opens it now (FREE-1, 12-06), so that was work for a
        // screen nobody lands on. prewarmFragmentIfMissing stays for a tab that earns it again.
    }

    private void prewarmFragmentIfMissing(int position) {
        if (position == currentFragmentPosition) {
            return;
        }
        androidx.fragment.app.FragmentManager fm = getSupportFragmentManager();
        String targetTag = getFragmentTagForPosition(position);
        Fragment existing = fm.findFragmentByTag(targetTag);
        if (existing != null) {
            FLog.d("FragmentNav", "prewarmFragmentIfMissing: Fragment already exists for position " + position);
            return;
        }
        try {
            Fragment prewarmedFragment = createFragmentForPosition(position);
            fm.beginTransaction()
                    .add(R.id.fragment_container, prewarmedFragment, targetTag)
                    .hide(prewarmedFragment)
                    .commitNowAllowingStateLoss();
            FLog.d("FragmentNav", "prewarmFragmentIfMissing: Prewarmed hidden fragment for position " + position
                    + ": " + prewarmedFragment.getClass().getSimpleName());
        } catch (Exception e) {
            FLog.w("FragmentNav", "prewarmFragmentIfMissing: Failed for position " + position, e);
        }
    }
    
    /**
     * Switch to a fragment at the specified position using hide/show for instant switching.
     * Fragments are kept alive in memory — views are preserved, animations continue,
     * and subsequent tab switches are instant (no inflation or setup overhead).
     * Public method accessible to fragments for programmatic navigation.
     * @param position Tab position (0-5)
     * @param animate Whether to animate the transition
     */
    public void switchFragment(int position, boolean animate) {
        FLog.d("FragmentNav", "switchFragment: Called with position=" + position + ", animate=" + animate + ", current=" + currentFragmentPosition);

        // Android refuses a page change once it has put the screen away, and the app closed (edge hunt 12-22: the phone
        // locked, or another app in front, within a moment of a notification's tap).
        if (getSupportFragmentManager().isStateSaved()) {
            pageOnReturn = position;
            return;
        }
        pageOnReturn = -1;

        // FREE-1 (12-06): every ordinary door to the classic FadCam Records and Studio list (a
        // swipe, the recording-saved notification, the shortcut, Joybot) lands on the Library.
        // Only openClassicTab, behind the Library's own "Classic ..." rows, still goes there.
        if (com.fadcam.ui.ClassicTabs.replaced(position, currentFragmentPosition, classicDoorOpen)) {
            FLog.d("FragmentNav", "switchFragment: classic tab " + position + " replaced by the Library");
            openLibraryFor(position);
            return;
        }

        if (position == currentFragmentPosition) {
            FLog.d("FragmentNav", "switchFragment: Already showing position " + position + ", returning");
            return; // Already showing this fragment
        }
        
        long startTime = System.currentTimeMillis();
        androidx.fragment.app.FragmentManager fm = getSupportFragmentManager();
        androidx.fragment.app.FragmentTransaction transaction = fm.beginTransaction();
        
        // Set custom fade animations
        if (animate) {
            transaction.setCustomAnimations(
                R.anim.fade_in,  // Fast 120ms fade in
                R.anim.fade_out  // Fast 100ms fade out
            );
        }
        
        // Hide the currently visible fragment (if any)
        if (currentFragmentPosition >= 0) {
            Fragment currentFragment = findVisibleFragmentForPosition(fm, currentFragmentPosition);
            if (currentFragment != null) {
                transaction.hide(currentFragment);
                FLog.d("FragmentNav", "switchFragment: Hiding fragment at position " + currentFragmentPosition);
            }
        }
        
        // Show existing fragment or add new one for the target position
        String targetTag = getFragmentTagForPosition(position);
        Fragment targetFragment = fm.findFragmentByTag(targetTag);
        
        if (targetFragment != null) {
            // Fragment already added — just show it (instant, no view inflation)
            transaction.show(targetFragment);
            FLog.d("FragmentNav", "switchFragment: Showing existing fragment at position " + position + ": " + targetFragment.getClass().getSimpleName());
        } else {
            // First time visiting this tab — create and add
            targetFragment = createFragmentForPosition(position);
            transaction.add(R.id.fragment_container, targetFragment, targetTag);
            FLog.d("FragmentNav", "switchFragment: Adding new fragment at position " + position + ": " + targetFragment.getClass().getSimpleName());
        }
        
        // Use commitNow() for instant switching (no lag), commit() for animated transitions
        if (animate) {
            FLog.d("FragmentNav", "switchFragment: Committing with animation (async)");
            transaction.commit(); // Async for animation
        } else {
            FLog.d("FragmentNav", "switchFragment: Committing NOW (synchronous)");
            transaction.commitNow(); // Immediate for instant switching and initial load
        }
        
        long endTime = System.currentTimeMillis();
        FLog.d("FragmentNav", "switchFragment: Transaction completed in " + (endTime - startTime) + "ms");
        
        currentFragmentPosition = position;
        FLog.d("FragmentNav", "switchFragment: Updated currentFragmentPosition to " + position);
        
        // Handle tab-specific logic (same as old onPageSelected)
        handleTabSelected(position);
    }
    
    /**
     * Create a new fragment instance for the given tab position.
     * Only called the first time a tab is visited — subsequent visits reuse the existing fragment.
     */
    private Fragment createFragmentForPosition(int position) {
        FLog.d("FragmentNav", "createFragmentForPosition: Creating new fragment for position " + position);
        
        // Create new fragment if not found
        Fragment newFragment;
        switch (position) {
            case 0:
                // Home tab - check current mode
                String currentMode = sharedPreferencesManager.getCurrentRecordingMode();
                if (!com.fadcam.ui.capture.CaptureChoice.classic(this)) {
                    // REB-CAM: the new Capture screen (camera, screen and audio in one); the classic pair stays
                    // selectable in Settings > Video player.
                    newFragment = new com.fadcam.ui.capture.CaptureFragment();
                } else if (com.fadcam.Constants.MODE_FADREC.equals(currentMode)) {
                    newFragment = com.fadcam.fadrec.ui.FadRecHomeFragment.newInstance();
                } else {
                    newFragment = new com.fadcam.ui.HomeFragment();
                }
                break;
            case 1:
                newFragment = new RecordsFragment();
                break;
            case 2:
                newFragment = new com.fadcam.ui.remote.RemoteCardFragment();
                break;
            case 3:
                newFragment = new FaditorMiniFragment();
                break;
            case 4:
                newFragment = new com.fadcam.ui.SettingsHomeFragment();
                break;
            case TAB_LOBBY:
                // THE LOBBY (design record 04). Deliberately the LAST position rather than
                // position 0: every existing tab keeps its index, so nothing downstream that
                // switches on a position had to be touched, and the whole thing is one
                // constant away from being reverted.
                newFragment = new com.fadcam.ui.lobby.LobbyFragment();
                break;
            case 5:
                newFragment = new com.fadcam.forensics.ui.ForensicIntelligenceFragment();
                break;
            default:
                newFragment = new com.fadcam.ui.capture.CaptureFragment();
        }
        
        FLog.d("FragmentNav", "createFragmentForPosition: Created new fragment for position " + position + ": " + newFragment.getClass().getSimpleName());
        return newFragment;
    }
    
    /**
     * Handle tab-specific logic when a tab is selected.
     * Replaces old ViewPager2.OnPageChangeCallback logic.
     */
    private void handleTabSelected(int position) {
        FLog.d("FragmentNav", "handleTabSelected: Called for position " + position);
        
        // Update bottom nav selection
        int navItemId = getNavItemIdForPosition(position);
        if (navItemId != -1) {
            // setSelectedItemId fires the item's listener whenever the bar was showing another
            // item, and the house item's listener goes to the LOBBY. After any window size or
            // rotation change the bar's selection is stale, so opening the recorder from the
            // lobby bounced straight back and left the lobby drawn over the recorder (seen on
            // the Fold, 11-15). Marking the bar must never navigate.
            syncingNavSelection = true;
            try {
                bottomNavigationView.setSelectedItemId(navItemId);
            } finally {
                syncingNavSelection = false;
            }
        }
        
        // The lobby carries its own navigation — a bottom bar underneath it would be a
        // SECOND navigation system on one screen, and the user would have to work out which
        // one they were in. Every other room keeps the bar as its way back.
        View navContainerForTab = findViewById(R.id.nav_container);
        if (navContainerForTab != null) {
            navContainerForTab.setVisibility(position == TAB_LOBBY ? View.GONE : View.VISIBLE);
        }

        // Restore correct bar colors for the selected tab
        restoreBarColorsForCurrentTab();
        
        // Handle tab-specific callbacks
        switch (position) {
            case 1: // Records tab
                // Trigger lazy loading
                try {
                    Fragment recordsFragment = getSupportFragmentManager()
                        .findFragmentByTag(FRAGMENT_TAG_PREFIX + position);
                    if (recordsFragment instanceof RecordsFragment) {
                        ((RecordsFragment) recordsFragment).onFragmentBecameVisible();
                    }
                } catch (Exception e) {
                    FLog.e("MainActivity", "Error triggering Records lazy load", e);
                }
                break;
            case 5: // Lab tab
                // Mark feature as seen
                com.fadcam.ui.utils.NewFeatureManager.markFeatureAsSeen(this, "lab");
                refreshFeatureBadges();
                break;
        }
    }
    
    /**
     * Switch to the Records tab from elsewhere in the app.
     *
     * <p>Goes through {@code setSelectedItemId} rather than swapping the fragment directly, so the
     * bottom bar, the pager and the tab-specific callbacks all move together — the same path a tap
     * on the bar takes. Added for the export dock's "view in Recordings", which is the natural next
     * step after finishing an export and had nowhere to go before.</p>
     */
    public void openRecordsTab() {
        // FREE-1 (12-06): the export just made is in the Library's Exports, not the classic Records.
        com.fadcam.ui.library.LibraryFragment.open(this, com.fadcam.ui.library.LibraryKind.EXPORTS, false);
    }

    /** The Library over this screen, on the chip that replaces a classic tab (Recordings or Projects). */
    private void openLibraryFor(int classicTab) {
        com.fadcam.ui.library.LibraryFragment.open(this, com.fadcam.ui.ClassicTabs.replacementKind(classicTab), false);
    }

    /** True only while {@link #openClassicTab} runs: the one way past {@link com.fadcam.ui.ClassicTabs}. */
    private boolean classicDoorOpen;

    /**
     * The classic FadCam Records (1) or Studio list (3), on purpose: the Library's "Classic Records" and
     * "Classic Studio list" rows (owner ruling f keeps them one tap away). Every other door opens the Library.
     */
    public void openClassicTab(int position) {
        classicDoorOpen = true;
        try {
            switchFragment(position, true);
        } finally {
            classicDoorOpen = false;
        }
    }

    /**
     * Get navigation item ID for a given tab position.
     */
    private int getNavItemIdForPosition(int position) {
        switch (position) {
            case 0: return R.id.navigation_home;
            case 1: return R.id.navigation_records;
            case 2: return R.id.navigation_remote;
            case 3: return R.id.navigation_faditor_mini;
            case 4: return R.id.navigation_settings;
            case 5: return R.id.navigation_lab;
            default: return -1;
        }
    }
    
    /**
     * Get the current fragment position.
     */
    public int getCurrentFragmentPosition() {
        return currentFragmentPosition;
    }

    /**
     * Force recreate the fragment at the specified position.
     * Used for mode switching (FadCam <-> FadRec) where the fragment class changes
     * but the position stays the same.
     * @param position Tab position to recreate
     */
    public void forceRecreateFragment(int position, View continuityView) {
        FLog.d("FragmentNav", "forceRecreateFragment: Forcing recreation of fragment at position " + position);

        if (position == 0) {
            switchHomeModeFragment();
            return;
        }
        
        androidx.fragment.app.FragmentManager fm = getSupportFragmentManager();
        String tag = FRAGMENT_TAG_PREFIX + position;
        Fragment existingFragment = fm.findFragmentByTag(tag);
        Fragment newFragment = createFragmentForPosition(position);
        View continuityOverlay = createContinuityOverlay(continuityView);
        androidx.fragment.app.FragmentTransaction tx = fm.beginTransaction();
        tx.setReorderingAllowed(true);
        tx.replace(R.id.fragment_container, newFragment, tag);
        
        // Apply visibility state: only show if it's the current position
        if (position == currentFragmentPosition) {
            tx.show(newFragment);
        } else {
            tx.hide(newFragment);
        }

        tx.commitNow();
        if (existingFragment != null) {
            FLog.d("FragmentNav", "forceRecreateFragment: Replaced existing fragment: " + existingFragment.getClass().getSimpleName());
        }
        FLog.d("FragmentNav", "forceRecreateFragment: Added new fragment: " + newFragment.getClass().getSimpleName());
        clearContinuityOverlayAfterNextDraw(continuityOverlay, newFragment);
    }

    private void switchHomeModeFragment() {
        androidx.fragment.app.FragmentManager fm = getSupportFragmentManager();
        String targetTag = getHomeFragmentTagForCurrentMode();
        Fragment currentFragment = findVisibleFragmentForPosition(fm, 0);
        Fragment targetFragment = fm.findFragmentByTag(targetTag);

        if (targetFragment == currentFragment && targetFragment != null) {
            FLog.d("FragmentNav", "switchHomeModeFragment: Target fragment already visible");
            return;
        }

        androidx.fragment.app.FragmentTransaction tx = fm.beginTransaction();
        tx.setReorderingAllowed(true);

        if (currentFragment != null) {
            tx.hide(currentFragment);
            FLog.d("FragmentNav", "switchHomeModeFragment: Hiding " + currentFragment.getClass().getSimpleName());
        }

        if (targetFragment != null) {
            tx.show(targetFragment);
            FLog.d("FragmentNav", "switchHomeModeFragment: Showing cached " + targetFragment.getClass().getSimpleName());
        } else {
            targetFragment = createFragmentForPosition(0);
            tx.add(R.id.fragment_container, targetFragment, targetTag);
            FLog.d("FragmentNav", "switchHomeModeFragment: Added new " + targetFragment.getClass().getSimpleName());
        }

        tx.commitNow();
    }

    private View createContinuityOverlay(View sourceView) {
        if (sourceView == null || sourceView.getWidth() <= 0 || sourceView.getHeight() <= 0) {
            return null;
        }

        View root = findViewById(R.id.main_root_layout);
        if (!(root instanceof ViewGroup)) {
            return null;
        }

        Bitmap bitmap;
        try {
            bitmap = Bitmap.createBitmap(sourceView.getWidth(), sourceView.getHeight(), Bitmap.Config.ARGB_8888);
        } catch (IllegalArgumentException e) {
            FLog.w("FragmentNav", "createContinuityOverlay: Unable to allocate bitmap", e);
            return null;
        }

        Canvas canvas = new Canvas(bitmap);
        sourceView.draw(canvas);

        ImageView overlayView = new ImageView(this);
        overlayView.setImageBitmap(bitmap);
        overlayView.setClickable(false);
        overlayView.setFocusable(false);
        overlayView.setElevation(1000f);

        int[] sourceLocation = new int[2];
        int[] rootLocation = new int[2];
        sourceView.getLocationOnScreen(sourceLocation);
        root.getLocationOnScreen(rootLocation);

        overlayView.layout(0, 0, sourceView.getWidth(), sourceView.getHeight());
        overlayView.setX(sourceLocation[0] - rootLocation[0]);
        overlayView.setY(sourceLocation[1] - rootLocation[1]);
        ((ViewGroup) root).getOverlay().add(overlayView);
        FLog.i("FragmentNav", "continuity overlay added " + sourceView.getWidth() + "x" + sourceView.getHeight());
        return overlayView;
    }

    private void clearContinuityOverlayAfterNextDraw(View overlayView, Fragment newFragment) {
        if (overlayView == null) {
            return;
        }

        View root = findViewById(R.id.main_root_layout);
        if (!(root instanceof ViewGroup)) {
            return;
        }

        View fragmentView = newFragment.getView();
        View anchorView = fragmentView != null ? fragmentView : findViewById(R.id.fragment_container);
        if (anchorView == null) {
            ((ViewGroup) root).getOverlay().remove(overlayView);
            return;
        }

        View finalAnchorView = anchorView;
        final ViewGroup host = (ViewGroup) root;
        final Runnable remove = () -> {
            host.getOverlay().remove(overlayView);
            FLog.i("FragmentNav", "continuity overlay removed");
        };
        finalAnchorView.post(() -> finalAnchorView.postDelayed(() -> overlayView.animate()
                .alpha(0f)
                .setDuration(120L)
                .withEndAction(remove), 120L));
        // withEndAction never runs when the fade is cancelled, and a snapshot left in the overlay sits
        // half-faded over every screen until the process dies (a grey veil over black seen on the
        // Note 9, 10-28). Removing it twice is harmless.
        host.postDelayed(remove, 1500L);
    }

    /**
     * Check if the device is a Wear OS watch.
     * Prevents phone-specific theme code from running on watch devices.
     * @return true if device has watch hardware feature, false otherwise
     */
    private boolean isWatchDevice() {
        return getPackageManager().hasSystemFeature("android.hardware.type.watch");
    }
}
