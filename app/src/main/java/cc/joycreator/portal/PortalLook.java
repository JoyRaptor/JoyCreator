package cc.joycreator.portal;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ComposeShader;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.res.ResourcesCompat;

import com.fadcam.R;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * The look he made in the mixer, for the native screens: the live screens, the omnibar, typing. The page sends all of it whenever
 * it changes ("app_look"), and every native key, button and touch light draws from here, with the drawing of portal/ui/kit.js.
 * So there is one look in the whole of Joy Portal. A new shape or finish in kit.js belongs here too.
 */
final class PortalLook {
    private static final String KEPT = "portal_omnibar", LOOK = "look";
    /** Before the page has said anything: the look the app comes with (portal/ui/default-look.json), as its room has it. */
    private static final String FIRST = "{\"touch\":\"circuit\",\"letgo\":\"fade\",\"shape\":\"pill\",\"flip\":\"off\",\"finish\":\"double\","
            + "\"small\":\"wide\",\"pad\":\"outline\",\"padr\":1,\"behind\":\"#000000\",\"colors\":[\"#ff4f9a\",\"#b14dff\",\"#38c8ff\"],\"strength\":0.3,\"reach\":0.37,"
            + "\"speed\":0,\"edge\":0.68,\"glow\":0.59,\"under\":0,\"round\":0.35,\"wall\":0.22}";
    private static volatile PortalLook now;

    final String touch, letgo, shape, finish, small, pad, title;
    final boolean flip;
    final int behind;
    final int[] colors;
    final float strength, reach, speed, edge, glow, under, round, wall, wallColor, padRound, horizon, fog, sun, circuit, floor, stars;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    /** What he made different on one part alone: "pad", "row" (the keys), "enter". */
    private final java.util.Map<String, PortalLook> parts = new java.util.HashMap<>();

    private PortalLook(JSONObject o) {
        touch = o.optString("touch", "circuit");
        letgo = o.optString("letgo", "fade");
        shape = o.optString("shape", "squircle");
        flip = "on".equals(o.optString("flip"));
        finish = o.optString("finish", "double");
        small = o.optString("small", "plex");
        pad = o.optString("pad", "outline");
        title = o.optString("title", "black");
        behind = color(o.optString("behind"), 0xFF000000);
        JSONArray c = o.optJSONArray("colors");
        int[] first = {PortalSkin.PINK, PortalSkin.VIOLET, PortalSkin.BLUE};
        colors = new int[3];
        for (int i = 0; i < 3; i++) colors[i] = c == null ? first[i] : color(c.optString(i), first[i]);
        strength = level(o, "strength", .3f);
        reach = level(o, "reach", .37f);
        speed = level(o, "speed", 0);
        edge = level(o, "edge", .68f);
        glow = level(o, "glow", .59f);
        under = level(o, "under", 0);
        round = level(o, "round", .35f);
        wall = level(o, "wall", .22f);
        wallColor = level(o, "wallc", 1);
        padRound = level(o, "padr", .35f);
        horizon = level(o, "horizon", 0);
        fog = level(o, "fog", 0);
        sun = level(o, "sun", 0);
        circuit = level(o, "circuit", 0);
        floor = level(o, "floor", 0);
        stars = level(o, "stars", 0);
        paint.setStrokeJoin(Paint.Join.ROUND);
        JSONObject own = o.optJSONObject("parts");
        if (own == null) return;
        for (String name : new String[]{"pad", "row", "enter"}) {
            JSONObject part = own.optJSONObject(name);
            if (part == null) continue;
            part.remove("parts");
            parts.put(name, new PortalLook(part));
        }
    }

    /** The look of one part: its own where he gave it one, or else this. */
    PortalLook part(String name) {
        PortalLook own = parts.get(name);
        return own == null ? this : own;
    }

    static PortalLook of(Context c) {
        PortalLook l = now;
        if (l != null) return l;
        try {
            l = read(c.getSharedPreferences(KEPT, Context.MODE_PRIVATE).getString(LOOK, FIRST));
        } catch (JSONException e) {
            l = new PortalLook(new JSONObject());
        }
        now = l;
        return l;
    }

    /** The same once more, for another thread: each draws with its own brush. */
    static PortalLook again(Context c) {
        try {
            return read(c.getSharedPreferences(KEPT, Context.MODE_PRIVATE).getString(LOOK, FIRST));
        } catch (JSONException e) {
            return new PortalLook(new JSONObject());
        }
    }

    static PortalLook read(String said) throws JSONException {
        return new PortalLook(new JSONObject(said));
    }

    /** What the page says he made. */
    static void keep(Context c, JSONObject said) {
        SharedPreferences p = c.getSharedPreferences(KEPT, Context.MODE_PRIVATE);
        SharedPreferences.Editor to = p.edit().remove("touch");
        JSONObject newer = owed(c);
        if (newer != null) {
            boolean knows = true;
            for (String name : LEVELS) {
                double his = newer.optDouble(name, said.optDouble(name, 1));
                knows &= Math.abs(said.optDouble(name, 1) - his) < .006;
                put(said, name, his);               // the page was asleep while he set it on the live screen
            }
            if (knows) to.remove(OWED);
        }
        to.putString(LOOK, said.toString()).apply();
        now = new PortalLook(said);
    }

    /** What can be set outside the page: how bright the wall is, and how much colour it has. */
    private static final String[] LEVELS = {"wall", "wallc"};
    private static final String OWED = "look_owed";

    /** He slid one of these on the live screen. The page hears of it when it is there again ("look_levels"). */
    static void set(Context c, String name, float to) {
        of(c);
        SharedPreferences p = c.getSharedPreferences(KEPT, Context.MODE_PRIVATE);
        try {
            JSONObject look = new JSONObject(p.getString(LOOK, FIRST));
            put(look, name, to);
            JSONObject owed = new JSONObject();
            PortalLook l = new PortalLook(look);
            put(owed, "wall", l.wall);
            put(owed, "wallc", l.wallColor);
            p.edit().putString(LOOK, look.toString()).putString(OWED, owed.toString()).apply();
            now = l;
        } catch (JSONException e) {
            com.fadcam.FLog.w("Portal", "the look could not be read");
        }
    }

    /** What the page does not know yet, or null. */
    @Nullable static JSONObject owed(Context c) {
        String s = c.getSharedPreferences(KEPT, Context.MODE_PRIVATE).getString(OWED, null);
        try {
            return s == null ? null : new JSONObject(s);
        } catch (JSONException e) {
            return null;
        }
    }

    private static void put(JSONObject o, String name, double to) {
        try {
            o.put(name, Math.round(to * 1000) / 1000.0);
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    /** His first colour as letters: as light as it must be on a dark ground, as dark as it must be on a light one. */
    static int voice(boolean onLight) {
        int c = tones()[0] | 0xFF000000;
        for (int i = 0; i < 20; i++) {
            double l = androidx.core.graphics.ColorUtils.calculateLuminance(c);
            if (onLight ? l <= .16 : l >= .36) break;
            c = PortalInk.mix(c, onLight ? 0xFF000000 : 0xFFFFFFFF, .08f);
        }
        return c;
    }

    /** Keys whose sides run together towards top and bottom: words above and below the middle have less room there. */
    boolean narrows() {
        return shape.equals("pill") || shape.equals("hex");
    }

    private final android.util.LongSparseArray<Float> rooms = new android.util.LongSparseArray<>();

    /** How wide words may be in a key of this size at this height of it, clear of its innermost outline. All in dp. */
    float room(float w, float h, float middle, float tall) {
        long key = (long) (w * 4) << 40 | (long) (h * 4) << 28 | (long) (Math.max(0, middle) * 4) << 14 | (long) (tall * 4);
        Float known = rooms.get(key);
        if (known != null) return known;
        float in = finish.equals("double") ? 4.5f : 0, top = middle - tall / 2, foot = middle + tall / 2;
        float left = 0, right = w, half = w / 2;
        android.graphics.PathMeasure m = new android.graphics.PathMeasure(outline(in, in, w - 2 * in, h - 2 * in), true);
        float[] p = new float[2];
        for (int i = 0; i < 240; i++) {
            if (!m.getPosTan(m.getLength() * i / 240, p, null) || p[1] < top || p[1] > foot) continue;
            if (p[0] < half) left = Math.max(left, p[0]);
            else right = Math.min(right, p[0]);
        }
        float room = Math.max(8, 2 * Math.min(half - left, right - half) - 6);
        if (rooms.size() > 300) rooms.clear();
        rooms.put(key, room);
        return room;
    }

    /** A key that stands out by itself: its innermost outline in his colors, its middle as clear as every other's. */
    void rim(@NonNull Canvas c, float dp, RectF at, float a) {
        if (finish.equals("full")) return;
        float in = finish.equals("double") ? 4.5f : 0, x = at.left / dp + in, y = at.top / dp + in, w = at.width() / dp - 2 * in, h = at.height() / dp - 2 * in;
        if (w < 2 || h < 2) return;
        c.save();
        c.scale(dp, dp);
        lit(c, outline(x, y, w, h), new LinearGradient(x, y, x + w, y + h, colors, null, Shader.TileMode.CLAMP), Paint.Style.STROKE, 1.5f, a);
        c.restore();
    }

    /** His three colors, for what has no context at hand; the ones the app comes with before a screen has asked for the look. */
    static int[] tones() {
        PortalLook l = now;
        return l != null ? l.colors : new int[]{PortalSkin.PINK, PortalSkin.VIOLET, PortalSkin.BLUE};
    }

    /** The same the other way round: a level goes from the cool end to the warm one. */
    static int[] back() {
        int[] t = tones();
        return new int[]{t[2], t[1], t[0]};
    }

    /** Another look for the test pages; null when they close, and his own is read again. */
    static void tryOut(@Nullable JSONObject said) {
        now = said == null ? null : new PortalLook(said);
    }

    private static float level(JSONObject o, String name, float other) {
        double v = o.optDouble(name, other);
        return Double.isNaN(v) ? other : (float) Math.max(0, Math.min(1, v));
    }

    private static int color(String said, int other) {
        try {
            return said.matches("#[0-9a-fA-F]{6}") ? Color.parseColor(said) : other;
        } catch (IllegalArgumentException e) {
            return other;
        }
    }

    static float mix(float a, float b, float t) {
        return a + (b - a) * t;
    }

    static int byte_(float a) {
        return Math.round(255 * Math.max(0, Math.min(1, a)));
    }

    // ---------------------------------------------------------------- letters

    /** The small letters he chose, on this paint. Its sizes are to be taken times {@link #letters()}. */
    void letters(Context c, Paint p) {
        letters(c, p, "'wght' 500");
    }

    /** @param plain how wide and heavy they are where he left them as they come. */
    void letters(Context c, Paint p, String plain) {
        boolean archivo = !small.equals("plex") && !small.equals("mono");
        Typeface t = small.equals("mono") ? ResourcesCompat.getFont(c, R.font.plex_mono_medium)
                : archivo ? PortalSkin.archivo(c) : PortalSkin.plex(c);
        p.setTypeface(t != null ? t : Typeface.DEFAULT);
        if (small.equals("mono")) return;
        p.setFontVariationSettings(small.equals("wide") ? "'wdth' 125, 'wght' 500" : small.equals("narrow") ? "'wdth' 75, 'wght' 600"
                : small.equals("plex") ? "'wght' 500" : plain);
    }

    /** The letters of a title, as he chose them. A device's name keeps the device's own color. */
    void title(android.widget.TextView v, boolean named) {
        v.setTypeface(PortalSkin.archivo(v.getContext()));
        boolean tall = title.equals("tall");
        v.setFontVariationSettings(tall ? "'wdth' 62, 'wght' 800" : title.equals("quiet") ? "'wdth' 125, 'wght' 640"
                : title.equals("thin") ? "'wdth' 125, 'wght' 200" : named ? "'wdth' 120, 'wght' 700" : "'wdth' 125, 'wght' 900");
        if (tall) v.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, v.getTextSize() * 1.3f);
        v.getPaint().setTextSkewX(title.equals("lean") ? -.23f : 0);
        if (title.equals("outline")) {
            v.getPaint().setStyle(Paint.Style.STROKE);
            v.getPaint().setStrokeWidth(1.2f * v.getResources().getDisplayMetrics().density);
        }
        if (title.equals("sunset") && !named) {
            v.addOnLayoutChangeListener((x, l, t, r, b, ol, ot, or, ob) -> {
                float wide = v.getLayout() == null || v.getLayout().getLineCount() == 0 ? r - l : v.getLayout().getLineWidth(0);
                v.getPaint().setShader(new LinearGradient(0, 0, Math.max(1, wide), 0, colors, null, Shader.TileMode.CLAMP));
                v.invalidate();
            });
        }
    }

    float letters() {
        return small.equals("wide") ? .88f : small.equals("narrow") ? 1.12f : small.equals("mono") ? .92f : 1;
    }

    // ---------------------------------------------------------------- shapes, in dp

    /** The outline of a button. R is the Roundness slider: 0 sharp, .35 as designed, 1 as round as the shape allows. */
    Path outline(float x, float y, float w, float h) {
        Path p;
        float r, k;
        switch (shape) {
            case "soft":
                r = Math.min(14, h * .3f);
                p = poly(round, x, y, r, x + w, y, r, x + w, y + h, r, x, y + h, r);
                break;
            case "pill":
                r = Math.min(w, h) / 2 - .1f;
                p = poly(round, x, y, r, x + w, y, r, x + w, y + h, r, x, y + h, r);
                break;
            case "squircle":
                p = squircle(x, y, w, h);
                break;
            case "cut":
                k = Math.min(14, h * .28f);
                p = poly(round, x + k, y, 2, x + w, y, 3, x + w, y + h - k, 2, x + w - k, y + h, 2, x, y + h, 3, x, y + k, 2);
                break;
            case "leaf":
                r = Math.min(h * .48f, w * .48f);
                p = poly(round, x, y, r, x + w, y, 4, x + w, y + h, r, x, y + h, 4);
                break;
            case "hex":
                k = Math.min(h * .3f, w * .3f);
                p = poly(round, x + k, y, 4, x + w - k, y, 4, x + w, y + h / 2, 4, x + w - k, y + h, 4, x + k, y + h, 4, x, y + h / 2, 4);
                break;
            default:
                k = Math.min(h * .26f, w * .27f);
                r = Math.min(9, Math.min(h * .2f, w * .2f));
                p = poly(round, x + k, y, r, x + w, y, r, x + w - k, y + h, r, x, y + h, r);
        }
        if (flip && (shape.equals("slant") || shape.equals("cut") || shape.equals("leaf"))) {
            Matrix m = new Matrix();
            m.setScale(-1, 1, x + w / 2, 0);
            p.transform(m);
        }
        return p;
    }

    /** Corners with their own roundness each: x, y, r. */
    private static Path poly(float round, float... p) {
        Path out = new Path();
        int n = p.length / 3;
        for (int i = 0; i < n; i++) {
            int a = (i + n - 1) % n * 3, b = (i + 1) % n * 3, q = i * 3;
            float ux = p[a] - p[q], uy = p[a + 1] - p[q + 1], vx = p[b] - p[q], vy = p[b + 1] - p[q + 1];
            float l = Math.max(.001f, (float) Math.hypot(ux, uy)), k = Math.max(.001f, (float) Math.hypot(vx, vy));
            ux /= l; uy /= l; vx /= k; vy /= k;
            double wide = Math.acos(Math.max(-1, Math.min(1, ux * vx + uy * vy)));
            float r = p[q + 2], most = (float) (Math.min(l, k) / 2 * Math.tan(wide / 2));
            r = Math.min(most, round <= .35f ? r * round / .35f
                    : mix(r, Math.max(r, Math.min(most, 34)), (round - .35f) / .65f));
            float d = (float) (r / Math.tan(wide / 2)), hand = (float) (4 / 3.0 * Math.tan((Math.PI - wide) / 4) * r);
            float sx = p[q] + ux * d, sy = p[q + 1] + uy * d, ex = p[q] + vx * d, ey = p[q + 1] + vy * d;
            if (i == 0) out.moveTo(sx, sy);
            else out.lineTo(sx, sy);
            if (r > .01f) out.cubicTo(sx - ux * hand, sy - uy * hand, ex - vx * hand, ey - vy * hand, ex, ey);
        }
        out.close();
        return out;
    }

    private Path squircle(float x, float y, float w, float h) {
        Path out = new Path();
        float a = w / 2, b = h / 2, q = Math.min(a, b);
        float n = round <= .35f ? mix(18, 4, round / .35f) : mix(4, 2, (round - .35f) / .65f);
        for (int i = 0; i < 72; i++) {
            double t = i / 72.0 * 2 * Math.PI, u = Math.cos(t), v = Math.sin(t);
            float px = x + a + (float) (Math.signum(u) * (Math.pow(Math.abs(u), 2 / n) * q + a - q));
            float py = y + b + (float) (Math.signum(v) * (Math.pow(Math.abs(v), 2 / n) * q + b - q));
            if (i == 0) out.moveTo(px, py);
            else out.lineTo(px, py);
        }
        out.close();
        return out;
    }

    // ---------------------------------------------------------------- the background

    private static int see(int color, float a) {
        return color & 0xFFFFFF | byte_(a) << 24;
    }

    /** `backdrop` of kit.js, layer for layer, with the horizon where the room has it. w and h are in dp. */
    void backdrop(@NonNull Canvas c, float dp, float w, float h, @Nullable Bitmap lines) {
        if (wallColor < 1) {                        // less of his colours, down to grey lines on nearly black
            ColorMatrix less = new ColorMatrix();
            less.setSaturation(wallColor);
            Paint p = new Paint();
            p.setColorFilter(new ColorMatrixColorFilter(less));
            c.saveLayer(0, 0, w * dp, h * dp, p);
        } else {
            c.save();
        }
        c.drawColor(PortalInk.mix(0xFF020203, 0xFF040309, wallColor));
        c.save();
        c.scale(dp, dp);
        float y = h * .36f;
        int violet = colors[1];
        paint.setStyle(Paint.Style.FILL);
        if (horizon > 0) {
            shade(new LinearGradient(0, 0, 0, y, see(0xFF0A0A30, horizon * .7f), see(PortalInk.mix(violet, 0xFF12103E, .55f), horizon), Shader.TileMode.CLAMP), 1);
            c.drawRect(0, 0, w, y, paint);
            shade(new LinearGradient(0, y, 0, y + (h - y) * .6f, see(PortalInk.mix(violet, 0xFF0A0826, .76f), horizon), 0x00040309, Shader.TileMode.CLAMP), 1);
            c.drawRect(0, y, w, h, paint);
        }
        if (fog > 0) {
            float[][] all = {{.12f, .2f, .75f, 2, .5f}, {.95f, .34f, .7f, 1, .45f}, {.3f, .72f, .8f, 1, .4f}, {.9f, .95f, .75f, 0, .3f}};
            for (float[] f : all) {
                int color = PortalInk.mix(colors[(int) f[3]], 0xFF101050, .4f);
                int[] stops = new int[11];
                for (int i = 0; i < 11; i++) stops[i] = see(color, (float) Math.pow(Math.max(0, Math.cos(i / 10.0 * Math.PI / 2)), 2.2));
                float r = Math.max(w, h * .6f) * f[2];
                shade(new RadialGradient(w * f[0], h * f[1], r, stops, null, Shader.TileMode.CLAMP), f[4] * fog);
                c.drawCircle(w * f[0], h * f[1], r, paint);
            }
        }
        if (sun > 0) {
            float r = Math.min(w * .33f, y * .86f), x = w / 2;
            c.save();
            c.clipRect(0, 0, w, y);
            Path disc = new Path();
            disc.addCircle(x, y, r, Path.Direction.CW);
            c.clipPath(disc);
            shade(new LinearGradient(0, y - r, 0, y, new int[]{0xFFFFC45E, 0xFFFF5F84, 0xFFA02CF0}, new float[]{0, .4f, 1}, Shader.TileMode.CLAMP), sun);
            for (float j = y - r; j < y; ) {
                float u = (j - y + r) / r, b = u < .4f ? r * .42f : mix(11, 4, (u - .4f) / .6f);
                c.drawRect(x - r, j, x + r, j + b, paint);
                j += b + (u < .4f ? 2 : mix(2, 5, (u - .4f) / .6f));
            }
            c.restore();
        }
        if (horizon > 0 || sun > 0) {
            float a = Math.max(horizon, sun * .8f);
            Path l = new Path();
            l.moveTo(0, y);
            l.lineTo(w, y);
            Shader g = new LinearGradient(0, 0, w, 0, new int[]{colors[2], colors[0], colors[1]}, null, Shader.TileMode.CLAMP);
            lit(c, l, g, Paint.Style.STROKE, 1.4f, a * .6f);
            lit(c, l, g, Paint.Style.STROKE, 9, a * .14f);
        }
        if (floor > 0) {
            c.save();
            c.clipRect(0, y, w, h);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(1);
            paint.setShader(null);
            for (int i = 1; i < 16; i++) {
                float u = (float) Math.pow(i / 15.0, 2.3), j = y + u * (h - y) * 1.1f;
                paint.setColor(see(violet, floor * (.12f + .5f * u)));
                c.drawLine(0, j, w, j, paint);
            }
            shade(new LinearGradient(0, y, 0, h, see(violet, 0), see(violet, floor * .6f), Shader.TileMode.CLAMP), 1);
            for (int i = -14; i <= 14; i++) c.drawLine(w / 2 + i * 13, y, w / 2 + i * 108, h, paint);
            c.restore();
        }
        int[] over = {PortalInk.mix(colors[2], 0xFF8F8AB0, .35f), PortalInk.mix(colors[1], 0xFF8F8AB0, .35f), PortalInk.mix(colors[0], 0xFF8F8AB0, .35f)};
        for (int i = 0; i < 3; i++) over[i] = PortalInk.mix(0xFF9393A0, over[i], wallColor);
        Shader g = new LinearGradient(0, 0, w, h, over, null, Shader.TileMode.CLAMP);
        paint.setStyle(Paint.Style.FILL);
        if (wall > 0 && lines != null) {
            BitmapShader tile = new BitmapShader(lines, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT);
            Matrix size = new Matrix();                      // as large as on the pages, and in the same place
            size.setScale(430f / lines.getWidth(), 430f / lines.getHeight());
            size.postTranslate(-60, -40);
            tile.setLocalMatrix(size);
            paint.setFilterBitmap(true);
            shade(new ComposeShader(tile, g, PorterDuff.Mode.SRC_IN), wall * .55f);
            c.drawRect(0, 0, w, h, paint);
        }
        if (circuit > 0) PortalTouchLight.traces(c, paint, g, circuit * .7f, Math.round(w), Math.round(h));
        paint.setShader(null);
        if (stars > 0) {
            long[] seed = {5};
            paint.setStyle(Paint.Style.FILL);
            int[] of = {0xFFFFFFFF, colors[2], colors[0]};
            for (int i = 0; i < 70; i++) {
                float x = next(seed) * w, j = next(seed) * h, r = .5f + next(seed) * 1.1f;
                paint.setColor(see(of[i % 3], stars * (.25f + .6f * next(seed))));
                c.drawCircle(x, j, r, paint);
            }
            for (int i = 0; i < 6; i++) {
                float x = next(seed) * w, j = next(seed) * h, s = 2.6f + next(seed) * 3;
                PortalTouchLight.cube(c, paint, x, j, s, colors[i % 3], stars * .6f);
            }
        }
        c.restore();
        c.restore();
    }

    private static float next(long[] seed) {
        seed[0] = seed[0] * 16807 % 2147483647L;
        return seed[0] / 2147483647f;
    }

    private void shade(Shader g, float a) {
        paint.setColor(0xFF000000);
        paint.setShader(g);
        paint.setAlpha(byte_(a));
    }

    // ---------------------------------------------------------------- a button

    /**
     * One button in his shape and finish, on a canvas in px. {@code k}: how lit it is, by a finger or because it is on.
     *
     * @param ground how strong its dark body is at least: where it lies over a picture, it must be readable whatever he set.
     * @param face   a program's own two colors, top and bottom, or null.
     * @return whether its letters are dark on it.
     */
    boolean button(@NonNull Canvas c, float dp, RectF at, float k, float ground, @Nullable int[] face) {
        float x = at.left / dp, y = at.top / dp, w = at.width() / dp, h = at.height() / dp, e = .2f + edge;
        if (w < 2 || h < 2) return false;
        c.save();
        c.scale(dp, dp);
        Path p = outline(x, y, w, h);
        float body = Math.max(under, ground);
        if (body > .01f) fill(c, p, under >= ground ? behind : 0xFF080512, body);
        if (face != null) {
            paint.setShader(new LinearGradient(0, y, 0, y + h, face[0], face[1], Shader.TileMode.CLAMP));
            draw(c, p, Paint.Style.FILL, 0, 1);
        }
        LinearGradient g = new LinearGradient(x, y, x + w + .01f, y + h, colors, null, Shader.TileMode.CLAMP);
        boolean dark = false;
        switch (finish) {
            case "flat":
                fill(c, p, 0xFFFFFFFF, .085f);
                if (k > 0) lit(c, p, g, Paint.Style.FILL, 0, k);
                dark = k > .5f;
                break;
            case "glow":
                inner(c, p, g, .42f + .58f * k);
                if (k > 0) halo(c, p, g, k);
                break;
            case "edge":
                fill(c, p, 0xFFFFFFFF, .055f);
                c.save();
                c.clipRect(x - 4, y + h * .55f, x + w + 4, y + h + 4);
                lit(c, p, g, Paint.Style.STROKE, 2.4f, .9f * Math.min(1, e));
                c.restore();
                if (k > 0) lit(c, p, g, Paint.Style.FILL, 0, .3f * k);
                break;
            case "full":
                lit(c, p, g, Paint.Style.FILL, 0, .86f + .14f * k);
                if (k > 0) halo(c, p, g, k);
                dark = true;
                break;
            case "bare":
                if (k > 0) lit(c, p, g, Paint.Style.FILL, 0, .24f * k);
                break;
            case "double":
                line(c, p, 1.1f, .3f * e);
                Path in = outline(x + 4.5f, y + 4.5f, w - 9, h - 9);
                if (k > 0) {
                    lit(c, in, g, Paint.Style.FILL, 0, .28f * k);
                    lit(c, in, g, Paint.Style.STROKE, 1.1f, .5f + .5f * k);
                } else {
                    line(c, in, 1.1f, .5f * e);
                }
                break;
            default:
                line(c, p, 1.3f, .36f * e);
                if (k > 0) {
                    halo(c, p, g, k);
                    lit(c, p, g, Paint.Style.FILL, 0, .2f * k);
                    lit(c, p, g, Paint.Style.STROKE, 1.8f, k);
                }
        }
        c.restore();
        return dark;
    }

    /** The touchpad in the style he chose; {@code on}: how much a finger lies on it, at fx and fy. In px, as {@link #button}. */
    void pad(@NonNull Canvas c, float dp, RectF at, float on, float fx, float fy) {
        float x = at.left / dp, y = at.top / dp, w = at.width() / dp, h = at.height() / dp, e = .2f + edge, r = Math.min(14, h * .3f);
        if (w < 8 || h < 8) return;
        float px = on > 0 ? fx / dp : x + w / 2, py = on > 0 ? fy / dp : y + h / 2;
        c.save();
        c.scale(dp, dp);
        Path p = poly(padRound, x, y, r, x + w, y, r, x + w, y + h, r, x, y + h, r);
        Shader g = new LinearGradient(x, y, x + w, y + h, colors, null, Shader.TileMode.CLAMP);
        Shader near = new RadialGradient(px, py, Math.max(w, h) * .75f, new int[]{colors[0], colors[1] & 0xFFFFFF | 0xB2000000,
                colors[2] & 0xFFFFFF | 0x66000000, colors[2] & 0xFFFFFF}, new float[]{0, .34f, .68f, 1}, Shader.TileMode.CLAMP);
        paint.setStrokeCap(Paint.Cap.ROUND);
        switch (pad) {
            case "corners":
                float q = Math.min(26, h * .25f), o = Math.min(q - .1f, 13 * padRound / .35f);
                Path all = new Path();
                for (int i = 0; i < 4; i++) {
                    float a = i % 2 == 0 ? x : x + w, b = i < 2 ? y : y + h, sx = i % 2 == 0 ? 1 : -1, sy = i < 2 ? 1 : -1;
                    all.moveTo(a + sx * q, b);
                    all.lineTo(a + sx * o, b);
                    all.quadTo(a, b, a, b + sy * o);
                    all.lineTo(a, b + sy * q);
                }
                line(c, all, 2, .6f * e);
                if (on > 0) lit(c, all, g, Paint.Style.STROKE, 2, on);
                break;
            case "sheet":
                fill(c, p, 0xFFFFFFFF, .06f);
                if (on > 0) lit(c, p, near, Paint.Style.FILL, 0, .22f * on);
                break;
            case "glow":
                inner(c, p, g, .5f + .5f * on);
                break;
            case "dots":
                c.save();
                c.clipPath(p);
                paint.setStyle(Paint.Style.FILL);
                for (float i = x + 13; i < x + w - 6; i += 17) {
                    for (float j = y + 13; j < y + h - 6; j += 17) {
                        double d = Math.hypot(i - px, j - py) / 70;
                        float k = on * (float) Math.exp(-d * d);
                        paint.setColor(k > .05f ? colors[k > .5f ? 0 : 1] : 0xFFD6D1FF);
                        paint.setAlpha(byte_(k > .05f ? .3f + k : .34f * e));
                        c.drawCircle(i, j, 1.1f + k * 1.4f, paint);
                    }
                }
                c.restore();
                break;
            case "horizon":
                paint.setShader(new LinearGradient(0, y, 0, y + h * .8f, colors[1], colors[1] & 0xFFFFFF, Shader.TileMode.CLAMP));
                paint.setStyle(Paint.Style.FILL);
                paint.setAlpha(byte_(.2f + .1f * on));
                c.drawRect(x, y, x + w, y + h, paint);
                Path top = new Path();
                top.moveTo(x, y);
                top.lineTo(x + w, y);
                halo(c, top, g, 1);
                lit(c, top, g, Paint.Style.STROKE, 2, .95f);
                break;
            case "open":
                Path cross = new Path();
                cross.moveTo(x + w / 2 - 9, y + h / 2);
                cross.lineTo(x + w / 2 + 9, y + h / 2);
                cross.moveTo(x + w / 2, y + h / 2 - 9);
                cross.lineTo(x + w / 2, y + h / 2 + 9);
                line(c, cross, 1.3f, .4f * e * (1 - on));
                break;
            default:
                line(c, p, 1.3f, .38f * e);
                if (on > 0) lit(c, p, near, Paint.Style.STROKE, 2, on);
        }
        paint.setStrokeCap(Paint.Cap.BUTT);
        c.restore();
    }

    /** All in his colors, whatever the finish: a key that is on, or the one that sends. */
    void full(@NonNull Canvas c, float dp, RectF at, float a) {
        float x = at.left / dp, y = at.top / dp, w = at.width() / dp, h = at.height() / dp;
        c.save();
        c.scale(dp, dp);
        lit(c, outline(x, y, w, h), new LinearGradient(x, y, x + w + .01f, y + h, colors, null, Shader.TileMode.CLAMP),
                Paint.Style.FILL, 0, a);
        c.restore();
    }

    private void inner(Canvas c, Path p, Shader g, float a) {
        float s = glow * 1.35f;
        c.save();
        lit(c, p, g, Paint.Style.FILL, 0, .2f * a);
        c.clipPath(p);
        lit(c, p, g, Paint.Style.STROKE, 34, .1f * a * s);
        lit(c, p, g, Paint.Style.STROKE, 20, .15f * a * s);
        lit(c, p, g, Paint.Style.STROKE, 10, .24f * a * s);
        c.restore();
        lit(c, p, g, Paint.Style.STROKE, 1.5f, (.35f + .65f * edge) * a);
    }

    void halo(Canvas c, Path p, Shader g, float a) {
        float s = glow * 1.4f;
        if (s * a < .02f) return;
        lit(c, p, g, Paint.Style.STROKE, 20, .045f * a * s);
        lit(c, p, g, Paint.Style.STROKE, 12, .07f * a * s);
        lit(c, p, g, Paint.Style.STROKE, 6, .11f * a * s);
    }

    private void line(Canvas c, Path p, float wide, float a) {
        paint.setShader(null);
        paint.setColor(0xFFD6D1FF);
        draw(c, p, Paint.Style.STROKE, wide, a);
    }

    private void fill(Canvas c, Path p, int color, float a) {
        paint.setShader(null);
        paint.setColor(color);
        draw(c, p, Paint.Style.FILL, 0, a);
    }

    private void lit(Canvas c, Path p, Shader g, Paint.Style how, float wide, float a) {
        paint.setShader(g);
        draw(c, p, how, wide, a);
    }

    private void draw(Canvas c, Path p, Paint.Style how, float wide, float a) {
        paint.setStyle(how);
        paint.setStrokeWidth(wide);
        paint.setAlpha(byte_(a));
        c.drawPath(p, paint);
        paint.setShader(null);
    }
}
