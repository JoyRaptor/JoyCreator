package com.fadcam.gadgets;

import android.content.Context;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.Handler;

import androidx.annotation.NonNull;

/**
 * The capture gadgets' sensors (P090). Only the sensors a gadget that is ON needs are registered,
 * and only while the camera picture is being drawn ({@link CaptureGadgets} calls {@link #stop()}
 * when the preview or recording ends). Readings land on the gadgets' own thread.
 *
 * <p>This is a separate listener from the watermark's {@code SensorDataProvider} on purpose: that
 * one is started and reset by the recording service for the watermark text, and sharing it would
 * let one switch the other off.</p>
 */
final class GadgetSensors implements SensorEventListener {

    private final SensorManager sm;
    private final Sensor rotation, accel, magnet, gravitySensor;

    private boolean compassOn, levelOn, fieldOn, registered;

    // Readings (gadget thread writes, drawing on the same thread reads).
    private final float[] rot = new float[9];
    private float[] accelLp, magLp;
    float headingRaw = -1f;
    float gx = 0f, gy = 9.81f, gz = 0f;
    boolean hasGravity;
    float fieldUt = -1f;

    GadgetSensors(@NonNull Context c) {
        sm = (SensorManager) c.getSystemService(Context.SENSOR_SERVICE);
        rotation = sm == null ? null : sm.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR);
        accel = sm == null ? null : sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
        magnet = sm == null ? null : sm.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD);
        gravitySensor = sm == null ? null : sm.getDefaultSensor(Sensor.TYPE_GRAVITY);
    }

    boolean hasCompass() { return rotation != null || (accel != null && magnet != null); }
    boolean hasLevel() { return gravitySensor != null || accel != null; }
    boolean hasField() { return magnet != null; }

    /** Registers exactly what the ON gadgets need (or nothing). */
    void want(boolean compass, boolean level, boolean field, @NonNull Handler on) {
        if (registered && compass == compassOn && level == levelOn && field == fieldOn) return;
        stop();
        compassOn = compass;
        levelOn = level;
        fieldOn = field;
        if (sm == null || !(compass || level || field)) return;
        int rate = SensorManager.SENSOR_DELAY_UI;
        boolean needAccel = false, needMag = field;
        if (compass) {
            if (rotation != null) sm.registerListener(this, rotation, rate, on);
            else { needAccel = true; needMag = true; }
        }
        if (level) {
            if (gravitySensor != null) sm.registerListener(this, gravitySensor, rate, on);
            else needAccel = true;
        }
        if (needAccel && accel != null) sm.registerListener(this, accel, rate, on);
        if (needMag && magnet != null) sm.registerListener(this, magnet, rate, on);
        registered = true;
    }

    void stop() {
        if (registered && sm != null) sm.unregisterListener(this);
        registered = false;
        compassOn = levelOn = fieldOn = false;
        accelLp = magLp = null;
        headingRaw = -1f;
        fieldUt = -1f;
        hasGravity = false;
    }

    @Override
    public void onSensorChanged(SensorEvent e) {
        switch (e.sensor.getType()) {
            case Sensor.TYPE_ROTATION_VECTOR:
                SensorManager.getRotationMatrixFromVector(rot, e.values);
                headingRaw = HeadingMath.cameraHeading(rot);
                break;
            case Sensor.TYPE_GRAVITY:
                gx = e.values[0]; gy = e.values[1]; gz = e.values[2];
                hasGravity = true;
                break;
            case Sensor.TYPE_ACCELEROMETER:
                accelLp = lowPass(e.values, accelLp, 0.12f);
                if (levelOn && gravitySensor == null) {
                    gx = accelLp[0]; gy = accelLp[1]; gz = accelLp[2];
                    hasGravity = true;
                }
                compassFromAccelMag();
                break;
            case Sensor.TYPE_MAGNETIC_FIELD:
                magLp = lowPass(e.values, magLp, 0.2f);
                fieldUt = FieldMath.strength(e.values[0], e.values[1], e.values[2]);
                compassFromAccelMag();
                break;
            default:
                break;
        }
    }

    private void compassFromAccelMag() {
        if (!compassOn || rotation != null || accelLp == null || magLp == null) return;
        if (SensorManager.getRotationMatrix(rot, null, accelLp, magLp)) headingRaw = HeadingMath.cameraHeading(rot);
    }

    private static float[] lowPass(float[] in, float[] out, float a) {
        if (out == null) return in.clone();
        for (int i = 0; i < 3; i++) out[i] += a * (in[i] - out[i]);
        return out;
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) {}
}
