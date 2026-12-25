package cc.joycreator.space;

import android.content.Context;
import android.content.Intent;
import android.text.TextUtils;
import android.text.format.DateUtils;
import android.text.format.Formatter;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CompoundButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;

import com.bumptech.glide.Glide;
import com.bumptech.glide.request.RequestOptions;
import com.fadcam.R;
import com.fadcam.ui.faditor.SheetKit;
import com.fadcam.ui.faditor.Studio;
import com.fadcam.ui.livepage.LivePage;
import com.fadcam.ui.player.PlayerActivity;
import com.fadcam.ui.type.Type;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

/** The films no project uses, each with its picture and a tick box; nothing is ticked until the person does it. */
final class UnusedFilms {

    /** As many as are laid out at once, the biggest: they are what gives room back. */
    static final int MOST = 30;

    private final Consumer<List<String>> move;
    private final Set<String> ticked = new HashSet<>();

    UnusedFilms(@NonNull Consumer<List<String>> move) {
        this.move = move;
    }

    void fill(@NonNull LivePage.Body b, @NonNull List<SpaceFacts.Film> all) {
        Context c = b.context();
        List<SpaceFacts.Film> films = all.subList(0, Math.min(MOST, all.size()));
        Set<String> here = new HashSet<>();
        for (SpaceFacts.Film f : films) here.add(f.path);
        ticked.retainAll(here);
        b.say(all.size() > MOST ? c.getString(R.string.space_page_unused_biggest, MOST) : c.getString(R.string.space_page_unused_say));

        TextView go = SheetKit.pillButton(c, "", true, v -> {
            List<String> paths = new ArrayList<>();
            for (SpaceFacts.Film f : films) if (ticked.contains(f.path)) paths.add(f.path);
            if (!paths.isEmpty()) move.accept(paths);
        });
        go.setId(R.id.space_page_move);
        TextView every = SheetKit.pillButton(c, "", false, v -> { });
        every.setId(R.id.space_page_every);
        LinearLayout list = new LinearLayout(c);
        list.setOrientation(LinearLayout.VERTICAL);
        List<CompoundButton> boxes = new ArrayList<>();
        Runnable tell = () -> {
            long size = 0;
            for (SpaceFacts.Film f : films) if (ticked.contains(f.path)) size += f.size;
            String words = ticked.isEmpty() ? c.getString(R.string.space_page_tick_first)
                    : c.getString(R.string.space_page_move, Formatter.formatShortFileSize(c, size));
            go.setText(words);
            SheetKit.label(go, words);
            go.setEnabled(!ticked.isEmpty());
            go.setAlpha(ticked.isEmpty() ? 0.45f : 1f);
            String all1 = c.getString(ticked.size() == films.size() ? R.string.space_page_none : R.string.space_page_all);
            every.setText(all1);
            SheetKit.label(every, all1);
            for (int i = 0; i < boxes.size(); i++) boxes.get(i).setChecked(ticked.contains(films.get(i).path));
        };
        for (SpaceFacts.Film f : films) list.addView(row(c, f, boxes, tell));
        every.setOnClickListener(v -> {
            if (ticked.size() == films.size()) ticked.clear();
            else ticked.addAll(here);
            tell.run();
        });
        // The buttons stand above the list: under thirty films nobody would find them.
        LinearLayout two = new LinearLayout(c);
        two.addView(go);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMarginStart(SheetKit.dp(c, 8));
        two.addView(every, lp);
        b.put(two);
        b.put(list);
        tell.run();
    }

    private View row(Context c, SpaceFacts.Film f, List<CompoundButton> boxes, Runnable tell) {
        LinearLayout r = new LinearLayout(c);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(0, SheetKit.dp(c, 5), 0, SheetKit.dp(c, 5));

        ImageView picture = new ImageView(c);
        picture.setBackgroundColor(Studio.RAISED);
        LivePage.round(picture);
        Glide.with(picture).load(f.uri).apply(new RequestOptions().centerCrop().frame(1_000_000L)
                .override(SheetKit.dp(c, 72), SheetKit.dp(c, 44)).dontAnimate()).into(picture);
        SheetKit.label(picture, c.getString(R.string.space_page_watch, f.name));
        SheetKit.press(picture);
        picture.setOnClickListener(v -> c.startActivity(new Intent(c, PlayerActivity.class).setData(f.uri)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION).putExtra("item_display_name", f.name)));
        r.addView(picture, new LinearLayout.LayoutParams(SheetKit.dp(c, 72), SheetKit.dp(c, 44)));

        LinearLayout both = new LinearLayout(c);
        both.setOrientation(LinearLayout.VERTICAL);
        TextView name = new TextView(c), about = new TextView(c);
        name.setText(f.name);
        name.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        name.setTextColor(Studio.INK);
        name.setMaxLines(2);
        name.setEllipsize(TextUtils.TruncateAt.END);
        Type.body(name, Type.MEDIUM);
        String size = Formatter.formatShortFileSize(c, f.size);
        about.setText(f.made <= 0 ? size : c.getString(R.string.space_page_size_day, size,
                DateUtils.formatDateTime(c, f.made, DateUtils.FORMAT_SHOW_DATE | DateUtils.FORMAT_ABBREV_ALL)));
        about.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        about.setTextColor(Studio.INK_DIM);
        Type.body(about, Type.REGULAR);
        both.addView(name);
        both.addView(about);
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        bp.setMargins(SheetKit.dp(c, 12), 0, SheetKit.dp(c, 8), 0);
        r.addView(both, bp);

        CompoundButton box = SheetKit.tickBox(c);
        box.setClickable(false);
        box.setMinWidth(0);
        box.setMinimumWidth(0);
        SheetKit.label(box, f.name);
        boxes.add(box);
        r.addView(box, new LinearLayout.LayoutParams(SheetKit.dp(c, 28), SheetKit.dp(c, 28)));
        r.setClickable(true);
        r.setFocusable(true);
        r.setOnClickListener(v -> {
            if (!ticked.remove(f.path)) ticked.add(f.path);
            tell.run();
        });
        return r;
    }
}
