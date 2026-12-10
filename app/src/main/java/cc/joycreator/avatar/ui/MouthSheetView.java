package cc.joycreator.avatar.ui;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.appcompat.widget.TooltipCompat;

import cc.joycreator.avatar.intake.MouthSort;
import cc.joycreator.avatar.intake.SheetCutter;

import com.fadcam.R;
import com.fadcam.ui.faditor.Studio;

import java.util.ArrayList;
import java.util.List;

/**
 * P113, "Mouths from a sheet": the sheet cut on an even grid (4 by 4 to start), every mouth as a small picture with the sound the
 * pixels say it is. Tap a mouth, tap its sound to change it (one drawing per sound; the guess always keeps a way back). Put on takes
 * the mouths and their sounds; the room makes them the character's talking mouth at every head angle as one undo step.
 */
public final class MouthSheetView extends FrameLayout {

    public interface Listener {
        /** The cut mouths (in reading order), each with where it sat in its cell and its sound (null: unsorted). */
        void putOn(List<SheetCutter.Piece> pieces, List<int[]> inCell, String[] sounds);

        void cancel();
    }

    private final SheetCutter.Sheet sheet;
    private final Listener listener;
    private final float dp;
    private int across = 4, down = 4, chosen = 0;
    private final List<SheetCutter.Piece> pieces = new ArrayList<>();
    private final List<int[]> inCell = new ArrayList<>();
    private final List<Bitmap> thumbs = new ArrayList<>();
    private String[] sounds = new String[0];
    private final LinearLayout grid, soundRow, tools, bar;
    private final TextView note;

    public MouthSheetView(Context c, SheetCutter.Sheet sheet, Listener l) {
        super(c);
        this.sheet = sheet;
        this.listener = l;
        dp = c.getResources().getDisplayMetrics().density;
        setBackgroundColor(Studio.SURFACE);
        setClickable(true);
        LinearLayout col = new LinearLayout(c);
        col.setOrientation(LinearLayout.VERTICAL);
        addView(col, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        TextView title = new TextView(c);
        title.setText(R.string.avatar_mouth_sheet_title);
        title.setTextColor(Studio.INK);
        RoomType.heading(title);
        title.setPadding(px(16), px(12), px(16), px(4));
        col.addView(title);
        note = new TextView(c);
        note.setTextColor(Studio.INK_DIM);
        note.setTextSize(13);
        note.setPadding(px(16), 0, px(16), px(8));
        col.addView(note);
        ScrollView scroll = new ScrollView(c);
        grid = new LinearLayout(c);
        grid.setOrientation(LinearLayout.VERTICAL);
        grid.setPadding(px(12), 0, px(12), 0);
        scroll.addView(grid);
        col.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        TextView is = new TextView(c);
        is.setText(R.string.avatar_mouth_sheet_this_is);
        is.setTextColor(Studio.INK_DIM);
        is.setTextSize(12);
        is.setPadding(px(16), px(8), px(16), px(2));
        col.addView(is);
        soundRow = new LinearLayout(c);
        soundRow.setPadding(px(12), px(2), px(12), px(2));
        HorizontalScrollView ss = RoomChip.fadeEdges(new HorizontalScrollView(c));
        ss.addView(soundRow);
        col.addView(ss);
        tools = new LinearLayout(c);
        tools.setGravity(Gravity.CENTER_VERTICAL);
        tools.setPadding(px(12), px(4), px(12), px(2));
        HorizontalScrollView ts = RoomChip.fadeEdges(new HorizontalScrollView(c));
        ts.addView(tools);
        col.addView(ts);
        bar = new LinearLayout(c);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(px(12), px(4), px(12), px(14));
        col.addView(bar);
        cut();
    }

    private int px(float v) {
        return Math.round(v * dp);
    }

    /** Cut the sheet on the grid and guess every mouth's sound from its pixels. */
    private void cut() {
        for (Bitmap b : thumbs) if (b != null) b.recycle();
        thumbs.clear();
        pieces.clear();
        inCell.clear();
        List<MouthSort.Measure> ms = new ArrayList<>();
        for (SheetCutter.Comp c : SheetCutter.cells(sheet, across, down)) {
            SheetCutter.Piece p = SheetCutter.extract(sheet, c);
            if (p == null) continue;                                         // an empty cell is no mouth
            pieces.add(p);
            inCell.add(new int[]{p.sx - c.cell[0], p.sy - c.cell[1]});
            ms.add(MouthSort.measure(p.px, p.w, p.h));
            thumbs.add(Bitmap.createBitmap(p.px, p.w, p.h, Bitmap.Config.ARGB_8888));
        }
        sounds = MouthSort.guess(ms);
        chosen = 0;
        refresh();
    }

    private void refresh() {
        Context c = getContext();
        note.setText(pieces.isEmpty() ? c.getString(R.string.avatar_mouth_sheet_none) : c.getString(R.string.avatar_mouth_sheet_note, pieces.size()));
        grid.removeAllViews();
        LinearLayout row = null;
        int perRow = Math.max(1, Math.min(across, 6));
        for (int i = 0; i < pieces.size(); i++) {
            if (i % perRow == 0) {
                row = new LinearLayout(c);
                grid.addView(row);
            }
            row.addView(tile(i));
        }
        soundRow.removeAllViews();
        if (!pieces.isEmpty()) {
            String cur = sounds[chosen];
            for (String s : MouthSort.SHAPES) soundRow.addView(RoomChip.make(c, s, s.equals(cur), c.getString(R.string.avatar_hover_mouth_sheet_sound, s), v -> {
                MouthSort.set(sounds, chosen, s);
                refresh();
            }));
            soundRow.addView(RoomChip.make(c, c.getString(R.string.avatar_mouth_sheet_unsorted), cur == null, c.getString(R.string.avatar_hover_mouth_sheet_unsorted), v -> {
                MouthSort.set(sounds, chosen, null);
                refresh();
            }));
        }
        tools.removeAllViews();
        tools.addView(label(c.getString(R.string.avatar_cutter_across, across)));
        tools.addView(iconChip("remove", across > 1, c.getString(R.string.avatar_hover_cutter_fewer), v -> {
            across = Math.max(1, across - 1);
            cut();
        }));
        tools.addView(iconChip("add", across < 12, c.getString(R.string.avatar_hover_cutter_more), v -> {
            across = Math.min(12, across + 1);
            cut();
        }));
        tools.addView(label(c.getString(R.string.avatar_cutter_down, down)));
        tools.addView(iconChip("remove", down > 1, c.getString(R.string.avatar_hover_cutter_fewer), v -> {
            down = Math.max(1, down - 1);
            cut();
        }));
        tools.addView(iconChip("add", down < 12, c.getString(R.string.avatar_hover_cutter_more), v -> {
            down = Math.min(12, down + 1);
            cut();
        }));
        tools.addView(RoomChip.make(c, c.getString(R.string.avatar_mouth_sheet_guess_again), false, c.getString(R.string.avatar_hover_mouth_sheet_guess_again), v -> cut()));
        bar.removeAllViews();
        bar.addView(RoomChip.make(c, c.getString(R.string.avatar_wizard_cancel), false, c.getString(R.string.avatar_hover_wizard_cancel), v -> {
            release();
            listener.cancel();
        }));
        bar.addView(new View(c), new LinearLayout.LayoutParams(0, 1, 1f));
        boolean ok = !pieces.isEmpty();
        TextView put = RoomChip.make(c, c.getString(R.string.avatar_mouth_sheet_put_on), ok, c.getString(R.string.avatar_hover_mouth_sheet_put_on), ok ? v -> {
            List<SheetCutter.Piece> p = new ArrayList<>(pieces);
            List<int[]> o = new ArrayList<>(inCell);
            String[] s = sounds.clone();
            release();
            listener.putOn(p, o, s);
        } : null);
        if (!ok) put.setTextColor(Studio.INK_OFF);
        bar.addView(put);
    }

    /** One mouth: its picture, its number and its sound; the chosen one is solid cyan with its words cut out. */
    private View tile(int i) {
        Context c = getContext();
        boolean on = i == chosen;
        LinearLayout t = new LinearLayout(c);
        t.setOrientation(LinearLayout.VERTICAL);
        t.setGravity(Gravity.CENTER_HORIZONTAL);
        t.setPadding(px(4), px(6), px(4), px(4));
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(px(10));
        bg.setColor(on ? Studio.ARMED : Studio.RAISED);
        t.setBackground(bg);
        ImageView im = new ImageView(c);
        im.setImageBitmap(thumbs.get(i));
        im.setScaleType(ImageView.ScaleType.FIT_CENTER);
        t.addView(im, new LinearLayout.LayoutParams(px(56), px(44)));
        TextView name = new TextView(c);
        String s = sounds[i];
        name.setText(c.getString(R.string.avatar_mouth_sheet_tile, i + 1, s == null ? c.getString(R.string.avatar_mouth_sheet_unsorted) : s));
        name.setTextSize(11);
        name.setSingleLine(true);
        name.setTextColor(on ? Studio.GROUND : (s == null ? Studio.INK_OFF : Studio.LABEL));
        t.addView(name);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(px(72), ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, 0, px(6), px(6));
        t.setLayoutParams(lp);
        String hover = c.getString(R.string.avatar_hover_mouth_sheet_tile, i + 1);
        TooltipCompat.setTooltipText(t, hover);
        t.setContentDescription(hover);
        t.setOnClickListener(v -> {
            chosen = i;
            refresh();
        });
        return t;
    }

    private void release() {
        for (Bitmap b : thumbs) if (b != null) b.recycle();
        thumbs.clear();
    }

    private TextView label(String s) {
        TextView t = new TextView(getContext());
        t.setText(s);
        t.setTextColor(Studio.INK_DIM);
        t.setTextSize(12);
        t.setPadding(px(8), 0, px(6), 0);
        return t;
    }

    private TextView iconChip(String ligature, boolean enabled, String hover, View.OnClickListener tap) {
        TextView t = RoomChip.make(getContext(), ligature, false, hover, enabled ? tap : null);
        if (!enabled) t.setTextColor(Studio.INK_OFF);
        t.setTypeface(com.fadcam.ui.faditor.SheetKit.icons(getContext()));
        t.setTextSize(18);
        return t;
    }
}
