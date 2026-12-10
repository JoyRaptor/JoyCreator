package cc.joycreator.avatar.ui;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.CheckBox;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.appcompat.widget.TooltipCompat;

import com.fadcam.R;
import com.fadcam.ui.faditor.SheetKit;
import com.fadcam.ui.faditor.Studio;

import java.util.function.Consumer;

import cc.joycreator.avatar.scene.ExportGoes;

/**
 * The export sheet's What goes chips (AVA-s, the owner's decision of 12-10), in place of the plain tick boxes: each character of the
 * scene and The set as a small card, its picture on top (the character as it looks now, the stage's set) and its name under it. In:
 * the name band solid cyan with the name cut out of it, the picture in full colour. Left out: zinc grey, the name faint, the picture
 * greyed and faded. A tap toggles; the chips wrap onto a second line when the card runs out of width. Each is a tick box to a screen
 * reader (its name, checked or not) and says what a tap does on hover ("Leave Topps out" / "Put Topps in").
 */
final class ExportChips {
    /** Where the pictures come from; each may answer later (on the main thread), or never when there is none. */
    interface Pics {
        void cast(@NonNull String id, @NonNull Consumer<Bitmap> to);

        void set(@NonNull Consumer<Bitmap> to);
    }

    /** As drawn (dp): the chip, its picture, its name band, the round, the gaps. */
    static final int W_DP = 72, PIC_H_DP = 50, BAND_H_DP = 20, RADIUS_DP = 10, GAP_DP = 6;

    /** Tags the emulator test finds the parts by. */
    static final String TAG_CHIP = "export-chip", TAG_PIC = "export-chip-pic", TAG_BAND = "export-chip-band";

    private ExportChips() {}

    /** The wrapping row of chips for {@code goes}; a tap changes {@code goes} and the chip's look, nothing else. */
    static ChipWrap build(@NonNull Context c, @NonNull ExportGoes goes, @NonNull Pics pics) {
        ChipWrap row = new ChipWrap(c, SheetKit.dp(c, GAP_DP));
        for (ExportGoes.Item it : goes.items()) row.addView(chip(c, goes, it, pics));
        return row;
    }

    private static View chip(Context c, ExportGoes goes, ExportGoes.Item it, Pics pics) {
        final LinearLayout chip = new LinearLayout(c);
        chip.setOrientation(LinearLayout.VERTICAL);
        chip.setTag(TAG_CHIP);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(SheetKit.dp(c, RADIUS_DP));
        bg.setColor(Studio.SUNK);
        chip.setBackground(bg);
        chip.setClipToOutline(true);

        final ImageView pic = new ImageView(c);
        pic.setTag(TAG_PIC);
        pic.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        if (it.isSet()) {
            pic.setScaleType(ImageView.ScaleType.CENTER_CROP);
            pic.setBackground(ScenePickers.plainGround(c, 0));            // (no set picture: the plain dark stage, as the set cards)
            pics.set(pic::setImageBitmap);
        } else {
            int p = SheetKit.dp(c, 3);
            pic.setPadding(p, p, p, 0);
            pic.setScaleType(ImageView.ScaleType.FIT_CENTER);
            pics.cast(it.id, pic::setImageBitmap);
        }
        chip.addView(pic, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, SheetKit.dp(c, PIC_H_DP)));

        final TextView band = RoomType.heading(new TextView(c));
        band.setTag(TAG_BAND);
        band.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        band.setText(it.name);
        band.setTextSize(11);
        band.setSingleLine(true);
        band.setEllipsize(android.text.TextUtils.TruncateAt.END);
        band.setGravity(Gravity.CENTER);
        int bp = SheetKit.dp(c, 4);
        band.setPadding(bp, 0, bp, 0);
        chip.addView(band, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, SheetKit.dp(c, BAND_H_DP)));

        chip.setContentDescription(it.name);
        chip.setAccessibilityDelegate(new View.AccessibilityDelegate() {
            @Override
            public void onInitializeAccessibilityNodeInfo(View host, AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(host, info);
                info.setClassName(CheckBox.class.getName());
                info.setCheckable(true);
                info.setChecked(goes.in(it.id));
            }

            @Override
            public void onInitializeAccessibilityEvent(View host, AccessibilityEvent event) {
                super.onInitializeAccessibilityEvent(host, event);
                event.setClassName(CheckBox.class.getName());
                event.setChecked(goes.in(it.id));
            }
        });
        look(c, chip, pic, band, it, goes.in(it.id));
        chip.setOnClickListener(v -> look(c, chip, pic, band, it, goes.toggle(it.id)));
        SheetKit.press(chip);
        ViewGroup.MarginLayoutParams lp = new ViewGroup.MarginLayoutParams(SheetKit.dp(c, W_DP), ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.rightMargin = SheetKit.dp(c, GAP_DP);
        chip.setLayoutParams(lp);
        return chip;
    }

    /** In: cyan band, name cut out, picture in full. Out: zinc band, faint name, picture grey and faded. And the hover for the next tap. */
    private static void look(Context c, View chip, ImageView pic, TextView band, ExportGoes.Item it, boolean in) {
        band.setBackgroundColor(in ? Studio.ARMED : Studio.RAISED);
        band.setTextColor(in ? Studio.GROUND : Studio.INK_FAINT);
        if (in) pic.clearColorFilter();
        else {
            ColorMatrix m = new ColorMatrix();
            m.setSaturation(0);
            pic.setColorFilter(new ColorMatrixColorFilter(m));
        }
        pic.setImageAlpha(in ? 255 : 102);
        String hover = it.isSet()
                ? c.getString(in ? R.string.avatar_xc_set_leave_hover : R.string.avatar_xc_set_put_hover)
                : c.getString(in ? R.string.avatar_xc_leave_hover : R.string.avatar_xc_put_hover, it.name);
        TooltipCompat.setTooltipText(chip, hover);
    }
}
