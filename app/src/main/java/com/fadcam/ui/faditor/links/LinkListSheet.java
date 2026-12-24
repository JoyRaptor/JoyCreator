package com.fadcam.ui.faditor.links;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.widget.NestedScrollView;

import com.fadcam.R;
import com.fadcam.ui.dialogkit.DialogKind;
import com.fadcam.ui.faditor.SheetKit;
import com.fadcam.ui.faditor.Studio;
import com.fadcam.ui.faditor.StudioDialog;
import com.fadcam.ui.faditor.model.LinkFollower;
import com.fadcam.ui.faditor.model.LinkPose;
import com.fadcam.ui.type.Type;
import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

/**
 * NAME-2: what can this follow, as a list of names. Every object with its small picture, and under it its pins, each with
 * the same picture and a dot where the pin is. A tap on a name picks it; the pencil beside a pin names it. What it follows
 * now is lit, and what would make a loop says so instead of answering a tap with a refusal.
 */
public final class LinkListSheet {
    private LinkListSheet() {}

    public interface Host {
        /** The names as they are now (read again after a pin is named). */
        @NonNull StudioLinks links();
        /** The object's whole picture, now or later on the main thread; null when it has none (a title). */
        void picture(@NonNull LinkPose object, @NonNull Consumer<Bitmap> then);
        /** The object as its block on the timeline shows it, for one that is no picture. */
        void thumb(@NonNull Canvas canvas, @NonNull LinkPose object, float w, float h);
        /** Why this one cannot be followed, or null. */
        @Nullable CharSequence refusal(@NonNull LinkNames.Entry e);
        @NonNull String clock(long ms);
        void namePin(@NonNull LinkNames.Entry pin, @Nullable String name);
        void picked(@NonNull LinkNames.Entry e);
    }

    /** Up to this many pins an object's are all shown; a bend's grid of 9 or 25 shows the named ones until asked. */
    private static final int ALL_PINS = 8;

    /** @param childId what is going to follow, @param followsId what it follows now, or null */
    public static void show(@NonNull Context c, @NonNull String childId, @NonNull String childName,
                            @Nullable String followsId, @NonNull Host host) {
        final BottomSheetDialog dialog = new BottomSheetDialog(c, R.style.CustomBottomSheetDialogTheme);
        SheetKit.install(dialog, null);
        LinearLayout root = new LinearLayout(c);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(0, 0, 0, SheetKit.dp(c, 12));
        SheetKit.Header header = SheetKit.header(c, c.getString(R.string.links_list_title, childName), null);
        header.addTrailing(SheetKit.closeButton(c, dialog::dismiss));
        root.addView(header.view);
        final LinearLayout rows = new LinearLayout(c);
        rows.setOrientation(LinearLayout.VERTICAL);
        NestedScrollView scroll = new NestedScrollView(c);
        scroll.addView(rows);
        root.addView(scroll);
        final Set<String> open = new HashSet<>();
        final Map<String, Bitmap> pictures = new HashMap<>();
        final Runnable[] fill = new Runnable[1];
        fill[0] = () -> {
            rows.removeAllViews();
            boolean pins = false;
            int n = 0;
            for (LinkNames.Entry e : host.links().list()) {
                if (e.id.equals(childId)) continue;
                pins |= !e.pins.isEmpty();
                n++;
                object(c, rows, e, followsId, host, dialog, open, pictures, fill[0]);
            }
            if (n == 0) rows.addView(SheetKit.subtitle(c, c.getString(R.string.links_list_empty)));
            else if (pins) rows.addView(SheetKit.subtitle(c, c.getString(R.string.links_list_hint)));
        };
        fill[0].run();
        dialog.setContentView(SheetKit.fitNavBar(root));
        dialog.getBehavior().setSkipCollapsed(true);
        dialog.getBehavior().setState(BottomSheetBehavior.STATE_EXPANDED);
        com.fadcam.ui.faditor.util.HoverLabels.watch(dialog);
        dialog.show();
    }

    private static void object(Context c, LinearLayout rows, LinkNames.Entry e, @Nullable String followsId, Host host,
                               BottomSheetDialog dialog, Set<String> open, Map<String, Bitmap> pictures, Runnable again) {
        LinkFollower f = (LinkFollower) e.pose;
        long end = f instanceof com.fadcam.ui.faditor.model.TextOverlayItem ? ((com.fadcam.ui.faditor.model.TextOverlayItem) f).getEndMs()
                : f instanceof com.fadcam.ui.faditor.sprite.SpriteOverlayItem ? ((com.fadcam.ui.faditor.sprite.SpriteOverlayItem) f).getEndMs()
                : f instanceof com.fadcam.ui.faditor.model.WaveformOverlayInstance ? ((com.fadcam.ui.faditor.model.WaveformOverlayInstance) f).getEndMs()
                : Long.MAX_VALUE;
        String when = end == Long.MAX_VALUE ? host.clock(f.getStartMs())
                : c.getString(R.string.links_list_when, host.clock(f.getStartMs()), host.clock(end));
        CharSequence no = host.refusal(e);
        boolean now = e.id.equals(followsId);
        String under = no != null ? no.toString() : now ? c.getString(R.string.links_list_now)
                : e.named ? e.kind + " \u00b7 " + when : when;

        boolean many = e.pins.size() > ALL_PINS, all = !many || open.contains(e.id);
        TextView count = null;
        if (many) {
            count = SheetKit.chip(c, c.getResources().getQuantityString(R.plurals.links_list_pins, e.pins.size(), e.pins.size()));
            SheetKit.setChipSelected(count, all);
            SheetKit.label(count, c.getString(all ? R.string.links_list_pins_hide : R.string.links_list_pins_show));
            count.setOnClickListener(v -> { if (!open.remove(e.id)) open.add(e.id); again.run(); });
        }
        rows.addView(row(c, e, e.name, under, now, no != null, count, host, dialog, pictures, 0));
        for (LinkNames.Entry p : e.pins) {
            boolean on = p.id.equals(followsId);
            if (!all && !p.named && !on) continue;
            TextView pencil = SheetKit.iconButton(c, "edit", Studio.INK_DIM, c.getString(R.string.links_rename_pin));
            pencil.setOnClickListener(v -> rename(c, p, host, again));
            rows.addView(row(c, p, p.name, on ? c.getString(R.string.links_list_now) : null, on, no != null, pencil, host,
                    dialog, pictures, 26));
        }
    }

    private static View row(Context c, LinkNames.Entry e, String name, @Nullable String under, boolean now, boolean cannot,
                            @Nullable View trailing, Host host, BottomSheetDialog dialog, Map<String, Bitmap> pictures, int indent) {
        LinearLayout row = new LinearLayout(c);
        row.setTag(e.id);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(SheetKit.dp(c, SheetKit.ROW_MIN_H_DP));
        row.setPadding(SheetKit.dp(c, 8), SheetKit.dp(c, 5), SheetKit.dp(c, 8), SheetKit.dp(c, 5));
        row.setBackground(SheetKit.rowBackground(c));      // what it follows now is lit by its words, as in every sheet
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(SheetKit.dp(c, SheetKit.ROW_INSET_DP + indent), SheetKit.dp(c, 1), SheetKit.dp(c, SheetKit.ROW_INSET_DP),
                SheetKit.dp(c, 1));
        row.setLayoutParams(lp);

        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(SheetKit.dp(c, 38), SheetKit.dp(c, 38));
        tl.setMarginEnd(SheetKit.dp(c, 12));
        row.addView(new Thumb(c, e, host, pictures), tl);

        LinearLayout words = new LinearLayout(c);
        words.setOrientation(LinearLayout.VERTICAL);
        TextView t = new TextView(c);
        t.setText(name);
        t.setTextSize(SheetKit.ROW_SP);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        t.setTextColor(now ? Studio.ARMED : e.named ? Studio.INK : Studio.INK_DIM);
        Type.body(t, now || e.owner == null ? Type.SEMIBOLD : Type.REGULAR);
        words.addView(t);
        if (under != null) {
            TextView u = new TextView(c);
            u.setText(under);
            u.setTextSize(SheetKit.DESC_SP);
            u.setSingleLine(true);
            u.setEllipsize(TextUtils.TruncateAt.END);
            u.setTextColor(now ? Studio.ARMED : Studio.INK_FAINT);
            Type.body(u, Type.REGULAR);
            words.addView(u);
        }
        row.addView(words, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (trailing != null) row.addView(trailing);
        SheetKit.label(row, e.label);
        if (cannot) {
            words.setAlpha(0.5f);
        } else {
            SheetKit.press(row);
            row.setFocusable(true);
            row.setOnClickListener(v -> { dialog.dismiss(); host.picked(e); });
        }
        return row;
    }

    private static void rename(Context c, LinkNames.Entry pin, Host host, Runnable again) {
        final EditText in = new EditText(c);
        in.setSingleLine(true);
        in.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        in.setHint(R.string.links_rename_pin_hint);
        String was = pin.owner == null ? null : PinNames.of(pin.owner.pose, pin.pin);
        if (was != null) { in.setText(was); in.setSelection(0, was.length()); }
        StudioDialog.builder(c).kind(DialogKind.NAME)
                .setTitle(R.string.links_rename_pin)
                .setView(in)
                .setPositiveButton(R.string.studio_ui_rename, (d, w) -> {
                    host.namePin(pin, in.getText().toString());
                    again.run();
                })
                .setNegativeButton(R.string.studio_ui_cancel, null)
                .show();
    }

    /** The object's picture, whole, with a dot where the pin is; a title or a visualiser as the timeline shows it. */
    private static final class Thumb extends View {
        private final LinkNames.Entry e;
        private final Host host;
        private final LinkPose object;
        private final boolean dotted;
        private final float[] at = new float[2];
        private final RectF box = new RectF(), to = new RectF();
        private final Path round = new Path();
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        @Nullable private Bitmap picture;

        Thumb(Context c, LinkNames.Entry e, Host host, Map<String, Bitmap> pictures) {
            super(c);
            this.e = e;
            this.host = host;
            object = e.owner == null ? e.pose : e.owner.pose;
            dotted = e.owner != null && PinNames.rest(object, e.pin, at);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            picture = pictures.get(object.getId());
            if (picture == null) host.picture(object, b -> {
                if (b == null) return;
                pictures.put(object.getId(), b);
                picture = b;
                invalidate();
            });
        }

        @Override
        protected void onDraw(@NonNull Canvas canvas) {
            float w = getWidth(), h = getHeight(), r = SheetKit.dp(getContext(), 5);
            box.set(0, 0, w, h);
            round.rewind();
            round.addRoundRect(box, r, r, Path.Direction.CW);
            canvas.save();
            canvas.clipPath(round);
            canvas.drawColor(Studio.GROUND);
            to.set(box);
            if (picture != null && !picture.isRecycled()) {
                float k = Math.min(w / picture.getWidth(), h / picture.getHeight());
                float pw = picture.getWidth() * k, ph = picture.getHeight() * k;
                to.set((w - pw) / 2f, (h - ph) / 2f, (w + pw) / 2f, (h + ph) / 2f);
                canvas.drawBitmap(picture, null, to, paint);
            } else {
                host.thumb(canvas, object, w, h);
            }
            canvas.restore();
            if (!dotted) return;
            float d = getResources().getDisplayMetrics().density;
            float x = Math.max(4 * d, Math.min(w - 4 * d, to.left + at[0] * to.width()));
            float y = Math.max(4 * d, Math.min(h - 4 * d, to.top + at[1] * to.height()));
            paint.setColor(Studio.GROUND);
            canvas.drawCircle(x, y, 5.5f * d, paint);
            paint.setColor(Studio.ARMED);
            canvas.drawCircle(x, y, 4f * d, paint);
        }
    }
}
