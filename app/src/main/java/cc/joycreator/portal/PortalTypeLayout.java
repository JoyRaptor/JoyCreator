package cc.joycreator.portal;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;

/**
 * Lays the typing screen out for the space that is left, keyboard and all, without ever moving a view to another
 * parent (that would drop the keyboard). Tall: title, touchpad, hidden switch, keys, box, Send. Wide and short:
 * touchpad on the left, the rest on the right. Very short: the box over one row of keys. Shorter still (a phone on
 * its side with the keyboard up): the box, backspace, Enter and Send side by side, and nothing else.
 */
final class PortalTypeLayout extends ViewGroup {

    private final View title, state, pad, box, secret, enter, send;
    private final View[] keys;
    private final int gap;

    PortalTypeLayout(Context c, View title, View state, View pad, View box, View[] keys, View secret,
            View enter, View send) {
        super(c);
        this.title = title;
        this.state = state;
        this.pad = pad;
        this.box = box;
        this.keys = keys;
        this.secret = secret;
        this.enter = enter;
        this.send = send;
        gap = PortalSkin.dp(c, 8);
        for (View v : new View[]{title, state, pad, box}) addView(v);
        for (View v : keys) addView(v);
        for (View v : new View[]{secret, enter, send}) addView(v);
        setClipToPadding(false);
    }

    private int dp(int n) {
        return PortalSkin.dp(getContext(), n);
    }

    /** The height a view wants at this width, at least 48 dp. */
    private int tall(View v, int width) {
        v.measure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
        return Math.max(v.getMeasuredHeight(), dp(48));
    }

    private int words(View v, int width) {
        v.measure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
        return v.getMeasuredHeight();
    }

    private static void put(View v, int x, int y, int w, int h) {
        v.setVisibility(VISIBLE);
        v.measure(MeasureSpec.makeMeasureSpec(Math.max(0, w), MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(Math.max(0, h), MeasureSpec.EXACTLY));
        v.layout(x, y, x + w, y + h);
    }

    /** Views side by side, each a share of the width. */
    private void row(View[] views, float[] share, int x, int y, int w, int h) {
        float all = 0;
        for (float s : share) all += s;
        int free = w - gap * (views.length - 1);
        float at = x;
        for (int i = 0; i < views.length; i++) {
            float wide = free * share[i] / all;
            put(views[i], Math.round(at), y, Math.round(wide), h);
            at += wide + gap;
        }
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        setMeasuredDimension(MeasureSpec.getSize(widthSpec), MeasureSpec.getSize(heightSpec));
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        int x = getPaddingLeft(), y = getPaddingTop();
        int w = r - l - x - getPaddingRight(), h = b - t - y - getPaddingBottom();
        int bottom = y + h;
        boolean wide = w >= dp(500) && w > h;
        boolean squat = h < dp(230);

        if (h < dp(48 + 48) + gap) {
            // No room to stack anything: what is typed must stay in sight.
            for (View v : new View[]{title, state, pad, secret}) v.setVisibility(GONE);
            for (int i = 0; i < keys.length - 1; i++) keys[i].setVisibility(GONE);
            row(new View[]{box, keys[keys.length - 1], enter, send}, new float[]{5, 1, 1.4f, 1.4f}, x, y, w, h);
            return;
        }
        state.setVisibility(VISIBLE);
        if (squat) {
            title.setVisibility(GONE);
        } else {
            int th = words(title, w);
            put(title, x, y, w, th);
            y += th;
        }
        int sh = words(state, w);
        if (squat && h < sh + gap + dp(48 + 48) + gap) {
            state.setVisibility(GONE);
        } else {
            put(state, x, y, w, sh);
            y += sh + gap;
        }

        View[] actions = {secret, enter, send};
        if (squat && wide) {
            // One row of everything under the box.
            View[] all = new View[keys.length + 3];
            float[] share = new float[all.length];
            for (int i = 0; i < all.length; i++) {
                all[i] = i < keys.length ? keys[i] : actions[i - keys.length];
                share[i] = i < keys.length ? 1 : 1.6f;
            }
            int rh = dp(48);
            row(all, share, x, bottom - rh, w, rh);
            put(box, x, y, w, Math.max(dp(48), bottom - rh - gap - y));
            pad.setVisibility(GONE);
            return;
        }
        int bx = x, bw = w;
        if (wide) {
            int left = (w - gap) * 45 / 100;
            put(pad, x, y, left, bottom - y);
            bx = x + left + gap;
            bw = w - left - gap;
        }
        int each = (bw - 2 * gap) / 4;
        int ah = Math.max(tall(enter, each), Math.max(tall(send, each), tall(secret, each)));
        int kh = dp(48);
        row(actions, new float[]{1.3f, 1, 1.4f}, bx, bottom - ah, bw, ah);
        int under = bottom - ah - gap;
        float[] even = new float[keys.length];
        java.util.Arrays.fill(even, 1);
        if (wide) {
            row(keys, even, bx, under - kh, bw, kh);
            put(box, bx, y, bw, Math.max(dp(48), under - kh - gap - y));
            return;
        }
        // Tall: the box sits next to the keyboard, its keys just above it, the touchpad takes what is left.
        int free = under - y - kh - gap;
        int boxH = Math.max(dp(56), Math.min(dp(140), free * 35 / 100));
        int padH = free - boxH - gap;
        if (padH < dp(72)) {
            pad.setVisibility(GONE);
            boxH = Math.max(dp(48), free);
            put(box, x, under - boxH, w, boxH);
            row(keys, even, x, under - boxH - gap - kh, w, kh);
            return;
        }
        put(box, x, under - boxH, w, boxH);
        row(keys, even, x, under - boxH - gap - kh, w, kh);
        put(pad, x, y, w, padH);
    }
}
