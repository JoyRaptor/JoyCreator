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
 * with its number, note cards as a dashed mark between them, the shape of the rough cut Send to Studio will make.
 * A tap on a piece scrolls the board to that card.
 */
final class StoryBoardStrip extends LinearLayout {

    interface Listener {
        void onPiece(@NonNull StoryBoard.Card card);
    }

    private final TextView title;
    private final Pieces pieces = new Pieces();

    StoryBoardStrip(@NonNull Context c) {
        super(c);
        setOrientation(VERTICAL);
        int pad = dp(14);
        setPadding(pad, dp(8), pad, dp(10));
        title = LibraryViews.line(c, 10f, 0xFF71717A, true, Type.MEDIUM);
        addView(title, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        RecyclerView row = new RecyclerView(c);   // only the pieces in sight are made: hundreds were, at every letter of a search
        row.setLayoutManager(new LinearLayoutManager(c, LinearLayoutManager.HORIZONTAL, false));
        row.setItemAnimator(null);
        row.setAdapter(pieces);
        LayoutParams lp = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48));
        lp.topMargin = dp(6);
        addView(row, lp);
    }

    void show(@NonNull StoryBoard b, @NonNull Map<String, LibraryItem> items, @NonNull StoryBoardLook look,
              @NonNull Listener l) {
        Context c = getContext();
        setBackgroundColor(look.pinboard ? 0xE61F1C19 : 0xE6111114);
        title.setTextColor(look.pinboard ? 0xFFB9AE9C : 0xFF71717A);
        int notes = 0;
        for (StoryBoard.Card card : b.cards()) if (card.kind == StoryBoard.Kind.NOTE) notes++;
        int files = b.cards().size() - notes;
        pieces.cards = new ArrayList<>(b.cards());
        pieces.items = items;
        pieces.look = look;
        pieces.listener = l;
        pieces.notifyDataSetChanged();
        title.setText(c.getResources().getQuantityString(R.plurals.storyboard_strip_title, files, files)
                + (notes == 0 ? "" : " · " + c.getResources().getQuantityString(R.plurals.storyboard_strip_notes, notes, notes)));
        setVisibility(b.cards().isEmpty() ? GONE : VISIBLE);
    }

    private static final class Holder extends RecyclerView.ViewHolder {
        TextView glyph, number;
        ImageView picture;

        Holder(@NonNull View v) { super(v); }
    }

    private final class Pieces extends RecyclerView.Adapter<Holder> {
        private static final int PIECE = 0, NOTE = 1;
        List<StoryBoard.Card> cards = new ArrayList<>();
        Map<String, LibraryItem> items;
        StoryBoardLook look;
        Listener listener;

        @Override public int getItemCount() { return cards.size(); }

        @Override public int getItemViewType(int at) {
            return cards.get(at).kind == StoryBoard.Kind.NOTE ? NOTE : PIECE;
        }

        @NonNull
        @Override
        public Holder onCreateViewHolder(@NonNull ViewGroup parent, int type) {
            Context c = parent.getContext();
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
                h.itemView.setContentDescription(c.getString(R.string.storyboard_card_note_desc, place,
                        card.note == null ? "" : card.note));
                return;
            }
            h.itemView.setBackground(LibraryViews.fill(look.pinboard ? 0xFF2E2A25 : 0xFF1C1C22, dp(6)));
            LibraryItem it = items.get(card.id);
            if (it != null) {
                LibraryThumbs.bind(it, h.picture, h.glyph, dp(96));
            } else {
                StoryBoardCardView.noPicture(h.picture);
                h.glyph.setTypeface(com.fadcam.ui.faditor.SheetKit.icons(c));
                h.glyph.setText(card.kind == StoryBoard.Kind.SNAPSHOT ? "visibility" : "link_off");
                h.glyph.setVisibility(VISIBLE);
            }
            h.number.setText(String.valueOf(place));
            h.number.setTextColor(look.numberInk);
            h.number.setBackground(LibraryViews.fill(look.number, dp(99)));
            String shown = StoryBoardAdapter.shownName(c, card, it);
            h.itemView.setContentDescription(c.getString(R.string.storyboard_strip_piece_desc, place, shown));
            androidx.appcompat.widget.TooltipCompat.setTooltipText(h.itemView, place + ". " + shown);
        }
    }

    private int dp(float v) {
        return LibraryViews.dp(getContext(), v);
    }
}
