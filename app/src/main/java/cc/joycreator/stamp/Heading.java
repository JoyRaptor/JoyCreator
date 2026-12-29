package cc.joycreator.stamp;

import android.content.Context;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;

import androidx.annotation.NonNull;

import com.fadcam.gadgets.HeadingMath;

/** Which way the camera looks, the phone held any way up: the same sums as the compass on the camera picture. */
final class Heading implements SensorEventListener {

    private final SensorManager all;
    private final Sensor turn, pull, magnet;
    private final float[] matrix = new float[9];
    private float[] down, north;
    private volatile float at = -1f;

    Heading(@NonNull Context c) {
        all = (SensorManager) c.getSystemService(Context.SENSOR_SERVICE);
        turn = all == null ? null : all.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR);
        pull = all == null ? null : all.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
        magnet = all == null ? null : all.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD);
    }

    boolean any() { return turn != null || (pull != null && magnet != null); }

    void start() {
        if (turn != null) all.registerListener(this, turn, SensorManager.SENSOR_DELAY_UI);
        else if (any()) {
            all.registerListener(this, pull, SensorManager.SENSOR_DELAY_UI);
            all.registerListener(this, magnet, SensorManager.SENSOR_DELAY_UI);
        }
    }

    void stop() {
        if (all != null) all.unregisterListener(this);
        down = north = null;
        at = -1f;
    }

    /** Degrees from north; below 0: not known. */
    float degrees() { return at; }

    @Override
    public void onSensorChanged(SensorEvent e) {
        if (e.sensor == turn) SensorManager.getRotationMatrixFromVector(matrix, e.values);
        else {
            if (e.sensor == pull) down = calm(down, e.values);
            else north = calm(north, e.values);
            if (down == null || north == null || !SensorManager.getRotationMatrix(matrix, null, down, north)) return;
        }
        at = HeadingMath.smooth(at, HeadingMath.cameraHeading(matrix), 0.3f);
    }

    private static float[] calm(float[] was, float[] now) {
        if (was == null) return now.clone();
        for (int i = 0; i < was.length; i++) was[i] += 0.15f * (now[i] - was[i]);
        return was;
    }

    @Override public void onAccuracyChanged(Sensor s, int a) { }
}
