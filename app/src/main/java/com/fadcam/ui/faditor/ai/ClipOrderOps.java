package com.fadcam.ui.faditor.ai;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.List;

/**
 * The clip-order arithmetic behind Joybot's "move this clip" and "restructure this recording".
 * Plain Java, so {@code tools/jvm-harness/CutSpanTest} runs it through the real applier.
 */
public final class ClipOrderOps {

    private ClipOrderOps() {}

    /** {@code ids} with the one at {@code from} standing at index {@code to} of the finished list. */
    public static List<String> moved(List<String> ids, int from, int to) {
        List<String> out = new ArrayList<>(ids);
        String id = out.remove(from);
        out.add(Math.max(0, Math.min(to, out.size())), id);
        return out;
    }

    /**
     * What follows the splits of a narrative proposal: each dropped piece is deleted BY NAME, then
     * the rest are put in order. A reorder may not leave a clip out (REORDER_CLIPS refuses that,
     * so a half-written list can never lose footage), so the deletes have to be said out loud.
     *
     * @param pieces the split pieces' ids, in source order
     * @param keep   per piece: does it stay
     * @param rank   per piece: its place in the proposal (ties keep source order)
     */
    public static JsonArray dropAndOrder(List<String> before, List<String> pieces, boolean[] keep,
                                         int[] rank, List<String> after) {
        JsonArray ops = new JsonArray();
        List<Integer> kept = new ArrayList<>();
        for (int i = 0; i < pieces.size(); i++) {
            if (keep[i]) { kept.add(i); continue; }
            JsonObject del = new JsonObject();
            del.addProperty("type", "DELETE_CLIP");
            del.addProperty("clipId", pieces.get(i));
            ops.add(del);
        }
        kept.sort((a, b) -> Integer.compare(rank[a], rank[b]));
        JsonArray order = new JsonArray();
        for (String id : before) order.add(id);
        for (int i : kept) order.add(pieces.get(i));
        for (String id : after) order.add(id);
        JsonObject reorder = new JsonObject();
        reorder.addProperty("type", "REORDER_CLIPS");
        reorder.add("newOrder", order);
        ops.add(reorder);
        return ops;
    }
}
