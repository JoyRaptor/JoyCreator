package cc.joycreator.portal;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;

/**
 * The typing page with the omnibar: the name above, the trackpad, the omnibar right over the keyboard. On its side the
 * trackpad stands beside the omnibar, from top to bottom. What there is no room for goes, the omnibar never.
 */
final class PortalTypeRoom extends ViewGroup {
    private final View top, pad, bar;
    private final boolean right;

    /** @param right the omnibar is on the right when the phone lies on its side */
    PortalTypeRoom(Context c, View top, View pad, View bar, boolean right) {
        super(c);
        this.top = top;
        this.pad = pad;
        this.bar = bar;
        this.right = right;
        addView(pad);
        addView(bar, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));     // never in a corner, so no arrow to put it away
        addView(top);
    }

    private int dp(int n) {
        return PortalSkin.dp(getContext(), n);
    }

    private static int exactly(int n) {
        return MeasureSpec.makeMeasureSpec(Math.max(0, n), MeasureSpec.EXACTLY);
    }

    /** By how the device is held, not by the room that is left: the keyboard must not throw everything about. */
    private boolean lying(int w, int h) {
        android.content.res.Configuration held = getResources().getConfiguration();
        return w >= dp(560) && held.screenWidthDp > held.screenHeightDp;
    }

    private int barWide(int w, int h) {
        return lying(w, h) ? Math.min(dp(420), w * 58 / 100) : w;
    }

    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        int w = MeasureSpec.getSize(widthSpec), h = MeasureSpec.getSize(heightSpec), bw = barWide(w, h), edge = dp(12);
        setMeasuredDimension(w, h);
        bar.measure(exactly(bw), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
        top.measure(exactly(bw), exactly(dp(48)));
        if (lying(w, h)) pad.measure(exactly(w - bw - 2 * edge), exactly(h - 2 * edge));
        else pad.measure(exactly(w - 2 * edge), exactly(h - bar.getMeasuredHeight() - roof(h) - dp(4)));
        top.setVisibility(roof(h) > 0 ? VISIBLE : INVISIBLE);
        pad.setVisibility(pad.getMeasuredHeight() >= dp(64) ? VISIBLE : INVISIBLE);
    }

    /** The name's line, or nothing where the keyboard leaves only room for the omnibar. */
    private int roof(int h) {
        return h >= bar.getMeasuredHeight() + dp(48) ? dp(48) : 0;
    }

    @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
        int w = r - l, h = b - t, bw = bar.getMeasuredWidth(), edge = dp(12), x = lying(w, h) && right ? w - bw : 0;
        bar.layout(x, h - bar.getMeasuredHeight(), x + bw, h);
        top.layout(x, 0, x + bw, dp(48));
        int px = lying(w, h) ? right ? edge : bw + edge : edge, py = lying(w, h) ? edge : roof(h) + dp(4);
        pad.layout(px, py, px + pad.getMeasuredWidth(), py + pad.getMeasuredHeight());
    }
}
