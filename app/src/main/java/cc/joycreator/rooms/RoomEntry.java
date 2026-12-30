package cc.joycreator.rooms;

import android.app.Activity;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.FLog;
import com.fadcam.ui.faditor.FaditorEditorActivity;
import com.fadcam.ui.faditor.project.ProjectStorage;
import com.fadcam.ui.faditor.sprite.SpriteSheetEditorActivity;
import com.fadcam.ui.library.LibraryGlance;
import com.fadcam.ui.library.LibraryItem;
import com.fadcam.vislab.room.VisLabActivity;

import java.util.List;
import java.util.function.Consumer;
import java.util.function.Function;

import cc.joycreator.avatar.AvatarLobbyHero;
import cc.joycreator.avatar.AvatarRoomActivity;
import cc.joycreator.joybrush.android.library.DrawingLibrary;
import cc.joycreator.joybrush.android.picture.NewDrawingActivity;
import cc.joycreator.textlab.TextLabActivity;
import cc.joycreator.textlab.TlLobbyHero;

/** Into a room as a tap on it in the lobby goes: the last thing made there, or a new one. */
final class RoomEntry {
    /** A big folder takes longer to read than anyone waits; then the newest found so far. */
    private static final long LONGEST_READ_MS = 2500;

    private RoomEntry() { }

    /** @param done runs once the room has been started */
    static void open(@NonNull Activity from, @NonNull HomeRoom room, @NonNull Runnable done) {
        switch (room) {
            case STUDIO:
                studio(from, done);
                return;
            case CAPTURE:
                start(from, RoomPage.intent(from, room), done);
                return;
            case SPRITES:
                newest(from, g -> g.newestSheet, () -> new Intent(from, SpriteSheetEditorActivity.class)
                        .putExtra(SpriteSheetEditorActivity.EXTRA_NEW_PROJECT, true), done);
                return;
            case AVATAR:
                AvatarLobbyHero.Shown last = AvatarLobbyHero.read(from);
                if (last != null) start(from, last.intent(from), done);
                else newest(from, g -> g.newestCharacter, () -> new Intent(from, AvatarRoomActivity.class), done);
                return;
            case VIZ:
                start(from, new Intent(from, VisLabActivity.class), done);
                return;
            case TEXTLAB:
                TlLobbyHero.Shown look = TlLobbyHero.read(from);
                Intent text = new Intent(from, TextLabActivity.class);
                if (look != null && !look.key.isEmpty()) text.putExtra(TextLabActivity.EXTRA_LOOK_ID, look.key);
                start(from, text, done);
                return;
            case JOYBRUSH:
                String file = DrawingLibrary.lastOpened(from);
                start(from, file == null ? NewDrawingActivity.intent(from) : DrawingLibrary.openIntent(from, file), done);
        }
    }

    private static void start(Activity from, Intent room, Runnable done) {
        from.startActivity(room);
        done.run();
    }

    /** The newest project; with none, the Library's projects with a new one begun, as the lobby's "Start one". */
    private static void studio(Activity from, Runnable done) {
        new Thread(() -> {
            String id = null;
            try {
                List<ProjectStorage.ProjectSummary> all = new ProjectStorage(from.getApplicationContext()).listProjects();
                if (all != null && !all.isEmpty()) id = all.get(0).id;
            } catch (RuntimeException e) {
                FLog.w("Rooms", "the projects were not read", e);
            }
            String newest = id;
            from.runOnUiThread(() -> {
                if (from.isFinishing()) return;
                start(from, newest == null ? RoomPage.intent(from, HomeRoom.STUDIO)
                        : new Intent(from, FaditorEditorActivity.class).putExtra(FaditorEditorActivity.EXTRA_PROJECT_ID, newest), done);
            });
        }, "room-icon").start();
    }

    /** The newest thing of the Library's, opened as a tap on its card opens it; with none, {@code fresh}. */
    private static void newest(Activity from, Function<LibraryGlance.Glance, LibraryItem> which, java.util.function.Supplier<Intent> fresh, Runnable done) {
        LibraryGlance glance = new LibraryGlance(from);
        Handler main = new Handler(Looper.getMainLooper());
        LibraryItem[] best = {null};
        boolean[] gone = {false};
        Consumer<LibraryItem> go = item -> {
            if (gone[0] || from.isFinishing()) return;
            gone[0] = true;
            glance.cancel();
            if (item == null || !LibraryGlance.open(from, item, done)) start(from, fresh.get(), done);
        };
        glance.load(g -> {
            best[0] = which.apply(g);
            if (g.count >= 0) go.accept(best[0]);
        });
        main.postDelayed(() -> go.accept(best[0]), LONGEST_READ_MS);
    }
}
