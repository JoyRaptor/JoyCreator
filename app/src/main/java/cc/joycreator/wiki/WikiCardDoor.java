package cc.joycreator.wiki;

import android.app.Activity;
import android.content.Context;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.FLog;
import com.fadcam.R;
import com.fadcam.ui.faditor.SheetKit;
import com.fadcam.ui.faditor.model.SolidColourFile;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.model.Timeline;
import com.fadcam.ui.faditor.overlay.TextBoxRenderer;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/** The way from Studio into the Wikipedia card: {@link #open} for a new one, {@link #creditLine} at export. */
public final class WikiCardDoor {

    private static final String TAG = "WikiCard";
    /** Far more than a picture asked for at 1280 wide; a file that claims more is not opened. */
    private static final long MOST_PIXELS = 40_000_000L;

    private WikiCardDoor() { }

    /** What the card needs of the editor. */
    public interface Studio {
        @NonNull Timeline timeline();
        /** The film's frame in pixels. */
        int frameWidth();
        int frameHeight();
        long playheadMs();
        /** The project's own folder. */
        @NonNull File projectDir();
        /** The timeline was changed: draw it again, record one undo step, save, and select {@code select}. */
        void changed(@NonNull String label, @NonNull Runnable redo, @NonNull Runnable undo, @NonNull String select);
    }

    /** Opens the sheet. Nothing is asked of the web until the person searches. */
    public static void open(@NonNull Activity a, @NonNull Studio studio) {
        new WikiCardSheet(a, studio).show();
    }

    /** For the export sheet: a quiet line with "Put it back", or null when every card has its credit. It never stops an export. */
    @Nullable
    public static View creditLine(@NonNull Context c, @NonNull Studio s) {
        if (CardCredit.missing(s.timeline(), words(c)) == null) return null;
        LinearLayout line = new LinearLayout(c);
        line.setOrientation(LinearLayout.VERTICAL);
        line.setPadding(0, SheetKit.dp(c, 8), 0, SheetKit.dp(c, 4));
        TextView t = SheetKit.subtitle(c, c.getString(R.string.wiki_card_credit_missing));
        t.setPadding(0, 0, 0, SheetKit.dp(c, 6));
        line.addView(t);
        line.addView(SheetKit.pillButton(c, c.getString(R.string.wiki_card_credit_put_back), false, v -> {
            putBack(c, s);
            line.setVisibility(View.GONE);
        }), new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        return line;
    }

    private static void putBack(@NonNull Context c, @NonNull Studio s) {
        CardPlace p = CardPlace.putBack(s.timeline(), words(c), layout(s.frameWidth(), s.frameHeight()), c.getString(R.string.wiki_card_part_credit));
        if (p == null) return;
        List<TextOverlayItem> all = s.timeline().getTextOverlays();
        String select = "";
        for (TextOverlayItem o : all) if (o.getWikiSource() != null && WikiSource.CREDIT.equals(o.getWikiSource().role)) select = o.getId();
        s.changed(c.getString(R.string.wiki_card_undo_credit), p::redo, p::undo, select);
    }

    /** The article's picture, kept in the project; null when it cannot be opened. Never on the main thread. */
    @Nullable
    static Kept keep(@NonNull File projectDir, @NonNull WikiFinder.Article a) throws IOException {
        if (a.picture == null || a.extension == null) return null;
        BitmapFactory.Options size = new BitmapFactory.Options();
        size.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(a.picture, 0, a.picture.length, size);
        if (size.outWidth <= 0 || size.outHeight <= 0 || (long) size.outWidth * size.outHeight > MOST_PIXELS) return null;
        File dir = new File(projectDir, "assets");
        if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("no assets folder");
        File file = new File(dir, UUID.randomUUID() + "." + a.extension), part = new File(dir, file.getName() + ".part");
        try (FileOutputStream out = new FileOutputStream(part)) {
            out.write(a.picture);
        }
        if (!part.renameTo(file)) {
            part.delete();
            throw new IOException("could not keep the picture");
        }
        return new Kept(file, size.outWidth / (float) size.outHeight);
    }

    static final class Kept {
        @NonNull final File file;
        final float aspect;

        Kept(@NonNull File file, float aspect) {
            this.file = file;
            this.aspect = aspect;
        }
    }

    /** Puts the card at the playhead. False when it could not be made; the film is then as it was. */
    static boolean place(@NonNull Context c, @NonNull Studio s, @NonNull WikiFinder.Article a, @Nullable Kept kept) {
        Uri panel = SolidColourFile.ensure(c, ExplainerCard.PANEL, s.frameWidth() / (float) s.frameHeight());
        if (panel == null) {
            FLog.w(TAG, "no panel for the card");
            return false;
        }
        WikiSource source = new WikiSource(UUID.randomUUID().toString(), WikiSource.CREDIT, a.source,
                kept == null ? null : a.pictureSource(kept.file.getName()));
        List<TextOverlayItem> card = layout(s.frameWidth(), s.frameHeight()).build(source, a.points, a.rightToLeft, panel.toString(),
                kept == null ? null : Uri.fromFile(kept.file).toString(), kept == null ? 0f : kept.aspect,
                CardCredit.of(source, false, words(c)));
        long from = Math.max(0, s.playheadMs()), to = from + ExplainerCard.readingMs(a.points);
        List<String> names = new ArrayList<>();
        String select = "";
        for (TextOverlayItem o : card) {
            o.setTimeRange(from, to);
            String role = o.getWikiSource() == null ? "" : o.getWikiSource().role;
            names.add(c.getString(name(role)));
            if (WikiSource.POINTS.equals(role) || select.isEmpty()) select = o.getId();
        }
        CardPlace p = CardPlace.add(s.timeline(), card, names);
        s.changed(c.getString(R.string.wiki_card_undo_add), p::redo, p::undo, select);
        return true;
    }

    private static int name(String role) {
        switch (role) {
            case WikiSource.TITLE: return R.string.wiki_card_part_title;
            case WikiSource.POINTS: return R.string.wiki_card_part_points;
            case WikiSource.PICTURE: return R.string.wiki_card_part_picture;
            case WikiSource.CREDIT: return R.string.wiki_card_part_credit;
            default: return R.string.wiki_card_part_panel;
        }
    }

    static ExplainerCard layout(int frameWidth, int frameHeight) {
        return new ExplainerCard(frameWidth, frameHeight, new ExplainerCard.Measure() {
            @Override public void size(@NonNull TextOverlayItem o, float h, @NonNull float[] out) {
                TextBoxRenderer.measure(o, o.getText(), o.getSizeFraction() * h, out);
            }

            @Override public int hyphenAt(@NonNull String word, @NonNull TextOverlayItem like, float h, float room, @NonNull Locale locale) {
                return Hyphens.at(word, like, like.getSizeFraction() * h, room, locale);
            }
        });
    }

    static CardCredit.Words words(Context c) {
        return new CardCredit.Words() {
            @NonNull @Override public String text(@NonNull String title) { return c.getString(R.string.wiki_card_credit_text, title); }
            @NonNull @Override public String picture(@NonNull String name, @NonNull String author) {
                return c.getString(R.string.wiki_card_credit_picture, name, author);
            }
            @NonNull @Override public String pictureChanged() { return c.getString(R.string.wiki_card_credit_changed); }
        };
    }
}
