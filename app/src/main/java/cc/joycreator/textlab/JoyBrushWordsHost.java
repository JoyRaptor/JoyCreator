package cc.joycreator.textlab;

import android.app.Activity;
import android.content.Context;
import android.graphics.Bitmap;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.widget.EditText;

import androidx.annotation.NonNull;

import com.fadcam.R;
import com.fadcam.joyfolder.android.JoyFolderHome;
import com.fadcam.ui.faditor.StudioDialog;

import java.util.ArrayList;
import java.util.List;

import cc.joycreator.joybrush.android.chrome.JbTextLooks;
import kotlin.Unit;
import kotlin.jvm.functions.Function3;

/**
 * W1-P037: JoyBrush's Words row (Joybot, Layers, Words…). Asks for the words, then a look from the same shelf Studio's
 * titles use (built-in looks plus the person's own, theirs winning), and draws them still with Studio's off-screen
 * TextLab ({@link StudioTextLab}); JoyBrush puts the picture down as paint. Installed by {@code FadCamApplication}.
 */
public final class JoyBrushWordsHost implements JbTextLooks.Host {

    /** Pixels per em: big enough to paint over and scale down; TextLab caps the longest side at 2048. */
    private static final double EM_PX = 220.0;
    private static final String RENDER_KEY = "joybrush:words";

    private final Handler main = new Handler(Looper.getMainLooper());

    public static void install() { JbTextLooks.install(new JoyBrushWordsHost()); }

    @Override
    public void ask(@NonNull Activity activity,
                    @NonNull Function3<? super Bitmap, ? super String, ? super String, Unit> done) {
        final EditText words = new EditText(activity);
        words.setHint(R.string.jb_words_hint);
        words.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        StudioDialog.builder(activity)
                .setTitle(R.string.jb_words_title)
                .setView(words)
                .setPositiveButton(R.string.jb_words_next, (d, w) -> {
                    String typed = words.getText() == null ? "" : words.getText().toString().trim();
                    if (typed.isEmpty()) { done.invoke(null, null, null); return; }
                    chooseLook(activity, typed, done);
                })
                .setNegativeButton(R.string.jb_words_cancel, (d, w) -> done.invoke(null, null, null))
                .setOnCancelListener(d -> done.invoke(null, null, null))
                .show();
    }

    private void chooseLook(Activity activity, String typed,
                            Function3<? super Bitmap, ? super String, ? super String, Unit> done) {
        final Context app = activity.getApplicationContext();
        JoyFolderHome.io().execute(() -> {
            List<TextLookShelf.Item> looks;
            try {
                looks = TlLookFiles.merged(TextLookShelf.builtIn(app), TextLookShelf.inFolder(app));
            } catch (Exception e) {
                looks = new ArrayList<>();
            }
            final List<TextLookShelf.Item> shelf = looks;
            main.post(() -> {
                if (activity.isFinishing() || activity.isDestroyed()) { done.invoke(null, null, null); return; }
                if (shelf.isEmpty()) { done.invoke(null, null, app.getString(R.string.jb_words_no_looks)); return; }
                CharSequence[] names = new CharSequence[shelf.size()];
                for (int i = 0; i < shelf.size(); i++) names[i] = shelf.get(i).name;
                StudioDialog.builder(activity)
                        .setTitle(R.string.jb_words_look_title)
                        .setItems(names, (d, which) -> draw(app, typed, shelf.get(which), done))
                        .setNegativeButton(R.string.jb_words_cancel, (d, w) -> done.invoke(null, null, null))
                        .setOnCancelListener(d -> done.invoke(null, null, null))
                        .show();
            });
        });
    }

    /** Off the main thread: the first frame of a look compiles its shaders (up to a few seconds). */
    private void draw(Context app, String typed, TextLookShelf.Item item,
                      Function3<? super Bitmap, ? super String, ? super String, Unit> done) {
        new Thread(() -> {
            Bitmap picture = null;
            String why = null;
            try {
                TitleLook look = TitleLook.of(item.key, item.name, item.look.toString());
                look.light = TitleLook.STILL; // paint is still: the look's light at rest, not mid-sway
                StudioTextLab.Frame frame = StudioTextLab.get(app).renderBlocking(RENDER_KEY, look, typed, 0L, EM_PX);
                if (frame == null) why = app.getString(R.string.jb_words_cannot_draw);
                else picture = frame.bitmap;
            } catch (Exception e) {
                why = app.getString(R.string.jb_words_cannot_draw);
            }
            final Bitmap out = picture;
            final String reason = why;
            final String layer = typed.length() > 24 ? typed.substring(0, 24).trim() + "…" : typed;
            main.post(() -> done.invoke(out, layer, reason));
        }, "joybrush-words").start();
    }
}
