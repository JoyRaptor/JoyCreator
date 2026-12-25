package cc.joycreator.settings;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.HashMap;
import java.util.Map;

/** What the old camera home's clock stands on in each theme. */
public final class ClockColour {

    private static final Map<String, String> OF = new HashMap<>();

    static {
        OF.put("Joy Creator", "#111114");       // the grey of every other card: white on the theme's own light aqua cannot be read
        OF.put("Crimson Bloom", "#F44336");
        OF.put("Premium Gold", "#FFD700");
        OF.put("Silent Forest", "#26A69A");
        OF.put("Shadow Alloy", "#A5A9AB");
        OF.put("Pookie Pink", "#F06292");
        OF.put("Snow Veil", "#E0E0E0");
    }

    private ClockColour() { }

    /** Null where the person's own colour counts. */
    @Nullable public static String of(@NonNull String theme) {
        return theme.equalsIgnoreCase("AMOLED") || theme.equalsIgnoreCase("Faded Night") ? "#424242" : OF.get(theme);
    }
}
