package com.fadcam;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Point;
import android.hardware.camera2.CaptureRequest;
import android.util.Size;
import android.view.WindowManager;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.dualcam.DualCameraConfig;
import com.fadcam.streaming.RemoteStreamManager;

import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

import cc.joycreator.settings.ClockColour;
import cc.joycreator.settings.Disguise;
import cc.joycreator.settings.LensReach;

/**
 * The settings of the app, one door for each: what it is called in the file, and what it is before anybody chose. The names in the
 * file and the values are those of every version before, and stay so: people's settings live in them. {@code SettingsStoreTest} holds
 * all of it against a record of the store this one replaced on 24 December 2026.
 */
public class SharedPreferencesManager {

    private static SharedPreferencesManager instance;

    public final SharedPreferences sharedPreferences;
    private final Context context;
    private volatile boolean unlocked;

    private SharedPreferencesManager(Context context) {
        this.context = context;
        sharedPreferences = context.getSharedPreferences(Constants.PREFS_NAME, Context.MODE_PRIVATE);
    }

    public static SharedPreferencesManager getInstance(Context context) {
        if (instance == null) instance = new SharedPreferencesManager(context.getApplicationContext());
        return instance;
    }

    // ---- reading and keeping, for the doors below

    private boolean flag(String key, boolean before) { return sharedPreferences.getBoolean(key, before); }

    private int number(String key, int before) { return sharedPreferences.getInt(key, before); }

    private float part(String key, float before) { return sharedPreferences.getFloat(key, before); }

    private String words(String key, String before) { return sharedPreferences.getString(key, before); }

    /** One of a kind; what is no longer one of them counts as never chosen. */
    private <E extends Enum<E>> E one(String key, E before) {
        try {
            return Enum.valueOf(before.getDeclaringClass(), words(key, before.name()));
        } catch (IllegalArgumentException e) {
            return before;
        }
    }

    private void keep(String key, boolean v) { sharedPreferences.edit().putBoolean(key, v).apply(); }

    private void keep(String key, int v) { sharedPreferences.edit().putInt(key, v).apply(); }

    private void keep(String key, long v) { sharedPreferences.edit().putLong(key, v).apply(); }

    private void keep(String key, float v) { sharedPreferences.edit().putFloat(key, v).apply(); }

    private void keep(String key, String v) { sharedPreferences.edit().putString(key, v).apply(); }

    public boolean getBoolean(String key, boolean defaultValue) { return flag(key, defaultValue); }

    public void putBoolean(String key, boolean value) { keep(key, value); }

    public long getLong(String key, long defValue) { return sharedPreferences.getLong(key, defValue); }

    public void putLong(String key, long value) { keep(key, value); }

    // ---- the app

    public boolean isShowOnboarding() { return !flag(Constants.COMPLETED_ONBOARDING_KEY, false); }

    public void setShowOnboarding(boolean show) { keep(Constants.COMPLETED_ONBOARDING_KEY, !show); }

    public String getLanguage() { return words(Constants.LANGUAGE_KEY, Locale.getDefault().getLanguage()); }

    public boolean isDebugLoggingEnabled() { return flag(Constants.PREF_DEBUG_DATA, false); }

    /** Off until it is turned on: PRIVACY.md says nothing leaves the phone unasked. */
    public static boolean isAutoUpdateCheckEnabled(Context context) {
        return context.getSharedPreferences(Constants.PREFS_NAME, Context.MODE_PRIVATE).getBoolean("auto_update_check_enabled", false);
    }

    // The app stands under its own icon and name only, whatever an older version kept (FR1-appicons).

    public String getCurrentAppIcon() { return Constants.APP_ICON_DEFAULT; }

    public int getCurrentAppIconResId() { return R.mipmap.ic_launcher; }

    public int getAppIconResId(String iconKey) { return R.mipmap.ic_launcher; }

    public String getAppIconDisplayName() { return context.getString(R.string.app_name); }

    public static String DEFAULT_CLOCK_CARD_COLOR = "#673AB7";

    public String getClockCardColor() {
        String c = ClockColour.of(words(Constants.PREF_APP_THEME, Constants.DEFAULT_APP_THEME));
        return c != null ? c : words("clock_card_color", DEFAULT_CLOCK_CARD_COLOR);
    }

    public void setClockCardColor(String colorHex) { keep("clock_card_color", colorHex); }

    public void updateDefaultClockColorForTheme() {
        String c = ClockColour.of(words(Constants.PREF_APP_THEME, Constants.DEFAULT_APP_THEME));
        setClockCardColor(c != null ? c : DEFAULT_CLOCK_CARD_COLOR);
    }

    // ---- lock and discretion

    public boolean isAppLockEnabled() { return flag("applock_enabled", false); }

    public void setAppLockEnabled(boolean enabled) { keep("applock_enabled", enabled); }

    /** Once open it stays open until it is shut here, whatever the file says meanwhile. */
    public boolean isAppLockSessionUnlocked() {
        if (!unlocked) unlocked = flag("applock_session_unlocked", false);
        return unlocked;
    }

    public void setAppLockSessionUnlocked(boolean open) {
        unlocked = open;
        keep("applock_session_unlocked", open);
    }

    public boolean isCloakRecentsEnabled() { return flag("cloak_recents_enabled", false); }

    public void setCloakRecentsEnabled(boolean enabled) { keep("cloak_recents_enabled", enabled); }

    // The black screen, the disguised notification and the hidden stop button are not in the Play build.

    public boolean isPrivacyBlackModeEnabled() { return !BuildConfig.PLAY_BUILD && flag("privacy_black_mode_enabled", false); }

    public void setPrivacyBlackModeEnabled(boolean enabled) { keep("privacy_black_mode_enabled", enabled); }

    public boolean isPrivacyBlackSwipeUpEnabled() { return flag("privacy_black_swipe_up", true); }

    public void setPrivacyBlackSwipeUpEnabled(boolean enabled) { keep("privacy_black_swipe_up", enabled); }

    public boolean isPrivacyBlackTripleTapEnabled() { return flag("privacy_black_triple_tap", true); }

    public void setPrivacyBlackTripleTapEnabled(boolean enabled) { keep("privacy_black_triple_tap", enabled); }

    public boolean isPrivacyBlackLongPressEnabled() { return flag("privacy_black_long_press", true); }

    public void setPrivacyBlackLongPressEnabled(boolean enabled) { keep("privacy_black_long_press", enabled); }

    public static final String NOTIFICATION_PRESET_DEFAULT = "default";
    public static final String NOTIFICATION_PRESET_SYSTEM_UPDATE = "system_update";
    public static final String NOTIFICATION_PRESET_DOWNLOADING = "downloading";
    public static final String NOTIFICATION_PRESET_SYNCING = "syncing";
    public static final String NOTIFICATION_PRESET_CUSTOM = "custom";

    public String getNotificationPreset() {
        return BuildConfig.PLAY_BUILD ? NOTIFICATION_PRESET_DEFAULT : words("notification_preset", NOTIFICATION_PRESET_DEFAULT);
    }

    public void setNotificationPreset(String preset) { keep("notification_preset", preset); }

    public String getCustomNotificationTitle() { return words("custom_notification_title", null); }

    public void setCustomNotificationTitle(String title) { keep("custom_notification_title", title); }

    public String getCustomNotificationText() { return words("custom_notification_text", null); }

    public void setCustomNotificationText(String text) { keep("custom_notification_text", text); }

    public boolean isNotificationStopButtonHidden() { return !BuildConfig.PLAY_BUILD && flag("hide_notification_stop_button", false); }

    public void setNotificationStopButtonHidden(boolean hide) { keep("hide_notification_stop_button", hide); }

    /** The three below: null means the recorder's own words. */
    public String getNotificationTitle() { return Disguise.title(context, getNotificationPreset(), getCustomNotificationTitle()); }

    public String getNotificationChannelName() { return Disguise.channel(context, getNotificationPreset(), getCustomNotificationTitle()); }

    public String getNotificationText(boolean isRecordingPaused) {
        return Disguise.text(context, getNotificationPreset(), getCustomNotificationText(), isRecordingPaused);
    }

    // ---- where films are, and Trash

    public static final String PREF_STORAGE_MODE = "storage_mode";
    public static final String STORAGE_MODE_INTERNAL = "internal";
    public static final String STORAGE_MODE_CUSTOM = "custom";
    public static final String PREF_CUSTOM_STORAGE_URI = "custom_storage_uri";

    public String getStorageMode() { return words(PREF_STORAGE_MODE, STORAGE_MODE_INTERNAL); }

    public void setStorageMode(String mode) { keep(PREF_STORAGE_MODE, mode); }

    @Nullable public String getCustomStorageUri() { return words(PREF_CUSTOM_STORAGE_URI, null); }

    public void setCustomStorageUri(@Nullable String uriString) { keep(PREF_CUSTOM_STORAGE_URI, uriString); }

    public static final int TRASH_AUTO_DELETE_NEVER = -1;

    public int getTrashAutoDeleteMinutes() { return number("trash_auto_delete_minutes", 30 * 24 * 60); }

    public void setTrashAutoDeleteMinutes(int minutes) { keep("trash_auto_delete_minutes", minutes); }

    // ---- lists and the player

    public static final String PREF_OPENED_VIDEO_URIS = "opened_video_uris";

    /** A copy: the set the file hands out must not be changed. */
    public Set<String> getOpenedVideoUris() {
        return new HashSet<>(sharedPreferences.getStringSet(Constants.PREF_OPENED_VIDEO_URIS, new HashSet<>()));
    }

    public void addOpenedVideoUri(String uriString) {
        if (uriString == null || uriString.isEmpty()) return;
        Set<String> all = getOpenedVideoUris();
        if (all.add(uriString)) sharedPreferences.edit().putStringSet(Constants.PREF_OPENED_VIDEO_URIS, all).apply();
    }

    public boolean isHideThumbnailsEnabled() { return flag("pref_hide_thumbnails", false); }

    public void setHideThumbnailsEnabled(boolean enabled) { keep("pref_hide_thumbnails", enabled); }

    public boolean isLabHideThumbnailsEnabled() { return flag("pref_lab_hide_thumbnails", false); }

    public void setLabHideThumbnailsEnabled(boolean enabled) { keep("pref_lab_hide_thumbnails", enabled); }

    /** Where a film was left; by its name when its address is a new one. */
    public long getSavedPlaybackPositionMsWithFilenameFallback(String uriString, String filename) {
        long at = uriString == null ? 0 : sharedPreferences.getLong("video_pos_" + uriString, 0);
        return at > 0 ? at : filename == null ? 0 : sharedPreferences.getLong("video_pos_fn_" + filename, 0);
    }

    public void setSavedPlaybackPositionMs(String uriString, long posMs) {
        if (uriString != null) keep("video_pos_" + uriString, posMs);
    }

    public void setSavedPlaybackPositionMsByFilename(String filename, long posMs) {
        if (filename != null) keep("video_pos_fn_" + filename, posMs);
    }

    public boolean isPlaybackMuted() { return flag(Constants.PREF_PLAYBACK_MUTED, false); }

    public void setPlaybackMuted(boolean muted) { keep(Constants.PREF_PLAYBACK_MUTED, muted); }

    public boolean isPlayerKeepScreenOn() { return flag(Constants.PREF_PLAYER_KEEP_SCREEN_ON, true); }

    public void setPlayerKeepScreenOn(boolean keepOn) { keep(Constants.PREF_PLAYER_KEEP_SCREEN_ON, keepOn); }

    public int getPlayerSeekSeconds() { return number(Constants.PREF_PLAYER_SEEK_SECONDS, Constants.DEFAULT_PLAYER_SEEK_SECONDS); }

    public void setPlayerSeekSeconds(int seconds) {
        keep(Constants.PREF_PLAYER_SEEK_SECONDS, seconds < 1 ? Constants.DEFAULT_PLAYER_SEEK_SECONDS : seconds);
    }

    public int getPlayerControlsTimeoutSeconds() {
        return number(Constants.PREF_PLAYER_CONTROLS_TIMEOUT_SECONDS, Constants.DEFAULT_PLAYER_CONTROLS_TIMEOUT_SECONDS);
    }

    public void setPlayerControlsTimeoutSeconds(int seconds) {
        keep(Constants.PREF_PLAYER_CONTROLS_TIMEOUT_SECONDS, seconds < 0 ? Constants.DEFAULT_PLAYER_CONTROLS_TIMEOUT_SECONDS : seconds);
    }

    public boolean isBackgroundPlaybackEnabled() { return flag(Constants.PREF_PLAYER_BACKGROUND_PLAYBACK, false); }

    public void setBackgroundPlaybackEnabled(boolean enabled) { keep(Constants.PREF_PLAYER_BACKGROUND_PLAYBACK, enabled); }

    public int getBackgroundPlaybackTimerSeconds() { return number(Constants.PREF_PLAYER_BACKGROUND_TIMER_SECONDS, 0); }

    public void setBackgroundPlaybackTimerSeconds(int seconds) { keep(Constants.PREF_PLAYER_BACKGROUND_TIMER_SECONDS, seconds); }

    public float getQuickSpeed() { return part(Constants.PREF_QUICK_SPEED, Constants.DEFAULT_QUICK_SPEED); }

    public void setQuickSpeed(float speed) { keep(Constants.PREF_QUICK_SPEED, speed); }

    public boolean isAudioWaveformEnabled() { return flag("pref_audio_waveform_enabled", true); }

    public void setAudioWaveformEnabled(boolean enabled) { keep("pref_audio_waveform_enabled", enabled); }

    // ---- Studio

    @NonNull public String getFaditorOrphanAnchorPolicy() { return words(Constants.PREF_FADITOR_ORPHAN_ANCHOR_POLICY, "ask"); }

    public void setFaditorOrphanAnchorPolicy(@NonNull String policy) { keep(Constants.PREF_FADITOR_ORPHAN_ANCHOR_POLICY, policy); }

    @NonNull public String getStudioRippleCheckChoice() { return words(Constants.PREF_STUDIO_RIPPLE_CHECK_CHOICE, "ASK"); }

    public void setStudioRippleCheckChoice(@NonNull String choice) { keep(Constants.PREF_STUDIO_RIPPLE_CHECK_CHOICE, choice); }

    public boolean isFaditorAskToTranscribeEnabled() { return flag(Constants.PREF_FADITOR_ASK_TO_TRANSCRIBE, true); }

    public void setFaditorAskToTranscribeEnabled(boolean enabled) { keep(Constants.PREF_FADITOR_ASK_TO_TRANSCRIBE, enabled); }

    public boolean isFaditorSafeZoneOverlayEnabled() { return flag(Constants.PREF_FADITOR_SAFE_ZONE_OVERLAY_ENABLED, false); }

    public void setFaditorSafeZoneOverlayEnabled(boolean enabled) { keep(Constants.PREF_FADITOR_SAFE_ZONE_OVERLAY_ENABLED, enabled); }

    // ---- the camera

    public CameraType getCameraSelection() {
        try {
            return CameraType.valueOf(words(Constants.PREF_CAMERA_SELECTION, String.valueOf(Constants.DEFAULT_CAMERA_TYPE)));
        } catch (IllegalArgumentException e) {
            return CameraType.BACK;
        }
    }

    /** What is kept for each camera apart; both at once go by the back one. */
    private static String side(CameraType c, String front, String back) { return c == CameraType.FRONT ? front : back; }

    public String getSelectedBackCameraId() { return words(Constants.PREF_SELECTED_BACK_CAMERA_ID, Constants.DEFAULT_BACK_CAMERA_ID); }

    public void setSelectedBackCameraId(String cameraId) {
        keep(Constants.PREF_SELECTED_BACK_CAMERA_ID, cameraId == null || cameraId.isEmpty() ? Constants.DEFAULT_BACK_CAMERA_ID : cameraId);
    }

    /** The lens inside the back camera, or null for the camera as a whole. */
    public String getSelectedPhysicalCameraId() { return words(Constants.PREF_SELECTED_PHYSICAL_CAMERA_ID, null); }

    public void setSelectedPhysicalCameraId(String physicalId) {
        keep(Constants.PREF_SELECTED_PHYSICAL_CAMERA_ID, physicalId == null || physicalId.isEmpty() ? null : physicalId);
    }

    /** Lenses that would not open on this phone. */
    public Set<String> getFailedPhysicalCameraIds() {
        return new HashSet<>(sharedPreferences.getStringSet(Constants.PREF_FAILED_PHYSICAL_CAMERA_IDS, new HashSet<>()));
    }

    public void setFailedPhysicalCameraIds(Set<String> ids) {
        sharedPreferences.edit().putStringSet(Constants.PREF_FAILED_PHYSICAL_CAMERA_IDS, new HashSet<>(ids)).apply();
    }

    public boolean isFrontVideoMirrorEnabled() { return flag(Constants.PREF_FRONT_VIDEO_MIRROR_ENABLED, false); }

    public void setFrontVideoMirrorEnabled(boolean enabled) { keep(Constants.PREF_FRONT_VIDEO_MIRROR_ENABLED, enabled); }

    /** Until one is chosen: the whole view of a wide lens, the usual one of any other. */
    public float getSpecificZoomRatio(CameraType c) {
        String key = side(c, Constants.PREF_ZOOM_RATIO_FRONT, Constants.PREF_ZOOM_RATIO_BACK), lens = getSelectedBackCameraId();
        if (sharedPreferences.contains(key) || c != CameraType.BACK || Constants.DEFAULT_BACK_CAMERA_ID.equals(lens)) {
            return part(key, Constants.DEFAULT_ZOOM_RATIO);
        }
        return LensReach.wide(context, lens) ? 0.5f : Constants.DEFAULT_ZOOM_RATIO;
    }

    /** Written at once: the recorder reads it in the same breath. So are the light and the focus below. */
    public void setSpecificZoomRatio(CameraType c, float zoomRatio) {
        sharedPreferences.edit().putFloat(side(c, Constants.PREF_ZOOM_RATIO_FRONT, Constants.PREF_ZOOM_RATIO_BACK), zoomRatio).commit();
    }

    public float getMaxSupportedZoomRatio(CameraType c) {
        return LensReach.most(context, c == CameraType.BACK || c != null && c.isDual() ? getSelectedBackCameraId() : LensReach.front(context));
    }

    /** From -1 to 1, 0 in the middle. */
    public float getSpecificPanX(CameraType c) { return part(side(c, Constants.PREF_PAN_X_FRONT, Constants.PREF_PAN_X_BACK), 0); }

    public float getSpecificPanY(CameraType c) { return part(side(c, Constants.PREF_PAN_Y_FRONT, Constants.PREF_PAN_Y_BACK), 0); }

    public void setSpecificPan(CameraType c, float panX, float panY) {
        sharedPreferences.edit().putFloat(side(c, Constants.PREF_PAN_X_FRONT, Constants.PREF_PAN_X_BACK), panX)
                .putFloat(side(c, Constants.PREF_PAN_Y_FRONT, Constants.PREF_PAN_Y_BACK), panY).apply();
    }

    public int getSavedExposureCompensation() { return number(Constants.PREF_EXPOSURE_COMPENSATION, 0); }

    public void setSavedExposureCompensation(int evIndex) {
        sharedPreferences.edit().putInt(Constants.PREF_EXPOSURE_COMPENSATION, evIndex).commit();
    }

    public void setExposureCompensationRange(int min, int max) {
        sharedPreferences.edit().putInt("pref_exposure_comp_min", min).putInt("pref_exposure_comp_max", max).apply();
    }

    public void setExposureCompensationStep(float step) { keep("pref_exposure_comp_step", step); }

    public boolean isAeLockedSaved() { return flag(Constants.PREF_AE_LOCK, false); }

    public void setSavedAeLock(boolean locked) { sharedPreferences.edit().putBoolean(Constants.PREF_AE_LOCK, locked).commit(); }

    public int getSavedAfMode() { return number(Constants.PREF_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO); }

    public void setSavedAfMode(int afMode) { sharedPreferences.edit().putInt(Constants.PREF_AF_MODE, afMode).commit(); }

    public Boolean isPreviewEnabled() { return flag("isPreviewEnabled", true); }

    public void setPreviewEnabled(boolean isEnabled) { keep("isPreviewEnabled", isEnabled); }

    public boolean isPreviewQuickActionsAlwaysVisible() { return flag(Constants.PREF_PREVIEW_QUICK_ACTIONS_ALWAYS_VISIBLE, true); }

    public void setPreviewQuickActionsAlwaysVisible(boolean enabled) { keep(Constants.PREF_PREVIEW_QUICK_ACTIONS_ALWAYS_VISIBLE, enabled); }

    public boolean isFullscreenTapToFocusEnabled() { return flag(Constants.PREF_FULLSCREEN_TAP_TO_FOCUS_ENABLED, true); }

    public void setFullscreenTapToFocusEnabled(boolean enabled) { keep(Constants.PREF_FULLSCREEN_TAP_TO_FOCUS_ENABLED, enabled); }

    // ---- a camera film

    public boolean isRecordingInProgress() { return flag(Constants.PREF_IS_RECORDING_IN_PROGRESS, false); }

    public void setRecordingInProgress(boolean isInProgress) { keep(Constants.PREF_IS_RECORDING_IN_PROGRESS, isInProgress); }

    public Size getCameraResolution() {
        return new Size(number(Constants.PREF_VIDEO_RESOLUTION_WIDTH, Constants.DEFAULT_VIDEO_RESOLUTION.getWidth()),
                number(Constants.PREF_VIDEO_RESOLUTION_HEIGHT, Constants.DEFAULT_VIDEO_RESOLUTION.getHeight()));
    }

    /** Pictures a second. Old versions kept one number for both cameras: whichever has none of its own takes that one over. */
    public int getSpecificVideoFrameRate(CameraType c) {
        String own = side(c, Constants.PREF_VIDEO_FRAME_RATE_FRONT, Constants.PREF_VIDEO_FRAME_RATE_BACK);
        if (!sharedPreferences.contains(own) && sharedPreferences.contains(Constants.PREF_VIDEO_FRAME_RATE)) {
            int both = number(Constants.PREF_VIDEO_FRAME_RATE, Constants.DEFAULT_VIDEO_FRAME_RATE);
            keep(own, both);
            return both;
        }
        return number(own, Constants.DEFAULT_VIDEO_FRAME_RATE);
    }

    public void setSpecificVideoFrameRate(CameraType c, int frameRate) {
        keep(side(c, Constants.PREF_VIDEO_FRAME_RATE_FRONT, Constants.PREF_VIDEO_FRAME_RATE_BACK), frameRate);
    }

    /** The back camera's, or the old one for both; ask {@link #getSpecificVideoFrameRate} instead. */
    @Deprecated public Integer getVideoFrameRate() {
        return number(Constants.PREF_VIDEO_FRAME_RATE_BACK, number(Constants.PREF_VIDEO_FRAME_RATE, Constants.DEFAULT_VIDEO_FRAME_RATE));
    }

    public VideoCodec getVideoCodec() { return VideoCodec.valueOf(words(Constants.PREF_VIDEO_CODEC, Constants.DEFAULT_VIDEO_CODEC.toString())); }

    /** Bits a second; the person's own number is kept in thousands. */
    public int getCurrentBitrate() {
        if (flag("bitrate_mode_custom", false)) return number("bitrate_custom_value", 16000) * 1000;
        return Utils.estimateBitrate(getCameraResolution(), getVideoFrameRate());
    }

    public static final String PREF_VIDEO_ORIENTATION = "video_orientation";
    public static final String ORIENTATION_PORTRAIT = "portrait";
    public static final String ORIENTATION_LANDSCAPE = "landscape";

    public String getVideoOrientation() { return words(PREF_VIDEO_ORIENTATION, ORIENTATION_PORTRAIT); }

    /** One way for good, by choice: the film no longer follows the phone. */
    public void setVideoOrientation(String orientation) {
        sharedPreferences.edit().putBoolean(PREF_VIDEO_ORIENTATION_FOLLOWS, false).putString(PREF_VIDEO_ORIENTATION, orientation).apply();
    }

    public static final String PREF_VIDEO_ORIENTATION_FOLLOWS = "video_orientation_follows";

    /** Whether the film is upright or sideways as the phone is held. Who had chosen sideways before this existed keeps it. */
    public boolean isVideoOrientationFollowing() {
        return sharedPreferences.getBoolean(PREF_VIDEO_ORIENTATION_FOLLOWS, !ORIENTATION_LANDSCAPE.equals(getVideoOrientation()));
    }

    /** As the phone is held now; it goes on following. */
    public void followVideoOrientation(boolean sideways) {
        sharedPreferences.edit().putBoolean(PREF_VIDEO_ORIENTATION_FOLLOWS, true)
                .putString(PREF_VIDEO_ORIENTATION, sideways ? ORIENTATION_LANDSCAPE : ORIENTATION_PORTRAIT).apply();
    }

    public static final String PREF_VIDEO_SPLITTING_ENABLED = "video_splitting_enabled";
    public static final String PREF_VIDEO_SPLIT_SIZE_MB = "video_split_size_mb";
    public static final int DEFAULT_VIDEO_SPLIT_SIZE_MB = 2048;

    public boolean isVideoSplittingEnabled() { return flag(PREF_VIDEO_SPLITTING_ENABLED, false); }

    public void setVideoSplittingEnabled(boolean enabled) { keep(PREF_VIDEO_SPLITTING_ENABLED, enabled); }

    public int getVideoSplitSizeMb() { return number(PREF_VIDEO_SPLIT_SIZE_MB, DEFAULT_VIDEO_SPLIT_SIZE_MB); }

    public void setVideoSplitSizeMb(int sizeMb) { keep(PREF_VIDEO_SPLIT_SIZE_MB, sizeMb); }

    public long getVideoSplitSizeBytes() { return Math.max(0, getVideoSplitSizeMb()) * 1024L * 1024L; }

    public boolean isLocalisationEnabled() { return flag(Constants.PREF_LOCATION_DATA, false); }

    public void setLocationEnabled(boolean enabled) { keep(Constants.PREF_LOCATION_DATA, enabled); }

    public boolean isLocationEmbeddingEnabled() { return flag(Constants.PREF_EMBED_LOCATION_DATA, false); }

    public void setLocationEmbeddingEnabled(boolean enabled) { keep(Constants.PREF_EMBED_LOCATION_DATA, enabled); }

    // ---- two cameras at once

    public boolean isDualCameraModeEnabled() { return flag(Constants.PREF_DUAL_CAMERA_ENABLED, false); }

    public void setDualCameraModeEnabled(boolean enabled) { keep(Constants.PREF_DUAL_CAMERA_ENABLED, enabled); }

    public boolean isDualFrontMain() { return "FRONT".equals(words(Constants.PREF_DUAL_CAMERA_PRIMARY, "BACK")); }

    public boolean isDualTwoFiles() { return flag("dualcam_two_files", false); }

    public void setDualTwoFiles(boolean twoFiles) { keep("dualcam_two_files", twoFiles); }

    public DualCameraConfig getDualCameraConfig() {
        return new DualCameraConfig.Builder()
                .pipPosition(one(Constants.PREF_DUAL_CAMERA_PIP_POSITION, DualCameraConfig.PipPosition.BOTTOM_RIGHT))
                .pipSize(one(Constants.PREF_DUAL_CAMERA_PIP_SIZE, DualCameraConfig.PipSize.MEDIUM))
                .primaryCamera(one(Constants.PREF_DUAL_CAMERA_PRIMARY, DualCameraConfig.PrimaryCamera.BACK))
                .showPipBorder(flag(Constants.PREF_DUAL_CAMERA_SHOW_BORDER, true))
                .roundPipCorners(flag(Constants.PREF_DUAL_CAMERA_ROUND_CORNERS, true))
                .pipMarginDp(number(Constants.PREF_DUAL_CAMERA_PIP_MARGIN_DP, 12)).build();
    }

    public void saveDualCameraConfig(@NonNull DualCameraConfig c) {
        sharedPreferences.edit().putString(Constants.PREF_DUAL_CAMERA_PIP_POSITION, c.getPipPosition().name())
                .putString(Constants.PREF_DUAL_CAMERA_PIP_SIZE, c.getPipSize().name())
                .putString(Constants.PREF_DUAL_CAMERA_PRIMARY, c.getPrimaryCamera().name())
                .putBoolean(Constants.PREF_DUAL_CAMERA_SHOW_BORDER, c.isShowPipBorder())
                .putBoolean(Constants.PREF_DUAL_CAMERA_ROUND_CORNERS, c.isRoundPipCorners())
                .putInt(Constants.PREF_DUAL_CAMERA_PIP_MARGIN_DP, c.getPipMarginDp()).apply();
    }

    // ---- the sound

    public static final String AUDIO_INPUT_SOURCE_PHONE = "phone_mic";
    public static final String AUDIO_INPUT_SOURCE_WIRED = "wired_mic";

    public boolean isRecordAudioEnabled() { return flag(Constants.PREF_RECORD_AUDIO, Constants.DEFAULT_RECORD_AUDIO); }

    public void setRecordAudioEnabled(boolean enabled) { keep(Constants.PREF_RECORD_AUDIO, enabled); }

    public String getAudioInputSource() { return words("audio_input_source", AUDIO_INPUT_SOURCE_PHONE); }

    public void setAudioInputSource(String source) { keep("audio_input_source", source); }

    public int getAudioInputDeviceType() { return number(Constants.PREF_AUDIO_INPUT_DEVICE_TYPE, -1); }

    public void setAudioInputDeviceType(int type) { keep(Constants.PREF_AUDIO_INPUT_DEVICE_TYPE, type); }

    public String getAudioInputDeviceName() { return words(Constants.PREF_AUDIO_INPUT_DEVICE_NAME, null); }

    public void setAudioInputDeviceName(String name) { keep(Constants.PREF_AUDIO_INPUT_DEVICE_NAME, name); }

    public int getAudioBitrate() { return number(Constants.PREF_AUDIO_BITRATE, Constants.DEFAULT_AUDIO_BITRATE); }

    public void setAudioBitrate(int bitrate) { keep(Constants.PREF_AUDIO_BITRATE, bitrate); }

    public int getAudioSamplingRate() { return number(Constants.PREF_AUDIO_SAMPLING_RATE, Constants.DEFAULT_AUDIO_SAMPLING_RATE); }

    public void setAudioSamplingRate(int samplingRate) { keep(Constants.PREF_AUDIO_SAMPLING_RATE, samplingRate); }

    public boolean isNoiseSuppressionEnabled() { return flag("audio_noise_suppression", false); }

    public void setNoiseSuppressionEnabled(boolean enabled) { keep("audio_noise_suppression", enabled); }

    // ---- what is written on a film

    public String getWatermarkOption() { return words(Constants.PREF_WATERMARK_OPTION, Constants.DEFAULT_WATERMARK_OPTION); }

    public String getWatermarkCustomText() { return words(Constants.PREF_WATERMARK_CUSTOM_TEXT, ""); }

    public void setWatermarkCustomText(String text) { keep(Constants.PREF_WATERMARK_CUSTOM_TEXT, text != null ? text : ""); }

    public long getWatermarkUpdateInterval() { return sharedPreferences.getLong(Constants.PREF_WATERMARK_UPDATE_INTERVAL, 5000L); }

    public void setWatermarkUpdateInterval(long intervalMs) { keep(Constants.PREF_WATERMARK_UPDATE_INTERVAL, Math.max(500, intervalMs)); }

    public String getWatermarkLocationFormat() {
        String f = words(Constants.PREF_WATERMARK_LOCATION_FORMAT, "coordinates");
        if (!"city_country".equals(f)) return f;
        keep(Constants.PREF_WATERMARK_LOCATION_FORMAT, "address");       // its name in old versions
        return "address";
    }

    public void setWatermarkLocationFormat(String format) {
        keep(Constants.PREF_WATERMARK_LOCATION_FORMAT, format != null ? format : "coordinates");
    }

    public boolean isUtmEnabled() { return flag(Constants.PREF_WATERMARK_UTM, false); }

    public void setUtmEnabled(boolean enabled) { keep(Constants.PREF_WATERMARK_UTM, enabled); }

    public boolean isSpeedEnabled() { return flag(Constants.PREF_WATERMARK_SPEED, false); }

    public void setSpeedEnabled(boolean enabled) { keep(Constants.PREF_WATERMARK_SPEED, enabled); }

    public boolean isAltitudeEnabled() { return flag(Constants.PREF_WATERMARK_ALTITUDE, false); }

    public void setAltitudeEnabled(boolean enabled) { keep(Constants.PREF_WATERMARK_ALTITUDE, enabled); }

    public boolean isAccuracyEnabled() { return flag(Constants.PREF_WATERMARK_ACCURACY, false); }

    public void setAccuracyEnabled(boolean enabled) { keep(Constants.PREF_WATERMARK_ACCURACY, enabled); }

    public boolean isCompassEnabled() { return flag(Constants.PREF_WATERMARK_COMPASS, false); }

    public void setCompassEnabled(boolean enabled) { keep(Constants.PREF_WATERMARK_COMPASS, enabled); }

    public boolean isNoiseEnabled() { return flag(Constants.PREF_WATERMARK_NOISE, false); }

    public void setNoiseEnabled(boolean enabled) { keep(Constants.PREF_WATERMARK_NOISE, enabled); }

    public boolean isWeatherEnabled() { return flag(Constants.PREF_WATERMARK_WEATHER, false); }

    public void setWeatherEnabled(boolean enabled) { keep(Constants.PREF_WATERMARK_WEATHER, enabled); }

    public boolean isNetworkWarningShown() { return flag(Constants.PREF_WATERMARK_NETWORK_WARNING_SHOWN, false); }

    public void setNetworkWarningShown(boolean shown) { keep(Constants.PREF_WATERMARK_NETWORK_WARNING_SHOWN, shown); }

    public boolean isTimezoneEnabled() { return flag(Constants.PREF_WATERMARK_TIMEZONE, false); }

    public void setTimezoneEnabled(boolean enabled) { keep(Constants.PREF_WATERMARK_TIMEZONE, enabled); }

    public String getTimezoneFormat() { return words(Constants.PREF_WATERMARK_TIMEZONE_FORMAT, "gmt_only"); }

    public void setTimezoneFormat(String format) { keep(Constants.PREF_WATERMARK_TIMEZONE_FORMAT, format); }

    // ---- a screen film and the hover button

    public String getCurrentRecordingMode() { return words("current_recording_mode", Constants.MODE_FADCAM); }

    public void setCurrentRecordingMode(String mode) { keep("current_recording_mode", mode); }

    public boolean isScreenRecordingInProgress() { return flag(Constants.PREF_IS_SCREEN_RECORDING_IN_PROGRESS, false); }

    public void setScreenRecordingInProgress(boolean inProgress) { keep(Constants.PREF_IS_SCREEN_RECORDING_IN_PROGRESS, inProgress); }

    public String getScreenRecordingState() { return words(Constants.PREF_SCREEN_RECORDING_STATE, "NONE"); }

    public void setScreenRecordingState(String state) { keep(Constants.PREF_SCREEN_RECORDING_STATE, state); }

    public boolean isScreenRecordingMuted() { return flag(Constants.PREF_SCREEN_RECORDING_MUTED, false); }

    public void setScreenRecordingMuted(boolean muted) { keep(Constants.PREF_SCREEN_RECORDING_MUTED, muted); }

    public String getScreenRecordingAudioSource() { return words(Constants.PREF_SCREEN_RECORDING_AUDIO_SOURCE, Constants.AUDIO_SOURCE_MIC); }

    public void setScreenRecordingAudioSource(String audioSource) { keep(Constants.PREF_SCREEN_RECORDING_AUDIO_SOURCE, audioSource); }

    /** The size chosen, else this screen's own, always the long side first. */
    public Size getScreenRecordingResolution() {
        String saved = words(Constants.PREF_SCREEN_RECORDING_RESOLUTION, null);
        if (saved != null) {
            try {
                String[] side = saved.split("x");
                return new Size(Integer.parseInt(side[0]), Integer.parseInt(side[1]));
            } catch (NumberFormatException | ArrayIndexOutOfBoundsException ignored) { }      // no size: as if never chosen
        }
        WindowManager wm = (WindowManager) context.getSystemService(Context.WINDOW_SERVICE);
        Point p = new Point();
        if (wm != null) wm.getDefaultDisplay().getRealSize(p);
        return p.x > 0 && p.y > 0 ? new Size(Math.max(p.x, p.y), Math.min(p.x, p.y))
                : new Size(Constants.DEFAULT_SCREEN_RECORDING_WIDTH, Constants.DEFAULT_SCREEN_RECORDING_HEIGHT);
    }

    /** Whoever picks another size gets films without black bars; whoever had one keeps the bars they had. */
    public void setScreenRecordingResolution(int width, int height) {
        String now = width + "x" + height;
        SharedPreferences.Editor e = sharedPreferences.edit().putString(Constants.PREF_SCREEN_RECORDING_RESOLUTION, now);
        if (!sharedPreferences.contains(SCREEN_FILM_FILL) && !now.equals(words(Constants.PREF_SCREEN_RECORDING_RESOLUTION, null))) {
            e.putBoolean(SCREEN_FILM_FILL, true);
        }
        e.apply();
    }

    public static final String SCREEN_FILM_FILL = "screen_film_fill";

    /** Fill the film's shape and cut the rest, or keep all of the screen with bars. */
    public boolean isScreenFilmFill() {
        return flag(SCREEN_FILM_FILL, !sharedPreferences.contains(Constants.PREF_SCREEN_RECORDING_RESOLUTION));
    }

    public void setScreenFilmFill(boolean fill) { keep(SCREEN_FILM_FILL, fill); }

    public int getScreenRecordingFrameRate() { return number(Constants.PREF_SCREEN_RECORDING_FPS, Constants.DEFAULT_SCREEN_RECORDING_FPS); }

    public void setScreenRecordingFrameRate(int fps) { keep(Constants.PREF_SCREEN_RECORDING_FPS, fps); }

    /** 0 is Auto. */
    public int getScreenRecordingBitrate() {
        return number(Constants.PREF_SCREEN_RECORDING_BITRATE, Constants.DEFAULT_SCREEN_RECORDING_BITRATE);
    }

    public void setScreenRecordingBitrate(int bitrate) { keep(Constants.PREF_SCREEN_RECORDING_BITRATE, bitrate); }

    /** "auto" goes by how the phone is held. */
    public String getScreenRecordingOrientation() { return words(Constants.PREF_SCREEN_RECORDING_ORIENTATION, "auto"); }

    public void setScreenRecordingOrientation(String orientation) { keep(Constants.PREF_SCREEN_RECORDING_ORIENTATION, orientation); }

    public boolean isFloatingControlsEnabled() { return flag(Constants.PREF_FLOATING_CONTROLS_ENABLED, false); }

    public void setFloatingControlsEnabled(boolean enabled) { keep(Constants.PREF_FLOATING_CONTROLS_ENABLED, enabled); }

    public boolean isMenuAutoPauseEnabled() { return flag("fadrec_menu_auto_pause", true); }

    public void setMenuAutoPauseEnabled(boolean enabled) { keep("fadrec_menu_auto_pause", enabled); }

    public boolean isFloatingButtonTintEnabled() { return flag("fadrec_button_state_tint", true); }

    public void setFloatingButtonTintEnabled(boolean enabled) { keep("fadrec_button_state_tint", enabled); }

    // ---- filming by itself, and Detect

    public boolean isMotionModeEnabled() { return flag(Constants.PREF_MOTION_MODE_ENABLED, false); }

    public void setMotionModeEnabled(boolean enabled) { keep(Constants.PREF_MOTION_MODE_ENABLED, enabled); }

    public boolean isSoundTriggerEnabled() { return flag("capture_sound_trigger", false); }

    public void setSoundTriggerEnabled(boolean enabled) { keep("capture_sound_trigger", enabled); }

    public String getMotionTriggerMode() { return words(Constants.PREF_MOTION_TRIGGER_MODE, "any_motion"); }

    public void setMotionTriggerMode(String mode) { keep(Constants.PREF_MOTION_TRIGGER_MODE, mode); }

    public int getMotionSensitivity() { return number(Constants.PREF_MOTION_SENSITIVITY, 80); }

    public void setMotionSensitivity(int value) { keep(Constants.PREF_MOTION_SENSITIVITY, Math.max(0, Math.min(100, value))); }

    public int getMotionAnalysisFps() {
        int fps = number(Constants.PREF_MOTION_ANALYSIS_FPS, 6);
        return fps > 0 ? fps : 6;
    }

    public void setMotionAnalysisFps(int fps) { keep(Constants.PREF_MOTION_ANALYSIS_FPS, Math.max(1, fps)); }

    public int getMotionDebounceMs() { return number(Constants.PREF_MOTION_DEBOUNCE_MS, 220); }

    public void setMotionDebounceMs(int debounceMs) { keep(Constants.PREF_MOTION_DEBOUNCE_MS, Math.max(0, debounceMs)); }

    public int getMotionPostRollMs() { return number(Constants.PREF_MOTION_POST_ROLL_MS, 10000); }

    public void setMotionPostRollMs(int postRollMs) { keep(Constants.PREF_MOTION_POST_ROLL_MS, Math.max(0, postRollMs)); }

    public int getMotionPreRollSeconds() { return number(Constants.PREF_MOTION_PRE_ROLL_SECONDS, 2); }

    public void setMotionPreRollSeconds(int seconds) { keep(Constants.PREF_MOTION_PRE_ROLL_SECONDS, Math.max(0, seconds)); }

    public boolean isMotionAutoTorchEnabled() { return flag(Constants.PREF_MOTION_AUTO_TORCH_ENABLED, false); }

    public void setMotionAutoTorchEnabled(boolean enabled) { keep(Constants.PREF_MOTION_AUTO_TORCH_ENABLED, enabled); }

    public boolean isMotionDebugUiActive() { return flag(Constants.PREF_MOTION_DEBUG_UI_ACTIVE, false); }

    public void setMotionDebugUiActive(boolean active) { keep(Constants.PREF_MOTION_DEBUG_UI_ACTIVE, active); }

    public boolean isDigitalForensicsEnabled() { return flag(Constants.PREF_DF_ENABLED, false); }

    public void setDigitalForensicsEnabled(boolean enabled) { keep(Constants.PREF_DF_ENABLED, enabled); }

    public boolean isDfEventPersonEnabled() { return flag(Constants.PREF_DF_EVENT_PERSON, true); }

    public void setDfEventPersonEnabled(boolean enabled) { keep(Constants.PREF_DF_EVENT_PERSON, enabled); }

    public boolean isDfEventVehicleEnabled() { return flag(Constants.PREF_DF_EVENT_VEHICLE, true); }

    public void setDfEventVehicleEnabled(boolean enabled) { keep(Constants.PREF_DF_EVENT_VEHICLE, enabled); }

    public boolean isDfEventPetEnabled() { return flag(Constants.PREF_DF_EVENT_PET, true); }

    public void setDfEventPetEnabled(boolean enabled) { keep(Constants.PREF_DF_EVENT_PET, enabled); }

    public boolean isDfDangerousObjectEnabled() { return flag(Constants.PREF_DF_EVENT_DANGEROUS_OBJECT, true); }

    public void setDfDangerousObjectEnabled(boolean enabled) { keep(Constants.PREF_DF_EVENT_DANGEROUS_OBJECT, enabled); }

    public boolean isDfOverlayEnabled() { return flag(Constants.PREF_DF_OVERLAY_ENABLED, false); }

    public void setDfOverlayEnabled(boolean enabled) { keep(Constants.PREF_DF_OVERLAY_ENABLED, enabled); }

    public boolean isDfDailySummaryEnabled() { return flag(Constants.PREF_DF_DAILY_SUMMARY_ENABLED, false); }

    public void setDfDailySummaryEnabled(boolean enabled) { keep(Constants.PREF_DF_DAILY_SUMMARY_ENABLED, enabled); }

    public boolean isDfHeatmapEnabled() { return flag(Constants.PREF_DF_HEATMAP_ENABLED, false); }

    public void setDfHeatmapEnabled(boolean enabled) { keep(Constants.PREF_DF_HEATMAP_ENABLED, enabled); }

    public boolean isDfEvidenceCollectionEnabled() { return flag(Constants.PREF_DF_EVIDENCE_ENABLED, true); }

    public void setDfEvidenceCollectionEnabled(boolean enabled) { keep(Constants.PREF_DF_EVIDENCE_ENABLED, enabled); }

    private static String scope(String s) { return "people".equals(s) || "objects".equals(s) ? s : "both"; }

    public String getDfCaptureScope() { return scope(words(Constants.PREF_DF_CAPTURE_SCOPE, "both")); }

    public void setDfCaptureScope(String scope) { keep(Constants.PREF_DF_CAPTURE_SCOPE, scope(scope)); }

    // ---- the remote

    public RemoteStreamManager.StreamingMode getStreamingMode() {
        return one("pref_streaming_mode", RemoteStreamManager.StreamingMode.STREAM_AND_SAVE);
    }

    public void setStreamingMode(RemoteStreamManager.StreamingMode mode) { keep("pref_streaming_mode", mode.name()); }
}
