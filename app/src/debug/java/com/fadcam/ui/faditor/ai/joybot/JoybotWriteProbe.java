package com.fadcam.ui.faditor.ai.joybot;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.net.Uri;

import com.fadcam.FLog;
import com.fadcam.ui.faditor.ai.AIChatState;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.project.ProjectStorage;
import com.fadcam.ui.faditor.sprite.SpriteSheet;

import java.io.File;
import java.io.FileOutputStream;
import java.util.UUID;

/**
 * DEBUG BUILDS ONLY. Lets an emulator script make Joybot's writes without a model (the cloud has none), through the
 * same path his tools use, while a room stays in front: a broadcast, so nothing comes over the room and pauses it.
 *
 * <pre>
 * adb shell am broadcast -n com.fadcam.beta/com.fadcam.ui.faditor.ai.joybot.JoybotWriteProbe -e do seed
 *     (a project with a 4 x 4 sprite sheet, opened in SpriteLab; logs "PROBE seeded project=... sheet=...")
 * ... -e do sheetname -e project_id P -e name N -e request R
 *     (JoybotStorage: the sheet renamed as one of his writes; R groups writes into one undo step)
 * ... -e do tool -e tool vislab_pick_look -e args '{"name":"..."}' -e request R
 *     (an app-wide Joybot tool, AppActions.execute)
 * ... -e do studiotool -e tool make_voiceover -e args '{"text":"..."}' [-e project_id P]
 *     (a Studio tool on a project, a new empty one when no id; logs the result and every audio clip with its file)
 * ... -e do watch    (from now on, remember the screen in front; send before opening a room)
 * ... -e do joybot   (press Joybot's button on the screen in front, as a finger would)
 * ... -e do state    (the screen in front, whether the chat stands inside it, the panel's and his button's place)
 * ... -e do press -e label 'Open the editor'   (press the shown view with this hover label or text, as a finger would)
 * ... -e do views    (every shown view with a hover label, and the VisLab picture and drawer, with places)
 * ... -e do select -e id ITEM   (Studio: select the timeline item with this id, as a tap on its bar would)
 * </pre>
 * The last three need no screen reading: a room that draws all the time (VisLab, TextLab) never lets uiautomator
 * read it. Results: {@code adb logcat -s JoybotProbe}.
 */
public final class JoybotWriteProbe extends BroadcastReceiver {

    private static final String TAG = "JoybotProbe";

    @Override
    public void onReceive(Context context, Intent intent) {
        final Context app = context.getApplicationContext();
        final String what = intent.getStringExtra("do");
        final PendingResult done = goAsync();
        new Thread(() -> {
            try {
                if ("watch".equals(what)) watch(app);
                else if ("joybot".equals(what)) onMain(JoybotWriteProbe::pressJoybot);
                else if ("state".equals(what)) onMain(JoybotWriteProbe::state);
                else if ("press".equals(what)) {
                    final String label = intent.getStringExtra("label");
                    onMain(() -> press(label));
                } else if ("views".equals(what)) onMain(JoybotWriteProbe::views);
                else if ("select".equals(what)) {
                    final String id = intent.getStringExtra("id");
                    onMain(() -> select(id));
                }
                else if ("seed".equals(what)) seed(app);
                else if ("sheetname".equals(what)) sheetName(app, intent);
                else if ("tool".equals(what)) tool(app, intent);
                else if ("studiotool".equals(what)) studioTool(app, intent);
                else FLog.w(TAG, "PROBE unknown do=" + what);
            } catch (Throwable t) {
                FLog.e(TAG, "PROBE failed: " + what, t);
            } finally {
                done.finish();
            }
        }, "joybot-probe").start();
    }

    private static volatile java.lang.ref.WeakReference<android.app.Activity> front = new java.lang.ref.WeakReference<>(null);
    private static boolean watching;

    private static synchronized void watch(Context app) {
        if (watching || !(app instanceof android.app.Application)) { FLog.i(TAG, "PROBE watching"); return; }
        watching = true;
        ((android.app.Application) app).registerActivityLifecycleCallbacks(new android.app.Application.ActivityLifecycleCallbacks() {
            @Override public void onActivityResumed(android.app.Activity a) { front = new java.lang.ref.WeakReference<>(a); }
            @Override public void onActivityCreated(android.app.Activity a, android.os.Bundle b) { }
            @Override public void onActivityStarted(android.app.Activity a) { }
            @Override public void onActivityPaused(android.app.Activity a) { }
            @Override public void onActivityStopped(android.app.Activity a) { }
            @Override public void onActivitySaveInstanceState(android.app.Activity a, android.os.Bundle b) { }
            @Override public void onActivityDestroyed(android.app.Activity a) { }
        });
        FLog.i(TAG, "PROBE watching");
    }

    /** Runs {@code r} on the main thread and waits for it (up to a minute: a busy room answers late, never not at all). */
    private static void onMain(Runnable r) throws InterruptedException {
        java.util.concurrent.CountDownLatch done = new java.util.concurrent.CountDownLatch(1);
        new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> { try { r.run(); } finally { done.countDown(); } });
        if (!done.await(60, java.util.concurrent.TimeUnit.SECONDS)) FLog.w(TAG, "PROBE main thread did not answer in 60 s");
    }

    @androidx.annotation.Nullable
    private static android.view.View joybotButton(android.view.View v) {
        if (com.fadcam.ui.lobby.arrival.JoybotOpen.BUTTON_TAG.equals(v.getTag()) && v.isShown()) return v;
        if (v instanceof android.view.ViewGroup) {
            android.view.ViewGroup g = (android.view.ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                android.view.View hit = joybotButton(g.getChildAt(i));
                if (hit != null) return hit;
            }
        }
        return null;
    }

    private static void pressJoybot() {
        android.app.Activity a = front.get();
        android.view.View b = a != null && a.getWindow() != null ? joybotButton(a.getWindow().getDecorView()) : null;
        FLog.i(TAG, "PROBE joybot pressed=" + (b != null && b.performClick()) + " in " + (a != null ? a.getClass().getSimpleName() : "nothing"));
    }

    private static void state() {
        android.app.Activity a = front.get();
        if (a == null || a.getWindow() == null) { FLog.i(TAG, "PROBE state: nothing in front (send do=watch first)"); return; }
        android.view.View decor = a.getWindow().getDecorView();
        android.view.View chat = decor.findViewById(com.fadcam.R.id.chat_reveal);
        android.view.View b = joybotButton(decor);
        FLog.i(TAG, "PROBE state front=" + a.getClass().getSimpleName() + " resumed=" + !a.isFinishing()
                + " window=" + decor.getWidth() + "x" + decor.getHeight()
                + " chatInRoom=" + (chat != null && chat.isShown()) + " panel=" + rect(chat)
                + " chatActive=" + AIChatState.chatActive + " joybotButton=" + rect(b));
    }

    private static void press(@androidx.annotation.Nullable String label) {
        android.app.Activity a = front.get();
        android.view.View hit = a == null || label == null || a.getWindow() == null ? null
                : labelled(a.getWindow().getDecorView(), label);
        android.view.View target = hit;
        while (target != null && !target.hasOnClickListeners() && target.getParent() instanceof android.view.View) {
            target = (android.view.View) target.getParent();
        }
        FLog.i(TAG, "PROBE press '" + label + "' pressed=" + (target != null && target.performClick()) + " at " + rect(hit));
    }

    /** The first shown view whose hover label or text is exactly {@code label}. */
    @androidx.annotation.Nullable
    private static android.view.View labelled(android.view.View v, String label) {
        if (!v.isShown()) return null;
        if (label.contentEquals(String.valueOf(v.getContentDescription()))
                || v instanceof android.widget.TextView && label.contentEquals(((android.widget.TextView) v).getText())) return v;
        if (v instanceof android.view.ViewGroup) {
            android.view.ViewGroup g = (android.view.ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                android.view.View hit = labelled(g.getChildAt(i), label);
                if (hit != null) return hit;
            }
        }
        return null;
    }

    /** Studio: select one timeline item by id (a title, sprite or picture-in-picture), as a tap on its bar would. */
    private static void select(@androidx.annotation.Nullable String id) {
        android.app.Activity a = front.get();
        com.fadcam.ui.faditor.timeline.EditorTimelineView tl = a == null || a.getWindow() == null ? null
                : timeline(a.getWindow().getDecorView());
        if (tl != null) tl.selectLayerItemById(id);
        FLog.i(TAG, "PROBE select '" + id + "' selected=" + (tl != null ? tl.getSelectedLayerItemId() : "no timeline"));
    }

    @androidx.annotation.Nullable
    private static com.fadcam.ui.faditor.timeline.EditorTimelineView timeline(android.view.View v) {
        if (v instanceof com.fadcam.ui.faditor.timeline.EditorTimelineView) return (com.fadcam.ui.faditor.timeline.EditorTimelineView) v;
        if (v instanceof android.view.ViewGroup) {
            android.view.ViewGroup g = (android.view.ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                com.fadcam.ui.faditor.timeline.EditorTimelineView t = timeline(g.getChildAt(i));
                if (t != null) return t;
            }
        }
        return null;
    }

    private static void views() {
        android.app.Activity a = front.get();
        if (a == null || a.getWindow() == null) { FLog.i(TAG, "PROBE view: nothing in front"); return; }
        views(a.getWindow().getDecorView());
    }

    private static void views(android.view.View v) {
        if (!v.isShown() || v.getAlpha() == 0f) return;
        String kind = v.getClass().getSimpleName();
        boolean room = kind.equals("VisTextureView") || kind.equals("KnobPanel") || kind.equals("LookStrip") || kind.equals("SlantRow");
        if (room || v.getContentDescription() != null) {
            String scale = "";
            if (kind.equals("VisTextureView") && v.getParent() instanceof android.view.View) {
                scale = " size=" + v.getWidth() + "x" + v.getHeight() + " scale=" + ((android.view.View) v.getParent()).getScaleX();
            }
            String d = String.valueOf(v.getContentDescription());
            FLog.i(TAG, "PROBE view " + kind + " " + rect(v) + scale + (v.getContentDescription() == null ? ""
                    : " '" + (d.length() > 40 ? d.substring(0, 40) : d) + "'"));
        }
        if (v instanceof android.view.ViewGroup && !kind.equals("LookStrip")) {
            android.view.ViewGroup g = (android.view.ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) views(g.getChildAt(i));
        }
    }

    private static String rect(@androidx.annotation.Nullable android.view.View v) {
        if (v == null) return "none";
        int[] at = new int[2];
        v.getLocationOnScreen(at);
        return "[" + at[0] + "," + at[1] + "," + (at[0] + v.getWidth()) + "," + (at[1] + v.getHeight()) + "]";
    }

    private static void seed(Context app) throws Exception {
        ProjectStorage storage = new ProjectStorage(app);
        FaditorProject p = new FaditorProject("Beside test");
        File assets = new File(storage.projectDir(p.getId()), "assets");
        if (!assets.exists() && !assets.mkdirs()) FLog.w(TAG, "PROBE could not make " + assets);
        File png = new File(assets, "sheet-" + UUID.randomUUID() + ".png");
        Bitmap b = Bitmap.createBitmap(256, 256, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        for (int i = 0; i < 16; i++) {
            paint.setColor(Color.HSVToColor(new float[]{i * 22f, .7f, .95f}));
            float x = (i % 4) * 64f, y = (i / 4) * 64f;
            c.drawCircle(x + 32f, y + 32f, 12f + i, paint);
        }
        try (FileOutputStream out = new FileOutputStream(png)) {
            b.compress(Bitmap.CompressFormat.PNG, 100, out);
        }
        b.recycle();
        SpriteSheet sheet = SpriteSheet.create("Probe sheet", Uri.fromFile(png).toString());
        sheet.setGrid(4, 4);
        p.getSpriteSheets().add(sheet);
        boolean ok = storage.save(p);
        FLog.i(TAG, "PROBE seeded ok=" + ok + " project=" + p.getId() + " sheet=" + sheet.getId());
        app.startActivity(new Intent(app, com.fadcam.ui.faditor.sprite.SpriteSheetEditorActivity.class)
                .putExtra(com.fadcam.ui.faditor.sprite.SpriteSheetEditorActivity.EXTRA_PROJECT_ID, p.getId())
                .putExtra(com.fadcam.ui.faditor.sprite.SpriteSheetEditorActivity.EXTRA_SHEET_ID, sheet.getId())
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    }

    private static void sheetName(Context app, Intent in) {
        String pid = in.getStringExtra("project_id");
        String name = in.getStringExtra("name");
        if (pid == null || name == null) { FLog.w(TAG, "PROBE sheetname needs project_id and name"); return; }
        AIChatState.liveWriteLabel = "Joybot: rename the sheet";
        AIChatState.liveWriteRequest = in.getStringExtra("request") != null ? in.getStringExtra("request") : UUID.randomUUID().toString();
        JoybotStorage st = new JoybotStorage(app);
        boolean live = JoybotStorage.isLive(pid);
        FaditorProject p = st.load(pid);
        if (p == null || p.getSpriteSheets().isEmpty()) { FLog.w(TAG, "PROBE sheetname: no project or no sheet (live=" + live + ")"); return; }
        p.getSpriteSheets().get(0).setName(name);
        boolean ok = st.save(p);
        FLog.i(TAG, "PROBE sheetname ok=" + ok + " live=" + live + " name=" + name + " request=" + AIChatState.liveWriteRequest);
    }

    /** P073 device check: a Studio tool through AIToolExecutor, then the project's audio clips and their files. */
    private static void studioTool(Context app, Intent in) throws Exception {
        String tool = in.getStringExtra("tool");
        if (tool == null) { FLog.w(TAG, "PROBE studiotool needs a tool name"); return; }
        String pid = in.getStringExtra("project_id");
        ProjectStorage storage = new ProjectStorage(app);
        if (pid == null) {
            FaditorProject fresh = new FaditorProject("Probe studio tool");
            storage.save(fresh);
            pid = fresh.getId();
        }
        String args = in.getStringExtra("args");
        org.json.JSONObject json = new org.json.JSONObject(args != null ? args : "{}");
        // plain extras too, so a script needs no JSON quoting through adb: -e text '...' --ef speed 1.5
        if (in.hasExtra("text")) json.put("text", in.getStringExtra("text"));
        if (in.hasExtra("speed")) json.put("speed", (double) in.getFloatExtra("speed", 1f));
        long t0 = System.currentTimeMillis();
        String out = new com.fadcam.ui.faditor.ai.AIToolExecutor(app, pid).executeTool(tool, json);
        FLog.i(TAG, "PROBE studiotool " + tool + " project=" + pid + " ms=" + (System.currentTimeMillis() - t0)
                + " -> " + String.valueOf(out).replace('\n', ' '));
        FaditorProject p = storage.load(pid);
        if (p == null) { FLog.w(TAG, "PROBE studiotool: project gone"); return; }
        for (com.fadcam.ui.faditor.model.AudioClip ac : p.getTimeline().getAudioClips()) {
            Uri u = ac.getSourceUri();
            File f = u != null && "file".equals(u.getScheme()) && u.getPath() != null ? new File(u.getPath()) : null;
            FLog.i(TAG, "PROBE audio label=" + ac.getLabel() + " offsetMs=" + ac.getOffsetMs() + " durMs="
                    + ac.getSourceDurationMs() + " file=" + (f == null ? "-" : f.getName()) + " bytes=" + (f == null ? -1 : f.length()));
        }
    }

    private static void tool(Context app, Intent in) throws Exception {
        String tool = in.getStringExtra("tool");
        String args = in.getStringExtra("args");
        if (tool == null) { FLog.w(TAG, "PROBE tool needs a tool name"); return; }
        AIChatState.liveWriteLabel = "Joybot: " + tool;
        AIChatState.liveWriteRequest = in.getStringExtra("request") != null ? in.getStringExtra("request") : UUID.randomUUID().toString();
        String out = com.fadcam.ui.faditor.ai.actions.AppActions.execute(app, in.getStringExtra("project_id"), tool,
                new org.json.JSONObject(args != null ? args : "{}"));
        FLog.i(TAG, "PROBE tool " + tool + " -> " + out.replace('\n', ' '));
    }
}
