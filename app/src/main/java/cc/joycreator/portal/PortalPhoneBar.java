package cc.joycreator.portal;

import android.content.Context;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;

import com.fadcam.R;

/**
 * Below the live screen of another phone: Back, Home and Recent, and at the end, where the omnibar has its Enter, the keyboard.
 * The omnibar's own keys, straight on the wall. Upright a row, on its side a column at the right; never over the picture.
 */
final class PortalPhoneBar extends LinearLayout {
    /** How tall the row is and how wide the column. */
    static final int TALL = 56, WIDE = 88;
    private static final int KEY = 46;

    private final PortalOmnibar.Cap[] keys;
    private final FrameLayout end;
    private final PortalKeySign type;
    private final View away;
    private final PortalGlow glow = new PortalGlow(this);

    PortalPhoneBar(Context c, Runnable back, Runnable home, Runnable recent, Runnable write) {
        super(c);
        keys = new PortalOmnibar.Cap[]{key(PortalOmnibar.Cap.BACK, R.string.portal_live_back, back),
                key(PortalOmnibar.Cap.HOME, R.string.portal_far_home, home),
                key(PortalOmnibar.Cap.RECENT, R.string.portal_far_recent, recent)};
        PortalInk ink = new PortalInk();                 // nothing but the wall is behind it
        end = new FrameLayout(c);
        type = new PortalKeySign(c, ink);
        type.live(false);                                // here one writes in a box, and Enter sends it
        type.setContentDescription(c.getString(R.string.portal_omni_write));
        away = new PortalOmnibar.Away(c, ink);
        away.setContentDescription(c.getString(R.string.portal_omni_unwrite));
        for (View v : new View[]{type, away}) {
            v.setOnClickListener(x -> {
                x.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                glow.flash(end);
                write.run();
            });
            end.addView(v, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        }
        addView(end);
        writing(false);
        lying(false);
    }

    private PortalOmnibar.Cap key(String sign, int words, Runnable act) {
        PortalOmnibar.Cap k = new PortalOmnibar.Cap(getContext());
        String said = getContext().getString(words);
        k.set(new PortalKeys.Key(PortalKeys.Do.KEY, sign, said, ""), null);
        k.setContentDescription(said);
        k.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
            glow.flash(v);
            act.run();
        });
        addView(k);
        return k;
    }

    /** Whether the keyboard is out: then the same place puts it away. */
    void writing(boolean on) {
        type.setVisibility(on ? INVISIBLE : VISIBLE);
        away.setVisibility(on ? VISIBLE : INVISIBLE);
    }

    void lying(boolean on) {
        setOrientation(on ? VERTICAL : HORIZONTAL);
        setGravity(on ? Gravity.CENTER : Gravity.CENTER_VERTICAL);
        int side = PortalSkin.dp(getContext(), 8), tall = PortalSkin.dp(getContext(), KEY);
        setPadding(side, on ? side : 0, side, on ? side : PortalSkin.dp(getContext(), 8));
        for (int i = 0; i < keys.length; i++) {
            LayoutParams p = new LayoutParams(on ? ViewGroup.LayoutParams.MATCH_PARENT : 0, tall, on ? 0 : 1);
            if (i > 0) p.setMargins(on ? 0 : PortalSkin.dp(getContext(), 5), on ? side : 0, 0, 0);
            keys[i].setLayoutParams(p);
        }
        // On its own, as Enter is, and as wide.
        LayoutParams p = new LayoutParams(on ? ViewGroup.LayoutParams.MATCH_PARENT : PortalSkin.dp(getContext(), 56), tall);
        p.setMargins(on ? 0 : PortalSkin.dp(getContext(), 12), on ? PortalSkin.dp(getContext(), 16) : 0, 0, 0);
        end.setLayoutParams(p);
    }

    void light(String style) {
        glow.style(style);
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        glow.attached();
    }

    @Override protected void onDetachedFromWindow() {
        glow.detached();
        super.onDetachedFromWindow();
    }

    @Override public boolean dispatchTouchEvent(MotionEvent e) {
        glow.touch(e, keys);
        return super.dispatchTouchEvent(e);
    }
}
