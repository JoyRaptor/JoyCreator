package com.fadcam.ui.library;


import com.fadcam.ui.dialogkit.JoyToast;
import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.webkit.MimeTypeMap;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.FileProvider;

import com.fadcam.FLog;
import com.fadcam.R;
import com.fadcam.joyfolder.FileKind;
import com.fadcam.joyfolder.android.JoyFolderHome;
import com.fadcam.joyfolder.studio.StudioMirror;
import com.fadcam.ui.ImageViewerActivity;
import com.fadcam.ui.VideoPlayerActivity;
import com.fadcam.ui.faditor.FaditorEditorActivity;
import com.fadcam.ui.faditor.sprite.SpriteSheetEditorActivity;

import java.io.File;
import java.util.Locale;

/**
 * Where tapping a thing takes you. Every route is one the app already uses (the lobby's openers and
 * the classic Records screen's viewers); nothing here invents a new door.
 *
 * <ul>
 *   <li>Project: the Studio editor (a folder-only project is brought back into the app first,
 *       by the same restore a reinstall uses).</li>
 *   <li>Drawing: Joy Brush. Sprite sheet: Sprite Lab, on that sheet. Character: Avatar Studio.</li>
 *   <li>VisLab look: VisLab, on that look (before 10-28 it went to whichever app opens JSON).</li>
 *   <li>Recording, export, clip, sound: the app's player. Photo, image: the app's viewer.</li>
 *   <li>A .md or .txt document in the folder: Joy Creator's own editor (DOC-1c).</li>
 *   <li>Other documents, anything else that is a file: whichever app on the phone opens it.</li>
 * </ul>
 */
public final class LibraryOpener {

    private LibraryOpener() {}

    /** @return false when nothing opens it here, so the caller can show its details instead */
    public static boolean open(@NonNull Activity a, @NonNull LibraryItem it) {
        return open(a, it, null);
    }

    /**
     * For a screen that closes once the item is open (the share card, Joybot's chat): {@code after} runs when the room has
     * been started, or the person told why not; never when this returns false. A look is read through first, so a screen that
     * closed right after this call left nothing to open it (12-23).
     */
    public static boolean open(@NonNull Activity a, @NonNull LibraryItem it, @Nullable Runnable after) {
        boolean[] later = {false};
        boolean opened = open(a, it, after, later);
        if (opened && after != null && !later[0]) after.run();
        return opened;
    }

    private static boolean open(@NonNull Activity a, @NonNull LibraryItem it, @Nullable Runnable after, @NonNull boolean[] later) {
        try {
            if (it.trouble != null) {
                JoyToast.warn(a, troubleWords(a, it), Toast.LENGTH_LONG).show();
                return true;
            }
            // LIB-MESS: whatever it is, a file that has gone from the folder says so, and its card leaves the list.
            if (it.folderPath != null && it.uri != null && it.fileKind != FileKind.PLUGIN && !readable(a, it.uri)) {
                LibraryShelf.get().gone(it.key);
                return true;
            }
            if (isJsonWork(it)) {
                later[0] = true;
                openIfWhole(a, it, after);
                return true;
            }
            return openNow(a, it);
        } catch (Exception e) {
            return failed(a, it, e);
        }
    }

    /** The rooms' own files that are one piece of JSON, opened by a room that shows something else when it can't read them. */
    private static boolean isJsonWork(@NonNull LibraryItem it) {
        if (it.folderPath == null || it.uri == null) return false;
        String p = it.folderPath.toLowerCase(java.util.Locale.ROOT);
        return p.endsWith(".vis.json") || p.endsWith(".text.json") || p.endsWith(".character.json") || p.endsWith(".scene.json");
    }

    /**
     * LIB-MESS (12-23): a half-copied look or character opened its room on another one without a word (MusicScape on Sound
     * City, Avatar Studio on Topps). Read through first, off the main thread; one that is cut short says so and stays shut.
     */
    private static void openIfWhole(@NonNull Activity a, @NonNull LibraryItem it, @Nullable Runnable after) {
        final Context app = a.getApplicationContext();
        new Thread(() -> {
            boolean whole;
            try (java.io.InputStream in = app.getContentResolver().openInputStream(Uri.parse(it.uri));
                 android.util.JsonReader r = new android.util.JsonReader(new java.io.InputStreamReader(in, java.nio.charset.StandardCharsets.UTF_8))) {
                r.setLenient(true);
                r.skipValue();
                whole = true;
            } catch (Exception | StackOverflowError e) {
                FLog.w("LibraryOpener", "not whole: " + it.folderPath, e);
                whole = false;
            }
            final boolean ok = whole;
            new Handler(Looper.getMainLooper()).post(() -> {
                if (a.isFinishing()) return;
                if (!ok) {
                    JoyToast.warn(a, R.string.library_trouble_unreadable, Toast.LENGTH_LONG).show();
                } else {
                    try {
                        openNow(a, it);
                    } catch (Exception e) {
                        failed(a, it, e);
                    }
                }
                if (after != null) after.run();
            });
        }, "library-open").start();
    }

    private static boolean failed(@NonNull Activity a, @NonNull LibraryItem it, @NonNull Exception e) {
        FLog.w("LibraryOpener", "open failed for " + it.key, e);
        JoyToast.error(a, R.string.library_open_failed, Toast.LENGTH_SHORT).show();
        return true;
    }

    private static boolean openNow(@NonNull Activity a, @NonNull LibraryItem it) {
        switch (it.kind) {
            case PROJECTS:
                if (it.needsRestore) restoreThenOpen(a, it.projectId);
                else openProject(a, it.projectId);
                return true;
            case DRAWINGS:
                a.startActivity(cc.joycreator.joybrush.android.library.DrawingLibrary.openIntent(a, it.drawingFile));
                return true;
            case SPRITE_SHEETS:
                if (it.projectId == null) return openWithOtherApp(a, it);
                a.startActivity(new Intent(a, SpriteSheetEditorActivity.class)
                        .putExtra(SpriteSheetEditorActivity.EXTRA_PROJECT_ID, it.projectId)
                        .putExtra(SpriteSheetEditorActivity.EXTRA_SHEET_ID, it.partId));
                return true;
            case AVATARS:
                return openAvatar(a, it);
            default:
                if (it.fileKind == FileKind.FONT || it.fileKind == FileKind.PLUGIN) return false;
                // A Joy pack file not yet installed: the pack screen (what it holds, Install)
                if (it.folderPath != null && it.uri != null
                        && it.folderPath.toLowerCase(java.util.Locale.ROOT).endsWith(".joypack")) {
                    a.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(it.uri), a, cc.joycreator.textlab.PackOpenActivity.class)
                            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
                    return true;
                }
                FLog.i("LibraryOpener", "open " + it.key + " kind=" + it.kind + " fileKind=" + it.fileKind
                        + " path=" + it.folderPath);
                // VisLab's own looks only: a .grade.json or .caption.json is a LOOK too, and not VisLab's.
                if (it.folderPath != null && it.folderPath.toLowerCase(java.util.Locale.ROOT).endsWith(".vis.json")) {
                    a.startActivity(new Intent(a, com.fadcam.vislab.room.VisLabActivity.class)
                            .putExtra(com.fadcam.vislab.room.VisLabActivity.EXTRA_LOOK_FILE, it.folderPath));
                    return true;
                }
                // A TextLab look: the TextLab room, on that look (its words come with it).
                if (it.folderPath != null && it.folderPath.toLowerCase(java.util.Locale.ROOT).endsWith(".text.json")) {
                    a.startActivity(new Intent(a, cc.joycreator.textlab.TextLabActivity.class)
                            .putExtra(cc.joycreator.textlab.TextLabActivity.EXTRA_LOOK_FILE, it.folderPath));
                    return true;
                }
                // DOC-1c: a .md or .txt in the folder opens in Joy Creator's own editor ("Open with" stays on the sheet).
                if (it.folderPath != null && com.fadcam.joyfolder.DocText.isDoc(it.folderPath)) {
                    a.startActivity(DocEditActivity.intent(a, it.folderPath));
                    return true;
                }
                if (it.isVideo() || it.isImage() || it.isAudio()) return openMedia(a, it);
                return openWithOtherApp(a, it);
        }
    }

    /** Why a file that shows cannot be opened ({@link LibraryItem.Trouble}). */
    @NonNull
    static String troubleWords(@NonNull Context c, @NonNull LibraryItem it) {
        return c.getString(it.trouble == LibraryItem.Trouble.COPY ? R.string.library_trouble_copy : R.string.library_trouble_unreadable);
    }

    private static void openProject(@NonNull Context c, @NonNull String projectId) {
        c.startActivity(new Intent(c, FaditorEditorActivity.class)
                .putExtra(FaditorEditorActivity.EXTRA_PROJECT_ID, projectId));
    }

    /** A project only the folder has: StudioMirror's reinstall restore brings it in, then it opens. */
    private static void restoreThenOpen(@NonNull Activity a, @NonNull String projectId) {
        JoyToast.makeText(a, R.string.library_restoring, Toast.LENGTH_SHORT).show();
        final Context app = a.getApplicationContext();
        final Handler main = new Handler(Looper.getMainLooper());
        JoyFolderHome.io().execute(() -> {
            boolean ok;
            try {
                StudioMirror.restoreMissing(app, null);
                ok = new com.fadcam.ui.faditor.project.ProjectStorage(app).exists(projectId);
            } catch (Exception e) {
                FLog.w("LibraryOpener", "restore failed for " + projectId, e);
                ok = false;
            }
            final boolean done = ok;
            main.post(() -> {
                if (a.isFinishing()) return;
                if (done) openProject(a, projectId);
                else JoyToast.error(a, R.string.library_restore_failed, Toast.LENGTH_LONG).show();
            });
        });
    }

    private static boolean openAvatar(@NonNull Activity a, @NonNull LibraryItem it) {
        // the new room (job 23); it copies a classic character into the folder once and opens it there
        Intent i = new Intent(a, cc.joycreator.avatar.AvatarRoomActivity.class);
        if (it.fileKind == FileKind.CHARACTER && it.folderPath != null) {
            i.putExtra(cc.joycreator.avatar.RoomDoor.EXTRA_CHARACTER_PATH, it.folderPath);   // a character file in the folder
        } else if (it.fileKind == FileKind.SCENE && it.folderPath != null) {
            i.putExtra(cc.joycreator.avatar.RoomDoor.EXTRA_SCENE_PATH, it.folderPath);       // a scene: the room with it in hand, never "Open with"
        } else if (it.avatarDir != null) {
            i.putExtra(cc.joycreator.avatar.RoomDoor.EXTRA_LIBRARY_DIR, it.avatarDir);
        } else if (it.projectId != null) {
            i.putExtra(cc.joycreator.avatar.RoomDoor.EXTRA_PROJECT_ID, it.projectId);
            i.putExtra(cc.joycreator.avatar.RoomDoor.EXTRA_RIG_ID, it.partId);
        } else {
            return openWithOtherApp(a, it);   // a loose .avatar.json in the folder
        }
        a.startActivity(i);
        return true;
    }

    /**
     * The classic Records screen's own viewers, given exactly what it gives them: the file's own
     * link, file:// included (an explicit Intent to our own screen never leaves the app, so the
     * FileProvider detour that sharing needs would only change what the player sees).
     */
    private static boolean openMedia(@NonNull Activity a, @NonNull LibraryItem it) {
        if (it.uri == null || it.uri.isEmpty()) return false;
        // A sound always plays in Joy Creator's own player (LIB-v3, owner 12-17: never Android's "open with" chooser)
        if (it.isAudio() || (it.isVideo() && !com.fadcam.ui.player.PlayerChoice.classic(a))) {
            // Joy Creator's own player (REB-REC), given the whole card for its Joybot actions.
            if (!readable(a, it.uri)) return true;
            com.fadcam.ui.player.PlayerActivity.open(a, it, Uri.parse(it.uri));
            return true;
        }
        return openMedia(a, it.uri, it.isImage(), it.captureCategory,
                it.fileName != null ? it.fileName : it.name);
    }

    /** The same viewers for a recording or picture known only by its link (the lobby's recent cards). */
    static boolean openMedia(@NonNull Activity a, @NonNull String link, boolean image,
                             @Nullable String category, @Nullable String displayName) {
        Uri uri = Uri.parse(link);
        if (!readable(a, link)) return true;
        Intent i = new Intent(a, image ? ImageViewerActivity.class : VideoPlayerActivity.class);
        i.setData(uri);
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        if (category != null) i.putExtra("item_category", category);
        if (displayName != null) i.putExtra("item_display_name", displayName);
        a.startActivity(i);
        return true;
    }

    /**
     * A file moved or deleted outside the app used to open a blank 00:00 player (launch bug hunt A9, 11-15):
     * check it can still be read, and say so plainly when it cannot.
     */
    private static boolean readable(@NonNull Activity a, @NonNull String link) {
        try (android.content.res.AssetFileDescriptor fd = a.getContentResolver().openAssetFileDescriptor(Uri.parse(link), "r")) {
            if (fd == null) throw new java.io.FileNotFoundException(link);
            return true;
        } catch (Exception gone) {
            FLog.w("LibraryOpener", "media not readable: " + link, gone);
            JoyToast.error(a, R.string.library_file_gone, Toast.LENGTH_LONG).show();
            return false;
        }
    }

    /** "Open with...": always the system chooser, so a video never just reopens in our own player. */
    static void openWithChooser(@NonNull Context c, @NonNull LibraryItem it) {
        Uri uri = shareable(c, it.uri);
        if (uri == null) {
            JoyToast.error(c, R.string.library_file_gone, Toast.LENGTH_LONG).show();
            return;
        }
        Intent view = new Intent(Intent.ACTION_VIEW).setDataAndType(uri, mimeOf(it))
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        Intent chooser = Intent.createChooser(view, c.getString(R.string.chooser_open_with));
        if (!(c instanceof Activity)) chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            c.startActivity(chooser);
        } catch (ActivityNotFoundException e) {
            JoyToast.error(c, R.string.library_no_app, Toast.LENGTH_SHORT).show();
        }
    }

    private static boolean openWithOtherApp(@NonNull Activity a, @NonNull LibraryItem it) {
        Uri uri = shareable(a, it.uri);
        if (uri == null) return false;
        Intent view = new Intent(Intent.ACTION_VIEW).setDataAndType(uri, mimeOf(it))
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            a.startActivity(view);
        } catch (ActivityNotFoundException e) {
            JoyToast.error(a, R.string.library_no_app, Toast.LENGTH_SHORT).show();
        }
        return true;
    }

    /**
     * A link another screen or app may read: content:// as it is, file:// through the app's
     * FileProvider (a file:// link in an Intent throws on Android 7 and later).
     */
    @Nullable
    static Uri shareable(@NonNull Context c, @Nullable String uri) {
        if (uri == null || uri.isEmpty()) return null;
        Uri u = Uri.parse(uri);
        if (!"file".equals(u.getScheme()) || u.getPath() == null) return u;
        try {
            return FileProvider.getUriForFile(c, c.getPackageName() + ".provider", new File(u.getPath()));
        } catch (IllegalArgumentException e) {
            FLog.w("LibraryOpener", "no shareable link for " + uri, e);
            return null;
        }
    }

    @NonNull
    static String mimeOf(@NonNull LibraryItem it) {
        String name = it.fileName != null ? it.fileName : it.name;
        int dot = name.lastIndexOf('.');
        String ext = dot < 0 ? "" : name.substring(dot + 1).toLowerCase(Locale.ROOT);
        String m = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext);
        return m != null ? m : "*/*";
    }
}
