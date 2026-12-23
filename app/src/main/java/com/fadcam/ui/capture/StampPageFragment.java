package com.fadcam.ui.capture;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.hardware.Sensor;
import android.hardware.SensorManager;
import android.location.LocationManager;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.fadcam.Constants;
import com.fadcam.R;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.ui.BaseFragment;
import com.fadcam.ui.OverlayNavUtil;
import com.fadcam.ui.WatermarkIntervalText;
import com.fadcam.ui.WatermarkSettingsFragment;
import com.fadcam.ui.dialogkit.DialogKind;
import com.fadcam.ui.dialogkit.JoyToast;
import com.fadcam.ui.faditor.SheetKit;
import com.fadcam.ui.faditor.Studio;
import com.fadcam.ui.faditor.StudioDialog;
import com.fadcam.ui.livepage.LivePage;
import com.fadcam.ui.livepage.LivePage.Body;
import com.fadcam.ui.livepage.LivePage.Choice;
import com.fadcam.ui.type.Type;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/**
 * "Stamp": the words written into a film, on the live picture itself. The camera's own drawing writes them there, so
 * what stands on the picture is what a take keeps, with the real place, speed and weather of this moment.
 */
public class StampPageFragment extends BaseFragment implements FilmStage.Host {

    private static final String[] STYLES = {"timestamp", "timestamp_fadcam", "badge_fadcam", "no_watermark"};
    private static final long[] EVERY = {1000, 2000, 5000, 10000, 15000, 30000, 60000, 180000, 300000, 600000, 3600000};

    private SharedPreferencesManager prefs;
    private FilmStage stage;
    private LivePage page;
    @Nullable private Runnable whenAllowed;

    private final ActivityResultLauncher<String> cameraAsk = registerForActivityResult(
            new ActivityResultContracts.RequestPermission(), granted -> {
                if (!granted && !shouldShowRequestPermissionRationale(Manifest.permission.CAMERA)) openAppSettings();
                if (stage != null) stage.changed();
            });
    private final ActivityResultLauncher<String> ask = registerForActivityResult(
            new ActivityResultContracts.RequestPermission(), granted -> {
                Runnable then = whenAllowed;
                whenAllowed = null;
                if (granted && then != null) then.run();
                else if (!granted && getContext() != null) JoyToast.warn(requireContext(), R.string.stamp_page_refused, JoyToast.LENGTH_LONG).show();
                if (page != null) page.refresh();
            });

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup parent, @Nullable Bundle state) {
        Context c = requireContext();
        prefs = SharedPreferencesManager.getInstance(c);
        page = new LivePage(c, getString(R.string.stamp_page_title), () -> OverlayNavUtil.dismiss(requireActivity()));
        page.setId(R.id.stamp_page);
        stage = new FilmStage(c, page.stage, new FilmChoices(c), this, true);
        choices(c);
        return page;
    }

    @Override public void onViewCreated(@NonNull View v, @Nullable Bundle state) {
        super.onViewCreated(v, state);
        com.fadcam.ui.utils.NewFeatureManager.markFeatureAsSeen(requireContext(), "watermark");
        com.fadcam.ui.utils.NewFeatureManager.markFeatureAsSeen(requireContext(), "watermark_custom_text");
        stage.changed();
        page.refresh();
    }

    @Override public void onResume() {
        super.onResume();
        stage.show(true);
        page.refresh();
    }

    @Override public void onPause() {
        stage.show(false);
        super.onPause();
    }

    @Override public void onPicked() {
        page.refresh();
    }

    @Override public void onAllow() {
        cameraAsk.launch(Manifest.permission.CAMERA);
    }

    // ── the choices ─────────────────────────────────────────────────────────

    private boolean time() {
        String s = prefs.getWatermarkOption();
        return !"badge_fadcam".equals(s) && !none();
    }

    private boolean none() {
        return "no_watermark".equals(prefs.getWatermarkOption());
    }

    /** The place and the time zone are written after the time only. */
    private CharSequence needsTime() {
        return time() ? null : getString(R.string.stamp_page_needs_time);
    }

    private void choices(Context c) {
        Choice style = new Choice("title", getString(R.string.stamp_page_style), () -> style(prefs.getWatermarkOption()), this::style)
                .id(R.id.stamp_page_style);
        page.tiles(new int[]{2}, style,
                new Choice("edit", getString(R.string.stamp_page_words), () -> {
                    String s = prefs.getWatermarkCustomText();
                    return s == null || s.isEmpty() ? getString(R.string.stamp_page_no_words) : s;
                }, this::words).id(R.id.stamp_page_own_words));
        page.section(getString(R.string.stamp_page_time));
        page.row(tick("public", R.string.stamp_page_zone, R.id.stamp_page_zone, prefs::isTimezoneEnabled, prefs::setTimezoneEnabled)
                .cannot(this::needsTime));
        page.row(new Choice("schedule", getString(R.string.stamp_page_zone_look), () -> getString("gmt_name".equals(prefs.getTimezoneFormat())
                ? R.string.watermark_timezone_format_gmt_name : R.string.watermark_timezone_format_gmt_only), this::zone)
                .shown(() -> prefs.isTimezoneEnabled() && time()));
        page.section(getString(R.string.stamp_page_place));
        page.row(tick("place", R.string.stamp_page_where, R.id.stamp_page_where, prefs::isLocalisationEnabled, prefs::setLocationEnabled, true)
                .cannot(this::needsTime));
        page.row(new Choice("map", getString(R.string.stamp_page_where_look), () -> getString("address".equals(prefs.getWatermarkLocationFormat())
                ? R.string.stamp_page_address : R.string.stamp_page_numbers), this::where)
                .shown(() -> prefs.isLocalisationEnabled() && time()));
        page.row(new Choice("update", getString(R.string.stamp_page_every), () -> WatermarkIntervalText.of(requireContext(),
                prefs.getWatermarkUpdateInterval()), this::every).shown(() -> prefs.isLocalisationEnabled() && time()));
        page.row(tick("grid_on", R.string.stamp_page_utm, View.NO_ID, prefs::isUtmEnabled, prefs::setUtmEnabled, true)
                .shown(() -> prefs.isLocalisationEnabled() && time()));
        page.section(getString(R.string.stamp_page_moment));
        page.row(tick("speed", R.string.stamp_page_speed, View.NO_ID, prefs::isSpeedEnabled, prefs::setSpeedEnabled, true));
        page.row(tick("landscape", R.string.stamp_page_altitude, View.NO_ID, prefs::isAltitudeEnabled, prefs::setAltitudeEnabled, true));
        page.row(tick("my_location", R.string.stamp_page_accuracy, View.NO_ID, prefs::isAccuracyEnabled, prefs::setAccuracyEnabled, true));
        page.row(tick("explore", R.string.stamp_page_compass, View.NO_ID, prefs::isCompassEnabled, prefs::setCompassEnabled)
                .cannot(() -> compass() ? null : getString(R.string.stamp_page_no_compass)));
        page.row(Choice.tick("graphic_eq", getString(R.string.stamp_page_noise), "", prefs::isNoiseEnabled,
                on -> with(on, Manifest.permission.RECORD_AUDIO, () -> set(prefs::setNoiseEnabled, on))));
        page.row(Choice.tick("wb_cloudy", getString(R.string.stamp_page_weather), "", prefs::isWeatherEnabled, this::weather));
        page.foot(SheetKit.pillButton(c, getString(R.string.camera_page_old), false,
                v -> OverlayNavUtil.show(requireActivity(), new WatermarkSettingsFragment(), "WatermarkSettingsFragment")));
        page.open(style);
    }

    private Choice tick(String icon, int title, int id, BooleanSupplier now, Consumer<Boolean> set) {
        return Choice.tick(icon, getString(title), "", now, on -> set(set, on)).id(id);
    }

    /** One that needs to know where the phone is. */
    private Choice tick(String icon, int title, int id, BooleanSupplier now, Consumer<Boolean> set, boolean place) {
        return Choice.tick(icon, getString(title), () -> now.getAsBoolean() && !placeOn() ? getString(R.string.stamp_page_place_off) : "",
                now, on -> with(on, Manifest.permission.ACCESS_FINE_LOCATION, () -> set(set, on))).id(id);
    }

    private void set(Consumer<Boolean> set, boolean on) {
        set.accept(on);
        stage.changed();
        page.refresh();
    }

    private void with(boolean on, String permission, Runnable then) {
        if (!on || ContextCompat.checkSelfPermission(requireContext(), permission) == PackageManager.PERMISSION_GRANTED) {
            then.run();
            return;
        }
        whenAllowed = then;
        ask.launch(permission);
    }

    private boolean placeOn() {
        LocationManager m = (LocationManager) requireContext().getSystemService(Context.LOCATION_SERVICE);
        try {
            return m != null && m.isProviderEnabled(LocationManager.GPS_PROVIDER);
        } catch (RuntimeException e) {
            return false;
        }
    }

    private boolean compass() {
        SensorManager m = (SensorManager) requireContext().getSystemService(Context.SENSOR_SERVICE);
        return m != null && (m.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR) != null || m.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD) != null);
    }

    private String style(String s) {
        return getString("timestamp".equals(s) ? R.string.stamp_page_date : "badge_fadcam".equals(s) ? R.string.stamp_page_name
                : "no_watermark".equals(s) ? R.string.stamp_page_none : R.string.stamp_page_both);
    }

    private void style(Body b) {
        List<String> words = new ArrayList<>();
        for (String s : STYLES) words.add(style(s));
        b.chips(words, Arrays.asList(STYLES).indexOf(prefs.getWatermarkOption()), i -> {
            prefs.sharedPreferences.edit().putString(Constants.PREF_WATERMARK_OPTION, STYLES[i]).apply();
            stage.changed();
        });
        b.say(getString(none() ? R.string.stamp_page_none_hint : R.string.stamp_page_style_hint));
    }

    private void words(Body b) {
        EditText t = new EditText(b.context());
        t.setId(R.id.stamp_page_type);
        t.setText(prefs.getWatermarkCustomText());
        t.setHint(R.string.stamp_page_words_hint);
        t.setTextColor(Studio.INK);
        t.setHintTextColor(Studio.INK_FAINT);
        t.setTextSize(15);
        Type.body(t, Type.REGULAR);
        t.setSingleLine(true);
        t.setPadding(SheetKit.dp(b.context(), 14), SheetKit.dp(b.context(), 11), SheetKit.dp(b.context(), 14), SheetKit.dp(b.context(), 11));
        t.setBackground(SheetKit.pillBackground(b.context(), Studio.SUNK));
        t.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int n, int m) { }
            @Override public void onTextChanged(CharSequence s, int a, int n, int m) { }
            @Override public void afterTextChanged(Editable e) {
                prefs.setWatermarkCustomText(e.toString().trim());      // the picture reads it within a second
                page.refresh();
            }
        });
        t.setOnEditorActionListener((v, a, e) -> {
            page.refresh();
            return false;
        });
        b.put(t);
        b.say(getString(none() ? R.string.stamp_page_needs_style : R.string.stamp_page_words_say));
    }

    private void zone(Body b) {
        b.chips(Arrays.asList(getString(R.string.watermark_timezone_format_gmt_only), getString(R.string.watermark_timezone_format_gmt_name)),
                "gmt_name".equals(prefs.getTimezoneFormat()) ? 1 : 0, i -> prefs.setTimezoneFormat(i == 1 ? "gmt_name" : "gmt_only"));
    }

    private void where(Body b) {
        b.chips(Arrays.asList(getString(R.string.stamp_page_numbers), getString(R.string.stamp_page_address)),
                "address".equals(prefs.getWatermarkLocationFormat()) ? 1 : 0,
                i -> {
                    prefs.setWatermarkLocationFormat(i == 1 ? "address" : "coordinates");
                    stage.changed();
                });
    }

    private void every(Body b) {
        List<String> words = new ArrayList<>();
        int at = -1;
        for (int i = 0; i < EVERY.length; i++) {
            words.add(WatermarkIntervalText.of(b.context(), EVERY[i]));
            if (EVERY[i] == prefs.getWatermarkUpdateInterval()) at = i;
        }
        b.chips(words, at, i -> prefs.setWatermarkUpdateInterval(EVERY[i]));
        b.say(getString(R.string.stamp_page_every_hint));
    }

    /** The weather is asked of a service on the internet: said once, before the first time. */
    private void weather(boolean on) {
        if (!on || prefs.isNetworkWarningShown()) {
            with(on, Manifest.permission.ACCESS_FINE_LOCATION, () -> set(prefs::setWeatherEnabled, on));
            return;
        }
        StudioDialog.builder(requireContext()).kind(DialogKind.WARN)
                .setTitle(R.string.watermark_network_warning_title)
                .setMessage(R.string.watermark_network_warning_message)
                .setPositiveButton(R.string.watermark_network_warning_enable, (d, w) -> {
                    prefs.setNetworkWarningShown(true);
                    with(true, Manifest.permission.ACCESS_FINE_LOCATION, () -> set(prefs::setWeatherEnabled, true));
                })
                .setNegativeButton(R.string.btn_cancel, (d, w) -> { })
                .show();
    }

    private void openAppSettings() {
        Context c = getContext();
        if (c == null) return;
        try {
            startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", c.getPackageName(), null)));
        } catch (Exception ignored) { }
    }
}
