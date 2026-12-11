package cc.joycreator.avatar.ui;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.widget.TooltipCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import cc.joycreator.avatar.file.CharacterDoc;

import com.fadcam.R;
import com.fadcam.ui.faditor.Studio;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * "Layers" (spec A2, the Parts / Layers switch): every layer of the file as the pilot's tree (al-cards.js rowFor, index.html
 * {@code .tr}): a fold arrow on every layer that holds others, a small picture of every layer (a group drawn whole), its name,
 * the part it plays as a tag (LEFT ARM, HEAD, BODY; "one of" for a set, "mirror"), and the eye. Rows are the pilot's 30 dp; a
 * hidden layer's row is dimmed. A tap puts the layer in hand (the pilot's pressed row with a cyan bar at its left).
 * The top two levels open the first time a character is shown, as in the pilot. Lane F, checklist item 42.
 */
public final class LayersView extends RecyclerView {

    public interface Host {
        void inHand(String id);

        void eye(CharacterDoc.Node node);
    }

    /** The pilot's row ({@code .tr}): 30 px tall, indented 12 px a level from 4, the arrow 16, the picture 22, the eye 26. */
    static final int ROW_DP = 30, INDENT_DP = 12, ARROW_DP = 16, PIC_DP = 22, EYE_DP = 26;

    private static final class Row {
        final CharacterDoc.Node node;
        final int depth;

        Row(CharacterDoc.Node n, int d) {
            node = n;
            depth = d;
        }
    }

    private final List<Row> rows = new ArrayList<>();
    private final Thumbs thumbs = new Thumbs();
    private final Host host;
    private final float dp;
    private final Map<String, String> tags = new HashMap<>();
    /** The layers shown open (by id); set the first time each character is shown. */
    private final Set<String> open = new HashSet<>();
    private String openedFor;
    private CharacterDoc doc;
    private String inHand;

    public LayersView(Context c, Host host) {
        super(c);
        this.host = host;
        dp = c.getResources().getDisplayMetrics().density;
        String[] roles = c.getResources().getStringArray(R.array.avatar_layer_tag_roles);
        String[] words = c.getResources().getStringArray(R.array.avatar_layer_tag_words);
        for (int i = 0; i < Math.min(roles.length, words.length); i++) tags.put(roles[i], words[i]);
        setLayoutManager(new LinearLayoutManager(c));
        setAdapter(new Adapter());
        setOverScrollMode(OVER_SCROLL_NEVER);
        int side = Math.round(8 * dp);
        setPadding(side, Math.round(6 * dp), side, Math.round(6 * dp));
        setClipToPadding(false);
    }

    public void show(CharacterDoc d, String inHandId) {
        thumbs.use(d);
        doc = d;
        inHand = inHandId;
        String who = d.json.optString("uid", d.name);
        if (!who.equals(openedFor)) {                           // a new character: its top two levels open, as the pilot's
            openedFor = who;
            open.clear();
            for (CharacterDoc.Node k : d.root.kids) open.add(k.id);
        }
        if (inHandId != null) openTo(d.root, inHandId);           // the layer in hand is never folded away
        rebuild();
    }

    private boolean openTo(CharacterDoc.Node n, String id) {
        for (CharacterDoc.Node k : n.kids) {
            if (k.id.equals(id) || openTo(k, id)) {
                if (n != doc.root) open.add(n.id);
                return true;
            }
        }
        return false;
    }

    private void rebuild() {
        rows.clear();
        if (doc != null) for (CharacterDoc.Node k : doc.root.kids) add(k, 0);   // the root itself is the character, not a layer
        getAdapter().notifyDataSetChanged();
    }

    private void add(CharacterDoc.Node n, int depth) {
        rows.add(new Row(n, depth));
        if (open.contains(n.id)) for (CharacterDoc.Node k : n.kids) add(k, depth + 1);
    }

    /** The part a layer plays, as the pilot tags it (its role's word; a set is "one of", a mirror "mirror"); "" for none. */
    String tagOf(CharacterDoc.Node n) {
        String t = n.role.isEmpty() ? null : tags.get(n.role);
        if (t == null && "set".equals(n.type)) t = tags.get("@set");
        if (t == null && "mirror".equals(n.type)) t = tags.get("@mirror");
        return t == null ? "" : t.toUpperCase(Locale.ROOT);
    }

    private final class Adapter extends RecyclerView.Adapter<RowHolder> {
        @Override
        public RowHolder onCreateViewHolder(ViewGroup parent, int type) {
            Context c = parent.getContext();
            LinearLayout row = new LinearLayout(c);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setLayoutParams(new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, px(ROW_DP)));
            TextView arrow = new TextView(c);
            arrow.setGravity(Gravity.CENTER);
            arrow.setTypeface(com.fadcam.ui.faditor.SheetKit.icons(c));    // Studio's icon font, not a typed arrow (look ruling 12-11)
            arrow.setIncludeFontPadding(false);
            arrow.setTextSize(14);
            arrow.setTextColor(Studio.INK_FAINT);
            row.addView(arrow, new LinearLayout.LayoutParams(px(ARROW_DP), ViewGroup.LayoutParams.MATCH_PARENT));
            ImageView pic = new ImageView(c);
            pic.setScaleType(ImageView.ScaleType.FIT_CENTER);
            GradientDrawable well = new GradientDrawable();
            well.setColor(0xFF0A0A0C);
            well.setCornerRadius(5 * dp);
            pic.setBackground(well);
            pic.setClipToOutline(true);
            LinearLayout.LayoutParams pl = new LinearLayout.LayoutParams(px(PIC_DP), px(PIC_DP));
            pl.leftMargin = px(6);
            row.addView(pic, pl);
            TextView name = new TextView(c);
            name.setTextSize(12.5f);
            name.setSingleLine(true);
            name.setEllipsize(android.text.TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams nl = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            nl.leftMargin = px(6);
            row.addView(name, nl);
            TextView tag = new TextView(c);
            tag.setTextSize(9.5f);
            tag.setLetterSpacing(0.05f);
            tag.setSingleLine(true);
            tag.setTextColor(Studio.GUIDE);
            com.fadcam.ui.type.Type.mono(tag, com.fadcam.ui.type.Type.MEDIUM);
            LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            tl.leftMargin = px(6);
            row.addView(tag, tl);
            TextView eye = new TextView(c);
            eye.setGravity(Gravity.CENTER);
            eye.setTextSize(16);
            LinearLayout.LayoutParams el = new LinearLayout.LayoutParams(px(EYE_DP), px(EYE_DP));
            el.leftMargin = px(6);
            row.addView(eye, el);
            return new RowHolder(row, arrow, pic, name, tag, eye);
        }

        @Override
        public void onBindViewHolder(RowHolder h, int i) {
            Row r = rows.get(i);
            CharacterDoc.Node n = r.node;
            Context c = getContext();
            h.itemView.setPadding(px(4 + INDENT_DP * r.depth), 0, px(4), 0);
            boolean on = n.id.equals(inHand);
            h.itemView.setBackground(on ? inHandGround() : null);
            String label = labelOf(n);
            // the fold arrow, on a layer that holds others (the pilot's ▸ / ▾)
            boolean holds = !n.kids.isEmpty(), isOpen = holds && open.contains(n.id);
            h.arrow.setText(holds ? (isOpen ? "expand_more" : "chevron_right") : "");   // (the pilot's arrows, from the icon font)
            if (holds) {
                h.arrow.setOnClickListener(v -> {
                    if (!open.remove(n.id)) open.add(n.id);
                    rebuild();
                });
                String fold = c.getString(isOpen ? R.string.avatar_hover_layer_fold : R.string.avatar_hover_layer_unfold, label);
                TooltipCompat.setTooltipText(h.arrow, fold);
                h.arrow.setContentDescription(fold);
            } else {
                h.arrow.setOnClickListener(null);
                h.arrow.setClickable(false);
                TooltipCompat.setTooltipText(h.arrow, null);
                h.arrow.setContentDescription(null);
            }
            // a picture of every layer: a group or set drawn whole as it stands, a mirror as the layer it mirrors, turned
            CharacterDoc.Node drawn = "mirror".equals(n.type) ? mirrored(n) : n;
            Bitmap t = picture(drawn);
            h.pic.setImageBitmap(t);
            h.pic.setScaleX("mirror".equals(n.type) ? -1f : 1f);
            h.pic.setAlpha(n.hidden ? 0.35f : 1f);
            h.name.setText(label);
            h.name.setTextColor(n.hidden ? Studio.INK_OFF : Studio.INK);
            String tag = tagOf(n);
            h.tag.setText(tag);
            h.tag.setVisibility(tag.isEmpty() ? View.GONE : View.VISIBLE);
            h.tag.setAlpha(n.hidden ? 0.5f : 1f);
            h.itemView.setOnClickListener(v -> host.inHand(n.id));
            TooltipCompat.setTooltipText(h.itemView, c.getString(R.string.avatar_hover_layer, label));
            h.itemView.setContentDescription(c.getString(R.string.avatar_hover_layer, label));
            // the eye as the pilot draws it: faint, crossed when the layer is hidden; a mirror has none
            boolean eyed = !"mirror".equals(n.type);
            h.eye.setVisibility(eyed ? View.VISIBLE : View.INVISIBLE);
            h.eye.setTypeface(com.fadcam.ui.faditor.SheetKit.icons(c));
            h.eye.setText(n.hidden ? "visibility_off" : "visibility");
            h.eye.setTextColor(Studio.INK_FAINT);
            h.eye.setBackground(null);
            h.eye.setOnClickListener(eyed ? v -> host.eye(n) : null);
            String hover = c.getString(n.hidden ? R.string.avatar_hover_show : R.string.avatar_hover_hide, label);
            TooltipCompat.setTooltipText(h.eye, hover);
            h.eye.setContentDescription(hover);
        }

        @Override
        public int getItemCount() {
            return rows.size();
        }
    }

    /** {@code .tr.sel}: the pressed grey, with a 2 dp cyan bar down its left edge. */
    private android.graphics.drawable.Drawable inHandGround() {
        GradientDrawable fill = new GradientDrawable();
        fill.setColor(Studio.PRESSED);
        fill.setCornerRadius(8 * dp);
        GradientDrawable bar = new GradientDrawable();
        bar.setColor(Studio.ARMED);
        LayerDrawable l = new LayerDrawable(new android.graphics.drawable.Drawable[]{fill, bar});
        l.setLayerWidth(1, px(2));
        l.setLayerGravity(1, Gravity.START | Gravity.FILL_VERTICAL);
        l.setLayerInset(1, 0, px(4), 0, px(4));
        return l;
    }

    /** The layer drawn small; a hidden group draws nothing as it stands, so it shows the first of its layers that has a picture. */
    private Bitmap picture(CharacterDoc.Node n) {
        if (n == null) return null;
        Bitmap t = thumbs.ofDrawing(n, 64);
        if (t == null && n.hidden && !"art".equals(n.type)) {
            for (CharacterDoc.Node k : n.kids) {
                if (k.hidden) continue;
                t = picture(k);
                if (t != null) break;
            }
        }
        return t;
    }

    private CharacterDoc.Node mirrored(CharacterDoc.Node m) {
        String of = m.json.optString("of", "");
        return doc == null || of.isEmpty() ? null : doc.find(of);
    }

    private int px(float v) {
        return Math.round(v * dp);
    }

    private static String labelOf(CharacterDoc.Node n) {
        if (!n.name.isEmpty()) return n.name;
        if (!n.role.isEmpty()) return n.role;
        return n.id;
    }

    private static final class RowHolder extends RecyclerView.ViewHolder {
        final ImageView pic;
        final TextView arrow, name, tag, eye;

        RowHolder(View v, TextView arrow, ImageView pic, TextView name, TextView tag, TextView eye) {
            super(v);
            this.arrow = arrow;
            this.pic = pic;
            this.name = name;
            this.tag = tag;
            this.eye = eye;
        }
    }
}
