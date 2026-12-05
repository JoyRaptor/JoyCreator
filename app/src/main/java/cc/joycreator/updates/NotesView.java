package cc.joycreator.updates;

import android.content.Context;
import android.graphics.Bitmap;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.faditor.SheetKit;
import com.fadcam.ui.faditor.Studio;
import com.fadcam.ui.type.Type;

/** Draws parsed release notes as ordinary views. No WebView. */
final class NotesView {

    private NotesView() { }

    @NonNull
    static LinearLayout build(@NonNull Context c, @NonNull LoadedNotes notes) {
        LinearLayout column = new LinearLayout(c);
        column.setOrientation(LinearLayout.VERTICAL);
        for (NotesBlock block : notes.blocks) {
            View view = view(c, block, notes);
            if (view != null) column.addView(view);
        }
        return column;
    }

    @Nullable
    private static View view(Context c, NotesBlock block, LoadedNotes notes) {
        switch (block.kind) {
            case HEADING:
                return heading(c, block);
            case BULLET:
                return bullet(c, block);
            case PARAGRAPH:
                return spaced(NotesText.view(c, block.spans, 13f, Studio.INK_DIM, Type.REGULAR), 3, 5);
            case DIVIDER:
                return divider(c);
            case PICTURE:
                Bitmap bitmap = notes.pictures.get(block.picture);
                return bitmap == null ? null : picture(c, bitmap, block.alt);
            default:
                return null;
        }
    }

    private static View heading(Context c, NotesBlock block) {
        float sp = block.level == 1 ? 17f : block.level == 2 ? 15f : 13.5f;
        TextView title = NotesText.view(c, block.spans, sp, Studio.INK, Type.BOLD);
        Type.display(title, Type.EXTRA);
        return spaced(title, block.level == 1 ? 8 : 6, 4);
    }

    private static View bullet(Context c, NotesBlock block) {
        LinearLayout row = new LinearLayout(c);
        row.setOrientation(LinearLayout.HORIZONTAL);
        TextView dot = new TextView(c);
        dot.setText("•");
        dot.setTextSize(13f);
        dot.setTextColor(Studio.INK_FAINT);
        dot.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        row.addView(dot, new LinearLayout.LayoutParams(SheetKit.dp(c, 14),
                ViewGroup.LayoutParams.WRAP_CONTENT));
        row.addView(NotesText.view(c, block.spans, 13f, Studio.INK_DIM, Type.REGULAR),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        return spaced(row, 2, 2);
    }

    private static View divider(Context c) {
        View line = new View(c);
        line.setBackgroundColor(Studio.LINE);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, SheetKit.dp(c, 1)));
        lp.setMargins(0, SheetKit.dp(c, 9), 0, SheetKit.dp(c, 5));
        line.setLayoutParams(lp);
        return line;
    }

    private static View picture(Context c, Bitmap bitmap, String alt) {
        ImageView image = new ImageView(c);
        image.setImageBitmap(bitmap);
        image.setAdjustViewBounds(true);
        image.setScaleType(ImageView.ScaleType.FIT_CENTER);
        if (alt != null && !alt.isEmpty()) image.setContentDescription(alt);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, SheetKit.dp(c, 6), 0, SheetKit.dp(c, 6));
        image.setLayoutParams(lp);
        return image;
    }

    private static View spaced(View view, int topDp, int bottomDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, SheetKit.dp(view.getContext(), topDp), 0, SheetKit.dp(view.getContext(), bottomDp));
        view.setLayoutParams(lp);
        return view;
    }
}
