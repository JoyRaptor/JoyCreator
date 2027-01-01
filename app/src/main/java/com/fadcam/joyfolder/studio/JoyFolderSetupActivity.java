package com.fadcam.joyfolder.studio;

import android.content.Context;
import android.content.Intent;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.StatFs;
import android.provider.DocumentsContract;
import android.text.format.Formatter;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;

import com.fadcam.joyfolder.FileKind;
import com.fadcam.joyfolder.FolderIndex;
import com.fadcam.joyfolder.JoyFolder;
import com.fadcam.joyfolder.Placement;
import com.fadcam.joyfolder.android.JoyFolderHome;

/**
 * "Your Joy Creator folder": choose it, reconnect it, bring projects back from it.
 *
 * <p>One screen, three states: not chosen yet; chosen and working; chosen but unreachable (SD
 * card out, permission revoked). Built in code in the app's own language (old black, zinc greys,
 * flat pills) so it needs no layout or string resources.</p>
 */
public class JoyFolderSetupActivity extends AppCompatActivity {

    // The house tokens (Studio), so this screen reads as Joy Creator and follows any change to them
    // (app-shell lane 11-14: the tablet showed it as a flat stock-grey screen with system type).
    private static final int GROUND = com.fadcam.ui.faditor.Studio.GROUND;
    private static final int PANEL = com.fadcam.ui.faditor.Studio.PANEL;
    private static final int PANEL_2 = com.fadcam.ui.faditor.Studio.RAISED;
    private static final int TEXT = com.fadcam.ui.faditor.Studio.INK;
    private static final int MUTED = com.fadcam.ui.faditor.Studio.INK_DIM;
    private static final int CAREFUL = com.fadcam.ui.faditor.Studio.CAREFUL;
    /** A wide screen (tablet, landscape) gets a centred column this wide, not a page-wide stretch. */
    private static final int COLUMN_MAX_DP = 560;

    private TextView where, detail, progress;
    private LinearLayout consent, actions;
    private TextView consentText;
    private boolean busy;

    private final ActivityResultLauncher<Intent> picker = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(), result -> {
                Uri tree = result.getData() == null ? null : result.getData().getData();
                if (result.getResultCode() == RESULT_OK && tree != null) onPicked(tree);
            });

    public static Intent intent(Context c) {
        return new Intent(c, JoyFolderSetupActivity.class);
    }

    private static final String EXTRA_REQUIRED = "required";
    /** Opened as the first step before using the app: no way past it but choosing a folder. */
    private boolean required;

    /**
     * Choosing the folder comes first (the owner's ruling, 2026-10-14): one body of work from day
     * one, instead of work piling up inside the app and a migration later. Call from the main
     * screen; opens this screen as a required step when no folder has been chosen yet. Skipped
     * only where Android has no folder picker (some TVs and watches): work then stays in the app.
     */
    public static void requireChoice(android.app.Activity from) {
        Intent required = requiredIntent(from);
        if (required != null) from.startActivity(required);
    }

    /**
     * The required folder step, or null when it is not due (a folder is chosen, or this device has no folder picker).
     * The intro uses it to go straight on to the folder step, so the lobby never flashes between them (SHELL-37).
     */
    @androidx.annotation.Nullable
    public static Intent requiredIntent(Context c) {
        if (JoyFolderHome.isChosen(c)) return null;
        if (JoyFolderHome.pickerIntent().resolveActivity(c.getPackageManager()) == null) return null;
        return new Intent(c, JoyFolderSetupActivity.class).putExtra(EXTRA_REQUIRED, true);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setStatusBarColor(GROUND);
        getWindow().setNavigationBarColor(GROUND);
        getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(GROUND));
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(GROUND);
        scroll.setFillViewport(true);
        // A frame that centres the column; on a phone the column is the full width, as before.
        android.widget.FrameLayout frame = new android.widget.FrameLayout(this);
        frame.setBackgroundColor(GROUND);
        scroll.addView(frame, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(20), dp(20), dp(20), dp(32));
        int screenDp = getResources().getConfiguration().screenWidthDp;
        android.widget.FrameLayout.LayoutParams colLp = new android.widget.FrameLayout.LayoutParams(
                screenDp > COLUMN_MAX_DP ? dp(COLUMN_MAX_DP) : ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER_HORIZONTAL);
        if (screenDp > COLUMN_MAX_DP) colLp.topMargin = dp(48);
        frame.addView(col, colLp);

        required = getIntent().getBooleanExtra(EXTRA_REQUIRED, false);
        if (required) {
            // Back leaves the app rather than slipping past the choice.
            getOnBackPressedDispatcher().addCallback(this, new androidx.activity.OnBackPressedCallback(true) {
                @Override
                public void handleOnBackPressed() {
                    if (JoyFolderHome.isChosen(JoyFolderSetupActivity.this)) finish();
                    else finishAffinity();
                }
            });
        } else {
            TextView close = text("‹ Back", 15, MUTED, false);
            close.setPadding(0, dp(4), 0, dp(12));
            close.setOnClickListener(v -> finish());
            tooltip(close, "Back");
            col.addView(close);
        }

        TextView title = text(required ? "First, choose where your work lives" : "Your Joy Creator folder", 26, TEXT, true);
        com.fadcam.ui.type.Type.display(title, com.fadcam.ui.type.Type.EXTRA);
        col.addView(title);
        TextView why = text("Everything you make is kept in one folder you choose: projects, drawings, recordings and "
                + "exports. Removing the app never loses your work. You can open it in any file manager, back it up, "
                + "or move it to a new phone." + (required ? " You can move it later in Settings → Joy Creator folder." : ""),
                15, MUTED, false);
        why.setPadding(0, dp(8), 0, dp(16));
        col.addView(why);

        LinearLayout status = panel();
        where = text("", 16, TEXT, true);
        detail = text("", 14, MUTED, false);
        detail.setPadding(0, dp(4), 0, 0);
        status.addView(where);
        status.addView(detail);
        col.addView(status);

        consent = panel();
        consentText = text("", 14, TEXT, false);
        consent.addView(consentText);
        LinearLayout consentButtons = row();
        consentButtons.addView(pill("Just the projects", false, v -> startSync(false)));
        View gap = new View(this);
        gap.setLayoutParams(new LinearLayout.LayoutParams(dp(8), 1));
        consentButtons.addView(gap);
        consentButtons.addView(pill("Copy them too", true, v -> startSync(true)));
        consent.addView(consentButtons);
        consent.setVisibility(View.GONE);
        col.addView(consent);

        progress = text("", 14, MUTED, false);
        progress.setPadding(0, dp(12), 0, 0);
        col.addView(progress);

        actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.VERTICAL);
        actions.setPadding(0, dp(16), 0, 0);
        // DR3-b: stacked actions are full-width pills, the same shape as the intro's buttons (they were content-wide and left-hung).
        actions.setOnHierarchyChangeListener(new ViewGroup.OnHierarchyChangeListener() {
            @Override public void onChildViewAdded(View parent, View child) {
                if (child instanceof TextView) {
                    ViewGroup.LayoutParams lp = child.getLayoutParams();
                    if (lp != null) lp.width = ViewGroup.LayoutParams.MATCH_PARENT;
                }
            }
            @Override public void onChildViewRemoved(View parent, View child) { }
        });
        col.addView(actions);

        setContentView(scroll);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!busy) refresh();
    }

    // ── States ───────────────────────────────────────────────────────────

    private void refresh() {
        actions.removeAllViews();
        Uri tree = JoyFolderHome.treeUri(this);
        if (tree == null) {
            where.setText(com.fadcam.R.string.folder_setup_not_chosen);
            detail.setText(com.fadcam.R.string.folder_setup_only_in_app);
            actions.addView(pill("Make my Joy Creator folder", true, v -> pick(
                    "In the next screen, tap the new-folder button, name it Joy Creator, then tap Use this folder.")));
            actions.addView(spacer());
            actions.addView(pill("I already have one", false, v -> pick(
                    "Find your Joy Creator folder, open it, then tap Use this folder.")));
            return;
        }
        where.setText(JoyFolderHome.describe(tree));
        if (required) {
            actions.addView(pill("Start creating", true, v -> finish()));
            actions.addView(spacer());
        }
        if (!JoyFolderHome.isReachable(this)) {
            where.setTextColor(CAREFUL);
            detail.setText("Joy Creator can't reach this folder right now. Nothing has been lost. If it's on an SD card, "
                    + "put the card back; otherwise reconnect it below.");
            actions.addView(pill("Reconnect the folder", true, v -> pick("Find your Joy Creator folder and tap Use this folder.")));
            return;
        }
        where.setTextColor(TEXT);
        detail.setText(com.fadcam.R.string.folder_setup_checking);
        JoyFolderHome.io().execute(() -> {
            int inFolder = countProjects();
            long atRisk = JoyFolderHome.copyMediaAllowed(this) ? 0 : StudioMirror.bytesAtRisk(this);
            com.fadcam.joyfolder.Suggestions.Suggestion offer;
            try {
                offer = StudioMirror.suggestion(this, dismissedSuggestions());
            } catch (Exception e) {
                offer = null;
            }
            final com.fadcam.joyfolder.Suggestions.Suggestion earned = offer;
            runOnUiThread(() -> {
                int left = StudioMirror.stillToCopy(this);
                detail.setText((inFolder == 1 ? "1 project is kept here." : inFolder + " projects are kept here.")
                        + (left == 0 ? "" : "\n" + getResources().getQuantityString(com.fadcam.R.plurals.folder_copying_left, left, left)));
                if (atRisk > 0 && consent.getVisibility() != View.VISIBLE) showConsent(atRisk, inFolder == 0);
                if (earned != null && !isFinishing()) addSuggestionRow(earned);
            });
        });
        addRecordingsRow();
        actions.addView(pill("Save all projects into the folder now", false,
                v -> startSync(JoyFolderHome.copyMediaAllowed(this))));
        actions.addView(spacer());
        actions.addView(pill("Bring back projects from the folder", false, v -> restoreOnly()));
        actions.addView(spacer());
        actions.addView(pill("Use a different folder", false, v -> askToChange()));
    }

    /** FOLD-oldfolder: what is copied, and what stays in the old folder, is said before the change and not after it. */
    private void askToChange() {
        com.fadcam.ui.faditor.StudioDialog.builder(this).kind(com.fadcam.ui.dialogkit.DialogKind.YES_NO)
                .setTitle(getString(com.fadcam.R.string.folder_change_title))
                .setMessage(getString(com.fadcam.R.string.folder_change_message))
                .setPositiveButton(getString(com.fadcam.R.string.folder_change_yes), (d, w) -> pick(getString(com.fadcam.R.string.folder_change_hint)))
                .setNegativeButton(getString(com.fadcam.R.string.folder_change_no), null)
                .show();
    }

    private int countProjects() {
        JoyFolder jf = JoyFolderHome.open(this);
        if (jf == null) return 0;
        try {
            jf.index.scan(jf.fs);
        } catch (Exception e) {
            return 0;
        }
        int n = 0;
        for (FolderIndex.Item it : jf.index.items()) {
            if (FileKind.of(Placement.nameOf(it.path)) == FileKind.PROJECT) n++;
        }
        return n;
    }

    private void pick(String hint) {
        progress.setText(hint);
        try {
            picker.launch(JoyFolderHome.pickerIntent());
        } catch (android.content.ActivityNotFoundException e) {
            progress.setText(com.fadcam.R.string.folder_setup_no_picker);
        }
    }

    private void onPicked(Uri tree) {
        if (isStorageRoot(tree)) {
            progress.setText(com.fadcam.R.string.folder_setup_top_of_storage);
            return;
        }
        Uri previous = JoyFolderHome.treeUri(this);
        Runnable notChanged = StudioMirror.folderChanges(this, tree);
        try {
            JoyFolderHome.choose(this, tree);
        } catch (SecurityException e) {
            notChanged.run();
            progress.setText(com.fadcam.R.string.folder_setup_not_allowed);
            return;
        }
        carryRecorderAlong(previous);
        busy = true;
        progress.setText(com.fadcam.R.string.folder_setup_setting_up);
        JoyFolderHome.io().execute(() -> {
            JoyFolder jf = JoyFolderHome.open(this);
            if (jf == null) {
                runOnUiThread(() -> {
                    busy = false;
                    progress.setText(com.fadcam.R.string.folder_setup_cant_write);
                    refresh();
                });
                return;
            }
            StudioMirror.followFolder(this);   // before anything is copied into it
            long atRisk = StudioMirror.bytesAtRisk(this);
            runOnUiThread(() -> {
                if (atRisk > 0 && !JoyFolderHome.copyMediaAllowed(this)) {
                    busy = false;   // the consent buttons must answer
                    refresh();
                    showConsent(atRisk, true);
                    progress.setText("");
                } else {
                    // Nothing at risk yet (a new person, or every file already in the folder): there was
                    // nothing to say no to, so the pictures and clips they make from now on are copied too.
                    // This used to save "no" here, so every new person's media stayed only inside the app
                    // for good (launch bug hunt 11-15, A5).
                    startSync(atRisk == 0 || JoyFolderHome.copyMediaAllowed(this));
                }
            });
        });
    }

    private void showConsent(long bytes, boolean firstTime) {
        String free = freeSpace();
        consentText.setText(getString(com.fadcam.R.string.jw_folder_consent, Formatter.formatShortFileSize(this, bytes))
                + (free == null ? "" : getString(com.fadcam.R.string.jw_folder_consent_free, free))
                + (firstTime ? "" : getString(com.fadcam.R.string.jw_folder_consent_again)));
        consent.setVisibility(View.VISIBLE);
    }

    private void startSync(boolean copyMedia) {
        consent.setVisibility(View.GONE);
        JoyFolderHome.setCopyMediaAllowed(this, copyMedia);
        busy = true;
        progress.setText(com.fadcam.R.string.folder_setup_copying);
        final Uri into = JoyFolderHome.treeUri(this);
        JoyFolderHome.io().execute(() -> {
            int restored = 0;
            String problem = null;
            try {
                restored = StudioMirror.restoreMissing(this, name -> runOnUiThread(() -> progress.setText(progress.getContext().getString(com.fadcam.R.string.jw_bringing_back, name))));
            } catch (Exception e) {
                problem = e.getMessage();
            }
            StudioMirror.Result r = StudioMirror.mirrorAll(this, new StudioMirror.Progress() {
                private String now = "";
                @Override public void onStep(String name) { }
                @Override public void onStep(String name, int at, int of) {
                    now = getString(com.fadcam.R.string.folder_copying_project, at, of, name);
                    say(now);
                }
                @Override public void onFile(long done, long of) {
                    say(getString(com.fadcam.R.string.folder_copying_file, now,
                            Formatter.formatShortFileSize(JoyFolderSetupActivity.this, done), Formatter.formatShortFileSize(JoyFolderSetupActivity.this, of)));
                }
            });
            int without;
            boolean noRoom = r.full;
            try {
                cc.joycreator.joybrush.android.library.DrawingLibrary.Copied drawings = cc.joycreator.joybrush.android.library.DrawingLibrary.copyAll(this,
                        (at, of) -> say(getString(com.fadcam.R.string.folder_copying_drawing, at, of)));
                without = drawings.getWithout();
                noRoom |= drawings.getFull();
            } catch (Exception e) {
                without = 1;
                android.util.Log.w("JoyFolderSetup", "the drawings are not all copied; the lobby goes on", e);
            }
            say(getString(com.fadcam.R.string.folder_copying_supplies));
            if (!noRoom) SuppliesFolderCopy.sync(this);
            final boolean full = noRoom;
            final int left = StudioMirror.stillToCopy(this) + without;
            final int back = restored;
            final String err = problem;
            runOnUiThread(() -> {
                busy = false;
                if (!JoyFolderHome.samePlace(into, JoyFolderHome.treeUri(this))) return;   // changed again meanwhile: that copying speaks for itself
                // How many projects the folder holds is said once, above (refresh): this counted only the app's own, and
                // "0 projects are in your folder" stood beside "1 project is kept here" (DR3-n).
                StringBuilder sb = new StringBuilder(left == 0 ? "Done."
                        : getResources().getQuantityString(full ? com.fadcam.R.plurals.folder_copying_full
                                : com.fadcam.R.plurals.folder_copying_not_over, left, left));
                if (back > 0) sb.append(back == 1 ? " 1 project was brought back from it." : " " + back + " projects were brought back from it.");
                if (r.filesCopied > 0) sb.append(" Copied ").append(r.filesCopied).append(r.filesCopied == 1 ? " file (" : " files (")
                        .append(Formatter.formatShortFileSize(this, r.bytesCopied)).append(").");
                if (left == 0 && (err != null || !r.problems.isEmpty())) {
                    sb.append("\n\n").append(r.problems.size() + (err == null ? 0 : 1))
                            .append(" item(s) couldn't be copied. They are still safe inside the app; the next save tries again.");
                }
                progress.setText(sb.toString());
                refresh();
            });
        });
    }

    private void say(String words) {
        runOnUiThread(() -> progress.setText(words));
    }

    private void restoreOnly() {
        busy = true;
        progress.setText(com.fadcam.R.string.folder_setup_looking);
        JoyFolderHome.io().execute(() -> {
            int n;
            String msg;
            try {
                n = StudioMirror.restoreMissing(this, name -> runOnUiThread(() -> progress.setText(progress.getContext().getString(com.fadcam.R.string.jw_bringing_back, name))));
                msg = n == 0 ? "Every project in the folder is already in the app."
                        : n == 1 ? "1 project brought back. It's with your other projects." : n + " projects brought back. They're with your other projects.";
            } catch (Exception e) {
                msg = "Couldn't read the folder: " + e.getMessage();
            }
            final String m = msg;
            runOnUiThread(() -> {
                busy = false;
                progress.setText(m);
                refresh();
            });
        });
    }

    // ── Recordings and exports ───────────────────────────────────────────
    //
    // The recorder's own "Storage Location" setting already saves recordings into a folder the user
    // picks, and the Library already lists that folder. Choosing the Joy Creator folder points that
    // same setting here, so recordings and exports land in the folder (and survive an uninstall).

    private com.fadcam.SharedPreferencesManager recorderPrefs() {
        return com.fadcam.SharedPreferencesManager.getInstance(this);
    }

    private boolean recordingsHere() {
        com.fadcam.SharedPreferencesManager p = recorderPrefs();
        return com.fadcam.SharedPreferencesManager.STORAGE_MODE_CUSTOM.equals(p.getStorageMode())
                && com.fadcam.utils.RecordingStoragePaths.isJoyFolder(this, p.getCustomStorageUri());
    }

    private void setRecordingsHere(boolean here) {
        com.fadcam.SharedPreferencesManager p = recorderPrefs();
        Uri tree = JoyFolderHome.treeUri(this);
        if (here && tree != null) {
            p.setCustomStorageUri(tree.toString());
            p.setStorageMode(com.fadcam.SharedPreferencesManager.STORAGE_MODE_CUSTOM);
        } else {
            p.setCustomStorageUri(null);
            p.setStorageMode(com.fadcam.SharedPreferencesManager.STORAGE_MODE_INTERNAL);
        }
        sendBroadcast(new Intent(com.fadcam.Constants.ACTION_STORAGE_LOCATION_CHANGED).setPackage(getPackageName()));
    }

    /**
     * After a folder is chosen: a recorder still saving inside the app (the default) or into the
     * previous Joy Creator folder follows the new one. A different place the user picked on purpose
     * is left alone; the screen offers to switch.
     */
    private void carryRecorderAlong(Uri previousJoy) {
        com.fadcam.SharedPreferencesManager p = recorderPrefs();
        String custom = p.getCustomStorageUri();
        boolean internal = !com.fadcam.SharedPreferencesManager.STORAGE_MODE_CUSTOM.equals(p.getStorageMode())
                || custom == null || custom.isEmpty();
        boolean wasOldJoy = previousJoy != null && previousJoy.toString().equals(custom);
        if (internal || wasOldJoy) setRecordingsHere(true);
    }

    private void addRecordingsRow() {
        LinearLayout box = panel();
        boolean here = recordingsHere();
        com.fadcam.SharedPreferencesManager p = recorderPrefs();
        String elsewhere = com.fadcam.SharedPreferencesManager.STORAGE_MODE_CUSTOM.equals(p.getStorageMode())
                && p.getCustomStorageUri() != null && !here
                ? JoyFolderHome.describe(Uri.parse(p.getCustomStorageUri())) : null;
        box.addView(text("Recordings and exports", 15, TEXT, true));
        TextView line = text(here ? "New recordings and exports are saved here."
                : elsewhere != null ? "New recordings are saved in " + elsewhere + "."
                : "New recordings and exports are kept inside the app, and are lost if the app is removed.",
                14, here ? MUTED : CAREFUL, false);
        line.setPadding(0, dp(4), 0, 0);
        box.addView(line);
        // One body of work (owner, 2026-10-14): there is a way in, never a way back into the app.
        if (!here) {
            LinearLayout buttons = row();
            buttons.addView(pill("Save them here", true, v -> {
                setRecordingsHere(true);
                progress.setText(com.fadcam.R.string.folder_setup_new_saved_here);
                refresh();
            }));
            box.addView(buttons);
        }
        LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) box.getLayoutParams();
        lp.topMargin = 0;
        lp.bottomMargin = dp(12);
        actions.addView(box);
    }

    // ── Earned folders ───────────────────────────────────────────────────
    // Folders are earned: once 20 recordings (or exports) pile up at the top, offer their folder
    // once. "Not now" is remembered per kind and never asked again.

    private static final String PREFS = "joy_folder";
    private static final String DISMISSED = "dismissed_suggestions";

    private java.util.Set<com.fadcam.joyfolder.FolderRoles.Role> dismissedSuggestions() {
        java.util.Set<com.fadcam.joyfolder.FolderRoles.Role> out =
                java.util.EnumSet.noneOf(com.fadcam.joyfolder.FolderRoles.Role.class);
        for (String n : getSharedPreferences(PREFS, MODE_PRIVATE).getStringSet(DISMISSED, java.util.Collections.emptySet())) {
            try {
                out.add(com.fadcam.joyfolder.FolderRoles.Role.valueOf(n));
            } catch (IllegalArgumentException ignored) {
            }
        }
        return out;
    }

    private void dismissSuggestion(com.fadcam.joyfolder.FolderRoles.Role role) {
        java.util.Set<String> names = new java.util.HashSet<>(
                getSharedPreferences(PREFS, MODE_PRIVATE).getStringSet(DISMISSED, java.util.Collections.emptySet()));
        names.add(role.name());
        getSharedPreferences(PREFS, MODE_PRIVATE).edit().putStringSet(DISMISSED, names).apply();
    }

    private void addSuggestionRow(com.fadcam.joyfolder.Suggestions.Suggestion s) {
        boolean recordings = s.role == com.fadcam.joyfolder.FolderRoles.Role.RECORDINGS;
        String folder = s.role.defaultName;
        String kind = recordings ? "recordings" : "exports";
        if (actions.findViewWithTag("earned") != null) return;   // two refreshes raced
        LinearLayout box = panel();
        box.setTag("earned");
        box.addView(text(s.files.size() + " " + kind + " at the top", 15, TEXT, true));
        TextView line = text("Put them in a " + folder + " folder? New " + kind + " will go there too. "
                + "Every project still finds its files.", 14, MUTED, false);
        line.setPadding(0, dp(4), 0, 0);
        box.addView(line);
        LinearLayout buttons = row();
        buttons.addView(pill("Not now", false, v -> {
            dismissSuggestion(s.role);
            actions.removeView(box);
        }));
        View gap = new View(this);
        gap.setLayoutParams(new LinearLayout.LayoutParams(dp(8), 1));
        buttons.addView(gap);
        buttons.addView(pill("Make " + folder + " folder", true, v -> {
            com.fadcam.SharedPreferencesManager p = recorderPrefs();
            if (p.isRecordingInProgress() || p.isScreenRecordingInProgress()) {
                progress.setText(com.fadcam.R.string.folder_setup_finish_recording);
                return;
            }
            busy = true;
            progress.setText(progress.getContext().getString(com.fadcam.R.string.jw_moving_into, s.files.size(), kind, folder));
            JoyFolderHome.io().execute(() -> {
                String msg;
                try {
                    int moved = StudioMirror.fileAway(this, s);
                    msg = "Moved " + moved + " " + kind + " into " + folder + ". New " + kind + " will go there too.";
                } catch (Exception e) {
                    msg = "Couldn't finish moving: " + e.getMessage() + ". Nothing was lost.";
                }
                // The Library and the recorder pick the new folder up.
                sendBroadcast(new Intent(com.fadcam.Constants.ACTION_STORAGE_LOCATION_CHANGED).setPackage(getPackageName()));
                final String done = msg;
                runOnUiThread(() -> {
                    busy = false;
                    progress.setText(done);
                    refresh();
                });
            });
        }));
        box.addView(buttons);
        LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) box.getLayoutParams();
        lp.topMargin = 0;
        lp.bottomMargin = dp(12);
        actions.addView(box, 0);
    }

    private static boolean isStorageRoot(Uri tree) {
        try {
            String id = com.fadcam.joyfolder.StorageIds.plain(DocumentsContract.getTreeDocumentId(tree));
            return id.endsWith(":");
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    private String freeSpace() {
        Uri tree = JoyFolderHome.treeUri(this);
        if (tree == null) return null;
        try {
            if (!com.fadcam.joyfolder.StorageIds.plain(DocumentsContract.getTreeDocumentId(tree)).startsWith("primary:")) return null;
            StatFs fs = new StatFs(Environment.getExternalStorageDirectory().getPath());
            return Formatter.formatShortFileSize(this, fs.getAvailableBytes());
        } catch (RuntimeException e) {
            return null;
        }
    }

    // ── Views ────────────────────────────────────────────────────────────

    private int dp(int v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics()));
    }

    private TextView text(String s, int sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        t.setLineSpacing(0, 1.2f);
        if (bold) com.fadcam.ui.type.Type.display(t, com.fadcam.ui.type.Type.SEMIBOLD);
        return t;
    }

    private LinearLayout panel() {
        LinearLayout p = new LinearLayout(this);
        p.setOrientation(LinearLayout.VERTICAL);
        p.setPadding(dp(16), dp(14), dp(16), dp(14));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(PANEL);
        bg.setCornerRadius(dp(14));
        p.setBackground(bg);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(12);
        p.setLayoutParams(lp);
        return p;
    }

    private LinearLayout row() {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.END);
        r.setPadding(0, dp(12), 0, 0);
        return r;
    }

    private View spacer() {
        View v = new View(this);
        v.setLayoutParams(new LinearLayout.LayoutParams(1, dp(10)));
        return v;
    }

    /**
     * A flat pill. Primary is the app's own "go" pill (the aqua the intro's Let me in wears, dark ink on it);
     * secondary is a zinc grey.
     */
    private TextView pill(String label, boolean primary, View.OnClickListener onClick) {
        TextView b = text(label, 15, primary ? com.fadcam.ui.faditor.Studio.ON_GO : TEXT, true);
        b.setGravity(Gravity.CENTER);
        b.setPadding(dp(18), dp(12), dp(18), dp(12));
        if (primary) {
            b.setBackgroundResource(com.fadcam.R.drawable.studio_action_pill);
        } else {
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(PANEL_2);
            bg.setCornerRadius(dp(999));
            b.setBackground(bg);
        }
        b.setOnClickListener(v -> {
            if (!busy) onClick.onClick(v);
        });
        b.setClickable(true);
        b.setFocusable(true);
        tooltip(b, label);
        b.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        return b;
    }

    private static void tooltip(View v, String label) {
        v.setContentDescription(label);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) v.setTooltipText(label);
    }
}
