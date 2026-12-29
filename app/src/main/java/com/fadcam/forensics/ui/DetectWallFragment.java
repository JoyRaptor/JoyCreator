package com.fadcam.forensics.ui;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.text.format.Formatter;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.view.ViewCompat;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import com.fadcam.FLog;
import com.fadcam.R;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.forensics.data.local.model.ForensicsSnapshotWithMedia;
import com.fadcam.ui.dialogkit.JoyBanner;
import com.fadcam.ui.GalleryFastScroller;
import com.fadcam.ui.OverlayNavUtil;
import com.fadcam.ui.faditor.SheetKit;
import com.fadcam.ui.faditor.Studio;
import com.fadcam.ui.library.LibraryViews;
import com.fadcam.ui.library.StoryBoardActivity;
import com.fadcam.ui.library.StoryBoardDetect;
import com.fadcam.ui.type.Type;
import com.fadcam.utils.RealtimeMediaInvalidationCoordinator;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;

/**
 * Detect's room: every picture it saved, by day, in the look of the Library (FR1-d4). This class only joins the parts:
 * {@link MomentReader} reads, {@link MomentSieve} chooses and sorts, {@link MomentWall} keeps the lines and the choice,
 * {@link MomentWallAdapter} draws, {@link MomentBar} acts. It is one of the walls the owner chooses from, so it opens only when
 * chosen ({@link DetectChoice#newWall}), inside {@link ForensicIntelligenceFragment}, the name the app opens Detect by.
 */
public class DetectWallFragment extends Fragment
        implements DetectMenu.Room, MomentSheet.Wall, MomentSaveSheet.Keeper, MomentBar.Hand, MomentWallAdapter.Hand {

    private static final String TAG = "DetectRoom", CHOSEN = "chosen", TYPE = "type";
    private static final String ORDER = "detect_gallery_order", ONE_CARD = "detect_gallery_one_card";
    /** More than this and the system may refuse to keep the list over a turn of the phone. */
    private static final int MOST_KEPT = 1000;

    private final MomentSieve sieve = new MomentSieve();
    private final MomentWall wall = new MomentWall();
    private List<ForensicsSnapshotWithMedia> pictures = Collections.emptyList();
    private SeenMoments seen;
    private WallLook look;
    private boolean read;
    /** Counts the readings; only the newest may show what it found. */
    private int asked;

    private TextView title, count, close, all, board, sort, menu;
    private MomentChips chips;
    private RecyclerView list;
    private GridLayoutManager grid;
    private MomentWallAdapter adapter;
    private SwipeRefreshLayout pull;
    private LinearLayout empty;
    private TextView emptyWords;
    private MomentBar bar;
    private GalleryFastScroller scroller;
    private RealtimeMediaInvalidationCoordinator changes;

    private final OnBackPressedCallback back = new OnBackPressedCallback(false) {
        @Override public void handleOnBackPressed() { chooseNone(); }
    };
    private final ActivityResultLauncher<Uri> folder = registerForActivityResult(new ActivityResultContracts.OpenDocumentTree(), this::intoFolder);

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle state) {
        Context c = requireContext();
        seen = new SeenMoments(c);
        look = WallLook.read(c);
        SharedPreferencesManager prefs = SharedPreferencesManager.getInstance(c);
        sieve.oneCardPerMoment = prefs.sharedPreferences.getBoolean(ONE_CARD, false);
        for (MomentSieve.Order o : MomentSieve.Order.values()) if (o.name().equals(prefs.sharedPreferences.getString(ORDER, ""))) sieve.order = o;
        if (state != null) {
            sieve.type = state.getString(TYPE);
            ArrayList<String> kept = state.getStringArrayList(CHOSEN);
            if (kept != null) wall.choose(kept);
        }

        LinearLayout root = new LinearLayout(c);
        root.setId(R.id.detect_wall);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Studio.GROUND);
        root.setClickable(true);
        boolean overlay = getParentFragment() instanceof ForensicIntelligenceFragment
                ? ((ForensicIntelligenceFragment) getParentFragment()).overlay : inOverlay(container);
        root.addView(header(c, overlay));
        chips = new MomentChips(c, k -> {
            sieve.type = k == null ? null : k.name();
            sieve.kinds.clear();                                 // the kinds in the sheet are those of the type
            show();
            list.scrollToPosition(0);
        });
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(-1, -2);
        cp.bottomMargin = SheetKit.dp(c, 6);
        root.addView(chips, cp);
        root.addView(stage(c), new LinearLayout.LayoutParams(-1, 0, 1));
        root.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            fitAcross();
            if (!overlay) clearOfTabs();
        });
        requireActivity().getOnBackPressedDispatcher().addCallback(getViewLifecycleOwner(), back);
        // MainActivity acts on the Back key without asking the dispatcher, and would close the room under the choice.
        ViewCompat.addOnUnhandledKeyEventListener(root, (v, key) -> {
            if (key.getKeyCode() != KeyEvent.KEYCODE_BACK || !wall.choosing() || !isResumed()) return false;
            if (key.getAction() == KeyEvent.ACTION_UP && !key.isCanceled()) chooseNone();
            return true;
        });
        return root;
    }

    private View header(Context c, boolean overlay) {
        LinearLayout head = new LinearLayout(c);
        head.setId(R.id.header_bar);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setMinimumHeight(SheetKit.dp(c, 56));
        head.setPadding(SheetKit.dp(c, 6), 0, SheetKit.dp(c, 8), 0);
        TextView leave = button(c, View.NO_ID, "arrow_back", R.string.smart_detection_tip_back, v -> OverlayNavUtil.popLevel(requireActivity()));
        leave.setVisibility(overlay ? View.VISIBLE : View.GONE);
        head.addView(leave);
        close = button(c, R.id.button_lab_close_selection, "close", R.string.library_select_stop, v -> chooseNone());
        head.addView(close);
        LinearLayout words = new LinearLayout(c);
        words.setOrientation(LinearLayout.VERTICAL);
        words.setPadding(SheetKit.dp(c, overlay ? 4 : 10), 0, 0, 0);
        title = LibraryViews.line(c, 19, Studio.INK, false, Type.SEMIBOLD);
        Type.display(title, Type.EXTRA);
        title.setOnClickListener(v -> list.smoothScrollToPosition(0));
        words.addView(title);
        count = LibraryViews.line(c, 10, Studio.INK_FAINT, true, Type.REGULAR);
        count.setId(R.id.detect_wall_count);
        count.setPadding(0, SheetKit.dp(c, 4), 0, 0);
        words.addView(count);
        head.addView(words, new LinearLayout.LayoutParams(0, -2, 1));
        all = button(c, R.id.button_lab_select_all_container, "select_all", R.string.smart_detection_tip_select_all, v -> {
            if (wall.allChosen()) wall.chooseNone(); else wall.chooseAll();
            choiceChanged();
        });
        head.addView(all);
        board = button(c, R.id.button_gallery_storyboard, "dashboard", R.string.storyboard_detect_open,
                v -> startActivity(StoryBoardActivity.detectIntent(requireContext())));
        head.addView(board);
        sort = button(c, R.id.button_gallery_sort, "tune", R.string.detect_sheet_title, v -> open(new MomentSheet(), "detect_sheet"));
        head.addView(sort);
        menu = button(c, R.id.button_lab_menu, "menu", R.string.smart_detection_tip_menu, v -> open(new DetectMenu(), "DetectMenu"));
        head.addView(menu);
        return head;
    }

    private static TextView button(Context c, int id, String sign, int tip, View.OnClickListener tap) {
        TextView b = SheetKit.iconButton(c, sign, Studio.INK_DIM, c.getString(tip));
        b.setId(id);
        b.setLayoutParams(new LinearLayout.LayoutParams(SheetKit.dp(c, 44), SheetKit.dp(c, 44)));
        b.setOnClickListener(tap);
        return b;
    }

    private void open(com.google.android.material.bottomsheet.BottomSheetDialogFragment sheet, String tag) {
        if (!getChildFragmentManager().isStateSaved() && getChildFragmentManager().findFragmentByTag(tag) == null) sheet.show(getChildFragmentManager(), tag);
    }

    private View stage(Context c) {
        FrameLayout stage = new FrameLayout(c);
        list = new RecyclerView(c);
        list.setId(R.id.recycler_gallery);
        list.setClipToPadding(false);
        list.setItemAnimator(null);
        list.setHasFixedSize(true);
        list.setPadding(SheetKit.dp(c, 8), 0, SheetKit.dp(c, 8), SheetKit.dp(c, 96));
        adapter = new MomentWallAdapter(wall, seen, look, this);
        grid = new GridLayoutManager(c, look.across);
        grid.setSpanSizeLookup(adapter.spans(grid));
        list.setLayoutManager(grid);
        dress();
        pull = new SwipeRefreshLayout(c);
        pull.setColorSchemeColors(Studio.ARMED);
        pull.setProgressBackgroundColorSchemeColor(Studio.RAISED);
        pull.setOnRefreshListener(this::read);
        pull.addView(list, new ViewGroup.LayoutParams(-1, -1));
        stage.addView(pull, new FrameLayout.LayoutParams(-1, -1));

        empty = new LinearLayout(c);
        empty.setOrientation(LinearLayout.VERTICAL);
        empty.setGravity(Gravity.CENTER);
        empty.setPadding(SheetKit.dp(c, 40), 0, SheetKit.dp(c, 40), SheetKit.dp(c, 96));
        TextView sign = LibraryViews.glyph(c, 56, Studio.INK_OFF);
        sign.setText("motion_sensor_active");
        sign.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        empty.addView(sign);
        TextView nothing = LibraryViews.line(c, 19, Studio.INK, false, Type.SEMIBOLD);
        Type.display(nothing, Type.EXTRA);
        nothing.setText(R.string.smart_detection_empty_title);
        nothing.setGravity(Gravity.CENTER);
        nothing.setPadding(0, SheetKit.dp(c, 16), 0, SheetKit.dp(c, 8));
        empty.addView(nothing);
        emptyWords = LibraryViews.line(c, 13, Studio.INK_FAINT, false, Type.REGULAR);
        emptyWords.setSingleLine(false);
        emptyWords.setGravity(Gravity.CENTER);
        empty.addView(emptyWords);
        empty.setVisibility(View.GONE);
        stage.addView(empty, new FrameLayout.LayoutParams(-1, -1));

        scroller = new GalleryFastScroller(c);
        scroller.attachTo(list);
        scroller.setSectionIndexer(at -> adapter.heading(c, at));
        stage.addView(scroller, new FrameLayout.LayoutParams(-1, -1));
        bar = new MomentBar(c, this);
        stage.addView(bar, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));
        return stage;
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle state) {
        changes = new RealtimeMediaInvalidationCoordinator(requireContext());
        changes.addListener(why -> {
            if (getView() != null) read();
        });
        changes.start();
        header();
    }

    /** Also when one comes back from a picture: it may have been deleted there. */
    @Override public void onResume() {
        super.onResume();
        read();
    }

    @Override public void onDestroyView() {
        changes.stop();
        scroller.detach();
        super.onDestroyView();
    }

    @Override public void onSaveInstanceState(@NonNull Bundle out) {
        out.putString(TYPE, sieve.type);
        if (wall.choosing() && wall.chosenCards() <= MOST_KEPT) out.putStringArrayList(CHOSEN, wall.chosenIds());
    }

    // ---- reading and showing

    private void read() {
        Context app = requireContext().getApplicationContext();
        int mine = ++asked;
        View here = requireView();
        new Thread(() -> {
            List<ForensicsSnapshotWithMedia> got = null;
            try {
                got = MomentReader.read(app);
            } catch (RuntimeException e) {                       // a full phone: what is on screen stays
                FLog.w(TAG, "Detect's moments could not be read now", e);
            }
            List<ForensicsSnapshotWithMedia> now = got;
            long bytes = now == null ? 0 : MomentReader.bytes(app, now);
            here.post(() -> {
                if (mine != asked || getView() != here) return;
                pull.setRefreshing(false);
                if (now == null) return;
                pictures = now;
                size = bytes;
                read = true;
                show();
            });
        }, TAG).start();
    }

    private long size;

    private void show() {
        List<MomentSieve.Card> cards = sieve.cards(pictures);
        MomentWall.Bands bands = !sieve.byMonth() ? MomentWall.Bands.NONE : look.byMonth ? MomentWall.Bands.MONTH : MomentWall.Bands.DAY;
        wall.fill(cards, bands, TimeZone.getDefault());
        adapter.refill(bands);
        int[] counts = new int[KindStyle.values().length];
        for (ForensicsSnapshotWithMedia r : pictures) counts[KindStyle.of(r.eventType).ordinal()]++;
        chips.show(counts, sieve.type == null ? null : KindStyle.of(sieve.type));
        empty.setVisibility(read && cards.isEmpty() ? View.VISIBLE : View.GONE);
        emptyWords.setText(pictures.isEmpty() ? R.string.smart_detection_empty_hint : R.string.detect_empty_held_back);
        header();
    }

    /** The title line: the room, or how many are chosen. */
    private void header() {
        Context c = requireContext();
        boolean choosing = wall.choosing();
        int n = choosing ? wall.chosenPictures().size() : pictures.size();
        String words = getResources().getQuantityString(R.plurals.detect_pictures, n, n);
        title.setText(choosing ? getString(R.string.detect_chosen, wall.chosenCards()) : getString(R.string.forensic_intelligence_title));
        count.setText(choosing ? words : getString(R.string.library_meta, words, Formatter.formatShortFileSize(c, size)));
        count.setVisibility(read ? View.VISIBLE : View.INVISIBLE);
        close.setVisibility(choosing ? View.VISIBLE : View.GONE);
        all.setVisibility(choosing ? View.VISIBLE : View.GONE);
        for (View v : new View[]{board, sort, menu}) v.setVisibility(choosing ? View.GONE : View.VISIBLE);
        boolean held = sieve.holdsBack();                        // lit while the sheet holds pictures back
        sort.setTextColor(held ? Studio.GROUND : Studio.INK_DIM);
        sort.setBackground(LibraryViews.pressable(held ? Studio.ARMED : Studio.GROUND, SheetKit.dp(c, 99)));
        sort.setSelected(held);
        bar.show(choosing);
        back.setEnabled(choosing);
    }

    /** Cards across for this width, and what a pinboard adds. */
    private void dress() {
        while (list.getItemDecorationCount() > 0) list.removeItemDecorationAt(0);
        if (look.look == WallLook.Look.PINBOARD) list.addItemDecoration(new PinArt.Strings(requireContext()));
        int across = grid.getSpanCount();
        list.getRecycledViewPool().clear();
        adapter.look(look, across, list);
    }

    private void fitAcross() {
        int wide = list.getWidth();
        if (wide <= 0) return;
        int now = look.across(Math.round(wide / getResources().getDisplayMetrics().density));
        if (now == grid.getSpanCount()) return;
        list.post(() -> {
            if (getView() == null) return;
            grid.setSpanCount(now);
            dress();
        });
    }

    /** As one of the app's tabs, the tab bar lies over the page's foot: what one chooses with stays above it. */
    private void clearOfTabs() {
        View tabs = requireActivity().findViewById(R.id.nav_container), root = getView();
        if (root == null || tabs == null) return;
        int over = 0;
        if (tabs.isShown()) {
            int[] a = new int[2], b = new int[2];
            tabs.getLocationInWindow(a);
            root.getLocationInWindow(b);
            over = Math.max(0, b[1] + root.getHeight() - a[1]);
        }
        FrameLayout.LayoutParams p = (FrameLayout.LayoutParams) bar.getLayoutParams();
        if (p.bottomMargin == over) return;
        p.bottomMargin = over;
        int foot = over + SheetKit.dp(requireContext(), 96);
        root.post(() -> {
            bar.setLayoutParams(p);
            list.setPadding(list.getPaddingLeft(), 0, list.getPaddingRight(), foot);
        });
    }

    // ---- choosing

    @Override public void open(@NonNull MomentSieve.Card card) {
        ForensicsSnapshotWithMedia r = card.face;
        startActivity(MomentOpen.intent(requireContext(), r, MomentSieve.filmGone(r)));
        seen.seen(r.eventUid);                                   // the wall is read again when one comes back
    }

    @Override public void choiceChanged() {
        adapter.choice();
        header();
    }

    private void chooseNone() {
        wall.chooseNone();
        choiceChanged();
    }

    // ---- what the bar does

    @Override public void save() {
        open(new MomentSaveSheet(), "detect_save");
    }

    @Override public void toDownloads(boolean move) {
        List<ForensicsSnapshotWithMedia> chosen = wall.chosenPictures();
        if (chosen.isEmpty()) return;
        MomentKeep.toDownloads(requireContext(), chosen, move);
        com.fadcam.ui.dialogkit.JoyToast.done(requireContext(), getResources().getQuantityString(
                move ? R.plurals.detect_moving : R.plurals.detect_copying, chosen.size(), chosen.size()), Toast.LENGTH_SHORT).show();
        chooseNone();
    }

    @Override public void toFolder() {
        folder.launch(null);
    }

    private void intoFolder(@Nullable Uri to) {
        if (to == null || !isAdded()) return;
        List<ForensicsSnapshotWithMedia> chosen = wall.chosenPictures();
        if (chosen.isEmpty()) return;
        Context app = requireContext().getApplicationContext();
        new Thread(() -> {
            int done = MomentKeep.toFolder(app, chosen, to);
            String said = done < 0 ? app.getString(R.string.detect_folder_closed) : done < chosen.size()
                    ? app.getString(R.string.detect_folder_some, done, chosen.size())
                    : app.getResources().getQuantityString(R.plurals.detect_folder_all, done, done);
            new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> {
                if (done < chosen.size()) com.fadcam.ui.dialogkit.JoyToast.warn(app, said, Toast.LENGTH_LONG).show();
                else com.fadcam.ui.dialogkit.JoyToast.done(app, said, Toast.LENGTH_SHORT).show();
                if (done == chosen.size() && getView() != null) chooseNone();
            });
        }, "DetectFolder").start();
    }

    /** FLD-d: the chosen pictures go on Detect's own Story Board, tagged by what was found. */
    @Override public void pin() {
        List<ForensicsSnapshotWithMedia> chosen = wall.chosenPictures();
        Context app = requireContext().getApplicationContext();
        View here = requireView();
        com.fadcam.joyfolder.android.JoyFolderHome.io().execute(() -> {
            int n = StoryBoardDetect.pin(app, chosen);
            android.util.Log.i("StoryBoard", "detect pinned " + n + " of " + chosen.size());
            here.post(() -> {
                if (getView() != here) return;
                if (n < 0) {
                    com.fadcam.ui.dialogkit.JoyToast.warn(requireContext(), R.string.storyboard_detect_pin_failed, Toast.LENGTH_SHORT).show();
                    return;
                }
                chooseNone();
                android.app.Activity on = requireActivity();
                JoyBanner.show(on, getResources().getQuantityString(R.plurals.storyboard_detect_pinned, n, n), JoyBanner.Kind.ARRANGED, 6000,
                        getString(R.string.storyboard_detect_show), () -> on.startActivity(StoryBoardActivity.detectIntent(on)));
            });
        });
    }

    @Override public void studio() {
        startActivity(MomentKeep.studio(requireContext(), wall.chosenPictures()));
    }

    @Override public void trash() {
        List<ForensicsSnapshotWithMedia> chosen = wall.chosenPictures();
        Context app = requireContext().getApplicationContext();
        View here = requireView();
        Set<String> away = new HashSet<>();                      // off the wall at once; the files follow
        for (ForensicsSnapshotWithMedia r : chosen) away.add(MomentSieve.picture(r));
        List<ForensicsSnapshotWithMedia> left = new ArrayList<>();
        for (ForensicsSnapshotWithMedia r : pictures) if (!away.contains(MomentSieve.picture(r))) left.add(r);
        asked++;
        pictures = left;
        wall.chooseNone();
        show();
        new Thread(() -> {                                       // its own thread: leaving the screen must not stop it halfway
            MomentDelete.Gone gone = MomentDelete.toTrash(app, chosen);
            here.post(() -> {
                int n = gone.pictures.size();
                String said = n < chosen.size() ? app.getString(R.string.detect_trashed_some, n, chosen.size())
                        : app.getResources().getQuantityString(R.plurals.detect_trashed, n, n);
                if (getView() != here) {
                    com.fadcam.ui.dialogkit.JoyToast.makeText(app, said, Toast.LENGTH_SHORT).show();
                    return;
                }
                read();
                boolean can = !gone.items.isEmpty();
                JoyBanner.show(requireActivity(), said, JoyBanner.Kind.DELETED, 8000,
                        can ? getString(R.string.library_undo_trash) : null, can ? () -> undo(app, gone) : null);
            });
        }, "DetectDelete").start();
    }

    private void undo(Context app, MomentDelete.Gone gone) {
        new Thread(() -> {
            int n = MomentDelete.back(app, gone);
            new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> {
                com.fadcam.ui.dialogkit.JoyToast.makeText(app, app.getResources().getQuantityString(R.plurals.detect_back, n, n), Toast.LENGTH_SHORT).show();
                if (getView() != null) read();
            });
        }, "DetectUndo").start();
    }

    // ---- what the menu and the sheet ask

    @Override public void openActivity() {
        OverlayNavUtil.show(requireActivity(), DetectChoice.activity(requireContext()), "forensics_insights");
    }

    @Override public void openExport() {
        OverlayNavUtil.show(requireActivity(), DetectChoice.export(requireContext()), "forensics_export");
    }

    @NonNull @Override public WallLook look() {
        return look;
    }

    @Override public void wallChosen() {
        if (getParentFragment() instanceof ForensicIntelligenceFragment) ((ForensicIntelligenceFragment) getParentFragment()).wallChosen();
    }

    /** Whether this page lies over the rooms (opened from somewhere) or is a room of its own; it may sit one fragment deeper. */
    static boolean inOverlay(@Nullable ViewGroup container) {
        for (View v = container; v != null; v = v.getParent() instanceof View ? (View) v.getParent() : null) {
            if (v.getId() == R.id.overlay_fragment_container) return true;
        }
        return false;
    }

    @Override public void lookChanged() {
        look.keep(requireContext());
        int wide = Math.round(list.getWidth() / getResources().getDisplayMetrics().density);
        grid.setSpanCount(look.across(wide));
        dress();
        show();
    }

    @NonNull @Override public MomentSieve sieve() { return sieve; }

    @NonNull @Override public Map<String, Integer> kinds() { return sieve.kindsIn(pictures); }

    @Override public int newMoments() {
        Set<String> fresh = new HashSet<>();
        for (ForensicsSnapshotWithMedia r : pictures) if (seen.isNew(r)) fresh.add(r.eventUid);
        return fresh.size();
    }

    @Override public void sieveChanged() {
        SharedPreferencesManager.getInstance(requireContext()).sharedPreferences.edit()
                .putString(ORDER, sieve.order.name()).putBoolean(ONE_CARD, sieve.oneCardPerMoment)
                .apply();                                        // what is held back is not kept: a wall that hides things after a restart looks like a loss
        show();
        list.scrollToPosition(0);
    }

    @Override public void allSeen() {
        seen.allSeen();
        show();
    }
}
