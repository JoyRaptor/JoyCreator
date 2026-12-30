package cc.joycreator.rooms;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;

import com.fadcam.shortcuts.ShortcutsManager;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** The rooms the person chose for the widget and for the list a finger held on the app's icon brings up. */
public final class RoomPicks {
    private static final String CHOSEN = "chosen", FIRST = "studio,capture,joybrush";

    private RoomPicks() { }

    private static SharedPreferences kept(Context c) {
        return c.getSharedPreferences("room_picks", Context.MODE_PRIVATE);
    }

    /** In the lobby's order; may be none. */
    @NonNull public static List<HomeRoom> read(@NonNull Context c) {
        List<String> ids = Arrays.asList(kept(c).getString(CHOSEN, FIRST).split(","));
        List<HomeRoom> out = new ArrayList<>();
        for (HomeRoom r : HomeRoom.all(c)) if (ids.contains(r.id)) out.add(r);
        return out;
    }

    /** The widgets and the list get it at once. */
    public static void set(@NonNull Context c, @NonNull HomeRoom room, boolean on) {
        List<HomeRoom> now = read(c);
        StringBuilder ids = new StringBuilder();
        for (HomeRoom r : HomeRoom.values()) {
            if (r == room ? on : now.contains(r)) ids.append(ids.length() == 0 ? "" : ",").append(r.id);
        }
        kept(c).edit().putString(CHOSEN, ids.toString()).apply();
        new ShortcutsManager(c).refreshShortcuts();
        RoomsWidget.refresh(c);
    }
}
