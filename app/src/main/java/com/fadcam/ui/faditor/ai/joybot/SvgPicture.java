package com.fadcam.ui.faditor.ai.joybot;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.util.Xml;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.xmlpull.v1.XmlPullParser;

import java.io.StringReader;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import kotlin.Pair;

/**
 * BOT4-d: a picture the AI DESIGNS, with no paid picture model: it writes SVG (a logo, a badge, a geometric poster) and
 * this draws it. The common SVG a model writes is covered: rect (rounded), circle, ellipse, line, polyline, polygon, path
 * (JoyBrush's own path reader), simple text, groups; fill, stroke, stroke-width, opacity / fill-opacity / stroke-opacity,
 * style="...", transform (translate, scale, rotate, matrix), viewBox. A gradient fills with its first stop's colour;
 * anything else is skipped and NAMED in {@link Result#skipped}, never silently dropped.
 */
public final class SvgPicture {
    private SvgPicture() { }

    /** The longest side of the picture made, in pixels. */
    public static final int MAX_SIDE = 2048;

    public static final class Result {
        @NonNull public final Bitmap bitmap;
        @NonNull public final Set<String> skipped;
        public final int shapes;
        Result(@NonNull Bitmap bitmap, @NonNull Set<String> skipped, int shapes) { this.bitmap = bitmap; this.skipped = skipped; this.shapes = shapes; }
    }

    /** Thrown with a sentence the AI can act on. */
    public static final class Problem extends Exception {
        Problem(@NonNull String s) { super(s); }
    }

    /** Inherited drawing state. */
    private static final class Style {
        Integer fill = 0xFF000000;
        Integer stroke = null;
        float strokeWidth = 1f, opacity = 1f, fillOpacity = 1f, strokeOpacity = 1f;
        float fontSize = 16f;
        boolean bold;
        String anchor = "start";
        Matrix m = new Matrix();

        Style copy() {
            Style s = new Style();
            s.fill = fill; s.stroke = stroke; s.strokeWidth = strokeWidth; s.opacity = opacity;
            s.fillOpacity = fillOpacity; s.strokeOpacity = strokeOpacity; s.fontSize = fontSize; s.bold = bold;
            s.anchor = anchor; s.m = new Matrix(m);
            return s;
        }
    }

    @NonNull
    public static Result render(@NonNull String svg, int longestSide) throws Problem {
        String src = svg.trim();
        if (!src.contains("<svg")) throw new Problem("That isn't SVG: it needs an <svg ...> element with shapes inside.");
        Map<String, Integer> gradients = gradientColours(src);
        Set<String> skipped = new LinkedHashSet<>();
        int shapes = 0;
        try {
            XmlPullParser p = Xml.newPullParser();
            p.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false);
            p.setInput(new StringReader(src));
            Bitmap bmp = null;
            Canvas cv = null;
            ArrayDeque<Style> stack = new ArrayDeque<>();
            int skipDepth = 0;
            StringBuilder text = null;
            float tx = 0, ty = 0;
            Style textStyle = null;
            for (int ev = p.getEventType(); ev != XmlPullParser.END_DOCUMENT; ev = p.next()) {
                if (ev == XmlPullParser.START_TAG) {
                    String tag = local(p.getName());
                    if (skipDepth > 0) { skipDepth++; continue; }
                    Map<String, String> a = attrs(p);
                    if (tag.equals("svg") && bmp == null) {
                        float[] vb = viewBox(a);
                        float scale = Math.max(1, Math.min(MAX_SIDE, longestSide)) / Math.max(vb[2], vb[3]);
                        int w = Math.max(1, Math.round(vb[2] * scale)), h = Math.max(1, Math.round(vb[3] * scale));
                        bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
                        cv = new Canvas(bmp);
                        Style root = apply(new Style(), a, gradients, skipped);
                        root.m.preScale(scale, scale);
                        root.m.preTranslate(-vb[0], -vb[1]);
                        stack.push(root);
                        continue;
                    }
                    if (bmp == null) throw new Problem("The shapes must be inside <svg>.");
                    Style s = apply(stack.peek().copy(), a, gradients, skipped);
                    switch (tag) {
                        case "g": case "a": case "svg": stack.push(s); continue;
                        case "defs": case "linearGradient": case "radialGradient": case "title": case "desc": case "metadata":
                        case "style": case "clipPath": case "mask": case "filter": case "symbol": case "pattern":
                            if (!tag.equals("defs") && !tag.endsWith("Gradient") && !tag.equals("title") && !tag.equals("desc")
                                    && !tag.equals("metadata")) skipped.add("<" + tag + ">");
                            skipDepth = 1; continue;
                        case "text":
                            text = new StringBuilder();
                            tx = num(a.get("x"), 0); ty = num(a.get("y"), 0);
                            textStyle = s;
                            stack.push(s);
                            continue;
                        case "tspan":
                            stack.push(s);
                            continue;
                        default:
                            stack.push(s);
                            Path path = shape(tag, a, skipped);
                            if (path != null) { draw(cv, path, s); shapes++; }
                    }
                } else if (ev == XmlPullParser.END_TAG) {
                    if (skipDepth > 0) { skipDepth--; continue; }
                    String tag = local(p.getName());
                    if (tag.equals("text") && text != null && textStyle != null && cv != null) {
                        drawText(cv, text.toString().trim().replaceAll("\\s+", " "), tx, ty, textStyle);
                        shapes++;
                        text = null;
                    }
                    if (!stack.isEmpty() && !(tag.equals("svg") && stack.size() == 1)) stack.pop();
                } else if (ev == XmlPullParser.TEXT && text != null && skipDepth == 0) {
                    text.append(p.getText());
                }
            }
            if (bmp == null) throw new Problem("The SVG has no <svg> element.");
            if (shapes == 0) {
                bmp.recycle();
                throw new Problem("Nothing in that SVG could be drawn" + (skipped.isEmpty() ? "" : " (skipped: " + String.join(", ", skipped) + ")") + ".");
            }
            return new Result(bmp, skipped, shapes);
        } catch (Problem e) {
            throw e;
        } catch (Exception e) {
            throw new Problem("The SVG couldn't be read: " + (e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage()));
        }
    }

    // ── shapes ──────────────────────────────────────────────────────────────

    @Nullable
    private static Path shape(@NonNull String tag, @NonNull Map<String, String> a, @NonNull Set<String> skipped) throws Problem {
        Path path = new Path();
        switch (tag) {
            case "rect": {
                float x = num(a.get("x"), 0), y = num(a.get("y"), 0), w = num(a.get("width"), 0), h = num(a.get("height"), 0);
                if (w <= 0 || h <= 0) return null;
                float rx = num(a.get("rx"), num(a.get("ry"), 0)), ry = num(a.get("ry"), rx);
                path.addRoundRect(new RectF(x, y, x + w, y + h), rx, ry, Path.Direction.CW);
                return path;
            }
            case "circle": {
                float r = num(a.get("r"), 0);
                if (r <= 0) return null;
                path.addCircle(num(a.get("cx"), 0), num(a.get("cy"), 0), r, Path.Direction.CW);
                return path;
            }
            case "ellipse": {
                float cx = num(a.get("cx"), 0), cy = num(a.get("cy"), 0), rx = num(a.get("rx"), 0), ry = num(a.get("ry"), 0);
                if (rx <= 0 || ry <= 0) return null;
                path.addOval(new RectF(cx - rx, cy - ry, cx + rx, cy + ry), Path.Direction.CW);
                return path;
            }
            case "line":
                path.moveTo(num(a.get("x1"), 0), num(a.get("y1"), 0));
                path.lineTo(num(a.get("x2"), 0), num(a.get("y2"), 0));
                return path;
            case "polyline": case "polygon": {
                float[] n = numbers(a.get("points"));
                if (n.length < 4) return null;
                path.moveTo(n[0], n[1]);
                for (int i = 2; i + 1 < n.length; i += 2) path.lineTo(n[i], n[i + 1]);
                if (tag.equals("polygon")) path.close();
                return path;
            }
            case "path": {
                String d = a.get("d");
                if (d == null || d.trim().isEmpty()) return null;
                List<List<Pair<Float, Float>>> subs;
                try {
                    subs = cc.joycreator.joybrush.android.JoybotPaths.INSTANCE.svg(d);
                } catch (IllegalArgumentException e) {
                    throw new Problem("A path couldn't be read: " + e.getMessage());
                }
                for (List<Pair<Float, Float>> sub : subs) {
                    if (sub.isEmpty()) continue;
                    path.moveTo(sub.get(0).getFirst(), sub.get(0).getSecond());
                    for (int i = 1; i < sub.size(); i++) path.lineTo(sub.get(i).getFirst(), sub.get(i).getSecond());
                }
                return path;
            }
            default:
                skipped.add("<" + tag + ">");
                return null;
        }
    }

    private static void draw(@NonNull Canvas cv, @NonNull Path path, @NonNull Style s) {
        Path placed = new Path(path);
        placed.transform(s.m);
        if (s.fill != null) {
            Paint f = new Paint(Paint.ANTI_ALIAS_FLAG);
            f.setStyle(Paint.Style.FILL);
            f.setColor(withAlpha(s.fill, s.opacity * s.fillOpacity));
            cv.drawPath(placed, f);
        }
        if (s.stroke != null && s.strokeWidth > 0) {
            Paint st = new Paint(Paint.ANTI_ALIAS_FLAG);
            st.setStyle(Paint.Style.STROKE);
            st.setStrokeJoin(Paint.Join.ROUND);
            st.setStrokeCap(Paint.Cap.ROUND);
            st.setStrokeWidth(s.strokeWidth * scaleOf(s.m));
            st.setColor(withAlpha(s.stroke, s.opacity * s.strokeOpacity));
            cv.drawPath(placed, st);
        }
    }

    private static void drawText(@NonNull Canvas cv, @NonNull String words, float x, float y, @NonNull Style s) {
        if (words.isEmpty()) return;
        cv.save();
        cv.concat(s.m);
        Paint t = new Paint(Paint.ANTI_ALIAS_FLAG);
        t.setTextSize(s.fontSize);
        t.setTypeface(s.bold ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        t.setTextAlign(s.anchor.equals("middle") ? Paint.Align.CENTER : s.anchor.equals("end") ? Paint.Align.RIGHT : Paint.Align.LEFT);
        if (s.fill != null) {
            t.setColor(withAlpha(s.fill, s.opacity * s.fillOpacity));
            cv.drawText(words, x, y, t);
        }
        if (s.stroke != null && s.strokeWidth > 0) {
            t.setStyle(Paint.Style.STROKE);
            t.setStrokeWidth(s.strokeWidth);
            t.setColor(withAlpha(s.stroke, s.opacity * s.strokeOpacity));
            cv.drawText(words, x, y, t);
        }
        cv.restore();
    }

    // ── style ───────────────────────────────────────────────────────────────

    @NonNull
    private static Style apply(@NonNull Style s, @NonNull Map<String, String> a, @NonNull Map<String, Integer> grads,
                               @NonNull Set<String> skipped) {
        Map<String, String> all = new HashMap<>(a);
        String style = a.get("style");
        if (style != null) {
            for (String part : style.split(";")) {
                int c = part.indexOf(':');
                if (c > 0) all.put(part.substring(0, c).trim(), part.substring(c + 1).trim());
            }
        }
        if (all.containsKey("fill")) s.fill = colour(all.get("fill"), grads, skipped, s.fill);
        if (all.containsKey("stroke")) s.stroke = colour(all.get("stroke"), grads, skipped, s.stroke);
        if (all.containsKey("stroke-width")) s.strokeWidth = num(all.get("stroke-width"), s.strokeWidth);
        if (all.containsKey("opacity")) s.opacity *= clamp01(num(all.get("opacity"), 1));
        if (all.containsKey("fill-opacity")) s.fillOpacity = clamp01(num(all.get("fill-opacity"), 1));
        if (all.containsKey("stroke-opacity")) s.strokeOpacity = clamp01(num(all.get("stroke-opacity"), 1));
        if (all.containsKey("font-size")) s.fontSize = num(all.get("font-size"), s.fontSize);
        if (all.containsKey("font-weight")) { String w = all.get("font-weight"); s.bold = w.contains("bold") || num(w, 400) >= 600; }
        if (all.containsKey("text-anchor")) s.anchor = all.get("text-anchor").trim();
        if (a.containsKey("transform")) s.m.preConcat(transform(a.get("transform"), skipped));
        return s;
    }

    private static final Pattern URL = Pattern.compile("url\\(\\s*#([^)\\s]+)\\s*\\)");

    @Nullable
    private static Integer colour(@Nullable String v, @NonNull Map<String, Integer> grads, @NonNull Set<String> skipped,
                                  @Nullable Integer inherited) {
        if (v == null) return inherited;
        String c = v.trim().toLowerCase(Locale.US);
        if (c.isEmpty() || c.equals("inherit")) return inherited;
        if (c.equals("none") || c.equals("transparent")) return null;
        Matcher u = URL.matcher(c);
        if (u.find()) {
            Integer g = grads.get(u.group(1));
            skipped.add("gradients (filled with their first colour)");
            return g != null ? g : 0xFF808080;
        }
        if (c.startsWith("#")) {
            String h = c.substring(1);
            if (h.length() == 3 || h.length() == 4) {
                StringBuilder b = new StringBuilder();
                for (char ch : h.toCharArray()) b.append(ch).append(ch);
                h = b.toString();
            }
            try {
                if (h.length() == 6) return 0xFF000000 | Integer.parseInt(h, 16);
                if (h.length() == 8) {   // #RRGGBBAA
                    long l = Long.parseLong(h, 16);
                    return (int) (((l & 0xFF) << 24) | (l >> 8));
                }
            } catch (NumberFormatException ignored) { }
            return inherited;
        }
        if (c.startsWith("rgb")) {
            float[] n = numbers(c.replaceAll("[^0-9.,\\s%]", " "));
            if (n.length >= 3) {
                int alpha = n.length >= 4 ? Math.round(clamp01(n[3] > 1 ? n[3] / 100f : n[3]) * 255) : 255;
                return (alpha << 24) | (clamp255(n[0]) << 16) | (clamp255(n[1]) << 8) | clamp255(n[2]);
            }
            return inherited;
        }
        Integer named = NAMED.get(c);
        return named != null ? named : inherited;
    }

    private static final Map<String, Integer> NAMED = new HashMap<>();
    static {
        String[] n = {"black", "000000", "white", "FFFFFF", "red", "FF0000", "green", "008000", "blue", "0000FF", "yellow", "FFFF00",
                "orange", "FFA500", "purple", "800080", "pink", "FFC0CB", "gray", "808080", "grey", "808080", "brown", "A52A2A",
                "cyan", "00FFFF", "magenta", "FF00FF", "gold", "FFD700", "navy", "000080", "teal", "008080", "lime", "00FF00",
                "silver", "C0C0C0", "maroon", "800000", "olive", "808000", "coral", "FF7F50", "salmon", "FA8072", "crimson", "DC143C",
                "indigo", "4B0082", "violet", "EE82EE", "turquoise", "40E0D0", "skyblue", "87CEEB", "tomato", "FF6347",
                "darkgray", "A9A9A9", "lightgray", "D3D3D3", "beige", "F5F5DC", "ivory", "FFFFF0", "khaki", "F0E68C"};
        for (int i = 0; i + 1 < n.length; i += 2) NAMED.put(n[i], 0xFF000000 | Integer.parseInt(n[i + 1], 16));
    }

    /** Each gradient's first stop colour, by id (models write gradients often; a flat first colour beats grey). */
    @NonNull
    private static Map<String, Integer> gradientColours(@NonNull String src) {
        Map<String, Integer> out = new HashMap<>();
        Matcher g = Pattern.compile("<(?:linear|radial)Gradient[^>]*\\bid\\s*=\\s*[\"']([^\"']+)[\"'][^>]*>(.*?)</(?:linear|radial)Gradient>",
                Pattern.DOTALL).matcher(src);
        while (g.find()) {
            Matcher stop = Pattern.compile("stop-color\\s*[:=]\\s*[\"']?\\s*(#[0-9a-fA-F]{3,8}|[a-zA-Z]+|rgba?\\([^)]*\\))").matcher(g.group(2));
            if (stop.find()) {
                Integer c = colour(stop.group(1), new HashMap<>(), new LinkedHashSet<>(), null);
                if (c != null) out.put(g.group(1), c);
            }
        }
        return out;
    }

    @NonNull
    private static Matrix transform(@NonNull String t, @NonNull Set<String> skipped) {
        Matrix m = new Matrix();
        Matcher f = Pattern.compile("(\\w+)\\s*\\(([^)]*)\\)").matcher(t);
        while (f.find()) {
            float[] n = numbers(f.group(2));
            Matrix step = new Matrix();
            switch (f.group(1)) {
                case "translate": step.setTranslate(n.length > 0 ? n[0] : 0, n.length > 1 ? n[1] : 0); break;
                case "scale": step.setScale(n.length > 0 ? n[0] : 1, n.length > 1 ? n[1] : (n.length > 0 ? n[0] : 1)); break;
                case "rotate":
                    if (n.length >= 3) step.setRotate(n[0], n[1], n[2]); else if (n.length == 1) step.setRotate(n[0]);
                    break;
                case "matrix":
                    if (n.length == 6) step.setValues(new float[]{n[0], n[2], n[4], n[1], n[3], n[5], 0, 0, 1});
                    break;
                case "skewX": if (n.length > 0) step.setSkew((float) Math.tan(Math.toRadians(n[0])), 0); break;
                case "skewY": if (n.length > 0) step.setSkew(0, (float) Math.tan(Math.toRadians(n[0]))); break;
                default: skipped.add("transform " + f.group(1));
            }
            m.preConcat(step);
        }
        return m;
    }

    // ── small readers ───────────────────────────────────────────────────────

    @NonNull
    private static float[] viewBox(@NonNull Map<String, String> a) {
        float[] vb = numbers(a.get("viewBox"));
        if (vb.length == 4 && vb[2] > 0 && vb[3] > 0) return vb;
        float w = num(a.get("width"), 100), h = num(a.get("height"), 100);
        return new float[]{0, 0, w > 0 ? w : 100, h > 0 ? h : 100};
    }

    @NonNull
    private static Map<String, String> attrs(@NonNull XmlPullParser p) {
        Map<String, String> m = new HashMap<>();
        for (int i = 0; i < p.getAttributeCount(); i++) m.put(local(p.getAttributeName(i)), p.getAttributeValue(i));
        return m;
    }

    @NonNull
    private static String local(@NonNull String name) {
        int c = name.indexOf(':');
        return c >= 0 ? name.substring(c + 1) : name;
    }

    private static final Pattern NUM = Pattern.compile("-?(?:\\d+\\.?\\d*|\\.\\d+)(?:[eE][-+]?\\d+)?");

    @NonNull
    static float[] numbers(@Nullable String s) {
        if (s == null) return new float[0];
        List<Float> out = new ArrayList<>();
        Matcher m = NUM.matcher(s);
        while (m.find()) out.add(Float.parseFloat(m.group()));
        float[] f = new float[out.size()];
        for (int i = 0; i < f.length; i++) f[i] = out.get(i);
        return f;
    }

    static float num(@Nullable String s, float dflt) {
        if (s == null) return dflt;
        Matcher m = NUM.matcher(s);
        return m.find() ? Float.parseFloat(m.group()) : dflt;
    }

    private static float scaleOf(@NonNull Matrix m) {
        float[] v = new float[9];
        m.getValues(v);
        return (float) Math.sqrt(Math.abs(v[Matrix.MSCALE_X] * v[Matrix.MSCALE_Y] - v[Matrix.MSKEW_X] * v[Matrix.MSKEW_Y]));
    }

    private static int withAlpha(int argb, float alpha) {
        int a = Math.round(((argb >>> 24) & 0xFF) * clamp01(alpha));
        return (a << 24) | (argb & 0xFFFFFF);
    }

    private static float clamp01(float v) { return Math.max(0f, Math.min(1f, v)); }

    private static int clamp255(float v) { return Math.max(0, Math.min(255, Math.round(v))); }
}
