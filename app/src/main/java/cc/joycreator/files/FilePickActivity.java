package cc.joycreator.files;

import android.content.ClipData;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.res.ResourcesCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.fadcam.R;
import com.fadcam.ui.dialogkit.JoyToast;
import com.fadcam.ui.faditor.RoomWallpaper;
import com.fadcam.ui.faditor.SheetKit;
import com.fadcam.ui.faditor.Studio;
import com.fadcam.ui.faditor.ai.ChatAssistantActivity;
import com.fadcam.ui.faditor.ai.RoomChat;
import com.fadcam.ui.lobby.arrival.JoybotOpen;
import com.fadcam.ui.type.Type;

import cc.joycreator.files.FilePickRules.Found;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * "Add a film": our own chooser for a room (FILES-1), built to the designer's measured drawing
 * (CHOOSER-NATIVE.md). The phone's films newest first, each in its own shape with a still from
 * 40% of its length; a tap chooses, the numbers are the order they go into the project;
 * Android's own picker stays one tap away. It only reads: choosing never changes a film.
 *
 * <p>Left out until they really work, as the drawing says: search, the strip of devices,
 * dragging through a film, and dimming what the room cannot open.</p>
 */
public final class FilePickActivity extends AppCompatActivity {

    private static final String KEPT_CHOSEN = "chosen";
    /** How long the screen stays after saying that a chosen film is gone, before it hands over the others. */
    private static final long GONE_READ_MS = 3500;
    /** The longest side of a still, in px. */
    private static final int STILL = 480;
    private static final int HEAD_INK = 0xFFF2F0FB, QUIET = 0xFFD9D5E8, QUIET_GROUND = 0xE60F0B1C;

    private final ExecutorService reading = Executors.newSingleThreadExecutor();
    private final List<Found> films = new ArrayList<>();
    private float[] ratios = new float[0];
    private List<FilmRows.Row> rows = new ArrayList<>();
    private ArrayList<String> chosen = new ArrayList<>();
    private boolean many;
    private boolean read;
    private boolean setAgain;
    private int rowsFor = -1;
    private int bottomBar;

    private RecyclerView list;
    private final Films adapter = new Films();
    private LinearLayout middle;
    private TextView words;
    private TextView let;
    private TextView system;
    private TextView add;

    private final ActivityResultLauncher<String[]> asking =
            registerForActivityResult(new ActivityResultContracts.RequestMultiplePermissions(), answer -> {
                if (RecentFilms.allowed(this) || RecentFilms.onlySome(this)) {
                    load();
                } else if (!ActivityCompat.shouldShowRequestPermissionRationale(this, RecentFilms.asks()[0])) {
                    // Android no longer asks: the app's own page is where it can be allowed.
                    startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", getPackageName(), null)));
                }
            });

    private final ActivityResultLauncher<Intent> androids =
            registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), answer -> {
                // What is chosen there goes to the room in the same way, untouched.
                if (answer.getResultCode() == RESULT_OK && answer.getData() != null) {
                    setResult(RESULT_OK, answer.getData());
                    finish();
                }
            });

    @Override protected void onCreate(@Nullable Bundle state) {
        super.onCreate(state);
        many = getIntent().getBooleanExtra(FilePick.EXTRA_MANY, false);
        if (state != null) {
            ArrayList<String> kept = state.getStringArrayList(KEPT_CHOSEN);
            if (kept != null) chosen = kept;
        }
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        getWindow().setStatusBarColor(Color.TRANSPARENT);
        getWindow().setNavigationBarColor(Color.TRANSPARENT);
        WindowInsetsControllerCompat bars = WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView());
        bars.setAppearanceLightStatusBars(false);
        bars.setAppearanceLightNavigationBars(false);

        Wall root = new Wall(this);
        // Only the films fade out under the head: the wall runs on behind it.
        list = new RecyclerView(this) {
            @Override protected float getBottomFadingEdgeStrength() {
                return 0f;
            }
        };
        list.setVerticalFadingEdgeEnabled(true);
        list.setFadingEdgeLength(dp(24));
        // The 12 above the first row belong to that row, not to the list: Android starts a list's fade below its
        // top padding, and a scrolled film then showed uncut in that padding, above the fade.
        list.addItemDecoration(new RecyclerView.ItemDecoration() {
            @Override public void getItemOffsets(@NonNull android.graphics.Rect out, @NonNull View view,
                    @NonNull RecyclerView parent, @NonNull RecyclerView.State state) {
                if (parent.getChildAdapterPosition(view) == 0) out.top = dp(12);
            }
        });
        list.setId(R.id.file_pick_list);
        list.setLayoutManager(new LinearLayoutManager(this));
        list.setAdapter(adapter);
        list.setClipToPadding(false);
        list.setClipChildren(false);
        list.setItemAnimator(null);
        list.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (r - l != rowsFor) v.post(this::setRows);
            if (r - l != or - ol) v.post(() -> placeAdd(r - l));
            if (r - l != or - ol || b - t != ob - ot) v.postDelayed(this::revealChosen, 120);
        });
        root.addView(list, new FrameLayout.LayoutParams(-1, -1));

        middle = new LinearLayout(this);
        middle.setOrientation(LinearLayout.VERTICAL);
        middle.setGravity(Gravity.CENTER_HORIZONTAL);
        words = new TextView(this);
        words.setId(R.id.file_pick_words);
        words.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        words.setGravity(Gravity.CENTER);
        Type.body(words, Type.SEMIBOLD);
        middle.addView(words, new LinearLayout.LayoutParams(-2, -2));
        // The one thing to do on that page: the same button as the one that adds.
        let = go();
        let.setId(R.id.file_pick_let);
        let.setText(R.string.file_pick_let);
        let.setPadding(dp(28), 0, dp(28), 0);
        SheetKit.label(let, getString(R.string.file_pick_let));
        let.setOnClickListener(v -> asking.launch(RecentFilms.asks()));
        LinearLayout.LayoutParams under = new LinearLayout.LayoutParams(-2, -2);
        under.topMargin = dp(16);
        middle.addView(let, under);
        FrameLayout.LayoutParams centred = new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER);
        centred.leftMargin = centred.rightMargin = dp(32);
        root.addView(middle, centred);

        LinearLayout head = head();
        root.addView(head, new FrameLayout.LayoutParams(-1, -2, Gravity.TOP));
        FrameLayout foot = foot();
        root.addView(foot, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));

        ViewCompat.setOnApplyWindowInsetsListener(root, (v, in) -> {
            Insets b = in.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
            head.getChildAt(0).setPadding(b.left, b.top, dp(12) + b.right, 0);
            foot.setPadding(b.left, 0, b.right, dp(18) + b.bottom);
            // The films start 12 under the head and leave 100 free under the last row, plus the system's own bar.
            FrameLayout.LayoutParams underHead = (FrameLayout.LayoutParams) list.getLayoutParams();
            underHead.topMargin = b.top + dp(64);
            list.setLayoutParams(underHead);
            list.setPadding(b.left, 0, b.right, dp(100) + b.bottom);
            bottomBar = b.bottom;
            return in;
        });
        setContentView(root, new ViewGroup.LayoutParams(-1, -1));
        show();
    }

    /** The head, 64 high: X, the title, Joybot, straight on the wall. The films fade out over 24 right under it. */
    @NonNull private LinearLayout head() {
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.VERTICAL);
        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setMinimumHeight(dp(64));

        TextView close = SheetKit.iconButton(this, "close", Color.WHITE, getString(R.string.file_pick_close));
        close.setId(R.id.file_pick_close);
        close.setOnClickListener(v -> finish());
        bar.addView(close, new LinearLayout.LayoutParams(dp(48), dp(48)));

        TextView title = new TextView(this);
        title.setText(R.string.file_pick_title);
        title.setTextColor(HEAD_INK);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 21);
        title.setMaxLines(1);
        Type.display(title, Type.BLACK);
        if (Build.VERSION.SDK_INT >= 26) {
            try {
                title.setTypeface(ResourcesCompat.getFont(this, R.font.archivo_variable));
                title.setFontVariationSettings("'wdth' 125, 'wght' 900");
            } catch (RuntimeException e) {
                Type.display(title, Type.BLACK);
            }
        }
        LinearLayout.LayoutParams wide = new LinearLayout.LayoutParams(0, -2, 1f);
        wide.leftMargin = dp(4);
        bar.addView(title, wide);

        String room = getString(R.string.file_pick_title);
        ImageView joy = new ImageView(this);
        joy.setImageResource(R.drawable.joybot_neutral);
        joy.setBackgroundResource(R.drawable.joybot_orb);
        joy.setImageTintList(ColorStateList.valueOf(Studio.INK));
        joy.setScaleType(ImageView.ScaleType.FIT_CENTER);
        int p = dp(4);
        joy.setPadding(p, p, p, p);
        SheetKit.label(joy, getString(R.string.livepage_ask_joybot, room));
        SheetKit.press(joy);
        JoybotOpen.markButton(joy);
        joy.setOnClickListener(v -> RoomChat.open(this, v, new Intent(this, ChatAssistantActivity.class)
                .putExtra(ChatAssistantActivity.EXTRA_ROOM, "LOBBY")
                .putExtra(ChatAssistantActivity.EXTRA_STARTER_TEXT, getString(R.string.file_pick_joybot_starter))));
        bar.addView(joy, new LinearLayout.LayoutParams(dp(40), dp(40)));
        head.addView(bar, new LinearLayout.LayoutParams(-1, -2));
        return head;
    }

    /** The bottom: the way to Android's picker while nothing is chosen, the one button once something is. */
    @NonNull private FrameLayout foot() {
        FrameLayout foot = new FrameLayout(this);
        system = new TextView(this);
        system.setId(R.id.file_pick_system);
        system.setText(R.string.file_pick_system);
        system.setTextColor(QUIET);
        system.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        system.setGravity(Gravity.CENTER);
        Type.body(system, Type.SEMIBOLD);
        system.setMinHeight(dp(44));
        system.setPadding(dp(20), 0, dp(20), 0);
        GradientDrawable round = new GradientDrawable();
        round.setColor(QUIET_GROUND);
        round.setCornerRadius(dp(22));
        system.setBackground(round);
        SheetKit.label(system, getString(R.string.file_pick_system));
        SheetKit.press(system);
        system.setOnClickListener(v -> androids.launch(FilePick.system(new String[] {FilePickRules.VIDEO}, many)));
        foot.addView(system, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER_HORIZONTAL | Gravity.BOTTOM));

        add = go();
        add.setId(R.id.file_pick_add);
        SheetKit.label(add, getResources().getQuantityString(R.plurals.file_pick_add, 1, 1));
        add.setOnClickListener(v -> answer());
        FrameLayout.LayoutParams across = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM);
        across.leftMargin = across.rightMargin = dp(18);
        foot.addView(add, across);
        return foot;
    }

    /** The one button of a page: 52 high, corners 16, the room's violet pair, white words. */
    @NonNull private TextView go() {
        TextView go = new TextView(this);
        go.setTextColor(Color.WHITE);
        go.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        go.setGravity(Gravity.CENTER);
        Type.body(go, Type.BOLD);
        go.setMinHeight(dp(52));
        GradientDrawable ground = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, new int[] {0xFFCC27FF, 0xFF5C43FD});
        ground.setCornerRadius(dp(16));
        go.setBackground(ground);
        SheetKit.press(go);
        return go;
    }

    /** From 600 of width on (the phone on its side, a tablet) the button is 360 wide and stands at the right. */
    private void placeAdd(int width) {
        boolean wide = width >= dp(600);
        FrameLayout.LayoutParams at = (FrameLayout.LayoutParams) add.getLayoutParams();
        at.width = wide ? dp(360) : -1;
        at.gravity = wide ? Gravity.BOTTOM | Gravity.END : Gravity.BOTTOM;
        add.setLayoutParams(at);
    }

    /** After the screen changed its size: the film chosen last is shown whole again, if it is on the screen at all. */
    private void revealChosen() {
        if (chosen.isEmpty() || isFinishing() || isDestroyed()) return;
        String last = chosen.get(chosen.size() - 1);
        for (int i = 0; i < list.getChildCount(); i++) {
            View row = list.getChildAt(i);
            if (!(row instanceof FilmRowView)) continue;
            FilmRowView films = (FilmRowView) row;
            for (int t = 0; t < films.getChildCount(); t++) {
                Found shown = films.tile(t).film();
                if (shown != null && shown.uri.equals(last)) {
                    reveal(films.tile(t));
                    return;
                }
            }
        }
    }

    /** Moves the list just far enough to show a tapped film whole, with its rings and its name, clear of the button. */
    private void reveal(@NonNull FilmTile tile) {
        if (!(tile.getParent() instanceof View)) return;
        View row = (View) tile.getParent();
        int top = row.getTop() - dp(6);
        int bottom = row.getTop() + tile.getHeight();
        boolean wide = list.getWidth() >= dp(600);
        boolean beside = wide && row.getLeft() + tile.getRight() + dp(6) < list.getWidth() - dp(18 + 360);
        int floor = list.getHeight() - bottomBar - (beside ? 0 : dp(18 + 52 + 8));
        int by = top < 0 ? top : bottom > floor ? Math.min(bottom - floor, top) : 0;
        if (by != 0) list.smoothScrollBy(0, by);
    }

    @Override protected void onResume() {
        super.onResume();
        // Coming back from the camera or another app: the list is read again, what was chosen stays chosen.
        load();
    }

    @Override protected void onSaveInstanceState(@NonNull Bundle out) {
        super.onSaveInstanceState(out);
        out.putStringArrayList(KEPT_CHOSEN, chosen);
    }

    @Override protected void onDestroy() {
        super.onDestroy();
        reading.shutdownNow();
    }

    private int dp(float v) {
        return SheetKit.dp(this, v);
    }

    /** Reads the phone's films, off the main thread. */
    private void load() {
        if (!RecentFilms.allowed(this) && !RecentFilms.onlySome(this)) {
            read = false;
            films.clear();
            setRows();
            show();
            return;
        }
        Context app = getApplicationContext();
        reading.execute(() -> {
            List<Found> found = FilePickRules.shown(RecentFilms.read(app), new String[] {FilePickRules.VIDEO});
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                read = true;
                films.clear();
                films.addAll(found);
                ratios = new float[films.size()];
                for (int i = 0; i < ratios.length; i++) ratios[i] = films.get(i).ratio;
                setRows();
                show();
            });
        });
    }

    /** Sets the rows for the width there is. */
    private void setRows() {
        int width = list.getWidth();
        if (width <= 0) return;
        rowsFor = width;
        float d = getResources().getDisplayMetrics().density;
        rows = FilmRows.rows(ratios, width - list.getPaddingLeft() - list.getPaddingRight() - 2 * FilmRowView.SIDE * d,
                FilmRowView.GAP * d, 112f * d, 190f * d, 240f * d);
        adapter.notifyDataSetChanged();
    }

    /** What the screen says besides the films, and which button is at the bottom. */
    private void show() {
        boolean may = RecentFilms.allowed(this) || RecentFilms.onlySome(this);
        boolean none = may && read && films.isEmpty();
        middle.setVisibility(!may || none ? View.VISIBLE : View.GONE);
        words.setText(may ? R.string.file_pick_none : R.string.file_pick_not_allowed);
        words.setTextColor(may ? QUIET : HEAD_INK);
        let.setVisibility(may ? View.GONE : View.VISIBLE);
        int n = chosen.size();
        add.setVisibility(n > 0 ? View.VISIBLE : View.GONE);
        system.setVisibility(n > 0 ? View.GONE : View.VISIBLE);
        if (n > 0) {
            String says = getResources().getQuantityString(R.plurals.file_pick_add, n, n);
            add.setText(says);
            SheetKit.label(add, says);
        }
    }

    /** A tap on a film: chosen, or taken back; the numbers close up. */
    private void tap(@NonNull Found film) {
        chosen = new ArrayList<>(FilePickRules.tapped(chosen, film.uri, many));
        for (int i = 0; i < list.getChildCount(); i++) {
            View row = list.getChildAt(i);
            if (!(row instanceof FilmRowView)) continue;
            FilmRowView films = (FilmRowView) row;
            for (int t = 0; t < films.getChildCount(); t++) {
                FilmTile tile = films.tile(t);
                mark(tile);
                Found shown = tile.film();
                if (shown != null && shown.uri.equals(film.uri)) list.post(() -> reveal(tile));
            }
        }
        show();
    }

    /** Gives a tile its number and what the screen reader says of it. */
    private void mark(@NonNull FilmTile tile) {
        Found film = tile.film();
        if (film == null) return;
        int number = FilePickRules.number(chosen, film.uri);
        tile.number(number);
        String title = FilmNames.shown(this, film);
        String length = spoken(film.lengthMs);
        String says = length.isEmpty() ? title : getString(R.string.file_pick_film, title, length);
        SheetKit.label(tile, number > 0 ? getString(R.string.file_pick_film_chosen, says, number) : says);
    }

    /** A length as it is read aloud: "9 seconds", "2 minutes, 5 seconds". */
    @NonNull private String spoken(long ms) {
        if (ms <= 0) return "";
        int all = (int) Math.min(Integer.MAX_VALUE, (ms + 500) / 1000);
        int minutes = all / 60, seconds = all % 60;
        String s = getResources().getQuantityString(R.plurals.file_pick_seconds, seconds, seconds);
        if (minutes == 0) return s;
        String m = getResources().getQuantityString(R.plurals.file_pick_minutes, minutes, minutes);
        return seconds == 0 ? m : getString(R.string.file_pick_and, m, s);
    }

    /** Hands what was chosen to the room, in the order it was chosen. What was removed meanwhile is left out and said. */
    private void answer() {
        List<String> all = FilePickRules.answer(chosen, many);
        if (all.isEmpty()) return;
        add.setEnabled(false);
        Context app = getApplicationContext();
        reading.execute(() -> {
            ArrayList<String> there = new ArrayList<>();
            for (String uri : all) if (RecentFilms.there(app, uri)) there.add(uri);
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                int gone = all.size() - there.size();
                String says = gone > 0 ? getResources().getQuantityString(R.plurals.file_pick_gone, gone, gone) : null;
                if (there.isEmpty()) {
                    // Nothing left to add: stay, with the list as it is now.
                    if (says != null) JoyToast.warn(this, says, JoyToast.LENGTH_LONG).show();
                    add.setEnabled(true);
                    chosen.clear();
                    load();
                    return;
                }
                Intent answer = new Intent().setData(Uri.parse(there.get(0))).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                ClipData clip = ClipData.newRawUri(null, Uri.parse(there.get(0)));
                for (int i = 1; i < there.size(); i++) clip.addItem(new ClipData.Item(Uri.parse(there.get(i))));
                answer.setClipData(clip);
                setResult(RESULT_OK, answer);
                if (says == null) {
                    finish();
                    return;
                }
                // Said here, and the screen stays long enough to read it: in the room the line came up under
                // the room's own question about the new film and was never seen.
                // The button has nothing left to do, and the line stands where it stood: it steps aside first
                // (designer, 12-30: the line on top of it read as a pill inside a pill).
                add.setEnabled(false);
                add.animate().alpha(0f).setDuration(150).withEndAction(() -> add.setVisibility(View.INVISIBLE)).start();
                JoyToast.warn(this, says, JoyToast.LENGTH_LONG).show();
                list.postDelayed(() -> {
                    if (!isFinishing() && !isDestroyed()) finish();
                }, GONE_READ_MS);
            });
        });
    }

    /** The rows of films, and at the end the way to more of them when only some may be seen. */
    private final class Films extends RecyclerView.Adapter<RecyclerView.ViewHolder> {
        private static final int ROW = 0, MORE = 1;

        private boolean more() {
            return read && RecentFilms.onlySome(FilePickActivity.this);
        }

        @Override public int getItemCount() {
            return rows.size() + (more() ? 1 : 0);
        }

        @Override public int getItemViewType(int position) {
            return position < rows.size() ? ROW : MORE;
        }

        @NonNull @Override public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int type) {
            View v;
            if (type == ROW) {
                v = new FilmRowView(FilePickActivity.this);
            } else {
                TextView more = new TextView(FilePickActivity.this);
                more.setId(R.id.file_pick_more);
                more.setText(R.string.file_pick_more);
                more.setTextColor(QUIET);
                more.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
                more.setGravity(Gravity.CENTER);
                Type.body(more, Type.SEMIBOLD);
                more.setMinHeight(dp(48));
                SheetKit.label(more, getString(R.string.file_pick_more));
                SheetKit.press(more);
                more.setOnClickListener(x -> asking.launch(RecentFilms.asks()));
                v = more;
            }
            v.setLayoutParams(new RecyclerView.LayoutParams(-1, -2));
            return new RecyclerView.ViewHolder(v) {};
        }

        @Override public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
            if (!(holder.itemView instanceof FilmRowView) || position >= rows.size()) return;
            FilmRows.Row row = rows.get(position);
            FilmRowView view = (FilmRowView) holder.itemView;
            view.shape(row.widths, row.height);
            for (int i = 0; i < row.count; i++) {
                int at = row.first + i;
                if (at >= films.size()) break;
                Found film = films.get(at);
                FilmTile tile = view.tile(i);
                tile.show(film, FilmNames.shown(FilePickActivity.this, film), STILL, at, () -> shapeKnown(at, tile));
                tile.setOnClickListener(v -> tap(film));
                mark(tile);
            }
        }
    }

    /** A film whose shape the phone did not know has its still now: its row is set again, once. */
    private void shapeKnown(int at, @NonNull FilmTile tile) {
        float shape = tile.shapeOfStill();
        if (at >= ratios.length || shape <= 0f || ratios[at] > 0f) return;
        ratios[at] = shape;
        if (setAgain) return;
        setAgain = true;
        list.post(() -> {
            setAgain = false;
            setRows();
        });
    }

    /** The ground and the graffiti wall, fixed behind everything. */
    private static final class Wall extends FrameLayout {
        private final RoomWallpaper wall;

        Wall(@NonNull Context c) {
            super(c);
            wall = new RoomWallpaper(c);
            setWillNotDraw(false);
            setBackgroundColor(Studio.GROUND);
        }

        @Override protected void onDraw(@NonNull Canvas canvas) {
            super.onDraw(canvas);
            wall.draw(canvas, getWidth(), getHeight());
        }
    }
}
