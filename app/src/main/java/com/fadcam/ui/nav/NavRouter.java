package com.fadcam.ui.nav;

import android.content.Context;
import android.content.Intent;

import androidx.annotation.NonNull;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentActivity;

import com.fadcam.FLog;
import com.fadcam.MainActivity;
import com.fadcam.ui.library.LibraryFragment;
import com.fadcam.ui.library.LibraryGlance;
import com.fadcam.ui.library.LibraryItem;
import com.fadcam.ui.library.LibraryKind;
import com.fadcam.ui.settingshub.SettingsHubFragment;
import com.fadcam.ui.settingshub.SettingsKey;
import com.fadcam.ui.settingshub.SettingsLinks;

/**
 * Goes where a palette row or a fan child points (DR2-e), through the doors each place already
 * has: the lobby's own room routes, the Settings hub's rows, the Library's opener. Nothing here
 * knows how to open a room or a file itself, so the palette and the fan can never drift from the
 * marquee, the hub or the Library.
 */
public final class NavRouter {

    /** The lobby's room doors: the same routes its marquee words and its New button take. */
    public interface Rooms {
        /** @param roomKey the room's launch key ("room_studio"); @param makeNew start something new there */
        void openRoom(@NonNull String roomKey, boolean makeNew);
    }

    private static final String TAG = "NavRouter";

    private NavRouter() {}

    /** False for a target the launch list hides (its room is off the dial), so it is never offered. */
    public static boolean available(@NonNull Context c, @NonNull NavTarget t) {
        String room = null;
        switch (t.type) {
            case ROOM: case NEW: room = t.arg; break;
            case TAB:
                if (t.tab() == 0) room = "room_capture";
                break;
            default: break;
        }
        return room == null || "room_studio".equals(room) || !com.fadcam.launch.LaunchGate.hidden(c, room);
    }

    /** Go. {@code host} is the lobby: Settings sheets open over it and its rooms route through {@code rooms}. */
    public static void go(@NonNull Fragment host, @NonNull Rooms rooms, @NonNull NavTarget t) {
        FragmentActivity a = host.getActivity();
        if (a == null || !host.isAdded()) return;
        try {
            switch (t.type) {
                case ROOM:  rooms.openRoom(t.arg, false); break;
                case NEW:   rooms.openRoom(t.arg, true); break;
                case TAB:
                    if (a instanceof MainActivity) {
                        // Capture asks for the camera and microphone on the way in, as the lobby's own route does.
                        if (t.tab() == 0) ((MainActivity) a).openCapture();
                        else ((MainActivity) a).switchFragment(t.tab(), true);
                    }
                    break;
                case SETTING:
                    SettingsLinks.open(host, SettingsKey.valueOf(t.arg));
                    break;
                case SETTINGS_AT:
                    if (t.arg.isEmpty()) SettingsHubFragment.open(a, false);
                    else SettingsHubFragment.openAt(a, SettingsKey.valueOf(t.arg));
                    break;
                case LIBRARY:
                    if (t.arg.isEmpty()) LibraryFragment.open(a, false);
                    else LibraryFragment.open(a, LibraryKind.valueOf(t.arg), false);
                    break;
                case LIBRARY_SEARCH:
                    LibraryFragment.search(a, t.arg);
                    break;
                case TRASH:
                    com.fadcam.ui.trash.RecentlyDeletedFragment.open(a, t.arg);
                    break;
                case WORK:
                    if (t.payload instanceof LibraryItem) LibraryGlance.open(a, (LibraryItem) t.payload);
                    break;
                case JOYBOT:
                    a.startActivity(new Intent(a, com.fadcam.ui.faditor.ai.ChatAssistantActivity.class)
                            .putExtra(com.fadcam.ui.faditor.ai.ChatAssistantActivity.EXTRA_ROOM, "LOBBY"));
                    break;
                default:
                    break;
            }
        } catch (RuntimeException e) {
            // A row that cannot open must never close the app; the lobby stays as it was.
            FLog.w(TAG, "could not open " + t, e);
        }
    }
}
