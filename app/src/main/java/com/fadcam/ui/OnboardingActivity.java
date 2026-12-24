package com.fadcam.ui;

import com.fadcam.Log;
import com.fadcam.FLog;
import android.os.Bundle;
import androidx.annotation.Nullable;
import android.view.View;
import androidx.annotation.NonNull;
import android.os.Handler;
import android.widget.TextView;
import android.widget.Spinner;
import android.widget.ArrayAdapter;

import com.fadcam.MainActivity;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.utils.RuntimeCompat;
import com.github.appintro.AppIntro;
import com.github.appintro.AppIntroFragment;
import com.fadcam.R;
import androidx.core.content.ContextCompat;
import android.content.Intent;
import android.content.SharedPreferences;
import com.github.appintro.AppIntroCustomLayoutFragment;
import android.animation.ValueAnimator;
import com.airbnb.lottie.LottieAnimationView;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import android.Manifest;
import android.content.pm.PackageManager;
import android.os.Build;
import androidx.core.app.ActivityCompat;
import androidx.fragment.app.Fragment;
import androidx.viewpager.widget.ViewPager;
import android.view.ViewGroup;
import android.text.TextUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import com.fadcam.ui.faditor.Studio;

/**
 * OnboardingActivity shows the app intro slides using AppIntro.
 */
public class OnboardingActivity extends AppIntro {
    private boolean isLastSlide = false;
    private boolean isFirstSlide = true; // Track if we're on the first slide
    // Use View instead of Button to avoid class cast exceptions
    private View backButton;
    private View nextButton;

    /** The one accent the intro is allowed. Matches the Studio's primary action. */
    private static final int INTRO_ACCENT = Studio.GO;

    /**
     * Recolour a Lottie composition in place.
     *
     * <p>The intro's animations ship as FadCam assets: a red arrow, a red-and-white
     * language card, green document stamps. Re-authoring four JSON files to change three
     * colours is not worth it, and a {@code KeyPath("**")} filter reaches every layer of a
     * composition without needing to know how it was drawn.
     *
     * <p>SRC_ATOP rather than SRC_IN so the animation's own alpha, including its
     * antialiased edges and any partial fades, survives the recolour.
     */
    private static void tintLottie(@Nullable LottieAnimationView v, int colour) {
        if (v == null) return;
        v.addValueCallback(new com.airbnb.lottie.model.KeyPath("**"),
                com.airbnb.lottie.LottieProperty.COLOR_FILTER,
                f -> new android.graphics.PorterDuffColorFilter(
                        colour, android.graphics.PorterDuff.Mode.SRC_ATOP));
    }

    /** Dark whatever the phone is set to. Said here: from onCreate a light phone built this screen twice, and its page then slid down. */
    @Override
    protected void attachBaseContext(android.content.Context base) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            getDelegate().setLocalNightMode(androidx.appcompat.app.AppCompatDelegate.MODE_NIGHT_YES);
        }
        super.attachBaseContext(base);
    }

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // AppIntro hides the phone's bars, but only after the first picture: the page is as tall as the screen from the start, so it does not slide when they go.
        androidx.core.view.WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        // TAB-1: the permissions and consent pages keep a centred column on a wide window.
        com.fadcam.ui.size.ContentColumn.watch(getSupportFragmentManager());

        // Make sure we don't have duplicate slides when changing language
        // Clear any existing slides by removing them all first
        try {
            // Try to use reflection to clear slides since AppIntro doesn't expose a public
            // method
            java.lang.reflect.Field slidesField = com.github.appintro.AppIntro.class.getDeclaredField("fragments");
            slidesField.setAccessible(true);
            java.util.List<?> slides = (java.util.List<?>) slidesField.get(this);
            if (slides != null) {
                slides.clear();
            }
        } catch (Exception e) {
            // If reflection fails, log and continue
            FLog.e("OnboardingActivity", "Could not clear slides: " + e.getMessage());
        }

        // Add slides in the correct sequence
        // ── THE SEQUENCE ────────────────────────────────────────────────────
        // Welcome, then permissions, then the agreement. Three screens.
        //
        // The LANGUAGE screen is gone. JoyRaptor: "do we really need to select
        // language? cant that be detected by the system? fallback in settings?" —
        // and he is right twice over. Android already knows the device locale and
        // this app already honours it; asking again makes the reader do work the
        // phone has done for them. Worse, it is the SECOND screen, so the first
        // thing the product ever asks is a question about itself rather than
        // anything to do with the thing they installed it to make. Settings keeps
        // the picker for the case the detection is wrong.
        addSlide(new OnboardingWelcomeFragment());
        // SHELL-36 (11-14): no permission page in the intro. Each permission is asked where it is first needed
        // (Capture asks for the camera and microphone on the way in: ui/permission/CaptureAccess). The page is
        // kept, unused, in case the owner wants an optional "allow now" step back.
        // addSlide(new OnboardingPermissionsFragment());
        addSlide(new OnboardingHumanFragment());

        // Hide only the Done button while keeping navigation buttons
        setSkipButtonEnabled(false); // No skip button needed
        setNextPageSwipeLock(false);
        setIndicatorEnabled(true);

        // Use wizard mode to replace Skip with Back button
        setWizardMode(true);

        // Fix for indicator dots - use custom colors
        setIndicatorColor(
                ContextCompat.getColor(this, R.color.s_ink), // Selected dot
                ContextCompat.getColor(this, R.color.s_ink_faint) // Unselected dot
        );

        // Disable color transitions as our slides don't implement
        // SlideBackgroundColorHolder
        setColorTransitionsEnabled(false);

        // Set fade transition effect between slides
        ViewPager viewPager = findViewById(com.github.appintro.R.id.view_pager);
        if (viewPager != null) {
            // Force LTR layout direction for ViewPager regardless of locale
            // This ensures that slides always navigate left-to-right even in RTL languages
            viewPager.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);

            // Force RTL-aware configuration settings
            viewPager.setTextDirection(View.TEXT_DIRECTION_LTR); // Ensure text direction is LTR regardless of locale

            // ViewPager2 would use viewPager.setUserInputEnabled(true);
            viewPager.setEnabled(true); // Ensure the ViewPager is enabled

            // Set page transformer
            viewPager.setPageTransformer(true, new FadePageTransformer());

            // Listen for page changes to update navigation buttons
            viewPager.addOnPageChangeListener(new ViewPager.OnPageChangeListener() {
                @Override
                public void onPageScrolled(int position, float positionOffset, int positionOffsetPixels) {
                }

                @Override
                public void onPageSelected(int position) {
                    updateNavigationButtons(position);
                }

                @Override
                public void onPageScrollStateChanged(int state) {
                }
            });

            // Add a post-layout action to double-check and enforce LTR direction
            viewPager.post(() -> {
                viewPager.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);

                // For extra compatibility with RTL languages (like Arabic)
                // Get current locale and enforce special handling if needed
                java.util.Locale currentLocale = getResources().getConfiguration().getLocales().get(0);
                if (currentLocale.toString().startsWith("ar") ||
                        android.text.TextUtils
                                .getLayoutDirectionFromLocale(currentLocale) == View.LAYOUT_DIRECTION_RTL) {

                    // Take extra steps to ensure LTR navigation works even in Arabic
                    viewPager.setRotationY(0); // Reset any possible RTL-induced flip

                    // Force parent ViewGroups to respect LTR as well
                    ViewGroup parent = (ViewGroup) viewPager.getParent();
                    if (parent != null) {
                        parent.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
                    }
                }
            });
        }

        // Initialize navigation button references
        backButton = findViewById(com.github.appintro.R.id.back);
        nextButton = findViewById(com.github.appintro.R.id.next);

        // Completely remove the Done button
        View doneButton = findViewById(com.github.appintro.R.id.done);
        if (doneButton != null) {
            // First make it invisible
            doneButton.setVisibility(View.GONE);

            // Zero out its dimensions
            ViewGroup.LayoutParams params = doneButton.getLayoutParams();
            if (params != null) {
                params.width = 0;
                params.height = 0;
                doneButton.setLayoutParams(params);
            }

            // Also try to remove it from its parent
            ViewGroup parent = (ViewGroup) doneButton.getParent();
            if (parent != null) {
                parent.removeView(doneButton);
            }
        }

        // Update navigation buttons initially
        updateNavigationButtons(0);

        // The intro's first screen used to be built HERE, from a fragment-lifecycle
        // callback that reached into an inflated layout by id: a sleeping toggle-switch
        // avatar, a "Hi!" that cycled into Arabic, and a four-line typewriter — roughly
        // three hundred lines of choreography driving FadCam's artwork.
        //
        // It is gone. OnboardingWelcomeFragment owns that screen now and owns its own
        // views, which is why there is nothing left to reach into.
    }

    /**
     * Advance one screen.
     *
     * <p>The welcome screen's "Start creating" needs this. A page cannot page ITSELF —
     * AppIntro owns the ViewPager — so the fragment asks the host, which is also what
     * keeps the nav chevrons, the dots and this method's own state in agreement.
     *
     * <p>Named advanceSlide rather than goToNextSlide because AppIntroBase already has a
     * goToNextSlide() that this cannot override, and a same-named method that quietly
     * does something different from its parent's is worse than a clear new name.
     */
    public void advanceSlide() {
        ViewPager pager = findViewById(com.github.appintro.R.id.view_pager);
        if (pager == null || pager.getAdapter() == null) return;
        int next = pager.getCurrentItem() + 1;
        if (next < pager.getAdapter().getCount()) pager.setCurrentItem(next, true);
    }

    // Method to update navigation buttons based on current position
    private void updateNavigationButtons(int position) {
        ViewPager viewPager = findViewById(com.github.appintro.R.id.view_pager);
        if (viewPager == null || viewPager.getAdapter() == null)
            return;

        int slideCount = viewPager.getAdapter().getCount();
        isFirstSlide = position == 0;
        isLastSlide = position == slideCount - 1;

        if (backButton != null) {
            backButton.setVisibility(isFirstSlide ? View.INVISIBLE : View.VISIBLE);
        }

        if (nextButton != null) {
            nextButton.setVisibility(isLastSlide ? View.INVISIBLE : View.VISIBLE);
        }
    }

    // Implement a custom page transformer for fade transitions
    private static class FadePageTransformer implements ViewPager.PageTransformer {
        private static final float MIN_ALPHA = 0.0f;
        private static final float MAX_ALPHA = 1.0f;

        @Override
        public void transformPage(@NonNull View page, float position) {
            if (position < -1) { // Page is way off-screen to the left
                page.setAlpha(MIN_ALPHA);
            } else if (position <= 1) { // Page is visible or entering
                // Calculate alpha based on position
                float alphaFactor = Math.max(MIN_ALPHA, 1 - Math.abs(position));
                page.setAlpha(alphaFactor);

                // Apply a slight scale effect
                float scaleFactor = Math.max(0.85f, 1 - Math.abs(position * 0.15f));
                page.setScaleX(scaleFactor);
                page.setScaleY(scaleFactor);
            } else { // Page is way off-screen to the right
                page.setAlpha(MIN_ALPHA);
            }
        }
    }

    /**
     * Sets up the language choose button for onboarding, using a Material dialog
     * for selection.
     * 
     * @param chooseButton The MaterialButton to setup.
     */
    private void setupOnboardingLanguageDialog(MaterialButton chooseButton) {
        SharedPreferencesManager sharedPreferencesManager = SharedPreferencesManager.getInstance(this);
        String[] languages = getResources().getStringArray(R.array.languages_array);
        String savedLanguageCode = sharedPreferencesManager.getLanguage();
        int selectedIndex = getLanguageIndex(savedLanguageCode);
        chooseButton.setText(languages[selectedIndex]);
        chooseButton.setOnClickListener(v -> {
            com.fadcam.ui.dialogkit.JoyDialogBuilder builder = com.fadcam.ui.faditor.StudioDialog.builder(this).kind(com.fadcam.ui.dialogkit.DialogKind.PICK);
            android.view.LayoutInflater inflater = android.view.LayoutInflater.from(this);
            android.view.View dialogView = inflater.inflate(R.layout.dialog_language_dark, null);
            android.widget.ListView listView = dialogView.findViewById(R.id.language_list);
            android.widget.TextView titleView = dialogView.findViewById(R.id.dialog_title);
            titleView.setText(R.string.setting_language_title);
            titleView.setTextColor(android.graphics.Color.WHITE);
            String[] languagesArr = getResources().getStringArray(R.array.languages_array);
            listView.setAdapter(new android.widget.ArrayAdapter<String>(this,
                    android.R.layout.simple_list_item_single_choice, languagesArr) {
                @Override
                public android.view.View getView(int position, android.view.View convertView,
                        android.view.ViewGroup parent) {
                    android.view.View view = super.getView(position, convertView, parent);
                    android.widget.TextView text1 = view.findViewById(android.R.id.text1);
                    if (text1 != null) {
                        text1.setTextColor(android.graphics.Color.WHITE);
                    }
                    return view;
                }
            });
            listView.setChoiceMode(android.widget.ListView.CHOICE_MODE_SINGLE);
            listView.setItemChecked(selectedIndex, true);
            final androidx.appcompat.app.AlertDialog[] dialogHolder = new androidx.appcompat.app.AlertDialog[1];
            listView.setOnItemClickListener((parent, view1, position, id) -> {
                String newLangCode = getLanguageCode(position);
                if (!newLangCode.equals(sharedPreferencesManager.getLanguage())) {
                    sharedPreferencesManager.sharedPreferences.edit()
                            .putString(com.fadcam.Constants.LANGUAGE_KEY, newLangCode).apply();
                    applyLanguage(newLangCode);
                }
                chooseButton.setText(languagesArr[position]);
                if (dialogHolder[0] != null)
                    dialogHolder[0].dismiss();
            });
            builder.setView(dialogView);
            builder.setNegativeButton(R.string.universal_cancel, (dialogInterface, i) -> dialogInterface.dismiss());
            androidx.appcompat.app.AlertDialog dialog = builder.create();
            dialogHolder[0] = dialog;
            dialog.show();
        });
    }

    /**
     * Helper to map language code to spinner index (must match SettingsFragment).
     */
    private int getLanguageIndex(String languageCode) {
        switch (languageCode) {
            case "en":
                return 0;
            case "zh":
                return 1;
            case "ar":
                return 2;
            case "fr":
                return 3;
            case "tr":
                return 4;
            case "ps":
                return 5;
            case "in":
                return 6;
            case "it":
                return 7;
            case "el":
                return 8; // Added for Greek
            case "de":
                return 9; // Added for German
            case "es":
                return 10; // Added for Spanish
            case "et":
                return 11; // Added for Estonian
            case "ru":
                return 12; // Added for Russian
            default:
                return 0;
        }
    }

    /**
     * Helper to map spinner index to language code (must match SettingsFragment).
     */
    private String getLanguageCode(int position) {
        switch (position) {
            case 0:
                return "en";
            case 1:
                return "zh";
            case 2:
                return "ar";
            case 3:
                return "fr";
            case 4:
                return "tr";
            case 5:
                return "ps";
            case 6:
                return "in";
            case 7:
                return "it";
            case 8:
                return "el"; // Added for Greek
            case 9:
                return "de"; // Added for German
            case 10:
                return "es"; // Added for Spanish
            case 11:
                return "et"; // Added for Estonian
            case 12:
                return "ru"; // Added for Russian
            default:
                return "en";
        }
    }

    /**
     * Applies the selected language immediately (same as MainActivity).
     */
    private void applyLanguage(String languageCode) {
        String currentLanguage = getResources().getConfiguration().locale.getLanguage();
        if (!languageCode.equals(currentLanguage)) {
            // Save current position before applying language change
            ViewPager viewPager = findViewById(com.github.appintro.R.id.view_pager);
            final int currentPosition = viewPager != null ? viewPager.getCurrentItem() : 0;

            // Apply locale change
            java.util.Locale locale = new java.util.Locale(languageCode);
            java.util.Locale.setDefault(locale);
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

            // IMPORTANT: SKIP RECREATE() WHICH IS CAUSING THE SLIDE ORDERING ISSUES
            // Instead manually update UI elements that need language change

            // Force immediate refresh of the current slide
            if (viewPager != null && viewPager.getAdapter() != null) {
                // Get current fragment and force invalidate its view
                Fragment currentFragment = ((androidx.fragment.app.FragmentPagerAdapter) viewPager.getAdapter())
                        .getItem(currentPosition);
                View fragmentView = currentFragment.getView();
                if (fragmentView != null) {
                    // Force the fragment view to detach and reattach
                    ViewGroup parent = (ViewGroup) fragmentView.getParent();
                    if (parent != null) {
                        int index = parent.indexOfChild(fragmentView);
                        parent.removeViewAt(index);
                        parent.addView(fragmentView, index);
                    }
                }
            }

            // Add a small delay to ensure all resources are reloaded with the new locale
            new Handler().postDelayed(() -> {
                // Force refresh the current slide first
                forceRefreshCurrentSlide();

                // Then update all slides
                updateViewsAfterLanguageChange();

                // Force a final layout update on the entire view hierarchy
                View rootView = findViewById(android.R.id.content);
                if (rootView != null) {
                    // Force immediate layout
                    rootView.requestLayout();
                    rootView.invalidate();

                    // Also force a redraw of the entire window
                    getWindow().getDecorView().requestLayout();
                    getWindow().getDecorView().invalidate();
                }
            }, 100); // Small delay to ensure locale change is processed

            // Force LTR layout for ViewPager and slide navigation
            if (viewPager != null) {
                viewPager.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);

                // For RTL languages like Arabic, apply additional safeguards
                if (android.text.TextUtils.getLayoutDirectionFromLocale(locale) == View.LAYOUT_DIRECTION_RTL) {
                    ViewGroup parent = (ViewGroup) viewPager.getParent();
                    if (parent != null) {
                        parent.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
                    }

                    // Manually force navigation controls to maintain LTR behavior
                    View backButton = findViewById(com.github.appintro.R.id.back);
                    View nextButton = findViewById(com.github.appintro.R.id.next);
                    if (backButton != null)
                        backButton.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
                    if (nextButton != null)
                        nextButton.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
                }

                // Restore position after locale change if needed
                if (viewPager.getCurrentItem() != currentPosition) {
                    viewPager.setCurrentItem(currentPosition, false);
                }
            }
        }
    }

    /**
     * Force refresh the current visible slide with a more aggressive approach
     */
    private void forceRefreshCurrentSlide() {
        ViewPager viewPager = findViewById(com.github.appintro.R.id.view_pager);
        if (viewPager == null || viewPager.getAdapter() == null)
            return;

        // Get current position and fragment
        int position = viewPager.getCurrentItem();

        try {
            // Get fragment from adapter
            Fragment currentFragment = ((androidx.fragment.app.FragmentPagerAdapter) viewPager.getAdapter())
                    .getItem(position);

            // Force detach and reattach the fragment view to trigger a full redraw
            View fragmentView = currentFragment.getView();
            if (fragmentView != null) {
                // Get all TextViews in the fragment and force text update
                updateAllTextViewsAggressively(fragmentView);

                // Type-specific refresh for our custom fragments
                if (currentFragment instanceof OnboardingHumanFragment) {
                    ((OnboardingHumanFragment) currentFragment).refreshLanguage();
                } else if (currentFragment instanceof OnboardingPermissionsFragment) {
                    ((OnboardingPermissionsFragment) currentFragment).refreshLanguage();
                }

                // Force layout
                fragmentView.invalidate();
                fragmentView.requestLayout();

                // Try to force a redraw by changing visibility momentarily
                fragmentView.setVisibility(View.INVISIBLE);
                fragmentView.postDelayed(() -> {
                    fragmentView.setVisibility(View.VISIBLE);
                    // After visibility change, force layout again
                    fragmentView.invalidate();
                    fragmentView.requestLayout();
                }, 10);
            }
        } catch (Exception e) {
            // Log error but continue
            FLog.e("OnboardingActivity", "Error refreshing current slide: " + e.getMessage());
        }
    }

    /**
     * More aggressive text view updating that forces locale reload
     */
    private void updateAllTextViewsAggressively(View view) {
        if (view instanceof TextView) {
            TextView textView = (TextView) view;
            CharSequence currentText = textView.getText();

            // Force text refresh by clearing and resetting
            textView.setText("");
            textView.setText(currentText);

            // If it has a resource ID, try to reload from resources
            if (textView.getId() != View.NO_ID) {
                try {
                    android.content.res.Resources resources = getResources();
                    String resourceName = resources.getResourceEntryName(textView.getId());
                    int resId = resources.getIdentifier(resourceName, "string", getPackageName());
                    if (resId != 0) {
                        textView.setText(resId); // Force reload from string resource
                    }
                } catch (Exception e) {
                    // Ignore and continue with current text
                }
            }

            // Force layout of textView
            textView.invalidate();
            textView.requestLayout();
        } else if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                updateAllTextViewsAggressively(group.getChildAt(i));
            }
        }
    }

    /**
     * Updates views after language change without recreating the activity
     */
    private void updateViewsAfterLanguageChange() {
        // Update any text views or labels that need translation
        // For most views, this isn't necessary since they'll use the updated resources
        // automatically

        // Update indicator dots (they sometimes need manual refresh)
        setIndicatorColor(
                ContextCompat.getColor(this, R.color.s_ink),
                ContextCompat.getColor(this, R.color.s_ink_faint));

        // Force refresh ALL fragments, not just the current one
        ViewPager viewPager = findViewById(com.github.appintro.R.id.view_pager);
        if (viewPager != null && viewPager.getAdapter() != null) {
            final int currentPosition = viewPager.getCurrentItem();
            final int totalSlides = viewPager.getAdapter().getCount();

            // First refresh visible fragments in ViewPager
            refreshVisibleFragments(viewPager);

            // Then force load and refresh all other fragments
            // This ensures all fragments are updated even if they're not yet visible
            for (int i = 0; i < totalSlides; i++) {
                if (i != currentPosition) { // We already refreshed the current one
                    try {
                        Fragment fragment = ((androidx.fragment.app.FragmentPagerAdapter) viewPager.getAdapter())
                                .getItem(i);

                        // Handle different fragment types
                        if (fragment instanceof OnboardingHumanFragment) {
                            ((OnboardingHumanFragment) fragment).refreshLanguage();
                        } else if (fragment instanceof OnboardingPermissionsFragment) {
                            // Find and update all text views within this fragment
                            ((OnboardingPermissionsFragment) fragment).refreshLanguage();
                        } else if (fragment instanceof AppIntroCustomLayoutFragment) {
                            // For custom layout fragments, we need to find and update all TextViews
                            View fragmentView = fragment.getView();
                            if (fragmentView != null) {
                                updateAllTextViewsInViewHierarchy(fragmentView);
                            }
                        }
                    } catch (Exception e) {
                        FLog.e("OnboardingActivity",
                                "Failed to refresh fragment at position " + i + ": " + e.getMessage());
                    }
                }
            }

            // Force layout refresh on main container
            ViewGroup containerView = findViewById(android.R.id.content);
            if (containerView != null) {
                containerView.invalidate();
                containerView.requestLayout();
            }
        }
    }

    /**
     * Refreshes fragments currently visible in the ViewPager
     */
    private void refreshVisibleFragments(ViewPager viewPager) {
        if (viewPager == null || viewPager.getAdapter() == null)
            return;

        // Get the current position
        int position = viewPager.getCurrentItem();

        // Get the currently visible fragment
        Fragment currentFragment = ((androidx.fragment.app.FragmentPagerAdapter) viewPager.getAdapter())
                .getItem(position);

        // Refresh the fragment based on its type
        if (currentFragment instanceof OnboardingHumanFragment) {
            ((OnboardingHumanFragment) currentFragment).refreshLanguage();
        } else if (currentFragment instanceof OnboardingPermissionsFragment) {
            ((OnboardingPermissionsFragment) currentFragment).refreshLanguage();
        } else if (currentFragment instanceof AppIntroCustomLayoutFragment) {
            // Force refresh all TextViews in custom layout fragments
            View view = currentFragment.getView();
            if (view != null) {
                updateAllTextViewsInViewHierarchy(view);
            }
        }
    }

    /**
     * Recursively finds and updates all TextViews in a view hierarchy
     */
    private void updateAllTextViewsInViewHierarchy(View view) {
        if (view instanceof TextView) {
            // For TextViews, we can force a refresh by setting the text to its current
            // value
            // This will cause Android to re-look up the string resource with the new locale
            TextView textView = (TextView) view;
            if (textView.getId() != View.NO_ID) {
                try {
                    // Try to get the original string resource ID and reset it
                    android.content.res.Resources resources = getResources();
                    String resourceName = resources.getResourceEntryName(textView.getId());
                    int resId = resources.getIdentifier(resourceName, "string", getPackageName());
                    if (resId != 0) {
                        textView.setText(resId);
                    }
                } catch (Exception e) {
                    // If we can't get the resource ID, just force reload the current text
                    CharSequence text = textView.getText();
                    textView.setText(text);
                }
            } else {
                // If there's no ID, just reset the current text
                CharSequence text = textView.getText();
                textView.setText(text);
            }
        } else if (view instanceof ViewGroup) {
            // Recursively process all children of ViewGroups
            ViewGroup viewGroup = (ViewGroup) view;
            for (int i = 0; i < viewGroup.getChildCount(); i++) {
                updateAllTextViewsInViewHierarchy(viewGroup.getChildAt(i));
            }
        }

        // Force a layout update on this view
        view.invalidate();
        view.requestLayout();
    }

    /**
     * This method is still overridden to handle any case where the done action
     * might be triggered,
     * even though we've hidden the done button and are using our custom Start
     * button.
     */
    @Override
    protected void onDonePressed(Fragment currentFragment) {
        super.onDonePressed(currentFragment);
        finishOnboarding();
    }

    public void finishOnboarding() {
        // Mark onboarding as completed
        SharedPreferencesManager sharedPreferencesManager = SharedPreferencesManager.getInstance(this);

        // Use commit() for immediate effect and make sure we're writing to the correct
        // key
        sharedPreferencesManager.sharedPreferences.edit()
                .putBoolean(com.fadcam.Constants.COMPLETED_ONBOARDING_KEY, true)
                .commit(); // Use commit() instead of apply() to ensure it's written immediately

        // Also directly call the setter method to be doubly sure
        sharedPreferencesManager.setShowOnboarding(false);

        // Log the change to verify it happened
        FLog.d("OnboardingActivity", "Onboarding marked as completed");

        // ── STRAIGHT INTO THE APP ────────────────────────────────────────────────
        // This used to open What's New, so the very first thing a brand-new user saw
        // after "LET ME IN" was a changelog: FadCam's, in FadCam red, announcing FadCam
        // Pro, FadRec and a free offer that expired in December 2025. Three sentences
        // after being told this is Joy Creator, they were handed the release notes of a
        // different product — and release notes for a version they have never run are not
        // news to them in any case. There is nothing to catch up on; catching up is the
        // entire purpose of that screen.
        //
        // It is not deleted — it stays reachable from the Home sidebar, where someone who
        // wants the release notes can go and read them.
        //
        // And it was never an update screen. isShowOnboarding() returns !completedOnboarding,
        // so MainActivity's branch to it — which needs showOnboarding AND completedOnboarding
        // at once — cannot be true. Nothing tracks the last version seen. This call was the
        // only thing that ever opened it automatically, and it opened it for the one person
        // with nothing to read.
        Intent intent = new Intent(this, com.fadcam.MainActivity.class);
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        // SHELL-37 (11-14): one continuous first run. When the folder is still to be chosen, the folder step opens
        // straight after the intro, above the app, so the lobby is never drawn in between (it used to flash before
        // the folder step slid over it). Back on the folder step still leaves the app, as it always has.
        Intent folder = com.fadcam.joyfolder.studio.JoyFolderSetupActivity.requiredIntent(this);
        if (folder != null) {
            startActivities(new Intent[]{intent, folder});
        } else {
            startActivity(intent);
        }
        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
        finish();
    }

    /**
     * Creates a continuous white shimmer effect on a TextView.
     * 
     * @param textView The TextView to apply the shimmer effect to.
     */
    private void startShimmerEffect(final TextView textView) {
        if (textView == null || !textView.isAttachedToWindow())
            return;

        // Make the text significantly darker to increase contrast with the shimmer
        final int originalTextColor = textView.getCurrentTextColor();
        // Darken the text color more for better shimmer contrast (0.5f makes it 50%
        // darker)
        int darkerTextColor = darkenColor(originalTextColor, 0.5f);
        textView.setTextColor(darkerTextColor);

        // Create a new ValueAnimator for the shimmer effect
        final ValueAnimator shimmerAnimator = ValueAnimator.ofFloat(0f, 2 * (float) Math.PI); // Full sine wave cycle
        shimmerAnimator.setDuration(4000); // Slower shimmer - 4 seconds per cycle
        shimmerAnimator.setRepeatCount(ValueAnimator.INFINITE);
        shimmerAnimator.setRepeatMode(ValueAnimator.RESTART);

        // Use a smoother interpolator for a more continuous shimmer
        shimmerAnimator.setInterpolator(new android.view.animation.LinearInterpolator());

        shimmerAnimator.addUpdateListener(animation -> {
            // Safety check - make sure the textView is still attached
            if (textView == null || !textView.isAttachedToWindow()) {
                animation.cancel();
                return;
            }

            float animatedValue = (float) animation.getAnimatedValue();

            // Create a shimmer effect using SpannableString
            String text = textView.getText().toString();
            if (text.isEmpty())
                return; // Skip if no text

            android.text.SpannableString spannableString = new android.text.SpannableString(text);

            // Create a very bright white for shimmer highlight - pure white
            int brightWhite = android.graphics.Color.argb(255, 255, 255, 255);

            // Use sine function for smooth, continuous shimmer position
            // This creates a wave-like effect that smoothly moves across the text
            // and naturally loops without visible jumps
            float shimmerCenter = (float) (Math.sin(animatedValue) + 1) / 2; // Convert sine (-1 to 1) to 0-1 range
            float shimmerWidth = 0.3f; // Wider shimmer for more visibility

            // Apply the shimmer to all characters
            for (int i = 0; i < text.length(); i++) {
                // Calculate character position as percentage of total width
                float charPosition = (float) i / text.length();

                // Calculate distance from the "shimmer center" - with wraparound handling
                // This creates a circular distance calculation for smoother loop transitions
                float distanceFromShimmer;
                if (Math.abs(charPosition - shimmerCenter) <= 0.5f) {
                    distanceFromShimmer = Math.abs(charPosition - shimmerCenter);
                } else {
                    distanceFromShimmer = 1.0f - Math.abs(charPosition - shimmerCenter);
                }

                // If the character is within the shimmer width, apply the effect
                if (distanceFromShimmer < shimmerWidth) {
                    // Calculate a brightness factor - closer to center = brighter
                    float brightnessFactor = 1.0f - (distanceFromShimmer / shimmerWidth);

                    // Apply a smooth curve to the brightness using sine for a more natural shimmer
                    brightnessFactor = (float) Math.sin(brightnessFactor * Math.PI / 2);

                    // Mix the darkened text color with white based on brightness factor
                    int shimmerColor = blendColors(darkerTextColor, brightWhite, brightnessFactor);

                    spannableString.setSpan(
                            new android.text.style.ForegroundColorSpan(shimmerColor),
                            i, i + 1,
                            android.text.Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
                }
                // Characters outside the shimmer width remain the darker text color
            }

            textView.setText(spannableString);
        });

        // Start the shimmer animation
        shimmerAnimator.start();

        // Store the animator in a tag to cancel it if needed
        textView.setTag(R.id.shimmer_animator_tag, shimmerAnimator);
    }

    /**
     * Darkens a color by the given factor.
     * Factor should be between 0 and 1, where 0 makes the color black and 1 keeps
     * it unchanged.
     */
    private int darkenColor(int color, float factor) {
        int a = android.graphics.Color.alpha(color);
        int r = Math.round(android.graphics.Color.red(color) * factor);
        int g = Math.round(android.graphics.Color.green(color) * factor);
        int b = Math.round(android.graphics.Color.blue(color) * factor);
        return android.graphics.Color.argb(a, r, g, b);
    }

    /**
     * Blends two colors based on the given ratio.
     * Ratio should be between 0 and 1, where 0 returns color1 and 1 returns color2.
     */
    private int blendColors(int color1, int color2, float ratio) {
        float inverseRatio = 1f - ratio;
        int r = Math
                .round(android.graphics.Color.red(color1) * inverseRatio + android.graphics.Color.red(color2) * ratio);
        int g = Math.round(
                android.graphics.Color.green(color1) * inverseRatio + android.graphics.Color.green(color2) * ratio);
        int b = Math.round(
                android.graphics.Color.blue(color1) * inverseRatio + android.graphics.Color.blue(color2) * ratio);
        return android.graphics.Color.rgb(r, g, b);
    }
}

class AlphaSpan extends android.text.style.CharacterStyle {
    private final float alpha;

    public AlphaSpan(float alpha) {
        this.alpha = Math.max(0f, Math.min(1f, alpha));
    }

    @Override
    public void updateDrawState(android.text.TextPaint tp) {
        int oldAlpha = tp.getAlpha();
        tp.setAlpha((int) (oldAlpha * alpha));
    }
}
