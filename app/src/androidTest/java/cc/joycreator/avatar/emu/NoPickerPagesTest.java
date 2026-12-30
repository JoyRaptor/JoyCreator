package cc.joycreator.avatar.emu;

import static org.junit.Assert.assertEquals;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.provider.Settings;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityEvent;
import android.widget.TextView;

import androidx.fragment.app.DialogFragment;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.Constants;
import com.fadcam.MainActivity;
import com.fadcam.R;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.forensics.data.local.model.ForensicsSnapshotWithMedia;
import com.fadcam.forensics.ui.DetectChoice;
import com.fadcam.forensics.ui.ForensicIntelligenceFragment;
import com.fadcam.forensics.ui.ForensicsExportCenterFragment;
import com.fadcam.joyfolder.studio.JoyFolderSetupActivity;
import com.fadcam.shortcuts.HomeShortcut;
import com.fadcam.ui.AboutFragment;
import com.fadcam.ui.OverlayNavUtil;
import com.fadcam.ui.ShortcutsSettingsFragment;
import com.fadcam.ui.dialogkit.JoyBanner;
import com.fadcam.ui.livepage.HomePageFragment;
import com.fadcam.ui.miniapps.QRScannerActivity;
import com.fadcam.ui.picker.PickerBottomSheetFragment;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

import cc.joycreator.avatar.AvatarRoomActivity;

/**
 * The other pages that ask the phone for something it may not have (after {@link NoPickerRoomsTest}): Detect's folder and
 * zip, a button's own picture, the scanner's picture and its way to the phone's settings, About's mail and web page, and
 * every picker of the puppet room. The missing app is played at the place where Android itself refuses. Each must go on,
 * say in plain words what is missing, and stay. Pictures: files/avatar-emu/no-picker-pages/*.png.
 */
@RunWith(AndroidJUnit4.class)
public class NoPickerPagesTest extends EdgeChecks {
    private static final Set<String> MISSING = new java.util.HashSet<>(java.util.Arrays.asList(Intent.ACTION_OPEN_DOCUMENT,
            Intent.ACTION_OPEN_DOCUMENT_TREE, Intent.ACTION_CREATE_DOCUMENT, Intent.ACTION_GET_CONTENT, Intent.ACTION_SENDTO,
            Intent.ACTION_VIEW, Settings.ACTION_APPLICATION_DETAILS_SETTINGS));

    private final AtomicInteger asked = new AtomicInteger();
    private final Instrumentation.ActivityMonitor none = new Instrumentation.ActivityMonitor() {
        @Override public Instrumentation.ActivityResult onStartActivity(Intent intent) {
            if (!MISSING.contains(intent.getAction())) return null;
            asked.incrementAndGet();
            throw new ActivityNotFoundException("No Activity found to handle " + intent);
        }
    };
    /** The step that asks for the Joy Creator folder is not taken here: the main screen would go behind it. */
    private final Instrumentation.ActivityMonitor folderStep = new Instrumentation.ActivityMonitor() {
        @Override public Instrumentation.ActivityResult onStartActivity(Intent intent) {
            return intent.getComponent() != null && JoyFolderSetupActivity.class.getName().equals(intent.getComponent().getClassName())
                    ? new Instrumentation.ActivityResult(Activity.RESULT_CANCELED, null) : null;
        }
    };
    private final List<String> heard = Collections.synchronizedList(new ArrayList<>());
    private SharedPreferences prefs;
    private boolean wall;
    private Activity on;

    @Before public void before() {
        out = Emu.dir("no-picker-pages");
        prefs = SharedPreferencesManager.getInstance(app).sharedPreferences;
        prefs.edit().putBoolean(Constants.FIRST_INSTALL_CHECKED_KEY, true).putBoolean(Constants.COMPLETED_ONBOARDING_KEY, true).commit();
        wall = DetectChoice.newWall(app);
        Emu.ins().addMonitor(folderStep);
        for (String p : new String[]{"CAMERA", "RECORD_AUDIO"}) {
            Emu.ins().getUiAutomation().grantRuntimePermission(app.getPackageName(), "android.permission." + p);
        }
        Emu.ins().getUiAutomation().setOnAccessibilityEventListener(e -> {
            if (e.getEventType() == AccessibilityEvent.TYPE_ANNOUNCEMENT || e.getEventType() == AccessibilityEvent.TYPE_NOTIFICATION_STATE_CHANGED)
                heard.add(String.valueOf(e.getText()));
        });
    }

    @After public void after() {
        Emu.ins().removeMonitor(none);
        Emu.ins().removeMonitor(folderStep);
        Emu.ins().getUiAutomation().setOnAccessibilityEventListener(null);
        DetectChoice.setNewWall(app, wall);
        QRScannerActivity.refuses = false;
        Emu.ins().runOnMainSync(() -> {
            JoyBanner.cancelShowing();
            if (on != null) on.finish();
        });
        Emu.sleep(1500);
    }

    // ---- Detect

    @Test public void detectSaysSoAndStays() throws Exception {
        String words = app.getString(R.string.studio_no_file_picker);
        step("the export page", () -> {
            Fragment f = page(new ForensicsExportCenterFragment());
            asks("detect-export", words, () -> f.requireView().findViewById(R.id.button_pick_export_path).performClick());
        });
        step("our own wall", () -> {
            DetectChoice.setNewWall(app, true);
            Fragment f = child(page(new ForensicIntelligenceFragment()), "detect_wall");
            asks("detect-wall", words, () -> call(f, "toFolder"));              // what the Save sheet's folder line calls
        });
        step("the classic gallery", () -> {
            DetectChoice.setNewWall(app, false);
            Fragment f = child(page(new ForensicIntelligenceFragment()), "lab_gallery");
            Emu.sleep(2000);                                                    // it has read what is there
            FragmentManager m = f.requireActivity().getSupportFragmentManager();
            ui(() -> {
                ForensicsSnapshotWithMedia one = new ForensicsSnapshotWithMedia();
                one.snapshotUid = "TEST no picker";
                one.imageUri = "file:///test-no-picker.jpg";
                @SuppressWarnings("unchecked") List<Object> rows = (List<Object>) get(get(f, "adapter"), "rows");
                rows.add(one);
                call(get(f, "adapter"), "selectAll");
                call(f, "showBatchSaveOptionsSheet");
                m.executePendingTransactions();
                return null;
            });
            Emu.sleep(1500);
            asks("detect-gallery", words, () -> chosen(m, "forensics_batch_save_options", "save_custom_location"));
            check(((List<?>) get(f, "pendingCustomExportUris")).isEmpty(), "detect-gallery: no pictures are left waiting for a folder");
        });
        done();
    }

    // ---- a button's own picture

    @Test public void shortcutsSaySoAndStay() throws Exception {
        String words = app.getString(R.string.studio_no_file_picker);
        step("the page with the home screen", () -> {
            Fragment f = page(new HomePageFragment());
            ui(() -> f.requireView().findViewById(R.id.home_page_picture).performClick());
            Emu.sleep(1000);
            asks("home-page", words, () -> f.requireView().findViewById(R.id.home_page_picture_pick).performClick());
        });
        step("the settings page", () -> {
            Fragment f = page(new ShortcutsSettingsFragment());
            FragmentManager m = f.getParentFragmentManager();
            String id = HomeShortcut.FILM_BACK.id;
            ui(() -> {
                call(f, "showChangeIconSourceSheet", id);
                m.executePendingTransactions();
                return null;
            });
            Emu.sleep(1500);
            asks("shortcuts-settings", words, () -> chosen(m, "picker_result_icon_source_" + id, "from_gallery"));
        });
        done();
    }

    // ---- About

    @Test public void aboutSaysSoAndStays() throws Exception {
        step("About", () -> {
            Fragment f = page(new AboutFragment());
            asks("about-web-page", app.getString(R.string.aboutjoy_no_browser), () -> f.requireView().findViewById(R.id.source_code_button).performClick());
            // (hidden until there is an address of ours: AboutContent.CONTACT_EMAIL)
            asks("about-mail", app.getString(R.string.no_mail_app), () -> f.requireView().findViewById(R.id.email_text).performClick());
        });
        done();
    }

    // ---- the scanner

    @Test public void theScannerSaysSoAndStays() throws Exception {
        step("the scanner", () -> {
            QRScannerActivity.refuses = true;                                   // the camera was refused: the words lead to the phone's settings
            on = open(QRScannerActivity.class, new Intent());
            Emu.sleep(2000);
            Emu.ins().addMonitor(none);
            asks("scanner-picture", app.getString(R.string.studio_no_file_picker), () -> on.findViewById(R.id.qr_gallery).performClick());
            asks("scanner-settings", app.getString(R.string.no_app_settings_page), () -> on.findViewById(R.id.qr_hint_text).performClick());
        });
        done();
    }

    // ---- the puppet room

    @Test public void thePuppetRoomSaysSoAndStays() throws Exception {
        String words = app.getString(R.string.studio_no_file_picker);
        AvatarRoomActivity a = open(AvatarRoomActivity.class, new Intent());
        on = a;
        Emu.sleep(5000);
        Emu.ins().addMonitor(none);
        step("a new character's pictures", () -> asks("puppet-pictures", words, a::newFromPictures));
        step("a layered file", () -> asks("puppet-layered-file", words, a::newFromLayeredFile));
        step("a sheet", () -> asks("puppet-sheet", words, a::newFromSheet));
        step("a cut-out", () -> asks("puppet-cut-out", words, a::newFromCutout));
        step("a whole drawing", () -> asks("puppet-whole-drawing", words, a::newFromWholeDrawing));
        step("a character's file", () -> asks("puppet-open", words, a::openFromPicker));
        step("more pictures", () -> asks("puppet-add-pictures", words, a::addPictures));
        step("the art again", () -> asks("puppet-update", words, a::updateTheArt));
        step("a look's picture", () -> asks("puppet-look", words, () -> a.changePicture("test")));
        step("a rider", () -> asks("puppet-rider", words, () -> a.addRider("test")));
        step("a body's angle", () -> asks("puppet-body", words, () -> a.addBodyAngle("test", "side")));
        step("a colour from a picture", () -> asks("puppet-tone", words, a::toneFromPicture));
        step("a voice", () -> asks("puppet-voice", words, a::voiceFile));
        step("a mouth sheet", () -> asks("puppet-mouths", words, a::mouthSheet));
        step("a scene's picture", () -> {
            Object scene = get(get(a, "sceneRoom"), "host");
            asks("puppet-scene", words, () -> call(scene, "pickPictures", "obj"));
        });
        step("the way to the phone's settings", () -> {
            ui(() -> call(a, "sayRefused", android.Manifest.permission.CAMERA, R.string.avatar_no_camera));
            String label = app.getString(R.string.avatar_perm_settings);
            View[] button = {null};
            until(10_000, () -> {
                try {
                    button[0] = ui(() -> JoyBanner.showing() == null ? null
                            : find(JoyBanner.showing(), v -> v instanceof TextView && label.contentEquals(((TextView) v).getText())));
                } catch (Exception e) {
                    Log.w(Emu.TAG, label, e);
                }
                return button[0] != null;
            });
            check(button[0] != null, "puppet-settings: the message has the button " + label);
            asks("puppet-settings", app.getString(R.string.no_app_settings_page), () -> button[0].performClick());
        });
        done();
    }

    // ---- the pieces

    private void done() {
        Log.i(Emu.TAG, log.toString());
        assertEquals(log.toString(), 0, fails);
    }

    /** This page over the main screen, as its own door opens it; the phone has nothing to open files, mail or web pages with from here on. */
    private Fragment page(Fragment f) throws Exception {
        Emu.ins().removeMonitor(none);
        MainActivity m = open(MainActivity.class, new Intent());
        on = m;
        Emu.sleep(3000);
        ui(() -> { OverlayNavUtil.show(m, f, "test"); return null; });
        if (!until(20_000, () -> f.isResumed() && f.getView() != null && f.getView().isShown())) throw new AssertionError("the page did not open");
        Emu.sleep(1500);
        Emu.ins().addMonitor(none);
        return f;
    }

    private Fragment child(Fragment f, String tag) {
        Fragment[] c = {null};
        until(15_000, () -> {
            Emu.ins().runOnMainSync(() -> c[0] = f.getChildFragmentManager().findFragmentByTag(tag));
            return c[0] != null && c[0].isResumed();
        });
        if (c[0] == null) throw new AssertionError("no " + tag);
        return c[0];
    }

    /** The answer a sheet of choices gives, and the sheet goes, as when its line is tapped. */
    private static void chosen(FragmentManager m, String key, String id) {
        Bundle b = new Bundle();
        b.putString(PickerBottomSheetFragment.BUNDLE_SELECTED_ID, id);
        try {
            m.setFragmentResult(key, b);
        } finally {
            for (Fragment f : m.getFragments()) if (f instanceof DialogFragment) ((DialogFragment) f).dismissAllowingStateLoss();
        }
    }

    /** One ask on a phone that has nothing for it: nothing is thrown, the words are said, the screen stays. */
    private void asks(String name, String words, Step ask) throws Exception {
        if (!name.equals("puppet-settings")) Emu.ins().runOnMainSync(JoyBanner::cancelShowing);
        Emu.sleep(700);                     // what was said before has been heard
        heard.clear();
        int before = asked.get();
        Throwable[] thrown = {null};
        Emu.ins().runOnMainSync(() -> {
            try {
                ask.run();
            } catch (Throwable t) {
                thrown[0] = t;              // (kept: thrown on from here it would take the whole app down, as it does for a person)
            }
        });
        check(asked.get() == before + 1, name + ": the phone was asked once (" + (asked.get() - before) + ")");
        check(thrown[0] == null, name + ": it does not stop (" + thrown[0] + ")");
        boolean said = until(10_000, () -> {
            synchronized (heard) {
                for (String h : heard) if (h.contains(words)) return true;
            }
            try {
                return ui(() -> {
                    ViewGroup b = JoyBanner.showing();
                    return b != null && b.isAttachedToWindow()
                            && find(b, v -> v instanceof TextView && ((TextView) v).getText().toString().contains(words)) != null;
                });
            } catch (Exception e) {
                return false;
            }
        });
        check(said, name + ": it says \"" + words + "\" (heard " + heard + ")");
        Emu.sleep(600);                     // on the glass, for the picture
        shot(name);
        check(!ui(() -> on.isFinishing() || on.isDestroyed()), name + ": the screen stays");
    }
}
