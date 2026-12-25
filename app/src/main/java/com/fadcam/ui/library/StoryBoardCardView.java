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
import androidx.annotation.Nullable;

import com.fadcam.R;
import com.fadcam.joyfolder.StoryBoard;
import com.fadcam.ui.faditor.Studio;
import com.fadcam.ui.type.Type;

/**
 * One card on a Story Board (FLD-d): its picture (the Library's own), name, kind, place in the story and first tag.
 * Two looks (FLD-d1): the pinboard, the default (paper with a strip of tape, a slight tilt, a red clip on every
 * third card), and the Library's flat cards. A note card is words on a sticky note (pinboard) or a dashed card.
 * The number, the tag and the name stay readable on either colour; the tilt is small enough that text stays level
 * to the eye.
 */
final class StoryBoardCardView extends FrameLayout {

    private final FrameLayout paper;
    private final FrameLayout picFrame;
    private final ImageView picture;
    private final TextView glyph, name, meta, tag, noteWords, number, kind;
    private final View tape, clip;
    private int thumbPx;

    StoryBoardCardView(@NonNull Context c) {
        super(c);
        setClipChildren(false);
        setClipToPadding(false);
        int pad = dp(6);
        setPadding(pad, dp(10), pad, pad);

        paper = new FrameLayout(c);
        addView(paper, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout col = new LinearLayout(c);
        col.setOrientation(LinearLayout.VERTICAL);
        paper.addView(col, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        picFrame = new FrameLayout(c);
        glyph = LibraryViews.glyph(c, 30f, 0xFF71717A);
        picFrame.addView(glyph, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        picture = new ImageView(c);
        picture.setScaleType(ImageView.ScaleType.CENTER_CROP);
        picFrame.addView(picture, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        col.addView(picFrame, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        name = LibraryViews.line(c, 13f, 0xFFE4E4E7, false, Type.SEMIBOLD);
        meta = LibraryViews.line(c, 10f, 0xFF71717A, true, Type.MEDIUM);
        tag = LibraryViews.line(c, 10f, Studio.ARMED, true, Type.MEDIUM);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(dp(10), dp(7), dp(10), 0);
        col.addView(name, lp);
        LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(lp);
        lp2.topMargin = dp(3);
        col.addView(meta, lp2);
        LinearLayout.LayoutParams lp3 = new LinearLayout.LayoutParams(lp);
        lp3.topMargin = dp(3);
        lp3.bottomMargin = dp(8);
        col.addView(tag, lp3);

        noteWords = new TextView(c);
        noteWords.setTextSize(14f);
        Type.body(noteWords, Type.MEDIUM);
        noteWords.setMaxLines(7);
        noteWords.setEllipsize(android.text.TextUtils.TruncateAt.END);
        noteWords.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {   // whole lines only: larger text was cut through its last one
            int fit = Math.max(1, Math.min(7, (b - t - v.getPaddingTop() - v.getPaddingBottom()) / Math.max(1, noteWords.getLineHeight())));
            if (b > t && fit != noteWords.getMaxLines()) v.post(() -> noteWords.setMaxLines(fit));
        });
        noteWords.setLineSpacing(0, 1.15f);
        noteWords.setPadding(dp(14), dp(40), dp(14), dp(12));
        paper.addView(noteWords, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        kind = LibraryViews.glyph(c, 16f, 0xFFE4E4E7);
        kind.setBackground(LibraryViews.fill(0x99111114, dp(99)));
        LayoutParams klp = new LayoutParams(dp(26), dp(26), Gravity.TOP | Gravity.START);
        klp.setMargins(dp(8), dp(8), 0, 0);
        paper.addView(kind, klp);

        number = LibraryViews.line(c, 13f, 0xFF050507, false, Type.BOLD);
        number.setGravity(Gravity.CENTER);
        number.setMinWidth(dp(26));       // a circle that grows: "128", or large text, was cut to "1..."
        number.setMinHeight(dp(26));
        number.setPadding(dp(5), 0, dp(5), 0);
        LayoutParams nlp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP | Gravity.END);
        nlp.setMargins(0, dp(8), dp(8), 0);
        paper.addView(number, nlp);

        tape = new View(c);
        LayoutParams tlp = new LayoutParams(dp(52), dp(18), Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        tlp.topMargin = -dp(9);
        addView(tape, tlp);
        clip = new View(c);
        LayoutParams clp = new LayoutParams(dp(20), dp(28), Gravity.TOP | Gravity.END);
        clp.setMargins(0, -dp(10), dp(30), 0);
        addView(clip, clp);

        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        for (View v : new View[]{paper, picture, glyph, name, meta, tag, noteWords, number, kind, tape, clip}) {
            v.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }
    }

    void setThumbPx(int px) { thumbPx = px; }

    /**
     * @param place  1-based place in the story
     * @param it     the Library item behind a FILE card, or null (a note, a Detect snapshot, a missing file)
     */
    void bind(@NonNull StoryBoardLook look, @NonNull StoryBoard.Card card, int place, @Nullable LibraryItem it,
              @NonNull String shownName) {
        Context c = getContext();
        boolean isNote = card.kind == StoryBoard.Kind.NOTE;
        float r = look.pinboard ? dp(3) : dp(14);
        paper.setBackground(LibraryViews.fill(isNote ? look.note : look.paper, r));
        paper.setClipToOutline(true);
        if (look.pinboard) {
            paper.setElevation(dp(3));
            setRotation(((place % 3) - 1) * 1.4f);
        } else {
            paper.setElevation(0);
            setRotation(0);
            if (isNote) {
                android.graphics.drawable.GradientDrawable g = LibraryViews.fill(look.note, r);
                g.setStroke(dp(1), 0xFF3F3F46, dp(4), dp(3));
                paper.setBackground(g);
            }
        }
        tape.setVisibility(look.pinboard ? VISIBLE : GONE);
        tape.setBackgroundColor(look.tape);
        tape.setRotation(place % 2 == 0 ? 4f : -3f);
        clip.setVisibility(look.pinboard && place % 3 == 1 && !isNote ? VISIBLE : GONE);
        clip.setBackground(LibraryViews.fill(look.clip, dp(3)));

        number.setText(String.valueOf(place));
        number.setBackground(LibraryViews.fill(look.number, dp(99)));

        String firstTag = card.tags.isEmpty() ? null : "#" + card.tags.get(0)
                + (card.tags.size() > 1 ? "  +" + (card.tags.size() - 1) : "");
        if (isNote) {
            picFrame.setVisibility(GONE);
            name.setVisibility(GONE);
            meta.setVisibility(GONE);
            tag.setVisibility(GONE);
            noteWords.setVisibility(VISIBLE);
            noteWords.setTextColor(look.noteInk);
            String words = card.note == null || card.note.trim().isEmpty() ? c.getString(R.string.storyboard_note_empty) : card.note;
            noteWords.setText(firstTag == null ? words : words + "\n" + firstTag);
            kind.setText("sticky_note_2");
            kind.setTextColor(look.pinboard ? 0xFF5B7A12 : 0xFFA3E635);
            kind.setBackground(LibraryViews.fill(look.pinboard ? 0x33FFFFFF : 0x99111114, dp(99)));
            setContentDescription(c.getString(R.string.storyboard_card_note_desc, place, words));
            return;
        }
        noteWords.setVisibility(GONE);
        picFrame.setVisibility(VISIBLE);
        name.setVisibility(VISIBLE);
        meta.setVisibility(VISIBLE);
        picFrame.setBackgroundColor(look.pinboard ? 0xFF1D1B18 : 0xFF0B0B0E);
        int inset = look.pinboard ? dp(6) : 0;
        ((LinearLayout.LayoutParams) picFrame.getLayoutParams()).setMargins(inset, inset, inset, 0);
        name.setText(shownName);
        name.setTextColor(look.ink);
        meta.setTextColor(look.dim);
        tag.setTextColor(look.tag);
        tag.setText(firstTag == null ? "" : firstTag);
        tag.setVisibility(firstTag == null ? INVISIBLE : VISIBLE);
        kind.setTextColor(0xFFE4E4E7);
        kind.setBackground(LibraryViews.fill(0x99111114, dp(99)));
        String what;
        if (card.kind == StoryBoard.Kind.SNAPSHOT) {
            what = c.getString(it == null ? R.string.storyboard_kind_snapshot_gone : R.string.storyboard_kind_snapshot);
            kind.setText("visibility");
            if (it == null) showNoPicture("visibility");
            else LibraryThumbs.bind(it, picture, glyph, thumbPx > 0 ? thumbPx : dp(200));
        } else if (card.missing || it == null) {
            what = c.getString(R.string.storyboard_kind_missing);
            kind.setText("link_off");
            showNoPicture("link_off");
        } else {
            what = c.getString(LibraryKindStyle.tag(it));
            kind.setText(LibraryKindStyle.glyph(it.kind));
            LibraryThumbs.bind(it, picture, glyph, thumbPx > 0 ? thumbPx : dp(200));
        }
        meta.setText(what);
        setContentDescription(c.getString(R.string.storyboard_card_desc, place, shownName, what)
                + (firstTag == null ? "" : ", " + firstTag)
                + (card.note == null ? "" : ", " + c.getString(R.string.storyboard_card_has_note)));
    }

    /** Empties a picture for good: one still loading for the card this view showed before must not land on this one. */
    static void noPicture(@NonNull ImageView picture) {
        com.bumptech.glide.Glide.with(picture).clear(picture);
        com.fadcam.vislab.room.LookStripPictures.forget(picture);
        picture.setTag(null);
        picture.setImageDrawable(null);
    }

    private void showNoPicture(@NonNull String ligature) {
        noPicture(picture);
        glyph.setTypeface(com.fadcam.ui.faditor.SheetKit.icons(getContext()));
        glyph.setText(ligature);
        glyph.setVisibility(VISIBLE);
    }

    private int dp(float v) {
        return LibraryViews.dp(getContext(), v);
    }
}
