package com.fadcam.joyfolder.studio;

import android.content.ClipData;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.StatFs;
import android.provider.OpenableColumns;
import android.text.format.Formatter;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.MimeTypeMap;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import com.fadcam.R;
import com.fadcam.joyfolder.JoyFolder;
import com.fadcam.joyfolder.FileKind;
import com.fadcam.joyfolder.Placement;
import com.fadcam.joyfolder.ShareInCopy;
import com.fadcam.joyfolder.ShareInRoute;
import com.fadcam.joyfolder.android.JoyFolderHome;
import com.fadcam.joyfolder.android.SafJoyFs;
import com.fadcam.ui.faditor.FaditorEditorActivity;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.TimeZone;

/**
 * "Share to Joy Creator": a picture, clip or sound from any app lands in the Joy Creator folder.
 *
 * <p>Where it lands follows the owner's rule: with a Studio project open, beside that project's
 * file; with nothing open, in the Assets folder if the user has one, otherwise the top. Code-like
 * names ("1000004521.png") become "From ChatGPT 2026-10-14 00.05.png"; a file already in the
 * folder is not copied again. Then one tap adds it to the open project at the playhead.</p>
 */
public class ShareInActivity extends AppCompatActivity {

    private static final int GROUND = 0xFF050507;
    private static final int PANEL = 0xF01C1C22;
    private static final int PANEL_2 = 0xFF2C2C35;
    private static final int TEXT = 0xFFE9E9EE;
    private static final int MUTED = 0xFFA1A1AC;
    private static final int CAREFUL = 0xFFFBBF24;

    private LinearLayout card;
    private TextView title, body;
    private LinearLayout buttons;

    /**
     * LIB-HUNT (12-24): while files are coming in the card stays. Closed half way (a tap beside it is enough), Android took back
     * the other app's leave to read the rest, and those were never saved without a word. "Stop here" ends it and says what came in.
     */
    private volatile boolean saving, stop;

    @Override
    public void onBackPressed() {
        close();
    }

    private void close() {
        if (saving && !stop) offerStop();
        else finish();
    }

    /** On the screen once a save takes longer than a moment, or when somebody tries to close the card. */
    private void offerStop() {
        if (!saving || stop || isFinishing() || isDestroyed() || buttons.getChildCount() > 0) return;
        addButton(getString(R.string.receive_stop), false, v -> {
            stop = true;
            buttons.removeAllViews();
            show(getString(R.string.receive_stopping), "", null);
        });
    }

    /** Folder thread to screen: the save begins. */
    private void begin(List<Uri> shared, String source, BringInDialog.Choice large) {
        saving = true;
        runOnUiThread(() -> card.postDelayed(this::offerStop, 1500));
        HalfDone.shareStarts(this, shared.size());
        try {
            save(shared, source, large);
        } finally {
            HalfDone.shareDone(this);
            saving = false;
        }
    }

    /**
     * JBO-15: this pop-up stays out of the recent apps, and a task keeps that for good: a room opened from it (a drawing
     * made from a shared screenshot, a project) was missing there after Home. Whatever opens from here gets its card back.
     */
    @Override
    public void startActivityForResult(Intent intent, int requestCode, Bundle options) {
        try {
            android.app.ActivityManager am = getSystemService(android.app.ActivityManager.class);
            for (android.app.ActivityManager.AppTask t : am.getAppTasks()) {
                android.app.ActivityManager.RecentTaskInfo info = t.getTaskInfo();
                @SuppressWarnings("deprecation") int id = info == null ? -1
                        : android.os.Build.VERSION.SDK_INT >= 29 ? info.taskId : info.id;
                if (id == getTaskId()) t.setExcludeFromRecents(false);
            }
        } catch (RuntimeException e) {
            android.util.Log.w("ShareIn", "the recent apps card could not be put back", e);
        }
        super.startActivityForResult(intent, requestCode, options);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        FrameLayout scrim = new FrameLayout(this);
        scrim.setBackgroundColor(0x99000000);
        scrim.setContentDescription(scrim.getContext().getString(com.fadcam.R.string.hover_sweep_share_close));
        scrim.setOnClickListener(v -> close());
        card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(20), dp(18), dp(20), dp(18));
        card.setClickable(true);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(PANEL);
        bg.setCornerRadius(dp(20));
        card.setBackground(bg);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM);
        lp.setMargins(dp(10), dp(10), dp(10), dp(24));
        scrim.addView(card, lp);
        title = text("", 18, TEXT, true);
        body = text("", 14, MUTED, false);
        body.setPadding(0, dp(6), 0, 0);
        buttons = new LinearLayout(this);
        buttons.setOrientation(LinearLayout.VERTICAL);
        buttons.setPadding(0, dp(14), 0, 0);
        // A small screen or large text: the words scroll and the buttons stay, or Done could not be reached (LIB-SMALL, 12-24).
        LinearLayout words = new LinearLayout(this);
        words.setOrientation(LinearLayout.VERTICAL);
        words.addView(title);
        words.addView(body);
        android.widget.ScrollView scroll = new android.widget.ScrollView(this);
        scroll.addView(words);
        card.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));     // the weight only takes away: the card wraps
        card.addView(buttons);
        setContentView(scrim);

        List<Uri> shared = sharedUris(getIntent());
        // Another app may only hand over what it could have: never the name of a private file of ours (OutsideDoor).
        for (java.util.Iterator<Uri> i = shared.iterator(); i.hasNext(); ) if (!OutsideDoor.mayRead(this, i.next())) i.remove();
        // DOC-1c: words shared with no file (a note app, a page's text) become a new document in the folder.
        final String sharedText = shared.isEmpty() ? sharedText(getIntent()) : null;
        if (shared.isEmpty() && sharedText == null) {
            show("Nothing to save", "That share didn't include a file Joy Creator can keep.", null);
            addButton("Close", true, v -> finish());
            return;
        }
        // A .joypack is not filed: the pack screen shows what it holds and installs it (DR4-c).
        if (shared.size() == 1 && homeOf(shared.get(0)) == ShareInRoute.Home.PACK) {
            Uri pack = shared.get(0);
            Intent toPacks = new Intent(Intent.ACTION_SEND, null, this, cc.joycreator.textlab.PackOpenActivity.class)
                    .setType(typeOf(pack))
                    .putExtra(Intent.EXTRA_STREAM, pack)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            toPacks.setClipData(ClipData.newRawUri("", pack));   // carries the read grant to the pack screen
            startActivity(toPacks);
            finish();
            return;
        }
        if (!JoyFolderHome.isReachable(this)) {
            boolean chosen = JoyFolderHome.isChosen(this);
            show(chosen ? "Joy Creator folder unavailable" : "Choose where your work lives first",
                    chosen ? "Nothing has been lost. Reconnect your Joy Creator folder, then share again."
                            : "Shared files are kept in your Joy Creator folder, so they're never lost. Choose it once, then share again.",
                    CAREFUL);
            addButton(chosen ? "Reconnect the folder" : "Choose my folder", true, v -> {
                startActivity(JoyFolderSetupActivity.intent(this));
                finish();
            });
            addButton("Not now", false, v -> finish());
            return;
        }
        // BAK-1: a .joy package is a whole Studio project from another device: added as a new project, never over one.
        if (shared.size() == 1 && homeOf(shared.get(0)) == ShareInRoute.Home.PROJECT) {
            importProject(shared.get(0));
            return;
        }
        if (sharedText != null) {
            show("Saving…", "", null);
            JoyFolderHome.io().execute(() -> saveText(sharedText));
            return;
        }
        show(shared.size() == 1 ? "Saving…" : "Saving " + shared.size() + " files…", "", null);
        String source = sourceAppLabel();
        saving = true;
        JoyFolderHome.io().execute(() -> {
            int big = 0;
            long bigBytes = 0, all = 0;
            for (Uri u : shared) {
                long s = sizeOf(u);
                all += Math.max(0, s);
                if (homeByBytes(u) != ShareInRoute.Home.MEDIA) continue;   // a drawing or look is always copied in
                if (s > LARGE_BYTES) {
                    big++;
                    bigBytes += s;
                }
            }
            final int n = big;
            final long bytes = bigBytes, total = all;
            if (ShareInRoute.askFirst(shared.size())) runOnUiThread(() -> askAboutMany(shared, source, total, n, bytes));
            else if (n == 0) begin(shared, source, BringInDialog.Choice.COPY);
            else runOnUiThread(() -> askAboutLarge(shared, source, n, bytes));
        });
    }

    /** Far more files than anyone picks by hand: one question before they all go into the folder. */
    private void askAboutMany(List<Uri> shared, String source, long total, int big, long bigBytes) {
        if (isFinishing() || isDestroyed()) return;
        saving = false;
        buttons.removeAllViews();
        show(getString(R.string.receive_many_title, shared.size()), getString(R.string.receive_many,
                source == null ? getString(R.string.receive_many_app) : source, Formatter.formatShortFileSize(this, total)), null);
        addButton(getString(R.string.receive_many_yes, shared.size()), true, v -> {
            if (big == 0) startSaving(shared, source, BringInDialog.Choice.COPY);
            else askAboutLarge(shared, source, big, bigBytes);
        });
        addButton("Cancel", false, v -> finish());
    }

    // ── A project sent from another device (BAK-1) ───────────────────────

    /** On the import's own thread: a very large project is the person's to say yes to. Closing the card is a no. */
    private boolean askAboutProject(long bytes, boolean atLeast, long free) {
        java.util.concurrent.ArrayBlockingQueue<Boolean> answer = new java.util.concurrent.ArrayBlockingQueue<>(1);
        runOnUiThread(() -> {
            if (isFinishing() || isDestroyed()) return;
            show(getString(R.string.receive_project_large_title), getString(atLeast ? R.string.receive_project_larger
                    : R.string.receive_project_large, Formatter.formatShortFileSize(this, bytes), Formatter.formatShortFileSize(this, free)), null);
            addButton(getString(R.string.receive_project_large_yes), true, v -> {
                buttons.removeAllViews();
                show(getString(R.string.receive_project_reading), "", null);
                answer.offer(true);
            });
            addButton(getString(R.string.receive_project_large_no), false, v -> finish());
        });
        try {
            Boolean said = null;
            while (said == null && !isFinishing() && !isDestroyed()) said = answer.poll(500, java.util.concurrent.TimeUnit.MILLISECONDS);
            return said != null && said;
        } catch (InterruptedException e) {
            return false;
        }
    }

    private void importProject(Uri u) {
        show(getString(R.string.receive_project_reading), "", null);
        final android.content.Context app = getApplicationContext();
        new Thread(() -> {
            com.fadcam.ui.faditor.project.ProjectBundle.ImportResult r;
            try {
                r = com.fadcam.ui.faditor.project.ProjectBundle.importFromZip(app, u, this::askAboutProject);
            } catch (RuntimeException | OutOfMemoryError e) {
                r = new com.fadcam.ui.faditor.project.ProjectBundle.ImportResult();
                r.error = e.getMessage();
            }
            if (r.ok) StudioMirror.onProjectSaved(app, r.newProjectId);   // its copy in the Joy Creator folder
            final com.fadcam.ui.faditor.project.ProjectBundle.ImportResult got = r;
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                if (!got.ok) {
                    show(getString(R.string.receive_project_failed_title), getString(R.string.receive_project_failed,
                            cc.joycreator.joybrush.android.chrome.PlainWords.forPerson(got.error == null ? "" : got.error)), CAREFUL);
                    addButton("Close", true, v -> finish());
                    return;
                }
                String name = got.project == null ? "" : got.project.getName();
                show(getString(R.string.receive_project_done_title, name), getString(R.string.receive_project_done), null);
                addButton(getString(R.string.receive_project_open), true, v -> {
                    startActivity(new Intent(this, FaditorEditorActivity.class)
                            .putExtra(FaditorEditorActivity.EXTRA_PROJECT_ID, got.newProjectId)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                    finish();
                });
                addButton("Done", false, v -> finish());
            });
        }, "project-receive").start();
    }

    // ── Large files: the same Copy / Move / Leave rule as Add ────────────

    /** Above this a file from outside is not copied by default (same limit as the editor's Add). */
    static final long LARGE_BYTES = 25L * 1024 * 1024;

    private void askAboutLarge(List<Uri> shared, String source, int n, long bytes) {
        saving = false;
        buttons.removeAllViews();
        String size = Formatter.formatShortFileSize(this, bytes);
        show(n == 1 ? "This is a large file (" + size + ")" : n + " of these are large files (" + size + ")",
                "Copy keeps a second copy in your Joy Creator folder, so it's safe if the original goes. "
                        + "Move does that, then removes the original from where it was. "
                        + "Leave keeps it where it is: it is linked, not copied, so it is not protected by your folder.",
                null);
        addButton("Copy into my folder", true, v -> startSaving(shared, source, BringInDialog.Choice.COPY));
        addButton("Move into my folder", false, v -> startSaving(shared, source, BringInDialog.Choice.MOVE));
        addButton("Leave where it is", false, v -> startSaving(shared, source, BringInDialog.Choice.LEAVE));
        addButton("Cancel", false, v -> finish());
    }

    private void startSaving(List<Uri> shared, String source, BringInDialog.Choice large) {
        saving = true;
        buttons.removeAllViews();
        show(shared.size() == 1 ? "Saving…" : "Saving " + shared.size() + " files…", "", null);
        JoyFolderHome.io().execute(() -> begin(shared, source, large));
    }

    /** Keep a link to a shared file past this screen; false when its app only lent it for now. */
    private boolean keepLink(Uri u) {
        try {
            getContentResolver().takePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION);
            return true;
        } catch (RuntimeException e) {
            return "file".equals(u.getScheme());
        }
    }

    // ── Saving ───────────────────────────────────────────────────────────

    private static final class Saved {
        String name;
        Uri uri;
        String mime;
        boolean already;
        /** Left where it was: the project links to the original. */
        boolean linked;
        /** Asked to leave it, but its app only lent it for now, so it was copied. */
        boolean copiedInstead;
        /** Which door it went through (DR4-c); media for the old picture, clip and sound share-in. */
        ShareInRoute.Home home = ShareInRoute.Home.MEDIA;
        /** Its path in the Joy Creator folder, when it was filed there. */
        String rel;
        /** A drawing's working file once Joy Brush's list holds it; null when the list did not take it. */
        String drawingFile;
    }

    /** Which door a shared file goes through, from its name and declared type. */
    private ShareInRoute.Home homeOf(Uri u) {
        return ShareInRoute.of(displayName(u), typeOf(u));
    }

    private final java.util.Map<Uri, ShareInRoute.Home> known = new java.util.concurrent.ConcurrentHashMap<>();

    /** The same, reading the start of a file whose name says nothing about it. Never on the main thread. */
    private ShareInRoute.Home homeByBytes(Uri u) {
        ShareInRoute.Home h = known.get(u);
        if (h != null) return h;
        String name = displayName(u), end = null;
        if (ShareInRoute.isUnnamedKind(name)) {
            byte[] head = new byte[ShareInCopy.HEAD];
            int n = 0;
            try (InputStream in = open(u)) {
                for (int got; n < head.length && (got = in.read(head, n, head.length - n)) > 0; ) n += got;
                end = ShareInCopy.endingOf(head, n);
            } catch (Exception e) {
                android.util.Log.w("ShareIn", "its start can't be read; the copy says why", e);
            }
        }
        h = ShareInRoute.of(name, typeOf(u), end);
        known.put(u, h);
        return h;
    }

    /** The type its app declares, or null: also when that app no longer lets us ask. */
    private String typeOf(Uri u) {
        try {
            return getContentResolver().getType(u);
        } catch (RuntimeException e) {
            return null;
        }
    }

    private InputStream open(Uri u) throws java.io.IOException {
        InputStream in = getContentResolver().openInputStream(u);
        if (in == null) throw new java.io.IOException("couldn't read the shared file");
        return in;
    }

    /** The shared words when a share carries text and no file; null when there are none. */
    private static String sharedText(Intent intent) {
        if (intent == null || !Intent.ACTION_SEND.equals(intent.getAction())) return null;
        CharSequence t = intent.getCharSequenceExtra(Intent.EXTRA_TEXT);
        if (t == null || t.toString().trim().isEmpty()) return null;
        String subject = intent.getStringExtra(Intent.EXTRA_SUBJECT);
        String body = t.toString();
        // A page shared with its title: the title heads the note, so the note says what the link was.
        if (subject != null && !subject.trim().isEmpty() && !body.contains(subject.trim())) body = "# " + subject.trim() + "\n\n" + body;
        return body;
    }

    /** DOC-1c: the shared words saved as a new {@code .md} document at the top of the folder, then the usual result. */
    private void saveText(String text) {
        List<Saved> saved = new ArrayList<>();
        String problem = null;
        String where = "your Joy Creator folder";
        try {
            JoyFolder jf = JoyFolderHome.open(this);
            SafJoyFs saf = JoyFolderHome.fsOf(jf);
            if (jf == null || saf == null) throw new java.io.IOException("the folder can't be reached");
            String dir = jf.prepareDir(ShareInRoute.placementOf(ShareInRoute.Home.DOCUMENT), null, null,
                    ShareInRoute.kindOf(ShareInRoute.Home.DOCUMENT));
            if (!dir.isEmpty()) where = dir;
            byte[] bytes = text.replace("\r\n", "\n").getBytes(java.nio.charset.StandardCharsets.UTF_8);
            String rel = jf.addFile(dir, com.fadcam.joyfolder.DocText.nameForText(text),
                    new java.io.ByteArrayInputStream(bytes), "share-in");
            jf.saveIndex();
            Saved s = new Saved();
            s.home = ShareInRoute.Home.DOCUMENT;
            s.rel = rel;
            s.name = Placement.nameOf(rel);
            s.uri = saf.documentUri(rel);
            s.mime = "text/markdown";
            saved.add(s);
        } catch (Exception e) {
            problem = com.fadcam.joyfolder.SpaceErrors.plain(e);
        }
        final String err = problem;
        final String w = where;
        runOnUiThread(() -> showResult(saved, err, w, null, null));
    }

    private void save(List<Uri> shared, String source, BringInDialog.Choice large) {
        List<Saved> saved = new ArrayList<>();
        // Original link to its copy's link: an original goes only once its copy is confirmed whole.
        java.util.Map<String, String> toRemove = new java.util.LinkedHashMap<>();
        String problem = null;
        List<String> skipped = new ArrayList<>();
        // LIB-HUNT (12-24): one file that can't be read used to end the whole share: the ones after it were not saved, and not named.
        List<String> notSaved = new ArrayList<>();
        String whyNot = null;
        java.util.Map<String, List<String>> reasons = new java.util.LinkedHashMap<>();
        String projectId = ShareInbox.openProjectId();
        String projectName = ShareInbox.openProjectName();
        String dirShown = "";
        try {
            JoyFolder jf = JoyFolderHome.open(this);
            SafJoyFs saf = JoyFolderHome.fsOf(jf);
            if (jf == null || saf == null) throw new java.io.IOException("the folder can't be reached");
            String workRel = projectId == null ? null : StudioMirror.folderPathOf(this, projectId);
            // One home per kind of file (DR4-c): pictures, clips and sounds as ever; a drawing at the top where Joy
            // Brush keeps its copies; a look in Supplies/Looks. Made when the first file of its kind needs it.
            java.util.Map<ShareInRoute.Home, String> dirs = new java.util.EnumMap<>(ShareInRoute.Home.class);
            java.util.LinkedHashSet<String> shownDirs = new java.util.LinkedHashSet<>();
            java.util.Map<Uri, ShareInRoute.Home> homes = new java.util.LinkedHashMap<>();
            for (Uri u : shared) homes.put(u, homeByBytes(u));
            jf.index.scan(jf.fs);
            long need = 0, free = freeBytes();
            java.util.Set<Uri> counted = new java.util.HashSet<>();
            for (Uri u : shared) {
                if (homes.get(u) == ShareInRoute.Home.UNSUPPORTED || homes.get(u) == ShareInRoute.Home.PACK
                        || homes.get(u) == ShareInRoute.Home.PROJECT) continue;
                long s = sizeOf(u);
                if (homes.get(u) == ShareInRoute.Home.MEDIA && large == BringInDialog.Choice.LEAVE && s > LARGE_BYTES) continue;   // linked, not copied
                if (!counted.add(u)) continue;   // the same file twice is copied once
                // A film that is in the folder already takes no room: 3 GB of it was refused for want of 3 GB.
                if (free >= 0 && s > 0 && need + s > free && isThere(jf, u, s)) continue;
                need += Math.max(0, s);
            }
            if (free >= 0 && need > free) {
                throw new java.io.IOException("there isn't room: it needs " + Formatter.formatShortFileSize(this, need)
                        + " and the phone has " + Formatter.formatShortFileSize(this, free) + " free. Free some space and share again");
            }
            long now = System.currentTimeMillis();
            boolean over = false;   // no room, no folder, or stopped: the rest can't come in either
            int nth = 0;
            for (Uri u : shared) {
              nth++;
              if (stop && !over) {
                  over = true;
                  whyNot = getString(R.string.receive_stopped);
              }
              if (over) {
                  notSaved.add(shownName(u));
                  reasons.computeIfAbsent(whyNot, r -> new ArrayList<>()).add(shownName(u));
                  continue;
              }
              if (shared.size() > 1) sayNth(nth, shared.size(), u);
              try {
                Saved s = new Saved();
                s.mime = typeOf(u);
                s.home = homes.get(u);
                if (s.home == ShareInRoute.Home.UNSUPPORTED || s.home == ShareInRoute.Home.PACK
                        || s.home == ShareInRoute.Home.PROJECT) {   // a .joy among other files: share it on its own
                    skipped.add(shownName(u));   // not a kind of file Joy Creator keeps; said in plain words below
                    continue;
                }
                String dir = dirs.get(s.home);
                if (dir == null) {
                    dir = jf.prepareDir(ShareInRoute.placementOf(s.home), s.home == ShareInRoute.Home.MEDIA ? workRel : null,
                            null, ShareInRoute.kindOf(s.home));
                    dirs.put(s.home, dir);
                    HalfDone.shareInto(this, dirs.values());
                }
                shownDirs.add(dir.isEmpty() ? "your Joy Creator folder" : dir);
                dirShown = android.text.TextUtils.join(", ", shownDirs);
                long size = sizeOf(u);
                boolean isLarge = size > LARGE_BYTES && s.home == ShareInRoute.Home.MEDIA;
                if (isLarge && large == BringInDialog.Choice.LEAVE) {
                    if (keepLink(u)) {
                        s.linked = true;
                        s.uri = u;
                        s.name = shownName(u);
                        saved.add(s);
                        continue;
                    }
                    s.copiedInstead = true;   // its app only lent it: a link would die, so copy
                }
                String ext = s.mime == null ? null : MimeTypeMap.getSingleton().getExtensionFromMimeType(s.mime);
                ShareInCopy.Got got = ShareInCopy.bring(jf, dir, displayName(u), ext == null ? null : "." + ext, source, now,
                        TimeZone.getDefault(), size, () -> open(u), isLarge && large == BringInDialog.Choice.MOVE,
                        progressFor(shownName(u), size));   // a big drawing shows its progress too
                String rel = got.rel;
                s.already = got.already;
                s.name = Placement.nameOf(rel);
                s.rel = rel;
                s.uri = saf.documentUri(rel);
                if (s.already && s.uri != null) StudioMirror.noteAlreadyThere(s.uri.toString());
                // What it is, not what its sender called it.
                String own = MimeTypeMap.getSingleton().getMimeTypeFromExtension(FileKind.endingOf(s.name).replaceFirst("^\\.", "").toLowerCase(java.util.Locale.ROOT));
                if (own != null) s.mime = own;
                else if (s.mime == null && s.uri != null) s.mime = typeOf(s.uri);
                saved.add(s);
                HalfDone.shareCame(this, saved.size());
                if (isLarge && large == BringInDialog.Choice.MOVE && s.uri != null) toRemove.put(u.toString(), s.uri.toString());
              } catch (Exception e) {
                  android.util.Log.w("ShareIn", "not saved: " + u, e);
                  notSaved.add(shownName(u));
                  boolean noRoom = com.fadcam.joyfolder.SpaceErrors.isOutOfSpace(e), noFolder = !JoyFolderHome.isReachable(this);
                  whyNot = stop ? getString(R.string.receive_stopped)
                          : noFolder ? "your Joy Creator folder can't be reached right now" : com.fadcam.joyfolder.SpaceErrors.plain(e);
                  reasons.computeIfAbsent(whyNot, r -> new ArrayList<>()).add(shownName(u));
                  over = noRoom || noFolder || stop;
              }
            }
            try {
                jf.saveIndex();
            } catch (Exception e) {
                android.util.Log.w("ShareIn", "the folder's list was not saved; it is read again from the folder", e);   // the files are in
            }
            listDrawings(saved);
        } catch (Exception e) {
            problem = com.fadcam.joyfolder.SpaceErrors.plain(e);   // "the phone ran out of room..." in plain words
        }
        if (!notSaved.isEmpty()) {
            problem = saved.isEmpty() && notSaved.size() == 1 ? whyNot : ShareInRoute.notSavedWords(reasons);
        }
        if (!skipped.isEmpty()) {
            problem = (problem == null ? "" : problem + ". ")
                    + ShareInRoute.leftAloneWords(skipped);
        }
        // Move: the copy has landed and the index is saved; only now do the originals go.
        List<String> stuck = toRemove.isEmpty() ? new ArrayList<>() : OriginalsRemover.remove(this, toRemove);
        if (!stuck.isEmpty()) {
            problem = (problem == null ? "" : problem + ". ")
                    + "The copy is safe, but these originals couldn't be removed, so delete them yourself: "
                    + android.text.TextUtils.join(", ", stuck);
        }
        final String err = problem;
        final String where = dirShown;
        final int missed = notSaved.size();
        runOnUiThread(() -> {
            if (isFinishing() || isDestroyed()) {   // closed after "Stop here": still told
                com.fadcam.ui.dialogkit.JoyToast.makeText(getApplicationContext(), saved.isEmpty() ? "Nothing was saved."
                        : getString(R.string.receive_some_title, saved.size(), saved.size() + missed, where), android.widget.Toast.LENGTH_LONG).show();
                return;
            }
            showResult(saved, err, where, projectId, projectName);
            if (missed > 0 && !saved.isEmpty()) {
                title.setText(getString(R.string.receive_some_title, saved.size(), saved.size() + missed, where));
                title.setTextColor(CAREFUL);
            }
        });
    }

    private long lastNth;

    /** "4 of 10: Beach.jpg" under the title; at most about four a second. */
    private void sayNth(int nth, int of, Uri u) {
        long now = System.nanoTime();
        if (now - lastNth < 250_000_000L) return;
        lastNth = now;
        final String line = getString(R.string.receive_nth, nth, of, shownName(u));
        runOnUiThread(() -> {
            if (!isFinishing() && !isDestroyed() && !stop) showBody(line);
        });
    }

    /**
     * A drawing in the folder is Joy Brush's to list: bring it onto Joy Brush's list now, so the Library and "Open in Joy
     * Brush" see it. A copy the list does not take (the same drawing as one already listed, or not a readable drawing)
     * stays in the folder and keeps a null {@link Saved#drawingFile}. Never throws: the file is already safe.
     */
    private void listDrawings(List<Saved> saved) {
        boolean any = false;
        for (Saved s : saved) any |= s.home == ShareInRoute.Home.DRAWING && s.rel != null;
        if (!any) return;
        try {
            cc.joycreator.joybrush.android.library.DrawingLibrary.syncFromFolder(this);
            for (Saved s : saved) {
                if (s.home == ShareInRoute.Home.DRAWING && s.rel != null) {
                    s.drawingFile = cc.joycreator.joybrush.android.library.DrawingLibrary.fileForFolderPath(this, s.rel);
                }
            }
        } catch (Throwable t) {
            com.fadcam.FLog.w("ShareIn", "drawing not listed yet; Joy Brush finds it in the folder next time", t);
        }
    }

    /**
     * FILE-1, large share-ins: a big copy shows how far it has got ("clip.mp4: 1.2 GB of 2.0 GB") instead of a bare
     * "Saving…" that looks hung. Only for files over the large-file line, and at most about four updates a second.
     */
    private JoyFolder.Progress progressFor(String name, long total) {
        final JoyFolder.Progress stopping = bytes -> {
            if (stop) throw new IllegalStateException(getString(R.string.receive_stopped));   // the half copy goes with it
        };
        if (total > 0 && total <= LARGE_BYTES) return stopping;
        final long[] lastPost = {0};
        return bytes -> {
            stopping.copied(bytes);
            if (total <= 0 && bytes < LARGE_BYTES) return;   // its app didn't say how big it is
            long now = System.nanoTime();
            if (now - lastPost[0] < 250_000_000L && (total <= 0 || bytes < total)) return;
            lastPost[0] = now;
            final String line = total <= 0 ? getString(R.string.receive_so_far, name, Formatter.formatShortFileSize(this, bytes))
                    : name + ": " + Formatter.formatShortFileSize(this, bytes) + " of "
                    + Formatter.formatShortFileSize(this, total);
            runOnUiThread(() -> {
                if (!isFinishing() && !isDestroyed() && !stop) showBody(line);
            });
        };
    }

    private void showResult(List<Saved> saved, String problem, String where, String projectId, String projectName) {
        buttons.removeAllViews();
        if (saved.isEmpty()) {
            show("Couldn't save that", "Nothing was changed: " + (problem == null ? "unknown problem" : problem) + ".", CAREFUL);
            addButton("Close", true, v -> finish());
            return;
        }
        List<String> lines = new ArrayList<>();
        int noted = 0;
        for (Saved s : saved) {
            StringBuilder sb = new StringBuilder();
            sb.append(s.already ? "Already in your folder: " : "").append(s.name).append('\n');
            if (s.linked) {
                sb.append("   Large file, left where it is: linked, not copied, so your folder doesn't protect it.\n");
            } else if (s.copiedInstead) {
                sb.append("   Large file: the app that shared it only lends it, so it was copied instead of linked.\n");
            } else if (s.home == ShareInRoute.Home.DRAWING && s.drawingFile == null) {
                sb.append("   Kept in your folder, but JoyBrush did not add it to its list: it is the same drawing as one you"
                        + " already have, or not a drawing JoyBrush can read.\n");
            } else if (s.home == ShareInRoute.Home.LOOK && openLookIn(s) == null) {
                sb.append("   A look: find it in your Library under Supplies.\n");
            } else if (s.home == ShareInRoute.Home.PALETTE) {
                sb.append("   A colour set: it shows under the colour wheel in JoyBrush.\n");
            } else if (s.home == ShareInRoute.Home.MEDIA && !isMedia(s)) {
                sb.append("   ").append(getString(R.string.receive_unknown_kind)).append('\n');
            }
            String line = sb.toString().trim();
            if (line.indexOf('\n') < 0) lines.add(line);
            else lines.add(noted++, line);   // one with something to say is not among the "194 more"
        }
        StringBuilder sb = new StringBuilder();
        if (problem != null) sb.append(Character.toUpperCase(problem.charAt(0))).append(problem.substring(1)).append(problem.endsWith(".") ? "\n\n" : ".\n\n");   // first: it is what there is to do
        sb.append(ShareInRoute.named(lines));
        boolean allLinked = true;
        for (Saved s : saved) allLinked &= s.linked;
        show(allLinked ? (saved.size() == 1 ? "Left where it is" : saved.size() + " files left where they are")
                        : saved.size() == 1 ? "Saved in " + where : saved.size() + " files saved in " + where,
                sb.toString().trim(), null);

        ArrayList<Uri> uris = new ArrayList<>();
        for (Saved s : saved) {
            // Only pictures, clips and sounds go into a project; a drawing or look has its own room.
            if (s.uri != null && s.home == ShareInRoute.Home.MEDIA && isMedia(s)) uris.add(s.uri);
        }
        // DR4-c: one drawing or look shared on its own offers its own room, through the Library's opener.
        boolean openOffered = false;
        if (saved.size() == 1) {
            final Saved only = saved.get(0);
            final com.fadcam.ui.library.LibraryItem item = libraryItemOf(only);
            final String room = only.home == ShareInRoute.Home.DRAWING ? "JoyBrush"
                    : only.home == ShareInRoute.Home.DOCUMENT ? "" : openLookIn(only);
            if (item != null && room != null) {
                openOffered = true;
                addButton(room.isEmpty() ? "Open the document" : "Open in " + room, true, v -> {
                    if (!com.fadcam.ui.library.LibraryOpener.open(this, item, this::finish)) finish();
                });
            }
        }
        if (projectId != null && !uris.isEmpty()) {
            String label = projectName == null || projectName.trim().isEmpty() ? "the open project" : "“" + projectName + "”";
            addButton("Add to " + label, true, v -> {
                ShareInbox.put(projectId, uris);
                Intent i = new Intent(this, FaditorEditorActivity.class)
                        .putExtra(FaditorEditorActivity.EXTRA_PROJECT_ID, projectId)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
                startActivity(i);
                finish();
            });
        } else if (!uris.isEmpty()) {
            addButton(getResources().getQuantityString(R.plurals.share_start_project, uris.size(), uris.size()), true, v -> {
                Intent i = new Intent(this, FaditorEditorActivity.class)
                        .putParcelableArrayListExtra(FaditorEditorActivity.EXTRA_START_SHARED, uris)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_GRANT_READ_URI_PERMISSION);
                startActivity(i);
                finish();
            });
        }
        // EVD-a: one picture shared on its own can be painted on in JoyBrush: a new drawing at the picture's size, the
        // picture its bottom layer.
        if (saved.size() == 1 && saved.get(0).home == ShareInRoute.Home.MEDIA && saved.get(0).uri != null
                && saved.get(0).mime != null && saved.get(0).mime.startsWith("image/")) {
            final Uri picture = saved.get(0).uri;
            addButton("Paint in JoyBrush", false, v -> {
                // In Joy Creator's own task, as the projects above: not inside the card of the app it was shared from.
                startActivity(cc.joycreator.joybrush.android.picture.NewDrawingActivity.fromPicture(this, picture)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                finish();
            });
        }
        // B-4: noticed, not interviewed. The first share-in from an AI app offers to keep a button for it.
        final com.fadcam.ui.faditor.ai.joybot.AiApps.App seen = com.fadcam.ui.faditor.ai.joybot.AiApps.noticed(
                sourcePackage(), com.fadcam.ui.faditor.ai.joybot.AiAppStore.kept(this),
                com.fadcam.ui.faditor.ai.joybot.AiAppStore.declined(this));
        if (seen != null) {
            addButton("Keep a " + seen.name + " button in Joybot", false, v -> {
                com.fadcam.ui.faditor.ai.joybot.AiAppStore.setKept(this, com.fadcam.ui.faditor.ai.joybot.AiApps.keep(
                        com.fadcam.ui.faditor.ai.joybot.AiAppStore.kept(this), seen.id));
                v.setEnabled(false);
                ((TextView) v).setText(seen.name + " button kept (find it in Joybot)");
            });
            addButton("No thanks, don't ask again", false, v -> {
                com.fadcam.ui.faditor.ai.joybot.AiAppStore.setDeclined(this, com.fadcam.ui.faditor.ai.joybot.AiApps.decline(
                        com.fadcam.ui.faditor.ai.joybot.AiAppStore.declined(this), seen.id));
                v.setVisibility(View.GONE);
            });
        }
        addButton("Done", projectId == null && uris.isEmpty() && !openOffered, v -> finish());
    }

    /** False for a file nothing here can open: neither its name, its type nor its bytes say what it is. */
    private static boolean isMedia(Saved s) {
        FileKind k = FileKind.of(s.name == null ? "" : s.name);
        String m = s.mime == null ? "" : s.mime;
        return k == FileKind.IMAGE || k == FileKind.VIDEO || k == FileKind.AUDIO
                || m.startsWith("image/") || m.startsWith("video/") || m.startsWith("audio/");
    }

    /** The room a shared look opens in ("VisLab", "TextLab"), or null for a look with no room of its own. */
    private static String openLookIn(Saved s) {
        if (s.home != ShareInRoute.Home.LOOK || s.name == null) return null;
        String n = s.name.toLowerCase(java.util.Locale.ROOT);
        if (n.endsWith(".vis.json")) return "MusicScape";
        if (n.endsWith(".text.json")) return "TitleScreen";
        return null;
    }

    /** What the Library's opener needs to take a shared drawing or look into its room; null when it has no room. */
    private static com.fadcam.ui.library.LibraryItem libraryItemOf(Saved s) {
        long now = System.currentTimeMillis();
        if (s.home == ShareInRoute.Home.DRAWING && s.drawingFile != null) {
            com.fadcam.ui.library.LibraryItem it = new com.fadcam.ui.library.LibraryItem("drawing:" + s.drawingFile,
                    com.fadcam.ui.library.LibraryKind.DRAWINGS, FileKind.baseOf(s.name), now, -1, true);
            it.fileKind = FileKind.DRAWING;
            it.drawingFile = s.drawingFile;
            return it;
        }
        if (s.home == ShareInRoute.Home.DOCUMENT && s.rel != null && s.name != null) {
            com.fadcam.ui.library.LibraryItem it = new com.fadcam.ui.library.LibraryItem("folder:" + s.rel,
                    com.fadcam.ui.library.LibraryKind.DOCUMENTS, FileKind.baseOf(s.name), now, -1, true);
            it.fileKind = FileKind.DOCUMENT;
            it.fileName = s.name;
            it.folderPath = s.rel;
            it.uri = s.uri == null ? null : s.uri.toString();
            return it;
        }
        if (s.home == ShareInRoute.Home.LOOK && s.rel != null && openLookIn(s) != null) {
            com.fadcam.ui.library.LibraryItem it = new com.fadcam.ui.library.LibraryItem("folder:" + s.rel,
                    com.fadcam.ui.library.LibraryKind.SUPPLIES, FileKind.baseOf(s.name), now, -1, true);
            it.fileKind = FileKind.LOOK;
            it.fileName = s.name;
            it.folderPath = s.rel;
            it.uri = s.uri == null ? null : s.uri.toString();
            return it;
        }
        return null;
    }

    // ── What was shared ──────────────────────────────────────────────────

    private static List<Uri> sharedUris(Intent intent) {
        List<Uri> out = new ArrayList<>();
        if (intent == null) return out;
        if (Intent.ACTION_SEND.equals(intent.getAction())
                || com.fadcam.ui.library.ClipboardPicture.ACTION_PASTE_PICTURE.equals(intent.getAction())) {
            Uri u = intent.getParcelableExtra(Intent.EXTRA_STREAM);
            if (u != null) out.add(u);
        } else if (Intent.ACTION_SEND_MULTIPLE.equals(intent.getAction())) {
            ArrayList<Uri> list = intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM);
            if (list != null) for (Uri u : list) if (u != null) out.add(u);
        }
        if (out.isEmpty()) {
            ClipData clip = intent.getClipData();
            if (clip != null) {
                for (int i = 0; i < clip.getItemCount(); i++) {
                    Uri u = clip.getItemAt(i).getUri();
                    if (u != null) out.add(u);
                }
            }
        }
        return out;
    }

    private String displayName(Uri u) {
        try (Cursor c = getContentResolver().query(u, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (c != null && c.moveToFirst() && !c.isNull(0) && !c.getString(0).trim().isEmpty()) return c.getString(0);
        } catch (RuntimeException ignored) {
        }
        String last = u.getLastPathSegment();
        return "file".equals(u.getScheme()) && last != null ? last : ShareInCopy.nameInLink(last);
    }

    /** Its name for the person: never empty. */
    private String shownName(Uri u) {
        String n = displayName(u);
        return n.isEmpty() ? getString(R.string.receive_no_name) : n;
    }

    private boolean isThere(JoyFolder jf, Uri u, long size) {
        try {
            return ShareInCopy.findThere(jf, size, () -> open(u)) != null;
        } catch (Exception e) {
            return false;
        }
    }

    private long sizeOf(Uri u) {
        if ("file".equals(u.getScheme()) && u.getPath() != null) {
            long len = new java.io.File(u.getPath()).length();
            if (len > 0) return len;
        }
        try (Cursor c = getContentResolver().query(u, new String[]{OpenableColumns.SIZE}, null, null, null)) {
            if (c != null && c.moveToFirst() && !c.isNull(0) && c.getLong(0) > 0) return c.getLong(0);
        } catch (RuntimeException ignored) {
        }
        // A provider that doesn't report a size: ask the file itself.
        try (android.content.res.AssetFileDescriptor fd = getContentResolver().openAssetFileDescriptor(u, "r")) {
            if (fd != null && fd.getLength() > 0) return fd.getLength();
        } catch (Exception ignored) {
        }
        return -1;
    }

    /** The package that shared, or null when Android doesn't say. */
    private String sourcePackage() {
        try {
            Uri ref = getReferrer();
            if (ref == null || !"android-app".equals(ref.getScheme()) || ref.getHost() == null) return null;
            return ref.getHost().equals(getPackageName()) ? null : ref.getHost();
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** The app that shared, by its name ("ChatGPT"), or null when Android doesn't say. */
    private String sourceAppLabel() {
        try {
            Uri ref = getReferrer();
            if (ref == null || !"android-app".equals(ref.getScheme()) || ref.getHost() == null) return null;
            if (ref.getHost().equals(getPackageName())) return null;
            PackageManager pm = getPackageManager();
            ApplicationInfo ai = pm.getApplicationInfo(ref.getHost(), 0);
            return pm.getApplicationLabel(ai).toString();
        } catch (Exception e) {
            return null;
        }
    }

    /** Free space when the folder is on phone storage; -1 when it can't be told (SD card). */
    private long freeBytes() {
        try {
            Uri tree = JoyFolderHome.treeUri(this);
            if (tree == null || !com.fadcam.joyfolder.StorageIds.plain(android.provider.DocumentsContract.getTreeDocumentId(tree)).startsWith("primary:")) return -1;
            return new StatFs(Environment.getExternalStorageDirectory().getPath()).getAvailableBytes();
        } catch (RuntimeException e) {
            return -1;
        }
    }

    // ── Views ────────────────────────────────────────────────────────────

    private void show(String t, String b, Integer titleColor) {
        title.setText(t);
        title.setTextColor(titleColor == null ? TEXT : titleColor);
        body.setText(b);
        body.setVisibility(b == null || b.isEmpty() ? View.GONE : View.VISIBLE);
    }

    /**
     * The body line on its own, shown. {@link #show} hides it when it starts empty ("Saving…" has no body), so a
     * later line (a big copy's progress) must make it visible again or it is written where nobody sees it
     * (FILE-1, Note 9 12-05).
     */
    private void showBody(String b) {
        body.setText(b);
        body.setVisibility(View.VISIBLE);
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
