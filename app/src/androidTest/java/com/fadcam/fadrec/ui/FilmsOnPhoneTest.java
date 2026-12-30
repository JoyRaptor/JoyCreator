package com.fadcam.fadrec.ui;

import static com.fadcam.fadrec.ui.HoverRig.byId;
import static com.fadcam.fadrec.ui.HoverRig.main;
import static com.fadcam.fadrec.ui.HoverRig.shown;
import static com.fadcam.fadrec.ui.HoverRig.sleep;
import static com.fadcam.fadrec.ui.HoverRig.tap;
import static com.fadcam.fadrec.ui.HoverRig.until;
import static com.fadcam.fadrec.ui.PageTouch.chip;
import static com.fadcam.fadrec.ui.PageTouch.open;
import static com.fadcam.fadrec.ui.PageTouch.words;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeTrue;

import android.Manifest;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.util.Log;
import android.view.TextureView;
import android.view.View;
import android.widget.TextView;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.fadcam.R;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.dualcam.service.DualCameraRecordingService;
import com.fadcam.services.RecordingService;
import com.fadcam.ui.OverlayNavUtil;
import com.fadcam.ui.capture.CameraPageFragment;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/**
 * Every shape and quality this phone's page offers, filmed for real, by name only: {@code -e phoneTakes true}. It allows nothing and changes no
 * setting of the phone; every choice of the app is put back. It writes, for each film in order, the size the page promised; the script that runs it
 * finds the films, holds them to that list and to the page's picture, and takes them away.
 */
@RunWith(AndroidJUnit4.class)
public class FilmsOnPhoneTest extends CameraRoomCase {
    private static final String TAG = "FilmsOnPhone";
    private Map<String, ?> was;
    private int n;

    @Override @Before public void ready() {
        assumeTrue("SKIPPED: a take on a real phone, only when asked for with phoneTakes", "true".equals(InstrumentationRegistry.getArguments().getString("phoneTakes")));
        HoverRig r = new HoverRig();
        for (String p : new String[]{Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO}) {
            assertEquals("SETUP: not allowed beforehand: " + p, PackageManager.PERMISSION_GRANTED, r.app.checkSelfPermission(p));
        }
        prefs = SharedPreferencesManager.getInstance(r.app);
        was = new HashMap<>(prefs.sharedPreferences.getAll());
        rig = r;
        plain();
        prefs.sharedPreferences.edit().putString(com.fadcam.Constants.PREF_WATERMARK_OPTION, "no_watermark").commit();
    }

    @Override @After public void back() {
        if (rig == null) return;
        rig.app.stopService(new Intent(rig.app, RecordingService.class));
        rig.app.stopService(new Intent(rig.app, DualCameraRecordingService.class));
        sleep(2500);
        SharedPreferences.Editor e = prefs.sharedPreferences.edit();
        for (String k : prefs.sharedPreferences.getAll().keySet()) if (!was.containsKey(k)) e.remove(k);
        for (Map.Entry<String, ?> v : was.entrySet()) put(e, v.getKey(), v.getValue());
        e.commit();
    }

    @SuppressWarnings("unchecked")
    private static void put(SharedPreferences.Editor e, String k, Object v) {
        if (v instanceof Boolean) e.putBoolean(k, (Boolean) v);
        else if (v instanceof Integer) e.putInt(k, (Integer) v);
        else if (v instanceof Long) e.putLong(k, (Long) v);
        else if (v instanceof Float) e.putFloat(k, (Float) v);
        else if (v instanceof String) e.putString(k, (String) v);
        else if (v instanceof Set) e.putStringSet(k, (Set<String>) v);
    }

    @Test public void everyChoice() throws Exception {
        for (com.fadcam.CameraType lens : new com.fadcam.CameraType[]{com.fadcam.CameraType.BACK, com.fadcam.CameraType.FRONT}) {
            prefs.sharedPreferences.edit().putString(com.fadcam.Constants.PREF_CAMERA_SELECTION, lens.toString()).commit();
            room();
            page();
            String cam = lens == com.fadcam.CameraType.BACK ? "back" : "front";
            open(R.id.camera_page_shape);
            for (String shape : words()) {
                open(R.id.camera_page_shape);
                chip(shape);
                open(R.id.camera_page_quality);
                boolean first = true;
                for (String quality : words()) {
                    open(R.id.camera_page_quality);
                    chip(quality);
                    film(cam + "_" + shape + "_" + quality + "_up");
                    if (!first) continue;
                    first = false;
                    open(R.id.camera_page_way);
                    chip("Sideways");
                    film(cam + "_" + shape + "_" + quality + "_side");
                    open(R.id.camera_page_way);
                    chip("Upright");
                }
            }
            tap(byId(R.id.livepage_back));
            until("the room", 6000, () -> !shown(byId(R.id.camera_page)));
        }
        assertTrue("films were made", n > 3);
    }

    private void page() {
        main(() -> {
            OverlayNavUtil.show(activity(), new CameraPageFragment(), "CameraPageFragment");
            return null;
        });
        until("the page", 8000, () -> shown(byId(R.id.camera_page_quality)));
        until("its camera", 25_000, () -> !shown(byId(R.id.camera_page_words)) && ((TextureView) byId(R.id.camera_page_picture)).isAvailable());
        sleep(2500);
    }

    private void film(String what) throws Exception {
        String name = String.format(java.util.Locale.US, "film_%02d_", ++n) + what.replaceAll("[^A-Za-z0-9]+", "_");
        until("a picture", 25_000, () -> !shown(byId(R.id.camera_page_words)) && ((TextureView) byId(R.id.camera_page_picture)).isAvailable());
        sleep(3000);
        View v = byId(R.id.camera_page_picture);
        Bitmap seen = main(() -> ((TextureView) v).getBitmap());
        if (n <= 3) rig.shot("phone_page_" + n);
        PageTouch.save(rig.app.getFilesDir(), name, seen);
        tap(byId(R.id.livepage_back));
        until("the room", 6000, () -> !shown(byId(R.id.camera_page)));
        sleep(3000);
        long from = System.currentTimeMillis();
        tap(byId(R.id.capture_record));
        until("filming", 25_000, () -> prefs.isRecordingInProgress());
        sleep(5000);
        tap(byId(R.id.capture_record));
        until("stopped", 25_000, () -> !prefs.isRecordingInProgress());
        sleep(2500);
        Log.i(TAG, "FILMED " + from + " " + System.currentTimeMillis());     // the script takes away only what was made in here
        page();
        open(R.id.camera_page_quality);
        String said = main(() -> about());
        Log.i(TAG, "FILM " + name + " | " + said + " | picture " + seen.getWidth() + "x" + seen.getHeight());
    }

    /** The line under the qualities: "720 × 1280. …". */
    private static String about() {
        java.util.ArrayList<View> all = new java.util.ArrayList<>();
        byId(R.id.camera_page).findViewsWithText(all, " × ", View.FIND_VIEWS_WITH_TEXT);
        for (View v : all) if (v.isShown()) return ((TextView) v).getText().toString();
        return "nothing said";
    }
}
