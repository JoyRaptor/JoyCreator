package cc.joycreator.fleet;

import android.content.Context;
import android.content.Intent;
import android.view.Gravity;
import android.view.TextureView;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.R;

import cc.joycreator.angles.AnglesReady;
import cc.joycreator.remote.RemoteStatus;

import com.fadcam.ui.capture.LensList;
import com.fadcam.ui.capture.LensRule;
import com.fadcam.ui.capture.LensRule.Lens;
import com.fadcam.ui.capture.Lenses;
import com.fadcam.ui.capture.RecordButton;
import com.fadcam.ui.dialogkit.DialogKind;
import com.fadcam.ui.dialogkit.JoyToast;
import com.fadcam.ui.faditor.FaditorEditorActivity;
import com.fadcam.ui.faditor.SheetKit;
import com.fadcam.ui.faditor.Studio;
import com.fadcam.ui.faditor.StudioDialog;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The phones on the Remote screen (picks B3 C2 D1 E3): this one first, two to a row, one record button for the ticked
 * ones, and the door to Studio once every angle is here. Empty, and its own camera untouched, until a phone has joined.
 */
public final class FleetPanel extends LinearLayout implements FleetBase.Listener, PhoneCamera.Listener {

    private final FleetBase base;
    private final LinearLayout grid;
    private final RecordButton record;
    private final TextView note, away;
    private final TextView studio;
    private final Map<String, FleetTile> tiles = new HashMap<>();
    private List<Lens> myLenses = new ArrayList<>();
    private String shown = "";
    private boolean open;
    @Nullable private PhoneCamera mine;
    @Nullable private Runnable onCount;

    public FleetPanel(@NonNull Context c) {
        super(c);
        base = FleetBase.of(c);
        setOrientation(VERTICAL);
        setGravity(Gravity.CENTER_HORIZONTAL);
        grid = new LinearLayout(c);
        grid.setOrientation(VERTICAL);
        addView(grid, new LayoutParams(-1, -2));

        record = new RecordButton(c);
        record.setLabels(c.getString(R.string.fleet_record), c.getString(R.string.fleet_stop));
        record.setOnClickListener(v -> onRecord());
        LayoutParams rl = new LayoutParams(dp(72), dp(72));
        rl.topMargin = dp(16);
        addView(record, rl);
        note = words(12, Studio.INK_FAINT);
        addView(note, below(8));
        away = words(12, Studio.CAREFUL);
        addView(away, below(8));
        studio = SheetKit.pillButton(c, c.getString(R.string.fleet_studio), true, v -> toStudio());
        addView(studio, below(12));
        setVisibility(GONE);
    }

    /** Told when phones came or went, so the screen around can lay itself out. */
    public void setOnCount(@Nullable Runnable r) {
        onCount = r;
    }

    public boolean hasPhones() {
        return !base.phones().isEmpty();
    }

    public void open() {
        open = true;
        myLenses = LensList.read(getContext());
        base.open(this);
        onFleetChanged();
    }

    public void close() {
        open = false;
        base.close(this);
        letGo();
    }

    /** This phone's camera runs here only while phones have joined and this one is ticked. */
    private void takeUp() {
        FleetTile t = tiles.get("");
        if (!open || t == null) return;
        boolean want = base.iFilm() || (mine != null && mine.filming());
        if (want && mine == null) {
            TextureView view = new TextureView(getContext());
            t.frame.addView(view, 0, new android.widget.FrameLayout.LayoutParams(-1, -1));
            mine = new PhoneCamera(getContext(), view, this);
            base.setMine(mine);
            mine.open();
        } else if (!want && mine != null) {
            letGo();
        }
    }

    private void letGo() {
        if (mine == null) return;
        mine.close();
        mine = null;
        base.setMine(null);
        FleetTile t = tiles.get("");
        if (t != null && t.frame.getChildAt(0) instanceof TextureView) t.frame.removeViewAt(0);
    }

    // ---- drawing ----

    @Override
    public void onFleetChanged() {
        if (!open) return;
        List<FleetBase.Phone> phones = base.phones();
        StringBuilder now = new StringBuilder();
        for (FleetBase.Phone p : phones) now.append(p.id).append(p.name).append(' ');
        if (!now.toString().equals(shown)) {
            shown = now.toString();
            rebuild(phones);
            if (onCount != null) onCount.run();
        }
        setVisibility(phones.isEmpty() ? GONE : VISIBLE);
        if (phones.isEmpty()) return;
        takeUp();

        boolean filming = base.filming();
        FleetTile me = tiles.get("");
        if (me != null) {
            boolean rolling = mine != null && mine.filming();
            me.show(base.iFilm(), rolling ? text(R.string.fleet_state_filming)
                    : mine != null && !mine.allowed() ? text(R.string.fleet_needs_camera)
                    : mine != null && mine.dual() ? text(R.string.fleet_state_dual) : "", rolling ? Studio.LIVE : Studio.INK_DIM, false);
            me.films.setEnabled(!filming);
            me.showLenses(myLenses, Lenses.activeId(getContext(), myLenses), !rolling);
            me.showLevels(FleetCamera.battery(getContext()) / 100f, 1f - RemoteStatus.storageFree(),
                    1f - RemoteStatus.memoryFree(getContext()));
        }
        for (FleetBase.Phone p : phones) {
            FleetTile t = tiles.get(p.id);
            if (t == null) continue;
            if (t.picture != null) t.picture.setImageBitmap(p.picture);
            t.show(p.films, doing(p), "filming".equals(p.state) ? Studio.LIVE : Studio.INK_DIM, !p.here());
            t.films.setEnabled(!filming);
            t.showLenses(p.lenses, p.lens, "ready".equals(p.state));
            t.showLevels(p.here() ? p.battery / 100f : 0, p.here() ? p.storage : 0, p.here() ? p.memory : 0);
        }
        int ready = base.ready();
        record.setRecording(filming);
        record.setEnabled(filming || ready > 0);
        record.setAlpha(filming || ready > 0 ? 1f : 0.4f);
        String line = (filming ? clock(System.currentTimeMillis() - base.filmingSince()) : ready == 0 ? text(R.string.fleet_none_ticked)
                : getResources().getQuantityString(R.plurals.fleet_films_on, ready, ready));
        if (!line.contentEquals(note.getText())) note.setText(line);
        List<String> left = base.stillAway();
        away.setVisibility(left.isEmpty() ? GONE : VISIBLE);
        String who = left.isEmpty() ? "" : getContext().getString(R.string.fleet_away_note, String.join(", ", left));
        if (!who.contentEquals(away.getText())) away.setText(who);
        studio.setVisibility(!filming && base.anglesForStudio() != null ? VISIBLE : GONE);
    }

    private String doing(FleetBase.Phone p) {
        if (p.forgotten) return text(R.string.fleet_state_forgotten);
        if (!p.here()) return text(R.string.fleet_state_away);
        if ("filming".equals(p.state)) return text(R.string.fleet_state_filming);
        if ("camera".equals(p.cannot)) return text(R.string.fleet_state_camera);
        if ("dual".equals(p.cannot)) return text(R.string.fleet_state_dual);
        if (base.missed(p)) return text(R.string.fleet_state_missed);
        if ("finishing".equals(p.state)) return text(R.string.fleet_state_finishing);
        if (p.arriving >= 100) return text(R.string.fleet_state_home);
        if (p.arriving >= 0) return getContext().getString(R.string.fleet_state_arriving, p.arriving);
        return "";
    }

    private void rebuild(List<FleetBase.Phone> phones) {
        letGo();
        grid.removeAllViews();
        tiles.clear();
        if (phones.isEmpty()) return;
        FleetTile me = new FleetTile(getContext(), text(R.string.fleet_this_phone), new View(getContext()));
        me.onFilms(base::setIFilm);
        me.lenses.setOnPick(this::myLens);
        tiles.put("", me);
        List<View> all = new ArrayList<>();
        all.add(me);
        for (FleetBase.Phone p : phones) {
            FleetTile t = new FleetTile(getContext(), p.name, null);
            t.onFilms(on -> base.setFilms(p, on));
            t.lenses.setOnPick(id -> base.pickLens(p, id));
            TextView gone = SheetKit.iconButton(getContext(), "close", Studio.INK,
                    getContext().getString(R.string.fleet_remove, p.name));
            gone.setOnClickListener(v -> askRemove(p));
            t.frame.addView(gone, new android.widget.FrameLayout.LayoutParams(dp(44), dp(44), Gravity.TOP | Gravity.END));
            tiles.put(p.id, t);
            all.add(t);
        }
        // Two to a row upright; all in one row where there is width for it.
        int row = getResources().getConfiguration().screenWidthDp >= 600 ? Math.min(4, Math.max(2, all.size())) : 2;
        for (int i = 0; i < all.size(); i += row) {
            LinearLayout line = new LinearLayout(getContext());
            for (int j = i; j < i + row; j++) {
                LayoutParams lp = new LayoutParams(0, -2, 1f);
                if (j > i) lp.setMarginStart(dp(8));
                line.addView(j < all.size() ? all.get(j) : new View(getContext()), lp);
            }
            LayoutParams ll = new LayoutParams(-1, -2);
            ll.topMargin = dp(10);
            grid.addView(line, ll);
        }
    }

    // ---- taps ----

    private void onRecord() {
        if (base.filming()) {
            base.stop();
        } else if (!base.start()) {
            JoyToast.makeText(getContext(), R.string.fleet_none_ticked, JoyToast.LENGTH_SHORT).show();
        }
    }

    private void myLens(@NonNull String id) {
        int i = LensRule.indexOf(myLenses, id);
        if (i < 0) return;
        boolean take = mine != null && mine.filming();
        if (take && !Lenses.switchableDuringTake(Lenses.current(getContext(), myLenses), myLenses.get(i))) return;
        if (Lenses.switchTo(getContext(), myLenses.get(i), mine != null && mine.previewOn(), take) && mine != null) mine.restartPicture();
        onFleetChanged();
    }

    private void askRemove(FleetBase.Phone p) {
        StudioDialog.danger(getContext()).kind(DialogKind.YES_NO)
                .setTitle(getContext().getString(R.string.fleet_remove_title, p.name))
                .setMessage(R.string.fleet_remove_note)
                .setPositiveButton(R.string.fleet_remove_yes, (d, w) -> base.remove(p))
                .setNegativeButton(R.string.fleet_cancel, null)
                .show();
    }

    private void toStudio() {
        ArrayList<String> angles = base.anglesForStudio();
        if (angles == null) return;
        Context c = getContext();
        studio.setEnabled(false);
        studio.setText(R.string.angle_lining_up);
        AnglesReady.prepare(c, angles, (ready, byEye) -> {
            studio.setEnabled(true);
            studio.setText(R.string.fleet_studio);
            if (!isAttachedToWindow() || !isShown()) return;     // they went elsewhere: the button is still there
            if (ready == null) {
                JoyToast.error(c, R.string.angle_cannot, JoyToast.LENGTH_LONG).show();
                return;
            }
            if (!byEye.isEmpty()) {
                JoyToast.warn(c, c.getString(R.string.angle_by_clock, android.text.TextUtils.join(", ", byEye)), JoyToast.LENGTH_LONG).show();
            }
            c.startActivity(new Intent(c, FaditorEditorActivity.class).putExtra(FaditorEditorActivity.EXTRA_START_ANGLES, ready));
        });
    }

    @Override
    public void onCameraChanged() {
        base.onMineChanged();
    }

    @Override
    public void onTakeWritten() {
        base.onMineWritten();
    }

    // ---- small helpers ----

    private static String clock(long ms) {
        long s = Math.max(0, ms / 1000);
        return s >= 3600 ? String.format(java.util.Locale.US, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60)
                : String.format(java.util.Locale.US, "%d:%02d", s / 60, s % 60);
    }

    private String text(int res) {
        return getContext().getString(res);
    }

    private TextView words(float sp, int colour) {
        TextView t = new TextView(getContext());
        t.setTextSize(sp);
        t.setTextColor(colour);
        t.setGravity(Gravity.CENTER);
        return t;
    }

    private LayoutParams below(int topDp) {
        LayoutParams lp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(topDp);
        return lp;
    }

    private int dp(float v) {
        return SheetKit.dp(getContext(), v);
    }
}
