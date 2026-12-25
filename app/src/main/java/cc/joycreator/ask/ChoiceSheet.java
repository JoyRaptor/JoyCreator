package cc.joycreator.ask;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CompoundButton;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.R;
import com.fadcam.ui.faditor.SheetKit;
import com.fadcam.ui.faditor.Studio;
import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/** One question on a sheet: which of these, or yes or no. A tap answers it; there is nothing to confirm. */
public final class ChoiceSheet {
    private final Context c;
    private final CharSequence title;
    @Nullable private final CharSequence about;
    private final List<Object[]> rows = new ArrayList<>();
    @Nullable private String now;

    /** @param about what the choice is about, or null when the title says it all */
    public ChoiceSheet(@NonNull Context c, @NonNull CharSequence title, @Nullable CharSequence about) {
        this.c = c;
        this.title = title;
        this.about = about;
    }

    public ChoiceSheet row(@NonNull String key, @NonNull CharSequence name, @Nullable CharSequence hint) {
        rows.add(new Object[]{key, name, hint});
        return this;
    }

    public ChoiceSheet now(@Nullable String key) {
        now = key;
        return this;
    }

    /** One of the rows; the one in use has the check mark. {@code picked} hears only of another one. */
    @NonNull public BottomSheetDialog pick(@NonNull Consumer<String> picked) {
        BottomSheetDialog d = sheet();
        LinearLayout list = new LinearLayout(c);
        list.setOrientation(LinearLayout.VERTICAL);
        for (Object[] r : rows) {
            boolean here = r[0].equals(now);
            TextView mark = new TextView(c);
            mark.setTypeface(SheetKit.icons(c));
            mark.setText("check");
            mark.setTextSize(20f);
            mark.setTextColor(Studio.ARMED);
            mark.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            mark.setVisibility(here ? View.VISIBLE : View.INVISIBLE);
            LinearLayout row = SheetKit.detailRow(c, null, 0, (CharSequence) r[1], (CharSequence) r[2], mark, true);
            row.setSelected(here);
            row.setOnClickListener(v -> {
                d.dismiss();
                if (!here) picked.accept((String) r[0]);
            });
            list.addView(row);
        }
        ScrollView scroll = new ScrollView(c);
        scroll.addView(list);
        fill(d, about, scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        return d;
    }

    /** On or off: the sheet stays, so what was done is seen. */
    @NonNull public BottomSheetDialog tick(boolean on, @NonNull Consumer<Boolean> ticked) {
        BottomSheetDialog d = sheet();
        CompoundButton box = SheetKit.tickBox(c);
        box.setChecked(on);
        box.setClickable(false);
        box.setFocusable(false);
        LinearLayout row = SheetKit.detailRow(c, null, 0, c.getString(R.string.ask_on), about, box, true);
        SheetKit.label(row, title);
        row.setOnClickListener(v -> {
            box.toggle();
            ticked.accept(box.isChecked());
        });
        fill(d, null, row, (LinearLayout.LayoutParams) row.getLayoutParams());
        return d;
    }

    private BottomSheetDialog sheet() {
        BottomSheetDialog d = new BottomSheetDialog(c, R.style.CustomBottomSheetDialogTheme);
        SheetKit.install(d, s -> {
            BottomSheetBehavior<View> b = BottomSheetBehavior.from(s);
            b.setSkipCollapsed(true);
            b.setState(BottomSheetBehavior.STATE_EXPANDED);
        });
        return d;
    }

    private void fill(BottomSheetDialog d, @Nullable CharSequence say, View answer, LinearLayout.LayoutParams place) {
        LinearLayout root = new LinearLayout(c);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(0, 0, 0, SheetKit.dp(c, 16));
        root.addView(SheetKit.header(c, title, null).addTrailing(SheetKit.closeButton(c, d::dismiss)).view);
        if (say != null) root.addView(SheetKit.subtitle(c, say));
        root.addView(answer, place);
        d.setContentView(SheetKit.fitNavBar(root));
        d.show();
    }
}
