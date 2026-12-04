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
 * Kinds: yes_no, delete, warn, error, notice, export, name, fork, long, banner, undo. Logs to {@code DialogBench}.
 */
public final class DialogBenchActivity extends AppCompatActivity {

    @Override
    protected void onCreate(@Nullable Bundle b) {
        super.onCreate(b);
        setContentView(stand_in());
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

    private void open(String k) {
        Log.i("DialogBench", "open " + k);
        Activity a = this;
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
            case "banner":
                JoyToast.error(a, "That clip won't open", JoyToast.LENGTH_LONG).show();
                getWindow().getDecorView().postDelayed(() -> JoyToast.error(a, "That clip won't open", JoyToast.LENGTH_LONG).show(), 4000L);
                break;
            case "undo":
                JoyToast.done(a, "Saved to Library", JoyToast.LENGTH_LONG).action("Undo", () -> Log.i("DialogBench", "undo")).show();
                break;
            case "yes_no":
            default:
                StudioDialog.builder(a).eyebrow("Studio").setTitle("Split the clip here?")
                        .setMessage("The clip becomes two at 0:12.4. One undo puts it back.")
                        .setNegativeButton("No", null).setPositiveButton("Split", null).show();
                break;
        }
    }
}
