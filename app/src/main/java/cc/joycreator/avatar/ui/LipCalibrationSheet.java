package cc.joycreator.avatar.ui;

import android.app.Activity;
import android.content.DialogInterface;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.widget.TooltipCompat;

import cc.joycreator.avatar.perform.LipCalibrator;
import cc.joycreator.avatar.perform.LipProfile;

import com.fadcam.R;
import com.fadcam.ui.faditor.StudioDialog;
import com.fadcam.ui.faditor.Studio;
import com.fadcam.ui.faditor.avatar.MicVisemeSource;
import com.fadcam.ui.dialogkit.DialogKind;

/**
 * Lip calibration (P048): the person says Ah, Ee, Oo and Ss, one after another, and the mouth shapes follow their voice from then
 * on. The sheet owns the microphone while it is open and lets go of it when it closes, however it closes.
 */
public final class LipCalibrationSheet {
    /** What the room does with the result. */
    public interface Result {
        void learned(LipProfile p);

        /** "Standard lips": the calibration is taken away. */
        void cleared();

        /** The microphone could not be started. */
        void noMic();
    }

    private static final int[] SAY = {R.string.avatar_lipcal_say_0, R.string.avatar_lipcal_say_1, R.string.avatar_lipcal_say_2, R.string.avatar_lipcal_say_3};
    private static final int[] LIKE = {R.string.avatar_lipcal_like_0, R.string.avatar_lipcal_like_1, R.string.avatar_lipcal_like_2, R.string.avatar_lipcal_like_3};

    private LipCalibrationSheet() {}

    /** A thin pill that fills with how much of the sound is heard. */
    private static final class Bar extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        float level;

        Bar(Activity a) {
            super(a);
        }

        @Override
        protected void onDraw(Canvas c) {
            float h = getHeight(), w = getWidth();
            p.setColor(Studio.INK_OFF);
            r.set(0, 0, w, h);
            c.drawRoundRect(r, h / 2, h / 2, p);
            if (level <= 0) return;
            p.setColor(Studio.ARMED);
            r.set(0, 0, Math.max(h, w * level), h);
            c.drawRoundRect(r, h / 2, h / 2, p);
        }
    }

    /** Opens the sheet and starts listening (the microphone permission is the caller's to have asked for). Returns the dialog so the room can close it when it pauses. */
    public static AlertDialog show(Activity a, boolean hasProfile, Result result) {
        final float dp = a.getResources().getDisplayMetrics().density;
        final Handler main = new Handler(Looper.getMainLooper());
        final LipCalibrator cal = new LipCalibrator();
        final MicVisemeSource mic = new MicVisemeSource();
        mic.setPcmTap((s, n, r) -> cal.push(s, n, r));
        mic.start(a);
        if (!mic.isActive()) {
            result.noMic();
            return null;
        }

        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(Math.round(22 * dp), Math.round(6 * dp), Math.round(22 * dp), Math.round(4 * dp));
        final TextView count = RoomType.label(new TextView(a));
        final TextView say = RoomType.heading(new TextView(a));
        say.setTextSize(34);
        say.setTextColor(Studio.DRAWER_INK);
        final TextView like = RoomType.body(new TextView(a));
        like.setTextSize(com.fadcam.ui.faditor.SheetKit.DESC_SP);
        like.setTextColor(Studio.DRAWER_DIM);
        final TextView note = RoomType.body(new TextView(a));
        note.setTextSize(com.fadcam.ui.faditor.SheetKit.DESC_SP);
        note.setTextColor(Studio.INK_DIM);
        final Bar bar = new Bar(a);
        bar.setContentDescription(a.getString(R.string.avatar_hover_lipcal_bar));
        TooltipCompat.setTooltipText(bar, a.getString(R.string.avatar_hover_lipcal_bar));
        box.addView(count);
        box.addView(say);
        box.addView(like);
        LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Math.round(8 * dp));
        bl.topMargin = Math.round(14 * dp);
        bl.bottomMargin = Math.round(12 * dp);
        box.addView(bar, bl);
        box.addView(note);

        com.fadcam.ui.dialogkit.JoyDialogBuilder b = StudioDialog.builder(a).kind(DialogKind.PICKER_GRID).setTitle(R.string.avatar_lipcal_title).setView(box).setCancelable(true)
                .setNegativeButton(android.R.string.cancel, null);
        if (hasProfile) b.setNeutralButton(R.string.avatar_lipcal_standard, (d, w) -> result.cleared());
        final AlertDialog dlg = b.create();

        final boolean[] over = {false};
        final Runnable tick = new Runnable() {
            @Override
            public void run() {
                if (over[0]) return;
                if (cal.finished()) {
                    over[0] = true;
                    LipProfile p = cal.result();
                    mic.stop();
                    dlg.dismiss();
                    result.learned(p);
                    return;
                }
                int st = Math.min(cal.step(), SAY.length - 1);
                count.setText(a.getString(R.string.avatar_lipcal_step, st + 1, LipProfile.ASKED.length));
                say.setText(SAY[st]);
                like.setText(LIKE[st]);
                bar.level = cal.progress();
                bar.invalidate();
                note.setText(cal.lastRefused() ? R.string.avatar_lipcal_again : R.string.avatar_lipcal_hint);
                main.postDelayed(this, 80);
            }
        };
        dlg.setOnDismissListener((DialogInterface d) -> {
            over[0] = true;
            main.removeCallbacks(tick);
            mic.stop();                                           // however the sheet closed, the microphone's light goes out
        });
        dlg.show();
        tick.run();
        return dlg;
    }
}
