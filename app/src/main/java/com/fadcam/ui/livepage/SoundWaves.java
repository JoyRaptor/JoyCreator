package com.fadcam.ui.livepage;

import android.app.Activity;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.Constants;
import com.fadcam.R;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.ui.faditor.SheetKit;
import com.fadcam.ui.faditor.Studio;
import com.fadcam.ui.faditor.model.WaveformData;
import com.fadcam.ui.faditor.model.WaveformStyle;
import com.fadcam.ui.faditor.waveform.WaveformStyleRenderer;
import com.fadcam.ui.type.Type;
import com.fadcam.vislab.room.LookTiles;
import com.fadcam.vislab.studio.RecorderLook;
import com.fadcam.visualizer.LiveVisualizer;
import com.google.android.material.bottomsheet.BottomSheetDialog;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** The sound drawn along the foot of a screen recording: none, one of the wave styles, or a VisLab look. */
final class SoundWaves {

    /** A moment in the sample sound that is neither silent nor at its loudest. */
    private static final long MOMENT_MS = 3000L;

    private final Context c;
    private final SharedPreferencesManager prefs;
    private final Runnable changed;
    private final List<WaveformStyle> styles;
    private final Map<String, Bitmap> drawn = new HashMap<>();
    private final WaveformStyleRenderer renderer = new WaveformStyleRenderer();
    private final WaveformData sound = LiveVisualizer.sampleWaveformData();
    private int scrolled;

    SoundWaves(@NonNull Context c, @NonNull SharedPreferencesManager prefs, @NonNull Runnable changed) {
        this.c = c;
        this.prefs = prefs;
        this.changed = changed;
        styles = LiveVisualizer.loadLiveEligibleBuiltins(c);
    }

    private boolean on() {
        return prefs.sharedPreferences.getBoolean(Constants.PREF_FADREC_LIVE_VIZ, false);
    }

    @Nullable private String id() {
        return prefs.sharedPreferences.getString(Constants.PREF_FADREC_LIVE_VIZ_STYLE, null);
    }

    /** The one the recorder would draw, as {@link LiveVisualizer#resolveArmedStyle} finds it; null for none and for a VisLab look. */
    @Nullable private WaveformStyle style() {
        if (!on() || styles.isEmpty() || RecorderLook.lookIdOf(id()) != null) return null;
        for (WaveformStyle s : styles) if (s.id != null && s.id.equals(id())) return s;
        return styles.get(0);
    }

    private static String name(WaveformStyle s) {
        return s.displayName != null ? s.displayName : String.valueOf(s.id);
    }

    @NonNull CharSequence now() {
        if (!on()) return c.getString(R.string.setting_off);
        WaveformStyle s = style();
        return s != null ? name(s) : c.getString(R.string.screen_page_waves_look);
    }

    /** What is drawn on the page's own picture of the film; null for nothing that can be drawn there. */
    @Nullable Bitmap picture() {
        WaveformStyle s = style();
        return s == null ? null : draw(s);
    }

    private Bitmap draw(WaveformStyle s) {
        return drawn.computeIfAbsent(name(s), k ->
                renderer.render(sound, s, 540, 140, MOMENT_MS, c.getResources().getDisplayMetrics().density));
    }

    private void set(boolean on, @Nullable String id) {
        prefs.sharedPreferences.edit().putBoolean(Constants.PREF_FADREC_LIVE_VIZ, on)
                .putString(Constants.PREF_FADREC_LIVE_VIZ_STYLE, id != null ? id : id()).apply();
        changed.run();
    }

    void fill(LivePage.Body b) {
        HorizontalScrollView along = new HorizontalScrollView(c);
        along.setHorizontalScrollBarEnabled(false);
        LinearLayout cards = new LinearLayout(c);
        WaveformStyle chosen = style();
        boolean look = on() && chosen == null;
        cards.addView(card(c.getString(R.string.screen_page_waves_none), null, !on(), () -> set(false, null)));
        for (WaveformStyle s : styles) cards.addView(card(name(s), draw(s), s == chosen, () -> set(true, s.id)));
        along.addView(cards);
        along.post(() -> along.scrollTo(scrolled, 0));      // the page draws its cards again at every choice
        along.setOnScrollChangeListener((v, x, y, ox, oy) -> scrolled = x);
        b.put(along);
        LinearLayout more = new LinearLayout(c);
        more.addView(SheetKit.pillButton(c, c.getString(R.string.screen_page_waves_looks), look, v -> looks()));
        b.put(more);
        b.say(c.getString(look ? R.string.screen_page_waves_look_hint : R.string.screen_page_waves_hint));
    }

    private LinearLayout card(String name, @Nullable Bitmap picture, boolean on, Runnable pick) {
        LinearLayout card = new LinearLayout(c);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER);
        int in = SheetKit.dp(c, 6);
        card.setPadding(in, in, in, in);
        GradientDrawable back = new GradientDrawable();
        back.setColor(on ? Studio.ARMED : Studio.RAISED);
        back.setCornerRadius(SheetKit.dp(c, 12));
        card.setBackground(back);
        ImageView film = new ImageView(c);
        GradientDrawable black = new GradientDrawable();
        black.setColor(Studio.GROUND);
        black.setCornerRadius(SheetKit.dp(c, 8));
        film.setBackground(black);
        film.setScaleType(ImageView.ScaleType.FIT_XY);
        film.setImageBitmap(picture);
        card.addView(film, new LinearLayout.LayoutParams(SheetKit.dp(c, 118), SheetKit.dp(c, 38)));
        TextView t = new TextView(c);
        t.setText(name);
        t.setTextSize(12f);
        t.setSingleLine(true);
        t.setTextColor(on ? Studio.ON_GO : Studio.INK_DIM);
        Type.body(t, on ? Type.BOLD : Type.MEDIUM);
        t.setPadding(0, SheetKit.dp(c, 4), 0, 0);
        card.addView(t);
        card.setSelected(on);
        card.setFocusable(true);
        SheetKit.label(card, name);
        SheetKit.press(card);
        card.setOnClickListener(v -> pick.run());
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, -2);
        p.setMarginEnd(SheetKit.dp(c, 8));
        card.setLayoutParams(p);
        return card;
    }

    /** VisLab's looks, the person's own among them. */
    private void looks() {
        if (!(c instanceof Activity) || ((Activity) c).isFinishing()) return;
        BottomSheetDialog d = new BottomSheetDialog(c);
        SheetKit.install(d, null);
        LinearLayout list = new LinearLayout(c);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(SheetKit.dp(c, 16), 0, SheetKit.dp(c, 16), SheetKit.dp(c, 16));
        LinearLayout all = new LinearLayout(c);
        all.setOrientation(LinearLayout.VERTICAL);
        all.addView(SheetKit.header(c, c.getString(R.string.screen_page_waves_looks), null)
                .addTrailing(SheetKit.closeButton(c, d::dismiss)).view);
        ScrollView down = new ScrollView(c);
        down.addView(list);
        all.addView(down);
        d.setContentView(SheetKit.fitNavBar(all));
        d.show();
        LookTiles.fill(list, on() ? RecorderLook.lookIdOf(id()) : null, id -> {
            set(true, RecorderLook.PREFIX + id);
            d.dismiss();
        });
    }
}
