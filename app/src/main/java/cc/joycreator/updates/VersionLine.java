package cc.joycreator.updates;

import android.content.Context;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.util.TypedValue;
import android.widget.TextView;

import androidx.annotation.NonNull;

import com.fadcam.R;
import com.fadcam.ui.faditor.Studio;
import com.fadcam.ui.type.Type;

/** "v4.0.0 -> v4.1.0": the old version faded, the new one in the go colour. */
final class VersionLine {

    private VersionLine() { }

    @NonNull
    static TextView view(@NonNull Context c, @NonNull String running, @NonNull String next) {
        String line = c.getString(R.string.legacyv2_update_versions, running, next);
        SpannableString text = new SpannableString(line);
        colour(text, line.indexOf("v" + running), running.length() + 1, Studio.INK_FAINT);
        colour(text, line.lastIndexOf("v" + next), next.length() + 1, Studio.GO);

        TextView view = new TextView(c);
        view.setText(text);
        view.setTextColor(Studio.INK_DIM);
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        Type.mono(view, Type.MEDIUM);
        view.setContentDescription(c.getString(R.string.legacyv2_update_versions_desc, running, next));
        return view;
    }

    private static void colour(SpannableString text, int start, int length, int colour) {
        if (start < 0) return;
        text.setSpan(new ForegroundColorSpan(colour), start, start + length,
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
    }
}
