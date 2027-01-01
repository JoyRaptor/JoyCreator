package cc.joycreator.record;

import android.content.Intent;

import androidx.annotation.Nullable;

/**
 * What films with one camera, as the service that Android knows sees it. One is made when the service wakes and lives as
 * long as it does. All on the main thread.
 */
public interface CameraWork {
    /**
     * Whatever a screen, a widget, the notification or a shortcut asks for; null when Android woke the service again by
     * itself.
     *
     * @return what Android does with the service when the app is ended: one of the START_ values of a Service
     */
    int command(@Nullable Intent asked, int flags, int id);

    /** Its last film still is not closed, long after Stop, and nothing else holds it: a new take may begin with another one of these. */
    default boolean mayBeLeft() { return false; }

    /** The service goes, or another one takes its place: what was filmed must be in its file. */
    void over();
}