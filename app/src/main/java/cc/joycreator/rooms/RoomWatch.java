package cc.joycreator.rooms;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.Application;
import android.content.ComponentName;
import android.content.Intent;
import android.os.Bundle;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.MainActivity;

import java.util.ArrayList;
import java.util.List;

/**
 * Which of the app's screens are open. A room opened by its icon stands apart from the app (a task of its own, so Back
 * leads home), and two editors holding one project would save over each other: so an icon brings back the room that is
 * open, and a room opened in the app closes the one an icon opened. Main thread only.
 */
public final class RoomWatch implements Application.ActivityLifecycleCallbacks {
    private static final List<Activity> OPEN = new ArrayList<>();
    /** In the app's own task and brought forward by an icon: leaving it leads home, not to what lies under it. */
    private static final List<Activity> LEADS_HOME = new ArrayList<>();

    private RoomWatch() { }

    public static void install(@NonNull Application app) {
        app.registerActivityLifecycleCallbacks(new RoomWatch());
    }

    // ── what is open ────────────────────────────────────────────────────────

    /** Brings {@code room} forward if it is open anywhere, as it was left. */
    static boolean forward(@NonNull HomeRoom room, @NonNull Activity door) {
        Activity its = null, inApp = null, step = null;
        for (Activity a : OPEN) {
            if (a == door || a.isFinishing()) continue;
            boolean own = roomOf(a) == room;
            boolean is = a.getClass() == room.screen
                    && (own || !(a instanceof MainActivity) || ((MainActivity) a).getCurrentFragmentPosition() == RoomPage.CAPTURE);
            if (own && is) its = a;
            else if (is) inApp = a;
            else if (own) step = a;         // the intro, the folder step, or a door still opening
        }
        if (its != null) {
            toFront(its);
            return true;
        }
        if (inApp != null) {
            toFront(inApp);
            if (!onTop(inApp)) inApp.startActivity(new Intent(inApp, inApp.getClass()).addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT));
            if (!inDoorTask(inApp) && !LEADS_HOME.contains(inApp)) LEADS_HOME.add(inApp);
            return true;
        }
        if (step != null) toFront(step);
        return step != null;
    }

    /** Takes away what an icon of this room left among the recent apps when the phone closed the app. */
    static void forget(@NonNull HomeRoom room, @NonNull Activity door) {
        for (ActivityManager.AppTask t : tasks(door)) {
            ActivityManager.RecentTaskInfo i = info(t);
            if (i == null || roomOf(i) != room) continue;
            boolean open = i.persistentId == door.getTaskId();
            for (Activity a : OPEN) open |= a.getTaskId() == i.persistentId;
            if (!open) t.finishAndRemoveTask();
        }
    }

    @Nullable static Activity other(@NonNull Class<? extends Activity> screen, @NonNull Activity than) {
        for (Activity a : OPEN) if (a != than && a.getClass() == screen && !a.isFinishing()) return a;
        return null;
    }

    static boolean inDoorTask(@NonNull Activity a) {
        return roomOf(a) != null;
    }

    static void toFront(@NonNull Activity a) {
        for (ActivityManager.AppTask t : tasks(a)) {
            ActivityManager.RecentTaskInfo i = info(t);
            if (i != null && i.persistentId == a.getTaskId()) t.moveToFront();
        }
    }

    private static boolean onTop(Activity a) {
        for (ActivityManager.AppTask t : tasks(a)) {
            ActivityManager.RecentTaskInfo i = info(t);
            if (i != null && i.persistentId == a.getTaskId()) return a.getComponentName().equals(i.topActivity);
        }
        return false;
    }

    /** The room whose icon began the task {@code a} is in; null in the app's own. */
    @Nullable private static HomeRoom roomOf(Activity a) {
        for (ActivityManager.AppTask t : tasks(a)) {
            ActivityManager.RecentTaskInfo i = info(t);
            if (i != null && i.persistentId == a.getTaskId()) return roomOf(i);
        }
        return null;
    }

    @Nullable private static HomeRoom roomOf(ActivityManager.RecentTaskInfo i) {
        ComponentName first = i.baseIntent.getComponent();
        return first != null && RoomIconActivity.class.getName().equals(first.getClassName()) ? HomeRoom.of(i.baseIntent) : null;
    }

    private static List<ActivityManager.AppTask> tasks(Activity a) {
        return a.getSystemService(ActivityManager.class).getAppTasks();
    }

    @Nullable private static ActivityManager.RecentTaskInfo info(ActivityManager.AppTask t) {
        try {
            return t.getTaskInfo();
        } catch (IllegalArgumentException e) {
            return null;                    // it went away in between
        }
    }

    /** True once: the page an icon brought forward is being left, and that leads home. */
    static boolean leadsHome(@NonNull Activity a) {
        return LEADS_HOME.remove(a);
    }

    // ── keeping one of each ─────────────────────────────────────────────────

    /** Before {@code a} reads its project: it has not yet, this is the first thing its start does. */
    private static void onlyOne(Activity a) {
        if (a instanceof MainActivity || !isRoom(a)) return;
        for (Activity b : new ArrayList<>(OPEN)) {
            if (b != a && b.getClass() == a.getClass() && !b.isFinishing() && b.getTaskId() != a.getTaskId()
                    && (inDoorTask(a) || inDoorTask(b))) b.finish();      // put away before this, so its work is saved
        }
    }

    private static boolean isRoom(Activity a) {
        for (HomeRoom r : HomeRoom.values()) if (r.screen == a.getClass()) return true;
        return false;
    }

    @Override public void onActivityCreated(@NonNull Activity a, @Nullable Bundle state) {
        OPEN.add(a);
        onlyOne(a);
    }

    @Override public void onActivityPaused(@NonNull Activity a) {
        if (a.isFinishing() && leadsHome(a)) a.moveTaskToBack(true);
    }

    @Override public void onActivityDestroyed(@NonNull Activity a) {
        OPEN.remove(a);
        LEADS_HOME.remove(a);
    }

    @Override public void onActivityStarted(@NonNull Activity a) { }
    @Override public void onActivityResumed(@NonNull Activity a) { }
    @Override public void onActivityStopped(@NonNull Activity a) { }
    @Override public void onActivitySaveInstanceState(@NonNull Activity a, @NonNull Bundle out) { }
}
