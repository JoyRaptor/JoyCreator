package cc.joycreator.portal;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;

import com.fadcam.R;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** The omnibar's small questions: whose keys, a new key, what to do with a held one. */
final class PortalOmniSheet {

    interface Made {
        /** False when that cannot be: the sheet stays. */
        boolean with(String label, String send);
    }

    private PortalOmniSheet() { }

    static void list(Context c, String title, List<String> rows, java.util.function.IntConsumer picked) {
        ArrayAdapter<String> lines = new ArrayAdapter<String>(c, android.R.layout.simple_list_item_1, rows) {
            @NonNull @Override public View getView(int at, @Nullable View old, @NonNull ViewGroup in) {
                TextView v = old instanceof TextView ? (TextView) old : new TextView(c);
                int dp = PortalSkin.dp(c, 1);
                v.setMinHeight(50 * dp);
                v.setPadding(24 * dp, 8 * dp, 24 * dp, 8 * dp);
                v.setGravity(Gravity.CENTER_VERTICAL);
                v.setTypeface(PortalSkin.plex(c));
                v.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
                v.setTextColor(PortalSkin.INK);
                v.setText(getItem(at));
                v.setBackground(at == 0 ? null : new Line(24 * dp, dp));
                return v;
            }
        };
        AlertDialog shown = new AlertDialog.Builder(c).setCustomTitle(head(c, title))
                .setAdapter(lines, (d, at) -> picked.accept(at)).show();
        dress(c, shown);
        shown.getListView().setDivider(null);
        shown.getListView().setPadding(0, 0, 0, PortalSkin.dp(c, 10));
        shown.getListView().setClipToPadding(false);
        com.fadcam.ui.faditor.util.HoverLabels.watch(shown);
    }

    /** The thin line between two rows, over the lower one: none after the last. */
    private static final class Line extends ColorDrawable {
        private final int in, tall;

        Line(int in, int tall) {
            super(0x24D6D1FF);
            this.in = in;
            this.tall = tall;
        }

        @Override public void draw(@NonNull Canvas c) {
            c.save();
            c.clipRect(getBounds().left + in, getBounds().top, getBounds().right - in, getBounds().top + tall);
            super.draw(c);
            c.restore();
        }
    }

    /** The room's title, smaller: a question on top of the room, not a room. */
    private static TextView head(Context c, String words) {
        TextView v = new TextView(c);
        PortalSkin.title(v);
        v.setText(words);
        v.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        int dp = PortalSkin.dp(c, 1);
        v.setPadding(24 * dp, 20 * dp, 24 * dp, 4 * dp);
        return v;
    }

    /** Near black with round corners and a thin edge, and the one main button in violet. */
    private static void dress(Context c, AlertDialog d) {
        int dp = PortalSkin.dp(c, 1);
        GradientDrawable ground = new GradientDrawable();
        ground.setColor(0xFF0F0B1C);
        ground.setCornerRadius(24 * dp);
        ground.setStroke(dp, 0x40D6D1FF);
        Button yes = d.getButton(AlertDialog.BUTTON_POSITIVE);
        // Under a button as much room as beside it; a list runs on to the edge.
        int below = yes != null && yes.getVisibility() == android.view.View.VISIBLE ? 9 * dp : 0;
        if (d.getWindow() != null) d.getWindow().setBackgroundDrawable(new InsetDrawable(ground, 14 * dp) {
            @Override public boolean getPadding(@NonNull android.graphics.Rect room) {
                boolean any = super.getPadding(room);
                room.bottom += below;
                return any || below > 0;
            }
        });
        for (int which : new int[]{AlertDialog.BUTTON_POSITIVE, AlertDialog.BUTTON_NEGATIVE}) {
            Button b = d.getButton(which);
            if (b == null) continue;
            boolean main = which == AlertDialog.BUTTON_POSITIVE;
            b.setAllCaps(false);
            b.setLetterSpacing(0);
            b.setTypeface(main ? Typeface.create(PortalSkin.plex(c), Typeface.BOLD) : PortalSkin.plex(c));
            b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
            b.setTextColor(main ? 0xFFFFFFFF : PortalSkin.DIM);
            b.setMinHeight(48 * dp);
            b.setPadding(24 * dp, 0, 24 * dp, 0);
            if (!main) continue;
            b.setBackgroundTintList(null);              // the theme's own would make it invisible
            ready(b, true);
        }
    }

    /** Lit when there is something to save; quiet until then, but a touch still says what is missing. */
    private static void ready(Button b, boolean yes) {
        GradientDrawable go = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                yes ? new int[]{0xFFCC27FF, 0xFF5C43FD} : new int[]{0xFF2A2342, 0xFF241E3A});
        go.setCornerRadius(16 * PortalSkin.dp(b.getContext(), 1));
        b.setBackground(go);
        b.setTextColor(yes ? 0xFFFFFFFF : PortalSkin.DIM);
    }

    /** Name, modifiers and a key. `was` is a combination to begin with, or empty. */
    static void key(Context c, String title, String label, String was, Made made) {
        int dp = PortalSkin.dp(c, 1);
        LinearLayout all = new LinearLayout(c);
        all.setOrientation(LinearLayout.VERTICAL);
        all.setPadding(20 * dp, 8 * dp, 20 * dp, 0);
        EditText name = new EditText(c);
        name.setHint(R.string.portal_omni_name);
        name.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        name.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(16)});
        name.setText(label);
        name.setTypeface(PortalSkin.plex(c));
        name.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        name.setTextColor(PortalSkin.INK);
        name.setHintTextColor(PortalSkin.FAINT);
        name.setMinHeight(50 * dp);
        name.setPadding(16 * dp, 4 * dp, 16 * dp, 4 * dp);
        PortalSkin.Lines edge = new PortalSkin.Lines(c, PortalSkin.Icon.NONE, false);
        edge.field = true;
        name.setBackground(edge);
        all.addView(name);

        List<String> mods = new ArrayList<>();
        String[] key = {""};
        PortalShortcut now = PortalShortcut.read(was);
        // Two in a row, a drag or words are kept as they are unless a key is picked here.
        if (now != null && now.kind == PortalShortcut.Kind.KEYS && now.chords.size() == 1) {
            mods.addAll(now.chords.get(0).mods);
            key[0] = was.substring(was.lastIndexOf('+') + 1);
        }
        TextView sum = new TextView(c);
        sum.setTextColor(PortalSkin.INK);
        sum.setTypeface(Typeface.create(PortalSkin.plex(c), Typeface.BOLD));
        sum.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        sum.setMinHeight(48 * dp);
        sum.setGravity(Gravity.CENTER);
        sum.setPadding(0, 4 * dp, 0, 4 * dp);
        Button[] save = {null};
        Runnable lit = () -> {
            if (save[0] != null) ready(save[0], !name.getText().toString().trim().isEmpty() && !(key[0].isEmpty() && was.isEmpty()));
        };
        Runnable say = () -> {
            sum.setText(key[0].isEmpty() && mods.isEmpty() ? was : join(mods, key[0]));
            lit.run();
        };
        name.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }

            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { }

            @Override public void afterTextChanged(android.text.Editable s) {
                lit.run();
            }
        });
        say.run();
        all.addView(sum);

        LinearLayout top = new LinearLayout(c);
        for (String m : PortalShortcut.MODS) {
            String cap = Character.toUpperCase(m.charAt(0)) + m.substring(1);
            PortalOmnibar.Cap b = cap(c, cap, mods.contains(m));
            b.setOnClickListener(v -> {
                if (!mods.remove(m)) mods.add(m);
                b.set(made(cap, mods.contains(m)), null);
                say.run();
            });
            top.addView(b, cell(dp));
        }
        all.addView(top);

        LinearLayout rows = new LinearLayout(c);
        rows.setOrientation(LinearLayout.VERTICAL);
        PortalOmnibar.Cap[] picked = {null};
        LinearLayout row = null;
        for (String k : PortalShortcut.choices()) {
            if (row == null || row.getChildCount() == 6) rows.addView(row = new LinearLayout(c));
            PortalOmnibar.Cap b = cap(c, k, k.equalsIgnoreCase(key[0]));
            if (k.equalsIgnoreCase(key[0])) picked[0] = b;
            b.setOnClickListener(v -> {
                if (picked[0] != null) picked[0].set(made(picked[0].key.label, false), null);
                b.set(made(k, true), null);
                picked[0] = b;
                key[0] = k;
                say.run();
            });
            row.addView(b, cell(dp));
        }
        ScrollView scroll = new ScrollView(c);
        scroll.addView(rows);
        scroll.setVerticalFadingEdgeEnabled(true);
        scroll.setFadingEdgeLength(24 * dp);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1);
        p.topMargin = 8 * dp;
        p.height = 220 * dp;
        p.weight = 0;
        all.addView(scroll, p);

        AlertDialog d = new AlertDialog.Builder(c).setCustomTitle(head(c, title)).setView(all)
                .setPositiveButton(R.string.portal_omni_save, null)
                .setNegativeButton(R.string.portal_omni_cancel, null).show();
        dress(c, d);
        save[0] = d.getButton(AlertDialog.BUTTON_POSITIVE);
        lit.run();
        com.fadcam.ui.faditor.util.HoverLabels.watch(d);
        d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String send = key[0].isEmpty() ? was : join(mods, key[0]);
            if (made.with(name.getText().toString(), send)) d.dismiss();
            else sum.setText(R.string.portal_omni_need);
        });
    }

    private static LinearLayout.LayoutParams cell(int dp) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, 46 * dp, 1);
        p.setMargins(2 * dp, 2 * dp, 2 * dp, 2 * dp);
        return p;
    }

    private static PortalKeys.Key made(String label, boolean on) {
        PortalKeys.Key k = new PortalKeys.Key(PortalKeys.Do.KEY, label, "", "");
        k.lit = on ? PortalKeys.ONCE : PortalKeys.OFF;
        return k;
    }

    private static PortalOmnibar.Cap cap(Context c, String label, boolean on) {
        PortalOmnibar.Cap b = new PortalOmnibar.Cap(c);
        b.set(made(label, on), null);
        return b;
    }

    private static String join(List<String> mods, String key) {
        StringBuilder out = new StringBuilder();
        for (String m : PortalShortcut.MODS) {
            if (mods.contains(m)) out.append(Character.toUpperCase(m.charAt(0))).append(m.substring(1)).append('+');
        }
        return out + key;
    }

    /** "Let the computer choose", then each program's. The ids stand in `ids`. */
    static List<String> programs(Context c, Map<String, String> names, List<String> ids) {
        List<String> rows = new ArrayList<>();
        ids.add("");
        rows.add(c.getString(R.string.portal_omni_auto));
        names.forEach((id, name) -> {
            ids.add(id);
            rows.add(name);
        });
        return rows;
    }
}
