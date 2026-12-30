package com.fadcam.ui.library;

import android.content.Context;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.fadcam.ui.type.Type;

/**
 * FLD-d3 (owner 12-25: "the story narrative at the bottom should look like a film strip with the sprockets"): the
 * story strip as one length of film lying on the frame's wooden ledge. The base and its holes are one picture that
 * repeats (the holes are cut right through: the wood shows); each card is a frame of it with the maker's small amber
 * print on the edges; a note is a place where the film was cut and joined with a piece of the note's own coloured tape.
 * The film runs off both ends of the screen, unexposed before the first frame and after the last.
 */
final class StoryBoardFilm {

    private StoryBoardFilm() {}

    /** Where the pieces lie along the film, in px from the story's start. */
    interface Lengths {
        int before(int position);
        int total();
    }

    /** The film's measures on this screen, in whole px so that holes and frames never drift apart. */
    static final class Size {
        final float d;
        final int pitch, frame, note, top, band, row, window, windowTop, windowH, inset;

        Size(@NonNull Context c) {
            d = c.getResources().getDisplayMetrics().density;
            pitch = Math.round(10.75f * d);
            frame = pitch * 8;
            note = pitch * 6;
            top = Math.round(10 * d);
            band = Math.round(StoryBoardMaterials.FILM_H * d);
            row = band + 2 * top;
            inset = Math.round(2.5f * d);
            window = frame - 2 * inset;
            windowTop = top + Math.round(StoryBoardMaterials.FILM_EDGE * d);
            windowH = band - 2 * Math.round(StoryBoardMaterials.FILM_EDGE * d);
        }
    }

    // ── the base, under the frames ───────────────────────────────────────

    static final class Base extends RecyclerView.ItemDecoration {
        private final StoryBoardMaterials m;
        private final Size z;
        private final Lengths lengths;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final Matrix mx = new Matrix();
        private StoryBoardMaterials.Piece filmOf;
        private BitmapShader film;
        private Shader under;
        private final Shader[] sheen = new Shader[3];
        private int sw;

        Base(@NonNull Context c, @NonNull Size z, @NonNull Lengths lengths) {
            m = StoryBoardMaterials.of(c);
            this.z = z;
            this.lengths = lengths;
        }

        @Override
        public void onDraw(@NonNull Canvas c, @NonNull RecyclerView rv, @NonNull RecyclerView.State state) {
            final float d = z.d;
            int w = rv.getWidth(), top = z.top, bottom = z.top + z.band;
            boolean rtl = rv.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
            int start = rtl ? w - Math.round(14 * d) : Math.round(14 * d);   // where the story starts on the film
            if (rv.getChildCount() > 0) {
                View v = rv.getChildAt(0);
                int at = Math.max(0, rv.getChildAdapterPosition(v));
                start = rtl ? v.getRight() + lengths.before(at) : v.getLeft() - lengths.before(at);
            }
            if (under == null) {
                under = StoryBoardMaterials.lin(0, bottom - d, 0, bottom + 8 * d, new float[]{0, 1},
                        new int[]{StoryBoardMaterials.rgba(14, 5, 0, .62f), StoryBoardMaterials.rgba(14, 5, 0, 0)});
            }
            p.setColor(0xFF000000);                   // a shader is drawn with the paint's own see-through: keep it whole
            p.setShader(under);                       // the film's shadow on the ledge
            c.drawRect(0, bottom - d, w, bottom + 8 * d, p);
            p.setShader(null);
            // through the holes the ledge's own wood shows, a little lit, and the film's thickness shades each hole's upper part:
            // cut through, not beads laid on
            p.setColor(StoryBoardMaterials.rgba(255, 214, 160, .16f));
            c.drawRect(0, top + 2 * d, w, top + 11 * d, p);
            c.drawRect(0, bottom - 11 * d, w, bottom - 2 * d, p);
            p.setColor(StoryBoardMaterials.rgba(8, 3, 0, .5f));
            c.drawRect(0, top + 2 * d, w, top + 4.3f * d, p);
            c.drawRect(0, bottom - 9.8f * d, w, bottom - 7.5f * d, p);
            StoryBoardMaterials.Piece f = m.film(z.pitch);
            if (f == null) {
                p.setColor(0xFF17100D);
                c.drawRect(0, top, w, bottom, p);
            } else {
                if (filmOf != f) {
                    filmOf = f;
                    film = new BitmapShader(f.bmp, Shader.TileMode.REPEAT, Shader.TileMode.CLAMP);
                }
                mx.setTranslate(((start % z.pitch) + z.pitch) % z.pitch, top);
                film.setLocalMatrix(mx);
                p.setColor(0xFF000000);
                p.setShader(film);
                c.drawRect(0, top, w, bottom, p);
                p.setShader(null);
            }
            // unexposed frames before the story and after it
            int end = rtl ? start - lengths.total() : start + lengths.total();
            for (int x = (rtl ? start : start - z.frame); rtl ? x < w : x + z.frame > 0; x += rtl ? z.frame : -z.frame) blank(c, x);
            for (int x = (rtl ? end - z.frame : end); rtl ? x + z.frame > 0 : x < w; x += rtl ? -z.frame : z.frame) blank(c, x);
        }

        private void blank(@NonNull Canvas c, int x) {
            float l = x + z.inset, t = z.windowTop, r = l + z.window, b = t + z.windowH, rad = 2.5f * z.d;
            p.setStyle(Paint.Style.FILL);
            p.setColor(0xFF231914);
            c.drawRoundRect(l, t, r, b, rad, rad, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(.8f * z.d);
            p.setColor(StoryBoardMaterials.rgba(0, 0, 0, .7f));
            c.drawRoundRect(l, t, r, b, rad, rad, p);
            p.setStyle(Paint.Style.FILL);
        }

        @Override
        public void onDrawOver(@NonNull Canvas c, @NonNull RecyclerView rv, @NonNull RecyclerView.State state) {
            int w = rv.getWidth();
            if (sw != w) {   // the sheen of the base: the light slides across it at a slant
                sw = w;
                float[][] bands = {{w * .1f, 60, .1f}, {w * .43f, 120, .16f}, {w * .86f, 70, .11f}};
                for (int i = 0; i < 3; i++) {
                    float[] b = bands[i];
                    sheen[i] = StoryBoardMaterials.lin(b[0], z.top, b[0] + b[1] * z.d, z.top + 26 * z.d, new float[]{0, .5f, 1}, new int[]{
                            StoryBoardMaterials.rgba(255, 240, 220, 0), StoryBoardMaterials.rgba(255, 240, 220, b[2]), StoryBoardMaterials.rgba(255, 240, 220, 0)});
                }
            }
            p.setColor(0xFF000000);
            float[] from = {w * .1f, w * .43f, w * .86f}, wide = {60, 120, 70};
            for (int i = 0; i < 3; i++) {   // each only where it shines
                p.setShader(sheen[i]);
                c.drawRect(from[i] - 40 * z.d, z.top, from[i] + (wide[i] + 15) * z.d, z.top + z.band, p);
            }
            p.setShader(null);
        }
    }

    // ── a frame ──────────────────────────────────────────────────────────

    /** One card on the film: its picture in the frame, its place on a sticker, the film maker's print on both edges. */
    static final class Cell extends FrameLayout {
        final TextView glyph, number;
        final ImageView picture;
        private final FrameLayout window;
        private final Size z;
        private final Paint print = new Paint(Paint.ANTI_ALIAS_FLAG), line = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path mark = new Path();
        private int place;

        Cell(@NonNull Context c, @NonNull Size z) {
            super(c);
            this.z = z;
            setWillNotDraw(false);
            setLayoutParams(new RecyclerView.LayoutParams(z.frame, z.row));
            window = new FrameLayout(c);
            window.setBackgroundColor(0xFF231914);
            final float rad = 2.5f * z.d;
            window.setOutlineProvider(new ViewOutlineProvider() {
                @Override public void getOutline(View v, Outline o) { o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), rad); }
            });
            window.setClipToOutline(true);
            LayoutParams wlp = new LayoutParams(z.window, z.windowH, Gravity.TOP | Gravity.START);
            wlp.topMargin = z.windowTop;
            wlp.setMarginStart(z.inset);
            addView(window, wlp);
            glyph = LibraryViews.glyph(c, 16f, 0xFF8A7868);
            window.addView(glyph, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            picture = new ImageView(c);
            window.addView(picture, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            number = sticker(c);
            LayoutParams nlp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.START);
            nlp.topMargin = z.windowTop + Math.round(1.5f * z.d);
            nlp.setMarginStart(z.inset + Math.round(3 * z.d));
            addView(number, nlp);
            print.setTypeface(Type.mono(c, Type.SEMIBOLD));
            print.setTextSize(7f * z.d);
            print.setColor(0xFFF5AE4A);
            line.setStyle(Paint.Style.STROKE);
            line.setStrokeWidth(.8f * z.d);
            line.setColor(StoryBoardMaterials.rgba(0, 0, 0, .7f));
        }

        void place(int place) {
            this.place = place;
            number.setText(String.valueOf(place));
            invalidate();
        }

        @Override
        protected void onDraw(@NonNull Canvas c) {
            // as on real film: small, amber, the frame's own number, twice (a maker's name under the frame was only speckle on a phone)
            final float d = z.d, x = window.getLeft(), edge = StoryBoardMaterials.FILM_EDGE * d, top = z.top, bottom = z.top + z.band;
            c.drawText(String.valueOf(place), x + 6 * d, top + edge - 1.2f * d, print);
            c.drawText(place + "A", x + 47 * d, top + edge - 1.2f * d, print);
            float tx = x + 6 * d + print.measureText(String.valueOf(place)) + 3.5f * d;
            mark.rewind();
            mark.moveTo(tx, top + edge - 5.8f * d);
            mark.lineTo(tx + 3.8f * d, top + edge - 3.5f * d);
            mark.lineTo(tx, top + edge - 1.2f * d);
            mark.close();
            c.drawPath(mark, print);
        }

        @Override
        protected void dispatchDraw(@NonNull Canvas c) {
            super.dispatchDraw(c);
            float rad = 2.5f * z.d;
            c.drawRoundRect(window.getLeft(), window.getTop(), window.getRight(), window.getBottom(), rad, rad, line);
        }
    }

    /** A place on the film: the same round paper sticker as on the cards, small; it grows with the letters up to 15 dp. */
    @NonNull
    static TextView sticker(@NonNull Context c) {
        float d = c.getResources().getDisplayMetrics().density, fs = c.getResources().getConfiguration().fontScale;
        float np = Math.min(9.5f * fs, 15f);
        TextView t = LibraryViews.line(c, 9f, 0xFF050507, false, Type.BOLD);
        t.setTextSize(TypedValue.COMPLEX_UNIT_DIP, np);
        t.setGravity(Gravity.CENTER);
        int room = StoryBoardGround.Sticker.room(c), side = Math.round(np * 1.72f * d) + 2 * room;
        t.setMinWidth(side);
        t.setMinHeight(side);
        t.setPadding(room + Math.round(np * .3f * d), room, room + Math.round(np * .3f * d), room);
        t.setBackground(new StoryBoardGround.Sticker(c));
        return t;
    }

    // ── a note: the film cut and joined ──────────────────────────────────

    static final class Splice extends FrameLayout {
        final TextView number, glyph;
        private final StoryBoardMaterials m;
        private final Size z;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private int colour, place;
        private String words = "";
        private boolean written;

        Splice(@NonNull Context c, @NonNull Size z) {
            super(c);
            this.z = z;
            m = StoryBoardMaterials.of(c);
            m.tell(this);
            setWillNotDraw(false);
            setLayoutParams(new RecyclerView.LayoutParams(z.note, z.row));
            number = sticker(c);
            LayoutParams nlp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
            nlp.topMargin = z.top + Math.round(1 * z.d);
            addView(number, nlp);
            glyph = LibraryViews.glyph(c, 20f, 0xFF4A3C18);
            glyph.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 24f);
            glyph.setTypeface(com.fadcam.ui.faditor.SheetKit.icons(c));
            glyph.setText("sticky_note_2");
            LayoutParams glp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
            glp.topMargin = z.top + Math.round(44 * z.d);
            addView(glyph, glp);
        }

        void show(int place, int colour, @NonNull String note) {
            this.place = place;
            this.colour = colour;
            number.setText(String.valueOf(place));
            words = StoryBoardHand.plain(note.replace('\n', ' ').trim());
            // the first words in our hand; with large letters, or letters the hand has not, the note's sign instead
            written = getResources().getConfiguration().fontScale <= 1.3f && !words.isEmpty() && StoryBoardHand.has(words);
            glyph.setVisibility(written ? GONE : VISIBLE);
            invalidate();
        }

        @Override
        protected void onDraw(@NonNull Canvas c) {
            final float d = z.d, cx = getWidth() / 2f;
            c.save();
            c.rotate(place % 2 == 1 ? 1.26f : -1.26f, cx, z.top + z.band / 2f);
            StoryBoardMaterials.Piece s = m.splice(colour, place);
            p.setColor(0xFFFFFFFF);
            if (s != null) s.draw(c, cx, z.top, p);
            else {
                p.setColor(StoryBoardMaterials.NOTE[colour % StoryBoardMaterials.NOTE.length][0]);
                c.drawRect(cx - 27 * d, z.top - 7 * d, cx + 27 * d, z.top + z.band + 7 * d, p);
            }
            if (written) {
                int w = Math.round(47 * d), h = Math.round((StoryBoardMaterials.FILM_H - 36) * d);
                p.setColor(StoryBoardMaterials.NOTE_INK);
                c.drawBitmap(StoryBoardHand.words(words, w, h, 12.3f * d, place + 50), cx - 27 * d + 4 * d, z.top + 26 * d, p);
            }
            c.restore();
        }
    }
}
