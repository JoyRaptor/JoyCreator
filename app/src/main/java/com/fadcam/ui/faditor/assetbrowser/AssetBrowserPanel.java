package com.fadcam.ui.faditor.assetbrowser;


import com.fadcam.ui.dialogkit.JoyToast;
import com.fadcam.ui.faditor.StudioDialog;

import com.fadcam.ui.faditor.SheetKit;
import com.fadcam.ui.faditor.Studio;
import com.fadcam.ui.type.Type;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.res.ResourcesCompat;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.fadcam.FLog;
import com.fadcam.R;
import com.fadcam.ui.faditor.model.FaditorProject;

import java.util.ArrayList;
import java.util.List;
import com.fadcam.ui.dialogkit.DialogKind;

/**
 * Semi-transparent dropdown panel that shows media assets from the pinned directory.
 *
 * <p>Drops down from the top of the screen (where the pin icon is), covering
 * most of the video preview area but NOT the timeline or bottom controls.
 * The background is semi-transparent (~88% opacity) so the user can still
 * see and scrub the video behind it.</p>
 *
 * <p><b>Layout structure:</b></p>
 * <pre>
 * ┌─────────────────────────────────────────────┐
 * │ [📁] [/path/to/folder ←→] [filter] [🗑]     │ ← header bar
 * ├─────────────────────────────────────────────┤
 * │  [thumb] [thumb] [thumb] [thumb]            │
 * │  [thumb] [thumb] [thumb] [thumb]            │ ← grid
 * │  [thumb] [thumb] [thumb] [thumb]            │
 * └─────────────────────────────────────────────┘
 * </pre>
 *
 * <p><b>For future AI developers:</b> When implementing drag-to-timeline,
 * the panel's RecyclerView items will dispatch long-press events that the
 * activity's drag system picks up. The panel itself stays open during drag
 * so the user can see where they started. The panel is added to the
 * activity's root content view (android.R.id.content) as an overlay.</p>
 */
public class AssetBrowserPanel extends FrameLayout {

    private static final String TAG = "AssetBrowserPanel";

    /** Panel height as fraction of screen height. */
    private float panelHeightRatio = 0.55f;

    @NonNull
    private final Activity activity;
    @Nullable
    private FaditorProject project;
    @Nullable
    private Callback callback;

    // Header views
    private TextView pathText;
    private HorizontalScrollView pathScroll;
    private TextView btnChangeDir;
    private TextView btnPrevDir;
    private TextView btnNextDir;
    private TextView btnFilter;
    private TextView btnTrash;
    /** "Move files no project uses to Trash": only in the no-project-uses filter, in the Joy Creator folder. */
    private TextView btnTidy;
    /** W1-P024: pin the folder being shown; and the row of pinned folders under the header. */
    private TextView btnPinDir;
    private HorizontalScrollView pinnedScroll;
    private LinearLayout pinnedRow;

    // Content
    private RecyclerView recyclerView;
    private AssetBrowserAdapter adapter;
    private ProgressBar loadingBar;
    private TextView emptyText;

    // State
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final List<AssetItem> allItems = new ArrayList<>();
    private final List<String> dirHistory = new ArrayList<>();
    private int historyIndex = -1;
    private FilterMode filterMode = FilterMode.ALL;

    private enum FilterMode {
        ALL, USED, UNUSED,
        /** Not used by any project at all: what's safe to tidy away. */
        NOWHERE
    }

    /** Files any project uses ({@link com.fadcam.joyfolder.studio.StudioMirror#usageKey} keys); null until loaded. */
    @Nullable
    private java.util.Set<String> usedAnywhere;

    // Animation
    private boolean isExpanded = false;


    public AssetBrowserPanel(@NonNull Context context) {
        super(context);
        this.activity = (Activity) context;
        init();
    }

    public interface Callback {
        void onAssetSelected(@NonNull AssetItem item);
        void onAssetDragStarted(@NonNull AssetItem item, @NonNull View sourceView, float localX, float localY);
        void onAssetInserted(@NonNull AssetItem item, int timelineIndex);
        void onChangeDirectoryRequested();
        void onNavigateDirectory(@NonNull String treeUriStr);
        void onRenameAsset(@NonNull AssetItem item, @NonNull String newName);
        void onDeleteFromHistory(@NonNull String treeUriStr);
        void onPanelCollapsed();
    }

    public void setCallback(@Nullable Callback callback) {
        this.callback = callback;
    }

    public void setProject(@Nullable FaditorProject project) {
        this.project = project;
        if (project != null) {
            dirHistory.clear();
            dirHistory.addAll(project.getAssetDirHistory());
            // Set current index to the pinned dir
            String current = project.getPinnedAssetDir();
            if (current != null) {
                historyIndex = dirHistory.indexOf(current);
                if (historyIndex < 0) {
                    dirHistory.add(current);
                    historyIndex = dirHistory.size() - 1;
                }
            }
        }
        updateNavButtons();
        loadAssets();
    }

    private void init() {
        setLayoutParams(new LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));

        // Semi-transparent scrim background
        setBackgroundColor(Studio.alpha(Studio.GROUND, 0)); // Start transparent, animate in

        float density = getResources().getDisplayMetrics().density;

        // Main container panel
        LinearLayout panel = new LinearLayout(getContext());
        panel.setOrientation(LinearLayout.VERTICAL);
        // ~88% over the video, so everything on it uses the DRAWER ink ramp.
        panel.setBackgroundColor(Studio.alpha(Studio.SURFACE, 0xE1));
        LayoutParams panelLp = new LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        panelLp.gravity = Gravity.TOP;
        panel.setLayoutParams(panelLp);

        // ── Header bar ──────────────────────────────────────────
        LinearLayout header = new LinearLayout(getContext());
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(
                (int)(8 * density), (int)(6 * density),
                (int)(8 * density), (int)(6 * density));
        header.setBackgroundColor(Studio.RAISED);

        // Folder/pin icon
        TextView folderIcon = new TextView(getContext());
        folderIcon.setTypeface(ResourcesCompat.getFont(getContext(), R.font.materialicons));
        folderIcon.setText("keyboard_arrow_up");
        // It closes the browser (collapse()), so it says so — it used to announce "Unpin folder".
        SheetKit.label(folderIcon, getContext().getString(R.string.lane_d_asset_close));
        folderIcon.setTextColor(Studio.DRAWER_DIM);
        folderIcon.setTextSize(18);
        folderIcon.setGravity(Gravity.CENTER);
        folderIcon.setOnClickListener(v -> collapse());
        folderIcon.setLayoutParams(new LinearLayout.LayoutParams(
                (int)(32 * density), (int)(32 * density)));
        folderIcon.setBackgroundResource(borderless());
        SheetKit.press(folderIcon);

        // Path display (horizontally scrollable)
        pathScroll = new HorizontalScrollView(getContext());
        pathScroll.setHorizontalScrollBarEnabled(false);
        pathScroll.setLayoutParams(new LinearLayout.LayoutParams(
                0, (int)(28 * density), 1f));

        pathText = new TextView(getContext());
        pathText.setTextColor(Studio.DRAWER_LABEL);
        pathText.setTextSize(11);
        Type.mono(pathText, Type.REGULAR);
        pathText.setSingleLine(true);
        pathText.setPadding((int)(4 * density), 0, (int)(4 * density), 0);
        pathText.setGravity(Gravity.CENTER_VERTICAL);
        pathScroll.addView(pathText);

        // Previous dir button (<)
        btnPrevDir = createIconButton("chevron_left", Studio.DRAWER_DIM, 28,
                R.string.lane_d_asset_prev);
        btnPrevDir.setOnClickListener(v -> navigateDir(-1));

        // Next dir button (>)
        btnNextDir = createIconButton("chevron_right", Studio.DRAWER_DIM, 28,
                R.string.lane_d_asset_next);
        btnNextDir.setOnClickListener(v -> navigateDir(1));

        // Change directory button
        // The header's one action — pick a folder — keeps GO; the rest recede.
        btnChangeDir = createIconButton("folder_open", Studio.GO, 30,
                R.string.faditor_asset_browser_change_dir);
        btnChangeDir.setOnClickListener(v -> {
            if (callback != null) callback.onChangeDirectoryRequested();
        });

        // Filter toggle button
        btnFilter = createIconButton("filter_list", Studio.DRAWER_DIM, 28,
                R.string.lane_d_asset_filter);
        btnFilter.setOnClickListener(v -> cycleFilter());

        // Trash button
        // Removing a folder from history is not "go": it recedes, and the dialog guards it.
        btnTrash = createIconButton("playlist_remove", Studio.DRAWER_DIM, 28,
                R.string.lane_d_asset_forget);
        btnTrash.setOnClickListener(v -> confirmDeleteFromHistory());

        btnTidy = createIconButton("delete_sweep", Studio.CAREFUL, 28, R.string.lane_d_asset_filter);
        SheetKit.label(btnTidy, "Move files no project uses to Trash");
        btnTidy.setOnClickListener(v -> offerTidy());
        btnTidy.setVisibility(GONE);

        // W1-P024: pin the folder being shown (a star: its chip then sits under the header).
        btnPinDir = createIconButton("star_border", Studio.DRAWER_DIM, 28, R.string.asset_browser_pin_folder);
        btnPinDir.setOnClickListener(v -> togglePinCurrentDir());

        header.addView(folderIcon);
        header.addView(pathScroll);
        header.addView(btnPinDir);
        header.addView(btnPrevDir);
        header.addView(btnNextDir);
        header.addView(btnChangeDir);
        header.addView(btnFilter);
        header.addView(btnTidy);
        header.addView(btnTrash);
        panel.addView(header);

        // W1-P024: the pinned folders, one chip each; hidden when there are none.
        pinnedScroll = new HorizontalScrollView(getContext());
        pinnedScroll.setHorizontalScrollBarEnabled(false);
        pinnedScroll.setBackgroundColor(Studio.RAISED);
        pinnedRow = new LinearLayout(getContext());
        pinnedRow.setOrientation(LinearLayout.HORIZONTAL);
        pinnedRow.setGravity(Gravity.CENTER_VERTICAL);
        pinnedRow.setPadding((int)(8 * density), 0, (int)(8 * density), 0);
        pinnedScroll.addView(pinnedRow);
        pinnedScroll.setVisibility(GONE);
        panel.addView(pinnedScroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // Divider
        View divider = new View(getContext());
        divider.setBackgroundColor(Studio.LINE);
        divider.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 1));
        panel.addView(divider);

        // ── Loading bar ─────────────────────────────────────────
        loadingBar = new ProgressBar(getContext(), null, android.R.attr.progressBarStyleHorizontal);
        loadingBar.setIndeterminate(true);
        loadingBar.setVisibility(View.GONE);
        loadingBar.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, (int)(3 * density)));
        panel.addView(loadingBar);

        // ── Empty text ──────────────────────────────────────────
        emptyText = new TextView(getContext());
        emptyText.setTextColor(Studio.DRAWER_DIM);
        emptyText.setTextSize(14);
        emptyText.setGravity(Gravity.CENTER);
        emptyText.setPadding(0, (int)(32 * density), 0, (int)(32 * density));
        emptyText.setVisibility(View.GONE);
        panel.addView(emptyText);

        // ── RecyclerView grid ───────────────────────────────────
        recyclerView = new RecyclerView(getContext());
        int spanCount = 4; // 4 columns on phone
        GridLayoutManager glm = new GridLayoutManager(getContext(), spanCount);
        recyclerView.setLayoutManager(glm);
        recyclerView.setPadding(
                (int)(6 * density), (int)(6 * density),
                (int)(6 * density), (int)(6 * density));
        recyclerView.setClipToPadding(false);

        adapter = new AssetBrowserAdapter();
        adapter.setCallback(new AssetBrowserAdapter.Callback() {
            @Override
            public void onItemTapped(@NonNull AssetItem item) {
                if (callback != null) {
                    callback.onAssetSelected(item);
                }
            }

            @Override
            public void onItemDragStarted(@NonNull AssetItem item, @NonNull View sourceView,
                                          float localX, float localY) {
                if (callback != null) {
                    callback.onAssetDragStarted(item, sourceView, localX, localY);
                }
            }

            @Override
            public void onItemRenameRequested(@NonNull AssetItem item) {
                showRenameDialog(item);
            }

            @Override
            public void onItemPinToggled(@NonNull AssetItem item) {
                AssetPins.toggleFile(getContext(), item.uri.toString());
                showFiltered();
            }
        });
        recyclerView.setAdapter(adapter);
        panel.addView(recyclerView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                (int)(getResources().getDisplayMetrics().heightPixels * panelHeightRatio)));

        // Grab handle for resizing
        View grabHandle = new View(getContext());
        grabHandle.setBackgroundColor(Studio.OFF);
        SheetKit.label(grabHandle, getContext().getString(R.string.lane_d_asset_resize));
        LinearLayout.LayoutParams grabLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, (int)(24 * density));
        panel.addView(grabHandle, grabLp);

        // Inner grip line
        View gripLine = new View(getContext());
        // Record 06 .dgrab: white 30%, 38 x 3.5.
        android.graphics.drawable.GradientDrawable grip =
                new android.graphics.drawable.GradientDrawable();
        grip.setColor(Studio.alpha(Studio.DRAWER_INK, 0x4D));
        grip.setCornerRadius(2 * density);
        gripLine.setBackground(grip);
        FrameLayout gripContainer = new FrameLayout(getContext());
        gripContainer.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, (int)(4 * density)));
        gripContainer.setBackgroundColor(Color.TRANSPARENT);
        FrameLayout.LayoutParams gripLp2 = new FrameLayout.LayoutParams(
                (int)(38 * density), Math.max(1, Math.round(3.5f * density)));
        gripLp2.gravity = Gravity.CENTER;
        gripLine.setLayoutParams(gripLp2);
        gripContainer.addView(gripLine);
        panel.addView(gripContainer);

        grabHandle.setOnTouchListener(new View.OnTouchListener() {
            private float startY;
            private float startRatio;

            @Override
            public boolean onTouch(View v, MotionEvent event) {
                switch (event.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        startY = event.getRawY();
                        startRatio = panelHeightRatio;
                        grabHandle.setBackgroundColor(Studio.ARMED);   // held
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        float deltaY = startY - event.getRawY();
                        float deltaRatio = deltaY / getResources().getDisplayMetrics().heightPixels;
                        panelHeightRatio = Math.max(0.2f, Math.min(0.8f, startRatio + deltaRatio));
                        updatePanelHeight();
                        return true;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        grabHandle.setBackgroundColor(Studio.OFF);
                        return true;
                }
                return false;
            }
        });

        // ── Close-on-tap-outside scrim ──────────────────────────
        // Tapping the scrim area (below the panel) collapses the panel
        setOnClickListener(v -> collapse());

        // Panel should not trigger scrim close when tapped
        panel.setTooltipText(panel.getContext().getString(com.fadcam.R.string.hover_sweep_assetbrowserpanel_panel));
        panel.setOnClickListener(v -> { /* consume */ });

        addView(panel);

        updatePanelHeight();

    }

    @NonNull
    private TextView createIconButton(@NonNull String icon, int color, int sizeDp, int whatRes) {
        TextView tv = new TextView(getContext());
        tv.setTypeface(ResourcesCompat.getFont(getContext(), R.font.materialicons));
        tv.setText(icon);
        tv.setTextColor(color);
        SheetKit.label(tv, getContext().getString(whatRes));
        SheetKit.press(tv);
        tv.setTextSize(sizeDp * 0.7f);
        tv.setGravity(Gravity.CENTER);
        float d = getResources().getDisplayMetrics().density;
        tv.setLayoutParams(new LinearLayout.LayoutParams(
                (int)(sizeDp * d), (int)(32 * d)));
        tv.setBackground(null);
        TypedValue outValue = new TypedValue();
        if (getContext().getTheme().resolveAttribute(
                android.R.attr.selectableItemBackgroundBorderless, outValue, true)) {
            tv.setBackgroundResource(outValue.resourceId);
        } else {
            tv.setBackgroundColor(Color.TRANSPARENT);
        }
        return tv;
    }

    private int borderless() {
        TypedValue outValue = new TypedValue();
        getContext().getTheme().resolveAttribute(
                android.R.attr.selectableItemBackgroundBorderless, outValue, true);
        return outValue.resourceId;
    }

    // ── Public API ──────────────────────────────────────────────

    /** Animate the panel down into view. */
    public void expand() {
        if (isExpanded) return;
        isExpanded = true;
        setVisibility(VISIBLE);
        // Animate scrim alpha
        ValueAnimator scrimAnim = ValueAnimator.ofInt(0, 120);
        scrimAnim.addUpdateListener(a -> {
            int alpha = (int) a.getAnimatedValue();
            setBackgroundColor(Studio.alpha(Studio.GROUND, alpha));
        });
        scrimAnim.setDuration(200);
        scrimAnim.start();

        // Slide panel from -height to 0
        final View panel = getChildAt(0);
        panel.setTranslationY(-getResources().getDisplayMetrics().heightPixels);
        panel.animate()
                .translationY(0)
                .setDuration(250)
                .setInterpolator(new android.view.animation.DecelerateInterpolator())
                .start();
    }

    /** Animate the panel up out of view and remove from parent. */
    public void collapse() {
        if (!isExpanded) {
            if (getParent() instanceof ViewGroup) {
                ((ViewGroup) getParent()).removeView(this);
            }
            return;
        }
        isExpanded = false;

        final View panel = getChildAt(0);
        panel.animate()
                .translationY(-getResources().getDisplayMetrics().heightPixels)
                .setDuration(200)
                .setInterpolator(new android.view.animation.AccelerateInterpolator())
                .withEndAction(() -> {
                    if (getParent() instanceof ViewGroup) {
                        ((ViewGroup) getParent()).removeView(AssetBrowserPanel.this);
                    }
                    setVisibility(GONE);
                    if (callback != null) callback.onPanelCollapsed();
                })
                .start();

        // Fade scrim
        ValueAnimator scrimAnim = ValueAnimator.ofInt(120, 0);
        scrimAnim.addUpdateListener(a -> {
            int alpha = (int) a.getAnimatedValue();
            setBackgroundColor(Studio.alpha(Studio.GROUND, alpha));
        });
        scrimAnim.setDuration(200);
        scrimAnim.start();
    }

    /** Called when a directory has been pinned via the SAF picker. */
    public void onDirectoryPinned(@NonNull Uri treeUri) {
        if (project != null) {
            setProject(project); // reload history from project
        }
    }

    public void onDirectoryRemovedFromHistory(@Nullable String treeUriStr) {
        dirHistory.clear();
        if (project != null) {
            dirHistory.addAll(project.getAssetDirHistory());
        }
        if (treeUriStr != null) {
            while (dirHistory.remove(treeUriStr)) { }
        }
        if (project != null && project.getPinnedAssetDir() != null) {
            String current = project.getPinnedAssetDir();
            historyIndex = dirHistory.indexOf(current);
            if (historyIndex < 0) {
                dirHistory.add(current);
                historyIndex = dirHistory.size() - 1;
            }
        } else {
            historyIndex = -1;
        }
        updateNavButtons();
        loadAssets();
    }

    /** Refresh the asset list (e.g. after rename or directory change). */
    public void refresh() {
        loadAssets();
    }

    public void highlightAsset(@Nullable AssetItem item) {
        adapter.setHighlightedItem(item);
    }

    // ── Internal ────────────────────────────────────────────────

    private void loadAssets() {
        refreshPins();
        if (project == null || project.getPinnedAssetDir() == null) {
            updatePathDisplay("");
            emptyText.setText(R.string.faditor_asset_browser_no_dir);
            emptyText.setVisibility(VISIBLE);
            recyclerView.setVisibility(GONE);
            return;
        }

        String dir = project.getPinnedAssetDir();
        updatePathDisplay(AssetScanner.getDisplayPath(dir));
        loadingBar.setVisibility(VISIBLE);
        emptyText.setVisibility(GONE);
        recyclerView.setVisibility(GONE);

        // Scan on background thread
        new Thread(() -> {
            AssetScanner scanner = new AssetScanner(getContext());
            List<AssetItem> items = scanner.scan(dir, project.getTimeline());
            java.util.Set<String> used = filterMode == FilterMode.NOWHERE
                    ? com.fadcam.joyfolder.studio.StudioMirror.usedByAnyProject(getContext()) : null;
            mainHandler.post(() -> {
                allItems.clear();
                allItems.addAll(items);
                if (used != null) usedAnywhere = used;
                loadingBar.setVisibility(GONE);
                showFiltered();
            });
        }, "AssetScanner").start();
    }

    private void updatePathDisplay(@NonNull String path) {
        pathText.setText(path.isEmpty() ? getContext().getString(R.string.faditor_asset_browser_no_dir) : path);
        // Scroll to end so the current path is visible
        pathScroll.post(() -> pathScroll.fullScroll(HorizontalScrollView.FOCUS_RIGHT));
    }

    private void updateNavButtons() {
        boolean hasPrev = historyIndex > 0;
        boolean hasNext = historyIndex >= 0 && historyIndex < dirHistory.size() - 1;
        btnPrevDir.setAlpha(hasPrev ? 1f : 0.3f);
        btnPrevDir.setEnabled(hasPrev);
        btnNextDir.setAlpha(hasNext ? 1f : 0.3f);
        btnNextDir.setEnabled(hasNext);
    }

    private void navigateDir(int direction) {
        if (historyIndex < 0) return;
        int newIndex = historyIndex + direction;
        if (newIndex < 0 || newIndex >= dirHistory.size()) return;
        historyIndex = newIndex;
        String newDir = dirHistory.get(newIndex);
        if (project != null) {
            project.setPinnedAssetDir(newDir);
        }
        if (callback != null) {
            callback.onNavigateDirectory(newDir);
        }
        updateNavButtons();
        loadAssets();
    }

    private void cycleFilter() {
        filterMode = FilterMode.values()[(filterMode.ordinal() + 1) % FilterMode.values().length];
        switch (filterMode) {
            case ALL:
                btnFilter.setText("filter_list");
                btnFilter.setTextColor(Studio.DRAWER_DIM);
                break;
            case USED:
                btnFilter.setText("check_circle");
                btnFilter.setTextColor(Studio.GO);   // matches the adapter's "in use" check
                break;
            case UNUSED:
                btnFilter.setText("radio_button_unchecked");
                btnFilter.setTextColor(Studio.CAREFUL);
                break;
            case NOWHERE:
                btnFilter.setText("link_off");
                btnFilter.setTextColor(Studio.CAREFUL);
                break;
        }
        String what = filterMode == FilterMode.ALL ? "Showing all files"
                : filterMode == FilterMode.USED ? "Showing files this project uses"
                : filterMode == FilterMode.UNUSED ? "Showing files this project doesn't use"
                : "Showing files no project uses";
        SheetKit.label(btnFilter, what);
        JoyToast.makeText(getContext(), what, Toast.LENGTH_SHORT).show();
        if (filterMode == FilterMode.NOWHERE) {
            // Every project's links, read fresh each time this mode is picked (projects change).
            final Context app = getContext().getApplicationContext();
            new Thread(() -> {
                java.util.Set<String> used = com.fadcam.joyfolder.studio.StudioMirror.usedByAnyProject(app);
                mainHandler.post(() -> {
                    usedAnywhere = used;
                    if (filterMode == FilterMode.NOWHERE) showFiltered();
                });
            }, "AssetUsage").start();
            return;
        }
        showFiltered();
    }

    /**
     * Dual-stream pair detection (feature-dual-stream-recording-spec §3/Phase 4):
     * the recorder writes a screen file {@code <base>.mp4} and a raw-webcam sibling
     * {@code <base>_webcam.mp4} next to it. Given either half, return the OTHER half
     * scanned in this same directory, or null if no partner file is present. Only
     * VIDEO items pair. The returned item is always the WEBCAM (overlay) half's
     * partner-of-the-screen-clip is resolved by the caller via {@link #isWebcamSibling}.
     */
    @Nullable
    public AssetItem findDualStreamPartner(@NonNull AssetItem item) {
        if (item.type != AssetItem.Type.VIDEO) return null;
        String base = item.shortLabel(); // name without extension
        final java.util.List<String> wantNames = new ArrayList<>();
        String suffix = webcamSuffixOf(base);
        if (suffix != null) {
            // item is the webcam half → partner is the screen file (strip suffix)
            wantNames.add(base.substring(0, base.length() - suffix.length()));
        } else {
            // item is the screen half → partner is <base>_webcam, or "<base> webcam" in the Joy Creator folder
            wantNames.add(base + WEBCAM_SUFFIX);
            wantNames.add(base + WEBCAM_SUFFIX_READABLE);
        }
        for (AssetItem other : allItems) {
            if (other == item || other.type != AssetItem.Type.VIDEO) continue;
            if (wantNames.contains(other.shortLabel())) return other;
        }
        return null;
    }

    /** True when {@code item}'s name ends with the recorder's raw-webcam suffix. */
    public static boolean isWebcamSibling(@NonNull AssetItem item) {
        return item.type == AssetItem.Type.VIDEO && webcamSuffixOf(item.shortLabel()) != null;
    }

    /** The dual-stream recorder's raw-webcam filename suffix (WebcamEncoderPipeline). */
    public static final String WEBCAM_SUFFIX = "_webcam";
    /** The same suffix in the Joy Creator folder, where names are readable ("Screen recording … webcam"). */
    public static final String WEBCAM_SUFFIX_READABLE = " webcam";

    @Nullable
    private static String webcamSuffixOf(@NonNull String base) {
        if (base.endsWith(WEBCAM_SUFFIX)) return WEBCAM_SUFFIX;
        if (base.endsWith(WEBCAM_SUFFIX_READABLE)) return WEBCAM_SUFFIX_READABLE;
        return null;
    }

    private List<AssetItem> filteredItems() {
        if (filterMode == FilterMode.ALL) return allItems;
        List<AssetItem> filtered = new ArrayList<>();
        for (AssetItem item : allItems) {
            if (filterMode == FilterMode.USED && item.isUsed) filtered.add(item);
            else if (filterMode == FilterMode.UNUSED && !item.isUsed) filtered.add(item);
            else if (filterMode == FilterMode.NOWHERE && usedAnywhere != null && !item.isUsed
                    && !usedAnywhere.contains(com.fadcam.joyfolder.studio.StudioMirror.usageKey(item.uri.toString()))) {
                filtered.add(item);
            }
        }
        return filtered;
    }

    private void applyFilter() {
        // W1-P024: pinned files first, each group in its scanned order.
        final java.util.Set<String> pinned = AssetPins.files(getContext());
        adapter.setPinnedFiles(pinned);
        adapter.setItems(PinOrder.pinnedFirst(filteredItems(), it -> pinned.contains(it.uri.toString())));
    }

    /** W1-P024: pin or unpin the folder being shown. */
    private void togglePinCurrentDir() {
        String dir = project != null ? project.getPinnedAssetDir() : null;
        if (dir == null) return;
        AssetPins.toggleFolder(getContext(), dir);
        refreshPins();
    }

    /** W1-P024: the header star and the pinned-folder chips, for the folder being shown. */
    private void refreshPins() {
        if (btnPinDir == null || pinnedRow == null) return;
        Context ctx = getContext();
        String current = project != null ? project.getPinnedAssetDir() : null;
        boolean pinned = current != null && AssetPins.isFolderPinned(ctx, current);
        btnPinDir.setText(pinned ? "star" : "star_border");
        btnPinDir.setTextColor(pinned ? Studio.GO : Studio.DRAWER_DIM);
        btnPinDir.setEnabled(current != null);
        btnPinDir.setAlpha(current != null ? 1f : 0.3f);
        SheetKit.label(btnPinDir, ctx.getString(pinned ? R.string.asset_browser_unpin_folder
                : R.string.asset_browser_pin_folder));

        pinnedRow.removeAllViews();
        List<String> folders = AssetPins.folders(ctx);
        for (final String dir : folders) {
            String name = PinOrder.shortName(AssetScanner.getDisplayPath(dir));
            TextView chip = com.fadcam.ui.faditor.tools.ObjectDrawer.Kit.chip(ctx, name);
            com.fadcam.ui.faditor.tools.ObjectDrawer.Kit.setChipOn(chip, dir.equals(current), Studio.GO);
            SheetKit.label(chip, ctx.getString(R.string.asset_browser_open_pinned, name));
            SheetKit.press(chip);
            chip.setOnClickListener(v -> openPinnedDir(dir));
            pinnedRow.addView(chip, com.fadcam.ui.faditor.tools.ObjectDrawer.Kit.chipLp(ctx));
        }
        pinnedScroll.setVisibility(folders.isEmpty() ? GONE : VISIBLE);
    }

    /** W1-P024: show a pinned folder, as the history arrows would. */
    private void openPinnedDir(@NonNull String dir) {
        if (project == null || dir.equals(project.getPinnedAssetDir())) return;
        project.setPinnedAssetDir(dir);
        if (callback != null) callback.onNavigateDirectory(dir);
        setProject(project);   // re-reads the history (the folder is now its last entry) and loads it
    }

    /** Apply the filter and swap the grid for the "nothing here" line when it comes up empty. */
    private void showFiltered() {
        applyFilter();
        boolean empty = filteredItems().isEmpty();
        if (empty) {
            emptyText.setText(filterMode == FilterMode.NOWHERE && !allItems.isEmpty()
                    ? "Every file here is used by a project."
                    : getContext().getString(R.string.faditor_asset_browser_empty));
        }
        emptyText.setVisibility(empty ? VISIBLE : GONE);
        recyclerView.setVisibility(empty ? GONE : VISIBLE);
        btnTidy.setVisibility(filterMode == FilterMode.NOWHERE && !empty
                && com.fadcam.joyfolder.android.JoyFolderHome.isChosen(getContext()) ? VISIBLE : GONE);
    }

    /**
     * The owner's "select things that aren't used in any project": every file the filter shows,
     * ticked, untick what to keep, and the rest go to the one Trash (restorable from Recently
     * deleted). Only files inside the Joy Creator folder; other folders are the user's own.
     */
    private void offerTidy() {
        final List<AssetItem> shown = new ArrayList<>(filteredItems());
        final Context app = getContext().getApplicationContext();
        final java.util.List<Uri> uris = new ArrayList<>();
        for (AssetItem it : shown) uris.add(it.uri);
        com.fadcam.joyfolder.android.JoyFolderHome.io().execute(() -> {
            java.util.List<String> rels = com.fadcam.joyfolder.studio.StudioMirror.folderPathsOf(app, uris);
            mainHandler.post(() -> {
                final List<String> names = new ArrayList<>();
                final List<String> paths = new ArrayList<>();
                for (int i = 0; i < shown.size(); i++) {
                    if (rels.get(i) == null) continue;
                    names.add(shown.get(i).displayName);
                    paths.add(rels.get(i));
                }
                if (paths.isEmpty()) {
                    JoyToast.warn(getContext(), com.fadcam.R.string.assets_only_folder_to_trash,
                            Toast.LENGTH_LONG).show();
                    return;
                }
                final boolean[] ticked = new boolean[paths.size()];
                java.util.Arrays.fill(ticked, true);
                StudioDialog.builder(getContext()).kind(DialogKind.DELETE)
                        .setTitle(com.fadcam.R.string.space_unused_title)
                        .setMultiChoiceItems(names.toArray(new String[0]), ticked, (d, which, on) -> ticked[which] = on)
                        .setPositiveButton(R.string.btn_move_to_trash, (d, w) -> {
                            final List<String> chosen = new ArrayList<>();
                            for (int i = 0; i < paths.size(); i++) if (ticked[i]) chosen.add(paths.get(i));
                            if (chosen.isEmpty()) return;
                            com.fadcam.joyfolder.android.JoyFolderHome.io().execute(() -> {
                                String msg;
                                try {
                                    int n = com.fadcam.joyfolder.studio.StudioMirror.trashFiles(app, chosen);
                                    msg = (n == 1 ? "1 file moved to Trash. Put it back" : n + " files moved to Trash. Put them back")
                                            + " from Settings → Recently deleted.";
                                } catch (Exception e) {
                                    msg = "Couldn't move them all: " + e.getMessage() + ". Nothing was lost.";
                                }
                                final String done = msg;
                                mainHandler.post(() -> {
                                    JoyToast.done(app, done, Toast.LENGTH_LONG).show();
                                    loadAssets();
                                });
                            });
                        })
                        .setNegativeButton(R.string.studio_ui_cancel, null)
                        .show();
            });
        });
    }

    private void showRenameDialog(@NonNull AssetItem item) {
        if (callback == null) return;
        // Use a simple EditText dialog
        android.widget.EditText input = new android.widget.EditText(getContext());
        input.setText(item.shortLabel());
        input.setHint(R.string.faditor_asset_browser_rename_hint);
        input.setSelectAllOnFocus(true);

        StudioDialog.builder(getContext()).kind(DialogKind.NAME)
                .setTitle(R.string.faditor_asset_browser_rename_title)
                .setView(input)
                .setPositiveButton(R.string.faditor_asset_browser_rename, (d, w) -> {
                    String newName = input.getText().toString().trim();
                    if (!newName.isEmpty()) {
                        callback.onRenameAsset(item, newName);
                    }
                })
                .setNegativeButton(R.string.faditor_cancel, null)
                .show();
    }

    private void confirmDeleteFromHistory() {
        if (historyIndex < 0 || dirHistory.isEmpty()) {
            JoyToast.warn(getContext(), R.string.faditor_asset_browser_empty,
                    Toast.LENGTH_SHORT).show();
            return;
        }
        String currentDir = dirHistory.get(historyIndex);
        StudioDialog.danger(getContext()).kind(DialogKind.DELETE)
                .setTitle(R.string.faditor_asset_browser_delete_title)
                .setMessage(R.string.faditor_asset_browser_delete_msg)
                .setPositiveButton(R.string.faditor_delete_confirm, (d, w) -> {
                    if (callback != null) {
                        callback.onDeleteFromHistory(currentDir);
                    }
                })
                .setNegativeButton(R.string.faditor_cancel, null)
                .show();
    }

    private void updatePanelHeight() {
        if (recyclerView != null) {
            ViewGroup.LayoutParams rlp = recyclerView.getLayoutParams();
            rlp.height = (int)(getResources().getDisplayMetrics().heightPixels * panelHeightRatio);
            recyclerView.setLayoutParams(rlp);
        }
    }

    public float getPanelHeightRatio() {
        return panelHeightRatio;
    }

    public void setPanelHeightRatio(float ratio) {
        this.panelHeightRatio = Math.max(0.2f, Math.min(0.8f, ratio));
        updatePanelHeight();
    }
}
