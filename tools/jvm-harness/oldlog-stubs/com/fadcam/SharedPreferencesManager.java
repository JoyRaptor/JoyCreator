package com.fadcam;
public class SharedPreferencesManager {
    public static SharedPreferencesManager getInstance(android.content.Context c) { return new SharedPreferencesManager(); }
    public static boolean on;
    public boolean isDebugLoggingEnabled() { return on; }
}
