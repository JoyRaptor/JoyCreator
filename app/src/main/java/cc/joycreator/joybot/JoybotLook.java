package cc.joycreator.joybot;

import android.content.Context;

import androidx.annotation.NonNull;

/** Which of his looks Joybot wears, everywhere in the app (P066). All of them are art that was there: nothing is drawn for this. */
public enum JoybotLook {
    /** The clay figure that moves. */
    CLAY,
    /** The white line drawing: his two faces, hovering. */
    DRAWN,
    /** The person's own sheet, Joybot/joybot.png in their folder; the clay figure where there is none. */
    OWN;

    private static final String FILE = "joybot_look", KEY = "look";

    /** Until somebody picks, a sheet of their own wins, as it always did. */
    @NonNull
    public static JoybotLook now(@NonNull Context c) {
        String kept = c.getSharedPreferences(FILE, Context.MODE_PRIVATE).getString(KEY, null);
        for (JoybotLook l : values()) if (l.name().equals(kept)) return l;
        return OWN;
    }

    public void wear(@NonNull Context c) {
        c.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().putString(KEY, name()).apply();
    }
}
