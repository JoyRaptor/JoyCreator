import com.fadcam.ui.faditor.effects.EffectStack;
import com.fadcam.ui.faditor.fx.FxStack;
import com.fadcam.ui.faditor.keyframe.KeyframeSet;
import com.fadcam.ui.faditor.model.AdjustmentLayer;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.CompositingSpec;
import com.fadcam.ui.faditor.model.MaskAnimator;

/** R-ST5 (filters, one look on other clips, saved looks, opacity) and R-ST6 (masks), as {@link RowsE2E} does it. */
final class LooksE2E {
    private LooksE2E() { }

    private static EffectStack filter(String p, String clip) { return EffectsE2E.clip(p, clip).getEffectStack(); }

    static void all() throws Exception {
        filters();
        opacity();
        masks();
    }

    private static void filters() throws Exception {
        String p = TroubleE2E.project();
        TroubleE2E.Told t = EffectsE2E.ask(p, "which filters are there?", "set_filter", "{}");
        EffectsE2E.check("the filters are read out", !t.changed() && EffectsE2E.answer(t).contains("Teal Orange"), EffectsE2E.answer(t));
        t = EffectsE2E.ask(p, "make the beach warm, not too much", "set_filter", "{\"clip\":\"c-beach\",\"name\":\"warm\",\"strength\":40}");
        EffectsE2E.did("a filter", t, filter(p, "c-beach").hasLut() && "warm".equals(filter(p, "c-beach").getLutId()) && Math.abs(filter(p, "c-beach").getLutIntensity() - 0.4f) < 0.001f
                && !filter(p, "c-city").hasLut(), "Undo Joybot's filter" + EffectsE2E.on(p, "c-beach"));
        t = EffectsE2E.ask(p, "teal and orange everywhere", "set_filter", "{\"clip\":\"all\",\"name\":\"Teal Orange\"}");
        EffectsE2E.did("a filter on all", t, "teal_orange".equals(filter(p, "c-beach").getLutId()) && "teal_orange".equals(filter(p, "c-city").getLutId()), "Undo Joybot's filter");
        p = filtered();
        t = EffectsE2E.ask(p, "half of that", "set_filter", "{\"clip\":\"c-beach\",\"strength\":50}");
        EffectsE2E.did("only its strength", t, "cool".equals(filter(p, "c-beach").getLutId()) && filter(p, "c-beach").getLutIntensity() == 0.5f, "Undo Joybot's filter change" + EffectsE2E.on(p, "c-beach"));
        t = EffectsE2E.ask(p, "take the filter off", "set_filter", "{\"clip\":\"c-beach\",\"name\":\"NONE\"}");
        EffectsE2E.did("a filter off", t, !filter(p, "c-beach").hasLut(), "Undo Joybot's removed filter" + EffectsE2E.from(p, "c-beach"));
        p = TroubleE2E.project();
        EffectsE2E.refused("a filter there isn't", EffectsE2E.ask(p, "sepia please", "set_filter", "{\"clip\":\"c-beach\",\"name\":\"sepia\"}"), "no filter called", "Desaturated");
        EffectsE2E.refused("a look from a plain clip", EffectsE2E.ask(p, "all like the beach", "copy_look", "{\"from\":\"c-beach\"}"), "no filter and no effects");

        p = filtered();
        EffectsE2E.person(p, x -> {
            FxStack s = x.getTimeline().getClip(0).getOrCreateFx();
            s.add("gaussian_blur");
            s.keys = new KeyframeSet();
            s.keys.getOrCreate("k").put(1000, 1f, com.fadcam.ui.faditor.keyframe.Easing.LINEAR);
            x.getTimeline().getClip(1).getOrCreateFx().add("invert");
        });
        t = EffectsE2E.ask(p, "make them all look like the beach", "copy_look", "{\"from\":\"c-beach\"}");
        FxStack s = EffectsE2E.clip(p, "c-city").getFx();
        EffectsE2E.did("one look on the others", t, "cool".equals(filter(p, "c-city").getLutId()) && s.size() == 1 && s.cards().get(0).effectId.equals("gaussian_blur")
                && s.keys.get("k").keyframes.get(0).timeMs == 1000 + EffectsE2E.tl(p).getClipStartMs(1), "Undo Joybot's copied look" + EffectsE2E.on(p, "c-city"));

        t = EffectsE2E.ask(p, "keep this look", "save_look", "{\"target\":\"c-beach\",\"name\":\"Dreamy\"}");
        EffectsE2E.check("a look is saved, the project stays", !t.changed() && com.fadcam.ui.faditor.fx.FxPresetStore.listNames(TroubleE2E.ctx).contains("Dreamy"), EffectsE2E.answer(t));
        EffectsE2E.refused("a name that is taken", EffectsE2E.ask(p, "keep this look", "save_look", "{\"target\":\"c-beach\",\"name\":\"dreamy\"}"), "already", "replace=true");
        t = EffectsE2E.ask(p, "put it on the city", "apply_look", "{\"name\":\"Dreamy\",\"target\":\"c-city\"}");
        EffectsE2E.check("and it can be put on", t.changed() && EffectsE2E.clip(p, "c-city").getFx().cards().get(0).effectId.equals("gaussian_blur"), EffectsE2E.answer(t));
    }

    private static String filtered() throws Exception {
        String p = TroubleE2E.project();
        EffectsE2E.person(p, x -> {
            EffectStack s = x.getTimeline().getClip(0).getEffectStack();
            s.setLutId("cool");
            s.setLutEnabled(true);
        });
        return p;
    }

    private static void opacity() throws Exception {
        String p = TroubleE2E.project();
        TroubleE2E.Told t = EffectsE2E.ask(p, "the city half dark", "set_clip_opacity", "{\"clip\":\"c-city\",\"opacity\":50}");
        EffectsE2E.did("a clip half solid", t, EffectsE2E.clip(p, "c-city").opacityAtClipMs(0) == 0.5f && EffectsE2E.clip(p, "c-city").opacityAtClipMs(9000) == 0.5f, "Undo Joybot's opacity change" + EffectsE2E.on(p, "c-city"));
        t = TroubleE2E.run(p, "the city comes out of black between 11 and 13 seconds", TroubleE2E.call("set_clip_opacity", "{\"clip\":\"c-city\",\"opacity\":0,\"at\":11000}"),
                TroubleE2E.call("set_clip_opacity", "{\"clip\":\"c-city\",\"opacity\":100,\"at\":13000}"), TroubleE2E.text("Done."), TroubleE2E.text("Done."));
        Clip c = EffectsE2E.clip(p, "c-city");
        long at = EffectsE2E.tl(p).getClipStartMs(1);   // 9.5 s: it fades in over the beach
        EffectsE2E.check("two keys: black, half way, solid", c.opacityAtClipMs(500) == 0f && Math.abs(c.opacityAtClipMs(12_000 - at) - 0.5f) < 0.01f && c.opacityAtClipMs(13_000 - at) == 1f, EffectsE2E.answer(t));
        EffectsE2E.check("two keys: one Undo", t.undone(), EffectsE2E.diff(t));
        EffectsE2E.person(p, x -> { x.getTimeline().getClip(1).addOrUpdateOpacityKeyframe(1000, 0f); x.getTimeline().getClip(1).addOrUpdateOpacityKeyframe(3000, 1f); });
        t = EffectsE2E.ask(p, "take the key at 10.5 off", "set_clip_opacity", "{\"clip\":\"c-city\",\"remove\":true,\"at\":10500}");
        EffectsE2E.did("one key off", t, EffectsE2E.clip(p, "c-city").getOpacityKeyframes().size() == 1, "Undo Joybot's opacity change" + EffectsE2E.on(p, "c-city"));
        t = EffectsE2E.ask(p, "solid again", "set_clip_opacity", "{\"clip\":\"c-city\",\"opacity\":100}");
        EffectsE2E.did("solid again", t, !EffectsE2E.clip(p, "c-city").hasOpacityKeyframes(), "Undo Joybot's opacity change" + EffectsE2E.on(p, "c-city"));
        EffectsE2E.refused("a key outside the clip", EffectsE2E.ask(p, "dark at 2 seconds", "set_clip_opacity", "{\"clip\":\"c-city\",\"opacity\":0,\"at\":2000}"), "has to be in there");
    }

    /** With an adjustment layer called "Glow" from 2 to 8 seconds. */
    private static String layered(boolean masked) throws Exception {
        String p = TroubleE2E.project();
        EffectsE2E.person(p, x -> {
            AdjustmentLayer l = new AdjustmentLayer();
            l.setName("Glow");
            l.setStartMs(2000);
            l.setDurationMs(6000);
            if (masked) {
                CompositingSpec s = new CompositingSpec();
                s.addShape();
                s.addShape().cx = 0.8f;
                l.setCompositing(s);
            }
            x.getTimeline().addAdjustmentLayer(l);
        });
        return p;
    }

    private static CompositingSpec mask(String p) { return EffectsE2E.tl(p).getAdjustmentLayers().get(0).getCompositing(); }

    private static void masks() throws Exception {
        String p = layered(false);
        TroubleE2E.Told t = EffectsE2E.ask(p, "only in a circle top left", "set_mask", "{\"layer\":\"Glow\",\"shape\":\"CIRCLE\",\"x\":25,\"y\":20,\"size\":40,\"softness\":30}");
        CompositingSpec s = mask(p);
        CompositingSpec.MaskShape m = s.masks.get(0);
        float wide = 1080f / 1920;
        EffectsE2E.did("a circle, round on the screen", t, s.masks.size() == 1 && s.invertMasks && m.corner == 1f && m.cx == 0.25f && m.cy == 0.2f && Math.abs(m.w - 0.4f) < 0.001f
                && Math.abs(m.w * wide - m.h) < 0.001f && Math.abs(s.maskFeather - 0.3f) < 0.001f, "Undo Joybot's mask on “Glow”");
        p = layered(true);
        EffectsE2E.refused("which of two shapes", EffectsE2E.ask(p, "bigger", "set_mask", "{\"layer\":\"Glow\",\"width\":60}"), "2 shapes", "shapeNumber");
        t = EffectsE2E.ask(p, "the second one wider and cut out", "set_mask", "{\"layer\":\"Glow\",\"shapeNumber\":2,\"width\":60,\"mode\":\"SUBTRACT\"}");
        m = mask(p).masks.get(1);
        EffectsE2E.did("one of two shapes", t, Math.abs(m.w - 0.6f) < 0.001f && m.mode == CompositingSpec.MODE_SUBTRACT && !mask(p).invertMasks, "Undo Joybot's mask change on “Glow”");
        t = EffectsE2E.ask(p, "take the first one off", "remove_mask", "{\"layer\":\"Glow\",\"shapeNumber\":1}");
        EffectsE2E.did("one shape off", t, mask(p).masks.size() == 1 && mask(p).masks.get(0).cx == 0.8f, "Undo Joybot's mask change on “Glow”");
        t = EffectsE2E.ask(p, "no mask", "remove_mask", "{\"layer\":\"Glow\"}");
        EffectsE2E.did("the mask off", t, mask(p) == null || mask(p).masks.isEmpty(), "Undo Joybot's mask change on “Glow”");

        p = layered(false);
        t = TroubleE2E.run(p, "a box that goes from left to right", TroubleE2E.call("set_mask", "{\"layer\":\"Glow\",\"x\":20,\"at\":3000}"),
                TroubleE2E.call("set_mask", "{\"layer\":\"Glow\",\"x\":80,\"at\":5000}"), TroubleE2E.text("Done."), TroubleE2E.text("Done."));
        s = mask(p);
        EffectsE2E.check("a mask that moves", s.hasMaskKeys() && Math.abs(MaskAnimator.resolve(s, null, 3000, 1080, 1920).masks.get(0).cx - 0.2f) < 0.001f
                && Math.abs(MaskAnimator.resolve(s, null, 5000, 1080, 1920).masks.get(0).cx - 0.8f) < 0.001f, EffectsE2E.answer(t));
        EffectsE2E.check("a mask that moves: one Undo", t.undone(), EffectsE2E.diff(t));
        EffectsE2E.person(p, x -> {
            CompositingSpec c = new CompositingSpec();
            c.addShape();
            c.maskKeys = new KeyframeSet();
            c.maskKeys.getOrCreate(MaskAnimator.CX).put(3000, 0.2f, com.fadcam.ui.faditor.keyframe.Easing.LINEAR);
            x.getTimeline().getAdjustmentLayers().get(0).setCompositing(c);
        });
        EffectsE2E.refused("a number on a mask that moves", EffectsE2E.ask(p, "to the middle", "set_mask", "{\"layer\":\"Glow\",\"x\":50}"), "moves by keys", "onlyMovement");
        t = EffectsE2E.ask(p, "let it stand still", "remove_mask", "{\"layer\":\"Glow\",\"onlyMovement\":true}");
        EffectsE2E.did("its movement off", t, !mask(p).hasMaskKeys() && mask(p).masks.size() == 1, "Undo Joybot's mask change on “Glow”");
        EffectsE2E.refused("a mask that can't follow", EffectsE2E.ask(p, "move along", "set_mask", "{\"layer\":\"Glow\",\"follow\":true}"), "doesn't move");
        EffectsE2E.refused("a mask on a film clip", EffectsE2E.ask(p, "a circle on the beach", "set_mask", "{\"layer\":\"c-beach\",\"shape\":\"CIRCLE\"}"), "Glow");
    }
}
