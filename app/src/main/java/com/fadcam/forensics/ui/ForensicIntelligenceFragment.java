package com.fadcam.forensics.ui;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;

import com.fadcam.R;
import com.fadcam.ui.OverlayNavUtil;
import com.fadcam.ui.picker.OptionItem;
import com.fadcam.ui.picker.PickerBottomSheetFragment;

import java.util.ArrayList;

/**
 * Detect's room, by the name the app opens it by. It shows the gallery the person chose ({@link DetectChoice}): the classic
 * one, which is this page as it always was, or our own wall ({@link DetectWallFragment}), which then fills it. The menu is
 * ours ({@link DetectMenu}) unless the classic pages are chosen; then it is the classic side menu.
 */
public class ForensicIntelligenceFragment extends Fragment implements DetectMenu.Room, DetectMenu.ClassicWall {
    private static final String TAG_WALL = "detect_wall";
    /** Our own wall fills this page; nothing of the classic gallery is made. */
    private boolean ownWall;
    /** This page lies over the rooms (opened from somewhere) and is not a room of its own: the wall then has a way back. */
    boolean overlay;

    private static final String RESULT_KEY = "lab_sidebar_result";
    private static final String RESULT_KEY_CLIP_STYLE = "lab_clip_style_picker";
    private static final String RESULT_KEY_TAPE_STYLE = "lab_tape_style_picker";
    private static final String TAG_GALLERY = "lab_gallery";
    private android.widget.TextView titleView;
    private android.view.View closeSelectionButton;
    private android.view.View menuButton;
    private android.view.View selectAllContainer;
    private android.widget.ImageView selectAllBg;
    private android.widget.ImageView selectAllCheck;
    private android.widget.TextView statCountView;
    private android.widget.TextView statSizeView;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        ownWall = DetectChoice.newWall(requireContext());
        overlay = DetectWallFragment.inOverlay(container);
        if (!ownWall) return inflater.inflate(R.layout.fragment_forensic_intelligence, container, false);
        android.widget.FrameLayout holder = new android.widget.FrameLayout(requireContext());
        holder.setId(R.id.detect_wall_holder);
        return holder;
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        leaveOnly(ownWall);
        if (ownWall) {
            if (getChildFragmentManager().findFragmentByTag(TAG_WALL) == null) {
                getChildFragmentManager().beginTransaction().replace(R.id.detect_wall_holder, new DetectWallFragment(), TAG_WALL).commitNowAllowingStateLoss();
            }
            return;
        }

        if (savedInstanceState == null || findGallery() == null) {
            showGallery();
        }

        titleView = view.findViewById(R.id.text_lab_title);
        closeSelectionButton = view.findViewById(R.id.button_lab_close_selection);
        menuButton = view.findViewById(R.id.button_lab_menu);
        selectAllContainer = view.findViewById(R.id.button_lab_select_all_container);
        selectAllBg = view.findViewById(R.id.button_lab_select_all_bg);
        selectAllCheck = view.findViewById(R.id.button_lab_select_all_check);
        statCountView = view.findViewById(R.id.text_lab_stat_count);
        statSizeView = view.findViewById(R.id.text_lab_stat_size);

        // The menu and close signs are 24 dp; a finger gets 48 dp round them, the drawing unchanged (ACC-1d).
        android.view.View header = view.findViewById(R.id.header_bar);
        if (header instanceof android.view.ViewGroup) {
            com.fadcam.ui.TouchDelegates.growTo((android.view.ViewGroup) header, 48,
                    closeSelectionButton, view.findViewById(R.id.lab_header_action_slot));
        }

        if (menuButton != null) {
            menuButton.setOnClickListener(v -> {
                if (DetectChoice.classicPages(requireContext())) {
                    LabSidebarFragment sidebar = LabSidebarFragment.newInstance(RESULT_KEY);
                    sidebar.show(getChildFragmentManager(), "LabSidebar");
                } else if (getChildFragmentManager().findFragmentByTag("DetectMenu") == null) {
                    new DetectMenu().show(getChildFragmentManager(), "DetectMenu");
                }
            });
        }
        if (closeSelectionButton != null) {
            closeSelectionButton.setOnClickListener(v -> {
                ForensicsGalleryFragment gallery = findGallery();
                if (gallery != null) {
                    gallery.clearSelectionFromHost();
                }
            });
        }
        if (selectAllContainer != null) {
            selectAllContainer.setOnClickListener(v -> {
                ForensicsGalleryFragment gallery = findGallery();
                if (gallery != null) {
                    gallery.toggleSelectAllFromHost();
                }
            });
        }

        getChildFragmentManager().setFragmentResultListener(RESULT_KEY, getViewLifecycleOwner(), (key, bundle) -> {
            String action = bundle.getString("action", "");
            switch (action) {
                case "open_export":
                    OverlayNavUtil.show(requireActivity(), new ForensicsExportCenterFragment(), "forensics_export");
                    break;
                case "open_info":
                    ForensicsGalleryFragment gallery = findGallery();
                    if (gallery != null) {
                        gallery.showInfoBottomPicker();
                    }
                    break;
                case "open_insights":
                    OverlayNavUtil.show(requireActivity(), new ForensicsInsightsFragment(), "forensics_insights");
                    break;
                case "open_clip_style":
                    showClipStylePicker();
                    break;
                case "open_tape_style":
                    showTapeStylePicker();
                    break;
                case "hide_thumbnails_toggled":
                    ForensicsGalleryFragment galleryHide = findGallery();
                    if (galleryHide != null) {
                        galleryHide.refreshHideThumbnails(bundle.getBoolean("checked", false));
                    }
                    break;
                case "pinboard_toggled":
                    ForensicsGalleryFragment galleryBoard = findGallery();
                    if (galleryBoard != null) {
                        galleryBoard.refreshPinboard(bundle.getBoolean("checked", false));
                    }
                    break;
                default:
                    break;
            }
        });
    }

    private void showGallery() {
        ForensicsGalleryFragment gallery = ForensicsGalleryFragment.newEmbeddedInstance();
        gallery.setHostSelectionUi(new ForensicsGalleryFragment.HostSelectionUi() {
            @Override
            public void onSelectionStateChanged(boolean active, int selectedCount, boolean allSelected) {
                requireActivity().runOnUiThread(() -> updateHeaderForSelection(active, selectedCount, allSelected));
            }

            @Override
            public void onSummaryChanged(int totalCount, long totalBytes) {
                requireActivity().runOnUiThread(() -> {
                    if (statCountView != null) statCountView.setText(String.valueOf(totalCount));
                    if (statSizeView != null) {
                        statSizeView.setText(android.text.format.Formatter.formatShortFileSize(requireContext(), Math.max(0L, totalBytes)));
                    }
                });
            }
        });
        getChildFragmentManager().popBackStackImmediate(null, FragmentManager.POP_BACK_STACK_INCLUSIVE);
        getChildFragmentManager().beginTransaction()
                .replace(R.id.forensics_content_container, gallery, TAG_GALLERY)
                .commitAllowingStateLoss();
        updateHeaderForSelection(false, 0, false);
    }

    @Nullable
    private ForensicsGalleryFragment findGallery() {
        androidx.fragment.app.Fragment fragment = getChildFragmentManager().findFragmentByTag(TAG_GALLERY);
        if (fragment instanceof ForensicsGalleryFragment) {
            return (ForensicsGalleryFragment) fragment;
        }
        return null;
    }

    private void updateHeaderForSelection(boolean active, int selectedCount, boolean allSelected) {
        if (titleView != null) {
            if (active) {
                titleView.setText(selectedCount > 0
                        ? getResources().getQuantityString(R.plurals.forensics_gallery_selected_count_plural, selectedCount, selectedCount)
                        : getString(R.string.records_batch_select_items_first));
            } else {
                titleView.setText(R.string.forensic_intelligence_title);
            }
        }
        if (menuButton != null) {
            menuButton.setVisibility(active ? View.GONE : View.VISIBLE);
        }
        if (closeSelectionButton != null) {
            closeSelectionButton.setVisibility(active ? View.VISIBLE : View.GONE);
        }
        if (selectAllContainer != null) {
            selectAllContainer.setVisibility(active ? View.VISIBLE : View.GONE);
        }
        if (selectAllBg != null) {
            selectAllBg.setVisibility(active ? View.VISIBLE : View.INVISIBLE);
        }
        if (selectAllCheck != null) {
            selectAllCheck.setVisibility(active && allSelected ? View.VISIBLE : View.INVISIBLE);
            if (active && allSelected) {
                try {
                    android.graphics.drawable.Drawable d = selectAllCheck.getDrawable();
                    if (d instanceof androidx.vectordrawable.graphics.drawable.AnimatedVectorDrawableCompat) {
                        ((androidx.vectordrawable.graphics.drawable.AnimatedVectorDrawableCompat) d).start();
                    }
                } catch (Throwable ignored) {
                }
            }
        }
    }

    private void showClipStylePicker() {
        ForensicsGalleryFragment gallery = findGallery();
        if (gallery == null) return;
        ArrayList<OptionItem> items = new ArrayList<>();
        items.add(new OptionItem(ForensicsGalleryAdapter.CLIP_STYLE_BLACK, getString(R.string.forensics_clip_black), null, null, R.drawable.binder_clip_glossy_black_asset));
        items.add(new OptionItem(ForensicsGalleryAdapter.CLIP_STYLE_RED, getString(R.string.forensics_clip_red), null, null, R.drawable.binder_clip_red_asset));
        PickerBottomSheetFragment sheet = PickerBottomSheetFragment.newInstanceGradient(
                getString(R.string.forensics_clip_style_title),
                items,
                gallery.getClipStyle(),
                RESULT_KEY_CLIP_STYLE,
                getString(R.string.forensics_clip_style_helper),
                true
        );
        getChildFragmentManager().setFragmentResultListener(RESULT_KEY_CLIP_STYLE, getViewLifecycleOwner(), (key, bundle) -> {
            String selected = bundle.getString(PickerBottomSheetFragment.BUNDLE_SELECTED_ID, ForensicsGalleryAdapter.CLIP_STYLE_BLACK);
            ForensicsGalleryFragment g = findGallery();
            if (g != null) g.applyClipStyleFromHost(selected);
        });
        sheet.show(getChildFragmentManager(), RESULT_KEY_CLIP_STYLE + "_sheet");
    }

    private void showTapeStylePicker() {
        ForensicsGalleryFragment gallery = findGallery();
        if (gallery == null) return;
        ArrayList<OptionItem> items = new ArrayList<>();
        items.add(new OptionItem(ForensicsGalleryAdapter.TAPE_STYLE_TORN, getString(R.string.forensics_tape_torn), null, null, R.drawable.forensics_index_tape));
        items.add(new OptionItem(ForensicsGalleryAdapter.TAPE_STYLE_CLASSIC, getString(R.string.forensics_tape_classic), null, null, R.drawable.forensics_index_tape_alt));
        PickerBottomSheetFragment sheet = PickerBottomSheetFragment.newInstanceGradient(
                getString(R.string.forensics_tape_style_title),
                items,
                gallery.getTapeStyle(),
                RESULT_KEY_TAPE_STYLE,
                getString(R.string.forensics_tape_style_helper),
                true
        );
        getChildFragmentManager().setFragmentResultListener(RESULT_KEY_TAPE_STYLE, getViewLifecycleOwner(), (key, bundle) -> {
            String selected = bundle.getString(PickerBottomSheetFragment.BUNDLE_SELECTED_ID, ForensicsGalleryAdapter.TAPE_STYLE_TORN);
            ForensicsGalleryFragment g = findGallery();
            if (g != null) g.applyTapeStyleFromHost(selected);
        });
        sheet.show(getChildFragmentManager(), RESULT_KEY_TAPE_STYLE + "_sheet");
    }

    // ---- which gallery, and what our own menu asks of the classic one

    /** What belongs to the other gallery is taken away before this one's views are made: its place is not on this page. */
    private void leaveOnly(boolean wall) {
        androidx.fragment.app.FragmentTransaction t = null;
        for (Fragment f : getChildFragmentManager().getFragments()) {
            if (f instanceof DetectWallFragment == wall) continue;
            if (t == null) t = getChildFragmentManager().beginTransaction();
            t.remove(f);
        }
        if (t != null) t.commitNowAllowingStateLoss();
    }

    @Override public void openActivity() {
        OverlayNavUtil.show(requireActivity(), DetectChoice.activity(requireContext()), "forensics_insights");
    }

    @Override public void openExport() {
        OverlayNavUtil.show(requireActivity(), DetectChoice.export(requireContext()), "forensics_export");
    }

    /** The classic gallery has no look of ours: the menu asks it as a {@link DetectMenu.ClassicWall}. */
    @Nullable @Override public WallLook look() {
        return null;
    }

    @Override public void lookChanged() {}

    /** The other gallery was chosen: this page is made again and shows it. */
    @Override public void wallChosen() {
        View page = getView();
        if (page == null) return;
        page.post(() -> {                                           // after the menu that asked has closed
            if (!isAdded() || getParentFragmentManager().isStateSaved()) return;
            FragmentManager fm = getParentFragmentManager();
            fm.beginTransaction().detach(this).commit();
            fm.beginTransaction().attach(this).commit();
        });
    }

    @Override public boolean pinboard() {
        return com.fadcam.SharedPreferencesManager.getInstance(requireContext()).sharedPreferences.getBoolean(ForensicsGalleryAdapter.PREF_PINBOARD, false);
    }

    @Override public void pinboard(boolean on) {
        com.fadcam.SharedPreferencesManager.getInstance(requireContext()).sharedPreferences.edit().putBoolean(ForensicsGalleryAdapter.PREF_PINBOARD, on).apply();
        ForensicsGalleryFragment gallery = findGallery();
        if (gallery != null) gallery.refreshPinboard(on);
    }

    @Override public boolean covered() {
        return com.fadcam.SharedPreferencesManager.getInstance(requireContext()).isLabHideThumbnailsEnabled();
    }

    @Override public void covered(boolean on) {
        com.fadcam.SharedPreferencesManager.getInstance(requireContext()).setLabHideThumbnailsEnabled(on);
        ForensicsGalleryFragment gallery = findGallery();
        if (gallery != null) gallery.refreshHideThumbnails(on);
    }

    @Override public void chooseClip() {
        showClipStylePicker();
    }

    @Override public void chooseTape() {
        showTapeStylePicker();
    }
}