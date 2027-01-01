package android.content.pm;

import android.content.ComponentName;

/** The Play build has one way in. Android refuses to turn one on or off that the app has not got. */
public class PackageManager {
    public static final int COMPONENT_ENABLED_STATE_ENABLED = 1, COMPONENT_ENABLED_STATE_DISABLED = 2, DONT_KILL_APP = 1;

    public void setComponentEnabledSetting(ComponentName c, int state, int flags) {
        if (!c.name.equals("com.fadcam.SplashActivity")) throw new IllegalArgumentException("Component class " + c.name + " does not exist");
    }
}
