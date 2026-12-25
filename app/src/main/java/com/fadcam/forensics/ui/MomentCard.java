package com.fadcam.forensics.ui;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;

import com.bumptech.glide.Glide;
import com.fadcam.R;
import com.fadcam.forensics.data.local.model.ForensicsSnapshotWithMedia;
import com.fadcam.ui.ClockWords;
import com.fadcam.ui.faditor.SheetKit;
import com.fadcam.ui.faditor.Studio;
import com.fadcam.ui.library.CornerCut;
import com.fadcam.ui.library.LibraryViews;
import com.fadcam.ui.type.Type;

import java.util.Date;
import java.util.Locale;

/**
 * One card of Detect's wall: the picture with its kind's corner, what it is, when and how sure. The Library's card, or
 * only the picture, or a paper print ({@link WallLook}). From four across there is room for the picture alone.
 */
@SuppressLint("ViewConstructor")
final class MomentCard extends LinearLayout {
    private final WallLook look;
    private final boolean words, paper;
    private final Frame frame;
    private final ImageView picture;
    private final TextView eye, many, filmGone, tick, title, meta;
    private final View fresh, clip;
    private final CornerCut corner = new CornerCut(Studio.INK_FAINT, Studio.INK_OFF);
    private PinArt.Paper sheet;
    private String shown;

    MomentCard(@NonNull Context c, @NonNull WallLook look, int across) {
        super(c);
        this.look = look;
        paper = look.look == WallLook.Look.PINBOARD;
        words = look.look != WallLook.Look.PICTURES && across < 4;
        setOrientation(VERTICAL);
        setClickable(true);
        setFocusable(true);
        SheetKit.press(this);
        boolean small = across > 2;

        frame = new Frame(c, look.look == WallLook.Look.PICTURES ? 1f : across == 1 ? 9 / 16f : 3 / 4f);
        frame.setBackground(LibraryViews.fill(Studio.LANE_B, paper ? 0 : words ? 0 : SheetKit.dp(c, 6)));
        frame.setClipToOutline(true);
        eye = LibraryViews.glyph(c, small ? 18 : 26, Studio.INK_OFF);
        frame.addView(eye, new FrameLayout.LayoutParams(-1, -1));
        picture = new ImageView(c);
        picture.setId(R.id.image_gallery_snapshot);
        picture.setScaleType(ImageView.ScaleType.CENTER_CROP);
        frame.addView(picture, new FrameLayout.LayoutParams(-1, -1));
        View cut = new View(c);
        cut.setBackground(corner);
        int cd = SheetKit.dp(c, across > 3 ? 12 : small ? 16 : 22);
        frame.addView(cut, new FrameLayout.LayoutParams(cd, cd, Gravity.BOTTOM | Gravity.END));
        many = mark(c, R.id.text_gallery_index, Gravity.TOP | Gravity.START);
        filmGone = mark(c, View.NO_ID, Gravity.BOTTOM | Gravity.START);
        filmGone.setTypeface(SheetKit.icons(c));
        filmGone.setText("videocam_off");
        fresh = new View(c);
        fresh.setId(R.id.dot_gallery_new);
        GradientDrawable dot = new GradientDrawable();
        dot.setShape(GradientDrawable.OVAL);
        dot.setColor(Studio.ARMED);
        dot.setStroke(SheetKit.dp(c, 1.5f), Studio.GROUND);
        fresh.setBackground(dot);
        tick = LibraryViews.glyph(c, 15, Studio.GROUND);
        FrameLayout.LayoutParams tp = new FrameLayout.LayoutParams(SheetKit.dp(c, 22), SheetKit.dp(c, 22), Gravity.TOP | Gravity.END);
        tp.setMargins(0, SheetKit.dp(c, 6), SheetKit.dp(c, 6), 0);
        FrameLayout.LayoutParams fp = new FrameLayout.LayoutParams(SheetKit.dp(c, 12), SheetKit.dp(c, 12), Gravity.TOP | Gravity.END);
        fp.setMargins(0, SheetKit.dp(c, 7), SheetKit.dp(c, 7), 0);
        frame.addView(fresh, fp);
        frame.addView(tick, tp);

        int ink = paper ? ContextCompat.getColor(c, R.color.detect_tape_ink) : Studio.INK;
        title = LibraryViews.line(c, across == 1 ? 14 : small ? 11 : 12, ink, false, Type.SEMIBOLD);
        title.setId(R.id.text_gallery_title);
        meta = LibraryViews.line(c, across == 1 ? 10 : small ? 8 : 9, paper ? Studio.alpha(ink, 0xA8) : Studio.INK_FAINT, true, Type.MEDIUM);
        int side = SheetKit.dp(c, small ? 6 : 9);
        title.setPadding(side, SheetKit.dp(c, small ? 6 : 8), side, 0);
        meta.setPadding(side, SheetKit.dp(c, 3), side, SheetKit.dp(c, small ? 7 : 9));

        if (!paper) {
            clip = null;
            if (words) {
                setBackground(LibraryViews.pressable(Studio.PANEL, SheetKit.dp(c, 12)));
                setClipToOutline(true);
            }
            addView(frame, new LayoutParams(-1, -2));
        } else {
            sheet = new PinArt.Paper(c);
            setBackground(sheet);
            int border = SheetKit.dp(c, small ? 4 : 7);
            FrameLayout top = new FrameLayout(c);
            FrameLayout.LayoutParams in = new FrameLayout.LayoutParams(-1, -2);
            in.setMargins(border, SheetKit.dp(c, PinArt.ABOVE_DP) + border, border, words ? 0 : border + SheetKit.dp(c, 3));
            top.addView(frame, in);
            clip = new View(c);
            clip.setBackground(new PinArt.Clip(c, look.redClip));
            top.addView(clip, new FrameLayout.LayoutParams(SheetKit.dp(c, small ? 20 : 26), SheetKit.dp(c, small ? 24 : 31), Gravity.TOP | Gravity.CENTER_HORIZONTAL));
            addView(top, new LayoutParams(-1, -2));
        }
        if (words) {
            addView(title, new LayoutParams(-1, -2));
            addView(meta, new LayoutParams(-1, -2));
        }
    }

    /** A small dark pill on the picture; on paper a strip of tape. */
    private TextView mark(Context c, int id, int corner) {
        TextView t = LibraryViews.line(c, 9, Studio.INK, true, Type.MEDIUM);
        t.setId(id);
        boolean tape = paper && id != View.NO_ID;
        if (tape) {
            t.setBackground(new PinArt.Tape(c, !look.wholeTape));
            t.setTextColor(ContextCompat.getColor(c, R.color.detect_tape_ink));
            t.setRotation(-4);
        } else {
            t.setBackground(LibraryViews.fill(Studio.alpha(Studio.GROUND, 0xB3), SheetKit.dp(c, 99)));
        }
        t.setPadding(SheetKit.dp(c, tape ? 9 : 6), SheetKit.dp(c, 3), SheetKit.dp(c, tape ? 9 : 6), SheetKit.dp(c, 3));
        FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(-2, -2, corner);
        int m = SheetKit.dp(c, 6);
        p.setMargins(m, m, m, m);
        frame.addView(t, p);
        return t;
    }

    void show(@NonNull MomentSieve.Card card, boolean isNew, boolean withDay, boolean choosing, boolean chosen) {
        Context c = getContext();
        ForensicsSnapshotWithMedia r = card.face;
        KindStyle kind = KindStyle.of(r.eventType);
        corner.setColours(kind.from, kind.to);
        String name = name(c, r), when = ClockWords.dayAndTime(c, withDay ? "MMMd" : "").format(new Date(r.capturedEpochMs));
        int sure = Math.round(r.confidence * 100);
        title.setText(name);
        meta.setText(c.getString(R.string.library_meta, when, String.format(Locale.getDefault(), "%d%%", sure)));
        int n = card.pictures.size();
        String pictures = c.getResources().getQuantityString(R.plurals.detect_pictures, n, n);
        many.setVisibility(n > 1 ? VISIBLE : GONE);
        many.setText(String.format(Locale.getDefault(), "×%d", n));
        many.setContentDescription(pictures);
        boolean gone = MomentSieve.filmGone(r);
        filmGone.setVisibility(gone ? VISIBLE : GONE);
        fresh.setContentDescription(c.getString(R.string.detect_new));
        fresh.setVisibility(isNew && !choosing ? VISIBLE : GONE);
        if (paper) {
            int seed = MomentWall.id(card).hashCode();
            sheet.tear(seed);
            setRotation(((seed & 15) - 7.5f) / 7.5f * 1.1f);     // hung by hand
        }
        picture(r);

        StringBuilder all = new StringBuilder(c.getString(R.string.detect_card_desc, name, sure,
                ClockWords.dayAndTime(c, "MMMd").format(new Date(r.capturedEpochMs))));
        if (n > 1) all.append(", ").append(pictures);
        if (isNew) all.append(", ").append(c.getString(R.string.detect_new));
        if (gone) all.append(", ").append(c.getString(R.string.detect_info_no_film));
        what = all.toString();
        choice(choosing, chosen);
    }

    private String what = "";

    /** Only the tick: a tap that chooses must not load the picture again. */
    void choice(boolean choosing, boolean chosen) {
        Context c = getContext();
        tick.setVisibility(choosing ? VISIBLE : GONE);
        if (choosing) fresh.setVisibility(GONE);
        paintTick(tick, chosen);
        picture.setAlpha(chosen ? 0.5f : 1f);
        setSelected(chosen);
        SheetKit.label(this, !choosing ? what : c.getString(chosen ? R.string.library_chosen_desc : R.string.library_not_chosen_desc, what));
    }

    /** Chosen: a solid cyan disc with the tick cut out. Not: a quiet ring. */
    static void paintTick(@NonNull TextView t, boolean on) {
        GradientDrawable disc = new GradientDrawable();
        disc.setShape(GradientDrawable.OVAL);
        disc.setColor(on ? Studio.ARMED : Studio.alpha(Studio.GROUND, 0x66));
        if (!on) disc.setStroke(SheetKit.dp(t.getContext(), 1.5f), Studio.INK);
        t.setText(on ? "check" : "");
        t.setBackground(disc);
    }

    private void picture(ForensicsSnapshotWithMedia r) {
        eye.setText(look.covered ? "visibility_off" : "image");
        if (look.covered) {
            Glide.with(picture).clear(picture);
            shown = null;
        } else if (!r.imageUri.equals(shown)) {
            shown = r.imageUri;
            Glide.with(picture).load(Uri.parse(r.imageUri)).centerCrop().into(picture);
        }
    }

    /** What Detect called it, or the name of its type. */
    @NonNull static String name(@NonNull Context c, @NonNull ForensicsSnapshotWithMedia r) {
        String n = r.className == null ? "" : r.className.trim();
        if (n.isEmpty()) return c.getString(KindStyle.of(r.eventType).name);
        return n.substring(0, 1).toUpperCase(Locale.getDefault()) + n.substring(1);
    }

    /** As tall as its width asks for. */
    private static final class Frame extends FrameLayout {
        private final float tall;

        Frame(Context c, float tall) {
            super(c);
            this.tall = tall;
        }

        @Override protected void onMeasure(int w, int h) {
            super.onMeasure(w, MeasureSpec.makeMeasureSpec(Math.round(MeasureSpec.getSize(w) * tall), MeasureSpec.EXACTLY));
        }
    }
}
