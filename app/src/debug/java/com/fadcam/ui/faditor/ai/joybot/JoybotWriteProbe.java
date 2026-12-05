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
 * </pre>
 * Results: {@code adb logcat -s JoybotProbe}.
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
                if ("seed".equals(what)) seed(app);
                else if ("sheetname".equals(what)) sheetName(app, intent);
                else if ("tool".equals(what)) tool(app, intent);
                else FLog.w(TAG, "PROBE unknown do=" + what);
            } catch (Throwable t) {
                FLog.e(TAG, "PROBE failed: " + what, t);
            } finally {
                done.finish();
            }
        }, "joybot-probe").start();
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
