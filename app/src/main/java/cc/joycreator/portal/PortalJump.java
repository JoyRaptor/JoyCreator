package cc.joycreator.portal;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.PathInterpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.R;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * Under the computer's name on the live screen: the names of his other devices. A tap goes to that one's screen. One that is
 * away stays in the list, quiet, and says so.
 */
final class PortalJump extends ScrollView {

    /** One he could be looking at instead. */
    static final class Other {
        final String id, name, state;
        final boolean phone;
        final int[] colours;

        Other(String id, String name, String state, boolean phone, int[] colours) {
            this.id = id;
            this.name = name;
            this.state = state;
            this.phone = phone;
            this.colours = colours;
        }

        boolean here() {
            return "online".equals(state);
        }
    }

    interface Go {
        void to(Other other);
    }

    private final LinearLayout rows;
    private final Go go;

    PortalJump(Context c, Go go) {
        super(c);
        this.go = go;
        GradientDrawable ground = new GradientDrawable();
        ground.setColor(0xFF171322);                // the same as the More list's, on the other side
        ground.setCornerRadius(PortalSkin.dp(c, 24));
        setBackground(ground);
        setClipToOutline(true);
        setVerticalScrollBarEnabled(false);
        rows = new LinearLayout(c);
        rows.setOrientation(LinearLayout.VERTICAL);
        int air = PortalSkin.dp(c, 6);
        rows.setPadding(0, air, 0, air);
        rows.setMinimumWidth(PortalSkin.dp(c, 180));
        addView(rows, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    /** His own devices but this one: those that are here first, else in the order they are always told in. */
    static List<Other> others(@Nullable JSONArray devices, String now) {
        List<Other> here = new ArrayList<>(), away = new ArrayList<>();
        for (int i = 0; devices != null && i < devices.length(); i++) {
            JSONObject d = devices.optJSONObject(i);
            if (d == null || !d.optBoolean("mine") || now.equals(d.optString("id")) || d.optString("name").isEmpty()) continue;
            Other o = new Other(d.optString("id"), d.optString("name"), d.optString("state"), "phone".equals(d.optString("kind")), colours(d));
            (o.here() ? here : away).add(o);
        }
        here.addAll(away);
        return here;
    }

    /** A device's own colours, or none. */
    static int[] colours(JSONObject device) {
        JSONObject colour = device.optJSONObject("color");
        JSONArray stops = colour == null ? null : colour.optJSONArray("stops");
        List<Integer> all = new ArrayList<>();
        for (int k = 0; stops != null && k < stops.length(); k++) {
            try {
                all.add(Color.parseColor(stops.optString(k)));
            } catch (IllegalArgumentException e) {
                // left out: the others still make its colour
            }
        }
        int[] own = new int[all.size()];
        for (int k = 0; k < own.length; k++) own[k] = all.get(k);
        return own;
    }

    void show(List<Other> others) {
        Context c = getContext();
        rows.removeAllViews();
        for (Other o : others) {
            LinearLayout row = new LinearLayout(c);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setMinimumHeight(PortalSkin.dp(c, 52));
            row.setPadding(PortalSkin.dp(c, 18), 0, PortalSkin.dp(c, 20), 0);
            row.addView(new Sign(c, o), new LinearLayout.LayoutParams(PortalSkin.dp(c, 26), PortalSkin.dp(c, 26)));
            TextView name = line(c, 15);
            name.setTypeface(PortalSkin.archivo(c));
            name.setText(o.name);
            name.setTextColor(!o.here() ? PortalSkin.FAINT : o.colours.length == 0 ? PortalSkin.INK : o.colours[o.colours.length / 2]);
            name.setPadding(PortalSkin.dp(c, 14), 0, 0, 0);
            row.addView(name, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            if (o.here()) {
                row.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), null, new android.graphics.drawable.ColorDrawable(-1)));
                row.setFocusable(true);
                row.setOnClickListener(v -> go.to(o));
                androidx.appcompat.widget.TooltipCompat.setTooltipText(row, o.name);
            } else {
                TextView why = line(c, 13);
                why.setTypeface(PortalSkin.plex(c));
                why.setText("asleep".equals(o.state) ? R.string.portal_jump_asleep : R.string.portal_jump_away);
                why.setTextColor(PortalSkin.FAINT);
                why.setPadding(PortalSkin.dp(c, 18), 0, 0, 0);
                row.addView(why);
            }
            rows.addView(row, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
    }

    /** They come down from under the name, one a moment after the other. */
    void drop() {
        drop(false);
    }

    /** @param up the name is under them: they rise from it, the nearest first */
    void drop(boolean up) {
        PathInterpolator soft = new PathInterpolator(.2f, .8f, .2f, 1);
        setPivotX(0);
        setPivotY(0);
        setAlpha(0);
        setScaleY(up ? 1 : .9f);
        animate().alpha(1).scaleY(1).setDuration(180).setInterpolator(soft);
        for (int i = 0; i < rows.getChildCount(); i++) {
            View row = rows.getChildAt(i);
            row.setAlpha(0);
            row.setTranslationY((up ? 1 : -1) * PortalSkin.dp(getContext(), 14));
            row.animate().alpha(1).translationY(0).setStartDelay(40L * (up ? rows.getChildCount() - 1 - i : i)).setDuration(220).setInterpolator(soft);
        }
    }

    private static TextView line(Context c, int size) {
        TextView v = new TextView(c);
        v.setSingleLine(true);
        v.setEllipsize(TextUtils.TruncateAt.END);
        v.setMaxWidth(PortalSkin.dp(c, 200));
        v.setTextSize(size);
        return v;
    }

    /** What it is, in its own colours; only its outline while it is away. */
    private static final class Sign extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF at = new RectF();
        private final Other other;

        Sign(Context c, Other other) {
            super(c);
            this.other = other;
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        @Override protected void onDraw(@NonNull Canvas c) {
            float u = getWidth() / 26f;
            if (other.here() && other.colours.length > 1) {
                paint.setColor(0xFF000000);
                paint.setShader(new LinearGradient(3 * u, 4 * u, 23 * u, 22 * u, other.colours, null, Shader.TileMode.CLAMP));
            } else {
                paint.setShader(null);
                paint.setColor(!other.here() ? PortalSkin.FAINT : other.colours.length == 1 ? other.colours[0] : PortalSkin.INK);
            }
            paint.setStyle(other.here() ? Paint.Style.FILL_AND_STROKE : Paint.Style.STROKE);
            paint.setStrokeWidth(1.7f * u);
            if (other.phone) at.set(8 * u, 3.500f * u, 18 * u, 22.500f * u);
            else at.set(3 * u, 5 * u, 23 * u, 17.500f * u);
            c.drawRoundRect(at, 2.600f * u, 2.600f * u, paint);
            if (other.phone) return;
            paint.setStrokeCap(Paint.Cap.ROUND);
            c.drawLine(9.500f * u, 21.800f * u, 16.500f * u, 21.800f * u, paint);
        }
    }
}
