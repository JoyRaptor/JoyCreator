package com.fadcam.fadrec.ui.annotation;

import com.fadcam.fadrec.ui.annotation.objects.AnnotationObject;

import org.json.JSONException;
import org.json.JSONObject;

/** One step for a thing on the page that was moved, sized, turned or deleted: how it was, and how it is now. */
public class ChangeObjectCommand implements DrawingCommand {
    static final String COMMAND_TYPE = "CHANGE_OBJECT";

    /** Where a thing is, how big, how turned, and whether it is there at all. */
    public static final class At {
        private final float x, y, scale, rotation;
        private final boolean deleted;

        private At(float x, float y, float scale, float rotation, boolean deleted) {
            this.x = x;
            this.y = y;
            this.scale = scale;
            this.rotation = rotation;
            this.deleted = deleted;
        }

        public static At of(AnnotationObject o) {
            return new At(o.getX(), o.getY(), o.getScale(), o.getRotation(), o.isDeleted());
        }

        private void put(AnnotationObject o) {
            o.translate(x - o.getX(), y - o.getY());        // not setX: a shape's outline moves only with translate
            o.setScale(scale);
            o.setRotation(rotation);
            o.setDeleted(deleted);
        }

        private JSONObject toJSON() throws JSONException {
            return new JSONObject().put("x", x).put("y", y).put("scale", scale).put("rotation", rotation).put("deleted", deleted);
        }

        private static At fromJSON(JSONObject j) throws JSONException {
            return new At((float) j.getDouble("x"), (float) j.getDouble("y"), (float) j.getDouble("scale"),
                    (float) j.getDouble("rotation"), j.getBoolean("deleted"));
        }
    }

    private final AnnotationObject object;
    private final At before, after;

    private ChangeObjectCommand(AnnotationObject object, At before, At after) {
        this.object = object;
        this.before = before;
        this.after = after;
    }

    /** A finger is never quite still: a thing that shifted less than this (pixels) was tapped, not moved. */
    private static final float STILL = 3f;

    /** Puts the change on the page's undo list, unless nothing changed (then it is put back exactly). */
    public static void note(AnnotationPage page, AnnotationObject object, At before) {
        At now = At.of(object);
        boolean onlyMoved = now.scale == before.scale && now.rotation == before.rotation && now.deleted == before.deleted;
        if (onlyMoved && Math.hypot(now.x - before.x, now.y - before.y) < STILL) before.put(object);
        else page.executeCommand(new ChangeObjectCommand(object, before, now));
    }

    @Override public void execute() { after.put(object); }

    @Override public void undo() { before.put(object); }

    @Override public String getDescription() { return "Change " + object.getClass().getSimpleName(); }

    @Override public String getCommandType() { return COMMAND_TYPE; }

    @Override
    public JSONObject toJSON() throws JSONException {
        return new JSONObject().put("type", COMMAND_TYPE).put("objectId", object.getId())
                .put("before", before.toJSON()).put("after", after.toJSON());
    }

    static ChangeObjectCommand fromJSON(AnnotationPage page, JSONObject json) throws JSONException {
        String id = json.getString("objectId");
        for (AnnotationLayer l : page.getLayers()) {
            for (AnnotationObject o : l.getObjects()) {
                if (o.getId().equals(id)) {
                    return new ChangeObjectCommand(o, At.fromJSON(json.getJSONObject("before")), At.fromJSON(json.getJSONObject("after")));
                }
            }
        }
        throw new JSONException("Object with id " + id + " not found on the page");
    }
}
