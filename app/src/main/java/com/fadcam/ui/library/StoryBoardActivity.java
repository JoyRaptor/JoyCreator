package com.fadcam.ui.library;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.Log;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.fadcam.R;
import com.fadcam.joyfolder.JoyFolder;
import com.fadcam.joyfolder.StoryBoard;
import com.fadcam.joyfolder.StoryBoardSend;
import com.fadcam.joyfolder.android.JoyFolderHome;
import com.fadcam.joyfolder.android.SafJoyFs;
import com.fadcam.ui.dialogkit.JoyBanner;
import com.fadcam.ui.faditor.SheetKit;
import com.fadcam.ui.faditor.Studio;
import com.fadcam.ui.faditor.StudioDialog;
import com.fadcam.ui.faditor.ai.RoomChat;
import com.fadcam.ui.type.Type;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The Story Board (FLD-d, owner's picks locked 12-10: L1, H3 inverted, new top bar): plan a video before editing it.
 *
 * <p>Cards pinned from the Library (anything: recordings, clips, photos, pictures, drawings, sounds, documents) and
 * note cards, in story order on a named board; each card shows its place, hold and drag to move it. Tag chips show
 * one tag at a time; Search finds a card by its name, tags or note. The story strip along the bottom is the shape of
 * the rough cut, and Send to Studio makes it: a new project in that order with the notes as marks (the board stays).
 * The pinboard look is the default; the Library's flat cards are the alternative (FLD-d1).</p>
 *
 * <p>Top bar (FLD-d2): back, the board's name (tap: switch boards, New board), then Search, Send to Studio (Studio's
 * icon with an arrow) and Joybot rightmost, whose chat holds what the ⋮ used to (New board, Rename, Add a note, the
 * look, Delete board, Undo) and explains the board. Every change is one Undo step, offered as it happens and from
 * Joybot. Boards live in the Joy Creator folder (.joycreator/boards); a card never copies or changes its file.</p>
 */
public class StoryBoardActivity extends AppCompatActivity implements RoomChat.Room {

    private static final String TAG = "StoryBoard";
    /** Debug and doors: open on this board id. */
    public static final String EXTRA_BOARD = "storyboard_board";
    /** Opened from Detect: show Detect's own board (made the first time; owner's picks I3, J2). */
    public static final String EXTRA_DETECT = "storyboard_detect";

    private final Handler main = new Handler(Looper.getMainLooper());
    private final com.fadcam.joyfolder.StoryBoardSteps steps = new com.fadcam.joyfolder.StoryBoardSteps();

    /** True while one of Joybot's tools makes a change. */
    private boolean joybot;

    private <T> T asJoybot(@NonNull java.util.function.Supplier<T> change) {
        joybot = true;
        try { return change.get(); } finally { joybot = false; }
    }

    private FrameLayout root;
    private LinearLayout column, chipRow, searchBox;
    private TextView title, crumb, empty;
    private EditText search;
    private RecyclerView grid;
    private View top;
    private HorizontalScrollView chips;
    /** FLD-d3: the cork under the cards, and the note an empty pinboard shows. */
    private StoryBoardGround.Board ground;
    private StoryBoardGround.EmptyNote emptyNote;
    private StoryBoardStrip strip;
    private StoryBoardAdapter adapter;
    private ImageView joy;
    private RoomChat chat;

    private List<StoryBoard> boards = new ArrayList<>();
    /** The Library item behind each card, by board id, then card id. */
    private Map<String, Map<String, LibraryItem>> items = new HashMap<>();
    private Map<String, StoryBoardSend.Moment> moments = new HashMap<>();
    @Nullable private StoryBoard board;
    @Nullable private String tagShown;
    private String query = "";
    private StoryBoardLook look;
    private boolean loaded;
    /** Why there are no boards to show (the folder is out of reach), or null. */
    @Nullable private String trouble;
    /** Counts the changes made here: boards read from the folder before the last one are out of date. */
    private int edits;
    /** The open sheet and the open question: a second tap on the same thing must not open a second one. */
    @Nullable private android.app.Dialog sheet, asking;
    /** A board is on its way to Studio: a second tap must not make a second project. */
    private boolean sending;
    private static final String KEPT_BOARD = "board";
    /** FLD-d3: Send to Studio in the top bar, and when it gives its one short shake. */
    private ImageView sendButton;
    private final com.fadcam.joyfolder.StoryBoardNudge nudge = new com.fadcam.joyfolder.StoryBoardNudge();
    @Nullable private String sendingState;

    public static Intent intent(@NonNull Context c) {
        return new Intent(c, StoryBoardActivity.class);
    }

    /** Detect's door: its own board. */
    public static Intent detectIntent(@NonNull Context c) {
        return intent(c).putExtra(EXTRA_DETECT, true);
    }

    @Override
    protected void onCreate(@Nullable Bundle saved) {
        super.onCreate(saved);
        look = StoryBoardLook.of(this);
        build();
        chat = new RoomChat(this, this);
        String kept = saved == null ? null : saved.getString(KEPT_BOARD);   // made again (dark at sunset): the board that was open
        if (kept != null) load(kept);
        else load(getIntent().getStringExtra(EXTRA_BOARD), getIntent().getBooleanExtra(EXTRA_DETECT, false));
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle out) {
        super.onSaveInstanceState(out);
        if (board != null) out.putString(KEPT_BOARD, board.id);
    }

    // ── the screen ──────────────────────────────────────────────────────

    private void build() {
        root = new FrameLayout(this);
        column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        root.addView(column, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        top = topBar();
        column.addView(top);

        searchBox = new LinearLayout(this);
        searchBox.setPadding(dp(14), 0, dp(14), dp(6));
        search = new EditText(this);
        search.setSingleLine(true);
        search.setHint(R.string.storyboard_search_hint);
        search.setTextColor(Studio.INK);
        search.setHintTextColor(Studio.INK_FAINT);
        search.setBackground(LibraryViews.fill(Studio.RAISED, dp(99)));
        search.setPadding(dp(16), dp(10), dp(16), dp(10));
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(Editable s) { query = s.toString(); render(); }
        });
        searchBox.addView(search, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        searchBox.setVisibility(View.GONE);
        column.addView(searchBox);

        // The tag chips have their own strip of the frame's wood (FLD-d3): the cards slide under it, never under the chips alone.
        chips = new HorizontalScrollView(this);
        column.addView(chips);
        chips.setHorizontalScrollBarEnabled(false);
        chipRow = new LinearLayout(this);
        chipRow.setPadding(dp(14), dp(2), dp(14), dp(8));
        chips.addView(chipRow);

        FrameLayout body = new FrameLayout(this);
        grid = new RecyclerView(this);
        grid.setClipToPadding(false);
        grid.setClipChildren(false);
        grid.setPadding(dp(8), dp(6), dp(8), dp(24));
        grid.setLayoutManager(new GridLayoutManager(this, 2));
        ground = new StoryBoardGround.Board(this);
        grid.addItemDecoration(ground);
        grid.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override public void onScrolled(@NonNull RecyclerView rv, int dx, int dy) { ground.scrolled(dy); }
            @Override public void onScrollStateChanged(@NonNull RecyclerView rv, int state) {
                if (state == RecyclerView.SCROLL_STATE_IDLE) nudgeSend(false);
            }
        });
        // one light, upper left: a card's shadow falls on the card after it, so the earlier card is drawn later
        grid.setChildDrawingOrderCallback((n, i) -> n - 1 - i);
        grid.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> { if (r - l != or - ol) grid.post(this::fitColumns); });
        StoryBoardMaterials.of(this).tell(grid);
        adapter = new StoryBoardAdapter(new StoryBoardAdapter.Listener() {
            @Override public void onTap(@NonNull StoryBoard.Card card) { cardSheet(card); }
            @Override public void onHold(@NonNull StoryBoard.Card card) { cardSheet(card); }
            @Override public void onMoved(@NonNull StoryBoard.Card card, int place) { move(card, place); }
        });
        fitColumns();
        adapter.attach(grid);
        grid.setAdapter(adapter);
        body.addView(grid, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        emptyNote = new StoryBoardGround.EmptyNote(this);
        emptyNote.setVisibility(View.GONE);
        body.addView(emptyNote, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        empty = LibraryViews.line(this, 14f, Studio.INK_DIM, false, Type.REGULAR);
        empty.setSingleLine(false);
        empty.setGravity(Gravity.CENTER);
        empty.setLineSpacing(0, 1.2f);
        empty.setPadding(dp(32), 0, dp(32), dp(48));
        empty.setVisibility(View.GONE);
        body.addView(empty, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        column.addView(body, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        strip = new StoryBoardStrip(this);
        strip.setId(R.id.dialogkit_keep_clear);     // a banner shows above it, never over it
        strip.setVisibility(View.GONE);
        column.addView(strip);
        setContentView(root);
        paintGround();
    }

    /**
     * As many columns as fit the board as it is now: turned, or half of a split screen (FLD-d3, owner 12-29: two on an
     * upright phone, three when the person set three, more by itself where there is room).
     */
    private void fitColumns() {
        android.util.DisplayMetrics m = getResources().getDisplayMetrics();
        int width = grid.getWidth() > 0 ? grid.getWidth() : m.widthPixels;
        int cols = com.fadcam.joyfolder.StoryBoardFit.columns((int) (width / m.density), StoryBoardLook.three(this));
        ((GridLayoutManager) grid.getLayoutManager()).setSpanCount(cols);
        int cellW = (width - 2 * gridSide()) / cols;
        int cellH = look.pinboard
                ? StoryBoardCardView.sheetHeight(this, cellW - 2 * dp(StoryBoardCardView.SIDE)) + dp(StoryBoardCardView.ABOVE + StoryBoardCardView.BELOW)
                : Math.round(cellW * 1.05f);
        adapter.setSizes(cellH, cellW);
        padGrid();
    }

    private int gridSide() {
        return look.pinboard ? Math.round(4.5f * getResources().getDisplayMetrics().density) : dp(8);
    }

    private void padGrid() {
        int side = gridSide(), above = dp(look.pinboard ? 10 : 6);
        if (grid.getPaddingTop() == above && grid.getPaddingLeft() == side) return;
        boolean atTop = !grid.canScrollVertically(-1);
        grid.setPadding(side, above, side, dp(24));
        if (atTop) grid.scrollToPosition(0);   // or the first row stays where it was
    }

    @NonNull
    private View topBar() {
        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(dp(4), dp(8), dp(8), dp(6));
        top.addView(iconButton("arrow_back", getString(R.string.storyboard_back), v -> finish()));

        LinearLayout names = new LinearLayout(this);
        names.setOrientation(LinearLayout.VERTICAL);
        names.setPadding(dp(6), 0, dp(6), 0);
        // the arrow that says "more boards" stays beside the name, however short the name is
        LinearLayout titleRow = new LinearLayout(this) {
            private int most = -1;
            @Override protected void onMeasure(int ws, int hs) {
                if (getChildCount() == 2 && MeasureSpec.getMode(ws) != MeasureSpec.UNSPECIFIED) {
                    View arrow = getChildAt(1);
                    arrow.measure(MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
                    int w = Math.max(0, MeasureSpec.getSize(ws) - arrow.getMeasuredWidth());
                    if (w != most) ((TextView) getChildAt(0)).setMaxWidth(most = w);
                }
                super.onMeasure(ws, hs);
            }
        };
        titleRow.setGravity(Gravity.CENTER_VERTICAL);
        title = LibraryViews.line(this, 20f, Studio.INK, false, Type.BOLD);
        Type.display(title, Type.BOLD);
        com.fadcam.ui.WordFit.bigWhenItFits(title, 11f);   // large text on a small phone read "Story B..."
        titleRow.addView(title, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        TextView more = LibraryViews.glyph(this, 22f, Studio.INK_DIM);
        more.setText("expand_more");
        titleRow.addView(more);
        names.addView(titleRow);
        crumb = LibraryViews.line(this, 10f, Studio.INK_FAINT, true, Type.MEDIUM);
        com.fadcam.ui.WordFit.hideWhenCut(crumb, null);
        crumb.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);   // right to left with Latin words: under the title, not at the far side
        names.addView(crumb);
        names.setOnClickListener(v -> boardSheet());
        label(names, getString(R.string.storyboard_switch_tip));
        top.addView(names, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        top.addView(iconButton("search", getString(R.string.storyboard_search_tip), v -> toggleSearch()));
        ImageView send = new ImageView(this);
        send.setImageResource(com.fadcam.studiokit.R.drawable.ic_send_to_studio);
        send.setImageTintList(android.content.res.ColorStateList.valueOf(
                androidx.core.content.ContextCompat.getColor(this, R.color.s_room_studio)));
        send.setPadding(dp(8), dp(8), dp(8), dp(8));
        send.setContentDescription(getString(R.string.room_send_button));
        label(send, getString(R.string.storyboard_send_tip));
        send.setOnClickListener(v -> sendToStudio());
        send.setBackground(LibraryViews.pressable(0x00000000, dp(99)));
        top.addView(send, new LinearLayout.LayoutParams(dp(44), dp(44)));
        sendButton = send;

        joy = new ImageView(this);
        joy.setImageResource(R.drawable.joybot_neutral);
        joy.setBackgroundResource(R.drawable.joybot_orb);
        joy.setImageTintList(android.content.res.ColorStateList.valueOf(Studio.INK));
        int jp = dp(7);
        joy.setPadding(jp, jp, jp, jp);
        label(joy, getString(R.string.storyboard_joybot_tip));
        joy.setContentDescription(getString(R.string.storyboard_joybot_tip));
        com.fadcam.ui.lobby.arrival.JoybotOpen.markButton(joy);
        joy.setOnClickListener(v -> openJoybot());
        LinearLayout.LayoutParams jlp = new LinearLayout.LayoutParams(dp(40), dp(40));
        jlp.setMarginStart(dp(6));
        top.addView(joy, jlp);
        return top;
    }

    private void paintGround() {
        boolean pin = look.pinboard;
        root.setBackgroundColor(look.ground);
        // FLD-d3: the frame's upper rail behind the title and the doors; the cork is the grid's own (StoryBoardGround)
        top.setBackground(pin ? new StoryBoardGround.Wood(this, true, 0) : null);
        if (pin) StoryBoardMaterials.of(this).tell(top);
        searchBox.setBackgroundColor(pin ? 0xFF1E130C : 0x00000000);
        if (pin) chips.setBackground(new StoryBoardGround.Wood(this, true, 47));
        else chips.setBackgroundColor(look.ground);
        if (pin) StoryBoardMaterials.of(this).tell(chips);
        chipRow.setPadding(dp(14), dp(pin ? 7 : 2), dp(14), dp(pin ? 9 : 8));
        ground.on = pin;
        grid.invalidate();
        getWindow().setStatusBarColor(pin ? 0xFF1D120B : Studio.GROUND);
        getWindow().setNavigationBarColor(pin ? 0xFF17100B : Studio.GROUND);
    }

    // ── loading and drawing ────────────────────────────────────────────

    private void load(@Nullable String wantId) {
        load(wantId, false);
    }

    private void load(@Nullable String wantId, boolean detect) {
        final Context app = getApplicationContext();
        final int at = edits;
        final Map<String, java.util.Set<String>> known = new HashMap<>();   // the cards each board has now
        for (StoryBoard b : boards) {
            java.util.Set<String> ids = new java.util.HashSet<>();
            for (StoryBoard.Card c : b.cards()) ids.add(c.id);
            known.put(b.id, ids);
        }
        JoyFolderHome.io().execute(() -> {
            StoryBoardData.Loaded l = StoryBoardData.load(app, detect);
            main.post(() -> {
                if (isFinishing() || isDestroyed()) return;
                if (edits != at) {   // a change was made while the boards were read: its save is in line before this second reading
                    for (StoryBoard read : l.boards) {   // and has none of what was pinned from elsewhere before it
                        StoryBoard mine = find(read.id);
                        java.util.Set<String> ids = known.get(read.id);
                        if (mine == null || ids == null) continue;
                        int had = mine.cards().size();
                        if (mine.adopt(read, ids) > 0) say(full());
                        if (mine.cards().size() > had) save(mine);
                    }
                    load(wantId, detect);
                    return;
                }
                // The board on the screen, not the one asked for when the reading began: another may have been picked since.
                String open = board == null ? null : board.id;
                loaded = true;
                boards = l.boards;
                if (l.error != null) {
                    board = null;
                    trouble = getString("folder".equals(l.error) ? R.string.storyboard_no_folder : R.string.storyboard_not_read);
                    render();
                    return;
                }
                trouble = null;
                keepTakenOff(l);
                items = l.items;
                moments = l.moments;
                String id = open != null ? open : l.detect != null ? l.detect.id
                        : wantId != null ? wantId : StoryBoardLook.lastBoard(this);
                board = find(id);
                if (board == null && !boards.isEmpty()) board = boards.get(boards.size() - 1);
                if (board != null) StoryBoardLook.setLastBoard(this, board.id);
                Log.i(TAG, "shown " + boards.size() + " boards; " + (board == null ? "none" : board.name + ", "
                        + board.cards().size() + " cards"));
                render();
                lengths(app, l.items);
                grid.removeCallbacks(fitsNudge);
                grid.postDelayed(fitsNudge, 1500);
            });
        });
    }

    /** Films whose length is not known yet are measured after the board is up; the cards then say it. */
    private void lengths(@NonNull Context app, @NonNull Map<String, Map<String, LibraryItem>> read) {
        final List<LibraryItem> films = new ArrayList<>();   // listed here: the maps are this thread's
        for (Map<String, LibraryItem> b : read.values()) {
            for (LibraryItem it : b.values()) if (it.isVideo() && it.durationMs <= 0) films.add(it);
        }
        if (films.isEmpty()) return;
        Thread t = new Thread(() -> {
            if (!StoryBoardData.measure(app, films, () -> !isFinishing() && !isDestroyed())) return;
            main.post(() -> {
                if (items != read || isFinishing() || isDestroyed()) return;   // read again meanwhile: that reading has them
                items = StoryBoardData.withLengths(app, read);
                Log.i(TAG, "film lengths measured");
                render();
            });
        }, "storyboard-lengths");
        t.setPriority(Thread.MIN_PRIORITY);
        t.start();
    }

    /** Cards taken off can come back with Undo: what is known about them is kept, as a new reading no longer looks for it. */
    private void keepTakenOff(@NonNull StoryBoardData.Loaded l) {
        java.util.Set<String> snapshots = new java.util.HashSet<>();
        for (StoryBoard b : l.boards) {
            for (StoryBoard.Card c : b.cards()) if (c.snapshot != null) snapshots.add(c.snapshot);
            Map<String, LibraryItem> had = items.get(b.id);
            if (had == null) continue;
            Map<String, LibraryItem> now = l.items.computeIfAbsent(b.id, k -> new HashMap<>());
            for (Map.Entry<String, LibraryItem> e : had.entrySet()) {
                if (b.card(e.getKey()) == null) now.put(e.getKey(), e.getValue());
            }
        }
        for (Map.Entry<String, StoryBoardSend.Moment> e : moments.entrySet()) {
            if (!snapshots.contains(e.getKey())) l.moments.put(e.getKey(), e.getValue());
        }
    }

    /** The Library items behind the open board's cards, by card id. */
    @NonNull
    private Map<String, LibraryItem> shownItems() {
        Map<String, LibraryItem> mine = board == null ? null : items.get(board.id);
        return mine == null ? Collections.emptyMap() : mine;
    }

    @Nullable
    private StoryBoard find(@Nullable String id) {
        if (id == null) return null;
        for (StoryBoard b : boards) if (b.id.equals(id)) return b;
        return null;
    }

    private void render() {
        if (!loaded) return;
        renderBar();
        renderChips();
        final Map<String, LibraryItem> items = shownItems();
        if (board == null || trouble != null) {
            adapter.show(emptyBoard(), Collections.emptyList(), items, look, false);
            strip.setVisibility(View.GONE);
            showEmpty(trouble != null ? trouble : getString(R.string.storyboard_none_yet), true);
            return;
        }
        List<StoryBoard.Card> shown = new ArrayList<>();
        for (StoryBoard.Card c : board.cards()) {
            if (!StoryBoardSend.hasTag(c, tagShown)) continue;
            if (!StoryBoardSend.matches(c, StoryBoardAdapter.shownName(this, c, items.get(c.id)), query)) continue;
            shown.add(c);
        }
        boolean filtered = tagShown != null || !query.trim().isEmpty();
        adapter.show(board, shown, items, look, filtered);
        strip.show(board, items, look, this::scrollTo);
        if (board.cards().isEmpty()) showEmpty(getString(R.string.storyboard_empty_board), false);
        else if (shown.isEmpty()) showEmpty(getString(R.string.storyboard_nothing_found), true);
        else {
            empty.setVisibility(View.GONE);
            emptyNote.setVisibility(View.GONE);
        }
    }

    private StoryBoard emptyBoard() {
        return com.fadcam.joyfolder.StoryBoard.parse(("{\"format\":\"joy-storyboard\",\"version\":1,\"id\":\"none\","
                + "\"name\":\"\",\"created\":0,\"cards\":[]}").getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    private void renderBar() {
        title.setText(board == null ? getString(R.string.storyboard_title) : board.name);
        crumb.setText(getResources().getQuantityString(R.plurals.storyboard_crumb, boards.size(), boards.size()));
    }

    private void renderChips() {
        chipRow.removeAllViews();
        if (board == null) return;
        List<String> tags = board.tags();
        if (tagShown != null && !containsIgnoreCase(tags, tagShown)) tagShown = null;
        chipRow.addView(chip(getString(R.string.storyboard_all), tagShown == null, v -> { tagShown = null; render(); }));
        for (String t : tags) {
            final String tag = t;
            boolean on = tag.equalsIgnoreCase(tagShown == null ? "" : tagShown);
            chipRow.addView(chip("#" + t, on, v -> { tagShown = on ? null : tag; render(); }));
        }
        View add = chip(getString(R.string.storyboard_add_tag_chip), false, v -> {
            if (board.cards().isEmpty()) {
                say(getString(R.string.storyboard_tag_needs_card));
                return;
            }
            say(getString(R.string.storyboard_tag_how));
        });
        chipRow.addView(add);
    }

    private static boolean containsIgnoreCase(List<String> list, String s) {
        for (String t : list) if (t.equalsIgnoreCase(s)) return true;
        return false;
    }

    @NonNull
    private TextView chip(@NonNull String words, boolean on, @NonNull View.OnClickListener l) {
        TextView t = LibraryViews.line(this, 12f, on ? 0xFF050507 : look.pinboard ? 0xFF3A2C1E : Studio.INK_DIM, true, Type.MEDIUM);
        t.setText(words);
        t.setPadding(dp(12), dp(7), dp(12), dp(7));
        // on the pinboard the chips are the things to press, so they alone are smooth pills, a little above the cork
        // on the pinboard they are paper labels on the wood: cream card with dark ink, the chosen one in the stickers' blue
        if (look.pinboard) t.setBackground(LibraryViews.pressable(on ? 0xFF5CC3D2 : 0xFFE9DFC9, dp(4)));
        else t.setBackground(LibraryViews.pressable(on ? Studio.ARMED : Studio.RAISED, dp(99)));
        if (look.pinboard) t.setElevation(dp(2));
        t.setOnClickListener(l);
        t.setSelected(on);
        label(t, words);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMarginEnd(dp(8));
        t.setLayoutParams(lp);
        return t;
    }

    /** @param bare on the pinboard: only the note (a search that found nothing, no board), not the bare board round it */
    private void showEmpty(@NonNull String words, boolean bare) {
        if (look.pinboard) {   // FLD-d3: a sticky note says it
            emptyNote.say(words, bare);
            emptyNote.setVisibility(View.VISIBLE);
            empty.setVisibility(View.GONE);
            return;
        }
        emptyNote.setVisibility(View.GONE);
        empty.setText(words);
        empty.setTextColor(Studio.INK_DIM);
        empty.setVisibility(View.VISIBLE);
    }

    private void scrollTo(@NonNull StoryBoard.Card card) {
        if (tagShown != null || !query.isEmpty()) {
            tagShown = null;
            query = "";
            search.setText("");
            render();
        }
        int place = board == null ? 0 : board.placeOf(card.id);
        if (place > 0) grid.smoothScrollToPosition(place - 1);
    }

    private void toggleSearch() {
        boolean show = searchBox.getVisibility() != View.VISIBLE;
        searchBox.setVisibility(show ? View.VISIBLE : View.GONE);
        android.view.inputmethod.InputMethodManager im =
                (android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (show) {
            search.requestFocus();
            if (im != null) im.showSoftInput(search, 0);
        } else {
            search.setText("");
            if (im != null) im.hideSoftInputFromWindow(search.getWindowToken(), 0);
        }
    }

    // ── changes: each one is one undo step ──────────────────────────────

    /** Runs one change on the open board: keeps a copy for Undo, saves, redraws, says it (with Undo). */
    private boolean change(@NonNull String said, @NonNull Change c) {
        if (board == null) return false;
        StoryBoard before = board.copy();
        if (!c.apply(board)) return false;
        steps.did(before, board, said, joybot);
        save(board);
        render();
        sayWithWayBack(said, false);
        return true;
    }

    private interface Change { boolean apply(@NonNull StoryBoard b); }

    private void save(@NonNull StoryBoard b) {
        edits++;
        final Context app = getApplicationContext();
        final StoryBoard copy = b.copy();
        JoyFolderHome.io().execute(() -> {
            if (!StoryBoardData.save(app, copy)) main.post(() -> say(getString(R.string.storyboard_not_saved)));
        });
    }

    /** Undo or Redo, and the way back from it. False = there was nothing to do. */
    private boolean press(boolean redo) {
        com.fadcam.joyfolder.StoryBoardSteps.Step step = steps.next(redo, this::find);
        StoryBoard to = step == null ? null : steps.press(redo, this::find);
        if (to == null) {
            if (step != null) {   // no room beside what was pinned since: the step is kept
                com.fadcam.ui.dialogkit.JoyToast.makeText(this, getString(R.string.storyboard_undo_full, StoryBoard.MAX_CARDS),
                        android.widget.Toast.LENGTH_LONG).show();
            }
            return false;
        }
        for (int i = 0; i < boards.size(); i++) {
            if (boards.get(i).id.equals(to.id)) { boards.set(i, to); break; }
        }
        board = to;
        save(to);
        render();
        sayWithWayBack(redo ? step.said : getString(R.string.storyboard_undone), !redo);
        return true;
    }

    /**
     * Our banner with the way back from what was just done: its Undo, or Redo after an Undo. The button is for that one
     * step: a second tap as the banner goes does not take the change before it too.
     */
    private void sayWithWayBack(@NonNull String words, boolean redo) {
        final com.fadcam.joyfolder.StoryBoardSteps.Step its = steps.next(redo, this::find);
        // after the frame that draws the change: the banner sits above the strip, which may only just have come or gone
        main.post(() -> JoyBanner.show(this, words, JoyBanner.Kind.INFO, JoyBanner.ACTION2_MS,
                getString(redo ? R.string.storyboard_redo : R.string.storyboard_undo),
                () -> { if (its != null && steps.next(redo, this::find) == its) press(redo); }));
    }

    private void move(@NonNull StoryBoard.Card card, int place) {
        change(getString(R.string.storyboard_moved, place), b -> b.move(card.id, place));
    }

    private void cardSheet(@NonNull StoryBoard.Card card) {
        if (board == null || open(sheet)) return;
        LibraryItem it = shownItems().get(card.id);
        sheet = StoryBoardSheets.card(this, card, board.placeOf(card.id), it, StoryBoardAdapter.shownName(this, card, it),
                new StoryBoardSheets.CardActions() {
                    @Override public void open(@NonNull StoryBoard.Card c) {
                        LibraryItem li = shownItems().get(c.id);
                        if (li != null && !LibraryOpener.open(StoryBoardActivity.this, li)) say(getString(R.string.storyboard_cannot_open));
                    }
                    @Override public void note(@NonNull StoryBoard.Card c) { editNote(c); }
                    @Override public void addTag(@NonNull StoryBoard.Card c) {
                        ask(R.string.storyboard_add_tag, R.string.storyboard_tag_hint, null,
                                StoryBoard.MAX_TAG, false, false, words -> {
                                    String t = words.startsWith("#") ? words.substring(1).trim() : words;
                                    change(getString(R.string.storyboard_tagged, t), b -> b.tag(c.id, t));
                                });
                    }
                    @Override public void removeTag(@NonNull StoryBoard.Card c, @NonNull String tag) {
                        change(getString(R.string.storyboard_untagged, tag), b -> b.untag(c.id, tag));
                    }
                    @Override public void takeOff(@NonNull StoryBoard.Card c) {
                        change(getString(R.string.storyboard_taken_off), b -> b.remove(c.id));
                    }
                });
    }

    private static boolean open(@Nullable android.app.Dialog d) {
        return d != null && d.isShowing();
    }

    private void ask(int title, int hint, @Nullable String start, int max, boolean lines, boolean mayBeEmpty,
                     @NonNull StoryBoardSheets.Text done) {
        if (!open(asking)) asking = StoryBoardSheets.ask(this, title, hint, start, max, lines, mayBeEmpty, done);
    }

    private void editNote(@NonNull StoryBoard.Card card) {
        ask(card.kind == StoryBoard.Kind.NOTE ? R.string.storyboard_edit_note : R.string.storyboard_card_note_title,
                R.string.storyboard_note_hint, card.note, StoryBoard.MAX_NOTE, true, true,
                words -> change(getString(R.string.storyboard_note_saved), b -> b.setNote(card.id, words)));
    }

    private void newNote() {
        if (board == null) {
            say(getString(R.string.storyboard_none_yet));
            return;
        }
        if (board.isFull()) {
            say(full());
            return;
        }
        ask(R.string.storyboard_new_note, R.string.storyboard_note_hint, null, StoryBoard.MAX_NOTE, true, false,
                words -> change(getString(R.string.storyboard_note_added), b -> b.addNote(words, 0) != null));
    }

    @NonNull
    private String full() {
        return getString(R.string.storyboard_full, StoryBoard.MAX_CARDS);
    }

    private void boardSheet() {
        if (!loaded || open(sheet)) return;
        sheet = StoryBoardSheets.boards(this, boards, board == null ? null : board.id, StoryBoardLook.three(this), new StoryBoardSheets.BoardPick() {
            @Override public void pick(@NonNull StoryBoard b) { showBoard(b); }
            @Override public void newBoard() { askNewBoard(); }
            @Override public void across(boolean three) {
                StoryBoardLook.setThree(StoryBoardActivity.this, three);
                fitColumns();
                render();
                say(getString(three ? R.string.storyboard_across_now_three : R.string.storyboard_across_now_two));
            }
        });
    }

    private void showBoard(@NonNull StoryBoard picked) {
        StoryBoard b = find(picked.id);   // the boards may have been read again while the sheet was open
        if (b == null) return;
        board = b;
        tagShown = null;
        StoryBoardLook.setLastBoard(this, b.id);
        render();
        grid.scrollToPosition(0);
    }

    private void askNewBoard() {
        ask(R.string.storyboard_new_board, R.string.storyboard_name_hint, null, StoryBoard.MAX_NAME, false, false, this::makeBoard);
    }

    private void makeBoard(@NonNull String name) {
        final Context app = getApplicationContext();
        JoyFolderHome.io().execute(() -> {
            StoryBoard b = StoryBoardData.create(app, name);
            main.post(() -> {
                if (isFinishing() || isDestroyed()) return;
                if (b == null) { say(getString(R.string.storyboard_not_saved)); return; }
                if (trouble != null) { load(b.id); return; }   // the folder is back, and the other boards with it
                if (find(b.id) == null) boards.add(b);
                showBoard(b);
                say(getString(R.string.storyboard_board_made, b.name));
            });
        });
    }

    private void askRename() {
        if (board == null) return;
        ask(R.string.storyboard_rename, R.string.storyboard_name_hint, board.name, StoryBoard.MAX_NAME, false, false, this::rename);
    }

    private boolean rename(@NonNull String name) {
        return change(getString(R.string.storyboard_renamed, StoryBoard.cleanName(name)), b -> b.rename(name));
    }

    private void askDelete() {
        if (board == null) return;
        final StoryBoard b = board;
        StudioDialog.danger(this)
                .setTitle(getString(R.string.storyboard_delete_title, b.name))
                .setMessage(R.string.storyboard_delete_message)
                .setNegativeButton(R.string.btn_cancel, null)
                .setPositiveButton(R.string.storyboard_delete, (d, w) -> delete(b))
                .show();
    }

    private void delete(@NonNull StoryBoard b) {
        final Context app = getApplicationContext();
        JoyFolderHome.io().execute(() -> {
            boolean ok = StoryBoardData.delete(app, b);
            main.post(() -> {
                if (isFinishing() || isDestroyed()) return;
                if (!ok) { say(getString(R.string.storyboard_not_saved)); return; }
                boards.removeIf(x -> x.id.equals(b.id));   // by id: read again since the question was asked, it is another object
                steps.forget(b.id);
                if (board == null || board.id.equals(b.id)) board = boards.isEmpty() ? null : boards.get(boards.size() - 1);
                StoryBoardLook.setLastBoard(this, board == null ? null : board.id);
                render();
                say(getString(R.string.storyboard_deleted, b.name));
            });
        });
    }

    private void setLook(boolean pinboard) {
        StoryBoardLook.setPinboard(this, pinboard);
        look = StoryBoardLook.of(this);
        paintGround();
        fitColumns();
        render();
    }

    // ── Send to Studio (pick G2) ─────────────────────────────────────────

    @NonNull
    private String sendToStudio() {
        if (board == null) return say(getString(R.string.storyboard_none_yet));
        final Map<String, StoryBoardSend.Moment> found = moments;
        final StoryBoard sent = board;
        final StoryBoardSend.Plan hoped = StoryBoardSend.plan(sent, found::get);
        if (hoped.isEmpty()) return say(whyNothing(hoped));
        final Context app = getApplicationContext();
        final StoryBoard copy = sent.copy();
        if (!sending) JoyFolderHome.io().execute(() -> {     // a film can have gone since this board was opened
            final Map<String, StoryBoardSend.Moment> there = StoryBoardData.stillThere(app, found);
            final StoryBoard now = StoryBoardData.lookAgain(app, copy);
            main.post(() -> {
                if (isFinishing() || isDestroyed()) return;
                StoryBoardSend.Plan plan = StoryBoardSend.plan(now, there::get);
                if (plan.isEmpty()) {
                    sending = false;
                    say(whyNothing(plan));
                } else send(now.name, plan);
            });
        });
        sending = true;
        sendingState = stateOf(sent);
        return getResources().getQuantityString(R.plurals.storyboard_sending, hoped.pieces.size(), hoped.pieces.size());
    }

    @NonNull
    private String whyNothing(@NonNull StoryBoardSend.Plan plan) {
        return plan.leftOut > 0
                ? getResources().getQuantityString(R.plurals.storyboard_send_left_out, plan.leftOut, plan.leftOut)
                : getString(R.string.storyboard_send_nothing);
    }

    private void send(@NonNull String name, @NonNull StoryBoardSend.Plan plan) {
        final Context app = getApplicationContext();
        JoyFolderHome.io().execute(() -> {
            ArrayList<Uri> uris = new ArrayList<>();
            JoyFolder jf = JoyFolderHome.open(app);
            SafJoyFs saf = jf == null ? null : JoyFolderHome.fsOf(jf);
            if (saf != null) {
                for (StoryBoardSend.Piece p : plan.pieces) {
                    try {
                        Uri u = p.rel != null ? saf.documentUri(p.rel) : recordingUri(p.uri);
                        if (u != null) uris.add(u);
                    } catch (Exception e) {
                        Log.w(TAG, "not sent: " + p, e);
                    }
                }
            }
            main.post(() -> {
                if (isFinishing() || isDestroyed()) return;
                if (uris.size() != plan.pieces.size()) {
                    sending = false;
                    say(getString(R.string.storyboard_send_failed));
                    return;
                }
                ArrayList<String> marks = new ArrayList<>();
                for (StoryBoardSend.Mark m : plan.marks) marks.add(m.encode());
                Intent i = new Intent(this, com.fadcam.ui.faditor.FaditorEditorActivity.class)
                        .putParcelableArrayListExtra(com.fadcam.ui.faditor.FaditorEditorActivity.EXTRA_START_SHARED, uris)
                        .putExtra(com.fadcam.ui.faditor.FaditorEditorActivity.EXTRA_START_NAME, name)
                        .putStringArrayListExtra(com.fadcam.ui.faditor.FaditorEditorActivity.EXTRA_START_MARKS, marks);
                Log.i(TAG, "send " + uris.size() + " files, " + marks.size() + " marks, left out " + plan.leftOut
                        + " (" + (plan.pieces.size() - plan.files.size()) + " recordings from Detect)");
                if (plan.leftOut > 0) {
                    say(getResources().getQuantityString(R.plurals.storyboard_send_left_out, plan.leftOut, plan.leftOut));
                }
                if (board != null && sendingState != null) {   // the board as it went: no shake until it changes again
                    getSharedPreferences(StoryBoardLook.PREFS, MODE_PRIVATE).edit().putString(SENT + board.id, sendingState).apply();
                }
                startActivity(i);
            });
        });
    }

    // -- the next step, said once (FLD-d3) --

    private static final String SENT = "sent_";
    private final Runnable fitsNudge = () -> { if (!isFinishing() && !isDestroyed()) nudgeSend(true); };

    @NonNull
    private static String stateOf(@NonNull StoryBoard b) {
        return b.id + ":" + java.util.Arrays.hashCode(b.toBytes());
    }

    /**
     * The board seems done: the person has scrolled to the end of the whole of it. Then the Send to Studio button gives
     * one short shake, once for each state of the board, and never with reduced motion ({@code StoryBoardNudge}).
     */
    private void nudgeSend(boolean fits) {
        if (board == null || sendButton == null || sending) return;
        boolean whole = tagShown == null && query.trim().isEmpty();
        // a board that fits the screen whole (a tablet) has no end to scroll to: it is asked once it has been looked at
        boolean end = fits ? !grid.canScrollVertically(-1) : grid.canScrollVertically(-1);
        if (!whole || !end || grid.canScrollVertically(1)) return;
        int pieces = 0;
        for (StoryBoard.Card c : board.cards()) if (c.kind != StoryBoard.Kind.NOTE) pieces++;
        String sent = getSharedPreferences(StoryBoardLook.PREFS, MODE_PRIVATE).getString(SENT + board.id, null);
        if (!nudge.shake(stateOf(board), sent, pieces, true, com.fadcam.ui.motion.Motion.reduced(this))) return;
        Log.i(TAG, "send button shakes");
        android.animation.ObjectAnimator a = android.animation.ObjectAnimator.ofFloat(sendButton, View.ROTATION, 0, -14, 11, -7, 4, 0);
        a.setDuration(520);
        a.start();
    }

    /** Detect keeps a recording as a content or file link, or (older rows) a bare path. */
    @Nullable
    private static Uri recordingUri(@Nullable String s) {
        if (s == null || s.isEmpty()) return null;
        if (s.startsWith("/")) return Uri.fromFile(new java.io.File(s));
        return Uri.parse(s);
    }

    // ── Joybot (FLD-d2) ───────────────────────────────────────────────────

    private void openJoybot() {
        Intent i = new Intent(this, com.fadcam.ui.faditor.ai.ChatAssistantActivity.class)
                .putExtra(com.fadcam.ui.faditor.ai.ChatAssistantActivity.EXTRA_ROOM, "STORYBOARD");
        chat.open(joy, i, 0f);
    }

    @Nullable @Override public View workArea() { return column; }

    @Override public void afterStep() { render(); }

    private final StoryBoardHands.Board hands = new StoryBoardHands.Board() {
        @Override public boolean hasBoard() { return board != null; }
        @NonNull @Override public String name() { return board == null ? "" : board.name; }
        @Override public int boardCount() { return boards.size(); }
        @Override public int cardCount() { return board == null ? 0 : board.cards().size(); }
        @NonNull @Override public String look() { return look.pinboard ? "pinboard" : "cards"; }

        @NonNull @Override public String newBoard(@Nullable String name) {
            makeBoard(name == null || name.trim().isEmpty() ? getString(R.string.library_board_default_name) : name.trim());
            return getString(R.string.storyboard_board_made, name == null ? getString(R.string.library_board_default_name) : name.trim());
        }

        @NonNull @Override public String rename(@NonNull String name) {
            if (board == null || StoryBoard.cleanName(name).isEmpty()) return getString(R.string.storyboard_none_yet);
            asJoybot(() -> StoryBoardActivity.this.rename(name));   // false: it has that name already
            return getString(R.string.storyboard_renamed, StoryBoard.cleanName(name));
        }

        @NonNull @Override public String askRename() {
            StoryBoardActivity.this.askRename();
            return getString(R.string.storyboard_type_name);
        }

        @NonNull @Override public String addNote(@NonNull String words) {
            if (board == null) return getString(R.string.storyboard_none_yet);
            if (board.isFull()) return full();
            asJoybot(() -> change(getString(R.string.storyboard_note_added), b -> b.addNote(words, 0) != null));
            return getString(R.string.storyboard_note_added);
        }

        @NonNull @Override public java.util.List<String> cards(@NonNull java.util.List<String> lines) throws com.fadcam.joyfolder.StoryBoardLines.Refused {
            if (board == null) return new ArrayList<>();
            java.util.function.Function<StoryBoard.Card, String> name = c -> StoryBoardAdapter.shownName(StoryBoardActivity.this, c, shownItems().get(c.id));
            StoryBoard after = board.copy();
            java.util.List<String> said = com.fadcam.joyfolder.StoryBoardLines.run(after, lines, name);   // a line that can't be done throws here
            if (!java.util.Arrays.equals(after.toBytes(), board.toBytes())) {
                asJoybot(() -> change(android.text.TextUtils.join(" ", said), b -> {
                    try { com.fadcam.joyfolder.StoryBoardLines.run(b, lines, name); return true; }
                    catch (com.fadcam.joyfolder.StoryBoardLines.Refused e) { return false; }
                }));
            }
            return said;
        }

        @NonNull @Override public String askNote() {
            newNote();
            return getString(R.string.storyboard_type_note);
        }

        @NonNull @Override public String switchTo(@NonNull String name) {
            for (StoryBoard b : boards) {
                if (b.name.equalsIgnoreCase(name.trim())) { showBoard(b); return getString(R.string.storyboard_showing, b.name); }
            }
            return getString(R.string.storyboard_no_such_board, name);
        }

        @NonNull @Override public String askToDelete() {
            if (board == null) return getString(R.string.storyboard_none_yet);
            askDelete();
            return getString(R.string.storyboard_delete_asked);
        }

        @NonNull @Override public String setLook(boolean pinboard) {
            StoryBoardActivity.this.setLook(pinboard);
            return getString(pinboard ? R.string.storyboard_look_pinboard : R.string.storyboard_look_cards);
        }

        @NonNull @Override public String send() { return sendToStudio(); }

        @Nullable @Override public String undo(boolean redo, @NonNull com.fadcam.ui.faditor.ai.joybot.his.WhoseStep gate) {
            com.fadcam.joyfolder.StoryBoardSteps.Step top = steps.next(redo, StoryBoardActivity.this::find);
            if (top == null || !gate.may(top, top.joybot, top.said)) return null;
            return press(redo) ? top.said : null;
        }

        @NonNull @Override public String describe() {
            StringBuilder s = new StringBuilder();
            if (board == null) return "No board yet. Boards: none.";
            s.append("Board \"").append(board.name).append("\", ").append(board.cards().size()).append(" cards in story order:\n");
            int n = 0;
            for (StoryBoard.Card c : board.cards()) {
                n++;
                s.append(n).append(". ").append(c.kind == StoryBoard.Kind.NOTE ? "Note: " : "")
                        .append(StoryBoardAdapter.shownName(StoryBoardActivity.this, c, shownItems().get(c.id)));
                if (c.missing) s.append(" (file missing)");
                if (c.kind != StoryBoard.Kind.NOTE && c.note != null) s.append(" (note: ").append(c.note).append(')');
                if (!c.tags.isEmpty()) s.append(" #").append(android.text.TextUtils.join(" #", c.tags));
                s.append('\n');
            }
            s.append("Other boards:");
            for (StoryBoard b : boards) if (b != board) s.append(" \"").append(b.name).append('"');
            s.append(". Look: ").append(look()).append('.');
            return s.toString();
        }
    };

    // ── life ─────────────────────────────────────────────────────────────

    @Override
    protected void onResume() {
        super.onResume();
        sending = false;
        StoryBoardHands.attach(hands);
        chat.onResume();
    }

    @Override
    protected void onPause() {
        super.onPause();
        chat.onPause();
    }

    @Override
    protected void onRestart() {
        super.onRestart();
        load(board == null ? null : board.id);   // a pin from the Library, or a file renamed, while away
    }

    @Override
    protected void onDestroy() {
        StoryBoardHands.detach(hands);
        if (chat != null) chat.onDestroy();
        main.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    @Override
    public void onConfigurationChanged(@NonNull android.content.res.Configuration c) {
        super.onConfigurationChanged(c);
        fitColumns();
        chat.onConfigurationChanged(c);
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        if (chat != null) chat.onTouch(ev);
        return super.dispatchTouchEvent(ev);
    }

    // ── small helpers ────────────────────────────────────────────────────

    @NonNull
    private String say(@NonNull String words) {
        com.fadcam.ui.dialogkit.JoyToast.makeText(this, words, android.widget.Toast.LENGTH_SHORT).show();
        return words;
    }

    @NonNull
    private TextView iconButton(@NonNull String ligature, @NonNull String words, @NonNull View.OnClickListener l) {
        TextView t = LibraryViews.glyph(this, 24f, Studio.INK);
        t.setText(ligature);
        t.setContentDescription(words);
        label(t, words);
        t.setOnClickListener(l);
        t.setBackground(LibraryViews.pressable(0x00000000, dp(99)));
        t.setLayoutParams(new LinearLayout.LayoutParams(dp(44), dp(44)));
        return t;
    }

    private static void label(@NonNull View v, @NonNull String words) {
        androidx.appcompat.widget.TooltipCompat.setTooltipText(v, words);   // every button gets a hover label
    }

    private int dp(float v) {
        return SheetKit.dp(this, v);
    }
}
