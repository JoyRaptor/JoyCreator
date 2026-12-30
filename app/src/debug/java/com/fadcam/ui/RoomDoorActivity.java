package com.fadcam.ui;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.util.Log;

/**
 * DEBUG BUILDS ONLY. The room sweep (tools/queue-room-sweep.ps1, a phone-queue entry) opens every room over adb, but on
 * a real phone `am start` from the shell may only start exported activities, and the rooms are not exported (only the
 * emulator, whose adb runs as root, can start them directly). This exported door opens the named room from inside the
 * app, then closes:
 *
 * <pre>adb shell am start -W -n com.fadcam.beta/com.fadcam.ui.RoomDoorActivity -e room studio</pre>
 *
 * Rooms: lobby, library, joybrush, studio, vislab, textlab, avatar, joybot-chat, whatsnew (--es preview_update stable|beta); and the overlays packs (the Library with
 * the Joy packs sheet open), trash, settings, projects, supplies. An unknown room logs and does nothing
 * (logcat tag RoomDoor).
 *
 * <p>The Library door also takes {@code --ez all true} (every kind, whatever chip was left on), {@code -e q <words>}
 * (the search) and {@code --ez sheet true} (open the first match's sheet); see {@code LibraryDoor} for what it logs.</p>
 *
 * <p>The Studio door also takes {@code --es seed_test "TEST ..."} (a new TEST project with one clip, opened), and the
 * room {@code studio-cleanup-test --es project "TEST ..."} moves that project to Trash; see {@code StudioTestSeed}.</p>
 *
 * <p>{@code detect} opens Detect's gallery. {@code detect-seed-test} puts three TEST moments in Detect,
 * {@code detect-pin-test} pins them to Detect's board as its batch sheet does, and {@code detect-cleanup-test} takes them, and their
 * cards on Detect's board, away again; see {@code DetectTestSeed}.</p>
 */
public final class RoomDoorActivity extends Activity {

    private static final String TAG = "RoomDoor";

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        String room = getIntent() != null ? getIntent().getStringExtra("room") : null;
        if ("detect-seed-test".equals(room) || "detect-pin-test".equals(room) || "detect-cleanup-test".equals(room)) {
            // three TEST moments in Detect for a phone look at Detect's Story Board, and away again (DetectTestSeed)
            if ("detect-seed-test".equals(room)) DetectTestSeed.seed(getApplicationContext());
            else if ("detect-pin-test".equals(room)) DetectTestSeed.pin(getApplicationContext());
            else DetectTestSeed.cleanup(getApplicationContext());
            finish();
            return;
        }
        if ("detect-store".equals(room)) {        // every older store, kills in a move, renamed films (DetectStoreProbe)
            DetectStoreProbe.run(getApplicationContext(), getIntent());
            finish();
            return;
        }
        if ("detect-hard".equals(room)) {         // Detect as someone really uses it; throwaway emulators only (DetectHardProbe)
            DetectHardProbe.run(getApplicationContext(), getIntent());
            finish();
            return;
        }
        if ("field-take".equals(room)) {
            // FLD-a / FLD-c / FLD-g: --es do begin|feed|cam-on|...|end drives the real recorders with a test sound (FieldTakeProbe).
            com.fadcam.services.FieldTakeProbe.run(getApplicationContext(), getIntent());
            finish();
            return;
        }
        if ("takes".equals(room)) {
            // FR2-d: --es do plan|move|back, --el ahead_h <hours the clock runs ahead>, --el free_mb <pretend room>. Logs "takes: …"
            // lines (tag RoomDoor). Only "TEST fr2d" takes can move (RecordingsMoveRun.REAL_TAKES), unless this call says
            // --ez real_takes true (step 4 on the Note 9, agreed 12-23; never on the owner's phone); --ei most <so many at most>.
            final android.content.Context app = getApplicationContext();
            final String what = getIntent().getStringExtra("do");
            final long ahead = getIntent().getLongExtra("ahead_h", 0L), free = getIntent().getLongExtra("free_mb", -1L);
            final boolean real = getIntent().getBooleanExtra("real_takes", false);
            final int most = getIntent().getIntExtra("most", 0);
            new Thread(() -> {
                try {
                    com.fadcam.joyfolder.studio.RecordingsMoveRun.realForTest = real;
                    com.fadcam.joyfolder.studio.RecordingsMoveRun.mostForTest = most;
                    for (String s : com.fadcam.joyfolder.studio.RecordingsMoveRun.dryRun(app)) Log.i(TAG, "takes: " + s);
                    if (!"plan".equals(what)) {
                        com.fadcam.joyfolder.studio.RecordingsMoveRun.aheadForTest = ahead * 3_600_000L;
                        if (free >= 0) com.fadcam.ui.player.edit.EditStackStore.freeOverride = free * 1_000_000L;
                        com.fadcam.joyfolder.RecordingsMove.Result r = com.fadcam.joyfolder.studio.RecordingsMoveRun.work(app, "move".equals(what), "back".equals(what));
                        Log.i(TAG, r == null ? "takes: no folder" : "takes: copied " + r.copied + " trashed " + r.trashed + " kept " + r.kept + " left " + r.left
                                + " busy " + r.busy + " waiting " + r.waiting + " back " + r.back + " stopped " + r.stopped);
                    }
                } catch (Throwable t) {
                    Log.w(TAG, "takes: failed", t);
                } finally {
                    com.fadcam.joyfolder.studio.RecordingsMoveRun.aheadForTest = 0;
                    com.fadcam.joyfolder.studio.RecordingsMoveRun.realForTest = false;
                    com.fadcam.joyfolder.studio.RecordingsMoveRun.mostForTest = 0;
                    com.fadcam.ui.player.edit.EditStackStore.freeOverride = -2;
                    Log.i(TAG, "takes: done");
                }
            }, "takes-door").start();
            finish();
            return;
        }
        if ("keep-sound".equals(room) || "keep-frame".equals(room)) {
            // LIB-m1 / LIB-m2 on a phone without screen reading: --es rel "<folder path of a video>" and --es as m4a|mp3
            // (keep-sound) or png|jpg with --el ms <moment> (keep-frame). The same VideoKeepRun call the Library sheet,
            // the player and Joybot make; logs "keep: <new path> | <what the user is told>" (tag RoomDoor).
            final android.content.Context app = getApplicationContext();
            final String rel = getIntent().getStringExtra("rel"), as = getIntent().getStringExtra("as");
            final long ms = getIntent().getLongExtra("ms", 0L);
            final boolean sound = "keep-sound".equals(room);
            com.fadcam.joyfolder.android.JoyFolderHome.io().execute(() -> {
                try {
                    com.fadcam.joyfolder.JoyFolder jf = com.fadcam.joyfolder.android.JoyFolderHome.open(app);
                    com.fadcam.joyfolder.android.SafJoyFs saf = com.fadcam.joyfolder.android.JoyFolderHome.fsOf(jf);
                    android.net.Uri u = saf == null || rel == null ? null : saf.documentUri(rel);
                    if (u == null) { Log.w(TAG, "keep: no such folder file " + rel); return; }
                    String name = com.fadcam.joyfolder.Placement.nameOf(rel);
                    com.fadcam.ui.library.VideoKeepRun.Done told = (made, said) -> Log.i(TAG, "keep: " + made + " | " + said);
                    if (sound) com.fadcam.ui.library.VideoKeepRun.saveSound(app, u.toString(), name, rel,
                            "mp3".equals(as) ? com.fadcam.ui.library.VideoKeep.Sound.MP3 : com.fadcam.ui.library.VideoKeep.Sound.M4A, told);
                    else com.fadcam.ui.library.VideoKeepRun.saveFrame(app, u.toString(), name, rel, ms,
                            "jpg".equals(as) ? com.fadcam.ui.library.VideoKeep.Picture.JPG : com.fadcam.ui.library.VideoKeep.Picture.PNG, told);
                } catch (Exception e) {
                    Log.w(TAG, "keep: failed for " + rel, e);
                }
            });
            finish();
            return;
        }
        if ("rain-voice".equals(room)) {
            // PERF-a / AUD-RAIN on a phone: the Voice chain on speech in rain, with the chain before PERF-a as the control.
            // Logs one "rain-voice: ..." line (tag RainVoiceEmu).
            new Thread(() -> {
                try {
                    Log.i("RainVoiceEmu", com.fadcam.ui.faditor.audio.RainVoiceCheck.run().line);
                } catch (Throwable t) {
                    Log.w("RainVoiceEmu", "rain-voice: did not finish", t);
                }
            }, "rain-voice").start();
            finish();
            return;
        }
        if ("folder-away".equals(room)) {
            // SAFE-a: --es state on|off makes the Joy Creator folder look out of reach in this process (JoyFolderHome.debugAway),
            // for "save with the folder away, then bring it back" checks; nothing on disk or in the permission changes.
            com.fadcam.joyfolder.android.JoyFolderHome.debugAway = "on".equals(getIntent().getStringExtra("state"));
            Log.i(TAG, "folder away " + com.fadcam.joyfolder.android.JoyFolderHome.debugAway);
            finish();
            return;
        }
        if ("folder-news".equals(room)) {
            // --ei ms N: a file another process put in the folder is heard of N ms late (a slow device), -1 = never, 0 = as normal.
            com.fadcam.ui.library.LibraryArrivals.debugNewsMs = getIntent().getIntExtra("ms", 0);
            Log.i(TAG, "folder news " + com.fadcam.ui.library.LibraryArrivals.debugNewsMs);
            finish();
            return;
        }
        // --es ai_standin none | http://127.0.0.1:<port>/v1: until the app is closed Joybot has no AI, or a pretend one on this
        // phone; the person's own key is neither read nor sent.
        String pretend = getIntent() == null ? null : getIntent().getStringExtra("ai_standin");
        if (pretend != null) com.fadcam.ui.faditor.ai.AiService.standIn("none".equals(pretend) ? "" : pretend);
        if (backupDoor(room)) return;
        if ("studio-cleanup-test".equals(room)) {
            // --es project "TEST ...": every project of exactly that TEST name goes to Trash (StudioTestSeed).
            com.fadcam.ui.faditor.StudioTestSeed.cleanup(getApplicationContext(), getIntent().getStringExtra("project"));
            finish();
            return;
        }
        if ("share-awkward".equals(room)) {
            // --es files noname,empty,...: files of AwkwardFilesProvider, a badly behaved app, shared in at once.
            java.util.ArrayList<android.net.Uri> all = new java.util.ArrayList<>();
            for (String f : String.valueOf(getIntent().getStringExtra("files")).split(",")) {
                all.add(android.net.Uri.parse("content://" + getPackageName() + ".awkward/" + f));
            }
            Intent send = new Intent(all.size() == 1 ? Intent.ACTION_SEND : Intent.ACTION_SEND_MULTIPLE)
                    .setClass(this, com.fadcam.joyfolder.studio.ShareInActivity.class).setType("*/*");
            if (all.size() == 1) send.putExtra(Intent.EXTRA_STREAM, all.get(0));
            else send.putParcelableArrayListExtra(Intent.EXTRA_STREAM, all);
            startActivity(send);
            finish();
            return;
        }
        if ("share-many".equals(room)) {
            // --es from <folder> --ei count <n>: its first n files shared into Joy Creator at once (a phone shell can only share one).
            // Its folders too (files of one name); --es missing <name> puts one that is not there in fourth place.
            java.io.File from = new java.io.File(String.valueOf(getIntent().getStringExtra("from")));
            java.util.List<java.io.File> in = new java.util.ArrayList<>();
            java.io.File[] top = from.listFiles();
            if (top != null) for (java.io.File f : top) {
                if (f.isDirectory()) { java.io.File[] kids = f.listFiles(); if (kids != null) in.addAll(java.util.Arrays.asList(kids)); }
                else in.add(f);
            }
            java.util.Collections.sort(in);
            String missing = getIntent().getStringExtra("missing");
            if (missing != null) in.add(Math.min(3, in.size()), new java.io.File(from, missing));
            java.util.ArrayList<android.net.Uri> all = new java.util.ArrayList<>();
            for (java.io.File f : in) if (all.size() < getIntent().getIntExtra("count", 0)) all.add(android.net.Uri.fromFile(f));
            startActivity(new Intent(Intent.ACTION_SEND_MULTIPLE).setClass(this, com.fadcam.joyfolder.studio.ShareInActivity.class)
                    .setType("image/jpeg").putParcelableArrayListExtra(Intent.EXTRA_STREAM, all));
            finish();
            return;
        }
        Intent open = intentFor(room);
        Intent in = getIntent();
        // Fold lobby tap bisect (12-11): --es chat_frost on|off, --es chat_place panel|card, --es chat_nav on|off
        // set Joybot's chat's blur, wide-window place and navigation-strip inset before the room opens.
        if (in != null) {
            String fr = in.getStringExtra("chat_frost"), pl = in.getStringExtra("chat_place"), nv = in.getStringExtra("chat_nav");
            if (fr != null) com.fadcam.ui.lobby.JoybotArrival.setFrost(this, !"off".equals(fr));
            if (pl != null) com.fadcam.ui.lobby.JoybotArrival.setSidePanel(this, !"card".equals(pl));
            if (nv != null) com.fadcam.ui.lobby.arrival.ChatPlace.debugNoNavInset = "off".equals(nv);
            if (fr != null || pl != null || nv != null) Log.i(TAG, "chat switches: frost " + fr + ", place " + pl + ", nav " + nv);
        }
        if (open != null && in != null && ("library".equals(room) || "library-new".equals(room))
                && (in.hasExtra("all") || in.hasExtra("q") || in.hasExtra("sheet") || in.hasExtra("kind"))) {
            // Phone-queue scripts can't read the screen: show every kind, fill the search, open the first match's sheet,
            // and the Library logs what it shows and where the sheet's rows are (logcat tag LibraryDoor).
            com.fadcam.ui.library.LibraryDoor.ask(in.getBooleanExtra("all", false), in.getStringExtra("kind"), in.getStringExtra("q"),
                    in.getBooleanExtra("sheet", false));
        }
        if (open == null) {
            Log.w(TAG, "unknown room: " + room);
        } else {
            try {
                // The door lives in a task of its own (manifest taskAffinity ""), so the room goes to the app's own task;
                // a door at the base of the app's task made every later door call only bring that task forward.
                // A room opened through MainActivity (lobby, library, capture, overlays) clears what is above it: else, after
                // a force-stop, Android brings back the app's task with its last screen on top (the Story Board stayed
                // in front of "lobby", Note 9 queue run 328, so Detect was never on screen).
                String openCls = open.getComponent() != null ? open.getComponent().getClassName() : null;
                if ("com.fadcam.MainActivity".equals(openCls)) {
                    open.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP);
                } else if ("com.fadcam.ui.faditor.FaditorEditorActivity".equals(openCls)) {
                    // A Studio door always opens the project it was asked for, in a fresh task. With NEW_TASK alone a task
                    // whose root is the editor is only brought forward and no editor is created: on the Note 9 that task held
                    // just a system chooser (OPEN_DOCUMENT image/*) left from an earlier session, so every seeded check opened
                    // onto "Complete action using" (queue 36 and 48, 12-11).
                    open.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK);
                }
                startActivity(open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                Log.i(TAG, "opened " + room);
            } catch (RuntimeException e) {
                Log.e(TAG, "could not open " + room + ": " + e);
            }
        }
        finish();
    }

    /**
     * BAK-1 test doors (debug builds only); every file lives in this app's own external files folder, so a phone script
     * reaches it with adb and nothing goes through Android's save picker or a share target:
     * <ul>
     * <li>{@code backup-to --es name X.zip}: the real Back up screen writes the whole folder to files/backup-test/X.zip.</li>
     * <li>{@code restore-from --es name X.zip}: the real Back up screen reads files/backup-test/X.zip and shows its plan.</li>
     * <li>{@code pack-send --es project "TEST ..."}: that TEST project packed as files/send-test/TEST ....joy (its files
     *     copied in first, as Send does after asking).</li>
     * <li>{@code open-with --es name X}: files/inbox/X opened as another app's "Open with" would (a VIEW for this app).</li>
     * </ul>
     */
    private boolean backupDoor(String room) {
        if (!"backup-to".equals(room) && !"restore-from".equals(room) && !"pack-send".equals(room) && !"open-with".equals(room)) return false;
        String name = getIntent().getStringExtra("name");
        try {
            if ("pack-send".equals(room)) {
                String project = getIntent().getStringExtra("project");
                if (project == null || !project.trim().toUpperCase(java.util.Locale.ROOT).startsWith("TEST")) {
                    Log.w(TAG, "pack-send refused, not a TEST project: " + project);
                } else {
                    final android.content.Context app = getApplicationContext();
                    final String want = project.trim();
                    new Thread(() -> {
                        try {
                            com.fadcam.ui.faditor.project.ProjectStorage st = new com.fadcam.ui.faditor.project.ProjectStorage(app);
                            for (com.fadcam.ui.faditor.project.ProjectStorage.ProjectSummary s : st.listProjects()) {
                                if (s.name == null || !s.name.trim().equals(want)) continue;
                                java.io.File f = com.fadcam.joyfolder.studio.ProjectSend.packTo(app, s.id, want, true,
                                        app.getExternalFilesDir("send-test"));
                                Log.i(TAG, "pack-send packed " + f.getName() + " bytes=" + f.length());
                                return;
                            }
                            Log.w(TAG, "pack-send: no project named " + want);
                        } catch (Exception e) {
                            Log.w(TAG, "pack-send failed: " + e.getMessage());
                        }
                    }, "pack-send").start();
                }
                finish();
                return true;
            }
            if (name == null || name.contains("/") || name.contains("..")) {
                Log.w(TAG, room + " needs --es name <file name>");
                finish();
                return true;
            }
            java.io.File dir = getExternalFilesDir("open-with".equals(room) ? "inbox" : "backup-test");
            java.io.File f = new java.io.File(dir, name);
            if ("backup-to".equals(room)) { dir.mkdirs(); f.delete(); f.createNewFile(); }
            android.net.Uri u = androidx.core.content.FileProvider.getUriForFile(this, getPackageName() + ".provider", f);
            Intent i;
            if ("open-with".equals(room)) {
                i = new Intent(Intent.ACTION_VIEW).setDataAndType(u, "application/octet-stream").setPackage(getPackageName())
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
            } else {
                i = com.fadcam.joyfolder.studio.BackupActivity.intent(this)
                        .putExtra("backup-to".equals(room) ? com.fadcam.joyfolder.studio.BackupActivity.EXTRA_WRITE_TO
                                : com.fadcam.joyfolder.studio.BackupActivity.EXTRA_READ_FROM, u)
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
            }
            startActivity(i);
            Log.i(TAG, room + " " + f.getAbsolutePath());
        } catch (Exception e) {
            Log.w(TAG, room + " failed: " + e.getMessage());
        }
        finish();
        return true;
    }

    private Intent intentFor(String room) {
        if (room == null) return null;
        String cls;
        String action = null;
        String overlay = null;
        switch (room) {
            case "lobby": cls = "com.fadcam.MainActivity"; break;
            case "library": cls = "com.fadcam.MainActivity"; action = com.fadcam.Constants.ACTION_SHOW_RECORDS; break;
            case "joybrush": cls = "cc.joycreator.joybrush.android.JoyBrushActivity"; break;
            // "joybrush-new": JoyBrush's plain New (a screen-size drawing at once, EVD-q); "joybrush-new-size": its size
            // pop-up (EVD-d). --es jb_test_picture <file in the app's files folder> makes a drawing from that picture (EVD-a)
            case "joybrush-new": case "joybrush-new-size": cls = "cc.joycreator.joybrush.android.picture.NewDrawingActivity"; break;
            case "studio": cls = "com.fadcam.ui.faditor.FaditorEditorActivity"; break;
            // "studio-new": a fresh blank project the door makes itself, named "TEST <name extra>" (default "TEST door"), so a
            // check never has to touch anyone else's project. Opens it in Studio.
            case "studio-new": cls = "com.fadcam.ui.faditor.FaditorEditorActivity"; break;
            case "vislab": cls = "com.fadcam.vislab.room.VisLabActivity"; break;
            case "textlab": cls = "cc.joycreator.textlab.TextLabActivity"; break;
            case "spritelab": cls = "com.fadcam.ui.faditor.sprite.SpriteSheetEditorActivity"; break;
            case "avatar": cls = "cc.joycreator.avatar.AvatarRoomActivity"; break;
            case "joybot-chat": cls = "com.fadcam.ui.faditor.ai.ChatAssistantActivity"; break;
            case "storyboard": cls = "com.fadcam.ui.library.StoryBoardActivity"; break;
            // "bridge": Joybot's pairing screen (BOT6-e; not exported, so a shell cannot start it). --es bridge_room JOYBRUSH|STUDIO|... picks the room it pairs for.
            case "bridge": cls = "com.fadcam.ui.faditor.ai.bridge.BridgeActivity"; break;
            // Screens that live inside the main screen as overlays: MainActivity's open_overlay hook opens them.
            // "packs" is the Library with the Joy packs sheet already open (P092's Update button).
            case "packs": case "trash": case "settings": case "projects": case "supplies": case "detect":
                cls = "com.fadcam.MainActivity"; overlay = room; break;
            // BOT2-d: the Library people see (LibraryFragment over the lobby) and Capture (the record tab), as Joybot opens them.
            case "library-new": cls = "com.fadcam.MainActivity"; break;
            case "capture": case "remote": cls = "com.fadcam.MainActivity"; break;
            // "whatsnew": What's New (not exported); with --es preview_update stable|beta it shows that update prompt over it (UI1-a).
            case "whatsnew": cls = "cc.joycreator.updates.WhatsNewScreen"; break;
            // "player": the video player (not exported) on a test file in the app's own files folder: --es video <path under files/> (BOT2-k).
            case "player": cls = "com.fadcam.ui.player.PlayerActivity"; break;
            default: return null;
        }
        Intent i = new Intent().setClassName(this, cls);
        if ("spritelab".equals(room)) i.putExtra(com.fadcam.ui.faditor.sprite.SpriteSheetEditorActivity.EXTRA_NEW_PROJECT, true).putExtra(com.fadcam.ui.faditor.sprite.SpriteSheetEditorActivity.EXTRA_EXAMPLE, com.fadcam.ui.lobby.hero.HeroExample.SPRITE);     // its own example sheet, as the lobby opens it
        if ("player".equals(room)) {
            String v = getIntent() == null ? null : getIntent().getStringExtra("video");
            if (v == null) return null;
            java.io.File f = new java.io.File(getFilesDir(), v);
            i.setData(android.net.Uri.fromFile(f)).putExtra("item_display_name", f.getName());
        }
        // EVD-a/b/e: JoyBrush's debug picture extras (jb_test_import, jb_test_clip, jb_test_picture) pass straight through
        if (room.startsWith("joybrush") && getIntent() != null) {
            // SAFE-a: --es joybrush_drawing_file <working file name> opens that drawing (a damaged TEST file, say)
            for (String k : new String[] {"jb_test_import", "jb_test_clip", "jb_test_picture", "joybrush_drawing_file", "jb_test_brush_import"}) {
                String v = getIntent().getStringExtra(k);
                if (v != null) i.putExtra(k, v);
            }
        }
        if ("joybrush-new-size".equals(room)) i.putExtra("cc.joycreator.joybrush.extra.ASK_SIZE", true);
        // Joybot checks (BOT2-a, 12-17): --es chat_room JOYBRUSH and --es chat_project <id> open the chat as that room / project
        // would; --es ask "<question>" sends it as if typed in a fresh chat (--ez help_first true: the help book first). The
        // answer is logged (tags JoybotHelp, JoybotSay, JoybotTool, JoybotDone), so a phone check never needs a screen dump.
        if ("joybot-chat".equals(room) && getIntent() != null) {
            String cr = getIntent().getStringExtra("chat_room"), cp = getIntent().getStringExtra("chat_project");
            if (cr != null) i.putExtra(com.fadcam.ui.faditor.ai.ChatPane.EXTRA_ROOM, cr);
            if (cp != null) i.putExtra(com.fadcam.ui.faditor.ai.ChatPane.EXTRA_PROJECT_ID, cp);
            if (getIntent().getStringExtra("ask") != null) {
                i.putExtra(com.fadcam.ui.faditor.ai.ChatPane.EXTRA_STARTER_TEXT, getIntent().getStringExtra("ask"));
                i.putExtra(com.fadcam.ui.faditor.ai.ChatPane.EXTRA_SEND_STARTER, true);
                i.putExtra(com.fadcam.ui.faditor.ai.ChatPane.EXTRA_HELP_FIRST, getIntent().getBooleanExtra("help_first", false));
            }
            // BOT5-d (12-17): --es milestone <new word> marks a first, so he shows off once he lands in the chat (a phone
            // shell cannot tap three times fast enough: input tap is slow and sendevent is refused on the Note 9).
            String ms = getIntent().getStringExtra("milestone");
            if (ms != null) com.fadcam.ui.lobby.JoybotFirsts.reached(this, ms);
            // --ez over_studio true: open the chat over a Studio already showing that project (opened first with the studio door's
            // -e project_id), as its own Joybot button does; tools that need the project on screen (add_marker) then work.
            boolean over = getIntent().getBooleanExtra("over_studio", false);
            if (!over && (cr != null || cp != null || getIntent().getStringExtra("ask") != null)) i.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK);
        }
        if (overlay != null) i.putExtra("open_overlay", overlay);
        if (action != null) i.setAction(action);
        if ("library-new".equals(room)) i.putExtra("open_overlay", "library");
        if ("capture".equals(room)) i.putExtra("navigate_to_tab", 0);
        if ("remote".equals(room)) i.putExtra("navigate_to_tab", 2);
        if ("whatsnew".equals(room) && getIntent() != null && getIntent().hasExtra("preview_update")) i.putExtra("preview_update", getIntent().getStringExtra("preview_update"));
        if ("bridge".equals(room)) { String br = getIntent() != null ? getIntent().getStringExtra("bridge_room") : null; i.putExtra("room", br == null ? "STUDIO" : br); }
        // the bridge works on one project when told which (--es project_id <id>), as Joybot opened from that project would
        if ("bridge".equals(room) && getIntent() != null && getIntent().getStringExtra("project_id") != null) i.putExtra("project_id", getIntent().getStringExtra("project_id"));
        String seed5a = "studio".equals(room) && getIntent() != null ? getIntent().getStringExtra("seed_stu5a") : null;
        if (seed5a != null) {
            // --es seed_stu5a "TEST ..." --es seed_shape timing|trim: real video clips for the STU-5a phone check (Stu5aSeed);
            // the editor opens with its playhead trace on (PreviewTiming lines). Never anyone's work.
            String id = com.fadcam.ui.faditor.Stu5aSeed.seed(getApplicationContext(), seed5a, getIntent().getStringExtra("seed_shape"));
            if (id == null) { Log.w(TAG, "no STU-5a TEST project seeded: Studio not opened"); return null; }
            return i.putExtra(com.fadcam.ui.faditor.FaditorEditorActivity.EXTRA_PROJECT_ID, id)
                    .putExtra(com.fadcam.ui.faditor.FaditorEditorActivity.EXTRA_TIMING_TRACE, true);
        }
        String seed = "studio".equals(room) && getIntent() != null ? getIntent().getStringExtra("seed_test") : null;
        if (seed != null) {
            // --es seed_test "TEST ...": a new TEST project with one clip, opened (StudioTestSeed); never anyone's work.
            String id = com.fadcam.ui.faditor.StudioTestSeed.seed(getApplicationContext(), seed);
            if (id == null) { Log.w(TAG, "no TEST project seeded: Studio not opened"); return null; }
            return i.putExtra(com.fadcam.ui.faditor.FaditorEditorActivity.EXTRA_PROJECT_ID, id);
        }
        if ("studio-new".equals(room)) {
            String nm = getIntent() != null ? getIntent().getStringExtra("name") : null;
            com.fadcam.ui.faditor.project.ProjectStorage st = new com.fadcam.ui.faditor.project.ProjectStorage(this);
            com.fadcam.ui.faditor.model.FaditorProject p = com.fadcam.ui.faditor.compositor.lane.StudioLayerOrder
                    .newProject(this, st.uniqueName("TEST " + (nm == null || nm.trim().isEmpty() ? "door" : nm.trim())));
            String audio = getIntent() != null ? getIntent().getStringExtra("audio") : null;
            String video = getIntent() != null ? getIntent().getStringExtra("video") : null;
            if (audio != null || video != null) {
                // --es audio / --es video <abs path, or several separated by commas, to files the app can read (e.g. under its own
                // Android/data folder)>: start the project from those shared files (no picker; videos on the strip, sounds on the
                // sound lane, in the order given), named "TEST <name>".
                java.util.ArrayList<android.net.Uri> sh = new java.util.ArrayList<>();
                for (String list : new String[] {video, audio}) {
                    if (list == null) continue;
                    for (String path : list.split(",")) { if (!path.trim().isEmpty()) sh.add(android.net.Uri.fromFile(new java.io.File(path.trim()))); }
                }
                i.putParcelableArrayListExtra(com.fadcam.ui.faditor.FaditorEditorActivity.EXTRA_START_SHARED, sh);
                i.putExtra(com.fadcam.ui.faditor.FaditorEditorActivity.EXTRA_START_NAME, "TEST " + (nm == null || nm.trim().isEmpty() ? "door" : nm.trim()));
            } else if (st.save(p)) i.putExtra(com.fadcam.ui.faditor.FaditorEditorActivity.EXTRA_PROJECT_ID, p.getId());
            else { Log.w(TAG, "could not save the new TEST project"); return null; }
        }
        String asked = getIntent() != null ? getIntent().getStringExtra("project_id") : null;
        if ("studio".equals(room) && asked != null) {
            // -e project_id <id>: exactly that project (a queue entry's own TEST project, e.g. PuppetFingerProbe's seed)
            i.putExtra(com.fadcam.ui.faditor.FaditorEditorActivity.EXTRA_PROJECT_ID, asked);
            // --ez stu5a_timing_trace true: the editor logs its playhead a tick at a time (tag PreviewTiming), which a
            // phone check times its pauses on (the editor itself is not exported, so a shell cannot hand it the extra).
            if (getIntent().getBooleanExtra(com.fadcam.ui.faditor.FaditorEditorActivity.EXTRA_TIMING_TRACE, false)) {
                i.putExtra(com.fadcam.ui.faditor.FaditorEditorActivity.EXTRA_TIMING_TRACE, true);
            }
        } else if ("studio".equals(room)) {
            // The editor needs a project (without one it closes back to the lobby): the one changed last, if any.
            // With --ez test_only true (the tablet: TEST projects only) only a project named TEST... counts, and
            // with none the door opens nothing rather than someone's real project.
            boolean testOnly = getIntent() != null && getIntent().getBooleanExtra("test_only", false);
            String newest = null;
            long when = Long.MIN_VALUE;
            for (com.fadcam.ui.faditor.project.ProjectStorage.ProjectSummary s
                    : new com.fadcam.ui.faditor.project.ProjectStorage(this).listProjects()) {
                if (testOnly && (s.name == null || !s.name.trim().toUpperCase(java.util.Locale.ROOT).startsWith("TEST"))) continue;
                // --es project "<text>": only a project whose name contains the text (any case), newest of those.
                String want = getIntent() != null ? getIntent().getStringExtra("project") : null;
                if (want != null && (s.name == null || !s.name.toLowerCase(java.util.Locale.ROOT)
                        .contains(want.toLowerCase(java.util.Locale.ROOT)))) continue;
                if (s.lastModified > when) { when = s.lastModified; newest = s.id; }
            }
            if (newest != null) i.putExtra(com.fadcam.ui.faditor.FaditorEditorActivity.EXTRA_PROJECT_ID, newest);
            else if (testOnly) { Log.w(TAG, "no TEST project to open: Studio not opened"); return null; }
            else Log.w(TAG, "no Studio project to open");
        }
        return i;
    }
}
