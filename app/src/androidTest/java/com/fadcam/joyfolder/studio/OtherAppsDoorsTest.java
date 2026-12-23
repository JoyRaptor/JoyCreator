package com.fadcam.joyfolder.studio;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.core.content.ContextCompat;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.fadcam.Constants;
import com.fadcam.ui.player.PlayerActivity;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.concurrent.atomic.AtomicInteger;

import cc.joycreator.textlab.PackOpenActivity;

/**
 * A hostile app on the same phone. The adb shell stands in for it: another app to Android, with its own identity and no
 * right to this app's files. It must not get a private file of ours read by naming it, nor pretend to be the recorder.
 */
@RunWith(AndroidJUnit4.class)
public class OtherAppsDoorsTest {
    private static final String REFUSED = "file Joy Creator can keep";   // "That share didn't include a file ..."
    private final Instrumentation ins = InstrumentationRegistry.getInstrumentation();
    private final Context app = ins.getTargetContext();
    private final String pkg = app.getPackageName();
    private File secret;

    @Before public void aPrivateFile() throws Exception {
        secret = new File(app.getFilesDir(), "TEST_private.png");
        try (FileOutputStream o = new FileOutputStream(secret)) { o.write(new byte[]{1, 2, 3}); }
        shell("screencap -p /sdcard/Download/TEST_public.png");
    }

    @Test public void aPrivateFileNamedByAnotherAppIsNotRead() throws Exception {
        String[] names = {
                "file://" + secret.getCanonicalPath(),
                "file:///data/data/" + pkg + "/files/TEST_private.png",
                "file:///sdcard/../../../data/data/" + pkg + "/files/TEST_private.png",
                "file:///sdcard/Android/data/" + pkg + "/files/TEST_private.png",
                "content://" + pkg + ".provider/internal_files/TEST_private.png",
                "content://0@" + pkg + ".provider/internal_files/TEST_private.png",
                "content://" + pkg + ".provider/root/data/data/" + pkg + "/files/TEST_private.png",
        };
        StringBuilder read = new StringBuilder();
        for (String n : names) if (!share(n, "").contains(REFUSED)) read.append('\n').append(n);
        // Saying it comes from Joy Creator does not make it so.
        if (!share(names[0], " --eu android.intent.extra.REFERRER android-app://" + pkg
                + " --es android.intent.extra.REFERRER_NAME android-app://" + pkg).contains(REFUSED)) read.append("\na borrowed name");
        assertEquals("taken from another app:", "", read.toString());
    }

    @Test public void anotherAppsOwnFileStillComesIn() throws Exception {
        assertFalse(share("file:///sdcard/Download/TEST_public.png", "").contains(REFUSED));
    }

    @Test public void ourOwnScreensMayHandOverOurOwnFiles() throws Exception {
        Uri own = androidx.core.content.FileProvider.getUriForFile(app, pkg + ".provider", secret);
        Instrumentation.ActivityMonitor m = ins.addMonitor(ShareInActivity.class.getName(), null, false);
        app.startActivity(new Intent(Intent.ACTION_SEND, null, app, ShareInActivity.class).setType("image/png")
                .putExtra(Intent.EXTRA_STREAM, own).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        assertFalse(wordsOf(m).contains(REFUSED));
    }

    @Test public void thePackScreenIsNoWayRound() throws Exception {
        // It hands a drawing on to the share screen as Joy Creator itself, so it has to refuse first.
        Instrumentation.ActivityMonitor through = ins.addMonitor(ShareInActivity.class.getName(), null, false);
        Instrumentation.ActivityMonitor pack = ins.addMonitor(PackOpenActivity.class.getName(), null, false);
        shell("am start -n " + pkg + "/cc.joycreator.textlab.PackOpenActivity -a android.intent.action.VIEW"
                + " -t application/octet-stream -d content://" + pkg + ".provider/internal_files/TEST_private.joybrush");
        Activity p = pack.waitForActivityWithTimeout(20000);
        assertNotNull(p);
        Activity on = through.waitForActivityWithTimeout(5000);
        ins.removeMonitor(through);
        ins.removeMonitor(pack);
        ins.runOnMainSync(() -> { p.finish(); if (on != null) on.finish(); });
        assertNull("not passed on", on);
    }

    @Test public void openWithOnlyOpensWhatTheOtherAppHas() throws Exception {
        Instrumentation.ActivityMonitor player = ins.addMonitor(PlayerActivity.class.getName(), null, true);
        try {
            String open = "am start -n " + pkg + "/com.fadcam.ui.player.OpenWithActivity"
                    + " -a android.intent.action.VIEW -t video/mp4 -d ";
            shell(open + "file://" + secret.getCanonicalPath());
            shell(open + "http://127.0.0.1:9/film.mp4");
            Thread.sleep(5000);
            assertEquals("neither our own file nor a website", 0, player.getHits());
            shell(open + "file:///sdcard/Download/TEST_public.png");
            for (int i = 0; i < 40 && player.getHits() == 0; i++) Thread.sleep(250);
            assertEquals("the other app's own file opens", 1, player.getHits());
        } finally {
            ins.removeMonitor(player);
        }
    }

    @Test public void nobodyElseCanPretendToBeTheRecorder() throws Exception {
        AtomicInteger heard = new AtomicInteger();
        BroadcastReceiver r = new BroadcastReceiver() {
            @Override public void onReceive(Context c, Intent i) { heard.incrementAndGet(); }
        };
        ContextCompat.registerReceiver(app, r, new IntentFilter(Constants.BROADCAST_ON_RECORDING_STOPPED),
                ContextCompat.RECEIVER_NOT_EXPORTED);
        try {
            shell("am broadcast -a " + Constants.BROADCAST_ON_RECORDING_STOPPED);
            Thread.sleep(3000);
            assertEquals("another app's signal is not heard", 0, heard.get());
            app.sendBroadcast(new Intent(Constants.BROADCAST_ON_RECORDING_STOPPED));   // as the recorder sends it: no package named
            for (int i = 0; i < 40 && heard.get() == 0; i++) Thread.sleep(250);
            assertEquals("our own still is", 1, heard.get());
        } finally {
            app.unregisterReceiver(r);
        }
    }

    // ── the other app ──

    /** Shares that link the way another app does; the words the share screen answers with. */
    private String share(String link, String more) throws Exception {
        Instrumentation.ActivityMonitor m = ins.addMonitor(ShareInActivity.class.getName(), null, false);
        shell("am start -n " + pkg + "/com.fadcam.joyfolder.studio.ShareInActivity -a android.intent.action.SEND"
                + " -t image/png --eu android.intent.extra.STREAM " + link + more);
        return wordsOf(m);
    }

    private String wordsOf(Instrumentation.ActivityMonitor m) throws Exception {
        Activity a = m.waitForActivityWithTimeout(30000);
        ins.removeMonitor(m);
        assertNotNull("the share screen opened", a);
        Thread.sleep(1500);
        StringBuilder b = new StringBuilder();
        ins.runOnMainSync(() -> {
            words(a.getWindow().getDecorView(), b);
            a.finish();
        });
        Thread.sleep(500);
        assertTrue("it says something", b.length() > 0);
        return b.toString();
    }

    private static void words(View v, StringBuilder b) {
        if (v instanceof TextView) b.append(((TextView) v).getText()).append('\n');
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) words(((ViewGroup) v).getChildAt(i), b);
    }

    private String shell(String command) throws Exception {
        try (InputStream in = new ParcelFileDescriptor.AutoCloseInputStream(ins.getUiAutomation().executeShellCommand(command))) {
            ByteArrayOutputStream all = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            for (int n; (n = in.read(buf)) > 0; ) all.write(buf, 0, n);
            return all.toString("UTF-8");
        }
    }
}
