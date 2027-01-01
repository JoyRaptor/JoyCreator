package com.fadcam.ui.faditor.tools;

import android.content.Context;
import android.graphics.Rect;
import android.view.View;
import android.view.ViewGroup;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.R;
import com.fadcam.ui.dialogkit.JoyToast;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.model.TimerSpec;
import com.fadcam.ui.faditor.tools.ObjectDrawer.Kit;

/**
 * STU-timerhand: the rows of a title's Text tab that make it a countdown, a clock or a counter, say what it counts and
 * what it shows, and turn it back into words. From and to are the title's own start and end, set by the line above.
 *
 * <p>The rows only read the title; every press goes through the {@link Host} as one change.</p>
 */
public final class TitleTimerRows extends LinearLayout {

    /** The editor: puts {@code next} on the title (null: plain words) as one undo step. */
    public interface Host {
        void change(@Nullable TimerSpec next, @NonNull String undoLabel);
    }

    /** One thing a timer may show, flipped on a copy. */
    private interface Flip { void on(@NonNull TimerSpec spec); }

    private static final int LABEL_DP = 52;

    private final TextOverlayItem item;
    private final Host host;
    private final TextView off, down, up, ofTitle, ofFilm, hours, minutes, seconds, frames, thousandths, note;
    private final View ofRow, showsRow;

    public TitleTimerRows(@NonNull Context c, @NonNull TextOverlayItem item, @NonNull Host host) {
        super(c);
        this.item = item;
        this.host = host;
        setOrientation(VERTICAL);

        LinearLayout kind = chips(c);
        off = chip(kind, R.string.title_timer_off, R.string.title_timer_tip_off, () -> {
            if (item.getTimerSpec() != null) host.change(null, c.getString(R.string.title_timer_undo_off));
        });
        down = chip(kind, R.string.title_timer_down, R.string.title_timer_tip_down,
                () -> count(TimerSpec.Direction.COUNT_DOWN, R.string.title_timer_down));
        up = chip(kind, R.string.title_timer_up, R.string.title_timer_tip_up,
                () -> count(TimerSpec.Direction.COUNT_UP, R.string.title_timer_up));
        addRow(R.string.title_timer_timer, kind);

        LinearLayout of = chips(c);
        ofTitle = chip(of, R.string.title_timer_of_title, R.string.title_timer_tip_of_title, () -> over(TimerSpec.Basis.RELATIVE));
        ofFilm = chip(of, R.string.title_timer_of_film, R.string.title_timer_tip_of_film, () -> over(TimerSpec.Basis.ABSOLUTE));
        ofRow = addRow(R.string.title_timer_of, of);

        LinearLayout shows = chips(c);
        hours = field(shows, R.string.studio_timer_field_hours, s -> s.setShowHours(!s.isShowHours()));
        minutes = field(shows, R.string.studio_timer_field_minutes, s -> s.setShowMinutes(!s.isShowMinutes()));
        seconds = field(shows, R.string.studio_timer_field_seconds, s -> s.setShowSeconds(!s.isShowSeconds()));
        frames = chip(shows, R.string.title_timer_frames, R.string.title_timer_tip_frames, () -> fine(TimerSpec.Precision.FRAMES));
        thousandths = chip(shows, R.string.title_timer_thousandths, R.string.title_timer_tip_thousandths,
                () -> fine(TimerSpec.Precision.MILLIS));
        showsRow = addRow(R.string.title_timer_shows, shows);

        note = Kit.note(c, "");
        addView(note);
        refresh();
    }

    // ---- building -----------------------------------------------------------------------------------

    private static LinearLayout chips(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(HORIZONTAL);
        return l;
    }

    /** The label, and its chips on a line that scrolls sideways where they do not fit. */
    private View addRow(int label, LinearLayout chips) {
        Context c = getContext();
        LinearLayout row = Kit.row(c);
        row.addView(Kit.rowLabel(c, c.getString(label), LABEL_DP));
        HorizontalScrollView line = new HorizontalScrollView(c);
        line.setHorizontalScrollBarEnabled(false);
        line.addView(chips);
        row.addView(line, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        addView(row);
        return row;
    }

    private TextView chip(LinearLayout row, int words, int tip, Runnable press) {
        return chip(row, words, getContext().getString(tip), press);
    }

    private TextView chip(LinearLayout row, int words, String tip, Runnable press) {
        Context c = getContext();
        TextView t = Kit.chip(c, c.getString(words));
        Kit.describe(t, tip);
        Kit.pressable(t);
        t.setOnClickListener(v -> press.run());
        row.addView(t, Kit.chipLp(c));
        return t;
    }

    private TextView field(LinearLayout row, int words, Flip flip) {
        Context c = getContext();
        return chip(row, words, c.getString(R.string.title_timer_tip_shows, c.getString(words)), () -> show(flip));
    }

    // ---- behaviour ----------------------------------------------------------------------------------

    private void count(TimerSpec.Direction way, int undoLabel) {
        TimerSpec now = item.getTimerSpec();
        if (now != null && now.getDirection() == way) return;
        TimerSpec next = now == null ? new TimerSpec() : now.copy();
        next.setDirection(way);
        host.change(next, getContext().getString(undoLabel));
        // Its other rows have just appeared, on a phone below the drawer's edge.
        if (now == null) post(() -> requestRectangleOnScreen(new Rect(0, 0, getWidth(), getHeight())));
    }

    private void over(TimerSpec.Basis basis) {
        TimerSpec now = item.getTimerSpec();
        if (now == null || now.getBasis() == basis) return;
        TimerSpec next = now.copy();
        next.setBasis(basis);
        host.change(next, getContext().getString(R.string.title_timer_undo_of));
    }

    private void fine(TimerSpec.Precision p) {
        show(s -> s.setPrecision(s.getPrecision() == p ? TimerSpec.Precision.NONE : p));
    }

    /** The last thing shown stays: a timer that shows nothing would leave no title in the picture. */
    private void show(Flip flip) {
        TimerSpec now = item.getTimerSpec();
        if (now == null) return;
        TimerSpec next = now.copy();
        flip.on(next);
        if (!next.hasAnyField()) {
            JoyToast.warn(getContext(), R.string.studio_timer_needs_one_field, android.widget.Toast.LENGTH_SHORT).show();
            return;
        }
        host.change(next, getContext().getString(R.string.title_timer_undo_shows));
    }

    /** Built before the drawer has taken its own colour: the lit chips are painted again as they come on screen. */
    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        refresh();
    }

    /** Show what the title is now. */
    public void refresh() {
        TimerSpec s = item.getTimerSpec();
        boolean on = s != null;
        Kit.setChipOn(off, !on);
        Kit.setChipOn(down, on && s.getDirection() == TimerSpec.Direction.COUNT_DOWN);
        Kit.setChipOn(up, on && s.getDirection() == TimerSpec.Direction.COUNT_UP);
        int rows = on ? VISIBLE : GONE;
        ofRow.setVisibility(rows);
        showsRow.setVisibility(rows);
        note.setVisibility(rows);
        if (!on) return;
        boolean film = s.getBasis() == TimerSpec.Basis.ABSOLUTE;
        Kit.setChipOn(ofTitle, !film);
        Kit.setChipOn(ofFilm, film);
        Kit.setChipOn(hours, s.isShowHours());
        Kit.setChipOn(minutes, s.isShowMinutes());
        Kit.setChipOn(seconds, s.isShowSeconds());
        Kit.setChipOn(frames, s.getPrecision() == TimerSpec.Precision.FRAMES);
        Kit.setChipOn(thousandths, s.getPrecision() == TimerSpec.Precision.MILLIS);
        note.setText(film ? R.string.title_timer_note_film : R.string.title_timer_note_title);
    }
}
