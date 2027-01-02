package com.fadcam.ui.lobby.comic;

import android.content.Context;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.view.Display;
import android.view.Surface;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/** Reads how the phone is turned, for {@link ComicEye}. Listens only while the page is in front. */
final class ComicTilt implements SensorEventListener {

    interface Moved { void moved(float x, float y); }

    final ComicEye eye = new ComicEye();
    private final View page;
    private final Moved moved;
    @Nullable private final SensorManager sensors;
    @Nullable private final Sensor sensor;
    private final float[] world = new float[9], screen = new float[9];
    private long last;
    private boolean on;

    ComicTilt(@NonNull View page, @NonNull Moved moved) {
        this.page = page;
        this.moved = moved;
        sensors = (SensorManager) page.getContext().getSystemService(Context.SENSOR_SERVICE);
        Sensor s = sensors == null ? null : sensors.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR);
        if (s == null && sensors != null) s = sensors.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR);
        sensor = s;
    }

    boolean here() { return sensor != null; }

    void listen(boolean want) {
        if (want == on || sensors == null || sensor == null) return;
        on = want;
        if (want) {
            eye.forget();
            last = 0;
            sensors.registerListener(this, sensor, SensorManager.SENSOR_DELAY_GAME);
        } else {
            sensors.unregisterListener(this);
        }
    }

    @Override
    public void onSensorChanged(SensorEvent e) {
        try {
            SensorManager.getRotationMatrixFromVector(world, e.values);
        } catch (IllegalArgumentException tooMany) {          // some phones give more numbers than Android allows here
            float[] v = new float[4];
            System.arraycopy(e.values, 0, v, 0, 4);
            SensorManager.getRotationMatrixFromVector(world, v);
        }
        // the sensor knows the phone's own sides; the page is drawn to the screen's
        Display d = page.getDisplay();
        int way = d == null ? Surface.ROTATION_0 : d.getRotation();
        int x = SensorManager.AXIS_X, y = SensorManager.AXIS_Y;
        if (way == Surface.ROTATION_90) { x = SensorManager.AXIS_Y; y = SensorManager.AXIS_MINUS_X; }
        else if (way == Surface.ROTATION_180) { x = SensorManager.AXIS_MINUS_X; y = SensorManager.AXIS_MINUS_Y; }
        else if (way == Surface.ROTATION_270) { x = SensorManager.AXIS_MINUS_Y; y = SensorManager.AXIS_X; }
        if (!SensorManager.remapCoordinateSystem(world, x, y, screen)) return;
        float dt = last == 0 ? .02f : (e.timestamp - last) / 1e9f;
        last = e.timestamp;
        eye.turned(screen, dt);
        moved.moved(eye.x(), eye.y());
    }

    @Override public void onAccuracyChanged(Sensor s, int accuracy) {}
}
