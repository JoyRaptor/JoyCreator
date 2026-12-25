package cc.joycreator.webpage;

import com.fadcam.markdoc.DocLayout;
import com.fadcam.markdoc.DocScroll;
import com.fadcam.ui.faditor.doc.DocWindow;
import com.fadcam.ui.faditor.keyframe.Keyframe;
import com.fadcam.ui.faditor.keyframe.KeyframeTrack;
import com.fadcam.ui.faditor.model.DocObject;

/** The page glides to a sentence and marks it as it arrives: Scroll keys as a document's, and one marker key. */
public final class WebPageGlide {

    private WebPageGlide() { }

    /**
     * {@code d}'s page {@code l} arrives at sentence {@code n} at {@code localMs}. At the very start there is no time to
     * glide in, so there it sets off and arrives {@link DocObject#GLIDE_MS} later.
     */
    public static void to(DocObject d, DocLayout l, WebPageFile f, int n, long localMs) {
        WebPageText.Sentence s = f.sentence(n);
        if (s == null) return;
        long at = localMs < DocObject.GLIDE_MS / 4 ? localMs + DocObject.GLIDE_MS : localMs;
        d.placeOn(l);
        float viewH = DocWindow.viewHeight(l, d.at(DocObject.ZOOM, at), d.at(DocObject.ASPECT, at));
        d.glideTo(at, DocScroll.progress(l, viewH, WebPageMark.scrollTo(s.top(), s.bottom(), viewH, l.height)));
        unmark(d, n);                                                         // a sentence is marked once
        d.keyAt(DocObject.MARK, at, n);
    }

    public static void unmark(DocObject d, int n) {
        KeyframeTrack marks = d.keys().get(DocObject.MARK);
        if (marks != null) marks.keyframes.removeIf((Keyframe k) -> Math.round(k.value) == n);
    }
}
