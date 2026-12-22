package com.fadcam.joyfolder;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;

/** JF-MIR: a folder copy asks about each file once, however many pieces of it the project uses, and writes the same thing. */
public final class ProjectRefsTest {
    static int pass, fail;
    static void check(boolean ok, String what) { System.out.println((ok ? "PASS  " : "FAIL  ") + what); if (ok) pass++; else fail++; }

    static JsonObject project(int cuts) {
        JsonObject p = new JsonObject();
        p.addProperty("name", "Lecture");
        JsonArray clips = new JsonArray();
        for (int i = 0; i < cuts; i++) {
            JsonObject c = new JsonObject();
            c.addProperty("id", "c" + i);
            c.addProperty("sourceUri", "content://docs/Recordings%2Flecture.mp4");
            if (i % 10 == 0) c.addProperty("cleanSound", "project://audio_baked/voice.m4a");
            clips.add(c);
        }
        p.add("clips", clips);
        return p;
    }

    public static void main(String[] a) throws Exception {
        int[] asked = {0};
        ProjectRefs.Rewriter folder = v -> { asked[0]++; return v.startsWith("content://") ? "joy:Recordings/lecture.mp4" : "joy:voice.m4a"; };
        JsonObject each = project(120), once = project(120);
        ProjectRefs.rewrite(each, folder);
        int before = asked[0];
        asked[0] = 0;
        ProjectRefs.rewrite(once, ProjectRefs.once(folder));
        check(before == 132, "control: asked for every piece, a 120-cut project lists the folder 132 times (" + before + ")");
        check(asked[0] == 2, "asked once per file, it lists it twice (" + asked[0] + ")");
        check(each.equals(once) && once.toString().contains("joy:Recordings/lecture.mp4") && !once.toString().contains("content://"), "and writes exactly the same project");
        asked[0] = 0;
        ProjectRefs.rewrite(project(5), ProjectRefs.once(folder));
        check(asked[0] == 1 + 1, "the next save asks again: a file moved since is noticed (" + asked[0] + ")");
        boolean threw = false;
        ProjectRefs.Rewriter broken = ProjectRefs.once(v -> { throw new IOException("folder away"); });
        try { ProjectRefs.rewrite(project(3), broken); } catch (IOException e) { threw = true; }
        check(threw, "a folder out of reach is still an error, never a remembered answer");
        check(ProjectRefs.looksLikeReference("/storage/emulated/0/a.mp4") && !ProjectRefs.looksLikeReference("/hello") && !ProjectRefs.looksLikeReference("a title"),
                "words are not files");
        System.out.println("ProjectRefsTest: " + pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
