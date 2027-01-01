package android.content;

/** Harness stub — see {@code org.json.JSONObject}. Inert: reads return their fallback. */
public interface SharedPreferences {
    String getString(String key, String defValue);
    boolean getBoolean(String key, boolean defValue);
    default long getLong(String key, long defValue) { return defValue; }
    default boolean contains(String key) { return false; }
    Editor edit();

    interface Editor {
        Editor putString(String key, String value);
        Editor putBoolean(String key, boolean value);
        default Editor putLong(String key, long value) { return this; }
        default Editor remove(String key) { return this; }
        void apply();
    }
}
