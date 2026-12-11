package com.fadcam.ui.library;

import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;

import com.fadcam.R;
import com.fadcam.joyfolder.StoryBoard;
import com.fadcam.ui.type.Type;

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
    private final LinearLayout row;
    private final HorizontalScrollView scroller;

    StoryBoardStrip(@NonNull Context c) {
        super(c);
        setOrientation(VERTICAL);
        int pad = dp(14);
        setPadding(pad, dp(8), pad, dp(10));
        title = LibraryViews.line(c, 10f, 0xFF71717A, true, Type.MEDIUM);
        addView(title, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        scroller = new HorizontalScrollView(c);
        scroller.setHorizontalScrollBarEnabled(false);
        row = new LinearLayout(c);
        row.setOrientation(HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        scroller.addView(row);
        LayoutParams lp = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48));
        lp.topMargin = dp(6);
        addView(scroller, lp);
    }

    void show(@NonNull StoryBoard b, @NonNull Map<String, LibraryItem> items, @NonNull StoryBoardLook look,
              @NonNull Listener l) {
        Context c = getContext();
        setBackgroundColor(look.pinboard ? 0xE61F1C19 : 0xE6111114);
        title.setTextColor(look.pinboard ? 0xFFB9AE9C : 0xFF71717A);
        row.removeAllViews();
        int pieces = 0, notes = 0, place = 0;
        for (StoryBoard.Card card : b.cards()) {
            place++;
            if (card.kind == StoryBoard.Kind.NOTE) {
                notes++;
                View mark = new View(c);
                android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
                g.setStroke(dp(2), 0xFFA3E635, dp(4), dp(3));
                mark.setBackground(g);
                LayoutParams mlp = new LayoutParams(dp(3), dp(44));
                mlp.setMargins(dp(5), 0, dp(7), 0);
                mark.setContentDescription(c.getString(R.string.storyboard_card_note_desc, place,
                        card.note == null ? "" : card.note));
                final StoryBoard.Card nc = card;
                mark.setOnClickListener(v -> l.onPiece(nc));
                row.addView(mark, mlp);
                continue;
            }
            pieces++;
            FrameLayout f = new FrameLayout(c);
            f.setBackground(LibraryViews.fill(look.pinboard ? 0xFF2E2A25 : 0xFF1C1C22, dp(6)));
            f.setClipToOutline(true);
            TextView glyph = LibraryViews.glyph(c, 16f, 0xFF71717A);
            f.addView(glyph, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            ImageView pic = new ImageView(c);
            f.addView(pic, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            LibraryItem it = items.get(card.id);
            if (it != null) {
                LibraryThumbs.bind(it, pic, glyph, dp(96));
            } else {
                glyph.setTypeface(com.fadcam.ui.faditor.SheetKit.icons(c));
                glyph.setText(card.kind == StoryBoard.Kind.SNAPSHOT ? "visibility" : "link_off");
            }
            TextView n = LibraryViews.line(c, 9f, look.numberInk, false, Type.BOLD);
            n.setGravity(Gravity.CENTER);
            n.setText(String.valueOf(place));
            n.setBackground(LibraryViews.fill(look.number, dp(99)));
            FrameLayout.LayoutParams nlp = new FrameLayout.LayoutParams(dp(16), dp(16), Gravity.TOP | Gravity.START);
            nlp.setMargins(dp(3), dp(3), 0, 0);
            f.addView(n, nlp);
            String shown = StoryBoardAdapter.shownName(c, card, it);
            f.setContentDescription(c.getString(R.string.storyboard_strip_piece_desc, place, shown));
            androidx.appcompat.widget.TooltipCompat.setTooltipText(f, place + ". " + shown);
            final StoryBoard.Card fc = card;
            f.setOnClickListener(v -> l.onPiece(fc));
            LayoutParams flp = new LayoutParams(dp(64), dp(44));
            flp.setMarginEnd(dp(4));
            row.addView(f, flp);
        }
        title.setText(c.getResources().getQuantityString(R.plurals.storyboard_strip_title, pieces, pieces)
                + (notes == 0 ? "" : " · " + c.getResources().getQuantityString(R.plurals.storyboard_strip_notes, notes, notes)));
        setVisibility(b.cards().isEmpty() ? GONE : VISIBLE);
    }

    private int dp(float v) {
        return LibraryViews.dp(getContext(), v);
    }
}
