package com.fadcam.ui.faditor.crop;

import android.app.Activity;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewTreeObserver;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.widget.TooltipCompat;

import com.fadcam.R;
import com.fadcam.ui.dialogkit.DialogKind;
import com.fadcam.ui.dialogkit.JoyToast;
import com.fadcam.ui.faditor.Studio;
import com.fadcam.ui.faditor.StudioDialog;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FilmSize;
import com.fadcam.ui.faditor.util.TypedNumber;

/**
 * Studio's Crop: a frame over the whole picture, and in place of the tools a bar with shapes, Reset, Auto, Centre, Cancel
 * and Done. What the frame shows is written into the clip as it is drawn; Cancel puts back what was there.
 *
 * <p>STU-g1 (the owner, 12-27: "needs clarity whether I am cropping to a new size or just re ratioing"): Crop cuts ONE
 * clip and leaves the film's frame alone. The bar says so, with the film's size and the pixels of the part kept, and
 * offers the film the same shape in one tap.</p>
 */
public final class CropTool {

    /** The editor around it. */
    public interface Editor {
        /** The clip it works on. */
        @Nullable Clip clip();
        /** Selects the clip that is SEEN, stops playing, and takes away what lies over the picture and would catch the finger. */
        void clearTheWay();
        /** Brings back what {@link #clearTheWay} took away. */
        void bringBack();
        /** Shows the picture whole while this is open, and cropped when it is not. */
        void redraw();
        /** Lays the picture out for the clip's crop. */
        void fitPicture();
        /** Where the whole picture is, in the box the frame lies in. */
        @NonNull RectF picture();
        /** One undo step from {@code was} to what the clip has now. */
        void changed(@NonNull Clip clip, @NonNull Crop was);
        /** Shows a crop on the Crop button. */
        void showOnButton(@NonNull String preset);
        /** The black edges of the film's picture, or else what makes it 16:9; null when there is nothing to cut. */
        @Nullable float[] edges(@NonNull Clip clip);
        void save();
        /** "1920 × 1080 (16:9)", the film's size as it will be written; nothing when no clip's size can be read. */
        @NonNull String filmWords();
        /** The clip's own picture in pixels, or null when it cannot be read. */
        @Nullable int[] sizeOf(@NonNull Clip clip);
        /** The film's shape as it is saved: "16_9", "original", a size of its own. */
        @NonNull String filmShape();
        /** Gives the film this shape, as one undo step, and says so. */
        void shapeFilm(@NonNull String shape);
    }

    /** One clip's crop. */
    public static final class Crop {
        public final String preset;
        public final float left, top, right, bottom;

        Crop(@NonNull Clip c) {
            preset = c.getCropPreset();
            left = c.getCropLeft();
            top = c.getCropTop();
            right = c.getCropRight();
            bottom = c.getCropBottom();
        }

        void into(@NonNull Clip c) {
            c.setCustomCropBounds(left, top, right, bottom);
            c.setCropPreset(preset);   // last: setting the sides calls any crop "custom"
        }

        boolean same(@NonNull Crop o) {
            return preset.equals(o.preset) && left == o.left && top == o.top && right == o.right && bottom == o.bottom;
        }

        boolean whole() {
            return Math.abs(left) < 0.01f && Math.abs(top) < 0.01f && Math.abs(right - 1f) < 0.01f && Math.abs(bottom - 1f) < 0.01f;
        }
    }

    private static final String FREE = "free", CUSTOM = "custom_ratio";
    private static final String[] SHAPES = {FREE, "1:1", "4:5", "4:3", "3:4", "16:9", "9:16", CUSTOM};

    private final Activity on;
    private final Editor editor;
    private final CropOverlayView frame;
    private final View bar, tools, picture;
    private final TextView centre, note, filmToo;
    private final LinearLayout shapes;
    /** The clip it was opened for and what that had, while it is open. Another may be selected before it is closed. */
    @Nullable private Clip clip;
    @Nullable private Crop before;
    private boolean snaps;
    /** The shape that was typed last, wide by high; 0 for none yet. */
    private float wide, high;
    /** The film's size in words, the clip's in pixels (null until asked for), and the shape the frame is held to. */
    @NonNull private String filmWords = "";
    @Nullable private int[] clipSize;
    @NonNull private String held = FREE;

    public CropTool(@NonNull Activity on, @NonNull View picture, @NonNull View tools, @NonNull Editor editor) {
        this.on = on;
        this.editor = editor;
        this.picture = picture;
        this.tools = tools;
        frame = on.findViewById(R.id.crop_overlay);
        bar = on.findViewById(R.id.crop_toolbar);
        shapes = on.findViewById(R.id.crop_presets_row);
        centre = on.findViewById(R.id.crop_btn_snap_center);
        note = on.findViewById(R.id.crop_film_note);
        filmToo = on.findViewById(R.id.crop_btn_film_too);
        filmToo.setTextColor(Studio.GO);
        button(R.id.crop_btn_film_too, R.string.studio_crop_film_too_desc, this::filmFollows);
        on.findViewById(R.id.crop_btn_cancel).setOnClickListener(v -> close(false));
        button(R.id.crop_btn_done, R.string.desc_done, () -> close(true));
        button(R.id.crop_btn_reset, R.string.desc_reset, this::reset);
        button(R.id.crop_btn_auto_crop, R.string.desc_crop_auto, this::auto);
        button(R.id.crop_btn_snap_center, R.string.desc_crop_snap_center, this::toggleCentre);
        shapes.removeAllViews();
        for (String shape : SHAPES) shapes.addView(chip(shape));
        lightCentre();
        frame.setOnCropChangeListener((l, t, r, b) -> {
            if (clip == null) return;
            clip.setCustomCropBounds(l, t, r, b);
            sayKept();
            editor.save();
        });
    }

    private void button(int id, int says, Runnable does) {
        View b = on.findViewById(id);
        b.setContentDescription(on.getString(says));
        TooltipCompat.setTooltipText(b, on.getString(says));
        b.setOnClickListener(v -> does.run());
    }

    public boolean isOpen() { return clip != null; }

    /** The frame, for those that ask whether a finger is on it. */
    @NonNull
    public CropOverlayView frame() { return frame; }

    public void open() {
        if (isOpen()) return;
        editor.clearTheWay();
        Clip seen = editor.clip();
        if (seen == null) {
            editor.bringBack();
            JoyToast.selectFirst(on, R.string.studio_toast_select_a_clip_first, Toast.LENGTH_SHORT).show();
            return;
        }
        clip = seen;
        before = new Crop(seen);
        filmWords = editor.filmWords();
        clipSize = null;
        sayKept();
        editor.redraw();
        tools.setVisibility(View.GONE);
        bar.setVisibility(View.VISIBLE);
        hold(FREE, 0f);
        seen.setCropPreset("custom");
        // The picture grows when the tools go, and is laid out more than once for that: where it is can only be measured
        // after the last time. So the frame is put on it after the first and again after every other (a tall film's frame
        // lay wrong by half; a wide one's box stays as it is, and it never showed there).
        afterLayout(this::putFrame);
        picture.addOnLayoutChangeListener(follows);
    }

    /** Ends it. {@code keep}: what the frame shows stays; otherwise the clip gets back what it had. */
    public void close(boolean keep) {
        Clip clip = this.clip;
        Crop was = before;
        if (clip == null || was == null) return;
        this.clip = null;
        editor.redraw();
        editor.bringBack();
        picture.removeOnLayoutChangeListener(follows);
        if (frame.isActive()) frame.deactivate();
        bar.setVisibility(View.GONE);
        tools.setVisibility(View.VISIBLE);

        if (keep) {
            if (new Crop(clip).whole()) {
                clip.setCustomCropBounds(0f, 0f, 1f, 1f);
                clip.setCropPreset("none");
            }
            if (!was.same(new Crop(clip))) editor.changed(clip, was);
            JoyToast.done(on, R.string.faditor_crop_applied, Toast.LENGTH_SHORT).show();
        } else {
            was.into(clip);
            JoyToast.makeText(on, R.string.faditor_crop_cancelled, Toast.LENGTH_SHORT).show();
        }
        Clip now = editor.clip();
        editor.showOnButton(now != null ? now.getCropPreset() : "none");
        afterLayout(editor::fitPicture);   // the picture gets smaller again
        editor.save();
    }

    /** Something else begins: an open crop is given up. */
    public void leave() {
        if (isOpen()) close(false);
        else if (frame.isActive()) frame.deactivate();
    }

    private void lightCentre() {
        centre.setTextColor(snaps ? Studio.GO : Studio.INK_FAINT);
        centre.setAlpha(snaps ? 1f : 0.55f);
    }

    private void afterLayout(Runnable then) {
        View box = (View) frame.getParent();
        box.getViewTreeObserver().addOnGlobalLayoutListener(new ViewTreeObserver.OnGlobalLayoutListener() {
            @Override public void onGlobalLayout() {
                box.getViewTreeObserver().removeOnGlobalLayoutListener(this);
                then.run();
            }
        });
    }

    // ── the frame ──

    private final View.OnLayoutChangeListener follows = (v, l, t, r, b, ol, ot, or, ob) -> {
        if (isOpen() && (l != ol || t != ot || r != or || b != ob)) v.post(this::moveFrame);
    };

    private void moveFrame() {
        if (frame.isActive()) putFrame();
    }

    /** Lays it as the clip has it, or around everything. That tells nobody, so a new layout moves it and never changes a crop. */
    private void putFrame() {
        picture.post(() -> {
            RectF whole = editor.picture();
            if (clip == null || whole.width() <= 0f || whole.height() <= 0f) return;
            Crop c = new Crop(clip);
            frame.setVideoContentRect(whole);
            if (c.right - c.left > 0.001f && c.bottom - c.top > 0.001f) frame.activate(c.left, c.top, c.right, c.bottom);
            else frame.activate();
        });
    }

    private void reset() {
        if (clip == null) return;
        hold(FREE, 0f);
        frame.setVideoContentRect(editor.picture());   // which may have moved
        frame.activate();
        clip.setCustomCropBounds(0f, 0f, 1f, 1f);
        sayKept();
        editor.showOnButton("custom");
        JoyToast.done(on, R.string.faditor_crop_reset, Toast.LENGTH_SHORT).show();
    }

    private void toggleCentre() {
        snaps = !snaps;
        frame.setSnapToCenter(snaps);
        lightCentre();
        JoyToast.makeText(on, snaps ? R.string.faditor_crop_snap_on : R.string.faditor_crop_snap_off, Toast.LENGTH_SHORT).show();
    }

    private void auto() {
        if (clip == null || clip.isImageClip()) {
            JoyToast.selectFirst(on, R.string.faditor_crop_error, Toast.LENGTH_SHORT).show();
            return;
        }
        float[] edges = editor.edges(clip);
        if (edges == null) {
            JoyToast.makeText(on, R.string.faditor_crop_no_black_bars, Toast.LENGTH_SHORT).show();
            return;
        }
        clip.setCropPreset("custom");
        clip.setCustomCropBounds(edges[0], edges[1], edges[2], edges[3]);
        sayKept();
        frame.activate(edges[0], edges[1], edges[2], edges[3]);
        frame.setSnapToCenter(snaps);
        editor.showOnButton("custom");
        editor.fitPicture();
        JoyToast.done(on, R.string.faditor_crop_auto_applied, Toast.LENGTH_SHORT).show();
    }

    // ── shapes ──

    private TextView chip(String shape) {
        TextView t = new TextView(on);
        t.setTag(shape);
        t.setText(FREE.equals(shape) ? "Free" : CUSTOM.equals(shape) ? "Custom" : shape);
        String says = on.getString(R.string.faditor_tool_crop) + ": " + t.getText();
        t.setContentDescription(says);
        TooltipCompat.setTooltipText(t, says);
        t.setTextSize(13);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(14), dp(8), dp(14), dp(8));
        t.setBackgroundResource(R.drawable.settings_home_row_bg);
        LinearLayout.LayoutParams at = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        at.setMarginEnd(dp(6));
        t.setLayoutParams(at);
        t.setOnClickListener(v -> choose(shape));
        return t;
    }

    private void choose(String shape) {
        if (!frame.isActive()) return;
        if (CUSTOM.equals(shape)) {
            askShape();
            return;
        }
        String[] sides = shape.split(":");
        hold(shape, sides.length == 2 ? Float.parseFloat(sides[0]) / Float.parseFloat(sides[1]) : 0f);
    }

    /** The frame keeps this shape, wide by high; 0 lets it go. */
    private void hold(String shape, float ratio) {
        frame.setLockedAspectRatio(ratio);
        light(shape);
        held = shape;
        offerFilm();
    }

    // ── the film around the clip ──

    /** The line under the shapes: what Crop does, the film's size, the pixels of the part that is kept. */
    private void sayKept() {
        String says = filmWords.isEmpty() ? on.getString(R.string.studio_crop_cuts_clip_plain)
                : on.getString(R.string.studio_crop_cuts_clip, filmWords);
        if (clip != null) {
            if (clipSize == null) {
                int[] size = editor.sizeOf(clip);
                clipSize = size == null ? new int[2] : size;
            }
            int w = Math.round(clipSize[0] * Math.abs(clip.getCropRight() - clip.getCropLeft()));
            int h = Math.round(clipSize[1] * Math.abs(clip.getCropBottom() - clip.getCropTop()));
            if (w > 0 && h > 0) says += "\n" + on.getString(R.string.studio_crop_kept, FilmSize.text(w, h));
        }
        note.setText(says);
    }

    /** "Make the film 4:3 too": there while the frame is held to a shape the film does not have yet. */
    private void offerFilm() {
        boolean offer = FilmSize.ratio(held) != null && !held.replace(':', '_').equals(editor.filmShape());
        filmToo.setVisibility(offer ? View.VISIBLE : View.GONE);
        if (offer) filmToo.setText(on.getString(R.string.studio_crop_film_too, held));
    }

    private void filmFollows() {
        if (FilmSize.ratio(held) == null) return;
        editor.shapeFilm(held.replace(':', '_'));
        filmWords = editor.filmWords();
        sayKept();
        offerFilm();
    }

    private void light(String shape) {
        for (int i = 0; i < shapes.getChildCount(); i++) {
            TextView t = (TextView) shapes.getChildAt(i);
            boolean lit = shape.equals(t.getTag());
            t.setTextColor(lit ? Studio.GO : Studio.INK_DIM);
            t.setTypeface(null, lit ? Typeface.BOLD : Typeface.NORMAL);
        }
    }

    /** Asks for a shape in numbers. One that is not a shape changes nothing. */
    private void askShape() {
        LinearLayout row = new LinearLayout(on);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(20), dp(8), dp(20), 0);
        EditText w = side(row, "W", wide);   // L18-ok: a width letter on a size field
        TextView colon = new TextView(on);
        colon.setText(":");
        colon.setTextSize(20);
        colon.setPadding(dp(12), 0, dp(12), 0);
        row.addView(colon);
        EditText h = side(row, "H", high);   // L18-ok: a height letter on a size field
        StudioDialog.builder(on).kind(DialogKind.NUMBER)
                .setTitle(R.string.faditor_crop_custom_ratio_title)
                .setView(row)
                .setPositiveButton(android.R.string.ok, (d, which) -> {
                    try {
                        float a = (float) TypedNumber.parse(w.getText().toString()), b = (float) TypedNumber.parse(h.getText().toString());
                        if (a <= 0f || b <= 0f) return;
                        wide = a;
                        high = b;
                        hold(CUSTOM, a / b);
                    } catch (NumberFormatException notANumber) {
                        // the shape stays as it was
                    }
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private EditText side(LinearLayout row, String hint, float last) {
        EditText e = new EditText(on);
        e.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        e.setHint(hint);
        e.setGravity(Gravity.CENTER);
        if (last > 0f) e.setText(TypedNumber.shown(last == Math.rint(last) ? String.valueOf((int) last) : String.valueOf(last)));
        row.addView(e, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        return e;
    }

    private int dp(int v) { return (int) (v * on.getResources().getDisplayMetrics().density); }
}
