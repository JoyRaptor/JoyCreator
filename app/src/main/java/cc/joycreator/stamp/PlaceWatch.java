package cc.joycreator.stamp;

import android.annotation.SuppressLint;
import android.content.Context;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Bundle;
import android.os.Looper;
import android.os.SystemClock;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import com.fadcam.FLog;

/** Where the phone is, how fast it goes and which way, for as long as somebody watches. */
public final class PlaceWatch implements LocationListener {

    private static final String TAG = "PlaceWatch";
    private static final String[] FROM = {LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER};
    /** A place found longer ago than this may be another town. */
    private static final long OLD_MS = 10 * 60_000L;
    /** With no news for this long nobody knows the speed. */
    private static final long STILL_MS = 12_000L;

    private final LocationManager all;
    private boolean watching;
    @Nullable private Location here;
    private float speed = -1f, course = -1f;

    public PlaceWatch(@NonNull Context c) { all = (LocationManager) c.getSystemService(Context.LOCATION_SERVICE); }

    /** Any thread. Without the permission it finds nothing and says nothing. */
    @SuppressLint("MissingPermission")
    public synchronized void start() {
        if (watching || all == null) return;
        for (String from : FROM) {
            try {
                if (all.getProvider(from) == null) continue;
                Location last = all.getLastKnownLocation(from);
                if (last != null && age(last) < OLD_MS) onLocationChanged(last);
                all.requestLocationUpdates(from, 1000, 0, this, Looper.getMainLooper());      // (0 m: standing still is news too)
                watching = true;
            } catch (SecurityException | IllegalArgumentException e) {
                FLog.d(TAG, "no place from " + from + ": " + e.getMessage());
            }
        }
    }

    public synchronized void stop() {
        if (watching) all.removeUpdates(this);
        watching = false;
        speed = course = -1f;
    }

    private static long age(Location l) { return (SystemClock.elapsedRealtimeNanos() - l.getElapsedRealtimeNanos()) / 1_000_000L; }

    @Override
    public synchronized void onLocationChanged(@NonNull Location now) {
        Location was = here;
        if (was != null) {
            long later = (now.getElapsedRealtimeNanos() - was.getElapsedRealtimeNanos()) / 1_000_000L;
            // The mast's rough guess does not take the place of a good one only seconds old.
            if (later < 15_000 && now.getAccuracy() > 2 * Math.max(10f, was.getAccuracy())) return;
            if (later < 0) return;
            if (!now.hasSpeed()) {
                float gone = was.distanceTo(now);
                boolean moved = gone > Math.max(was.getAccuracy(), now.getAccuracy());
                if (later > 500 && later < 10_000) speed = moved ? gone * 1000f / later : 0f;
                if (moved) course = (was.bearingTo(now) + 360) % 360;
            }
        }
        if (now.hasSpeed()) speed = now.getSpeed();
        if (now.hasBearing()) course = now.getBearing();
        here = now;
    }

    /** Null until it is found. */
    @Nullable
    public synchronized Location here() { return here != null && age(here) < OLD_MS ? here : null; }

    /** Metres a second; below 0: not known. */
    public synchronized float speed() { return here != null && age(here) < STILL_MS ? speed : -1f; }

    /** Which way it goes, in degrees from north; below 0: not known. */
    public synchronized float course() { return course; }

    public boolean gpsOn() {
        try {
            return all != null && all.isProviderEnabled(LocationManager.GPS_PROVIDER);
        } catch (RuntimeException e) {
            return false;
        }
    }

    @VisibleForTesting
    public synchronized void forget() { here = null; speed = course = -1f; }

    @Override public void onProviderEnabled(@NonNull String p) { }

    @Override public void onProviderDisabled(@NonNull String p) { }

    @SuppressWarnings("deprecation")
    @Override public void onStatusChanged(String p, int s, Bundle b) { }        // (older phones still call it)
}
