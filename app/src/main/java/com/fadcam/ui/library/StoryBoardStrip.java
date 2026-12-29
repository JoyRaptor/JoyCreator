package com.fadcam.ui.library;

import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.fadcam.R;
import com.fadcam.joyfolder.StoryBoard;
import com.fadcam.ui.type.Type;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The story strip along the bottom of a Story Board (FLD-d, pick C2): every card in story order as a small picture
 * with its number, note cards as a mark between them, the shape of the rough cut Send to Studio will make.
 * A tap on a piece scrolls the board to that card.
 *
 * <p>On the pinboard it is a length of film on the frame's wooden ledge (FLD-d3, owner 12-25: "like a film strip with
 * the sprockets"): see {@link StoryBoardFilm}. A note is a tape splice 64 dp wide, so it can be hit. With the house
 * cards it is the plain row it was.</p>
 */
final class StoryBoardStrip extends LinearLayout {

    interface Listener {
        void onPiece(@NonNull StoryBoard.Card card);
    }

    private final TextView title;
    private final RecyclerView row;
    private final Pieces pieces = new Pieces();
    private final StoryBoardFilm.Size film;
    private final StoryBoardFilm.Base base;
    private boolean asFilm;
    /** Where each piece starts on the film, px from the story's start; one more entry than there are pieces. */
    private int[] starts = {0};

    StoryBoardStrip(@NonNull Context c) {
        super(c);
        setOrientation(VERTICAL);
        film = new StoryBoardFilm.Size(c);
        title = LibraryViews.line(c, 10f, 0xFF71717A, true, Type.MEDIUM);
        addView(title, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        row = new RecyclerView(c);   // only the pieces in sight are made: hundreds were, at every letter of a search
        row.setLayoutManager(new LinearLayoutManager(c, LinearLayoutManager.HORIZONTAL, false));
        row.setItemAnimator(null);
        row.setAdapter(pieces);
        row.setClipToPadding(false);
        addView(row, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48)));
        base = new StoryBoardFilm.Base(c, film, new StoryBoardFilm.Lengths() {
            @Override public int before(int position) { return starts[Math.min(position, starts.length - 1)]; }
            @Override public int total() { return starts[starts.length - 1]; }
        });
        StoryBoardMaterials.of(c).tell(row);
        StoryBoardMaterials.of(c).tell(this);
        lay(false);
    }

    private void lay(boolean film) {
        boolean was = asFilm;
        asFilm = film;
        LayoutParams rl = (LayoutParams) row.getLayoutParams();
        if (film) {
            setPadding(0, dp(9), 0, dp(4));
            title.setPadding(dp(14), 0, dp(14), 0);
            rl.height = this.film.row;
            rl.topMargin = 0;
            row.setPaddingRelative(dp(14), 0, dp(14), 0);
            if (!was) row.addItemDecoration(base);
            if (!(getBackground() instanceof StoryBoardGround.Wood)) setBackground(new StoryBoardGround.Wood(getContext(), false, 31));
        } else {
            int pad = dp(14);
            setPadding(pad, dp(8), pad, dp(10));
            title.setPadding(0, 0, 0, 0);
            rl.height = dp(48);
            rl.topMargin = dp(6);
            row.setPaddingRelative(0, 0, 0, 0);
            if (was) row.removeItemDecoration(base);
            setBackgroundColor(0xE6111114);
        }
        row.setLayoutParams(rl);
    }

    void show(@NonNull StoryBoard b, @NonNull Map<String, LibraryItem> items, @NonNull StoryBoardLook look,
              @NonNull Listener l) {
        Context c = getContext();
        if (look.pinboard != asFilm || getBackground() == null) lay(look.pinboard);
        title.setTextColor(look.pinboard ? 0xFFF1E2C8 : 0xFF71717A);
        title.setTextSize(look.pinboard ? 10.5f : 10f);
        int notes = 0;
        List<StoryBoard.Card> cards = new ArrayList<>(b.cards());
        int[] at = new int[cards.size() + 1];
        for (int i = 0; i < cards.size(); i++) {
            boolean note = cards.get(i).kind == StoryBoard.Kind.NOTE;
            if (note) notes++;
            at[i + 1] = at[i] + (note ? film.note : film.frame);
        }
        starts = at;
        int files = cards.size() - notes;
        pieces.cards = cards;
        pieces.items = items;
        pieces.look = look;
        pieces.listener = l;
        pieces.notifyDataSetChanged();
        long ms = 0;   // the recordings' own lengths: about how long the rough cut will run
        for (StoryBoard.Card card : cards) {
            LibraryItem it = items.get(card.id);
            if (it != null && it.durationMs > 0) ms += it.durationMs;
        }
        title.setText(c.getResources().getQuantityString(R.plurals.storyboard_strip_title, files, files)
                + (notes == 0 ? "" : " · " + c.getResources().getQuantityString(R.plurals.storyboard_strip_notes, notes, notes))
                + (look.pinboard && ms >= 1000 ? " · " + c.getString(R.string.storyboard_strip_about, ms / 60000, ms / 1000 % 60) : ""));
        // the pinboard keeps its ledge with unexposed film on it while nothing is pinned yet
        title.setVisibility(cards.isEmpty() ? GONE : VISIBLE);
        setVisibility(cards.isEmpty() && !look.pinboard ? GONE : VISIBLE);
    }

    private static final class Holder extends RecyclerView.ViewHolder {
        TextView glyph, number;
        ImageView picture;

        Holder(@NonNull View v) { super(v); }
    }

    private final class Pieces extends RecyclerView.Adapter<Holder> {
        private static final int PIECE = 0, NOTE = 1, FRAME = 2, SPLICE = 3;
        List<StoryBoard.Card> cards = new ArrayList<>();
        Map<String, LibraryItem> items;
        StoryBoardLook look;
        Listener listener;

        @Override public int getItemCount() { return cards.size(); }

        @Override public int getItemViewType(int at) {
            boolean note = cards.get(at).kind == StoryBoard.Kind.NOTE;
            return look != null && look.pinboard ? (note ? SPLICE : FRAME) : (note ? NOTE : PIECE);
        }

        @NonNull
        @Override
        public Holder onCreateViewHolder(@NonNull ViewGroup parent, int type) {
            Context c = parent.getContext();
            if (type == FRAME) {
                StoryBoardFilm.Cell cell = new StoryBoardFilm.Cell(c, film);
                Holder h = new Holder(cell);
                h.glyph = cell.glyph;
                h.picture = cell.picture;
                h.number = cell.number;
                return h;
            }
            if (type == SPLICE) return new Holder(new StoryBoardFilm.Splice(c, film));
            if (type == NOTE) {
                View mark = new View(c);
                android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
                g.setStroke(dp(2), 0xFFA3E635, dp(4), dp(3));
                mark.setBackground(g);
                RecyclerView.LayoutParams mlp = new RecyclerView.LayoutParams(dp(3), dp(44));
                mlp.setMargins(dp(5), dp(2), dp(7), 0);
                mark.setLayoutParams(mlp);
                return new Holder(mark);
            }
            FrameLayout f = new FrameLayout(c);
            f.setClipToOutline(true);
            RecyclerView.LayoutParams flp = new RecyclerView.LayoutParams(dp(64), dp(44));
            flp.setMargins(0, dp(2), 0, 0);
            flp.setMarginEnd(dp(4));
            f.setLayoutParams(flp);
            Holder h = new Holder(f);
            h.glyph = LibraryViews.glyph(c, 16f, 0xFF71717A);
            f.addView(h.glyph, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            h.picture = new ImageView(c);
            f.addView(h.picture, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            h.number = LibraryViews.line(c, 9f, 0xFF050507, false, Type.BOLD);
            h.number.setGravity(Gravity.CENTER);
            h.number.setMinWidth(dp(16));     // grows with "128" and with large text, which were cut
            h.number.setMinHeight(dp(16));
            h.number.setPadding(dp(3), 0, dp(3), 0);
            FrameLayout.LayoutParams nlp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.START);
            nlp.setMargins(dp(3), dp(3), 0, 0);
            f.addView(h.number, nlp);
            return h;
        }

        @Override
        public void onBindViewHolder(@NonNull Holder h, int at) {
            Context c = h.itemView.getContext();
            StoryBoard.Card card = cards.get(at);
            int place = at + 1;
            h.itemView.setOnClickListener(v -> listener.onPiece(card));
            if (card.kind == StoryBoard.Kind.NOTE) {
                if (h.itemView instanceof StoryBoardFilm.Splice) {
                    ((StoryBoardFilm.Splice) h.itemView).show(place, noteColour(card), card.note == null ? "" : card.note);
                }
                h.itemView.setContentDescription(c.getString(R.string.storyboard_card_note_desc, place,
                        card.note == null ? "" : card.note));
                return;
            }
            boolean frame = h.itemView instanceof StoryBoardFilm.Cell;
            if (!frame) h.itemView.setBackground(LibraryViews.fill(0xFF1C1C22, dp(6)));
            LibraryItem it = items.get(card.id);
            if (it != null) {
                LibraryThumbs.bind(it, h.picture, h.glyph, dp(96));
            } else {
                StoryBoardCardView.noPicture(h.picture);
                h.glyph.setTypeface(com.fadcam.ui.faditor.SheetKit.icons(c));
                h.glyph.setText(card.kind == StoryBoard.Kind.SNAPSHOT ? "visibility" : "link_off");
                h.glyph.setVisibility(VISIBLE);
            }
            if (frame) ((StoryBoardFilm.Cell) h.itemView).place(place);
            else {
                h.number.setText(String.valueOf(place));
                h.number.setTextColor(look.numberInk);
                h.number.setBackground(LibraryViews.fill(look.number, dp(99)));
            }
            String shown = StoryBoardAdapter.shownName(c, card, it);
            h.itemView.setContentDescription(c.getString(R.string.storyboard_strip_piece_desc, place, shown));
            androidx.appcompat.widget.TooltipCompat.setTooltipText(h.itemView, place + ". " + shown);
        }
    }

    /** The paper a note is on: its own, from its id, so the note on the board and its splice on the film are the same colour. */
    static int noteColour(@NonNull StoryBoard.Card card) {
        int h = card.id.hashCode() * 0x9E3779B1;   // ids run c1, c2, c3: stirred, so that neighbours differ
        return PAPERS[((h >>> 20) & 0x7FF) % PAPERS.length];
    }

    /** Yellow is the paper most pads are. */
    private static final int[] PAPERS = {0, 3, 0, 1, 2};

    static {
        if (StoryBoardMaterials.NOTE.length != 4) throw new AssertionError("four papers");
    }

    private int dp(float v) {
        return LibraryViews.dp(getContext(), v);
    }
}
