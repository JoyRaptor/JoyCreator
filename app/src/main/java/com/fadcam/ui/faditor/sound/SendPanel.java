package com.fadcam.ui.faditor.sound;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.drawable.GradientDrawable;
import android.text.format.Formatter;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.widget.NestedScrollView;

import com.fadcam.R;
import com.fadcam.ui.faditor.SheetKit;
import com.fadcam.ui.faditor.Studio;
import com.fadcam.ui.faditor.export.SoundFile;
import com.fadcam.ui.type.Type;

/**
 * Send just the sound (W1-P014, pick H2): the file, the loudness, Send. Under each choice one plain line, with what it
 * really is and about how big this one gets. The last choice is remembered.
 */
@SuppressLint("ViewConstructor")
final class SendPanel extends LinearLayout {

    interface Actions {
        void send(@NonNull SoundFile file);
        void close();
    }

    private static final String LAST = "send_sound_as";

    private final SharedPreferences prefs;
    private final LinearLayout[] kinds = new LinearLayout[3], louds = new LinearLayout[2];
    private final TextView[] sizes = new TextView[3];
    private int kind;
    private boolean podcast;

    SendPanel(@NonNull Context c, @NonNull Actions a) {
        super(c);
        prefs = c.getApplicationContext().getSharedPreferences("studio_sound", Context.MODE_PRIVATE);
        SoundFile last = SoundFile.of(prefs.getString(LAST, null));
        kind = last == null ? 0 : last.kind.ordinal();
        podcast = last != null && last.podcast;
        setOrientation(VERTICAL);
        int side = SheetKit.dp(c, 12);
        setPadding(side, SheetKit.dp(c, 4), side, SheetKit.dp(c, 10));

        LinearLayout top = new LinearLayout(c);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = text(R.string.sound_send_title, 15, Studio.INK);
        Type.display(title, Type.BOLD);
        top.addView(title, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        top.addView(SheetKit.closeButton(c, a::close));
        addView(top);

        LinearLayout all = new LinearLayout(c);
        all.setOrientation(VERTICAL);
        String kbps = c.getString(R.string.sound_send_kbps, SoundFile.KBPS);
        kinds[0] = row(all, "M4A", R.string.sound_send_m4a, kbps, () -> { kind = 0; look(); });
        kinds[1] = row(all, "MP3", R.string.sound_send_mp3, kbps, () -> { kind = 1; look(); });
        kinds[2] = row(all, "WAV", R.string.sound_send_wav, c.getString(R.string.sound_send_lossless), () -> { kind = 2; look(); });
        for (int i = 0; i < 3; i++) sizes[i] = kinds[i].findViewWithTag("name");
        TextView how = text(R.string.sound_send_loudness, 12, Studio.INK_DIM);
        how.setPadding(SheetKit.dp(c, 12), SheetKit.dp(c, 8), 0, SheetKit.dp(c, 2));
        all.addView(how);
        louds[0] = row(all, c.getString(R.string.sound_send_as_is), R.string.sound_send_as_is_sub, "", () -> { podcast = false; look(); });
        louds[1] = row(all, c.getString(R.string.sound_send_podcast), R.string.sound_send_podcast_sub,
                c.getString(R.string.sound_send_lufs, String.valueOf(SoundFile.PODCAST_LUFS).replace('-', '\u2212')), () -> { podcast = true; look(); });
        NestedScrollView s = new NestedScrollView(c) {   // held sideways the phone has no room for all of it
            @Override protected void onMeasure(int w, int h) {
                int most = Math.round(getResources().getDisplayMetrics().heightPixels * 0.62f);
                super.onMeasure(w, MeasureSpec.makeMeasureSpec(most, MeasureSpec.AT_MOST));
            }
        };
        s.addView(all);
        addView(s, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView go = SheetKit.pillButton(c, c.getString(R.string.sound_send), true, v -> {
            SoundFile f = new SoundFile(SoundFile.Kind.values()[kind], podcast);
            prefs.edit().putString(LAST, f.id()).apply();
            a.send(f);
        });
        LayoutParams lp = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, SheetKit.dp(c, 46));
        lp.topMargin = SheetKit.dp(c, 8);
        addView(go, lp);
        look();
    }

    @NonNull
    private TextView text(int what, float size, int colour) {
        TextView t = new TextView(getContext());
        t.setText(what);
        t.setTextSize(size);
        t.setTextColor(colour);
        return t;
    }

    /** One choice: its name and size, its line, and the real number at the end. */
    @NonNull
    private LinearLayout row(@NonNull LinearLayout in, @NonNull String name, int line, @NonNull String number, @NonNull Runnable pick) {
        Context c = getContext();
        LinearLayout r = new LinearLayout(c);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setMinimumHeight(SheetKit.dp(c, 50));
        r.setPadding(SheetKit.dp(c, 12), SheetKit.dp(c, 6), SheetKit.dp(c, 12), SheetKit.dp(c, 6));
        LinearLayout two = new LinearLayout(c);
        two.setOrientation(VERTICAL);
        TextView n = text(line, 14, Studio.INK);
        n.setText(name);
        n.setTag("name");
        Type.body(n, Type.SEMIBOLD);
        TextView l = text(line, 12, Studio.INK_DIM);
        l.setTag("line");
        two.addView(n);
        two.addView(l);
        r.addView(two, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView e = text(line, 12, Studio.INK_DIM);
        e.setText(number);
        e.setTag("number");
        e.setPadding(SheetKit.dp(c, 10), 0, 0, 0);
        e.setFontFeatureSettings("tnum");
        r.addView(e);
        r.setOnClickListener(v -> pick.run());
        androidx.core.view.ViewCompat.setTooltipText(r, name);
        SheetKit.press(r);
        LayoutParams lp = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = SheetKit.dp(c, 3);
        in.addView(r, lp);
        return r;
    }

    private void look() {
        for (int i = 0; i < kinds.length; i++) light(kinds[i], i == kind);
        light(louds[0], !podcast);
        light(louds[1], podcast);
    }

    /** The chosen one is filled, as everywhere in the Studio. */
    private static void light(@NonNull LinearLayout r, boolean on) {
        r.setSelected(on);
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(SheetKit.dp(r.getContext(), 14));
        g.setColor(on ? Studio.ARMED : Studio.RAISED);
        r.setBackground(g);
        ((TextView) r.findViewWithTag("name")).setTextColor(on ? Studio.ON_GO : Studio.INK);
        for (String t : new String[]{"line", "number"}) ((TextView) r.findViewWithTag(t)).setTextColor(on ? Studio.alpha(Studio.ON_GO, 0xCC) : Studio.INK_DIM);
    }

    /** @param ms how long the project is */
    void show(long ms) {
        SoundFile.Kind[] k = SoundFile.Kind.values();
        for (int i = 0; i < 3; i++) {
            String name = k[i].name() + "  \u00B7  " + getContext().getString(k[i] == SoundFile.Kind.M4A ? R.string.sound_send_up_to : R.string.sound_send_about, Formatter.formatShortFileSize(getContext(), SoundFile.bytes(k[i], ms)));
            sizes[i].setText(name);
            SheetKit.label(kinds[i], name);
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override public boolean onTouchEvent(MotionEvent e) { return true; }
}
