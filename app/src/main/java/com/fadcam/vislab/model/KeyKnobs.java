package com.fadcam.vislab.model;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * A look's own key knobs for Studio (VISLAB_TODO S4): the three or four sliders that matter most in
 * THIS look, taken from its layers, so a person's own looks get them too. Each layer type lists its
 * knobs in order of importance; a look takes each layer's first, then each layer's second, until it
 * has {@link #MAX}. A knob that is hidden in this look, or sits at nothing, is not offered.
 *
 * <p>The Studio value is a strength (100% = the look as made, 0 to 200%) on that knob in every layer
 * of the type, so layers keep their differences and their music links. Brightness, Colour, Size and
 * Speed already have their own rows and are never listed here.</p>
 */
public final class KeyKnobs {

    public static final int MAX = 4;

    private KeyKnobs() {}

    /** One offered knob: {@code name} is "type.knob", {@code label} fits the drawer row. */
    public static final class Pick {
        @NonNull public final String name;
        @NonNull public final String label;
        /** The layer type's own name, for the hover label. */
        @NonNull public final String layer;

        Pick(@NonNull String name, @NonNull String label, @NonNull String layer) {
            this.name = name;
            this.label = label;
            this.layer = layer;
        }
    }

    private static final Map<String, String[][]> TABLE = new LinkedHashMap<>();

    private static void put(String type, String spec) {
        String[] each = spec.split(",");
        String[][] rows = new String[each.length][];
        for (int i = 0; i < each.length; i++) rows[i] = each[i].split(":");
        TABLE.put(type, rows);
    }

    static {
        put("spectrum", "height:Height,glow:Glow,gain:Boost,core:Core,fill:Width,arc:Arc");
        put("filaments", "height:Height,rim:Rim,sharp:Fine,depth:Depth,fill:Veil");
        put("lines", "amp:Swing,glow:Glow,thick:Line,gain:Boost,persp:Depth");
        put("shapes", "glow:Glow,radius:Radius,gain:Boost,wobble:Wobble,thick:Line,kickScale:Pump");
        put("particles", "rate:Flow,burst:Burst,spread:Spread,esize:Source,speedVar:Mix");
        put("points", "displace:Push,wobble:Wobble,zoom:Zoom,kickPump:Pump,dof:Blur");
        put("plexus", "linkDist:Reach,glow:Glow,kickPush:Kick,pulse:Pulse,nodeSize:Stars");
        put("nebula", "density:Density,warp:Swirl,swell:Swell,contrast:Punch,stars:Stars");
        put("clouds", "density:Density,warp:Swirl,swell:Swell,contrast:Punch,coreGlow:Core");
        put("aurora", "wavy:Folds,shimmer:Shimmer,tall:Tall,horizon:Horizon,stars:Stars");
        put("curtains", "wavy:Folds,shimmer:Shimmer,tall:Tall,horizon:Horizon,rays:Rays");
        put("mountains", "height:Height,rim:Rim,haze:Haze,peaks:Peaks,rough:Crags");
        put("borealis", "tall:Tall,rays:Rays,surge:Glow,folds:Folds,sheets:Sheets,shimmer:Shimmer");
        put("range", "height:Peaks,snow:Snow,haze:Haze,moon:Moon,forest:Forest,sound:Song");
        put("spruce", "density:Trees,tall:Tall,snow:Snow,nearest:Near");
        put("nightsky", "density:Stars,milky:Milky,twinkle:Twinkle,shoot:Shoot,notes:Notes");
        put("stars", "density:Stars,glow:Glow,shoot:Shoot,colour:Tint,depth:Depth");
        put("synthgrid", "lineGlow:Glow,flash:Flash,sunSize:Sun,mountains:Hills");
        put("neongrid", "lineGlow:Glow,flash:Flash,haze:Haze,fill:Floor");
        put("retrosun", "sunSize:Sun,glow:Glow,stripes:Stripes");
        put("neonridge", "height:Height,lineGlow:Glow,rough:Rough,valley:Valley");
        put("mesh", "warp:Warp,ripples:Ripples,react:Breathe,grain:Grain,soft:Soft");
        put("rays", "length:Reach,flash:Flare,sharp:Sharp,core:Core,count:Rays");
        put("liquid", "react:Swell,rim:Rim,irid:Oil,fill:Body,spread:Spread");
        put("voronoi", "edgeGlow:Glow,pulse:Pulse,wave:Wave,cellFill:Cells,scale:Scale");
        put("spectrogram", "contrast:Punch,tilt:Tilt,grid:Grid");
        put("floor", "swell:Swell,glow:Glow,ripple:Ripples,fade:Fade,gloss:Gloss,density:Weave");
        put("lasers", "sweep:Sweep,fan:Fan,haze:Haze,width:Beam,strobe:Strobe");
        put("raymarch", "glow:Glow,fog:Fog,react:Shape,zoom:Zoom,surface:Solid");
        put("pattern", "scale:Scale,glow:Glow,beat:Beat,fill:Fill,lineWidth:Line");
        put("lightning", "jitter:Jagged,branch:Branch,glow:Glow,reach:Reach");
        put("plasma", "complexity:Detail,react:Push,scale:Scale,contour:Lines");
        put("tunnel", "twist:Twist,flash:Flash,wobble:Wobble,fog:Fog");
        put("image", "pump:Pump,shake:Shake,halo:Halo,split:Split");
        put("video", "pump:Pump,shake:Shake,halo:Halo,split:Split");
        put("sprite", "pump:Pump,shake:Shake,halo:Halo,split:Split");
        put("words", "glow:Glow,pump:Pump,spread:Spread,banner:Banner,tilt:Tilt");
        put("slime", "deposit:Trail,contrast:Punch,scatter:Scatter,turn:Turn");
        put("rd", "emboss:Relief,bandFeed:Feed,iterations:Growth,kickSeed:Seeds");
    }

    @NonNull
    public static Set<String> tableTypes() {
        return TABLE.keySet();
    }

    /** The knobs of {@code type} in order of importance, each {id, label}; empty for an unknown type. */
    @NonNull
    public static String[][] table(@NonNull String type) {
        String[][] t = TABLE.get(type);
        return t != null ? t : new String[0][];
    }

    /** The key knobs of {@code look} (a look's JSON tree), most important first. */
    @NonNull
    public static List<Pick> of(@NonNull JsonObject look, @NonNull VisTypes types) {
        Map<String, List<Pick>> perType = new LinkedHashMap<>();
        VisScene scene = new VisScene(look.deepCopy());
        for (JsonElement e : scene.layers()) {
            if (!e.isJsonObject()) continue;
            JsonObject layer = e.getAsJsonObject();
            JsonElement on = layer.get("on");
            if (on != null && on.isJsonPrimitive() && !on.getAsBoolean()) continue;
            JsonElement id = layer.get("type");
            VisType type = types.type(id != null && id.isJsonPrimitive() ? id.getAsString() : null);
            if (type == null) continue;
            List<Pick> list = perType.get(type.id);
            if (list == null) perType.put(type.id, list = new ArrayList<>());
            JsonObject p = VisScene.knobsOf(layer);
            for (String[] row : table(type.id)) {
                int i = type.indexOf(row[0]);
                if (i < 0 || has(list, type.id + "." + row[0]) || !offered(type, type.knobs.get(i), p)) continue;
                list.add(new Pick(type.id + "." + row[0], row[1], type.label));
            }
        }
        List<Pick> out = new ArrayList<>();
        boolean more = true;
        for (int rank = 0; more && out.size() < MAX; rank++) {
            more = false;
            for (List<Pick> list : perType.values()) {
                if (rank >= list.size()) continue;
                more = true;
                Pick pick = list.get(rank);
                if (out.size() < MAX && !labelled(out, pick.label)) out.add(pick);
            }
        }
        return out;
    }

    private static boolean has(List<Pick> list, String name) {
        for (Pick p : list) if (p.name.equals(name)) return true;
        return false;
    }

    private static boolean labelled(List<Pick> list, String label) {
        for (Pick p : list) if (p.label.equals(label)) return true;
        return false;
    }

    /** Shown in this look and doing something: a strength on a knob at 0 with no music link would be a dead slider. */
    private static boolean offered(VisType type, VisKnob k, @Nullable JsonObject p) {
        if (k.showKnob != null) {
            int by = type.indexOf(k.showKnob);
            if (by >= 0 && !k.shownAt(Math.round(base(type.knobs.get(by), p)))) return false;
        }
        JsonElement e = p != null ? p.get(k.id) : null;
        if (e != null && e.isJsonObject() && e.getAsJsonObject().has("mod")) return true;
        return base(k, p) != 0f;
    }

    private static float base(VisKnob k, @Nullable JsonObject p) {
        JsonElement e = p != null ? p.get(k.id) : null;
        if (e != null && e.isJsonObject()) e = e.getAsJsonObject().get("v");
        if (e == null || !e.isJsonPrimitive()) return k.def;
        if (e.getAsJsonPrimitive().isBoolean()) return e.getAsBoolean() ? 1f : 0f;
        return e.getAsJsonPrimitive().isNumber() ? e.getAsFloat() : k.def;
    }

    /** The strengths in {@code values} ("type.knob" to x) as one per knob of {@code type}; null = nothing to change. */
    @Nullable
    public static float[] scales(@NonNull VisType type, @Nullable Map<String, Float> values) {
        if (values == null || values.isEmpty()) return null;
        float[] out = null;
        for (int i = 0; i < type.knobs.size(); i++) {
            Float v = values.get(type.id + "." + type.knobs.get(i).id);
            if (v == null || v == 1f) continue;
            if (out == null) {
                out = new float[type.knobs.size()];
                java.util.Arrays.fill(out, 1f);
            }
            out[i] = v;
        }
        return out;
    }
}
