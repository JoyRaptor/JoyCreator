package com.fadcam.ui.livepage;

import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.text.format.DateFormat;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.fadcam.R;
import com.fadcam.shortcuts.HomeShortcut;
import com.fadcam.shortcuts.ShortcutsManager;
import com.fadcam.shortcuts.ShortcutsPreferences;
import com.fadcam.ui.OverlayNavUtil;
import com.fadcam.ui.ShortcutsSettingsFragment;
import com.fadcam.ui.dialogkit.JoyToast;
import com.fadcam.ui.dialogkit.NoFilePicker;
import com.fadcam.ui.faditor.SheetKit;
import com.fadcam.ui.faditor.Studio;
import com.fadcam.ui.livepage.LivePage.Body;
import com.fadcam.ui.livepage.LivePage.Choice;
import com.fadcam.ui.type.Type;
import cc.joycreator.clock.IslamicDate;
import com.fadcam.widgets.ClockWidgetProvider;
import cc.joycreator.clock.ClockChoices;
import cc.joycreator.rooms.HomeRoom;
import cc.joycreator.rooms.RoomPicks;
import cc.joycreator.rooms.RoomsWidget;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** "Shortcuts": a home screen with all of Joy Creator's buttons and its clock; tap one, make it yours, put it on (FR1-pages). */
public final class HomePageFragment extends Fragment {
    private static final int[] PICTURES = {R.mipmap.ic_launcher, R.mipmap.ic_launcher_clock, R.mipmap.ic_launcher_weather,
            R.mipmap.ic_launcher_notes, R.mipmap.ic_launcher_calculator, R.mipmap.ic_launcher_black};
    private static final int[] PICTURE_NAMES = {R.string.theme_joycreator, R.string.app_icon_clock, R.string.app_icon_weather,
            R.string.app_icon_notes, R.string.app_icon_calculator, R.string.app_icon_blank};
    private static final String[] DATES = {ClockChoices.DATE_FORMAT_DAY_MONTH_YEAR, ClockChoices.DATE_FORMAT_MONTH_DAY_YEAR,
            ClockChoices.DATE_FORMAT_DMY_NUMERIC, ClockChoices.DATE_FORMAT_MDY_NUMERIC,
            ClockChoices.DATE_FORMAT_FULL_DAY_NO_YEAR, ClockChoices.DATE_FORMAT_SHORT_DAY_NO_YEAR};
    private static final String[] ISLAMIC = {IslamicDate.ARABIC, IslamicDate.MIXED, IslamicDate.ENGLISH};
    private static final String KEPT = "home_page_chosen";

    private LivePage page;
    private HomeLook look;
    private ShortcutsPreferences own;
    private ShortcutsManager phone;
    private ClockChoices clock;
    private TextView does;
    /** Null: the clock. */
    @Nullable private HomeShortcut chosen = HomeShortcut.FILM_BACK;
    private boolean renamed;

    private final ActivityResultLauncher<String[]> picker = registerForActivityResult(new ActivityResultContracts.OpenDocument(), uri -> {
        if (uri == null || chosen == null) return;
        if (phone.setCustomIconFromUri(chosen.id, uri)) kept();
        else JoyToast.warn(requireContext(), R.string.home_page_picture_failed, JoyToast.LENGTH_LONG).show();
    });

    @Override public void onCreate(@Nullable Bundle state) {
        super.onCreate(state);
        if (state != null) chosen = state.getInt(KEPT, 0) < 0 ? null : HomeShortcut.values()[state.getInt(KEPT, 0)];
    }

    @Override public void onSaveInstanceState(@NonNull Bundle out) {
        super.onSaveInstanceState(out);
        out.putInt(KEPT, chosen == null ? -1 : chosen.ordinal());
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup parent, @Nullable Bundle state) {
        Context c = requireContext();
        own = new ShortcutsPreferences(c);
        phone = new ShortcutsManager(c);
        clock = new ClockChoices(c);
        page = new LivePage(c, getString(R.string.home_page_title), () -> OverlayNavUtil.dismiss(requireActivity()));
        page.setId(R.id.home_page);
        look = new HomeLook(c, this::pick);
        look.setId(R.id.home_page_look);
        ScrollView all = new ScrollView(c);         // more buttons than a phone's stage holds
        all.setFillViewport(true);
        all.setVerticalScrollBarEnabled(false);
        all.addView(look);
        page.stage.addView(all);
        choices(c);
        return page;
    }

    @Override public void onResume() {
        super.onResume();
        show();
    }

    @Override public void onPause() {
        super.onPause();
        named();
    }

    private void show() {
        if (page == null || !isAdded()) return;
        does.setText(chosen == null ? getString(R.string.home_page_clock_does) : getString(chosen.does, getString(chosen.name)));
        look.show(chosen);
        page.refresh();
    }

    private void pick(@Nullable HomeShortcut s) {
        chosen = s;
        page.open(null);
        show();
    }

    /** A name or picture changed: the phone's own menu of shortcuts, and those on the home screen, get it too. */
    private void kept() {
        phone.refreshShortcuts();
        show();
    }

    // ── the choices ─────────────────────────────────────────────────────────

    private void choices(Context c) {
        LinearLayout top = new LinearLayout(c);
        top.setOrientation(LinearLayout.VERTICAL);
        top.setGravity(Gravity.CENTER_HORIZONTAL);
        does = new TextView(c);
        does.setId(R.id.home_page_does);
        does.setTextSize(13);
        does.setTextColor(Studio.INK_DIM);
        does.setGravity(Gravity.CENTER);
        does.setMinLines(2);
        Type.body(does, Type.REGULAR);
        top.addView(does, new LinearLayout.LayoutParams(-2, -2));        // as wide as its words, not as the button
        View put = SheetKit.pillButton(c, getString(R.string.home_page_put), true, v -> put());
        put.setId(R.id.home_page_put);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.topMargin = SheetKit.dp(c, 8);
        lp.bottomMargin = SheetKit.dp(c, 6);
        top.addView(put, lp);
        page.foot(top);

        page.row(new Choice("edit", getString(R.string.home_page_name), () -> chosen == null ? "" : HomeLook.name(own, chosen, requireContext()),
                this::name).id(R.id.home_page_name).shown(() -> chosen != null));
        page.row(new Choice("image", getString(R.string.home_page_picture), this::picture, this::pictures)
                .id(R.id.home_page_picture).shown(() -> chosen != null));

        page.row(new Choice("widgets", getString(R.string.rooms_widget_title), this::rooms, this::rooms)
                .id(R.id.home_page_rooms).shown(() -> chosen != null && chosen.room != null));

        page.row(new Choice("schedule", getString(R.string.home_page_hours), () -> hours(clock.is24HourFormat()), b ->
                b.chips(Arrays.asList(hours(false), hours(true)), clock.is24HourFormat() ? 1 : 0, i -> {
                    clock.setTimeFormat(i == 1);
                    changed();
                })).id(R.id.home_page_hours).shown(() -> chosen == null));
        page.row(tick("calendar_today", R.string.home_page_date, clock::showDate, clock::setShowDate).id(R.id.home_page_date));
        page.row(new Choice("event_note", getString(R.string.home_page_date_way), () -> today(clock.getDateFormat()), b -> {
            List<String> words = new ArrayList<>();
            for (String d : DATES) words.add(today(d));
            b.chips(words, Arrays.asList(DATES).indexOf(clock.getDateFormat()), i -> {
                clock.setDateFormat(DATES[i]);
                changed();
            });
        }).id(R.id.home_page_date_way).shown(() -> chosen == null && clock.showDate()));
        page.row(tick("dark_mode", R.string.home_page_islamic, clock::showArabicDate, clock::setShowArabicDate).id(R.id.home_page_islamic));
        page.row(new Choice("translate", getString(R.string.home_page_islamic_way), () -> IslamicDate.today(clock.getArabicDateFormat()), b -> {
            List<String> words = new ArrayList<>();
            for (String d : ISLAMIC) words.add(IslamicDate.today(d));
            b.chips(words, Math.max(0, Arrays.asList(ISLAMIC).indexOf(clock.getArabicDateFormat())), i -> {
                clock.setArabicDateFormat(ISLAMIC[i]);
                changed();
            });
        }).id(R.id.home_page_islamic_way).shown(() -> chosen == null && clock.showArabicDate()));
        page.row(new WhichLamp(c).row(c));
        page.row(tick("contrast", R.string.home_page_dark, clock::hasBlackBackground, clock::setBlackBackground).id(R.id.home_page_dark));
        page.row(tick("verified", R.string.home_page_mark, clock::showBranding, clock::setBranding).id(R.id.home_page_mark));

        page.foot(SheetKit.pillButton(c, getString(R.string.camera_page_old), false,
                v -> OverlayNavUtil.show(requireActivity(), new ShortcutsSettingsFragment(), "ShortcutsSettingsFragment")));
    }

    private Choice tick(String icon, int title, java.util.function.BooleanSupplier on, java.util.function.Consumer<Boolean> set) {
        return Choice.tick(icon, getString(title), "", on, v -> {
            set.accept(v);
            changed();
        }).shown(() -> chosen == null);
    }

    // ── a button ────────────────────────────────────────────────────────────

    private void name(Body b) {
        HomeShortcut s = chosen;
        if (s == null) return;
        android.widget.EditText t = NoticePageFragment.line(b.context(), R.id.home_page_name_words, s.name, own.getCustomLabel(s.id), words -> {
            own.setCustomLabel(s.id, words);        // nothing typed: its usual name again
            renamed = true;
            look.show(chosen);
        });
        t.setOnFocusChangeListener((v, typing) -> {
            if (!typing) named();
        });
        t.setOnEditorActionListener((v, what, key) -> {
            named();
            return false;                           // the keyboard goes away as it always does
        });
        b.put(t);
        b.say(getString(R.string.home_page_name_hint));
    }

    /** The typing is over: the phone gets the name once, not at every letter. The page is not redrawn from in here. */
    private void named() {
        if (!renamed) return;
        renamed = false;
        phone.refreshShortcuts();
        page.post(this::show);
    }

    private int pictureAt() {
        int res = chosen == null ? 0 : own.getCustomIconRes(chosen.id);
        for (int i = 0; i < PICTURES.length; i++) if (PICTURES[i] == res) return i;
        return -1;
    }

    private CharSequence picture() {
        if (chosen == null) return "";
        int at = pictureAt();
        return getString(at >= 0 ? PICTURE_NAMES[at] : own.getCustomIconPath(chosen.id) != null ? R.string.home_page_picture_yours : R.string.home_page_picture_usual);
    }

    private void pictures(Body b) {
        Context c = b.context();
        HomeShortcut s = chosen;
        if (s == null) return;
        LinearLayout line = new LinearLayout(c);
        int at = pictureAt();
        boolean usual = at < 0 && own.getCustomIconPath(s.id) == null;
        line.addView(picture(c, s.picture, getString(R.string.home_page_picture_usual), usual, v -> {
            own.clearCustomIcon(s.id);
            own.clearCustomIconRes(s.id);
            kept();
        }));
        for (int i = 0; i < PICTURES.length; i++) {
            int res = PICTURES[i];
            line.addView(picture(c, res, getString(PICTURE_NAMES[i]), i == at, v -> {
                phone.setCustomIconFromResId(s.id, res);
                kept();
            }));
        }
        HorizontalScrollView scroll = new HorizontalScrollView(c);
        scroll.setHorizontalScrollBarEnabled(false);
        scroll.addView(line);
        b.put(scroll);
        LinearLayout more = new LinearLayout(c);
        View any = SheetKit.pillButton(c, getString(R.string.home_page_picture_pick), false, v -> NoFilePicker.ask(c, picker, new String[]{"image/*"}));
        any.setId(R.id.home_page_picture_pick);
        more.addView(any);
        b.put(more);
    }

    private View picture(Context c, int res, CharSequence name, boolean on, View.OnClickListener tap) {
        ImageView v = new ImageView(c);
        v.setImageResource(res);
        int p = SheetKit.dp(c, 6);
        v.setPadding(p, p, p, p);
        LivePage.chosen(v, on);
        SheetKit.label(v, name);
        SheetKit.press(v);
        v.setOnClickListener(tap);
        int size = SheetKit.dp(c, 58);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(size, size);
        lp.setMarginEnd(SheetKit.dp(c, 6));
        v.setLayoutParams(lp);
        return v;
    }

    // ── the rooms on the widget and in the icon's own list ──────────────────

    private CharSequence rooms() {
        List<String> names = new ArrayList<>();
        for (HomeRoom r : RoomPicks.read(requireContext())) names.add(getString(r.name));
        return android.text.TextUtils.join(", ", names);
    }

    private void rooms(Body b) {
        Context c = b.context();
        List<HomeRoom> all = HomeRoom.all(c), now = RoomPicks.read(c);
        List<String> names = new ArrayList<>();
        boolean[] on = new boolean[all.size()];
        for (int i = 0; i < on.length; i++) {
            names.add(getString(all.get(i).name));
            on[i] = now.contains(all.get(i));
        }
        b.several(names, on, i -> RoomPicks.set(c, all.get(i), !on[i]));
        b.say(getString(R.string.rooms_widget_say));
        LinearLayout more = new LinearLayout(c);
        View put = SheetKit.pillButton(c, getString(R.string.rooms_widget_put), false, v -> putWidget(RoomsWidget.class));
        put.setId(R.id.home_page_rooms_put);
        more.addView(put);
        b.put(more);
    }

    // ── the clock ───────────────────────────────────────────────────────────

    private static String hours(boolean day) {
        return today(day ? "HH:mm" : "h:mm a");
    }

    private static String today(String way) {
        return DateFormat.format(way, System.currentTimeMillis()).toString();
    }

    /** The clocks already on the home screen change with it. */
    private void changed() {
        Context c = requireContext();
        int[] ids = AppWidgetManager.getInstance(c).getAppWidgetIds(new ComponentName(c, ClockWidgetProvider.class));
        if (ids.length > 0) {
            c.sendBroadcast(new Intent(c, ClockWidgetProvider.class).setAction(AppWidgetManager.ACTION_APPWIDGET_UPDATE)
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids));
        }
        look.show(chosen);
    }

    // ── onto the home screen ────────────────────────────────────────────────

    /** Android asks the person; what it puts there is what the picture shows. */
    private void put() {
        Context c = requireContext();
        if (chosen == null) {
            putWidget(ClockWidgetProvider.class);
            return;
        }
        boolean can = phone.isPinSupported();
        if (can) phone.requestPin(phone.buildShortcutForPin(chosen.id, chosen.intent(c), chosen.picture, getString(chosen.name)));
        if (!can) JoyToast.warn(c, R.string.home_page_cannot, JoyToast.LENGTH_LONG).show();
    }

    private void putWidget(Class<?> widget) {
        Context c = requireContext();
        AppWidgetManager m = AppWidgetManager.getInstance(c);
        boolean can = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && m.isRequestPinAppWidgetSupported()
                && m.requestPinAppWidget(new ComponentName(c, widget), null, null);
        if (!can) JoyToast.warn(c, R.string.home_page_cannot, JoyToast.LENGTH_LONG).show();
    }
}
