package cc.joycreator.clock;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.Instrumentation;
import android.content.ComponentName;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Rect;
import android.os.Environment;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.TextView;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.fadcam.R;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;

/** The home-screen clock shows everything whole at every size, on the longest day of the year, and old ones carry on. */
@RunWith(AndroidJUnit4.class)
public class ClockFaceTest {

    private static final String[] DATES = {ClockChoices.DATE_FORMAT_DAY_MONTH_YEAR, ClockChoices.DATE_FORMAT_MONTH_DAY_YEAR, ClockChoices.DATE_FORMAT_DMY_NUMERIC,
            ClockChoices.DATE_FORMAT_MDY_NUMERIC, ClockChoices.DATE_FORMAT_FULL_DAY_NO_YEAR, ClockChoices.DATE_FORMAT_SHORT_DAY_NO_YEAR};
    private static final int[][] SIZES = {{110, 60}, {110, 110}, {140, 200}, {150, 60}, {188, 74}, {200, 60}, {250, 80}, {300, 110}, {360, 82}, {400, 240}, {560, 70}};

    private final Instrumentation ins = InstrumentationRegistry.getInstrumentation();
    private final Context app = ins.getTargetContext();
    private final SharedPreferences saved = app.getSharedPreferences("widget_clock_prefs", Context.MODE_PRIVATE);
    private Map<String, ?> before;

    @Before public void keep() { before = new HashMap<>(saved.getAll()); }

    @After public void back() {
        SharedPreferences.Editor e = saved.edit().clear();
        for (Map.Entry<String, ?> x : before.entrySet()) {
            if (x.getValue() instanceof Boolean) e.putBoolean(x.getKey(), (Boolean) x.getValue()); else e.putString(x.getKey(), (String) x.getValue());
        }
        e.commit();
    }

    private View at(Context c, int w, int h) {
        float d = c.getResources().getDisplayMetrics().density;
        FrameLayout home = new FrameLayout(c);
        View v = ClockFace.look(c, w, h).apply(c, home);
        home.addView(v, new FrameLayout.LayoutParams(-1, -1));
        TextView date = v.findViewById(R.id.clock_date);
        if (date.getVisibility() == View.VISIBLE) date.setText(ClockFace.longest(new ClockChoices(c).getDateFormat()));
        TextView time = v.findViewById(R.id.clock_time), half = v.findViewById(R.id.clock_ampm);
        time.setText("00:00");
        half.setText("PM");
        home.measure(View.MeasureSpec.makeMeasureSpec(Math.round(w * d), View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(Math.round(h * d), View.MeasureSpec.EXACTLY));
        home.layout(0, 0, home.getMeasuredWidth(), home.getMeasuredHeight());
        return home;
    }

    private static Rect place(View home, int id) {
        View v = home.findViewById(id);
        if (v.getVisibility() != View.VISIBLE) return new Rect();
        Rect r = new Rect(0, 0, v.getWidth(), v.getHeight());
        ((ViewGroup) home).offsetDescendantRectToMyCoords(v, r);
        return r;
    }

    private static String whole(View home) {
        Rect all = new Rect(0, 0, home.getWidth(), home.getHeight());
        for (int id : new int[]{R.id.clock_time, R.id.clock_ampm, R.id.clock_date, R.id.clock_date_arabic}) {
            TextView t = home.findViewById(id);
            if (t.getVisibility() != View.VISIBLE) continue;
            Rect r = place(home, id);
            String what = home.getResources().getResourceEntryName(id) + " \"" + t.getText() + "\" " + r.toShortString() + " in " + all.toShortString();
            if (r.isEmpty() || !all.contains(r)) return what;
            if (t.getLayout() == null || t.getLayout().getEllipsisCount(t.getLineCount() - 1) > 0) return "cut: " + what;
            if (t.getLayout().getHeight() > t.getHeight()) return "cut below: " + what;
        }
        Rect time = place(home, R.id.clock_time);
        for (int id : new int[]{R.id.clock_date, R.id.clock_date_arabic}) if (Rect.intersects(time, place(home, id))) return "on the time: " + home.getResources().getResourceEntryName(id);
        return "";
    }

    @Test public void everythingIsWholeAtEverySize() {
        ClockChoices set = new ClockChoices(app);
        StringBuilder bad = new StringBuilder();
        for (float text : new float[]{1f, 1.3f}) {
            Configuration k = new Configuration(app.getResources().getConfiguration());
            k.fontScale = text;
            Context c = app.createConfigurationContext(k);
            for (int[] s : SIZES) for (String date : DATES) for (int with = 0; with < 8; with++) {
                set.setTimeFormat((with & 1) != 0);
                set.setShowDate((with & 2) != 0);
                set.setShowArabicDate((with & 4) != 0);
                set.setDateFormat(date);
                set.setArabicDateFormat(with == 6 ? IslamicDate.ENGLISH : IslamicDate.ARABIC);
                ins.runOnMainSync(() -> {
                    String no = whole(at(c, s[0], s[1]));
                    String at = s[0] + "x" + s[1] + " text " + text;
                    if (!no.isEmpty() && bad.indexOf(at) < 0) bad.append(at).append(": ").append(no).append('\n');
                });
            }
        }
        assertEquals("", bad.toString());
    }

    @Test public void asItLooks() throws Exception {
        saved.edit().clear().commit();
        File dir = new File(app.getExternalFilesDir(Environment.DIRECTORY_PICTURES), "fan");
        dir.mkdirs();
        for (int[] s : SIZES) {
            Bitmap[] b = new Bitmap[1];
            ins.runOnMainSync(() -> {
                View v = at(app, s[0], s[1]);
                b[0] = Bitmap.createBitmap(v.getWidth(), v.getHeight(), Bitmap.Config.ARGB_8888);
                Canvas c = new Canvas(b[0]);
                c.drawColor(0xFF35506B);
                v.draw(c);
            });
            try (FileOutputStream out = new FileOutputStream(new File(dir, "clock_" + s[0] + "x" + s[1] + ".png"))) { b[0].compress(Bitmap.CompressFormat.PNG, 100, out); }
        }
    }

    @Test public void oldClocksCarryOn() throws Exception {
        assertNotNull("tied to this name", app.getPackageManager().getReceiverInfo(new ComponentName(app, "com.fadcam.widgets.ClockWidgetProvider"), 0));
        saved.edit().clear().commit();
        ClockChoices set = new ClockChoices(app);
        assertTrue("as it came", !set.is24HourFormat() && set.showDate() && set.showArabicDate() && set.showBranding() && !set.hasBlackBackground());
        saved.edit().putString("time_format", "24h").putString("date_format", "dd/MM/yyyy").putString("arabic_date_format", "FULL_ENGLISH")
                .putBoolean("show_branding", false).putBoolean("black_background", true).commit();
        assertTrue(set.is24HourFormat() && set.hasBlackBackground() && !set.showBranding());
        assertEquals("dd/MM/yyyy", set.getDateFormat());
        assertEquals("FULL_ENGLISH", set.getArabicDateFormat());
    }

    @Test public void theIslamicDays() {
        assertEquals("1 Ramadan 1446", IslamicDate.of(LocalDate.of(2025, 3, 1), IslamicDate.ENGLISH));
        assertEquals("1 محرم 1446", IslamicDate.of(LocalDate.of(2024, 7, 7), IslamicDate.MIXED));
        assertEquals("١ رمضان ١٤٤٦", IslamicDate.of(LocalDate.of(2025, 3, 1), "default"));
        assertEquals("never a made-up day", "", IslamicDate.of(LocalDate.of(2400, 1, 1), IslamicDate.ENGLISH));
    }
}
