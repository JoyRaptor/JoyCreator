package com.fadcam.joyfolder.studio;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.provider.DocumentsContract;
import android.provider.OpenableColumns;
import android.text.format.DateUtils;
import android.text.format.Formatter;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;

import com.fadcam.R;
import com.fadcam.joyfolder.BackupSchedule;
import com.fadcam.joyfolder.FolderBackup;
import com.fadcam.joyfolder.JoyFolder;
import com.fadcam.joyfolder.JoyFs;
import com.fadcam.joyfolder.ReadableNames;
import com.fadcam.joyfolder.android.JoyFolderHome;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.TimeZone;

/**
 * Back up the whole Joy Creator folder as one zip to a place the person picks, and restore from one (BAK-1, 2026-12-18).
 *
 * <p>The place is Android's own save picker, so an SD card, a USB drive and cloud folders (Drive, OneDrive, Dropbox) all
 * work with no account or server of ours. The rules live in {@link FolderBackup} (pure Java, tested off the phone):
 * restoring never replaces a file. Also the weekly reminder ({@link #maybeRemind}), asked from the lobby.</p>
 *
 * <p>The copy runs on its own thread, not the folder thread: a backup of gigabytes must not hold up every autosave.</p>
 */
public class BackupActivity extends AppCompatActivity {

    private static final String TAG = "JoyBackup";
    /** Opened by the weekly reminder: says why first. */
    public static final String EXTRA_REMINDER = "backup_reminder";
    /** A place already picked (a Uri this app may write): the backup goes straight there. Used by the test door. */
    public static final String EXTRA_WRITE_TO = "backup_write_to";
    /** A backup already picked (a Uri this app may read): straight to what a restore would do. Used by the test door. */
    public static final String EXTRA_READ_FROM = "backup_read_from";

    static final String PREFS = "joy_backup";
    static final String KEY_LAST = "last_at";
    static final String KEY_LAST_NAME = "last_name";
    static final String KEY_REMIND = "remind_weekly";
    static final String KEY_FIRST = "first_seen";
    static final String KEY_ASKED = "last_asked";
    /** The backup a restore is reading now, and still there afterwards when the app was closed in the middle of it (BAK-2). */
    static final String KEY_RESTORING = "restoring";
    /** Opened because {@link #KEY_RESTORING} was still there. */
    private static final String EXTRA_CARRY_ON = "backup_carry_on";

    private static final int REQ_CREATE = 4101;
    private static final int REQ_OPEN = 4102;

    private static final int GROUND = 0xFF050507;
    private static final int PANEL = 0xF01C1C22;
    private static final int PANEL_2 = 0xFF2C2C35;
    private static final int TEXT = 0xFFE9E9EE;
    private static final int MUTED = 0xFFA1A1AC;
    private static final int CAREFUL = 0xFFFBBF24;

    private TextView title, body;
    private LinearLayout buttons;
    private volatile boolean cancel;
    private boolean busy;
    private FolderBackup.Contents surveyed;

    public static Intent intent(Context c) {
        return new Intent(c, BackupActivity.class);
    }

    // ── The weekly reminder ──────────────────────────────────────────────

    static SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    static boolean remindOn(Context c) {
        return prefs(c).getBoolean(KEY_REMIND, true);
    }

    private static boolean remindedThisRun;
    private static volatile boolean restoring;

    /**
     * The lobby's call: only when the app was opened from the launcher (a person tapping its icon), once per run. A test run
     * that starts a screen with {@code am start -n} never sees the reminder appear over the screen it drives.
     */
    public static void maybeRemindFromLauncher(Activity a) {
        if (a == null || remindedThisRun || !com.fadcam.SplashActivity.fromIcon(a.getIntent())) return;
        remindedThisRun = true;
        if (prefs(a).getString(KEY_RESTORING, null) != null && !restoring) {
            a.startActivity(intent(a).putExtra(EXTRA_CARRY_ON, true));   // before the weekly ask: half a restore comes first
            return;
        }
        maybeRemind(a);
    }

    /** From the lobby: when a backup is due, open this screen with the reminder's words. Cheap: preferences only. */
    public static void maybeRemind(Activity a) {
        try {
            if (a == null || a.isFinishing() || !JoyFolderHome.isChosen(a)) return;
            SharedPreferences p = prefs(a);
            long now = System.currentTimeMillis();
            if (p.getLong(KEY_FIRST, 0) == 0) {
                p.edit().putLong(KEY_FIRST, now).apply();
                return;
            }
            if (!BackupSchedule.due(remindOn(a), now, p.getLong(KEY_LAST, 0), p.getLong(KEY_FIRST, 0), p.getLong(KEY_ASKED, 0))) return;
            p.edit().putLong(KEY_ASKED, now).apply();
            a.startActivity(intent(a).putExtra(EXTRA_REMINDER, true));
        } catch (RuntimeException e) {
            Log.w(TAG, "backup reminder not shown", e);
        }
    }

    // ── Screens ──────────────────────────────────────────────────────────

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        FrameLayout scrim = new FrameLayout(this);
        scrim.setBackgroundColor(0x99000000);
        scrim.setContentDescription(getString(R.string.backup_close));
        scrim.setOnClickListener(v -> { if (!busy) finish(); });
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(20), dp(18), dp(20), dp(18));
        card.setClickable(true);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(PANEL);
        bg.setCornerRadius(dp(20));
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM);
        lp.setMargins(dp(10), dp(10), dp(10), dp(24));
        // A small screen or large text: the sheet scrolls, or its last buttons (Close among them) could not be reached.
        android.widget.ScrollView scroll = new android.widget.ScrollView(this);
        scroll.setBackground(bg);
        scroll.setClipToOutline(true);
        scroll.addView(card, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        scrim.addView(scroll, lp);
        title = text("", 18, TEXT, true);
        body = text("", 14, MUTED, false);
        body.setPadding(0, dp(6), 0, 0);
        buttons = new LinearLayout(this);
        buttons.setOrientation(LinearLayout.VERTICAL);
        buttons.setPadding(0, dp(14), 0, 0);
        card.addView(title);
        card.addView(body);
        card.addView(buttons);
        setContentView(scrim);
        if (savedInstanceState != null) return;   // a picker's answer is on its way
        if (!JoyFolderHome.isReachable(this)) {
            folderMissing();
        } else if (getIntent() != null && getIntent().getParcelableExtra(EXTRA_WRITE_TO) != null) {
            surveyed = null;
            writeBackup(getIntent().getParcelableExtra(EXTRA_WRITE_TO));
        } else if (getIntent() != null && getIntent().getParcelableExtra(EXTRA_READ_FROM) != null) {
            readBackup(getIntent().getParcelableExtra(EXTRA_READ_FROM));
        } else if (getIntent() != null && getIntent().getBooleanExtra(EXTRA_CARRY_ON, false)) {
            carryOn();
        } else if (getIntent() != null && getIntent().getBooleanExtra(EXTRA_REMINDER, false)) {
            reminder();
        } else {
            home();
        }
    }

    private void folderMissing() {
        show(getString(R.string.backup_folder_missing_title), getString(R.string.backup_folder_missing), CAREFUL);
        clearButtons();
        addButton(getString(R.string.backup_folder_choose), true, v -> {
            startActivity(JoyFolderSetupActivity.intent(this));
            finish();
        });
        addButton(getString(R.string.backup_close), false, v -> finish());
    }

    private String lastLine() {
        long last = prefs(this).getLong(KEY_LAST, 0);
        if (last <= 0) return getString(R.string.backup_never);
        return getString(R.string.backup_last, DateUtils.getRelativeTimeSpanString(last, System.currentTimeMillis(),
                DateUtils.MINUTE_IN_MILLIS));
    }

    private void home() {
        show(getString(R.string.backup_title), getString(R.string.backup_intro) + "\n\n" + lastLine(), null);
        clearButtons();
        addButton(getString(R.string.backup_now), true, v -> startBackup());
        addButton(getString(R.string.backup_restore), false, v -> pickBackup());
        addButton(getString(remindOn(this) ? R.string.backup_remind_on : R.string.backup_remind_off), false, v -> {
            prefs(this).edit().putBoolean(KEY_REMIND, !remindOn(this)).apply();
            home();
        });
        addButton(getString(R.string.backup_close), false, v -> finish());
    }

    private void reminder() {
        long last = prefs(this).getLong(KEY_LAST, 0);
        show(getString(R.string.backup_reminder_title), last > 0
                ? getString(R.string.backup_reminder_last, DateUtils.getRelativeTimeSpanString(last, System.currentTimeMillis(),
                        DateUtils.DAY_IN_MILLIS))
                : getString(R.string.backup_reminder_never), null);
        clearButtons();
        addButton(getString(R.string.backup_now), true, v -> startBackup());
        addButton(getString(R.string.backup_later), false, v -> finish());
        addButton(getString(R.string.backup_stop_reminding), false, v -> {
            prefs(this).edit().putBoolean(KEY_REMIND, false).apply();
            finish();
        });
    }

    // ── Back up ──────────────────────────────────────────────────────────

    private void startBackup() {
        show(getString(R.string.backup_title), getString(R.string.backup_looking), null);
        clearButtons();
        setBusy(true);
        work(() -> {
            JoyFs fs = folderFs();
            FolderBackup.Contents c = fs == null ? null : FolderBackup.survey(fs, System.currentTimeMillis());
            runOnUiThread(() -> {
                setBusy(false);
                if (isFinishing()) return;
                if (fs == null) { folderMissing(); return; }
                if (c == null) {
                    show(getString(R.string.backup_title), getString(R.string.backup_empty), null);
                    clearButtons();
                    addButton(getString(R.string.backup_close), true, v -> finish());
                    return;
                }
                surveyed = c;
                show(getString(R.string.backup_title), getString(R.string.backup_size, c.items.size(), size(c.totalBytes())), null);
                clearButtons();
                addButton(getString(R.string.backup_pick), true, v -> pickPlace());
                addButton(getString(R.string.backup_cancel), false, v -> finish());
            });
        }, this::failedBackup);
    }

    private void pickPlace() {
        String name = FolderBackup.suggestedName(System.currentTimeMillis(), TimeZone.getDefault());
        Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType("application/zip").putExtra(Intent.EXTRA_TITLE, name);
        try {
            startActivityForResult(i, REQ_CREATE);
        } catch (RuntimeException e) {
            failedBackup(e);
        }
    }

    private void writeBackup(Uri dest) {
        show(getString(R.string.backup_writing), "", null);
        clearButtons();
        addButton(getString(R.string.backup_cancel), false, v -> cancel = true);
        setBusy(true);
        cancel = false;
        final FolderBackup.Contents had = surveyed;
        work(() -> {
            JoyFs fs = folderFs();
            if (fs == null) throw new IOException(getString(R.string.backup_folder_missing_title));
            FolderBackup.Contents c = had != null ? had : FolderBackup.survey(fs, System.currentTimeMillis());
            if (c == null) throw new IOException(getString(R.string.backup_empty));
            boolean ok = false;
            try (OutputStream raw = getContentResolver().openOutputStream(dest, "w")) {
                if (raw == null) throw new IOException("the place could not be written");
                OutputStream out = new BufferedOutputStream(raw, 1 << 20);
                FolderBackup.write(fs, c, out, progress());
                out.flush();
                ok = true;
            } finally {
                if (!ok) dropUnfinished(dest);
            }
            String where = displayName(dest, FolderBackup.suggestedName(c.made, TimeZone.getDefault()));
            prefs(this).edit().putLong(KEY_LAST, System.currentTimeMillis()).putString(KEY_LAST_NAME, where).apply();
            runOnUiThread(() -> {
                setBusy(false);
                show(getString(R.string.backup_done_title), getString(R.string.backup_done, c.items.size(), size(c.totalBytes()), where), null);
                clearButtons();
                addButton(getString(R.string.backup_close), true, v -> finish());
            });
        }, this::failedBackup);
    }

    private void dropUnfinished(Uri dest) {
        try {
            DocumentsContract.deleteDocument(getContentResolver(), dest);
        } catch (Exception e) {
            Log.w(TAG, "unfinished backup not removed", e);
        }
    }

    private void failedBackup(Exception e) {
        runOnUiThread(() -> {
            setBusy(false);
            if (cancel) show(getString(R.string.backup_title), getString(R.string.backup_cancelled), null);
            else show(getString(R.string.backup_failed_title), getString(R.string.backup_failed, why(e)), CAREFUL);
            clearButtons();
            addButton(getString(R.string.backup_close), true, v -> finish());
        });
    }

    // ── Restore ──────────────────────────────────────────────────────────

    private void pickBackup() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")
                .putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"application/zip", "application/x-zip-compressed", "application/octet-stream"});
        try {
            startActivityForResult(i, REQ_OPEN);
        } catch (RuntimeException e) {
            failedRestore(e);
        }
    }

    /** The app was closed in the middle of a restore: the rest is one tap away. What came back is on its lists already. */
    private void carryOn() {
        final String zip = prefs(this).getString(KEY_RESTORING, null);
        if (zip == null) {
            home();
            return;
        }
        show(getString(R.string.backup_half_title), getString(R.string.backup_half), null);
        clearButtons();
        addButton(getString(R.string.backup_half_go), true, v -> readBackup(Uri.parse(zip)));
        addButton(getString(R.string.backup_half_not), false, v -> {
            restoreOver();
            finish();
        });
    }

    private void restoreBegins(Uri zip) {
        try {   // so the same file can still be read after the app was closed
            getContentResolver().takePersistableUriPermission(zip, Intent.FLAG_GRANT_READ_URI_PERMISSION);
        } catch (RuntimeException notLasting) {
            // then the person picks it again
        }
        restoring = true;
        prefs(this).edit().putString(KEY_RESTORING, zip.toString()).commit();   // now, not soon: the app may be closed next
    }

    private void restoreOver() {
        restoring = false;
        String zip = prefs(this).getString(KEY_RESTORING, null);
        prefs(this).edit().remove(KEY_RESTORING).apply();
        try {
            if (zip != null) getContentResolver().releasePersistableUriPermission(Uri.parse(zip), Intent.FLAG_GRANT_READ_URI_PERMISSION);
        } catch (RuntimeException neverHeld) {
            // nothing to let go
        }
    }

    private void readBackup(Uri zip) {
        show(getString(R.string.backup_restore), getString(R.string.backup_reading), null);
        clearButtons();
        setBusy(true);
        work(() -> {
            FolderBackup.Contents c;
            try (InputStream in = new BufferedInputStream(getContentResolver().openInputStream(zip), 1 << 16)) {
                c = FolderBackup.readContents(in);
            }
            JoyFs fs = c == null ? null : folderFs();
            if (c != null && fs == null) throw new IOException(getString(R.string.backup_folder_missing_title));
            FolderBackup.Plan plan = c == null ? null : FolderBackup.plan(fs, c);
            runOnUiThread(() -> {
                setBusy(false);
                if (isFinishing()) return;
                if (plan == null) {
                    show(getString(R.string.backup_not_a_backup_title), getString(R.string.backup_not_a_backup), CAREFUL);
                    clearButtons();
                    addButton(getString(R.string.backup_restore), true, v -> pickBackup());
                    addButton(getString(R.string.backup_close), false, v -> finish());
                    return;
                }
                confirm(zip, plan);
            });
        }, this::failedRestore);
    }

    private void confirm(Uri zip, FolderBackup.Plan plan) {
        String stamp = ReadableNames.stamp(plan.backup.made, TimeZone.getDefault());
        int add = plan.count(FolderBackup.Action.ADD), beside = plan.count(FolderBackup.Action.BESIDE);
        int same = plan.count(FolderBackup.Action.SAME) + plan.count(FolderBackup.Action.LEAVE);
        show(getString(R.string.backup_restore_title, stamp), getString(R.string.backup_restore_counts, plan.backup.items.size(),
                add, same, beside, stamp), null);
        clearButtons();
        if (add + beside == 0) {
            restoreOver();
            showBody(getString(R.string.backup_restore_nothing));
            addButton(getString(R.string.backup_close), true, v -> finish());
            return;
        }
        addButton(getString(R.string.backup_restore_go), true, v -> restore(zip, plan));
        addButton(getString(R.string.backup_cancel), false, v -> finish());
    }

    private void restore(Uri zip, FolderBackup.Plan plan) {
        show(getString(R.string.backup_restoring), "", null);
        clearButtons();
        addButton(getString(R.string.backup_cancel), false, v -> cancel = true);
        setBusy(true);
        cancel = false;
        restoreBegins(zip);
        work(() -> {
            JoyFolder jf = JoyFolderHome.open(this);
            if (jf == null) throw new IOException(getString(R.string.backup_folder_missing_title));
            FolderBackup.Result r;
            try {
                r = FolderBackup.restore(jf, plan, () -> {
                    InputStream in = getContentResolver().openInputStream(zip);
                    if (in == null) throw new IOException("the backup can't be opened");
                    return new BufferedInputStream(in, 1 << 20);
                }, progress());
            } finally {
                listWhatCameBack(getApplicationContext());   // also when it stopped part-way: what landed is there to use
            }
            final FolderBackup.Result done = r;
            restoreOver();
            runOnUiThread(() -> {
                setBusy(false);
                String words = getString(R.string.backup_restore_done, done.added, done.beside);
                if (done.lost.isEmpty()) {
                    show(getString(R.string.backup_restore_done_title), words, null);
                } else {   // said, never passed over: the person may have another backup
                    show(getString(R.string.backup_restore_part_title),
                            words + "\n\n" + getString(R.string.backup_restore_lost, done.lost.size(), done.lost.get(0)), CAREFUL);
                }
                clearButtons();
                addButton(getString(R.string.backup_close), true, v -> finish());
            });
        }, this::failedRestore);
    }

    /** Projects back into Studio's list, drawings onto Joy Brush's. */
    private static void listWhatCameBack(Context app) {
        try {
            StudioMirror.restoreMissing(app, what -> { });
        } catch (Exception e) {
            Log.w(TAG, "projects not brought back after the restore", e);
        }
        try {
            cc.joycreator.joybrush.android.library.DrawingLibrary.syncFromFolder(app);
        } catch (Exception e) {
            Log.w(TAG, "drawings not listed after the restore", e);
        }
    }

    private void failedRestore(Exception e) {
        restoreOver();   // the person is told here and now
        runOnUiThread(() -> {
            setBusy(false);
            show(getString(R.string.backup_restore_failed_title), getString(R.string.backup_restore_failed, cancel ? "" : why(e)), CAREFUL);
            clearButtons();
            addButton(getString(R.string.backup_close), true, v -> finish());
        });
    }

    @Override
    protected void onActivityResult(int request, int result, @Nullable Intent data) {
        super.onActivityResult(request, result, data);
        Uri u = result == RESULT_OK && data != null ? data.getData() : null;
        if (request == REQ_CREATE) {
            if (u == null) home();
            else writeBackup(u);
        } else if (request == REQ_OPEN) {
            if (u == null) home();
            else readBackup(u);
        }
    }

    @Override
    public void onBackPressed() {
        if (busy) {
            cancel = true;
            return;
        }
        super.onBackPressed();
    }

    // ── Helpers ──────────────────────────────────────────────────────────

    private interface Job {
        void run() throws Exception;
    }

    private interface Failed {
        void on(Exception e);
    }

    private void work(Job job, Failed failed) {
        Thread t = new Thread(() -> {
            try {
                job.run();
            } catch (Exception e) {
                Log.w(TAG, "backup work failed", e);
                failed.on(e);
            } catch (OutOfMemoryError e) {
                failed.on(new IOException("out of memory"));
            }
        }, "joy-backup");
        t.start();
    }

    @Nullable
    private JoyFs folderFs() {
        JoyFolder jf = JoyFolderHome.open(this);
        return jf == null ? null : JoyFolderHome.fsOf(jf);
    }

    private FolderBackup.Progress progress() {
        final long[] lastPaint = {0};
        return new FolderBackup.Progress() {
            @Override
            public void at(long done, long total) {
                long now = SystemClock.uptimeMillis();
                if (now - lastPaint[0] < 250) return;
                lastPaint[0] = now;
                runOnUiThread(() -> showBody(getString(R.string.backup_progress, size(done), size(total))));
            }

            @Override
            public boolean cancelled() {
                return cancel;
            }
        };
    }

    private void setBusy(boolean b) {
        busy = b;
        if (b) getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }

    private String size(long bytes) {
        return Formatter.formatShortFileSize(this, bytes);
    }

    private String why(Exception e) {
        for (Throwable t = e; t != null; t = t.getCause()) {   // said "write failed" on a full phone (edge hunt 12-22)
            if (t.toString().contains("ENOSPC")) return getString(R.string.backup_no_room);
        }
        String m = e == null ? null : e.getMessage();
        return cc.joycreator.joybrush.android.chrome.PlainWords.forPerson(m == null ? "" : m);
    }

    private String displayName(Uri u, String fallback) {
        try (Cursor c = getContentResolver().query(u, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (c != null && c.moveToFirst()) {
                String n = c.getString(0);
                if (n != null && !n.isEmpty()) return n;
            }
        } catch (Exception ignored) {
        }
        return fallback;
    }

    private void show(String t, String b, Integer titleColor) {
        title.setText(t);
        title.setTextColor(titleColor == null ? TEXT : titleColor);
        body.setText(b);
        body.setVisibility(b == null || b.isEmpty() ? View.GONE : View.VISIBLE);
    }

    private void showBody(String b) {
        body.setText(b);
        body.setVisibility(View.VISIBLE);
    }

    private void clearButtons() {
        buttons.removeAllViews();
    }

    private void addButton(String label, boolean primary, View.OnClickListener onClick) {
        TextView b = text(label, 15, primary ? GROUND : TEXT, true);
        b.setGravity(Gravity.CENTER);
        b.setPadding(dp(18), dp(13), dp(18), dp(13));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(primary ? TEXT : PANEL_2);
        bg.setCornerRadius(dp(999));
        b.setBackground(bg);
        b.setOnClickListener(onClick);
        b.setContentDescription(label);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) b.setTooltipText(label);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = buttons.getChildCount() == 0 ? 0 : dp(8);
        buttons.addView(b, lp);
    }

    private TextView text(String s, int sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        t.setLineSpacing(0, 1.2f);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    private int dp(int v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics()));
    }
}
