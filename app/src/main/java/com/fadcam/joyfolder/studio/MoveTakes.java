package com.fadcam.joyfolder.studio;

import android.text.format.DateUtils;
import android.text.format.Formatter;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;

import com.fadcam.R;
import com.fadcam.ui.dialogkit.JoyToast;
import com.fadcam.ui.faditor.SheetKit;
import com.fadcam.ui.faditor.Studio;
import com.fadcam.ui.faditor.export.ExportService;
import com.fadcam.ui.type.Type;

import java.io.File;

/**
 * The recordings an uninstall would delete, and moving them to the person's folder (FR2-d): what it needs, how it goes, what waits
 * for its day, and the way back. The same words and buttons on "Films and space" and on the older space page.
 */
public final class MoveTakes {
    private final AppCompatActivity page;
    private final Runnable changed;

    /** @param changed something was begun or is done: look again */
    public MoveTakes(@NonNull AppCompatActivity page, @NonNull Runnable changed) {
        this.page = page;
        this.changed = changed;
    }

    /** The few words beside the row's name. */
    @NonNull public CharSequence inShort(@NonNull RecordingsMoveRun.Status t) {
        if (RecordingsMoveRun.now() != null) return page.getString(R.string.space_move_now);
        if (t.plan != null) return size(t.plan.bytes);
        return page.getString(R.string.space_move_done);
    }

    public void fill(@NonNull LinearLayout in, @NonNull RecordingsMoveRun.Status t) {
        if (RecordingsMoveRun.now() != null) {
            going(in);
            return;
        }
        if (t.inside > 0) {
            boolean can = t.plan != null && t.plan.takes.size() == t.inside;
            say(in, page.getResources().getQuantityString(can ? R.plurals.space_only_inside_move : R.plurals.space_only_inside,
                    t.inside, t.inside, size(t.insideBytes)), true);
        }
        if (t.plan != null) {
            say(in, page.getString(R.string.space_move_room, size(t.plan.bytes), size(t.plan.free)), false);
            if (t.plan.goes > 1) say(in, page.getString(R.string.space_move_goes, t.plan.goes), false);
            if ((t.plan.goes > 1 || !t.plan.tooBig.isEmpty()) && t.trashBytes > 0) {
                say(in, page.getString(R.string.space_move_trash, size(t.trashBytes)), false);
            }
            for (File f : t.plan.tooBig) say(in, page.getString(R.string.space_move_too_big, f.getName(), size(f.length())), false);
            if (t.plan.goes > 0) {
                int n = t.plan.takes.size() - t.plan.tooBig.size();
                button(in, page.getResources().getQuantityString(R.plurals.space_move_go, n, n), true, () -> begin(false));
            }
        }
        for (String why : t.kept) say(in, page.getString(R.string.space_move_kept, why), false);
        if (t.waiting > 0) {
            say(in, page.getResources().getQuantityString(R.plurals.space_move_waiting, t.waiting, t.waiting, DateUtils.formatDateTime(page,
                    t.nextAt, DateUtils.FORMAT_SHOW_TIME | DateUtils.FORMAT_SHOW_WEEKDAY)), false);
        }
        if (t.undoable > 0) button(in, page.getString(R.string.space_move_back), false, () -> begin(true));
    }

    private void going(LinearLayout in) {
        TextView words = say(in, "", false);
        button(in, page.getString(R.string.space_move_stop), false, () -> RecordingsMoveRun.stop(page));
        words.post(new Runnable() {
            @Override public void run() {
                if (page.isFinishing() || !words.isAttachedToWindow()) return;
                String now = RecordingsMoveRun.now();
                if (now == null) {
                    changed.run();
                    return;
                }
                words.setText(now.isEmpty() ? page.getString(R.string.space_move_begins) : now);
                words.postDelayed(this, 500);
            }
        });
    }

    private void begin(boolean back) {
        int why = ShareInbox.openProjectId() != null ? R.string.space_move_close_project
                : ExportService.isRunning(page) ? R.string.space_move_export_running
                : RecordingsMoveRun.recording(page) ? R.string.space_move_recording : 0;
        if (why != 0) {
            JoyToast.warn(page, why, JoyToast.LENGTH_LONG).show();
            return;
        }
        Runnable done = () -> {
            if (!page.isFinishing()) changed.run();
        };
        if (back) RecordingsMoveRun.putBack(page, done);
        else RecordingsMoveRun.move(page, done);
        changed.run();
    }

    private TextView say(LinearLayout in, String words, boolean careful) {
        TextView t = new TextView(page);
        t.setText(words);
        t.setTextSize(12.5f);
        t.setTextColor(careful ? Studio.CAREFUL : Studio.INK_DIM);
        t.setLineSpacing(0, 1.15f);
        Type.body(t, Type.REGULAR);
        put(in, t, LinearLayout.LayoutParams.MATCH_PARENT);
        return t;
    }

    private void button(LinearLayout in, String words, boolean first, Runnable go) {
        put(in, SheetKit.pillButton(page, words, first, v -> go.run()), LinearLayout.LayoutParams.WRAP_CONTENT);
    }

    private void put(LinearLayout in, View v, int width) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(width, LinearLayout.LayoutParams.WRAP_CONTENT);
        if (in.getChildCount() > 0) lp.topMargin = SheetKit.dp(page, 10);
        in.addView(v, lp);
    }

    private String size(long bytes) {
        return Formatter.formatShortFileSize(page, bytes);
    }
}
