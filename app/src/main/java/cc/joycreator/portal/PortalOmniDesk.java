package cc.joycreator.portal;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.SystemClock;
import android.util.Base64;

import androidx.annotation.Nullable;

import com.fadcam.R;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * The omnibar and all that belongs to it wherever it stands, over a computer's live picture or under the trackpad: its keys
 * and what he made of them, the lists it opens, and what the computer tells it. So it is the same one in both places.
 */
final class PortalOmniDesk {

    interface Place {
        /** Send these in order. `words`: what of them was text, to be given back when it does not arrive. */
        void carry(List<JSONObject> events, String words);

        /** The keyboard is wanted, or not any longer. */
        void keyboard(boolean out);

        /** Whether it is out. */
        boolean writing();
    }

    private static final String KEPT = "portal_omnibar";
    final PortalOmnibar bar;
    final PortalKeys keys;
    private final Activity page;
    private final String computer;
    private final PortalProfiles profiles;

    PortalOmniDesk(Activity page, String computer, Place place) {
        this.page = page;
        this.computer = computer;
        SharedPreferences kept = page.getSharedPreferences(KEPT, Context.MODE_PRIVATE);
        try (InputStream in = page.getAssets().open("portalui/keybar-profiles.json")) {
            ByteArrayOutputStream all = new ByteArrayOutputStream();
            byte[] piece = new byte[16384];
            for (int n; (n = in.read(piece)) > 0; ) all.write(piece, 0, n);
            profiles = new PortalProfiles(all.toString("UTF-8"), kept.getString("own", ""));
        } catch (IOException | JSONException e) {
            throw new IllegalStateException("the omnibar's keys are not in the app", e);
        }
        PortalOmnibar[] made = {null};
        keys = new PortalKeys(profiles, new PortalKeys.Out() {
            @Override public void carry(List<JSONObject> events) {
                StringBuilder words = new StringBuilder();
                for (JSONObject e : events) if ("text".equals(e.optString("t"))) words.append(e.optString("s"));
                place.carry(events, words.toString());
            }

            @Override public void changed() {
                if (made[0] != null) made[0].show();
            }
        });
        keys.choices(kept.getString("choices", "{}"));
        bar = made[0] = new PortalOmnibar(page, keys, new PortalOmnibar.Host() {
            @Override public void keyboard(boolean out) {
                place.keyboard(out);
            }

            @Override public void more(PortalKeys.Key key) {
                PortalOmniDesk.this.more(key);
            }

            @Override public void addKey() {
                PortalOmniSheet.key(page, page.getString(R.string.portal_omni_add, keys.app()), "", "",
                        (label, send) -> profiles.add(keys.owner(), label, send) && PortalOmniDesk.this.keep());
            }

            @Override public void addFavorite() {
                favorite();
            }

            @Override public void pick() {
                PortalOmniDesk.this.pick();
            }

            @Override public void keep() {
                PortalOmniDesk.this.keep();
            }

            @Override public boolean writing() {
                return place.writing();
            }
        });
        SharedPreferences wishes = wishes(page);
        bar.reversed = wishes.getBoolean("omni_reverse", false);
        bar.pinkNames(wishes.getBoolean("omni_pink", false));
    }

    /** What he chose in the live screen's More list: that screen's own preferences, by the name Android gives them. */
    static SharedPreferences wishes(Activity page) {
        String name = PortalScreenActivity.class.getName(), app = page.getPackageName() + ".";
        return page.getSharedPreferences(name.startsWith(app) ? name.substring(app.length()) : name, Context.MODE_PRIVATE);
    }

    boolean keep() {
        page.getSharedPreferences(KEPT, Context.MODE_PRIVATE).edit().putString("own", profiles.own())
                .putString("choices", keys.choices()).apply();
        bar.show();
        return true;
    }

    private void favorite() {
        List<PortalKeys.Window> open = new ArrayList<>();
        List<String> names = new ArrayList<>();
        for (PortalKeys.Window w : keys.windows()) {
            if (keys.favorite(w.app) || names.contains(w.name)) continue;
            open.add(w);
            names.add(w.name);
        }
        if (open.isEmpty()) {
            bar.tell(page.getString(R.string.portal_omni_none_open));
            return;
        }
        PortalOmniSheet.list(page, page.getString(R.string.portal_omni_pin), names, i -> {
            keys.favor(open.get(i));
            keep();
        });
    }

    private void pick() {
        List<String> ids = new ArrayList<>();
        List<String> rows = PortalOmniSheet.programs(page, profiles.names(), ids);
        if (profiles.changed(keys.owner())) {
            ids.add(1, "\n");
            rows.add(1, page.getString(R.string.portal_omni_restore));
        }
        PortalOmniSheet.list(page, page.getString(R.string.portal_omni_pick, keys.app().isEmpty() ? computer : keys.app()), rows, i -> {
            if (ids.get(i).equals("\n")) profiles.restore(keys.owner());
            else keys.pick(ids.get(i));
            keep();
        });
    }

    /** What can be done with a held key. */
    private void more(PortalKeys.Key k) {
        List<String> rows = new ArrayList<>();
        if (k.what == PortalKeys.Do.FAVORITE) {
            rows.add(page.getString(R.string.portal_omni_unfavor));
            rows.add(page.getString(R.string.portal_omni_look));
            PortalOmniSheet.list(page, k.sub, rows, i -> {
                if (i == 1) {
                    PortalActivity.dress(page);
                } else {
                    keys.unfavor(k.arg);
                    keep();
                }
            });
            return;
        }
        String sends = PortalKeys.shortcut(k);
        String title = sends.isEmpty() ? k.label : sends.equals(k.entry.desc) ? sends : k.entry.desc + "   " + sends;
        if (k.what != PortalKeys.Do.ENTRY || !k.app) {
            rows.add(page.getString(R.string.portal_omni_look));
            PortalOmniSheet.list(page, title, rows, i -> PortalActivity.dress(page));
            return;
        }
        String owner = keys.owner();
        rows.add(page.getString(R.string.portal_omni_edit));
        rows.add(page.getString(k.entry.own ? R.string.portal_omni_remove : R.string.portal_omni_hide));
        rows.add(page.getString(R.string.portal_omni_look));
        PortalOmniSheet.list(page, title, rows, i -> {
            if (i == 2) {
                PortalActivity.dress(page);
            } else if (i == 1) {
                profiles.hide(owner, k.entry);
                keep();
            } else {
                PortalOmniSheet.key(page, page.getString(R.string.portal_omni_change), k.entry.label, k.entry.send,
                        (label, send) -> profiles.edit(owner, k.entry, label, send) && keep());
            }
        });
    }

    /** The same for a screen that may have no omnibar, such as another phone's. */
    @Nullable static String heard(@Nullable PortalOmniDesk desk, String name, JSONObject d) {
        return desk == null ? null : desk.said(name, d);
    }

    /** What the computer tells of its windows. Its complaint, when that is what it told; else null. */
    @Nullable String said(String name, JSONObject d) {
        if ("bar".equals(name)) {
            JSONObject f = d.optJSONObject("front");
            JSONArray list = d.optJSONArray("windows");
            List<PortalKeys.Window> open = new ArrayList<>();
            for (int i = 0; list != null && i < list.length(); i++) {
                JSONObject w = list.optJSONObject(i);
                if (w != null) open.add(new PortalKeys.Window(w.optString("window"), w.optString("app"), w.optString("name"), w.optString("title")));
            }
            if (f == null) f = new JSONObject();
            keys.front(f.optString("window"), f.optString("app"), f.optString("name"), f.optString("profile"), open, SystemClock.uptimeMillis());
        } else if ("bar_icon".equals(name)) {
            byte[] png = Base64.decode(d.optString("png"), Base64.DEFAULT);
            Bitmap made = png.length == 0 ? null : BitmapFactory.decodeByteArray(png, 0, png.length);
            if (made != null) bar.icon(d.optString("app"), made);
            bar.show();
        } else if ("bar_let_go".equals(name)) {
            keys.lost();
        } else if ("bar_said".equals(name)) {
            return d.optString("error");
        }
        return null;
    }
}
