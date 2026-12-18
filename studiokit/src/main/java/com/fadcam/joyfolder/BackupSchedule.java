package com.fadcam.joyfolder;

/**
 * When Joy Creator asks for a backup (BAK-1): with the weekly reminder on, once the last backup (or, with none, the first
 * day Joy Creator saw the folder) is a week old, and never more than once a day. Pure Java (run-folderbackup.sh).
 */
public final class BackupSchedule {

    private BackupSchedule() {}

    public static final long DAY_MS = 24L * 60 * 60 * 1000;
    public static final long WEEK_MS = 7 * DAY_MS;

    /**
     * @param lastBackup when the last backup finished, or 0
     * @param firstSeen  when Joy Creator first saw a chosen folder, or 0 (not yet known)
     * @param lastAsked  when it last asked, or 0
     */
    public static boolean due(boolean reminderOn, long now, long lastBackup, long firstSeen, long lastAsked) {
        if (!reminderOn) return false;
        if (lastAsked > 0 && now - lastAsked < DAY_MS && now >= lastAsked) return false;
        long since = lastBackup > 0 ? lastBackup : firstSeen;
        if (since <= 0) return false;
        return now - since >= WEEK_MS;
    }
}
