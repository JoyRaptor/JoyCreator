package com.fadcam.ui.library;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Outline;
import android.graphics.Paint;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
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
 * Two looks (FLD-d1): the pinboard, the default, and the Library's flat cards.
 *
 * <p>The pinboard is made of real things (FLD-d3, owner 12-25): a print on photo paper with its shadow, held by a piece
 * of see-through tape, by two pieces over its upper corners, by a push pin or by a red binder clip (which one belongs
 * to the card, from its id, so it does not change when the card moves); the place in the story is a round paper
 * sticker and the tag lies under a stroke of highlighter. A note card is a sticky note in one of four papers, glued
 * along its top, its lower corner curled, the words in our own hand ({@link StoryBoardHand}). The sheets and pieces
 * are pictures made once ({@link StoryBoardMaterials}); this view only places them. The tilt is small enough that text
 * stays level to the eye. Right to left, the layout mirrors; the light stays upper left.</p>
 */
final class StoryBoardCardView extends FrameLayout {

    /** Around a sheet inside its cell of the grid, dp: half the gap to its neighbour at each side, room above for what holds it. */
    static final float SIDE = 8.5f, ABOVE = 14f, BELOW = 12f;
    private static final float[] TILT = {-1.5f, 1.1f, -.5f, 1.8f, -1.1f, .6f, -1.9f};
    private static final float[] DROP = {0, 3, -1, 2};
    private static final int CLIP = 0, TAPE = 1, PIN = 2, CORNERS = 3;
    private static final int[] HELD = {CLIP, TAPE, TAPE, PIN, TAPE, CORNERS, TAPE, CLIP};   // the clip was the rarest: a board of seven photos had none

    private final FrameLayout paper;
    private final FrameLayout picFrame;
    private final LinearLayout foot, metaLine;
    private final ImageView picture;
    private final View gloss;
    private final TextView glyph, name, meta, tag, noteWords, number, kind, kindSmall;
    private final StoryBoardMaterials materials;
    private final Paint bmp = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG), ink = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Paint edge = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float d;
    private int thumbPx;

    // what the pinboard draws by itself
    private boolean pinboard, isNote, lifted, written;
    private int place, held, tapeKind, pinKind, noteColour, seed;
    private boolean tapeFlip;
    private float tapeShift;
    private String words = "";

    StoryBoardCardView(@NonNull Context c) {
        super(c);
        d = c.getResources().getDisplayMetrics().density;
        materials = StoryBoardMaterials.of(c);
        materials.tell(this);
        edge.setStyle(Paint.Style.STROKE);
        setWillNotDraw(false);
        setClipChildren(false);
        setClipToPadding(false);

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
        gloss = new View(c);
        gloss.setBackground(new StoryBoardGround.Gloss(c));
        picFrame.addView(gloss, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        picFrame.setOutlineProvider(new ViewOutlineProvider() {   // a rounded cut is a smooth one, also on a tilted card
            @Override public void getOutline(View v, Outline o) { o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), pinboard ? 1.2f * d : 0); }
        });
        col.addView(picFrame, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        name = LibraryViews.line(c, 13f, 0xFFE4E4E7, false, Type.SEMIBOLD);
        meta = LibraryViews.line(c, 10f, 0xFF71717A, true, Type.MEDIUM);
        tag = LibraryViews.line(c, 10f, Studio.ARMED, true, Type.MEDIUM);
        kindSmall = LibraryViews.glyph(c, 14f, 0xFF5F574C);
        col.addView(name, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        foot = new LinearLayout(c);
        metaLine = new LinearLayout(c);
        metaLine.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams ks = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ks.setMarginEnd(dp(4));
        metaLine.addView(kindSmall, ks);
        metaLine.addView(meta, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        foot.addView(metaLine);
        foot.addView(tag);
        col.addView(foot, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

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
        paper.addView(noteWords, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        kind = LibraryViews.glyph(c, 16f, 0xFFE4E4E7);
        paper.addView(kind, new LayoutParams(dp(26), dp(26), Gravity.TOP | Gravity.START));

        number = LibraryViews.line(c, 13f, 0xFF050507, false, Type.BOLD);
        number.setGravity(Gravity.CENTER);
        // the card's own child, after the paper: what holds the sheet is drawn under it, so tape never hides the number
        addView(number, new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP | Gravity.END));

        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        for (View v : new View[]{paper, picture, glyph, gloss, name, meta, tag, kindSmall, noteWords, number, kind}) {
            v.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }
    }

    void setThumbPx(int px) { thumbPx = px; }

    /** How high a sheet of the pinboard is for its width: the picture, and under it the name and the kind at the letters' size. */
    static int sheetHeight(@NonNull Context c, int sheetW) {
        float d = c.getResources().getDisplayMetrics().density, fs = c.getResources().getConfiguration().fontScale;
        float nm = 15 * d * fs, mt = 10.5f * d * fs;
        int lines = fs > 1.25f ? 2 : 1, rows = stacked(c, sheetW) ? 2 : 1;
        float cap = 6 * d + lines * nm * 1.3f + 3 * d + rows * mt * 1.55f + 8 * d;
        return Math.round(7 * d + (sheetW - 14 * d) * (fs > 1.25f ? .6f : .69f) + cap);
    }

    /** The tag goes under the kind, not beside it: large letters, or a narrow card (three across on a phone). */
    private static boolean stacked(@NonNull Context c, int sheetW) {
        return c.getResources().getConfiguration().fontScale > 1.25f || sheetW < 200 * c.getResources().getDisplayMetrics().density;
    }

    /**
     * The part of the board this card hides for certain, in the grid's own measure: well inside its sheet, however it is
     * tilted, and above a note's curled corner. False when it hides nothing for certain (the house look, a card on the move).
     */
    boolean hides(@NonNull android.graphics.Rect out) {
        if (!pinboard || lifted || getTranslationX() != 0 || getTranslationY() != 0 || getScaleX() != 1 || getAlpha() < 1) return false;
        int l = getLeft() + getPaddingLeft(), t = getTop() + getPaddingTop(), r = getRight() - getPaddingRight(), b = getBottom() - getPaddingBottom();
        float sin = (float) Math.abs(Math.sin(Math.toRadians(getRotation())));
        int ix = Math.round((b - t) * sin + 3 * d), iy = Math.round((r - l) / 2f * sin + 3 * d);
        out.set(l + ix, t + iy, r - ix, b - iy - (isNote ? Math.round(46 * d) : 0));
        return out.width() > 0 && out.height() > 0;
    }

    /** Held and dragged: off the board, so nothing holds it. */
    void setLifted(boolean lifted) {
        if (this.lifted == lifted) return;
        this.lifted = lifted;
        invalidate();
    }

    /**
     * @param place  1-based place in the story
     * @param it     the Library item behind a FILE card, or null (a note, a Detect snapshot, a missing file)
     */
    void bind(@NonNull StoryBoardLook look, @NonNull StoryBoard.Card card, int place, @Nullable LibraryItem it,
              @NonNull String shownName) {
        Context c = getContext();
        isNote = card.kind == StoryBoard.Kind.NOTE;
        pinboard = look.pinboard;
        this.place = place;
        lifted = false;
        int own = card.id.hashCode() & 0x7FFFFFFF;
        seed = own;
        int mix = (card.id.hashCode() * 0x9E3779B1) >>> 8;   // ids run c1, c2, c3: stirred, or seven cards in a row are held alike
        held = HELD[mix % HELD.length];
        tapeKind = (mix / 7) % StoryBoardMaterials.TAPE_KINDS;
        tapeFlip = (mix / 5) % 2 == 1;
        tapeShift = ((mix / 35) % 53 / 53f - .5f) * 26;
        pinKind = (mix / 11) % 3 == 1 ? StoryBoardMaterials.PIN_BLUE : StoryBoardMaterials.PIN_RED;   // ivory and steel are lost on the white border
        noteColour = StoryBoardStrip.noteColour(card);
        if (pinboard) layPinboard(place);
        else layHouse(look);

        number.setText(String.valueOf(place));
        String firstTag = card.tags.isEmpty() ? null : "#" + card.tags.get(0)
                + (card.tags.size() > 1 ? "  +" + (card.tags.size() - 1) : "");
        if (isNote) {
            picFrame.setVisibility(GONE);
            name.setVisibility(GONE);
            foot.setVisibility(GONE);
            String said = card.note == null || card.note.trim().isEmpty() ? c.getString(R.string.storyboard_note_empty) : card.note;
            String all = firstTag == null ? said : said + "\n" + firstTag;
            words = StoryBoardHand.plain(all);
            written = pinboard && StoryBoardHand.has(words);
            noteWords.setVisibility(written ? GONE : VISIBLE);
            noteWords.setTextColor(pinboard ? StoryBoardMaterials.NOTE_INK : look.noteInk);
            noteWords.setText(all);
            kind.setVisibility(pinboard ? GONE : VISIBLE);   // a sticky note needs no sign saying it is one
            kind.setText("sticky_note_2");
            if (pinboard) {
                kind.setTextColor(StoryBoardMaterials.rgba(58, 46, 20, .62f));
                kind.setBackground(null);
            } else {
                kind.setTextColor(0xFFA3E635);
                kind.setBackground(LibraryViews.fill(0x99111114, dp(99)));
            }
            setContentDescription(c.getString(R.string.storyboard_card_note_desc, place, said));
            invalidate();
            return;
        }
        written = false;
        noteWords.setVisibility(GONE);
        picFrame.setVisibility(VISIBLE);
        name.setVisibility(VISIBLE);
        foot.setVisibility(VISIBLE);
        picFrame.setBackgroundColor(pinboard ? 0x00000000 : 0xFF0B0B0E);   // on the pinboard the dark is the sign's own, not painted under every photo
        glyph.setBackgroundColor(pinboard ? 0xFF1D1B18 : 0x00000000);
        name.setText(shownName);
        if (pinboard) fitName(shownName);
        name.setTextColor(look.ink);
        meta.setTextColor(look.dim);
        tag.setText(firstTag == null ? "" : firstTag);
        tag.setVisibility(firstTag != null ? VISIBLE : pinboard ? GONE : INVISIBLE);
        kind.setVisibility(pinboard ? GONE : VISIBLE);
        kind.setTextColor(0xFFE4E4E7);
        kind.setBackground(LibraryViews.fill(0x99111114, dp(99)));
        String what, sign;
        if (card.kind == StoryBoard.Kind.SNAPSHOT) {
            what = c.getString(it == null ? R.string.storyboard_kind_snapshot_gone : R.string.storyboard_kind_snapshot);
            sign = "visibility";
            if (it == null) showNoPicture("visibility");
            else LibraryThumbs.bind(it, picture, glyph, thumbPx > 0 ? thumbPx : dp(200));
        } else if (card.missing || it == null) {
            what = c.getString(R.string.storyboard_kind_missing);
            sign = "link_off";
            showNoPicture("link_off");
        } else {
            what = c.getString(LibraryKindStyle.tag(it));
            sign = LibraryKindStyle.glyph(it.kind);
            LibraryThumbs.bind(it, picture, glyph, thumbPx > 0 ? thumbPx : dp(200));
        }
        kind.setText(sign);
        kindSmall.setTypeface(com.fadcam.ui.faditor.SheetKit.icons(c));
        kindSmall.setText(sign);
        // its length beside its kind, when it has one: a board is a plan of a film
        meta.setText(pinboard && it != null && it.durationMs >= 1000 ? what + " \u00B7 " + length(it.durationMs) : what);
        setContentDescription(c.getString(R.string.storyboard_card_desc, place, shownName, what)
                + (firstTag == null ? "" : ", " + firstTag)
                + (card.note == null ? "" : ", " + c.getString(R.string.storyboard_card_has_note)));
        invalidate();
    }

    @NonNull
    private static String length(long ms) {
        long s = ms / 1000;
        return s >= 3600 ? String.format(java.util.Locale.ROOT, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60)
                : String.format(java.util.Locale.ROOT, "%d:%02d", s / 60, s % 60);
    }

    // ── the two looks ────────────────────────────────────────────────────

    /** The Library's flat cards, as they were. */
    private void layHouse(@NonNull StoryBoardLook look) {
        int pad = dp(6);
        setPadding(pad, dp(10), pad, pad);
        setRotation(0);
        float r = dp(14);
        android.graphics.drawable.GradientDrawable g = LibraryViews.fill(isNote ? look.note : look.paper, r);
        if (isNote) g.setStroke(dp(1), 0xFF3F3F46, dp(4), dp(3));
        paper.setBackground(g);
        paper.setClipToOutline(true);
        picFrame.setClipToOutline(false);
        gloss.setVisibility(GONE);
        margins(picFrame, 0, 0, 0, 0);
        name.setTextSize(13f);
        name.setMaxLines(1);
        name.setSingleLine(true);
        meta.setTextSize(10f);
        tag.setTextSize(10f);
        tag.setTextColor(look.tag);
        tag.setBackground(null);
        tag.setPadding(0, 0, 0, 0);
        kindSmall.setVisibility(GONE);
        margins(name, dp(10), dp(7), dp(10), 0);
        foot.setOrientation(LinearLayout.VERTICAL);
        margins(foot, dp(10), dp(3), dp(10), dp(8));
        metaLine.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tl.topMargin = dp(3);
        tag.setLayoutParams(tl);
        noteWords.setTextSize(14f);
        noteWords.setPadding(dp(14), dp(40), dp(14), dp(12));
        LayoutParams klp = (LayoutParams) kind.getLayoutParams();
        klp.width = klp.height = dp(26);
        klp.setMargins(dp(8), dp(8), 0, 0);
        klp.setMarginStart(dp(8));
        kind.setTextSize(16f);
        number.setTextSize(13f);
        number.setTextColor(0xFF050507);
        number.setRotation(0);
        number.setMinWidth(dp(26));       // a circle that grows: "128", or large text, was cut to "1..."
        number.setMinHeight(dp(26));
        number.setPadding(dp(5), 0, dp(5), 0);
        number.setBackground(LibraryViews.fill(look.number, dp(99)));
        LayoutParams nlp = (LayoutParams) number.getLayoutParams();
        nlp.setMargins(0, dp(8), dp(8), 0);
        nlp.setMarginEnd(dp(8));
    }

    /**
     * A name too long for one line takes two (the photo above gives up the room); only one that two lines cannot hold
     * either is cut, and then in its middle: "Camera 2026...10.12" keeps the end, which tells two takes apart.
     */
    private void fitName(@NonNull String shown) {
        if (getResources().getConfiguration().fontScale > 1.25f) return;   // large letters: two lines already
        int sheetW = (thumbPx > 0 ? thumbPx : dp(237)) - 2 * dp(SIDE), room = Math.max(1, sheetW - dp(22));
        int lines = android.text.StaticLayout.Builder.obtain(shown, 0, shown.length(), name.getPaint(), room).build().getLineCount();
        boolean two = lines == 2;
        name.setSingleLine(!two);
        name.setMaxLines(two ? 2 : 1);
        name.setEllipsize(two ? android.text.TextUtils.TruncateAt.END : android.text.TextUtils.TruncateAt.MIDDLE);
    }

    /** The sheet lies inside the cell with room round it for its shadow and for what holds it. */
    private void layPinboard(int place) {
        Context c = getContext();
        float fs = getResources().getConfiguration().fontScale;
        int drop = dp(DROP[place % DROP.length]), side = dp(SIDE), in = isNote ? dp(3) : 0;
        setPadding(side + in, dp(ABOVE) + drop, side + in, Math.max(0, dp(BELOW) - drop));
        setRotation(TILT[place % TILT.length]);
        setPivotY(dp(ABOVE) + drop);   // it turns about its upper edge, where it is held
        paper.setBackground(null);
        paper.setClipToOutline(false);
        picFrame.setClipToOutline(false);   // a rounded cut of a tilted view is made anew at every frame of a scroll: too dear
        gloss.setVisibility(VISIBLE);
        margins(picFrame, dp(7), dp(7), dp(7), 0);
        int sheetW = (thumbPx > 0 ? thumbPx : dp(237)) - 2 * side;   // the adapter says how wide a cell is
        boolean stack = stacked(c, sheetW);
        name.setTextSize(15f);
        boolean two = fs > 1.25f;
        name.setSingleLine(!two);
        name.setMaxLines(two ? 2 : 1);
        // cut in the middle when it is one line: "Camera 2026...10.12" keeps the end, which tells two takes apart
        name.setEllipsize(two ? android.text.TextUtils.TruncateAt.END : android.text.TextUtils.TruncateAt.MIDDLE);
        meta.setTextSize(10.5f);
        tag.setTextSize(10.5f);
        tag.setTextColor(0xFF5A3F06);
        if (!(tag.getBackground() instanceof StoryBoardGround.Highlighter)) tag.setBackground(new StoryBoardGround.Highlighter());
        tag.setPadding(dp(4), dp(1), dp(4), dp(1));
        kindSmall.setVisibility(VISIBLE);
        kindSmall.setTextSize(13f);
        margins(name, dp(11), dp(6), dp(11), 0);
        foot.setOrientation(stack ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        foot.setGravity(stack ? Gravity.START : Gravity.CENTER_VERTICAL);
        margins(foot, dp(11), dp(3), dp(11), dp(8));
        metaLine.setLayoutParams(stack ? new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                : new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tl.topMargin = stack ? dp(2) : 0;
        tl.setMarginStart(stack ? 0 : dp(6));
        tag.setLayoutParams(tl);

        // the sticker with the place: a little turned, as stuck on by hand
        int room = StoryBoardGround.Sticker.room(c);
        float nf = Math.min(fs, 1.3f), np = 14 * d * nf;   // it grows with the letters, but not until it hides the photo
        number.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14 * nf);
        number.setTextColor(0xFF2B1D10);   // dark ink on a paper dot (the bright house blue was the loudest thing on each card)
        number.setRotation((((place * 37) % 11) - 5) * .7f);
        number.setMinWidth(Math.round(np * 1.72f) + 2 * room);
        number.setMinHeight(Math.round(np * 1.72f) + 2 * room);
        number.setPadding(room + Math.round(np * .32f), room, room + Math.round(np * .32f), room);
        if (!(number.getBackground() instanceof StoryBoardGround.Sticker)) number.setBackground(new StoryBoardGround.Sticker(c, StoryBoardGround.Sticker.PAPER));
        LayoutParams nlp = (LayoutParams) number.getLayoutParams();
        // stuck across the sheet's upper corner, a little over its edge: on the border, not on the picture
        nlp.setMargins(0, -dp(4) - room, -dp(4) - room, 0);
        nlp.setMarginEnd(-dp(4) - room);
        paper.setClipChildren(false);
        paper.setClipToPadding(false);

        // a note: its small sign in the upper corner, the words below the sticker
        LayoutParams klp = (LayoutParams) kind.getLayoutParams();
        klp.width = klp.height = ViewGroup.LayoutParams.WRAP_CONTENT;
        klp.setMargins(dp(13), dp(14), 0, 0);
        klp.setMarginStart(dp(13));
        kind.setTextSize(15f);
        noteWords.setTextSize(TypedValue.COMPLEX_UNIT_PX, handSize(sheetW) * .8f);
        noteWords.setPadding(dp(16), wordsTop(), dp(18), dp(22));
    }

    /** The size of the hand on a note: for the width of the sheet, and larger with the phone's letters, though not as fast. */
    private float handSize(int sheetW) {
        float fs = getResources().getConfiguration().fontScale;
        return Math.max(15 * d, Math.min(27 * d, sheetW * .107f)) * (1 + (fs - 1) * .62f);
    }

    private int wordsTop() {
        float fs = getResources().getConfiguration().fontScale;
        return Math.round(15 * d * Math.min(fs, 1.3f) * 1.72f + (fs > 1.3f ? 4 : 10) * d);
    }

    private static void margins(@NonNull View v, int l, int t, int r, int b) {
        ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) v.getLayoutParams();
        lp.setMargins(l, t, r, b);
        lp.setMarginStart(l);
        lp.setMarginEnd(r);
        v.setLayoutParams(lp);
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        setPivotX(w / 2f);
    }

    // ── what the pinboard draws ──────────────────────────────────────────

    @Override
    protected void onDraw(@NonNull Canvas c) {
        if (!pinboard) return;
        int x = getPaddingLeft(), y = getPaddingTop(), w = getWidth() - x - getPaddingRight(), h = getHeight() - y - getPaddingBottom();
        if (w <= 0 || h <= 0) return;
        bmp.setColor(0xFFFFFFFF);
        if (isNote) {
            StoryBoardMaterials.Piece note = materials.note(w, h, noteColour);
            if (note != null) note.draw(c, x, y, bmp);
            else {
                bmp.setColor(StoryBoardMaterials.NOTE[noteColour][0]);
                c.drawRect(x, y, x + w, y + h, bmp);
            }
            if (written) {
                int top = wordsTop(), ww = w - dp(34), wh = h - top - dp(20);
                if (ww > 0 && wh > 0) {
                    ink.setColor(StoryBoardMaterials.NOTE_INK);
                    boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
                    c.drawBitmap(StoryBoardHand.words(words, ww, wh, handSize(w + dp(6)), seed % 9973 + 3), x + (rtl ? dp(18) : dp(16)), y + top, ink);
                }
            }
            return;
        }
        StoryBoardMaterials.Piece sheet = materials.sheet(w, h, place % 2 == 1 ? -1 : 1);
        if (sheet != null) sheet.draw(c, x, y, bmp);
        else {
            bmp.setColor(0xFFF1E9D9);
            c.drawRect(x, y, x + w, y + h, bmp);
        }
    }

    @Override
    protected boolean drawChild(@NonNull Canvas c, View child, long time) {
        if (child == number) holders(c);
        return super.drawChild(c, child, time);
    }

    private void holders(@NonNull Canvas c) {
        if (!pinboard || isNote) return;
        int x = getPaddingLeft(), y = getPaddingTop(), w = getWidth() - x - getPaddingRight();
        // the picture's edge in the paper: a fine dark line, smooth also on a tilted card
        float pl = x + picFrame.getLeft(), pt = y + picFrame.getTop();
        edge.setStrokeWidth(Math.max(1f, .7f * d));
        edge.setColor(StoryBoardMaterials.rgba(52, 38, 22, .55f));
        c.drawRect(pl, pt, pl + picFrame.getWidth(), pt + picFrame.getHeight(), edge);
        if (lifted) return;
        boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
        bmp.setColor(0xFFFFFFFF);
        switch (held) {
            case CLIP: {
                StoryBoardMaterials.Piece clip = materials.clip();
                if (clip != null) clip.draw(c, x + w * (rtl ? .7f : .3f), y, bmp);
                break;
            }
            case PIN: {
                StoryBoardMaterials.Piece pin = materials.pin(pinKind);
                if (pin != null) pin.draw(c, x + w / 2f, y + 4 * d, bmp);
                break;
            }
            case CORNERS: {
                StoryBoardMaterials.Piece a = materials.tape(StoryBoardMaterials.TAPE_CORNER_LEFT), b = materials.tape(StoryBoardMaterials.TAPE_CORNER_RIGHT);
                if (a != null) a.draw(c, x + 9 * d, y + 9 * d, bmp);
                if (b != null) b.draw(c, x + w - 9 * d, y + (rtl ? 9 : 5) * d, bmp);
                break;
            }
            default: {
                StoryBoardMaterials.Piece tape = materials.tape(tapeKind);
                float tx = x + w / 2f + tapeShift * d;
                if (tape != null) {
                    // five pieces, each also the other way round: fewer cards side by side under the very same piece
                    c.save();
                    if (tapeFlip) c.scale(-1, 1, tx, y);
                    tape.draw(c, tx, y + 1.5f * d, bmp);
                    c.restore();
                    // the sheet's own edge telling through the tape that holds it
                    bmp.setStrokeWidth(.8f * d);
                    bmp.setColor(StoryBoardMaterials.rgba(70, 40, 8, .26f));
                    c.drawLine(tx - 27 * d, y + .3f * d, tx + 27 * d, y + .3f * d, bmp);
                    bmp.setColor(StoryBoardMaterials.rgba(255, 255, 240, .42f));
                    c.drawLine(tx - 27 * d, y + 1.3f * d, tx + 27 * d, y + 1.3f * d, bmp);
                }
            }
        }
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
