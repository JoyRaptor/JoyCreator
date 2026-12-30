package com.fadcam.ui.library;

import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.RecyclerView;

import com.fadcam.joyfolder.StoryBoard;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * The Story Board's cards in story order (FLD-d, pick D2): each shows its place; hold one and drag to move it. The
 * drag reorders only the screen while the finger is down; letting go hands the card's new place to the screen as ONE
 * change (one undo). While a tag or a search hides some cards, the shown places are still the story's own, and
 * dragging is off (a move among hidden cards would be a guess).
 */
final class StoryBoardAdapter extends RecyclerView.Adapter<StoryBoardAdapter.Holder> {

    interface Listener {
        void onTap(@NonNull StoryBoard.Card card);
        void onHold(@NonNull StoryBoard.Card card);
        /** A drag let go: {@code place} is the card's new 1-based place in the story. */
        void onMoved(@NonNull StoryBoard.Card card, int place);
    }

    static final class Holder extends RecyclerView.ViewHolder {
        final StoryBoardCardView card;

        Holder(@NonNull StoryBoardCardView v) {
            super(v);
            card = v;
        }
    }

    private final Listener listener;
    private final List<StoryBoard.Card> shown = new ArrayList<>();
    private StoryBoard board;
    private Map<String, LibraryItem> items = Collections.emptyMap();
    private StoryBoardLook look;
    private boolean filtered;
    private int cardHeightPx, thumbPx;
    private final ItemTouchHelper dragger;

    StoryBoardAdapter(@NonNull Listener l) {
        listener = l;
        dragger = new ItemTouchHelper(new ItemTouchHelper.SimpleCallback(
                ItemTouchHelper.UP | ItemTouchHelper.DOWN | ItemTouchHelper.LEFT | ItemTouchHelper.RIGHT, 0) {
            private StoryBoard.Card dragging;
            private int over;   // the 1-based place the dragged card was last over
            private String on;  // the board it is on

            @Override
            // The drag starts from the card's own long press (bind): the app gives every named tappable view a hover
            // label, and that label took the long press, so the helper's own long-press detection never moved a card.
            public boolean isLongPressDragEnabled() { return false; }

            @Override
            public boolean onMove(@NonNull RecyclerView rv, @NonNull RecyclerView.ViewHolder from,
                                  @NonNull RecyclerView.ViewHolder to) {
                int a = from.getBindingAdapterPosition(), b = to.getBindingAdapterPosition();
                if (a < 0 || b < 0 || filtered) return false;
                if (dragging == null) dragging = shown.get(a);
                android.util.Log.i("StoryBoard", "drag over " + a + " -> " + b);
                shown.add(b, shown.remove(a));
                over = b + 1;
                on = board.id;
                notifyItemMoved(a, b);
                return true;
            }

            @Override
            public void onSwiped(@NonNull RecyclerView.ViewHolder h, int dir) { }

            @Override
            public void onSelectedChanged(RecyclerView.ViewHolder h, int state) {
                super.onSelectedChanged(h, state);
                if (state == ItemTouchHelper.ACTION_STATE_DRAG && h != null) {
                    android.util.Log.i("StoryBoard", "drag start at " + h.getBindingAdapterPosition());
                    if (!com.fadcam.ui.motion.Motion.reduced(h.itemView.getContext())) {   // reduced motion: it is held, it does not grow
                        h.itemView.setScaleX(1.05f);
                        h.itemView.setScaleY(1.05f);
                    }
                    if (h.itemView instanceof StoryBoardCardView) ((StoryBoardCardView) h.itemView).setLifted(true);   // off the board: its tape stays behind
                    h.itemView.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
                }
            }

            @Override
            public void clearView(@NonNull RecyclerView rv, @NonNull RecyclerView.ViewHolder h) {
                super.clearView(rv, h);
                h.itemView.setScaleX(1f);
                h.itemView.setScaleY(1f);
                if (h.itemView instanceof StoryBoardCardView) ((StoryBoardCardView) h.itemView).setLifted(false);
                StoryBoard.Card moved = dragging;
                dragging = null;
                if (moved == null) return;
                int place = over;   // not looked up in shown: the screen may have been drawn afresh since the finger let go
                android.util.Log.i("StoryBoard", "drop at place " + place);
                // Said once the list is at rest: this can come from inside its own layout (a chip pressed while the card
                // settles), and changing the list there stops the app.
                final String from = on;
                rv.post(() -> {
                    if (!from.equals(board.id)) return;   // another board was picked meanwhile
                    if (place != board.placeOf(moved.id)) listener.onMoved(moved, place);
                    else notifyDataSetChanged();   // back where it was: numbers as they were
                });
            }
        });
    }

    void attach(@NonNull RecyclerView rv) {
        dragger.attachToRecyclerView(rv);
    }

    void setSizes(int cardHeightPx, int thumbPx) {
        if (this.cardHeightPx == cardHeightPx && this.thumbPx == thumbPx) return;
        this.cardHeightPx = cardHeightPx;
        this.thumbPx = thumbPx;
        notifyDataSetChanged();
    }

    void show(@NonNull StoryBoard b, @NonNull List<StoryBoard.Card> cards, @NonNull Map<String, LibraryItem> items,
              @NonNull StoryBoardLook look, boolean filtered) {
        board = b;
        this.items = items;
        this.look = look;
        this.filtered = filtered;
        shown.clear();
        shown.addAll(cards);
        notifyDataSetChanged();
    }

    /** The name a card shows (the Library's name, a note's first words, or the kind of thing it was). */
    @NonNull
    static String shownName(@NonNull android.content.Context c, @NonNull StoryBoard.Card card, LibraryItem it) {
        if (it != null) return it.name;
        if (card.kind == StoryBoard.Kind.NOTE) return card.note == null ? "" : card.note;
        if (card.kind == StoryBoard.Kind.SNAPSHOT) return c.getString(com.fadcam.R.string.storyboard_kind_snapshot);
        String rel = card.rel == null ? "" : card.rel;
        return com.fadcam.joyfolder.FileKind.baseOf(com.fadcam.joyfolder.Placement.nameOf(rel));
    }

    @NonNull
    @Override
    public Holder onCreateViewHolder(@NonNull ViewGroup parent, int type) {
        StoryBoardCardView v = new StoryBoardCardView(parent.getContext());
        v.setLayoutParams(new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, cardHeightPx));
        return new Holder(v);
    }

    @Override
    public void onBindViewHolder(@NonNull Holder h, int pos) {
        StoryBoard.Card card = shown.get(pos);
        LibraryItem it = items.get(card.id);
        // While dragging, the numbers follow the finger; otherwise each card shows its place in the whole story.
        int place = filtered ? board.placeOf(card.id) : pos + 1;
        h.card.getLayoutParams().height = cardHeightPx;   // made before the phone was turned, perhaps
        h.card.setThumbPx(thumbPx);
        h.card.bind(look, card, place, it, shownName(h.itemView.getContext(), card, it));
        h.card.setOnClickListener(v -> listener.onTap(card));
        h.card.setOnLongClickListener(v -> {
            if (filtered) listener.onHold(card);
            else {
                android.util.Log.i("StoryBoard", "hold to drag " + h.getBindingAdapterPosition());
                dragger.startDrag(h);
            }
            return true;
        });
    }

    @Override
    public int getItemCount() {
        return shown.size();
    }
}
