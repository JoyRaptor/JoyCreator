package com.fadcam.ui.library;


import com.fadcam.ui.dialogkit.JoyBanner;
import com.fadcam.ui.dialogkit.JoyToast;
import android.content.Context;
import android.os.Build;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import com.fadcam.model.TrashItem;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.view.ViewCompat;
import androidx.fragment.app.FragmentActivity;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.fadcam.MainActivity;
import com.fadcam.R;
import com.fadcam.ui.BaseFragment;
import com.fadcam.ui.OverlayNavUtil;
import com.fadcam.ui.faditor.SheetKit;
import com.fadcam.ui.faditor.Studio;
import com.fadcam.ui.studio.NewProjectFlow;
import com.fadcam.ui.trash.TrashSelection;
import com.fadcam.ui.type.Type;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * THE LIBRARY: every kind of thing the user has made or brought in, in one calm grid.
 *
 * <p>A new screen beside the classic Records tab, which stays whole and one tap away under
 * "Classic view" (owner ruling f). Opened from the lobby's Library row and its search glass, as an
 * overlay, so Back returns to the lobby exactly where it was.</p>
 *
 * <p>This class only wires the parts together: {@link LibrarySource} reads, {@link LibraryFilter}
 * decides, {@link LibraryAdapter} draws, {@link LibraryDock} takes the thumb's input.</p>
 */
public class LibraryFragment extends BaseFragment {

    private static final String TAG = "library";
    private static final String ARG_SEARCH = "focus_search";
    private static final String ARG_KIND = "kind";
    private static final String ARG_QUERY = "query";
    private static final String ARG_START_NEW = "start_new";
    /** MainActivity's tabs for the two classic screens this one is replacing. */
    private static final int TAB_RECORDS = com.fadcam.ui.ClassicTabs.RECORDS,
            TAB_STUDIO = com.fadcam.ui.ClassicTabs.STUDIO_LIST;

    /** Show the Library over the lobby; with {@code focusSearch}, the keyboard opens on the search. */
    public static void open(@NonNull FragmentActivity activity, boolean focusSearch) {
        Bundle b = new Bundle();
        b.putBoolean(ARG_SEARCH, focusSearch);
        show(activity, b);
    }

    /** Show the Library already searched for {@code query} (typed in the lobby's palette); empty: only the search open. */
    public static void search(@NonNull FragmentActivity activity, @NonNull String query) {
        Bundle b = new Bundle();
        b.putBoolean(ARG_SEARCH, query.trim().isEmpty());
        b.putString(ARG_QUERY, query);
        show(activity, b);
    }

    /**
     * Show the Library on one kind's chip. On Projects it is the Studio's project list, with New
     * project in reach; {@code startNew} (the lobby's New buttons) also opens the new-project sheet
     * over it at once, so closing that sheet leaves you on your projects.
     */
    public static void open(@NonNull FragmentActivity activity, @NonNull LibraryKind kind, boolean startNew) {
        Bundle b = new Bundle();
        b.putString(ARG_KIND, kind.name());
        b.putBoolean(ARG_START_NEW, startNew && kind == LibraryKind.PROJECTS);
        show(activity, b);
    }

    /**
     * Debug builds only (so a phone script can reach the pack manager without a tap): the Library with the Joy packs
     * sheet already open over it. Release builds just open the Library.
     */
    public static void openPacks(@NonNull FragmentActivity activity) {
        Bundle b = new Bundle();
        b.putBoolean(ARG_PACKS, com.fadcam.BuildConfig.DEBUG);
        show(activity, b);
    }

    private static final String ARG_PACKS = "open_packs";

    private static void show(@NonNull FragmentActivity activity, @NonNull Bundle args) {
        if (!com.fadcam.ui.OverlayDoor.admit(activity, TAG)) return;
        LibraryFragment f = new LibraryFragment();
        f.setArguments(args);
        OverlayNavUtil.show(activity, f, TAG);
    }

    private final LibraryFilter filter = new LibraryFilter();
    /** Joy packs > Update from a file: the picked .joypack goes to the same install question as opening one from a file manager. */
    private final androidx.activity.result.ActivityResultLauncher<String[]> packPicker = registerForActivityResult(
            new androidx.activity.result.contract.ActivityResultContracts.OpenDocument(),
            uri -> { if (uri != null) PackManagerSheet.openFile(requireContext(), uri); });
    private final LibraryLock lock = new LibraryLock();
    private NewProjectFlow newProject;
    private int gridFloor;
    /** The Recordings sub-filter (which recorder), or null for all recordings. */
    private LibraryCapture.Source capture;
    /** The second row's choice: a tag on Projects (W1-P082), a {@link SupplyGroup} name on Supplies (W1-P085); null = All. */
    private String sub;
    private LibrarySource source;
    private LibraryAdapter adapter;
    private LibraryDock dock;
    private LibraryBatchBar batch;
    private View dockHost;
    private TextView selectBtn;
    /** Choosing several: switched on only by the header's Select button; long-press still opens the sheet until then. */
    private boolean choosing;
    private final TrashSelection selection = new TrashSelection();
    private GridLayoutManager grid;
    private RecyclerView list;
    /** LIB-x3: pull to refresh around the grid. */
    private androidx.swiperefreshlayout.widget.SwipeRefreshLayout refresh;
    /** LIB-x2: a finished export reported while this screen is up is painted at once. */
    private final LibraryShelf.Listener arrivals = item -> {
        if (getView() == null) return;
        getView().post(() -> {
            if (!isAdded() || getView() == null || !isResumed()) return;
            com.fadcam.FLog.d(TAG, item == null ? "a file is gone" : "export arrived: " + item.key);
            reload();
        });
    };
    private LinearLayout empty;
    private TextView count, notice;
    private List<LibraryItem> items = new ArrayList<>();
    /** Debug builds: what the RoomDoor asked for (LibraryDoor), until the first full load after it is logged. */
    @Nullable private LibraryDoor.Request door;
    private boolean complete;
    /** The folder is chosen and can't be read now: an empty list then says so, never "Nothing here yet" (LIB-MESS). */
    private boolean folderAway;
    /** Narrowest a grid card may be: a 360dp phone's two cards (TAB-1). */
    private static final int CARD_MIN_DP = 168;
    /** Narrowest a list row may be: a phone's full-width row (TAB-1). */
    private static final int LIST_ROW_MIN_DP = 360;
    private boolean dense;

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // Here, as the platform requires: the video picker answers this screen.
        newProject = new NewProjectFlow(this, null);
        String kind = getArguments() == null ? null : getArguments().getString(ARG_KIND);
        if (kind != null) filter.setKind(LibraryKind.valueOf(kind));
        filter.setKindWords(LibraryWords.kinds(requireContext()));
        String query = getArguments() == null ? null : getArguments().getString(ARG_QUERY);
        if (query != null) LibraryWords.ask(requireContext(), filter, query);
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_library, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View v, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(v, savedInstanceState);
        if (com.fadcam.BuildConfig.DEBUG && savedInstanceState == null && getArguments() != null
                && getArguments().getBoolean(ARG_PACKS, false)) {
            v.post(() -> {
                if (isAdded()) PackManagerSheet.show(requireContext(), () -> packPicker.launch(new String[]{"*/*"}));
            });
        }
        source = new LibrarySource(requireContext());
        dense = LibraryPrefs.list(requireContext());
        filter.setSort(LibraryPrefs.sort(requireContext()));

        TextView title = v.findViewById(R.id.library_title);
        com.fadcam.ui.WordFit.bigWhileKeeping(title, v.findViewById(R.id.library_select), 11f);   // big words pushed Choose several off the edge
        Type.display(title, Type.EXTRA);
        title.setAllCaps(true);
        com.fadcam.ui.size.TitleFit.keep(title);   // small screen + large text pushed "Choose several" off the edge
        count = v.findViewById(R.id.library_count);
        Type.mono(count, Type.REGULAR);
        count.setSingleLine(true);
        com.fadcam.ui.WordFit.hideWhenCut(count, null);   // a small phone showed "0 IT"
        count.setAllCaps(true);   // after setSingleLine: both are transformations, the last one wins
        notice = v.findViewById(R.id.library_notice);
        Type.body(notice, Type.REGULAR);
        TextView back = v.findViewById(R.id.library_back);
        back.setText("arrow_back");
        SheetKit.label(back, getString(R.string.library_back));
        back.setOnClickListener(b -> OverlayNavUtil.dismiss(requireActivity()));

        // FLD-d (pick I3): the Story Boards' door from the Library.
        TextView boardsBtn = v.findViewById(R.id.library_storyboard);
        SheetKit.label(boardsBtn, getString(R.string.library_open_storyboard));
        boardsBtn.setOnClickListener(b -> startActivity(StoryBoardActivity.intent(requireContext())));
        sortBtn = v.findViewById(R.id.library_sort);
        viewBtn = v.findViewById(R.id.library_view);
        sortBtn.setOnClickListener(b -> cycleSort());
        viewBtn.setOnClickListener(b -> cycleView());
        selectBtn = v.findViewById(R.id.library_select);
        selectBtn.setOnClickListener(b -> setChoosing(!choosing));
        paintHeaderCycles();

        list = v.findViewById(R.id.library_grid);
        // LIB-x3: pull down to read everything again; the spinner stops when the full read lands.
        refresh = v.findViewById(R.id.library_refresh);
        refresh.setColorSchemeColors(androidx.core.content.ContextCompat.getColor(requireContext(), R.color.s_armed));
        refresh.setProgressBackgroundColorSchemeColor(androidx.core.content.ContextCompat.getColor(requireContext(), R.color.s_ground));
        refresh.setOnRefreshListener(() -> {
            com.fadcam.FLog.d(TAG, "pull to refresh");
            reload();
        });
        gridFloor = list.getPaddingBottom();
        empty = v.findViewById(R.id.library_empty);
        adapter = new LibraryAdapter(selection, new LibraryAdapter.Listener() {
            @Override public void onOpen(@NonNull LibraryItem it) {
                if (choosing) toggle(it); else open(it);
            }
            @Override public void onMenu(@NonNull LibraryItem it) {
                if (choosing) toggle(it); else menu(it);
            }
        });
        grid = new GridLayoutManager(requireContext(), dense ? 1 : 2);
        grid.setSpanSizeLookup(adapter.spans(grid));
        list.setLayoutManager(grid);
        // TAB-1: a wide window gets more cards (or rows) across, each the size it is on a phone.
        list.addOnLayoutChangeListener((lv, l, t, r, b, ol, ot, or, ob) -> {
            if (r - l != or - ol) fitSpans();
        });
        list.setAdapter(adapter);
        list.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override public void onScrollStateChanged(@NonNull RecyclerView rv, int state) {
                if (state == RecyclerView.SCROLL_STATE_DRAGGING) dock.hideKeyboard();
            }
        });

        dock = new LibraryDock(v.findViewById(R.id.library_dock), new LibraryDock.Listener() {
            @Override public void onKind(@Nullable LibraryKind kind) { chooseKind(kind); }
            @Override public void onSource(@Nullable LibraryCapture.Source s) {
                capture = s;
                render();
                list.scrollToPosition(0);
            }
            @Override public void onSub(@Nullable String key) {
                sub = key;
                render();
                list.scrollToPosition(0);
            }
            @Override public void onQuery(@NonNull String q) { ask(q); }
            @Override public void onSharedCycle() { filter.setShared(filter.shared().next()); render(); }
            @Override public void onOptions() { options(); }
            @Override public void onNewProject() { startNewProject(); }
            @Override public void onNewDocument() { LibraryNewDoc.start(LibraryFragment.this); }
            @Override public void onJoybot(@NonNull View from) { openJoybot(from); }
        });
        dockHost = v.findViewById(R.id.library_dock);
        batch = new LibraryBatchBar(v.findViewById(R.id.library_batch), new LibraryBatchBar.Listener() {
            @Override public void onStop() { setChoosing(false); }
            @Override public void onSave() { saveChosen(); }
            @Override public void onOpenInStudio() { studioChosen(); }
            @Override public void onTrash() { trashChosen(); }
            @Override public void onChooseAll() { chooseAll(); }
        });
        // The view is rebuilt when Trash is opened over it and closed again; the filter is not.
        dock.setQuery(filter.query());
        dock.paintShared(filter.shared());
        dock.chips.setSelected(filter.kind());
        liftDockOverKeyboard(v, v.findViewById(R.id.library_dock));
        render();
        paintChoosing();   // a rebuilt view (Trash opened over it and closed) keeps its choice
        if (getArguments() != null && getArguments().getBoolean(ARG_SEARCH)) {
            getArguments().putBoolean(ARG_SEARCH, false);   // once: not again when Trash closes over it
            dock.focusSearch();
        }
        if (getArguments() != null && getArguments().getBoolean(ARG_START_NEW)) {
            getArguments().putBoolean(ARG_START_NEW, false);   // once, as with search
            v.post(this::startNewProject);                      // once the screen is attached
        }
    }

    private void startNewProject() {
        if (!isAdded() || dock == null) return;
        dock.hideKeyboard();
        newProject.start();
    }

    /** The window's keyboard mode before this screen took over, restored on pause. */
    private int previousSoftInputMode = -1;

    @Override
    public void onResume() {
        super.onResume();
        if (com.fadcam.BuildConfig.DEBUG) {
            LibraryDoor.Request r = LibraryDoor.take();
            if (r != null) applyDoor(r);
        }
        // The search field sits at the bottom; with the host window's default mode (pan or
        // nothing) the keyboard covered it, so you typed blind. Resize the window while this
        // screen is up and put the host's own mode back when it leaves.
        android.view.Window w = requireActivity().getWindow();
        previousSoftInputMode = w.getAttributes().softInputMode;
        w.setSoftInputMode((previousSoftInputMode & ~android.view.WindowManager.LayoutParams.SOFT_INPUT_MASK_ADJUST)
                | android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        // App lock first (12-09): recordings stay hidden until unlocked.
        if (!lock.admit(this, this::reload)) return;
        // Read again on every return: a project edited, a drawing saved, a file shared in.
        LibraryShelf.get().addListener(arrivals);
        reload();
        if (!filter.query().isEmpty()) readTrash();   // put back or emptied meanwhile
    }

    @Override
    public void onPause() {
        LibraryShelf.get().removeListener(arrivals);
        if (previousSoftInputMode != -1 && getActivity() != null) {
            getActivity().getWindow().setSoftInputMode(previousSoftInputMode);
        }
        previousSoftInputMode = -1;
        super.onPause();
    }

    private void reload() {
        source.load((all, done, folder) -> {
            if (!isAdded() || getView() == null) return;
            items = all;
            complete = done;
            // LIB-x2 proof: every paint's card count, so a check can time an export's arrival and see no dip.
            com.fadcam.FLog.d(TAG, "paint: " + all.size() + " cards, " + (done ? "full" : "quick") + " pass");
            // Whatever left the Library (trashed, renamed) is let go; the rest stays chosen.
            java.util.Set<String> present = new java.util.HashSet<>();
            for (LibraryItem it : all) present.add(it.key);
            selection.retainOnly(present);
            showNotice(folder);
            render();
            if (done && refresh != null) refresh.setRefreshing(false);
            if (choosing) paintChoosing();
            showFocus(done);
            if (door != null && done) finishDoor();
        });
    }

    /** The search changed. What is in Trash is read with the first word typed: it may be what is looked for. */
    private void ask(@NonNull String q) {
        LibraryWords.ask(requireContext(), filter, q);
        if (!filter.query().isEmpty() && !trashAsked) readTrash();
        render();
    }

    private List<com.fadcam.ui.trash.TrashEntry> trash = new ArrayList<>();
    private boolean trashAsked;

    private void readTrash() {
        trashAsked = true;
        com.fadcam.ui.trash.TrashGlance.read(requireContext(), found -> {
            trash = found;
            if (isAdded() && getView() != null) render();
        });
    }

    /** The deleted things the search matches, the newest first; none while nothing is searched for. */
    @NonNull
    private List<com.fadcam.ui.trash.TrashEntry> inTrash() {
        List<com.fadcam.ui.trash.TrashEntry> out = new ArrayList<>();
        if (filter.query().isEmpty()) return out;
        for (com.fadcam.ui.trash.TrashEntry e : trash) {
            if ((filter.kind() == null || e.look.kind == filter.kind()) && filter.found(e.look)) out.add(e);
        }
        return out;
    }

    /**
     * LIB-x1 "Show in Library": scroll to the card asked for and light it briefly. A filter that hides it (a chip,
     * a search) is cleared first so the card can show at all.
     */
    private void showFocus(boolean done) {
        String key = LibraryFocus.waiting();
        if (key == null || adapter == null || list == null) return;
        int at = adapter.positionOf(key);
        if (at < 0) {
            LibraryItem found = null;
            for (LibraryItem it : items) if (key.equals(it.key)) { found = it; break; }
            if (found == null) {
                if (done) com.fadcam.FLog.d(TAG, "focus: " + key + " not in this read yet");
                return;
            }
            showEverything();
            at = adapter.positionOf(key);
            if (at < 0) return;
        }
        LibraryFocus.done(key);
        final int pos = at;
        com.fadcam.FLog.d(TAG, "focus: " + key + " at " + pos);
        grid.scrollToPositionWithOffset(pos, Math.round(48 * getResources().getDisplayMetrics().density));
        list.post(() -> {
            RecyclerView.ViewHolder h = list.findViewHolderForAdapterPosition(pos);
            if (h != null) LibraryViews.flash(h.itemView);
        });
    }

    /** Debug: the RoomDoor's request. Everything shown, the search filled in, then a fresh read (the test file is new). */
    private void applyDoor(@NonNull LibraryDoor.Request r) {
        if (adapter == null || dock == null) return;
        door = r;
        if (r.all) {
            filter.setShared(LibraryFilter.Shared.ANY);
            chooseKind(null);
        }
        if (r.kind != null) chooseKind(r.kind);
        if (r.query != null) {
            LibraryWords.ask(requireContext(), filter, r.query);
            readTrash();
            dock.setQuery(r.query);
        }
        render();
        reload();
    }

    /** Debug: log what shows and, when asked, open the first one's sheet (its rows log where they are). */
    private void finishDoor() {
        LibraryDoor.Request r = door;
        if (r == null || r.done) return;
        r.done = true;
        door = null;
        List<LibraryItem> shown = filter.apply(items);
        LibraryDoor.logShown(shown);
        if (r.sheet && !shown.isEmpty()) {
            LibraryDoor.logRows = true;
            menu(shown.get(0));
        }
    }

    @Override
    public void onDestroyView() {
        if (source != null) source.cancel();
        if (dock != null) dock.hideKeyboard();
        super.onDestroyView();
    }

    /**
     * BOT2-d: Joybot about the Library (its ideas: find, tidy, Space, open a sprite sheet), from his orb in the dock. On a
     * wide window his chat stands beside the Library and it stays live (RoomChat, as the classic Records list does).
     */
    private void openJoybot(@NonNull View from) {
        if (!isAdded()) return;
        android.content.Intent i = new android.content.Intent(requireContext(), com.fadcam.ui.faditor.ai.ChatAssistantActivity.class);
        i.putExtra(com.fadcam.ui.faditor.ai.ChatAssistantActivity.EXTRA_ROOM, "LIBRARY");
        com.fadcam.ui.faditor.ai.RoomChat.open(requireActivity(), from, i);
        com.fadcam.ui.faditor.ai.joybot.JoybotPulse.breathe(from, false);
    }
    /** Back while choosing stops choosing; with words in the search it clears them first. */
    @Override
    protected boolean onBackPressed() {
        if (choosing) {
            setChoosing(false);
            return true;
        }
        return dock != null && dock.clearSearch();
    }

    // ── choosing several ────────────────────────────────────────────────────

    private void setChoosing(boolean on) {
        choosing = on;
        if (!on) selection.clear();
        if (on && dock != null) dock.hideKeyboard();
        paintChoosing();
    }

    private void toggle(@NonNull LibraryItem it) {
        selection.toggle(it.key);
        paintChoosing();
    }

    /** Header button, marks, and which bar shows (the dock gives way to the batch bar). */
    private void paintChoosing() {
        if (adapter == null) return;
        selectBtn.setText(choosing ? "close" : "done_all");
        SheetKit.label(selectBtn, getString(choosing ? R.string.library_select_stop : R.string.library_select_start));
        selectBtn.setTextColor(choosing ? Studio.ARMED : Studio.INK_DIM);
        dockHost.setVisibility(choosing ? View.GONE : View.VISIBLE);
        batch.show(choosing);
        adapter.choiceChanged(choosing);
        List<LibraryItem> chosen = chosenItems();
        int videos = 0, trashable = 0;
        for (LibraryItem it : chosen) {
            if (LibraryActions.canSaveToGallery(it)) videos++;
            if (LibraryActions.canTrash(it)) trashable++;
        }
        batch.setChoice(chosen.size(), videos, trashable);
    }

    /** The chosen items, in the order they were chosen, that the list still has. */
    @NonNull
    private List<LibraryItem> chosenItems() {
        Map<String, LibraryItem> byKey = new java.util.HashMap<>();
        for (LibraryItem it : items) byKey.put(it.key, it);
        List<LibraryItem> out = new ArrayList<>();
        for (String k : selection.keys()) {
            LibraryItem it = byKey.get(k);
            if (it != null) out.add(it);
        }
        return out;
    }

    /** Every card the list shows now (kind chip, search and Shared filter applied), added to the choice. */
    private void chooseAll() {
        List<String> keys = new ArrayList<>();
        for (LibraryItem it : filter.apply(items)) keys.add(it.key);
        selection.addAll(keys);
        paintChoosing();
    }

    private void saveChosen() {
        LibraryActions.saveAllToGallery(requireContext(), chosenItems(), this::batchDone);
    }

    private void studioChosen() {
        List<LibraryItem> chosen = chosenItems();
        if (chosen.size() == 1 && LibraryActions.canOpenInStudio(chosen.get(0)) && OpenOnce.ok()) {
            LibraryActions.openInStudio(requireContext(), chosen.get(0));
        }
    }

    private void trashChosen() {
        final Context app = requireContext().getApplicationContext();
        LibraryActions.trashAll(requireContext(), chosenItems(), (message, changed, added) -> {
            trashedDone(app, message, changed, added);
            if (changed && isAdded()) setChoosing(false);
        });
    }

    /** Said after Move to Trash: one Undo puts back everything that move sent (one step per action). */
    private void trashedDone(@NonNull Context app, @NonNull String message, boolean changed, @NonNull List<TrashItem> added) {
        if (!isAdded()) {
            // The Library page went away while the move ran (the folder thread can be slow): still say what happened.
            (changed ? JoyToast.makeText(app, message, Toast.LENGTH_LONG) : JoyToast.error(app, message, Toast.LENGTH_LONG)).show();
            return;
        }
        if (changed) reload();
        View root = getView();
        if (!changed || added.isEmpty() || root == null) {
            JoyToast.error(requireContext(), message, Toast.LENGTH_LONG).show();
            return;
        }
        sayWithUndo(message, () -> LibraryActions.undoTrash(app, added, (m, ch) -> undone(app, m, ch)));
    }

    /** Our banner with Undo, for that one change and once: a second tap as it goes found the files gone and said so. */
    private void sayWithUndo(@NonNull String message, @NonNull Runnable undo) {
        final boolean[] pressed = {false};
        JoyBanner.show(requireActivity(), message, JoyBanner.Kind.INFO, JoyBanner.ACTION2_MS, getString(R.string.library_undo_trash), () -> {
            if (pressed[0]) return;
            pressed[0] = true;
            undo.run();
        });
    }

    /** The Undo bar outlives this page, so Undo has to work, and say so, after Back too (it closed the app: edge hunt 12-22). */
    private void undone(@NonNull Context app, @NonNull String message, boolean changed) {
        if (isAdded()) batchDone(message, changed);
        else JoyToast.makeText(app, message, Toast.LENGTH_LONG).show();
    }

    private void batchDone(@NonNull String message, boolean changed) {
        if (!isAdded()) return;
        JoyToast.makeText(requireContext(), message, Toast.LENGTH_LONG).show();
        if (changed) reload();
    }

    // ── drawing ─────────────────────────────────────────────────────────────

    private void render() {
        if (adapter == null) return;
        boolean recordings = filter.kind() == LibraryKind.RECORDINGS;
        boolean projects = filter.kind() == LibraryKind.PROJECTS, supplies = filter.kind() == LibraryKind.SUPPLIES;
        filter.look(items);
        if (!recordings) capture = null;
        if (!projects && !supplies) sub = null;
        final LibraryCapture.Source only = capture;
        final String chosenSub = sub;
        if (only != null) filter.setNarrowing(it -> LibraryCapture.of(it) == only);
        else if (projects && chosenSub != null) filter.setNarrowing(it -> LibraryFilter.hasTag(it, chosenSub));
        else if (supplies && chosenSub != null) filter.setNarrowing(it -> {
            SupplyGroup g = SupplyGroup.of(it);
            return g != null && g.name().equals(chosenSub);
        });
        else filter.setNarrowing(null);
        dock.subs.show(projects ? tagChips() : supplies ? supplyChips() : null, sub);
        dock.sources.show(recordings);
        dock.sources.setSelected(only);
        if (recordings) {
            Map<LibraryCapture.Source, Integer> bySource = new java.util.EnumMap<>(LibraryCapture.Source.class);
            int total = 0;
            for (LibraryItem it : items) {
                if (it.kind != LibraryKind.RECORDINGS || !filter.passesSharedAndSearch(it)) continue;
                total++;
                LibraryCapture.Source s = LibraryCapture.of(it);
                if (s != null) bySource.merge(s, 1, Integer::sum);
            }
            dock.sources.setCounts(total, bySource);
        }
        List<LibraryItem> shown = filter.apply(items);
        if (!filter.query().isEmpty()) {   // a card found by something its name does not say, says it
            for (int i = 0; i < shown.size(); i++) {
                String why = LibraryWords.why(requireContext(), filter, shown.get(i));
                if (why != null) shown.set(i, shown.get(i).withWhy(why));
            }
        }
        adapter.submit(LibrarySections.rows(shown, filter.sort() == LibraryFilter.Sort.NEWEST,
                LibraryFormat.startOfToday()), dense, filter.sort() == LibraryFilter.Sort.SIZE);
        Map<LibraryKind, Integer> counts = filter.counts(items);
        Set<LibraryKind> present = EnumSet.noneOf(LibraryKind.class);
        for (LibraryItem it : items) present.add(it.kind);
        dock.chips.setCounts(counts, filter.allCount(items), present);
        dock.paintShared(filter.shared());
        // On the Projects chip, however it was chosen, New project shows and the grid's floor
        // rises by it, so the last cards still scroll clear.
        int lift = dock.showNew(filter.kind()) + (recordings ? dock.sources.height() : 0)
                + dock.subs.height();
        list.setPadding(list.getPaddingLeft(), list.getPaddingTop(), list.getPaddingRight(), gridFloor + lift);

        String n = getResources().getQuantityString(R.plurals.library_count, shown.size(), shown.size());
        List<com.fadcam.ui.trash.TrashEntry> deleted = inTrash();
        if (!deleted.isEmpty()) {
            n = getString(R.string.library_meta, n, getString(R.string.library_find_in_trash, deleted.size()));
        }
        count.setText(complete ? (folderAway && shown.isEmpty() ? "" : n) : getString(R.string.library_count_reading, n));
        boolean nothing = shown.isEmpty() && complete;
        empty.setVisibility(nothing ? View.VISIBLE : View.GONE);
        if (nothing && folderAway) LibraryEmpty.paintAway(empty, () -> startActivity(
                com.fadcam.joyfolder.studio.JoyFolderSetupActivity.intent(requireContext())));
        else if (nothing) LibraryEmpty.paint(empty, filter, deleted.size(),
                () -> com.fadcam.ui.trash.RecentlyDeletedFragment.open(requireActivity(), deleted.get(0).key), this::showEverything);
    }

    private void showNotice(@NonNull LibrarySource.FolderState folder) {
        int words = folder == LibrarySource.FolderState.NOT_CHOSEN ? R.string.library_notice_no_folder
                : folder == LibrarySource.FolderState.UNREACHABLE ? R.string.library_notice_unreachable : 0;
        folderAway = folder == LibrarySource.FolderState.UNREACHABLE;
        notice.setVisibility(words == 0 ? View.GONE : View.VISIBLE);
        if (words != 0) notice.setText(words);
    }

    /** The Projects chip's second row: All, then every tag in use with how many projects carry it. */
    @Nullable
    private List<LibrarySubChips.Spec> tagChips() {
        Map<String, Integer> counts = filter.tagCounts(items);
        if (sub != null && !containsFolded(counts.keySet(), sub)) counts.put(sub, 0);   // never strand a choice
        if (counts.isEmpty()) return null;
        int all = 0;
        for (LibraryItem it : items) if (it.kind == LibraryKind.PROJECTS && filter.passesSharedAndSearch(it)) all++;
        List<LibrarySubChips.Spec> out = new ArrayList<>();
        out.add(new LibrarySubChips.Spec(null, "label", getString(R.string.library_tags_all), all,
                getString(R.string.library_tags_all_tip, all)));
        for (Map.Entry<String, Integer> e : counts.entrySet()) {
            out.add(new LibrarySubChips.Spec(e.getKey(), "label", e.getKey(), e.getValue(),
                    getResources().getQuantityString(R.plurals.library_tag_chip_tip, e.getValue(), e.getKey(), e.getValue())));
        }
        return out;
    }

    /** The Supplies chip's second row: All, then each shelf that holds anything (presets in packs included). */
    @Nullable
    private List<LibrarySubChips.Spec> supplyChips() {
        Map<SupplyGroup, Integer> counts = new java.util.EnumMap<>(SupplyGroup.class);
        int all = 0;
        for (LibraryItem it : items) {
            SupplyGroup g = SupplyGroup.of(it);
            if (g == null || !filter.passesSharedAndSearch(it)) continue;
            all++;
            counts.merge(g, 1, Integer::sum);
        }
        List<LibrarySubChips.Spec> out = new ArrayList<>();
        out.add(new LibrarySubChips.Spec(null, "category", getString(R.string.library_tags_all), all,
                getString(R.string.library_supply_all_tip, all)));
        for (SupplyGroup g : SupplyGroup.values()) {
            Integer n = counts.get(g);
            if ((n == null || n == 0) && !g.name().equals(sub)) continue;
            int k = n == null ? 0 : n;
            String label = getString(supplyLabel(g));
            out.add(new LibrarySubChips.Spec(g.name(), g.glyph, label, k,
                    getString(R.string.library_supply_chip_tip, label, k)));
        }
        return out.size() > 2 || sub != null ? out : null;   // one shelf alone needs no row
    }

    private static int supplyLabel(@NonNull SupplyGroup g) {
        switch (g) {
            case BRUSHES:  return R.string.library_supply_brushes;
            case PAPERS:   return R.string.library_supply_papers;
            case PALETTES: return R.string.library_supply_palettes;
            case LOOKS:    return R.string.library_supply_looks;
            case GRADES:   return R.string.library_supply_grades;
            case CAPTIONS: return R.string.library_supply_captions;
            case FONTS:    return R.string.library_supply_fonts;
            case PACKS:    return R.string.library_supply_packs;
            default:       return R.string.library_supply_other;
        }
    }

    private static boolean containsFolded(@NonNull java.util.Collection<String> keys, @NonNull String tag) {
        String f = LibraryFilter.fold(tag);
        for (String k : keys) if (LibraryFilter.fold(k).equals(f)) return true;
        return false;
    }

    /** Every tag on any project, each once: what the item sheet's Tags offers for picking. */
    @NonNull
    private List<String> allTags() {
        Map<String, String> byFold = new java.util.TreeMap<>();
        for (LibraryItem it : items) for (String t : it.tags) byFold.putIfAbsent(LibraryFilter.fold(t), t);
        return new ArrayList<>(byFold.values());
    }

    private void chooseKind(@Nullable LibraryKind kind) {
        if (kind != filter.kind()) { capture = null; sub = null; }   // a sub-filter belongs to the chip that offered it
        filter.setKind(kind);
        dock.chips.setSelected(kind);
        render();
        list.scrollToPosition(0);
    }

    private void showEverything() {
        dock.clearSearch();
        filter.setShared(LibraryFilter.Shared.ANY);
        chooseKind(null);
    }

    // ── acting ──────────────────────────────────────────────────────────────

    private void open(@NonNull LibraryItem it) {
        dock.hideKeyboard();
        if (!OpenOnce.ok()) return;
        if (!LibraryOpener.open(requireActivity(), it)) menu(it);
    }

    private void menu(@NonNull LibraryItem it) {
        dock.hideKeyboard();
        final Context app = requireContext().getApplicationContext();
        LibraryItemSheet.show(requireContext(), it, allTags(), new LibraryItemSheet.Listener() {
            @Override public void onTagsChanged(@NonNull ProjectTags tags) {
                if (!isAdded()) return;
                source.tagsChanged(tags);
                reload();
            }
            @Override public void onOpen(@NonNull LibraryItem item) {
                if (isAdded() && !LibraryOpener.open(requireActivity(), item)) {
                    JoyToast.error(requireContext(), R.string.library_open_failed, Toast.LENGTH_SHORT).show();
                }
            }
            @Override public void onDone(@NonNull String message, boolean changed) {
                if (!isAdded()) return;
                JoyToast.makeText(requireContext(), message, Toast.LENGTH_LONG).show();
                if (changed) reload();
            }
            @Override public void onTrashed(@NonNull String message, boolean changed, @NonNull List<TrashItem> added) {
                trashedDone(app, message, changed, added);
            }
            @Override public void onUndoable(@NonNull String message, @NonNull LibraryActions.Undo undo) {
                if (!isAdded()) return;
                reload();
                View root = getView();
                if (root == null) { JoyToast.makeText(requireContext(), message, Toast.LENGTH_LONG).show(); return; }
                // LIB-m3: one press takes the rename back, and everything that followed it
                sayWithUndo(message, () -> undo.run(app, (m, ch) -> undone(app, m, ch)));
            }
        });
    }

    private TextView sortBtn, viewBtn;

    /** Sort and view are always one tap away in the header, each a cycle that shows what it is now. */
    private void paintHeaderCycles() {
        LibraryFilter.Sort s = filter.sort();
        sortBtn.setText(s == LibraryFilter.Sort.NEWEST ? "schedule" : s == LibraryFilter.Sort.NAME ? "sort_by_alpha"
                : s == LibraryFilter.Sort.OLDEST ? "history" : "data_usage");
        SheetKit.label(sortBtn, getString(s == LibraryFilter.Sort.NEWEST ? R.string.library_sort_cycle_newest
                : s == LibraryFilter.Sort.NAME ? R.string.library_sort_cycle_name
                : s == LibraryFilter.Sort.OLDEST ? R.string.library_sort_cycle_oldest : R.string.library_sort_cycle_size));
        viewBtn.setText(dense ? "view_list" : "grid_view");
        SheetKit.label(viewBtn, getString(dense ? R.string.library_view_cycle_list : R.string.library_view_cycle_grid));
    }

    private void cycleSort() {
        LibraryFilter.Sort next = filter.sort().next();
        filter.setSort(next);
        LibraryPrefs.setSort(requireContext(), next);
        paintHeaderCycles();
        render();
        list.scrollToPosition(0);
    }

    private void cycleView() {
        dense = !dense;
        LibraryPrefs.setList(requireContext(), dense);
        fitSpans();
        paintHeaderCycles();
        render();
    }

    /** Cells at least the phone's size: two cards or one row on a phone, more on a wide window. */
    private void fitSpans() {
        if (list == null || grid == null) return;
        int inner = list.getWidth() - list.getPaddingLeft() - list.getPaddingRight();
        int widthDp = Math.round(inner / getResources().getDisplayMetrics().density);
        int spans = widthDp <= 0 ? (dense ? 1 : 2)
                : com.fadcam.ui.size.SizeClass.columns(widthDp, dense ? LIST_ROW_MIN_DP : CARD_MIN_DP, dense ? 1 : 2);
        // The span lookup reads the live count, so a new count needs only a fresh layout.
        if (grid.getSpanCount() != spans) grid.setSpanCount(spans);
    }

    private void options() {
        dock.hideKeyboard();
        LibraryOptionsSheet.show(requireContext(), new LibraryOptionsSheet.Listener() {
            @Override public void onTrash() {
                com.fadcam.ui.trash.RecentlyDeletedFragment.open(requireActivity());
            }
            @Override public void onClassic() { leaveFor(TAB_RECORDS); }
            @Override public void onClassicStudio() { leaveFor(TAB_STUDIO); }
            @Override public void onPastePicture() { pastePicture(); }
            @Override public void onDemoProject() { com.fadcam.ui.studio.DemoProject.open(requireActivity()); }
            @Override public void onPacks() { PackManagerSheet.show(requireContext(), () -> packPicker.launch(new String[]{"*/*"})); }
        });
    }

    /** A picture copied in another app goes where a share goes; with none, say what to do instead. */
    private void pastePicture() {
        android.net.Uri u = ClipboardPicture.find(requireContext());
        // A copied picture Android will not hand over (rare) reads to the person like an empty clipboard.
        if (u == null || !ClipboardPicture.fileIt(requireActivity(), u)) {
            JoyToast.selectFirst(requireContext(), R.string.library_paste_nothing,
                    android.widget.Toast.LENGTH_LONG).show();
        }
    }

    /** Out to a classic screen: the overlay closes and its tab shows. */
    private void leaveFor(int tab) {
        FragmentActivity a = requireActivity();
        OverlayNavUtil.dismiss(a);
        if (a instanceof MainActivity) ((MainActivity) a).openClassicTab(tab);
    }

    /** Keep the dock above the keyboard (KeyboardLift). */
    private static void liftDockOverKeyboard(@NonNull View root, @NonNull View dock) {
        ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
            dock.setTranslationY(-com.fadcam.ui.window.KeyboardLift.of(insets));
            return insets;
        });
    }
}
