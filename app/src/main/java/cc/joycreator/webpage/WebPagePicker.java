package cc.joycreator.webpage;

import android.app.Dialog;
import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.StringRes;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.fadcam.R;
import com.fadcam.ui.dialogkit.DialogKind;
import com.fadcam.ui.dialogkit.KitButtons;
import com.fadcam.ui.faditor.Studio;

import java.util.function.IntConsumer;

/** A saved page to look through, and the sentence to glide to picked with a tap. Fills its window. */
public final class WebPagePicker extends LinearLayout {

    private final WebPageView page;

    /** {@code done} gets the sentence, or -1 for none (only offered with {@code noneToo}). */
    WebPagePicker(@NonNull Context c, @NonNull WebPageFile file, int first, boolean noneToo, @NonNull IntConsumer done, @NonNull Runnable cancel) {
        super(c);
        setOrientation(VERTICAL);
        setBackgroundColor(Studio.PANEL);
        inside(this);
        LinearLayout head = new LinearLayout(c);
        head.setOrientation(VERTICAL);
        head.setPadding(dp(16), dp(12), dp(16), dp(10));
        head.addView(words(c, c.getString(R.string.web_page_pick), 17, Studio.INK));
        head.addView(words(c, file.title + "\n" + file.site() + (file.cut ? "\n" + c.getString(R.string.web_page_cut) : ""), 13, Studio.INK_DIM));
        addView(head);

        LinearLayout row = new LinearLayout(c);
        row.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        row.setPadding(dp(16), dp(10), dp(16), dp(10));
        Button no = button(c, R.string.web_page_cancel, KitButtons.Look.NOT_CHOSEN);
        no.setOnClickListener(v -> cancel.run());
        row.addView(no, buttonPlace());
        if (noneToo) {
            Button none = button(c, R.string.web_page_pick_none, KitButtons.Look.NOT_CHOSEN);
            none.setOnClickListener(v -> done.accept(-1));
            row.addView(none, buttonPlace());
        }
        Button go = button(c, R.string.web_page_pick_done, KitButtons.Look.CHOSEN);
        row.addView(go, buttonPlace());

        ScrollView scroll = new ScrollView(c);
        WebPageView[] made = new WebPageView[1];
        page = made[0] = new WebPageView(c, file, () -> {
            boolean on = made[0].picked() >= 0;
            go.setEnabled(on);
            go.setAlpha(on ? 1f : 0.4f);
        });
        go.setOnClickListener(v -> done.accept(page.picked()));
        page.pick(first);
        scroll.addView(page, new ScrollView.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        addView(scroll, new LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f));
        addView(row, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        if (first >= 0) scroll.post(() -> scroll.scrollTo(0, Math.max(0, page.top(first) - scroll.getHeight() / 3)));
    }

    /** Over the editor: the sentence of a page that is on the film already. */
    public static void show(@NonNull Context c, @NonNull WebPageFile file, int first, @NonNull IntConsumer done) {
        Dialog d = new Dialog(c, android.R.style.Theme_Material_NoActionBar);
        d.setContentView(new WebPagePicker(c, file, first, false, n -> {
            d.dismiss();
            done.accept(n);
        }, d::dismiss));
        d.show();
    }

    /** Keeps {@code v}'s content clear of the bars, the cut-out and the keyboard. */
    static void inside(@NonNull View v) {
        ViewCompat.setOnApplyWindowInsetsListener(v, (x, all) -> {
            Insets i = all.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout() | WindowInsetsCompat.Type.ime());
            x.setPadding(i.left, i.top, i.right, i.bottom);
            return WindowInsetsCompat.CONSUMED;
        });
    }

    static TextView words(@NonNull Context c, @NonNull CharSequence s, int sp, int colour) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(colour);
        t.setTypeface(KitButtons.body(c, sp > 15 ? 700 : 500));
        t.setLineSpacing(0f, 1.15f);
        return t;
    }

    static Button button(@NonNull Context c, @StringRes int words, @NonNull KitButtons.Look look) {
        return KitButtons.make(c, c.getString(words), DialogKind.Tone.GO, look, c.getString(words));
    }

    private LayoutParams buttonPlace() {
        LayoutParams p = new LayoutParams(LayoutParams.WRAP_CONTENT, dp(48));
        p.setMarginStart(dp(8));
        return p;
    }

    private int dp(int n) { return Math.round(n * getResources().getDisplayMetrics().density); }
}
