package com.fadcam.ui.library;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.fadcam.ui.faditor.SheetKit;
import com.fadcam.ui.trash.TrashSelection;

import java.util.ArrayList;
import java.util.List;

/**
 * The grid (or list) itself: date-band headings that span the full width, and cards. Tap opens,
 * long-press asks what to do with it. While choosing, both toggle the card instead (the fragment decides). Ids are stable, so a refresh that changes nothing visible
 * repaints nothing visible.
 */
final class LibraryAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {

    interface Listener {
        void onOpen(@NonNull LibraryItem item);
        void onMenu(@NonNull LibraryItem item);
    }

    static final int TYPE_HEADER = 0, TYPE_CARD = 1, TYPE_ROW = 2;

    private static final Object CHOICE = new Object();

    private final Listener listener;
    private final TrashSelection selection;
    private boolean choosing;
    private List<LibrarySections.Row> rows = new ArrayList<>();
    private boolean list;
    private boolean bySize;

    LibraryAdapter(@NonNull TrashSelection selection, @NonNull Listener listener) {
        this.selection = selection;
        this.listener = listener;
        setHasStableIds(true);
    }

    /** LIB-x1: where the card for {@code key} sits now, or -1 when it is not shown. */
    int positionOf(@NonNull String key) {
        for (int i = 0; i < rows.size(); i++) {
            LibrarySections.Row r = rows.get(i);
            if (!r.isHeader() && r.item != null && key.equals(r.item.key)) return i;
        }
        return -1;
    }

    void submit(@NonNull List<LibrarySections.Row> rows, boolean list) {
        submit(rows, list, false);
    }

    /** bySize: sorted biggest first (P083), so every card, grid ones too, leads its line with its size. */
    void submit(@NonNull List<LibrarySections.Row> rows, boolean list, boolean bySize) {
        final List<LibrarySections.Row> old = this.rows;
        final boolean sameLayout = this.list == list && this.bySize == bySize;
        this.rows = rows;
        this.list = list;
        this.bySize = bySize;
        if (!sameLayout || old.isEmpty()) {
            notifyDataSetChanged();
            return;
        }
        // R3-LIB-04: only the cards whose content changed are rebound; a refresh that changes nothing visible no
        // longer clears and reloads every visible picture (and restarts every moving sheet).
        final int[] changed = {0}, told = {0};
        final RowsDiff.Told count = new RowsDiff.Told() {
            @Override public void went(int at, int n) { told[0]++; }
            @Override public void came(int at, int n) { told[0]++; }
            @Override public void stayed(int was, int is) { }
        };
        final List<String> before = keys(old), now = keys(rows);
        RowsDiff.tell(before, now, count);
        if (told[0] > 100) {   // another order: the list view would work through every small move by itself
            notifyDataSetChanged();
            com.fadcam.FLog.d("LibraryAdapter", "refresh: " + rows.size() + " rows, in another order");
            return;
        }
        RowsDiff.tell(before, now, new RowsDiff.Told() {
            @Override public void went(int at, int n) { notifyItemRangeRemoved(at, n); }
            @Override public void came(int at, int n) { notifyItemRangeInserted(at, n); }
            @Override public void stayed(int was, int is) {
                LibrarySections.Row a = old.get(was), b = rows.get(is);
                if (a.isHeader() ? a.bandCount == b.bandCount : a.item.sameShown(b.item)) return;
                changed[0]++;
                notifyItemChanged(is);
            }
        });
        com.fadcam.FLog.d("LibraryAdapter", "refresh: " + rows.size() + " rows, " + changed[0] + " rebound");
        // A kept card keeps its previous LibraryItem object; it has the same content, which is all a tap reads.
    }

    private static List<String> keys(List<LibrarySections.Row> rows) {
        List<String> out = new ArrayList<>(rows.size());
        for (LibrarySections.Row r : rows) out.add(r.isHeader() ? "\n" + r.band : r.item.key);   // no file's name holds a line's end
        return out;
    }

    /** Choosing started, stopped or changed: repaint the marks only, never the pictures. */
    void choiceChanged(boolean choosing) {
        this.choosing = choosing;
        notifyItemRangeChanged(0, getItemCount(), CHOICE);
    }

    /** Headings take the whole row; cards take one column. */
    @NonNull
    GridLayoutManager.SpanSizeLookup spans(@NonNull GridLayoutManager glm) {
        return new GridLayoutManager.SpanSizeLookup() {
            @Override
            public int getSpanSize(int position) {
                return getItemViewType(position) == TYPE_HEADER ? glm.getSpanCount() : 1;
            }
        };
    }

    @Override
    public int getItemCount() {
        return rows.size();
    }

    @Override
    public int getItemViewType(int position) {
        if (rows.get(position).isHeader()) return TYPE_HEADER;
        return list ? TYPE_ROW : TYPE_CARD;
    }

    @Override
    public long getItemId(int position) {
        LibrarySections.Row r = rows.get(position);
        return r.isHeader() ? -1L - r.band.ordinal() : (hash64(r.item.key) & Long.MAX_VALUE);
    }

    /** FNV-1a, 64 bits: a 32-bit String.hashCode can collide across a few thousand keys. */
    private static long hash64(@NonNull String s) {
        long h = 0xcbf29ce484222325L;
        for (int i = 0; i < s.length(); i++) {
            h ^= s.charAt(i);
            h *= 0x100000001b3L;
        }
        return h;
    }

    @NonNull
    @Override
    public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int type) {
        Context c = parent.getContext();
        if (type == TYPE_HEADER) {
            View h = SheetKit.sectionLabel(c, "", 0);
            h.setPadding(LibraryViews.dp(c, 6), LibraryViews.dp(c, 14), LibraryViews.dp(c, 6), LibraryViews.dp(c, 6));
            h.setLayoutParams(new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
            return new Holder(h);
        }
        LibraryCardView card = new LibraryCardView(c, type == TYPE_ROW);
        RecyclerView.LayoutParams lp = new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        int m = LibraryViews.dp(c, type == TYPE_ROW ? 1 : 4);
        lp.setMargins(m, m, m, m);
        card.setLayoutParams(lp);
        Holder h = new Holder(card);
        card.setOnClickListener(v -> {
            LibraryItem it = h.item;
            if (it != null) listener.onOpen(it);
        });
        card.setOnLongClickListener(v -> {
            LibraryItem it = h.item;
            if (it == null) return false;
            v.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
            listener.onMenu(it);
            return true;
        });
        return h;
    }

    @Override
    public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position, @NonNull List<Object> payloads) {
        if (!payloads.isEmpty() && payloads.contains(CHOICE)) {
            Holder h = (Holder) holder;
            if (h.item != null && h.itemView instanceof LibraryCardView) {
                ((LibraryCardView) h.itemView).paintChoice(h.item, choosing, selection.contains(h.item.key));
            }
            return;
        }
        super.onBindViewHolder(holder, position, payloads);
    }

    @Override
    public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
        LibrarySections.Row r = rows.get(position);
        Holder h = (Holder) holder;
        if (r.isHeader()) {
            ViewGroup label = (ViewGroup) h.itemView;
            android.widget.TextView t = (android.widget.TextView) label.getChildAt(label.getChildCount() - 1);
            Context c = t.getContext();
            t.setText(c.getString(com.fadcam.R.string.library_band_count,
                    LibraryFormat.bandLabel(c, r.band), r.bandCount));
            h.item = null;
            return;
        }
        h.item = r.item;
        ((LibraryCardView) h.itemView).sizeFirst = bySize;
        ((LibraryCardView) h.itemView).bind(r.item, choosing, selection.contains(r.item.key));
    }

    static final class Holder extends RecyclerView.ViewHolder {
        LibraryItem item;

        Holder(@NonNull View v) {
            super(v);
        }
    }
}
