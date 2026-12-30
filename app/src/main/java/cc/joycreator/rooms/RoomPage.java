package cc.joycreator.rooms;

import android.content.Context;
import android.content.Intent;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.MainActivity;
import com.fadcam.R;
import com.fadcam.ui.library.LibraryFragment;
import com.fadcam.ui.library.LibraryKind;

/** Two rooms are pages of the app's main screen: Capture, and Studio while there is no project. Opened by an icon, Back leaves. */
public final class RoomPage {
    static final int CAPTURE = 0;
    private static final String EXTRA = "room_page";

    private RoomPage() { }

    @NonNull static Intent intent(@NonNull Context c, @NonNull HomeRoom room) {
        return new Intent(c, MainActivity.class).putExtra(EXTRA, room.id);
    }

    @Nullable private static HomeRoom of(MainActivity m) {
        return m.getIntent() == null ? null : HomeRoom.of(m.getIntent().getStringExtra(EXTRA));
    }

    /** The page the main screen begins on. */
    public static int first(@NonNull MainActivity m) {
        return of(m) == HomeRoom.CAPTURE ? CAPTURE : MainActivity.TAB_LOBBY;
    }

    /** The rest of the room, once the first page is there. Only on a new start. */
    public static void begin(@NonNull MainActivity m) {
        HomeRoom room = of(m);
        if (room == HomeRoom.STUDIO) {
            LibraryFragment.open(m, LibraryKind.PROJECTS, true);
            View over = m.findViewById(R.id.overlay_fragment_container);
            over.animate().cancel();
            over.setAlpha(1f);              // at once: the lobby is under it
        } else if (room == HomeRoom.CAPTURE && !m.captureReady()) {
            m.getWindow().getDecorView().post(() -> {
                if (!m.isFinishing()) m.askForCapture(() -> { });
            });
        }
    }

    /** Back, with nothing lying over the page. */
    public static boolean leave(@NonNull MainActivity m) {
        if (m.getCurrentFragmentPosition() != CAPTURE) return false;
        if (of(m) == HomeRoom.CAPTURE) {
            m.finish();
            return true;
        }
        return RoomWatch.leadsHome(m) && m.moveTaskToBack(true);
    }

    /** Back, with the Library lying over it and nothing over the Library. */
    public static boolean leaveOverlay(@NonNull MainActivity m) {
        if (of(m) != HomeRoom.STUDIO || m.getSupportFragmentManager().getBackStackEntryCount() > 1
                || !(m.getSupportFragmentManager().findFragmentById(R.id.overlay_fragment_container) instanceof LibraryFragment)) return false;
        m.finish();
        return true;
    }
}
