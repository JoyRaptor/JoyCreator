package com.fadcam;

import android.app.Application;
import android.app.ActivityManager;
import androidx.lifecycle.ProcessLifecycleOwner;
import androidx.lifecycle.LifecycleObserver;
import androidx.lifecycle.OnLifecycleEvent;
import androidx.lifecycle.Lifecycle;
import android.content.Intent;
import android.content.ComponentName;

public class FadCamApplication extends Application implements LifecycleObserver {
    /** Before anything of the app runs, content providers too: any process but the app's own only visits the Joy Creator folder. */
    @Override
    protected void attachBaseContext(android.content.Context base) {
        super.attachBaseContext(base);
        com.fadcam.joyfolder.android.JoyFolderHome.guest = !com.fadcam.utils.AppProcess.isMain(base);
    }

    @Override
    public void onCreate() {
        super.onCreate();
        cc.joycreator.joybrush.android.JoyBrushAssets.install(this);   // papers/grains from the Play asset pack when the jar has none
        com.fadcam.perf.StartClock.begin(this);                  // how long a person waits, for the timing script (debug builds, off unless asked)
        com.fadcam.ui.AppLanguage.onAppStart(this);              // the language picked in the app, for every screen
        cc.joycreator.crash.CrashCatcher.install(this);           // CRASH-1: keep a crash as a scrubbed report
        cc.joycreator.crash.CrashOffer.install(this);             // ...offered on the next launch: opt-in, every time
        Log.init(this);                                          // the debug log, if the person switched it on
        com.fadcam.ui.faditor.audio.VoiceCleanService.install(this); // VOX-1g: a voice clean-up keeps the app in the foreground
        com.fadcam.ui.faditor.util.HoverLabels.installEverywhere(this);
        cc.joycreator.rooms.RoomWatch.install(this);             // never two editors on one project, whichever way they opened
        com.fadcam.ui.window.DarkBars.install(this);             // no pale strip at the bottom of the Note 9
        com.fadcam.ui.library.LibraryArrivals.install(this);   // LIB-x2: a finished export shows in the Library at once
        com.fadcam.ui.dialogkit.JoyToast.watchScreens(this);  // LIB-x1: a recording's notice knows which screen is up
        com.fadcam.ui.lobby.arrival.DialogFlight.install();      // Joybot flies out of his button into big pop-ups
        com.fadcam.ui.joybot.JoybotRecords.install(this);        // Joybot is red while something is being recorded
        com.fadcam.ui.dialogkit.JoyBrushPopups.install();        // JoyBrush's messages and questions draw through the kit
        com.fadcam.ui.faditor.ai.JoyBrushRoomChatHost.install();   // JBR-d: Joybot's chat inside JoyBrush (RoomChat)
        cc.joycreator.joybrush.android.JoyBrushEvents.setOnDrawn(() ->   // BOT5-d: a first drawing ever, Joybot shows off
                com.fadcam.ui.lobby.JoybotFirsts.reached(this, com.fadcam.ui.lobby.JoybotFirsts.FIRST_DRAWING));
        com.fadcam.ui.dialogkit.KitSheet.install(this);          // every slide-up sheet wears the kit's card
        // FILE-b: a caption style saved in Studio gets its copy in the Joy Creator folder (hook, so the JVM suite stays Android-free)
        com.fadcam.ui.faditor.transcript.CaptionStyleStore.setFolderMirror(
                new com.fadcam.ui.faditor.transcript.CaptionStyleStore.FolderMirror() {
                    @Override public void saved(@androidx.annotation.NonNull android.content.Context app,
                                                @androidx.annotation.NonNull String id, String label,
                                                @androidx.annotation.NonNull String json) {
                        com.fadcam.joyfolder.studio.SuppliesFolderCopy.captionStyleSaved(app, id, label, json);
                    }
                    @Override public void deleted(@androidx.annotation.NonNull android.content.Context app,
                                                  @androidx.annotation.NonNull String id) {
                        com.fadcam.joyfolder.studio.SuppliesFolderCopy.captionStyleDeleted(app, id);
                    }
                });
        cc.joycreator.textlab.JoyBrushTextLooks.install();       // JoyBrush's Text tool draws with TextLab's looks
        com.fadcam.fadrec.ui.JoyBrushScreenRecorder.install();   // EVD-i: JoyBrush's record row uses Capture's screen recorder
        com.fadcam.ui.faditor.util.JoyBrushFilms.install();   // JB-TIMELAPSE: JoyBrush saves a time-lapse as a video
        com.fadcam.fadrec.ui.annotation.ScreenDrawingReader.install();   // FLD-f: JoyBrush opens copies of screen drawings
        if (com.fadcam.utils.AppProcess.isMain(this)) onceAtStart();
        ProcessLifecycleOwner.get().getLifecycle().addObserver(this);
    }

    /** Chores of the app itself. An export's own process ran them too, over the same files at the same moment. */
    private void onceAtStart() {
        new Thread(() -> com.fadcam.ui.faditor.ai.AiKey.onStart(this), "ai-key-start").start();   // a key an older version left unlocked: locked away or removed
        cc.joycreator.quiet.OldReports.onAppStart(this);         // usage reports an older version still kept: deleted once, before any detector
        cc.joycreator.record.AfterKill.onAppStart(this);         // a take the app died in: it no longer says it films
        com.fadcam.services.EmptyTake.onAppStart(this);          // a take the app died in before any film was written
        cc.joycreator.foldergone.GoneLook.onAppStart(this);      // FOLDER-delete: first on the folder's thread, before anything is written there
        com.fadcam.ui.library.LibraryArrivals.onAppStart(this);  // LIB-indexrace: an export that ended while the app was closed goes on the folder's list
        com.fadcam.ui.trash.TrashSweep.onAppStart(this);         // the Trash rule runs even if nobody opens the Trash
        com.fadcam.joyfolder.android.PresetMirror.onAppStart(this); // P084: presets meet the folder's; missing settings come back
    }

    @Override
    public void onTrimMemory(int level) {
        super.onTrimMemory(level);
        if (com.fadcam.utils.MemoryTrim.shouldTrim(level)) {
            com.fadcam.utils.MemoryTrim.trimAll(level);
        }
    }

    @Override
    public void onLowMemory() {
        super.onLowMemory();
        com.fadcam.utils.MemoryTrim.trimAll(android.content.ComponentCallbacks2.TRIM_MEMORY_COMPLETE);
    }

    @OnLifecycleEvent(Lifecycle.Event.ON_STOP)
    public void onAppBackgrounded() {
        cc.joycreator.foldergone.GoneLook.onBehind();
        com.fadcam.joyfolder.android.PresetMirror.onAppBackground(this); // P084: settings (allow-list only) into the folder
        // App is in background, reset AppLock session
        SharedPreferencesManager.getInstance(this).setAppLockSessionUnlocked(false);
        Intent intent = new Intent(this, com.fadcam.services.RecordingService.class);
        intent.setAction("ACTION_APP_BACKGROUND");
        tell(intent);
    }

    @OnLifecycleEvent(Lifecycle.Event.ON_START)
    public void onAppForegrounded() {
        cc.joycreator.foldergone.GoneLook.onFront(this);         // FOLDER-delete: what was deleted meanwhile, whatever screen opens
        // Don't send it for TextEditorActivity, TransparentPermissionActivity, etc.
        // which are transparent/standalone and shouldn't wake up the main app
        
        // Get the currently focused activity
        ActivityManager am = (ActivityManager) getSystemService(ACTIVITY_SERVICE);
        if (am != null) {
            java.util.List<ActivityManager.RunningTaskInfo> tasks = am.getRunningTasks(1);
            if (!tasks.isEmpty()) {
                ComponentName topActivity = tasks.get(0).topActivity;
                if (topActivity != null) {
                    String activityClassName = topActivity.getClassName();
                    
                    // Only send ACTION_APP_FOREGROUND for MainActivity (camera) or FadRecHomeFragment
                    // Skip for transparent activities like TextEditorActivity, TransparentPermissionActivity
                    boolean isRecordingRelated = activityClassName.contains("MainActivity") || 
                                               activityClassName.contains("FadRecHomeActivity") ||
                                               activityClassName.contains("RecordingActivity");
                    
                    if (isRecordingRelated) {
                        Intent intent = new Intent(this, com.fadcam.services.RecordingService.class);
                        intent.setAction("ACTION_APP_FOREGROUND");
                        tell(intent);
                    }
                    return;
                }
            }
        }
        
        // Fallback: send the broadcast anyway (error case)
        Intent intent = new Intent(this, com.fadcam.services.RecordingService.class);
        intent.setAction("ACTION_APP_FOREGROUND");
        tell(intent);
    }

    /**
     * Tell the recorder the app came forward or went away. Android 8 and later refuse to start a
     * service once the system counts the app as in the background (the screen locking as the app
     * opens is enough), and that refusal used to close the whole app. Nothing is recording in that
     * case that this message could help, so it is simply not sent.
     */
    private void tell(Intent intent) {
        // Only a recorder that is up has a preview to let go of or take back. Starting one just to tell it cost the opening
        // 0.13 s on the Note 9 and, with the place kept in films, set the phone's GPS going in every room (FIRST10-a).
        if (!com.fadcam.utils.ServiceUtils.isServiceRunning(this, com.fadcam.services.RecordingService.class)) return;
        try {
            startService(intent);
        } catch (IllegalStateException | SecurityException refused) {
            android.util.Log.w("FadCamApplication", "recorder not told: " + intent.getAction(), refused);
        }
    }
}
