package cc.joycreator.log;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.Spannable;
import android.text.SpannableStringBuilder;
import android.text.TextWatcher;
import android.text.style.BackgroundColorSpan;
import android.text.style.ForegroundColorSpan;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.core.text.HtmlCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.fadcam.R;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/** The log's last lines, numbered, with a field to look for words in them and two arrows from one place to the next. */
public final class LogView extends LinearLayout {
    private static final int FOUND = 0x66FFFF00, AFTER_TYPING_MS = 120;

    private final EditText field;
    private final RecyclerView rows;
    private final HorizontalScrollView wide;
    private final TextView note;
    private final LinearLayoutManager order;
    private final Lines lines = new Lines();
    private final Handler soon = new Handler(Looper.getMainLooper());
    private final Runnable look = () -> look(true);
    private final int accent, grey;
    private List<CharSequence> shown = Collections.emptyList();
    private List<LogRows.Hit> hits = Collections.emptyList();
    private int now;

    public LogView(@NonNull Context c, int accent) {
        super(c);
        this.accent = accent;
        grey = ContextCompat.getColor(c, android.R.color.darker_gray);
        setOrientation(VERTICAL);
        setPadding(dp(14), dp(6), dp(12), dp(6));

        LinearLayout top = new LinearLayout(c);
        top.setPadding(0, 0, 0, dp(6));
        field = new EditText(c);
        field.setHint(R.string.debug_log_search_hint);
        field.setHintTextColor(0xFF777777);
        field.setTextColor(Color.WHITE);
        field.setBackgroundResource(R.drawable.prefs_input_bg);
        field.setPadding(dp(10), dp(10), dp(10), dp(10));
        field.setSingleLine(true);
        field.setImeOptions(EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        field.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int at, int gone, int come) { }

            @Override public void onTextChanged(CharSequence s, int at, int gone, int come) { }

            @Override public void afterTextChanged(Editable s) {
                soon.removeCallbacks(look);
                soon.postDelayed(look, AFTER_TYPING_MS);
            }
        });
        top.addView(field, new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1));
        top.addView(arrow(android.R.drawable.arrow_up_float, R.string.previous, -1), new LayoutParams(dp(40), LayoutParams.MATCH_PARENT));
        top.addView(arrow(android.R.drawable.arrow_down_float, R.string.next, 1), new LayoutParams(dp(40), LayoutParams.MATCH_PARENT));
        addView(top, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        rows = new RecyclerView(c);
        order = new LinearLayoutManager(c);
        rows.setLayoutManager(order);
        rows.setAdapter(lines);
        rows.setPadding(dp(8), dp(8), dp(8), dp(8));
        wide = new HorizontalScrollView(c);
        wide.setHorizontalScrollBarEnabled(true);
        wide.addView(rows, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT));
        addView(wide, new LayoutParams(LayoutParams.MATCH_PARENT, dp(260)));

        note = new TextView(c);
        note.setTextColor(Color.WHITE);
        note.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        note.setPadding(dp(8), dp(12), dp(8), dp(8));
        note.setMinHeight(dp(260));                 // as high as the rows, and higher for large letters: the page scrolls
        note.setVisibility(GONE);
        addView(note, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
    }

    /** The rows of a log as {@link LogRows#split} gives them, read into what is shown. For a background thread. */
    public static List<CharSequence> read(List<String> html) {
        List<CharSequence> out = new ArrayList<>(html.size());
        for (String h : html) out.add(HtmlCompat.fromHtml(h, HtmlCompat.FROM_HTML_MODE_LEGACY));
        return out;
    }

    public void show(List<CharSequence> read) {
        shown = read;
        look(false);
    }

    /** Why there is no log to look at, in its place. */
    public void say(CharSequence why) {
        note.setText(why);
        note.setVisibility(VISIBLE);
        wide.setVisibility(GONE);
    }

    @Override protected void onDetachedFromWindow() {
        soon.removeCallbacks(look);
        super.onDetachedFromWindow();
    }

    private View arrow(int picture, int name, int step) {
        ImageButton b = new ImageButton(getContext());
        b.setImageResource(picture);
        b.setColorFilter(accent);
        b.setBackgroundResource(R.drawable.prefs_input_bg);
        b.setContentDescription(getContext().getString(name));
        b.setOnClickListener(v -> {
            if (!hits.isEmpty()) go((now + step + hits.size()) % hits.size());
        });
        return b;
    }

    private String words() { return field.getText().toString().trim(); }

    private void look(boolean go) {
        hits = LogRows.find(shown, words());
        now = 0;
        if (go && !hits.isEmpty()) go(0);
        else lines.notifyDataSetChanged();
    }

    private void go(int hit) {
        now = hit;
        order.scrollToPositionWithOffset(hits.get(hit).row, dp(24));
        lines.notifyDataSetChanged();
    }

    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    private final class Lines extends RecyclerView.Adapter<RecyclerView.ViewHolder> {

        @NonNull @Override public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int type) {
            TextView t = new TextView(parent.getContext());
            t.setTextColor(Color.WHITE);
            t.setTypeface(Typeface.MONOSPACE);
            t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            return new RecyclerView.ViewHolder(t) { };
        }

        @Override public void onBindViewHolder(@NonNull RecyclerView.ViewHolder h, int row) {
            String number = String.format(Locale.US, "%" + String.valueOf(shown.size()).length() + "d | ", row + 1), words = words();
            SpannableStringBuilder line = new SpannableStringBuilder(number).append(shown.get(row));
            line.setSpan(new ForegroundColorSpan(grey), 0, number.length(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
            LogRows.Hit here = now < hits.size() ? hits.get(now) : null;
            for (int at : LogRows.find(shown.get(row), words)) {
                boolean current = here != null && here.row == row && here.at == at;
                line.setSpan(new BackgroundColorSpan(current ? accent : FOUND), number.length() + at, number.length() + at + words.length(),
                        Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
            ((TextView) h.itemView).setText(line);
        }

        @Override public int getItemCount() { return shown.size(); }
    }
}
