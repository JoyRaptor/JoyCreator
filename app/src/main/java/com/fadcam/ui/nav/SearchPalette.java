package com.fadcam.ui.nav;

import android.app.Dialog;
import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.widget.TooltipCompat;
import androidx.core.content.res.ResourcesCompat;
import androidx.fragment.app.Fragment;

import com.fadcam.R;
import com.fadcam.ui.faditor.Studio;
import com.fadcam.ui.faditor.tools.DrawerFill;
import com.fadcam.ui.library.Find;
import com.fadcam.ui.library.LibraryFilter;
import com.fadcam.ui.library.LibraryGlance;
import com.fadcam.ui.library.LibraryItem;
import com.fadcam.ui.library.LibraryWords;
import com.fadcam.ui.motion.Motion;
import com.fadcam.ui.type.Type;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * THE SEARCH PALETTE (NAV_SPEC P2, destination 35): swipe down on the lobby, or tap its magnifier,
 * and type. It finds every room, every Settings row, your projects, recordings, drawings, sheets,
 * characters and looks by name, and the things you do (new drawing, record, ask Joybot). Offline,
 * matches as you type, most recently used first. Enter opens the top row.
 *
 * <p>A see-through sheet over the lobby (the drawer fill, the same slider every drawer reads; Frost
 * adds a blur on phones that can, never a solid fill). The last row always offers the Library's own
 * search for what was typed, so the magnifier's old job is still one tap away.</p>
 *
 * <p>This class only draws and wires. {@link PaletteRank} decides (host-tested), {@link PaletteSources}
 * reads, {@link NavRouter} goes.</p>
 */
public final class SearchPalette {

    private static final int MAX_ROWS = 30;
    @Nullable private static Dialog showing;

    private final Fragment host;
    private final NavRouter.Rooms rooms;
    private final Context c;
    private final float d;
    private final Typeface icons;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final List<PaletteEntry> fixed;
    private List<PaletteEntry> work = Collections.emptyList();
    /** The Library answers twice; only the later answer's rows are kept. */
    private int workTurn;
    /** What is in Trash, read when something is typed. */
    private List<PaletteEntry> trash = Collections.emptyList();
    private boolean trashAsked;
    /** Knows why a thing was found, in the Library's own words. */
    private final LibraryFilter reasons;
    private Map<String, Long> picks;
    private final LibraryGlance glance;

    private Dialog dialog;
    private EditText field;
    private LinearLayout list;
    private TextView label;
    @Nullable private PaletteEntry first;

    /** Open the palette over {@code host} (the lobby). A second call while one is showing does nothing. */
    public static void show(@NonNull Fragment host, @NonNull NavRouter.Rooms rooms) {
        if (showing != null && showing.isShowing()) return;
        if (host.getActivity() == null || !host.isAdded()) return;
        new SearchPalette(host, rooms).open();
    }

    private SearchPalette(@NonNull Fragment host, @NonNull NavRouter.Rooms rooms) {
        this.host = host;
        this.rooms = rooms;
        this.c = host.requireActivity();
        this.d = c.getResources().getDisplayMetrics().density;
        this.icons = ResourcesCompat.getFont(c, R.font.materialicons);
        this.fixed = PaletteSources.fixed(c);
        this.picks = PaletteSources.picks(c);
        this.glance = new LibraryGlance(c);
        this.reasons = LibraryWords.filter(c);
    }

    private int dp(float v) { return Math.round(v * d); }

    private void open() {
        dialog = new Dialog(c);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        FrameLayout root = new FrameLayout(c);
        root.setBackgroundColor(DrawerFill.fill(c));
        root.setOnClickListener(v -> dialog.dismiss());      // a tap on the see-through part closes it

        LinearLayout column = new LinearLayout(c);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setPadding(dp(14), dp(14), dp(14), dp(8));
        column.setClickable(true);                          // taps between rows do not close it
        // The rows sit on a second layer of the same see-through fill: the lobby still shows through
        // (and follows the drawer slider), but its big marquee words no longer read through the row text.
        // Seen on the emulator, 12-09: over the single fill, "STUDIO" crossed the Studio row.
        GradientDrawable card = new GradientDrawable();
        card.setCornerRadius(dp(18));
        card.setColor(DrawerFill.fill(c));
        card.setStroke(Math.max(1, dp(1)), Studio.alpha(Studio.LINE, 0xCC));
        column.setBackground(card);
        FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP);
        clp.setMargins(dp(8), dp(6), dp(8), dp(8));
        root.addView(column, clp);

        column.addView(buildField(), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(44)));

        label = new TextView(c);
        label.setTextColor(Studio.DRAWER_DIM);
        label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
        Type.mono(label, Type.REGULAR);
        label.setAllCaps(true);
        label.setLetterSpacing(0.06f);
        label.setPadding(dp(6), dp(14), dp(6), dp(6));
        column.addView(label);

        ScrollView scroll = new ScrollView(c);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        list = new LinearLayout(c);
        list.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(list);
        column.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        // A wide window (tablet, sideways phone): the card stops at the reading column, centred, as Settings does;
        // the see-through fill round it still covers the lobby and still closes on a tap. A phone held upright is
        // narrower than the column, so nothing changes there. Seen edge to edge on the 2560 px tablet, 12-11.
        com.fadcam.ui.size.ContentColumn.keep(root);
        dialog.setContentView(root);
        Window w = dialog.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(0x00000000));
            w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
            com.fadcam.ui.window.DarkBars.clear(w);
            // The lobby steps back behind the palette: its marquee words are big and bright, and through two
            // see-through layers alone they still read across the first rows (emulator run 48394779136). The
            // palette itself keeps the drawer fill; only what is behind it dims.
            w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            w.setDimAmount(0.8f);   // 0.6 still showed STUDIO faintly behind the first row (run 48400178853)
            w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE
                    | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
            // Frost: the same see-through fill, plus a blur of the lobby behind it where the phone can.
            if (Build.VERSION.SDK_INT >= 31 && DrawerFill.frostOn(c)) {
                w.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND);
                WindowManager.LayoutParams lp = w.getAttributes();
                lp.setBlurBehindRadius(dp(20));
                w.setAttributes(lp);
            }
        }
        dialog.setOnDismissListener(x -> {
            glance.cancel();
            if (showing == dialog) showing = null;
        });
        showing = dialog;
        dialog.show();
        com.fadcam.ui.faditor.util.HoverLabels.watch(dialog);   // HOV-b: result rows (named "title, detail")

        // It drops in from the top, the way the swipe that opened it moved (swap, 170ms).
        if (!Motion.reduced(c)) column.setTranslationY(-dp(12));
        column.setAlpha(0f);
        column.animate().translationY(0f).alpha(1f).setDuration(Motion.SWAP)
                .setInterpolator(Motion.EASE_OUT).start();

        render();
        field.requestFocus();
        // The Library's own read: a fast pass first, the full one after. Rooms and settings show at once.
        glance.loadAll((items, complete) -> {
            if (dialog == null || !dialog.isShowing()) return;
            // Thousands of things take a moment to read into rows, and someone is typing: not on the screen's thread.
            final int turn = ++workTurn;
            new Thread(() -> {
                List<PaletteEntry> rows = PaletteSources.work(c, items);
                main.post(() -> {
                    if (turn != workTurn || dialog == null || !dialog.isShowing()) return;
                    work = rows;
                    render();
                });
            }, "palette-rows").start();
        });
    }

    private View buildField() {
        LinearLayout row = new LinearLayout(c);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(14), 0, dp(4), 0);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(22));
        bg.setColor(Studio.alpha(Studio.RAISED, 0xE6));
        bg.setStroke(Math.max(1, dp(1)), Studio.LINE);
        row.setBackground(bg);

        TextView glass = glyph("search", Studio.DRAWER_DIM, 18f);
        row.addView(glass, new LinearLayout.LayoutParams(dp(24), ViewGroup.LayoutParams.MATCH_PARENT));

        field = new EditText(c);
        field.setBackground(null);
        field.setSingleLine(true);
        field.setTextColor(Studio.DRAWER_INK);
        field.setHintTextColor(Studio.DRAWER_DIM);
        field.setHint(R.string.nav_palette_hint);
        field.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
        Type.body(field, Type.MEDIUM);
        field.setImeOptions(EditorInfo.IME_ACTION_GO | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        field.setPadding(dp(8), 0, dp(8), 0);
        field.setContentDescription(c.getString(R.string.nav_palette_hint));
        field.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int n) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int n) { }
            @Override public void afterTextChanged(Editable s) { render(); }
        });
        field.setOnEditorActionListener((v, action, ev) -> {
            boolean enter = action == EditorInfo.IME_ACTION_GO
                    || (ev != null && ev.getKeyCode() == KeyEvent.KEYCODE_ENTER && ev.getAction() == KeyEvent.ACTION_DOWN);
            if (!enter) return false;
            if (first != null) pick(first);
            else if (query().length() > 0) goLibrarySearch();
            return true;
        });
        row.addView(field, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));

        TextView close = glyph("close", Studio.DRAWER_DIM, 18f);
        String closeWords = c.getString(R.string.nav_palette_close);
        close.setContentDescription(closeWords);
        TooltipCompat.setTooltipText(close, closeWords);
        close.setOnClickListener(v -> dialog.dismiss());
        Motion.press(close);
        row.addView(close, new LinearLayout.LayoutParams(dp(36), dp(36)));
        return row;
    }

    @NonNull
    private String query() {
        return field == null ? "" : field.getText().toString().trim();
    }

    private void render() {
        if (list == null) return;
        String q = query();
        List<PaletteEntry> all = new ArrayList<>(fixed.size() + work.size());
        all.addAll(fixed);
        all.addAll(work);
        all.addAll(trash);
        if (!q.isEmpty() && !trashAsked) {
            trashAsked = true;
            com.fadcam.ui.trash.TrashGlance.read(c, found -> {
                if (dialog == null || !dialog.isShowing() || found.isEmpty()) return;
                trash = PaletteSources.trash(c, found);
                render();
            });
        }
        Find.Query asked = LibraryWords.read(c, q);
        reasons.setQuery(q, asked);
        List<PaletteEntry> hits = PaletteRank.rank(all, asked, picks, System.currentTimeMillis(), MAX_ROWS);
        list.removeAllViews();
        first = hits.isEmpty() ? null : hits.get(0);
        label.setText(q.isEmpty() ? c.getString(R.string.nav_palette_recent)
                : hits.isEmpty() ? c.getString(R.string.nav_palette_none, q)
                : c.getResources().getQuantityString(R.plurals.nav_palette_found, hits.size(), hits.size()));
        for (int i = 0; i < hits.size(); i++) {
            PaletteEntry e = hits.get(i);
            String why = !q.isEmpty() && e.target.payload instanceof LibraryItem
                    ? LibraryWords.why(c, reasons, (LibraryItem) e.target.payload) : null;
            list.addView(row(e.glyph, e.title, why, e.detail, i == 0, v -> pick(e)));
        }
        if (!q.isEmpty()) {
            // The magnifier's old job, kept: the Library's own search, for what was typed.
            list.addView(row("manage_search", c.getString(R.string.nav_palette_library_search, q), null,
                    c.getString(R.string.nav_tag_library), first == null, v -> goLibrarySearch()));
        }
    }

    /** @param why the words it was found by, small under its name, when neither the name nor the kind says so; or null */
    private View row(String glyphName, String title, @Nullable String why, String detail, boolean enterTarget, View.OnClickListener tap) {
        LinearLayout row = new LinearLayout(c);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(4), 0, dp(6), 0);
        row.setMinimumHeight(dp(46));

        // The row Enter opens wears the ON mark: a solid cyan disc with its glyph punched out.
        View g = mark(glyphName, enterTarget ? Studio.GROUND : Studio.DRAWER_DIM);
        if (enterTarget) {
            GradientDrawable disc = new GradientDrawable();
            disc.setShape(GradientDrawable.OVAL);
            disc.setColor(Studio.ARMED);
            g.setBackground(disc);
        }
        LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(dp(30), dp(30));
        glp.rightMargin = dp(12);
        row.addView(g, glp);

        TextView t = new TextView(c);
        t.setText(title);
        t.setTextColor(Studio.DRAWER_INK);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        Type.body(t, Type.MEDIUM);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        if (why == null) {
            row.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        } else {
            LinearLayout two = new LinearLayout(c);
            two.setOrientation(LinearLayout.VERTICAL);
            two.addView(t);
            TextView w = new TextView(c);
            w.setText(why);
            w.setTextColor(Studio.DRAWER_DIM);
            w.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
            Type.body(w, Type.REGULAR);
            w.setSingleLine(true);
            w.setEllipsize(TextUtils.TruncateAt.END);
            two.addView(w);
            row.addView(two, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }

        TextView k = new TextView(c);
        k.setText(detail);
        k.setTextColor(Studio.DRAWER_DIM);
        k.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f);
        Type.mono(k, Type.REGULAR);
        k.setSingleLine(true);
        k.setAllCaps(true);
        k.setEllipsize(TextUtils.TruncateAt.END);
        k.setMaxWidth(dp(120));
        k.setPadding(dp(10), 0, 0, 0);
        row.addView(k);

        String hover = c.getString(R.string.nav_hover_open, title);
        row.setContentDescription(why == null ? title + ", " + detail : title + ", " + why + ", " + detail);
        TooltipCompat.setTooltipText(row, hover);
        row.setOnClickListener(tap);
        Motion.press(row);
        return row;
    }

    /**
     * ICON-a: a row's mark. An ICON-1 name ({@code ic_room_studio}, {@code ic_make_paint}...) or Joybot's own face
     * ({@code joybot_neutral}) draws that art, tinted like the words; anything else is a symbol-font glyph as before.
     */
    private View mark(String name, int colour) {
        int id = "joybot_neutral".equals(name) ? R.drawable.joybot_neutral
                : com.fadcam.ui.faditor.ai.joybot.IconViews.res(name);
        if (id == 0) return glyph(name, colour, 17f);
        android.widget.ImageView v = new android.widget.ImageView(c);
        android.graphics.drawable.Drawable d = androidx.core.content.ContextCompat.getDrawable(c, id);
        if (d != null) {
            d = androidx.core.graphics.drawable.DrawableCompat.wrap(d.mutate());
            androidx.core.graphics.drawable.DrawableCompat.setTint(d, colour);
            v.setImageDrawable(d);
        }
        v.setScaleType(android.widget.ImageView.ScaleType.FIT_CENTER);
        v.setPadding(dp(5), dp(5), dp(5), dp(5));
        v.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return v;
    }

    private TextView glyph(String name, int colour, float sp) {
        TextView g = new TextView(c);
        g.setTypeface(icons);
        g.setText(name);
        g.setTextColor(colour);
        g.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        g.setGravity(Gravity.CENTER);
        g.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return g;
    }

    private void pick(@NonNull PaletteEntry e) {
        PaletteSources.remember(c, e.key, System.currentTimeMillis());
        close(() -> NavRouter.go(host, rooms, e.target));
    }

    private void goLibrarySearch() {
        final String q = query();
        close(() -> NavRouter.go(host, rooms, NavTarget.librarySearch(q)));
    }

    /** Close first, then go, so a screen opened over the lobby is not opened under the palette. */
    private void close(@NonNull Runnable then) {
        dialog.dismiss();
        main.post(then);
    }
}
