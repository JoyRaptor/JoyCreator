package cc.joycreator.portal;

import android.content.Context;
import android.text.InputType;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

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
        AlertDialog shown = new AlertDialog.Builder(c).setTitle(title)
                .setItems(rows.toArray(new String[0]), (d, at) -> picked.accept(at)).show();
        com.fadcam.ui.faditor.util.HoverLabels.watch(shown);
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
        sum.setTextSize(18);
        sum.setGravity(Gravity.CENTER);
        sum.setPadding(0, 12 * dp, 0, 8 * dp);
        Runnable say = () -> sum.setText(key[0].isEmpty() && mods.isEmpty() ? was : join(mods, key[0]));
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
        PortalOmnibar.Cap[] lit = {null};
        LinearLayout row = null;
        for (String k : PortalShortcut.choices()) {
            if (row == null || row.getChildCount() == 6) rows.addView(row = new LinearLayout(c));
            PortalOmnibar.Cap b = cap(c, k, k.equalsIgnoreCase(key[0]));
            if (k.equalsIgnoreCase(key[0])) lit[0] = b;
            b.setOnClickListener(v -> {
                if (lit[0] != null) lit[0].set(made(lit[0].key.label, false), null);
                b.set(made(k, true), null);
                lit[0] = b;
                key[0] = k;
                say.run();
            });
            row.addView(b, cell(dp));
        }
        ScrollView scroll = new ScrollView(c);
        scroll.addView(rows);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1);
        p.topMargin = 8 * dp;
        p.height = 220 * dp;
        p.weight = 0;
        all.addView(scroll, p);

        AlertDialog d = new AlertDialog.Builder(c).setTitle(title).setView(all)
                .setPositiveButton(R.string.portal_omni_save, null)
                .setNegativeButton(R.string.portal_omni_cancel, null).show();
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
