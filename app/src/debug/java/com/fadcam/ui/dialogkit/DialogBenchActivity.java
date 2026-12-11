package com.fadcam.ui.dialogkit;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.InputType;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;

import com.fadcam.R;
import com.fadcam.ui.faditor.StudioDialog;

/**
 * DEBUG ONLY. Opens one kit pop-up of each kind over a stand-in Studio screen, through the real
 * {@link StudioDialog} route, so the cloud emulator can photograph every archetype (UI-DIALOGS step 1, "a bench
 * screen showing every kind"). Start it with:
 * <pre>adb shell am start -n com.fadcam.beta/com.fadcam.ui.dialogkit.DialogBenchActivity --es kind yes_no</pre>
 * Kinds: yes_no, delete, warn, error, notice, export, name, fork, long, banner, undo, menu, list, multi.
 * {@code --es side 1} turns the screen sideways from inside (a phone's home screen is held upright, so turning the
 * system rotation before launch did not reach the bench on phones). Logs to {@code DialogBench}.
 */
public final class DialogBenchActivity extends AppCompatActivity {

    @Override
    protected void onCreate(@Nullable Bundle b) {
        // The app's sheets read the app theme's colours (colorHeading...): give them the theme every real screen has.
        String k0 = getIntent().getStringExtra("kind");
        if (k0 != null && k0.startsWith("sheet_")) setTheme(com.fadcam.R.style.Base_Theme_FadCam);
        super.onCreate(b);
        setRequestedOrientation("1".equals(getIntent().getStringExtra("side"))
                ? android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
                : android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
        setContentView(stand_in());
        // DLG-b A/B cost run: --es haze 0 opens the same pop-up without the resting heat shimmer.
        RestingHazeView.ON = !"0".equals(getIntent().getStringExtra("haze"));
        String kind = getIntent().getStringExtra("kind");
        getWindow().getDecorView().postDelayed(() -> open(kind == null ? "yes_no" : kind), 600L);
    }

    /** A dark preview, a few timeline lanes and his button top right (tagged for the flight). */
    private View stand_in() {
        float d = getResources().getDisplayMetrics().density;
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundResource(R.drawable.studio_backdrop_graffiti);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(Math.round(14 * d), Math.round(40 * d), Math.round(14 * d), 0);
        View pv = new View(this);
        pv.setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[] {0xFF3B2A55, 0xFF0D2F3A, 0xFF2F1B12}));
        col.addView(pv, new LinearLayout.LayoutParams(-1, Math.round(200 * d)));
        int[] lane = {0xFF4397FD, 0xFFCC27FF, 0xFFFAA03D, 0xFF4ADE80, 0xFF38A3FF};
        for (int c : lane) {
            View v = new View(this);
            GradientDrawable g = new GradientDrawable();
            g.setColor(c);
            g.setCornerRadius(7 * d);
            v.setBackground(g);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Math.round((120 + (c & 0xFF)) * d), Math.round(34 * d));
            lp.topMargin = Math.round(10 * d);
            col.addView(v, lp);
        }
        root.addView(col);
        View btn = new View(this);
        GradientDrawable orb = new GradientDrawable();
        orb.setShape(GradientDrawable.OVAL);
        orb.setColor(0xFFFF008C);
        btn.setBackground(orb);
        com.fadcam.ui.lobby.arrival.JoybotOpen.markButton(btn);    // as each room marks his button (BOT-5)
        FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams(Math.round(30 * d), Math.round(30 * d), Gravity.TOP | Gravity.END);
        blp.setMargins(0, Math.round(8 * d), Math.round(12 * d), 0);
        root.addView(btn, blp);
        return root;
    }

    /** Where each row's words start and where Joybot is, in dp from the card's left, once settled (menu re-measure). */
    private void logRows(androidx.appcompat.app.AlertDialog m) {
        getWindow().getDecorView().postDelayed(() -> {
            if (!(m instanceof JoyDialog) || ((JoyDialog) m).stage() == null || m.getListView() == null) {
                Log.i("DialogBench", "rows: not drawn by the kit");
                return;
            }
            float d = getResources().getDisplayMetrics().density;
            DialogStage st = ((JoyDialog) m).stage();
            int[] card = new int[2], at = new int[2];
            st.card().getLocationInWindow(card);
            int cardBottom = card[1] + st.card().getHeight();
            android.widget.ListView l = m.getListView();
            for (int i = 0; i < l.getChildCount(); i++) {
                View r = l.getChildAt(i);
                r.getLocationInWindow(at);
                Log.i("DialogBench", "row " + i + " words at " + Math.round((at[0] + r.getPaddingStart() - card[0]) / d)
                        + " dp, bottom " + Math.round((cardBottom - at[1] - r.getHeight()) / d) + " dp above card bottom");
            }
            if (st.joybot() != null) {
                st.joybot().getLocationInWindow(at);
                Log.i("DialogBench", "joybot view " + Math.round((at[0] - card[0]) / d) + ".." + Math.round((at[0] + st.joybot().getWidth() - card[0]) / d)
                        + " dp; card px left " + card[0] + " bottom " + cardBottom + "; density " + d);
            }
        }, 2500L);
    }

    private void open(String k) {
        Log.i("DialogBench", "open " + k);
        Activity a = this;
        if (k.startsWith("kit_")) { openKind(a, DialogKind.valueOf(k.substring(4).toUpperCase(java.util.Locale.ROOT))); return; }
        if (k.startsWith("toast_")) { openToast(a, k.substring(6)); return; }
        switch (k) {
            case "delete":
                StudioDialog.danger(a).setTitle("Delete 3 clips?")
                        .setMessage("They leave the timeline. Undo brings them back until you close the project.")
                        .setNegativeButton("Keep", null).setPositiveButton("Delete", null).show();
                break;
            case "warn":
                StudioDialog.builder(a).kind(DialogKind.WARN_PHONE).eyebrow("Export").setTitle("Low space on the phone")
                        .setMessage("About 1.2 GB left. A 4K export needs about 2 GB. A 1080p copy fits.")
                        .setNegativeButton("Export anyway", null).setPositiveButton("Make it 1080p", null).show();
                break;
            case "error":
                StudioDialog.builder(a).kind(DialogKind.ERROR_FILE).setTitle("That clip won't open")
                        .setMessage("The file may have moved or been renamed. Find it again, or leave a gap where it was.")
                        .setNegativeButton("Leave a gap", null).setPositiveButton("Find it", null).show();
                break;
            case "notice":
                StudioDialog.builder(a).kind(DialogKind.RESULT).eyebrow("New").setTitle("Marks follow the beat")
                        .setMessage("Hold the playhead and tap Loud moments: Joybot drops a mark on every hit.")
                        .setPositiveButton("Got it", null).show();
                break;
            case "export":
                StudioDialog.builder(a).kind(DialogKind.EXPORT).eyebrow("Export").setTitle("Holiday cut")
                        .setMessage("0:38 of 1:30 · 1080p · 30 fps")
                        .setNegativeButton("Cancel", null).setPositiveButton("Keep editing", null).show();
                break;
            case "name": {
                EditText e = new EditText(a);
                e.setText("Chorus drop");
                e.setInputType(InputType.TYPE_CLASS_TEXT);
                e.setTextColor(Color.WHITE);
                StudioDialog.builder(a).eyebrow("Marks").setTitle("Name this mark").setView(e)
                        .setNegativeButton("Cancel", null).setPositiveButton("Save", null).show();
                break;
            }
            case "fork":
                StudioDialog.builder(a).setTitle("Where should the copy go?")
                        .setMessage("Keep it in this project, or start a new one with just this clip.")
                        .setNeutralButton("Cancel", null).setNegativeButton("New project", null).setPositiveButton("This project", null).show();
                break;
            case "long":
                StudioDialog.builder(a).kind(DialogKind.YES_NO).setTitle("Replace every matching caption?")
                        .setMessage("Long labels shrink to 12 sp, then the buttons stack.")
                        .setNegativeButton("No, keep every caption exactly as it is", null)
                        .setPositiveButton("Yes, replace all forty-two captions now", null).show();
                break;
            case "menu": {
                // A clip menu: Delete is the row beside him (UI-DIALOGS §K "List and menu rows").
                androidx.appcompat.app.AlertDialog m = StudioDialog.builder(a).setTitle("Clip")
                        .setItems(new CharSequence[] {"Split", "Duplicate", "Speed", "Opacity", "Replace", "Delete"}, null)
                        .show();
                logRows(m);
                break;
            }
            case "list": {
                androidx.appcompat.app.AlertDialog m = StudioDialog.builder(a).setTitle("Frame rate")
                        .setSingleChoiceItems(new CharSequence[] {"24 fps", "25 fps", "30 fps", "60 fps"}, 2, null)
                        .show();
                logRows(m);
                break;
            }
            case "multi": {
                androidx.appcompat.app.AlertDialog m = StudioDialog.builder(a).setTitle("Show on the timeline")
                        .setMultiChoiceItems(new CharSequence[] {"Waveforms", "Thumbnails", "Marks", "Captions"},
                                new boolean[] {true, true, false, true}, null)
                        .setNegativeButton("Cancel", null).setPositiveButton("Done", null)
                        .show();
                logRows(m);
                break;
            }
            case "banner":
                JoyToast.error(a, "That clip won't open", JoyToast.LENGTH_LONG).show();
                getWindow().getDecorView().postDelayed(() -> JoyToast.error(a, "That clip won't open", JoyToast.LENGTH_LONG).show(), 4000L);
                break;
            case "undo":
                JoyToast.done(a, "Saved to Library", JoyToast.LENGTH_LONG).action("Undo", () -> Log.i("DialogBench", "undo")).show();
                break;
            // Round 3 (steps 3 and 7): JoyBrush's messages and questions through the bridge, and the app's sheets.
            case "jb_note":
                cc.joycreator.joybrush.android.chrome.JbPopups.note(a, "Paint copied", null, true, "Paste",
                        () -> Log.i("DialogBench", "paste"), 0f);
                break;
            case "jb_refuse":
                cc.joycreator.joybrush.android.chrome.JbPopups.note(a, "Select some paint first.", null, true, null, null, 0f);
                break;
            case "jb_menu":
                cc.joycreator.joybrush.android.chrome.JbPopups
                        .ask(a, cc.joycreator.joybrush.android.chrome.JbAsk.Kind.MENU, false).title("Walk cycle")
                        .items(java.util.Arrays.<CharSequence>asList("Rename", "Delete"), i -> kotlin.Unit.INSTANCE)
                        .negative("Cancel", null).show();
                break;
            case "jb_unopened":
                cc.joycreator.joybrush.android.chrome.JbPopups
                        .ask(a, cc.joycreator.joybrush.android.chrome.JbAsk.Kind.ERROR_FILE, false)
                        .title("This drawing didn't open").message("Your saved copy is safe. Try again, or open the saved drawing.")
                        .negative("Close", null).neutral("New drawing", null).positive("Try again", null).show();
                break;
            case "sheet_name":
                com.fadcam.ui.picker.TextInputBottomSheetFragment.newInstance("Name this recording", "Beach walk",
                        "Name", "Letters and numbers.", "bench_name").show(getSupportFragmentManager(), "bench_name");
                break;
            case "sheet_picker": {
                java.util.ArrayList<com.fadcam.ui.picker.OptionItem> rows = new java.util.ArrayList<>();
                rows.add(new com.fadcam.ui.picker.OptionItem("720", "720p", "Smaller files"));
                rows.add(new com.fadcam.ui.picker.OptionItem("1080", "1080p", "The usual"));
                rows.add(new com.fadcam.ui.picker.OptionItem("2160", "4K", "Big files"));
                com.fadcam.ui.picker.PickerBottomSheetFragment.newInstance("Quality", rows, "1080", "bench_pick")
                        .show(getSupportFragmentManager(), "bench_pick");
                break;
            }
            // Typing shapes (the keyboard checks, tools/cloud/emulator/scripts/dialog_keyboard.sh).
            case "form": {   // the tallest kit pop-up with boxes, like Joybot's AI settings
                LinearLayout col = new LinearLayout(a);
                col.setOrientation(LinearLayout.VERTICAL);
                for (String h : new String[] {"Key", "Model", "Picture model", "Address"}) {
                    EditText f = new EditText(a);
                    f.setHint(h);
                    f.setSingleLine(true);
                    f.setTextColor(Color.WHITE);
                    col.addView(f);
                }
                StudioDialog.builder(a).eyebrow("Joybot").setTitle("Connect your AI").setView(col)
                        .setNegativeButton("Cancel", null).setPositiveButton("Save", null).show();
                break;
            }
            case "sheet_number":
                com.fadcam.ui.picker.NumberInputBottomSheetFragment.newInstance("Video bitrate", 1, 200, 16, "Mbps",
                        4, 100, "Low", "High", "bench_number").show(getSupportFragmentManager(), "bench_number");
                break;
            case "sheet_rename":
                com.fadcam.ui.InputActionBottomSheetFragment.newInput("Rename", "Beach walk", "Name",
                        "Rename", "Give it a new name", R.drawable.ic_rename).show(getSupportFragmentManager(), "bench_rename");
                break;
            case "sheet_confirm":
                com.fadcam.ui.InputActionBottomSheetFragment.newReset("Delete all recordings?", "DELETE")
                        .show(getSupportFragmentManager(), "bench_confirm");
                break;
            case "sheet_studio": {   // a SheetKit sheet that is not a fragment (VisLab's name boxes, Library rename)
                com.google.android.material.bottomsheet.BottomSheetDialog bs =
                        new com.google.android.material.bottomsheet.BottomSheetDialog(a, R.style.CustomBottomSheetDialogTheme);
                com.fadcam.ui.faditor.SheetKit.install(bs, null);
                LinearLayout col = new LinearLayout(a);
                col.setOrientation(LinearLayout.VERTICAL);
                int pad = Math.round(16 * a.getResources().getDisplayMetrics().density);
                col.setPadding(pad, pad, pad, pad);
                EditText f = new EditText(a);
                f.setText("Neon rain");
                f.setSingleLine(true);
                f.setTextColor(Color.WHITE);
                col.addView(f);
                android.widget.Button ok = new android.widget.Button(a);
                ok.setText("Save");
                col.addView(ok);
                bs.setContentView(col);
                bs.show();
                break;
            }
            case "yes_no":
            default:
                StudioDialog.builder(a).eyebrow("Studio").setTitle("Split the clip here?")
                        .setMessage("The clip becomes two at 0:12.4. One undo puts it back.")
                        .setNegativeButton("No", null).setPositiveButton("Split", null).show();
                break;
        }
    }
    /** DLG-a: one pop-up per DialogKind (--es kind kit_<kind>), with words that fit what that kind says and does. */
    private void openKind(Activity a, DialogKind kind) {
        JoyDialogBuilder b = StudioDialog.builder(a).kind(kind).eyebrow(kind.name());
        switch (kind) {
            case YES_NO: case UNLOCK: case COST: case INSTALL:
                b.setTitle("Split the clip here?").setMessage("The clip becomes two at 0:12.4. One undo puts it back.")
                        .setNegativeButton("No", null).setPositiveButton("Split", null); break;
            case DELETE:
                b.setTitle("Delete 3 clips?").setMessage("They leave the timeline. Undo brings them back.")
                        .setNegativeButton("Keep", null).setPositiveButton("Delete", null); break;
            case OVERWRITE: case RESET:
                b.setTitle("Replace the saved look?").setMessage("The look called Neon rain already exists.")
                        .setNegativeButton("Cancel", null).setPositiveButton("Replace", null); break;
            case FORK:
                b.setTitle("Where should the copy go?").setMessage("Keep it here, or start a new project with just this clip.")
                        .setNeutralButton("Cancel", null).setNegativeButton("New project", null).setPositiveButton("This project", null); break;
            case PICK: case MENU: case SETTING_LIST:
                b.setTitle("Frame rate").setItems(new CharSequence[] {"24 fps", "25 fps", "30 fps", "60 fps"}, null); break;
            case NAME: case NUMBER: case WORDS: case PIN: {
                EditText e = new EditText(a);
                e.setText(kind == DialogKind.NUMBER ? "1080" : "Chorus drop");
                e.setInputType(kind == DialogKind.NUMBER ? InputType.TYPE_CLASS_NUMBER : InputType.TYPE_CLASS_TEXT);
                e.setTextColor(Color.WHITE);
                b.setTitle("Name this mark").setView(e).setNegativeButton("Cancel", null).setPositiveButton("Save", null); break;
            }
            case WARN_MISSING: case WARN_PHONE: case WARN:
                b.setTitle("Low space on the phone").setMessage("About 1.2 GB left. A 4K export needs about 2 GB.")
                        .setNegativeButton("Export anyway", null).setPositiveButton("Make it 1080p", null); break;
            case ERROR_EXPORT: case ERROR_FILE: case ERROR:
                b.setTitle("That did not work").setMessage("The file may have moved or been renamed. Find it again, or leave a gap.")
                        .setNegativeButton("Leave a gap", null).setPositiveButton("Find it", null); break;
            case HELP: case WELCOME: case RESULT: case NOTICE:
                b.setTitle("Marks follow the beat").setMessage("Hold the playhead and tap Loud moments: Joybot drops a mark on every hit.")
                        .setPositiveButton("Got it", null); break;
            case PERMISSION: case PERMISSION_MIC:
                b.setTitle("Let Joy Creator hear you?").setMessage("The microphone is only on while you record.")
                        .setNegativeButton("Not now", null).setPositiveButton("Allow", null); break;
            case PICKER_GRID: {
                LinearLayout col = new LinearLayout(a);
                col.setOrientation(LinearLayout.VERTICAL);
                for (String t : new String[] {"Square 1:1", "Wide 16:9", "Tall 9:16", "Film 21:9"}) {
                    android.widget.TextView v = new android.widget.TextView(a);
                    v.setText(t); v.setTextColor(Color.WHITE); v.setPadding(24, 24, 24, 24);
                    col.addView(v);
                }
                b.setTitle("Frame").setView(col); break;
            }
            default:   // EXPORT, WORKING, TRACKING, TRANSCRIBE, AI_JOB: a job under way
                b.setTitle("Working on it").setMessage("0:38 of 1:30 - Joybot is on it.").setNegativeButton("Cancel", null); break;
        }
        b.show();
    }

    /** DLG-a: the toast (JoyToast banner) in each of its four kinds, and one with an action. */
    private void openToast(Activity a, String t) {
        showToast(a, t);
        getWindow().getDecorView().postDelayed(() -> showToast(a, t), 3000L);   // as the "banner" case: seen again for the shot
    }

    private void showToast(Activity a, String t) {
        switch (t) {
            case "error": JoyToast.error(a, "That clip won't open", JoyToast.LENGTH_LONG).show(); break;
            case "warn": JoyToast.warn(a, "Low space: about 1.2 GB left", JoyToast.LENGTH_LONG).show(); break;
            case "select": JoyToast.selectFirst(a, "Select a clip first", JoyToast.LENGTH_LONG).show(); break;
            case "action": JoyToast.done(a, "Saved to Library", JoyToast.LENGTH_LONG).action("Undo", () -> { }).show(); break;
            default: JoyToast.done(a, "Saved to Library", JoyToast.LENGTH_LONG).show(); break;
        }
    }
}
