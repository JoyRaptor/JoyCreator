package com.fadcam.ui.settingshub;


import com.fadcam.ui.dialogkit.JoyToast;
import android.content.Context;
import android.content.Intent;
import android.graphics.Rect;
import android.net.Uri;
import android.view.View;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.core.view.OneShotPreDrawListener;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentActivity;
import androidx.fragment.app.FragmentManager;

import com.fadcam.FLog;
import com.fadcam.MainActivity;
import com.fadcam.R;
import com.fadcam.ui.DebugLogBottomSheetFragment;
import com.fadcam.ui.DigitalForensicsSettingsFragment;
import com.fadcam.ui.MotionLabSettingsFragment;
import com.fadcam.ui.OverlayNavUtil;

/**
 * WHERE EACH ROW GOES. Every classic row opens exactly what the classic Settings tab opened (the
 * same fragment, sheet or activity, the same way, with the same tag), so behaviour is identical and
 * nothing here re-implements a setting. The few rows new to the hub open screens that already exist
 * elsewhere in the app.
 */
final class SettingsDestinations {

    private static final String TAG = "SettingsHub";

    /** {@code MainActivity} tab positions this hub can hand over to. */
    private static final int TAB_REMOTE = 2, TAB_CLASSIC_SETTINGS = 4;

    private SettingsDestinations() {}

    static void open(@NonNull Fragment host, @NonNull SettingsKey key) {
        FragmentActivity a = host.getActivity();
        if (a == null || !host.isAdded()) return;
        try {
            route(host, a, key);
        } catch (RuntimeException e) {
            FLog.w(TAG, "could not open " + key, e);
            JoyToast.error(a, R.string.settingshub_open_failed, Toast.LENGTH_LONG).show();
        }
    }

    private static void route(@NonNull Fragment host, @NonNull FragmentActivity a, @NonNull SettingsKey key) {
        switch (key) {
            // ── folder and storage ──
            case JOY_FOLDER:         a.startActivity(com.fadcam.joyfolder.studio.JoyFolderSetupActivity.intent(a)); break;
            case BACKUP:             a.startActivity(com.fadcam.joyfolder.studio.BackupActivity.intent(a)); break;
            case SPACE:              a.startActivity(com.fadcam.joyfolder.studio.SpaceActivity.intent(a)); break;
            case RECENTLY_DELETED:   com.fadcam.ui.trash.RecentlyDeletedFragment.open(a); break;
            // ── studio ──
            case EDITOR:
                // Outside a project, the sheet shows only its app-wide rows.
                com.fadcam.ui.faditor.FaditorSettingsBottomSheet.newInstance()
                        .show(host.getParentFragmentManager(), "faditorSettings");
                break;
            case VIDEO_PLAYER:       over(a, new com.fadcam.ui.livepage.PlayPageFragment()); break;
            // Joybot's chat with its settings open: the same dialog as its gear (lead, DOOR-1 10-28).
            case AI_JOYBOT:
                a.startActivity(new android.content.Intent(a, com.fadcam.ui.faditor.ai.ChatAssistantActivity.class)
                        .putExtra(com.fadcam.ui.faditor.ai.ChatAssistantActivity.EXTRA_ROOM, "LOBBY")
                        .putExtra(com.fadcam.ui.faditor.ai.ChatAssistantActivity.EXTRA_OPEN_SETTINGS, true));
                break;
            case JOYBOT_LANGUAGE:    SettingsSwitchSheets.joybotLanguage(host); break;
            case HANDOFF:            SettingsSwitchSheets.handoff(host); break;
            case LOBBY_PICTURES:     SettingsSwitchSheets.lobbyPictures(host); break;
            case LOBBY_RECENTS:      SettingsSwitchSheets.lobbyRecents(host); break;
            // ── recording ──
            case CAMERA_VIDEO:       over(a, new com.fadcam.ui.capture.CameraPageFragment()); break;
            case AUDIO:              over(a, new com.fadcam.ui.livepage.SoundPageFragment()); break;
            case SCREEN_RECORDING:   over(a, new com.fadcam.ui.livepage.ScreenPageFragment()); break;
            case WATERMARK:          over(a, new com.fadcam.ui.capture.StampPageFragment()); break;
            case OVER_PICTURE:       over(a, new cc.joycreator.over.OverPicturePage()); break;
            case LOCATION_EMBED:     overAt(a, new com.fadcam.ui.capture.CameraPageFragment(), R.id.camera_page_place); break;
            // ── appearance, notifications, security ──
            case APPEARANCE:         over(a, new com.fadcam.ui.livepage.LookPageFragment()); break;
            case NOTIFICATIONS:      over(a, new com.fadcam.ui.livepage.NoticePageFragment()); break;
            case SECURITY:           over(a, new com.fadcam.ui.livepage.LockPageFragment()); break;
            // ── shortcuts and tools ──
            case SHORTCUTS:          over(a, new com.fadcam.ui.livepage.HomePageFragment()); break;
            case TORCH:              OverlayNavUtil.show(a, com.fadcam.ui.miniapps.TorchToolFragment.newInstance(), "torch_tool"); break;
            case QR_SCANNER:         a.startActivity(new Intent(a, com.fadcam.ui.miniapps.QRScannerActivity.class)); break;
            // ── labs ──
            case MOTION_LAB:         over(a, new com.fadcam.ui.capture.MotionPageFragment()); break;
            case SMART_DETECTION:    over(a, new com.fadcam.ui.capture.DetectPageFragment()); break;
            case REMOTE:             handOver(a, TAB_REMOTE); break;
            // ── about and help ──
            case WHATS_NEW:          a.startActivity(new Intent(a, cc.joycreator.updates.WhatsNewScreen.class)); break;
            case TIPS:               com.fadcam.ui.TipsCarouselFragment.newInstance().show(host.getParentFragmentManager(), "tips_carousel"); break;
            case SHOW_INTRO:         SettingsSwitchSheets.showIntro(host); break;
            case UPDATE_CHECK:       SettingsSwitchSheets.updateCheck(host); break;
            case DEBUG_LOG:          DebugLogBottomSheetFragment.newInstance().show(host.getParentFragmentManager(), "debug_log_tools"); break;
            case SETTINGS_BACKUP:    new cc.joycreator.settings.SettingsFileSheet().show(host.getParentFragmentManager(), "prefs_backup"); break;
            // The new About page; the classic one stays reachable from its foot.
            case ABOUT:              com.fadcam.ui.about.AboutJoyFragment.open(a); break;
            case RATE:               rate(a); break;
            case CLASSIC_SETTINGS:   handOver(a, TAB_CLASSIC_SETTINGS); break;
            default:                 throw new IllegalStateException("no destination for " + key);
        }
    }

    /** A settings screen over this one, tagged as the classic tab tags it; Back returns here. */
    private static void over(@NonNull FragmentActivity a, @NonNull Fragment screen) {
        OverlayNavUtil.show(a, screen, screen.getClass().getSimpleName());
    }

    /** The same, brought to one of its rows, which lights up for a moment. */
    private static void overAt(@NonNull FragmentActivity a, @NonNull Fragment screen, int row) {
        FragmentManager all = a.getSupportFragmentManager();
        all.registerFragmentLifecycleCallbacks(new FragmentManager.FragmentLifecycleCallbacks() {
            @Override public void onFragmentStarted(@NonNull FragmentManager fm, @NonNull Fragment f) {
                if (f != screen) return;
                fm.unregisterFragmentLifecycleCallbacks(this);
                View v = f.requireView().findViewById(row);
                if (v == null) return;
                OneShotPreDrawListener.add(v, () -> v.post(() -> {
                    v.requestRectangleOnScreen(new Rect(0, 0, v.getWidth(), v.getHeight()));
                    v.setPressed(true);
                    v.postDelayed(() -> v.setPressed(false), 700);
                }));
            }
        }, false);
        over(a, screen);
    }

    /** Close the hub and show one of the main screen's tabs (Remote, or the classic Settings tab). */
    private static void handOver(@NonNull FragmentActivity a, int tab) {
        OverlayNavUtil.dismiss(a);
        if (a instanceof MainActivity) ((MainActivity) a).switchFragment(tab, true);
    }

    /** The Play Store page, or its web page where there is no store app. As the classic row does it. */
    private static void rate(@NonNull FragmentActivity a) {
        try {
            Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=" + a.getPackageName()));
            i.addFlags(Intent.FLAG_ACTIVITY_NO_HISTORY | Intent.FLAG_ACTIVITY_NEW_DOCUMENT
                    | Intent.FLAG_ACTIVITY_MULTIPLE_TASK);
            a.startActivity(i);
        } catch (Exception e) {
            a.startActivity(new Intent(Intent.ACTION_VIEW,
                    Uri.parse("https://play.google.com/store/apps/details?id=" + a.getPackageName())));
        }
    }

    /** What's new is a web view, which a watch does not have (the sidebar skips it there too). */
    static boolean isWatch(@NonNull Context c) {
        try {
            return com.fadcam.utils.RuntimeCompat.isWatchDevice(c);
        } catch (RuntimeException e) {
            return false;
        }
    }
}
