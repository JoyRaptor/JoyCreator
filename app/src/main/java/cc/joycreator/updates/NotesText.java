package cc.joycreator.updates;

import android.content.Context;
import android.graphics.Typeface;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextPaint;
import android.text.method.LinkMovementMethod;
import android.text.style.ClickableSpan;
import android.text.style.MetricAffectingSpan;
import android.util.TypedValue;
import android.view.View;
import android.widget.TextView;

import androidx.annotation.NonNull;

import com.fadcam.ui.faditor.Studio;
import com.fadcam.ui.type.Type;

import java.util.List;

/** One line of notes as a TextView: bold runs in the real bold face, links that open the browser. */
final class NotesText {

    private NotesText() { }

    @NonNull
    static TextView view(@NonNull Context c, @NonNull List<NotesSpan> spans, float sp, int colour, int weight) {
        TextView view = new TextView(c);
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        view.setTextColor(colour);
        view.setLinkTextColor(Studio.ARMED);
        view.setLineSpacing(0, 1.2f);
        Type.body(view, weight);

        SpannableStringBuilder text = new SpannableStringBuilder();
        boolean linked = false;
        for (NotesSpan span : spans) {
            int start = text.length();
            text.append(span.text);
            if (span.bold) {
                mark(text, new Face(Type.body(c, Type.BOLD)), start);
            }
            if (span.url != null) {
                mark(text, new Link(span.url), start);
                linked = true;
            }
        }
        view.setText(text);
        if (linked) view.setMovementMethod(LinkMovementMethod.getInstance());
        return view;
    }

    private static void mark(SpannableStringBuilder text, Object style, int start) {
        text.setSpan(style, start, text.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
    }

    private static final class Link extends ClickableSpan {
        private final String url;

        Link(String url) {
            this.url = url;
        }

        @Override
        public void onClick(@NonNull View widget) {
            LinkOpener.open(widget.getContext(), url);
        }
    }

    private static final class Face extends MetricAffectingSpan {
        private final Typeface face;

        Face(Typeface face) {
            this.face = face;
        }

        @Override
        public void updateDrawState(TextPaint paint) {
            paint.setTypeface(face);
        }

        @Override
        public void updateMeasureState(@NonNull TextPaint paint) {
            paint.setTypeface(face);
        }
    }
}
