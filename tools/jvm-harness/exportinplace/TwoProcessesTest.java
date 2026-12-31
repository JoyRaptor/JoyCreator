package com.fadcam.joyfolder;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.BiConsumer;
import java.util.function.BiFunction;
import java.util.function.Consumer;

/**
 * LIB-indexrace (12-31): the app and its export are two processes over one Joy Creator folder. An export was told as failed though
 * the film was there, and the folder's own list was left as "index.json.joytmp" only, which the next opening deletes.
 *
 * <p>Each side here is the REAL JoyFolder loaded by a class loader of its own, so nothing static is shared, as between two
 * processes. Nothing is left to chance: a side stops after a named step of its own file work, the other side runs to its end
 * there, and the first goes on.</p>
 *
 * <p>The sides find the guest opening, the arrival notes and the log by name, so that the same test runs on the code before them:
 * there the export opens the folder as the app does and no notes are kept, which is what the app did.</p>
 */
public class TwoProcessesTest {
    static int pass, fail;

    static void check(String what, boolean ok, Object detail) {
        if (ok) { pass++; System.out.println("PASS  " + what); }
        else { fail++; System.out.println("FAIL  " + what + "   [" + detail + "]"); }
    }

    // ── one process ──────────────────────────────────────────────────────

    /** Runs inside its own class loader; spoken to through types of the JDK only. */
    public static final class Side implements BiFunction<String, Object[], Object> {
        private final File root, notes;
        private final boolean guest;
        private final BiConsumer<String, String> step;
        private final List<String> said = new ArrayList<>();
        private String deaf;
        private JoyFolder jf;

        public Side(File root, File notes, Boolean guest, BiConsumer<String, String> step) {
            this.root = root;
            this.notes = notes;
            this.guest = guest;
            this.step = step;
        }

        /** The folder, telling after every change it makes. */
        private final class Told implements JoyFs {
            final FileJoyFs in = new FileJoyFs(root);
            public List<Entry> list(String dir) throws IOException {
                if (dir.equals(deaf)) throw new IOException("no answer from " + dir);
                return in.list(dir);
            }
            public Entry stat(String rel) { return in.stat(rel); }
            public InputStream open(String rel) throws IOException { return in.open(rel); }
            public OutputStream create(String rel) throws IOException {
                OutputStream o = in.create(rel);
                return new java.io.FilterOutputStream(o) {
                    private boolean closed;
                    @Override public void write(byte[] b, int off, int len) throws IOException { o.write(b, off, len); }
                    @Override public void close() throws IOException {
                        if (closed) return;
                        closed = true;
                        o.close();
                        step.accept("closed", rel);
                    }
                };
            }
            public boolean rename(String rel, String name) {
                boolean ok = in.rename(rel, name);
                if (ok) step.accept("renamed", rel + " > " + name);
                return ok;
            }
            public boolean move(String rel, String dir) throws IOException {
                boolean ok = in.move(rel, dir);
                if (ok) step.accept("moved", rel + " > " + dir);
                return ok;
            }
            public void mkdirs(String dir) throws IOException { in.mkdirs(dir); }
            public boolean delete(String rel) {
                boolean ok = in.delete(rel);
                if (ok) step.accept("deleted", rel);
                return ok;
            }
        }

        private static Class<?> named(String name) {
            try { return Class.forName(name, true, Side.class.getClassLoader()); } catch (ClassNotFoundException e) { return null; }
        }

        private static Object call(Class<?> c, String method, Class<?>[] takes, Object... with) throws Exception {
            java.lang.reflect.Method m;
            try { m = c.getDeclaredMethod(method, takes); } catch (NoSuchMethodException before) { return null; }
            m.setAccessible(true);
            try { return m.invoke(null, with); }
            catch (java.lang.reflect.InvocationTargetException e) { throw (Exception) e.getCause(); }
        }

        private void open() throws Exception {
            call(JoyFolder.class, "setLog", new Class<?>[]{Consumer.class}, (Consumer<String>) said::add);
            Object as = guest ? call(JoyFolder.class, "openGuest", new Class<?>[]{JoyFs.class}, new Told()) : null;
            jf = as != null ? (JoyFolder) as : JoyFolder.open(new Told());
            Class<?> arrivals = named("com.fadcam.joyfolder.FolderArrivals");
            if (guest && arrivals != null) {
                JoyFolder.setPlacedListener((f, rel, size, modified, origin) -> {
                    try { call(arrivals, "note", new Class<?>[]{File.class, String.class, JoyFolder.class, String.class}, notes, "tree", f, rel); }
                    catch (Exception e) { throw new RuntimeException(e); }
                });
            }
        }

        @Override public Object apply(String what, Object[] a) {
            try {
                switch (what) {
                    case "open": open(); return null;
                    case "deaf": deaf = (String) a[0]; return null;
                    case "said": return String.join(" / ", said);
                    case "add": {   // a file the app makes; its list is saved by "save"
                        byte[] b = ((String) a[1]).getBytes(StandardCharsets.UTF_8);
                        return jf.addFile((String) a[0], (String) a[1], new java.io.ByteArrayInputStream(b), (String) a[2]);
                    }
                    case "role":
                        jf.roles.set(FolderRoles.Role.valueOf((String) a[0]), (String) a[1]);
                        jf.saveRoles();
                        return null;
                    case "hasRole": return jf.roles.get(FolderRoles.Role.valueOf((String) a[0]));
                    case "save": jf.saveIndex(); return null;
                    case "film": {   // DirectFolderOutput: written in place, moved, and the list saved as the app did
                        String w = jf.beginWrite((String) a[0], System.currentTimeMillis());
                        try (OutputStream o = new FileOutputStream(new File(root, w))) { o.write(FILM); }
                        String dir = jf.prepareDir(Placement.What.EXPORT, null, null, null);
                        String rel = jf.finishWrite(w, dir, (String) a[0], "export");
                        jf.saveIndex();
                        return rel;
                    }
                    case "copyFilm": {   // ExportManager.copyTempToJoyFolder: copied in, and the list saved as the app did
                        String dir = jf.prepareDir(Placement.What.EXPORT, null, null, null);
                        String rel = jf.addFile(dir, (String) a[0], new java.io.ByteArrayInputStream(FILM), "export");
                        jf.saveIndex();
                        return rel;
                    }
                    case "takeIn": {
                        Class<?> arrivals = named("com.fadcam.joyfolder.FolderArrivals");
                        if (arrivals != null) call(arrivals, "takeIn", new Class<?>[]{File.class, String.class, JoyFolder.class}, notes, "tree", jf);
                        return null;
                    }
                    case "half": return jf.clearHalfCopies((String) a[0], (Long) a[1]);
                    case "trash": return jf.trash((String) a[0], System.currentTimeMillis());
                    default: throw new IllegalArgumentException(what);
                }
            } catch (RuntimeException e) {
                throw e;
            } catch (Exception e) {
                throw new RuntimeException(e.toString(), e);
            }
        }
    }

    static final byte[] FILM = new byte[40_000];
    static { new java.util.Random(7).nextBytes(FILM); }

    // ── a folder and its two processes ───────────────────────────────────

    static final class World implements AutoCloseable {
        final File root, notes;
        final List<URLClassLoader> loaders = new ArrayList<>();
        /** What happens after the next step of either side; taken away before it runs. */
        BiConsumer<String, String> hook;
        final List<String> steps = new ArrayList<>();

        World() throws IOException {
            root = Files.createTempDirectory("twoprocesses").toFile();
            notes = Files.createTempDirectory("twoprocesses-app").toFile();
        }

        @SuppressWarnings("unchecked")
        BiFunction<String, Object[], Object> process(boolean guest) throws Exception {
            List<URL> cp = new ArrayList<>();
            for (String p : System.getProperty("java.class.path").split(File.pathSeparator)) cp.add(new File(p).toURI().toURL());
            URLClassLoader l = new URLClassLoader(cp.toArray(new URL[0]), ClassLoader.getSystemClassLoader().getParent());
            loaders.add(l);
            Class<?> c = l.loadClass("com.fadcam.joyfolder.TwoProcessesTest$Side");
            if (c == Side.class) throw new IllegalStateException("both sides are one process");
            BiConsumer<String, String> step = (what, which) -> {
                steps.add(what + " " + which);
                if (hook != null) hook.accept(what, which);
            };
            return (BiFunction<String, Object[], Object>) c.getConstructor(File.class, File.class, Boolean.class, BiConsumer.class)
                    .newInstance(root, notes, guest, step);
        }

        /** The next time {@code step} happens, {@code then} runs to its end before the side that made the step goes on. */
        void at(String step, Runnable then) {
            hook = (what, which) -> {
                if (!step.equals(what + " " + which)) return;
                hook = null;
                then.run();
            };
        }

        /** The same after so many steps. */
        void after(int n, Runnable then) {
            int[] left = {n};
            hook = (what, which) -> {
                if (--left[0] > 0) return;
                hook = null;
                then.run();
            };
        }

        File f(String rel) { return new File(root, rel); }

        void put(String rel, String text) throws IOException {
            f(rel).getParentFile().mkdirs();
            Files.write(f(rel).toPath(), text.getBytes(StandardCharsets.UTF_8));
        }

        /** Path to origin, as the folder's own list on the disk says; null when there is no list. */
        Map<String, String> list() throws IOException {
            File at = f(".joycreator/index.json");
            if (!at.isFile()) return null;
            Map<String, String> out = new TreeMap<>();
            JsonObject o = JsonParser.parseString(new String(Files.readAllBytes(at.toPath()), StandardCharsets.UTF_8)).getAsJsonObject();
            for (JsonElement e : o.getAsJsonArray("items")) {
                JsonObject j = e.getAsJsonObject();
                out.put(j.get("path").getAsString(), j.has("origin") ? j.get("origin").getAsString() : "-");
            }
            return out;
        }

        /** Every file in the folder with its size and date. */
        TreeSet<String> all() {
            TreeSet<String> out = new TreeSet<>();
            walk(root, "", out);
            return out;
        }

        static void walk(File d, String at, TreeSet<String> out) {
            File[] kids = d.listFiles();
            if (kids == null) return;
            for (File k : kids) {
                if (k.isDirectory()) walk(k, at + k.getName() + "/", out);
                else out.add(at + k.getName() + " " + k.length() + " " + k.lastModified());
            }
        }

        @Override public void close() throws IOException {
            for (URLClassLoader l : loaders) l.close();
            ExportInPlaceTest.deleteTree(root);
            ExportInPlaceTest.deleteTree(notes);
        }
    }

    static Object run(BiFunction<String, Object[], Object> side, String what, Object... with) {
        return side.apply(what, with);
    }

    /** What went wrong, or null. */
    static String trouble(Runnable r) {
        try { r.run(); return null; } catch (RuntimeException e) { return String.valueOf(e.getMessage()); }
    }

    static boolean whole(File f) throws IOException {
        return f.isFile() && Arrays.equals(Files.readAllBytes(f.toPath()), FILM);
    }

    static final String LIST = ".joycreator/index.json", ROLES = ".joycreator/folders.json";

    public static void main(String[] args) throws Exception {
        saveAgainstSave();
        everyStep();
        opening();
        noOverlap();
        appClosed();
        lostList();
        lostRoles();
        halfCopies();
        guestLeavesAlone();
        wiring();
        System.out.println("TwoProcessesTest: " + pass + " passed, " + fail + " failed");
        System.exit(fail == 0 ? 0 : 1);
    }

    /** 1. The fault of 12-31: the app saves the list (a look was made) while an export ends. */
    static void saveAgainstSave() throws Exception {
        for (String step : new String[]{"closed " + LIST + ".joytmp", "renamed " + LIST + " > index.json.joyold"}) {
            try (World w = new World()) {
                BiFunction<String, Object[], Object> app = w.process(false), export = w.process(true);
                run(app, "open");
                run(app, "add", "", "First.vis.json", "vis");
                run(app, "save");
                run(export, "open");
                run(app, "add", "", "Look.vis.json", "vis");
                String[] theirs = {"never ran"};
                w.at(step, () -> theirs[0] = trouble(() -> run(export, "film", "Film.mp4")));
                String ours = trouble(() -> run(app, "save"));
                String when = "1. a film ends after \"" + step + "\": ";
                check(when + "the export ends well", theirs[0] == null, theirs[0]);
                check(when + "the app's save ends well", ours == null, ours);
                check(when + "the film is there, whole", whole(w.f("Film.mp4")), w.all());
                run(app, "takeIn");
                Map<String, String> l = w.list();
                check(when + "the list is there with the look and the film, and where they came from",
                        l != null && "vis".equals(l.get("First.vis.json")) && "vis".equals(l.get("Look.vis.json")) && "export".equals(l.get("Film.mp4")), l);
            }
        }
    }

    /** 1b. The same at every single step of the app's save, and of the export's end. */
    static void everyStep() throws Exception {
        for (boolean appStops : new boolean[]{true, false}) {
            List<String> bad = new ArrayList<>();
            int n = 0;
            for (int k = 1; k < 60; k++) {
                try (World w = new World()) {
                    BiFunction<String, Object[], Object> app = w.process(false), export = w.process(true);
                    run(app, "open");
                    run(app, "add", "", "First.vis.json", "vis");
                    run(app, "save");
                    run(export, "open");
                    run(app, "add", "", "Look.vis.json", "vis");
                    BiFunction<String, Object[], Object> stops = appStops ? app : export, runs = appStops ? export : app;
                    Object[] one = appStops ? new Object[0] : new Object[]{"Film.mp4"}, two = appStops ? new Object[]{"Film.mp4"} : new Object[0];
                    String a = appStops ? "save" : "film", b = appStops ? "film" : "save";
                    String[] inner = {"never ran"};
                    w.steps.clear();
                    w.after(k, () -> inner[0] = trouble(() -> stepless(w, () -> runs.apply(b, two))));
                    String outer = trouble(() -> stops.apply(a, one));
                    if ("never ran".equals(inner[0])) break;   // past its last step
                    n++;
                    String at = w.steps.get(k - 1);
                    String then = trouble(() -> run(app, "takeIn"));
                    Map<String, String> l = w.list();
                    boolean ok = inner[0] == null && outer == null && then == null && l != null
                            && "vis".equals(l.get("Look.vis.json")) && "export".equals(l.get("Film.mp4")) && whole(w.f("Film.mp4"));
                    if (!ok) bad.add(at);
                }
            }
            check("1b. " + (appStops ? "a film ends at every one of the " + n + " steps of the app's save" : "the app saves at every one of the " + n + " steps of a film's end")
                    + ": both end well and the list holds both", n > 0 && bad.isEmpty(), n + " steps, wrong after " + bad);
        }
    }

    /** The other side's own steps are not counted. */
    static void stepless(World w, Runnable r) {
        BiConsumer<String, String> h = w.hook;
        w.hook = null;
        try { r.run(); } finally { w.hook = h; }
    }

    /** 2. Three minutes before the fault: the export's process only OPENS the folder while the app writes down a folder's job. */
    static void opening() throws Exception {
        try (World w = new World()) {
            BiFunction<String, Object[], Object> app = w.process(false), export = w.process(true);
            run(app, "open");
            w.f("Stuff").mkdirs();
            String[] theirs = {"never ran"};
            w.at("closed " + ROLES + ".joytmp", () -> theirs[0] = trouble(() -> run(export, "open")));
            String ours = trouble(() -> run(app, "role", "SUPPLIES", "Stuff"));
            check("2. the export's process opens the folder while the app saves folders.json: the app's save ends well",
                    theirs[0] == null && ours == null, theirs[0] + " / " + ours);
            check("2. and what it saved is there", w.f(ROLES).isFile()
                    && new String(Files.readAllBytes(w.f(ROLES).toPath()), StandardCharsets.UTF_8).contains("Stuff"), w.all());
        }
    }

    /** 3. No overlap at all: the export's process read the list long ago and must not write that old one back. */
    static void noOverlap() throws Exception {
        try (World w = new World()) {
            BiFunction<String, Object[], Object> app = w.process(false), export = w.process(true);
            run(app, "open");
            run(app, "save");
            run(export, "open");
            run(app, "add", "", "Look.vis.json", "vis");
            run(app, "save");
            run(export, "film", "Film.mp4");
            Map<String, String> l = w.list();
            check("3. what the app listed since the export's process began is still listed when the film is in", l != null && "vis".equals(l.get("Look.vis.json")), l);
            run(app, "takeIn");
            l = w.list();
            check("3. and the film is listed with it", l != null && "vis".equals(l.get("Look.vis.json")) && "export".equals(l.get("Film.mp4")), l);
        }
    }

    /** 4. The app is closed when the film is placed: at its next start the film is listed, and as an export. */
    static void appClosed() throws Exception {
        try (World w = new World()) {
            BiFunction<String, Object[], Object> before = w.process(false), export = w.process(true);
            run(before, "open");
            run(before, "add", "", "Look.vis.json", "vis");
            run(before, "save");
            run(export, "open");
            String rel = (String) run(export, "film", "Film.mp4");
            BiFunction<String, Object[], Object> app = w.process(false);
            run(app, "open");
            run(app, "takeIn");
            Map<String, String> l = w.list();
            check("4. the app was closed when the film came: listed at the next start, as an export", l != null && "export".equals(l.get(rel)) && "vis".equals(l.get("Look.vis.json")), l);
            String[] left = w.notes.list();
            check("4. no note is left once the list holds it", left != null && left.length == 0, Arrays.toString(left));

            // renamed by the person before the app heard of it
            String two = (String) run(export, "film", "Second.mp4");
            check("4. (renamed by hand)", w.f(two).renameTo(w.f("Holiday.mp4")), "");
            BiFunction<String, Object[], Object> again = w.process(false);
            run(again, "open");
            run(again, "takeIn");
            l = w.list();
            check("4. a film renamed by hand meanwhile is listed under its new name, as an export", l != null && "export".equals(l.get("Holiday.mp4")) && !l.containsKey(two), l);

            // deleted by the person before the app heard of it
            String three = (String) run(export, "film", "Third.mp4");
            check("4. (deleted by hand)", w.f(three).delete(), "");
            BiFunction<String, Object[], Object> last = w.process(false);
            run(last, "open");
            run(last, "takeIn");
            l = w.list();
            left = w.notes.list();
            check("4. a film deleted by hand meanwhile is not listed, and its note is gone", l != null && !l.containsKey(three) && left != null && left.length == 0, l + " " + Arrays.toString(left));
        }
    }

    /** 5. (a) A list that is missing is not an empty folder. */
    static void lostList() throws Exception {
        String[] ways = {"missing", "left as a whole index.json.joytmp only", "cut off in the middle"};
        for (int way = 0; way < ways.length; way++) {
            try (World w = new World()) {
                BiFunction<String, Object[], Object> had = w.process(false);
                run(had, "open");
                run(had, "add", "", "Look.vis.json", "vis");
                run(had, "add", "Trip", "Sea.mp4", "recording");
                run(had, "add", "Trip", "Sand.mp4", "recording");
                run(had, "save");
                byte[] list = Files.readAllBytes(w.f(LIST).toPath());
                if (way == 1) check("5. (only the temp is there)", w.f(LIST).renameTo(w.f(LIST + ".joytmp")), "");
                else if (way == 0) check("5. (no list)", w.f(LIST).delete(), "");
                else Files.write(w.f(LIST).toPath(), Arrays.copyOf(list, list.length / 2));
                w.put("Trip/Since.mp4", "put there by hand");
                BiFunction<String, Object[], Object> app = w.process(false);
                run(app, "open");
                run(app, "add", "", "New.vis.json", "vis");
                run(app, "save");
                Map<String, String> l = w.list();
                String when = "5. the list is " + ways[way] + ": ";
                check(when + "the next list written holds all the folder holds", l != null && l.keySet().equals(
                        new TreeSet<>(Arrays.asList("Look.vis.json", "New.vis.json", "Trip/Sand.mp4", "Trip/Sea.mp4", "Trip/Since.mp4"))), l);
                if (way == 1) check(when + "and still where each came from", l != null && "vis".equals(l.get("Look.vis.json")) && "recording".equals(l.get("Trip/Sea.mp4")), l);
                String said = (String) run(app, "said");
                check(when + "it is said in the log", said.contains("index.json"), said);
            }
        }
        try (World w = new World()) {   // the folder can't be read just now: no list is written that would be short
            w.put("Trip/Sea.mp4", "sea");
            w.put("Look.vis.json", "look");
            BiFunction<String, Object[], Object> app = w.process(false);
            run(app, "deaf", "Trip");
            run(app, "open");
            run(app, "add", "", "New.vis.json", "vis");
            String no = trouble(() -> run(app, "save"));
            check("5. no list, and a folder in it does not answer: no short list is written", no != null && w.list() == null, no + " " + w.list());
            run(app, "deaf", (Object) null);
            run(app, "save");
            check("5. once it answers, the list holds all", w.list() != null && w.list().size() == 3, w.list());
        }
        try (World w = new World()) {
            BiFunction<String, Object[], Object> app = w.process(false);
            run(app, "open");
            run(app, "save");
            check("5. a new, empty folder: an empty list, and nothing to say", w.list() != null && w.list().isEmpty() && "".equals(run(app, "said")), run(app, "said"));
        }
    }

    /** 6. (a) The folders' jobs: the same file work, and a guest that looks while it is on its way. */
    static void lostRoles() throws Exception {
        try (World w = new World()) {
            BiFunction<String, Object[], Object> had = w.process(false);
            w.f("My films").mkdirs();
            run(had, "open");
            run(had, "role", "EXPORTS", "My films");
            run(had, "save");
            check("6. (only the temp is there)", w.f(ROLES).renameTo(w.f(ROLES + ".joytmp")), "");
            BiFunction<String, Object[], Object> app = w.process(false);
            run(app, "open");
            check("6. folders.json is left as a whole temp only: the folder keeps its job", "My films".equals(run(app, "hasRole", "EXPORTS")), run(app, "hasRole", "EXPORTS"));
        }
        try (World w = new World()) {
            BiFunction<String, Object[], Object> app = w.process(false), export = w.process(true);
            w.f("My films").mkdirs();
            w.f("Stuff").mkdirs();
            run(app, "open");
            run(app, "role", "EXPORTS", "My films");
            Object[] rel = {null};
            String[] theirs = {"never ran"};
            w.at("renamed " + ROLES + " > folders.json.joyold", () -> theirs[0] = trouble(() -> {
                run(export, "open");
                rel[0] = run(export, "film", "Film.mp4");
            }));
            String ours = trouble(() -> run(app, "role", "SUPPLIES", "Stuff"));
            check("6. the export's process opens the folder while folders.json is set aside: the film goes into the person's own folder for films",
                    theirs[0] == null && ours == null && "My films/Film.mp4".equals(rel[0]), theirs[0] + " / " + ours + " / " + rel[0]);
        }
        try (World w = new World()) {
            w.put("Trip/Sea.mp4", "sea");
            BiFunction<String, Object[], Object> app = w.process(false);
            run(app, "open");
            run(app, "role", "SUPPLIES", "Trip");
            check("6. (no folders.json)", w.f(ROLES).delete(), "");
            BiFunction<String, Object[], Object> next = w.process(false);
            run(next, "open");
            String said = (String) run(next, "said");
            check("6. folders.json is missing in a folder that has files: it is said in the log", said.contains("folders.json"), said);
        }
    }

    /** 7. (b) The app is opened again while the export copies a film in: the half copy is not the app's to delete. */
    static void halfCopies() throws Exception {
        try (World w = new World()) {
            w.f("Exports").mkdirs();
            BiFunction<String, Object[], Object> before = w.process(false), export = w.process(true), app = w.process(false);
            run(before, "open");
            run(before, "save");
            run(export, "open");
            String[] theirs = {"never ran"};
            Object[] cleared = {0};
            w.hook = (what, which) -> {   // the film's bytes are down, its name is not
                if (!what.equals("closed") || !which.endsWith(".joytmp") || which.startsWith(".joycreator/")) return;
                w.hook = null;
                theirs[0] = trouble(() -> {
                    run(app, "open");
                    cleared[0] = run(app, "half", "Exports", System.currentTimeMillis() + 60_000);
                });
            };
            String ours = trouble(() -> run(export, "copyFilm", "Film.mp4"));
            check("7. the app is opened while the export copies a film in: the film gets there", theirs[0] == null && ours == null && whole(w.f("Exports/Film.mp4")),
                    theirs[0] + " / " + ours + " / " + w.all());
            check("7. nor does the app's own look for half copies take it", Integer.valueOf(0).equals(cleared[0]), cleared[0]);
        }
        try (World w = new World()) {   // a kill leaves a half copy: it goes when it is a day old, and never shows as a film
            w.f("Exports").mkdirs();
            BiFunction<String, Object[], Object> export = w.process(true);
            run(export, "open");
            w.hook = (what, which) -> {
                if (!what.equals("closed") || !which.endsWith(".joytmp") || which.startsWith(".joycreator/")) return;
                throw new IllegalStateException("killed");
            };
            trouble(() -> run(export, "copyFilm", "Film.mp4"));
            w.hook = null;
            File[] left = w.f("Exports").listFiles();
            if (left != null && left.length == 0) {   // it cleared up after itself: put back what a kill would have left
                for (String s : w.steps) if (s.startsWith("closed Exports/")) w.put(s.substring(7), "half");
                left = w.f("Exports").listFiles();
            }
            check("7. (a killed export left one half copy)", left != null && left.length == 1, Arrays.toString(left));
            BiFunction<String, Object[], Object> app = w.process(false);
            run(app, "open");
            run(app, "save");
            check("7. it is not listed as a file of the person's", w.list() != null && w.list().isEmpty(), w.list());
            if (left != null && left.length == 1) left[0].setLastModified(System.currentTimeMillis() - 2L * 24 * 60 * 60 * 1000);
            run(w.process(false), "open");
            left = w.f("Exports").listFiles();
            check("7. two days later it is cleared away", left != null && left.length == 0, Arrays.toString(left));
        }
        try (World w = new World()) {   // what the app itself left half written is cleared at once, as ever
            w.put("Exports/Old.mp4.joytmp", "half");
            run(w.process(false), "open");
            check("7. the app's own half copy goes at its next opening, as before", !w.f("Exports/Old.mp4.joytmp").exists(), w.all());
        }
    }

    /** 8. Whoever is not the app writes nothing of the folder's own, whatever it is asked. */
    static void guestLeavesAlone() throws Exception {
        try (World w = new World()) {
            BiFunction<String, Object[], Object> app = w.process(false), export = w.process(true);
            w.f("Recordings").mkdirs();
            w.put("Look.vis.json", "look");
            run(app, "open");
            run(app, "save");
            w.put(LIST + ".joytmp", "on its way");
            w.put(ROLES + ".joyold", "set aside");
            w.f("Exports").mkdirs();   // a folder with a job that is not written down yet
            TreeSet<String> before = w.all();
            run(export, "open");
            trouble(() -> run(export, "save"));
            trouble(() -> run(export, "role", "ASSETS", "Recordings"));
            check("8. a guest opens and asks for saves: not one file of the folder is another", before.equals(w.all()), before + " -> " + w.all());
            check("8. it knows the folder for films all the same", "Exports".equals(run(export, "hasRole", "EXPORTS")), run(export, "hasRole", "EXPORTS"));
            String said = (String) run(export, "said");
            check("8. what it was asked for is in the log", said.contains("index.json") && said.contains("folders.json"), said);
            String no = trouble(() -> run(export, "trash", "Look.vis.json"));
            check("8. it puts nothing in the Trash", no != null && w.f("Look.vis.json").isFile(), no);
        }
    }

    // ── how the app uses it ──────────────────────────────────────────────

    static String source(String path) throws IOException {
        return new String(Files.readAllBytes(new File(path).toPath()), StandardCharsets.UTF_8);
    }

    /** 9. Every process but the app's own opens the folder as a guest, and the export asks for no save. */
    static void wiring() throws Exception {
        TreeSet<String> processes = new TreeSet<>();
        for (String m : new String[]{"app/src/main", "app/src/debug", "app/src/defaultDebug", "app/src/play", "studiokit/src/main", "app/libs/AppLockLibrary/src/main"}) {
            java.util.regex.Matcher f = java.util.regex.Pattern.compile("android:process=\"([^\"]*)\"").matcher(source(m + "/AndroidManifest.xml"));
            while (f.find()) processes.add(f.group(1));
        }
        System.out.println("      processes beside the app's own: " + processes);
        String application = source("app/src/main/java/com/fadcam/FadCamApplication.java");
        int guest = application.indexOf("JoyFolderHome.guest = !com.fadcam.utils.AppProcess.isMain("), attach = application.indexOf("void attachBaseContext("), create = application.indexOf("void onCreate(");
        check("9. whatever is not the app's own process is a guest before anything of it runs", attach >= 0 && guest > attach && guest < create, attach + " " + guest + " " + create);
        String home = source("studiokit/src/main/java/com/fadcam/joyfolder/android/JoyFolderHome.java");
        check("9. and the one place that opens the folder heeds it", home.contains("guest ? JoyFolder.openGuest("), "");
        List<String> asks = new ArrayList<>();
        File[] files = new File("app/src/main/java/com/fadcam/ui/faditor/export").listFiles();
        if (files != null) for (File f : files) {
            if (f.isFile() && source(f.getPath()).matches("(?s).*\\.(saveIndex|saveRoles|keepRoom)\\(.*")) asks.add(f.getName());
        }
        check("9. nothing of the export asks for the folder's list to be saved", files != null && asks.isEmpty(), asks);
    }
}
