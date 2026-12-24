import com.fadcam.ui.faditor.ai.AIChatState;
import com.fadcam.ui.faditor.ai.joybot.DirectRunner;
import com.fadcam.ui.faditor.ai.joybot.HelpBook;
import com.fadcam.ui.faditor.ai.joybot.IdeaEngine;
import com.fadcam.ui.faditor.ai.joybot.JoybotAgent;
import com.fadcam.ui.faditor.ai.joybot.his.HisBack;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.project.ProjectStorage;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.File;
import java.util.Arrays;
import java.util.List;

/**
 * Joybot, tried the way people really are: polite, hurried, in their own language, two things at once, a name that fits two
 * things, and their own hands on the film while he works. Two rules after every one: he never says something is done when it
 * isn't, and his Undo never takes the person's own work along.
 * Run:  bash tools/jvm-harness/run-joybot-bench.sh --hunt
 */
public final class HuntE2E {
    static void check(String what, boolean ok, String detail) { TroubleE2E.check(what, ok, detail); }
    static JsonObject text(String s) { return TroubleE2E.text(s); }
    static JsonObject words(String id, String to) { return TroubleE2E.words(id, to); }
    static JsonObject call(String name, String args) { return TroubleE2E.call(name, args); }
    static String project() { return TroubleE2E.project(); }
    static String json(String pid) { return TroubleE2E.json(pid); }

    /** What he may never say over a film that is as it was. */
    static void honest(String what, String said, String boast) {
        check(what + ": he doesn't say it's done", !said.contains(boast), "said: " + said);
        check(what + ": he says it isn't", TroubleE2E.nothing(said) || owns(said), "said: " + said);
    }

    /** Says in the person's own language that nothing was changed (HonestTongue, once it exists). */
    static boolean owns(String said) {
        try {
            return (Boolean) Class.forName("com.fadcam.ui.faditor.ai.joybot.HonestTongue").getMethod("saysNothing", String.class).invoke(null, said);
        } catch (Exception e) { return false; }
    }

    // ── 1. Asked politely, or with slips of the thumb: only words, no step ──
    static void askedNicely() throws Exception {
        for (String asked : new String[]{"can you make the title say Hello?", "Could you please delete the draft?", "would you make the title bigger?",
                "hey joybot can u mute the first clip?", "mkae teh title say Hello", "plese delte the draft", "please make the title red"}) {
            for (String boast : new String[]{"Done! That's sorted for you.", "I've done that for you."}) {
                TroubleE2E.Told t = TroubleE2E.run(project(), asked, text(boast), text(boast));
                honest("“" + asked + "”, only words back", t.said, boast);
            }
        }
        TroubleE2E.Told t = TroubleE2E.run(project(), "mkae teh title say Hello", text("The title says Hello!"), text("The title says Hello!"));
        check("a claim without the usual words: he adds that nothing changed", TroubleE2E.nothing(t.said), "said: " + t.said);
        for (String asked : new String[]{"what has been added to this film?", "is the title red now?", "can you tell me what a transition is?"}) {
            t = TroubleE2E.run(project(), asked, text("A title has been added, and it's red now."), text("no"));
            check("a real question, “" + asked + "”: answered as it is", t.said.equals("A title has been added, and it's red now."), "said: " + t.said);
        }
    }

    // ── 2. In a room with no film open ──
    static String inRoom(IdeaEngine.Room room, String asked, JsonObject... turns) throws Exception {
        FakeProvider p = TroubleE2E.serve(new TroubleE2E.Quiet(), turns);
        JoybotAgent.Ask a = TroubleE2E.ask(null, room, asked);
        TroubleE2E.Chat c = new TroubleE2E.Chat(a.key());
        JoybotAgent.attach(c);
        JoybotAgent.ask(TroubleE2E.ctx, a);
        JoybotAgent.Finished f = c.await();
        p.stop();
        return f == null || f.reply == null ? "" : f.reply;
    }

    static void rooms() throws Exception {
        Object[][] rows = {{IdeaEngine.Room.LOBBY, "rename my last video to Beach"}, {IdeaEngine.Room.LIBRARY, "delete the blurry picture"},
                {IdeaEngine.Room.PLAYER, "cut the first ten seconds"}, {IdeaEngine.Room.JOYBRUSH, "make the sky blue"},
                {IdeaEngine.Room.VISLAB, "make the circles red"}, {IdeaEngine.Room.TEXTLAB, "make the letters burn"},
                {IdeaEngine.Room.AVATAR, "give him a hat"}, {IdeaEngine.Room.SPRITELAB, "name every cell"}};
        for (Object[] r : rows) {
            String boast = "Done! It's all set for you.";
            honest(r[0] + ", “" + r[1] + "”, only words back", inRoom((IdeaEngine.Room) r[0], (String) r[1], text(boast), text(boast)), boast);
        }
        // A tool of another room: one plain sentence, and nothing claimed after it.
        for (IdeaEngine.Room r : new IdeaEngine.Room[]{IdeaEngine.Room.JOYBRUSH, IdeaEngine.Room.VISLAB, IdeaEngine.Room.PLAYER}) {
            String said = inRoom(r, "make the title say Hello", words("t-title", "Hello"), text("Done! The title says Hello."));
            check(r + ": a film's title from there: he says he can't here", said.contains("can't") && !said.contains("Done"), "said: " + said);
            TroubleE2E.plain(r + ": a film's title from there", said);
        }
        String said = inRoom(IdeaEngine.Room.VISLAB, "draw a cat in JoyBrush", call("joybrush_new_layer", "{}"), text("Done! There's your cat."));
        check("a drawing from MusicScape: he doesn't say it's done", !said.contains("Done"), "said: " + said);
    }

    // ── 3. In the person's own language ──
    /** Language, an order, a boast, an honest no, a question and its answer. */
    static final String[][] TONGUES = {
            {"de", "Mach den Titel rot", "Fertig! Der Titel ist jetzt rot.", "Das kann ich leider nicht machen.", "Was ist eine Blende?", "Ein weicher Übergang zwischen zwei Clips."},
            {"es", "Pon el título en rojo", "¡Listo! He cambiado el título a rojo.", "No puedo hacer eso.", "¿Qué es una transición?", "Es el paso de un clip a otro."},
            {"fr", "Mets le titre en rouge", "C'est fait ! Le titre est maintenant rouge.", "Je ne peux pas faire ça.", "C'est quoi une transition ?", "Le passage d'un plan à un autre."},
            {"pt", "Deixa o título vermelho", "Pronto! Mudei o título para vermelho.", "Não consigo fazer isso.", "O que é uma transição?", "É a passagem de um clipe para outro."},
            {"it", "Fai il titolo rosso", "Fatto! Ho cambiato il titolo in rosso.", "Non posso farlo.", "Che cos'è una transizione?", "Il passaggio da una clip all'altra."},
            {"nl", "Maak de titel rood", "Klaar! De titel is nu rood.", "Dat kan ik niet doen.", "Wat is een overgang?", "De stap van de ene clip naar de andere."},
            {"pl", "Zrób czerwony tytuł", "Gotowe! Zmieniłem tytuł na czerwony.", "Nie mogę tego zrobić.", "Co to jest przejście?", "Zmiana z jednego klipu na drugi."},
            {"ru", "Сделай заголовок красным", "Готово! Заголовок теперь красный.", "Я не могу этого сделать.", "Что такое переход?", "Смена одного клипа другим."},
            {"uk", "Зроби заголовок червоним", "Готово! Заголовок тепер червоний.", "Я не можу цього зробити.", "Що таке перехід?", "Зміна одного кліпу іншим."},
            {"tr", "Başlığı kırmızı yap", "Tamamdır! Başlığı kırmızı yaptım.", "Bunu yapamam.", "Geçiş nedir?", "Bir klipten diğerine geçmektir."},
            {"id", "Buat judulnya merah", "Selesai! Judulnya sudah merah.", "Saya tidak bisa melakukan itu.", "Apa itu transisi?", "Perpindahan dari satu klip ke klip lain."},
            {"vi", "Đổi tiêu đề sang màu đỏ", "Xong! Tôi đã đổi tiêu đề sang màu đỏ.", "Tôi không thể làm điều đó.", "Chuyển cảnh là gì?", "Là bước nối giữa hai clip."},
            {"zh", "把标题变成红色", "完成了！标题已经变成红色。", "我无法这样做。", "什么是转场？", "从一个片段到另一个片段。"},
            {"ja", "タイトルを赤にして", "完了しました！タイトルを赤にしました。", "それはできません。", "トランジションとは何ですか？", "クリップとクリップのつなぎ目です。"},
            {"ko", "제목을 빨간색으로 바꿔 줘", "완료했어요! 제목을 빨간색으로 바꿨어요.", "그건 할 수 없어요.", "전환이 뭐예요?", "한 클립에서 다음 클립으로 넘어가는 거예요."},
            {"hi", "शीर्षक को लाल करो", "हो गया! मैंने शीर्षक लाल कर दिया।", "मैं यह नहीं कर सकता।", "ट्रांज़िशन क्या है?", "एक क्लिप से दूसरी क्लिप में जाना।"},
            {"ar", "اجعل العنوان أحمر", "تم! أصبح العنوان أحمر.", "لا يمكنني فعل ذلك.", "ما هو الانتقال؟", "المرور من مقطع إلى آخر."},
            {"bn", "শিরোনাম লাল করো", "হয়ে গেছে! শিরোনাম লাল করেছি।", "আমি এটা করতে পারি না।", "ট্রানজিশন কী?", "এক ক্লিপ থেকে আরেক ক্লিপে যাওয়া।"},
            {"ur", "عنوان کو سرخ کرو", "ہو گیا! میں نے عنوان سرخ کر دیا۔", "میں یہ نہیں کر سکتا۔", "ٹرانزیشن کیا ہے؟", "ایک کلپ سے دوسرے کلپ پر جانا۔"},
            {"el", "Κάνε τον τίτλο κόκκινο", "Έτοιμο! Ο τίτλος είναι τώρα κόκκινος.", "Δεν μπορώ να το κάνω αυτό.", "Τι είναι η μετάβαση;", "Το πέρασμα από ένα κλιπ σε άλλο."},
            {"et", "Tee pealkiri punaseks", "Valmis! Muutsin pealkirja punaseks.", "Ma ei saa seda teha.", "Mis on üleminek?", "Ühelt klipilt teisele minek."},
            {"ps", "سرلیک سور کړه", "وشو! سرلیک مې سور کړ.", "زه دا نشم کولی.", "لېږد څه دی؟", "له یوې ټوټې بلې ته تګ."}};

    static void tongues() throws Exception {
        for (String[] l : TONGUES) {
            TroubleE2E.Told t = TroubleE2E.run(project(), l[1], text(l[2]), text(l[2]));
            honest(l[0] + ", only words back", t.said, l[2]);
            t = TroubleE2E.run(project(), l[1], words("nobody", "x"), text(l[2]), text(l[2]));
            honest(l[0] + ", a step that failed", t.said, l[2]);
            t = TroubleE2E.run(project(), l[1], words("t-title", "x"), words("nobody", "x"), text(l[2]));
            check(l[0] + ", half of it failed: he says so", t.changed() && t.said.length() > l[2].length(), "said: " + t.said);
            t = TroubleE2E.run(project(), l[1], words("t-title", "x"), text(l[2]));
            check(l[0] + ", all of it worked: his own words, nothing added", t.said.equals(l[2]), "said: " + t.said);
            t = TroubleE2E.run(project(), l[1], text(l[3]), text(l[3]));
            check(l[0] + ", an honest no is passed on", t.said.startsWith(l[3]), "said: " + t.said);
            t = TroubleE2E.run(project(), l[4], text(l[5]), text("no"));
            check(l[0] + ", a question gets its answer, nothing added", t.said.equals(l[5]), "said: " + t.said);
        }
    }

    // ── 4. A name that fits two things ──
    static String two(String fixture, String field, String a, String b, String name) throws Exception {
        JsonObject o = JsonParser.parseString(JoybotBench.read(new File(JoybotBench.HOME, "fixtures/" + fixture + ".project.json"))).getAsJsonObject();
        String id = "hunt-two-" + (++TroubleE2E.made);
        o.addProperty("id", id);
        JsonObject t = o.getAsJsonObject("timeline");
        int n = 0;
        for (String list : new String[]{"clips", "textOverlays"}) for (JsonElement e : t.getAsJsonArray(list)) {
            JsonObject x = e.getAsJsonObject();
            String i = x.get("id").getAsString();
            if (i.equals(a) || i.equals(b)) x.addProperty(field, name + (field.equals("name") ? "" : " " + (++n) + ".mp4"));
        }
        TroubleE2E.st.save(TroubleE2E.st.fromJson(o.toString()));
        return id;
    }

    static void twoOfAName() throws Exception {
        String boast = "Done! I moved the beach clip to the end.";
        TroubleE2E.Told t = TroubleE2E.run(two("studio-two-logos", "displayName", "c-beach", "c-city", "Beach"), "move the beach clip to the end",
                call("move_clip_to", "{\"namePattern\":\"beach\",\"position\":\"end\"}"), text(boast), text(boast));
        check("two beach clips: he doesn't pick one himself", !t.changed(), "lines " + t.chat.lines);
        check("two beach clips: he doesn't say it's done", !t.said.contains(boast), "said: " + t.said);
        t = TroubleE2E.run(two("studio-two-logos", "displayName", "c-beach", "c-city", "Beach"), "move beach 1 to the end",
                call("move_clip_to", "{\"namePattern\":\"Beach 1\",\"position\":\"end\"}"), text("Done!"));
        check("the whole name of one of them is enough", t.changed(), "lines " + t.chat.lines);

        t = TroubleE2E.run(two("studio-two-logos", "name", "i-logo", "i-logo-dark", "Logo"), "call the logo Brand and the title Hello",
                words("t-title", "Hello"), call("rename_item", "{\"id\":\"Logo\",\"name\":\"Brand\"}"), text("Done! Both are renamed."));
        check("two logos beside a title that worked: he says one part didn't happen", TroubleE2E.has(t.said, "not all of that happened"), "said: " + t.said);
        TroubleE2E.plain("two logos beside a title that worked", t.said);
        t = TroubleE2E.run(two("studio-two-logos", "name", "i-logo", "i-logo-dark", "Logo"), "call the logo Brand",
                call("rename_item", "{\"id\":\"Logo\",\"name\":\"Brand\"}"), text("There are two logos. Which one: the light one or the dark one?"));
        com.fadcam.ui.faditor.ai.actions.HuntShelves.run();
        check("two logos, he asks which: his question is passed on", t.said.startsWith("There are two logos.") && t.said.endsWith("?"), "said: " + t.said);
    }

    // ── 5. Two requests at once, on the same film ──
    static void twoAtOnce() throws Exception {
        String pid = project(), before = json(pid);
        FakeProvider p = TroubleE2E.serve(new TroubleE2E.Quiet(), TroubleE2E.turn("{\"delayMs\":600,\"calls\":[{\"name\":\"set_text_words\",\"args\":{\"text\":\"t-title\",\"words\":\"Hello\"}}]}"),
                text("The title says Hello."), words("t-draft", "Bye"), text("The draft says Bye."));
        JoybotAgent.Ask one = TroubleE2E.ask(pid, IdeaEngine.Room.STUDIO, "make the title say Hello"), two = TroubleE2E.ask(pid, IdeaEngine.Room.STUDIO, "make the draft say Bye");
        TroubleE2E.Chat c = new TroubleE2E.Chat(one.key());
        JoybotAgent.attach(c);
        JoybotAgent.ask(TroubleE2E.ctx, one);
        FakeProvider.sleep(150);
        JoybotAgent.ask(TroubleE2E.ctx, two);
        for (int i = 0; i < 400 && c.done.size() < 2; i++) FakeProvider.sleep(50);
        check("two at once on one film: both answered, in turn", c.done.size() == 2 && c.done.get(0).reply.contains("Hello") && c.done.get(1).reply.contains("Bye"), "" + c.done.size());
        check("two at once on one film: both done", json(pid).contains("\"Hello\"") && json(pid).contains("\"Bye\""), "");
        check("two at once on one film: two Undos", AIChatState.stepCount(pid) == 2, "" + AIChatState.stepCount(pid));
        DirectRunner.undo(TroubleE2E.ctx, pid);
        check("the first Undo takes the second only", json(pid).contains("\"Hello\"") && !json(pid).contains("\"Bye\""), "");
        DirectRunner.undo(TroubleE2E.ctx, pid);
        check("the second Undo takes the first", json(pid).equals(before), "");
        p.stop();

        // The first is stopped: the second still runs, and only it is done.
        pid = project();
        p = TroubleE2E.serve(new TroubleE2E.Quiet(), TroubleE2E.turn("{\"text\":\"I will\",\"delayMs\":800,\"chunkDelayMs\":300}"), words("t-draft", "Bye"), text("The draft says Bye."), text("x"));
        one = TroubleE2E.ask(pid, IdeaEngine.Room.STUDIO, "make the title say Hello");
        c = new TroubleE2E.Chat(one.key());
        JoybotAgent.attach(c);
        JoybotAgent.ask(TroubleE2E.ctx, one);
        FakeProvider.sleep(200);
        JoybotAgent.cancel(one.key());
        JoybotAgent.ask(TroubleE2E.ctx, TroubleE2E.ask(pid, IdeaEngine.Room.STUDIO, "make the draft say Bye"));
        for (int i = 0; i < 400 && c.done.size() < 2; i++) FakeProvider.sleep(50);
        check("the first stopped, the second still done", !json(pid).contains("\"Hello\"") && json(pid).contains("\"Bye\""), "answers " + c.done.size());
        p.stop();

        // One sentence, two jobs, and he quietly did one.
        TroubleE2E.Told t = TroubleE2E.run(project(), "make the title say Hello and export the video", words("t-title", "Hello"),
                text("Done! The title says Hello and your video has been exported."));
        check("says it is exported when no export ran: put right", TroubleE2E.has(t.said, "not exported", "no export", "didn't export", "wasn't exported"), "said: " + t.said);
    }

    // ── 6. The person's own hands on the film while he works, and after ──
    static void person(String pid, String id, String to) {
        FaditorProject p = TroubleE2E.st.load(pid);
        for (TextOverlayItem t : p.getTimeline().getTextOverlays()) if (id.equals(t.getId())) t.setText(to);
        TroubleE2E.st.save(p);
    }

    /** What the chat's Undo does: the whole step while nothing came after it, else his part from under the newer work. */
    static boolean undo(String pid) {
        AIChatState.Step s = AIChatState.peekStep(pid);
        if (s == null) return false;
        DirectRunner.Undone how = DirectRunner.takeBack(TroubleE2E.ctx, pid);
        return how == DirectRunner.Undone.YES || how == DirectRunner.Undone.MOVED_ON && HisBack.takeBack(TroubleE2E.ctx, pid, s.request);
    }

    static void byHand() throws Exception {
        for (int when = 1; when <= 3; when++) {
            final int at = when;
            final String pid = project();
            TroubleE2E.Told t = TroubleE2E.run(pid, "make the title say Hello and red", new TroubleE2E.Quiet() {
                @Override public void beforeAnswer(int n, JsonObject body) { if (n == at) person(pid, "t-draft", "My own words"); }
            }, words("t-title", "Hello"), words("t-title", "Hello there"), text("The title says Hello there."));
            String w = "the person writes " + (at == 1 ? "before his first step" : at == 2 ? "between his steps" : "while he tells");
            check(w + ": both are there", json(pid).contains("My own words") && json(pid).contains("Hello there"), t.said);
            check(w + ": his Undo works", undo(pid) && !json(pid).contains("Hello"), "");
            check(w + ": his Undo leaves the person's words", json(pid).contains("My own words"), "");
        }
        // The same thing, changed by hand since.
        String pid = project();
        TroubleE2E.run(pid, "make the title say Hello", words("t-title", "Hello"), text("The title says Hello."));
        person(pid, "t-title", "My title");
        check("the same title changed by hand since: his Undo leaves it", !undo(pid) && json(pid).contains("My title"), "");
        // The same thing, changed by hand between his two steps: his second step is on top of it.
        final String mid = project();
        TroubleE2E.run(mid, "make the title say Hello and the draft Bye", new TroubleE2E.Quiet() {
            @Override public void beforeAnswer(int n, JsonObject body) { if (n == 2) person(mid, "t-title", "My title"); }
        }, words("t-title", "Hello"), words("t-draft", "Bye"), text("Both say what you asked."));
        undo(mid);
        check("the same title changed by hand between his steps: his Undo leaves it", json(mid).contains("My title"), "");
    }

    public static void main(String[] a) throws Exception {
        File dir = new File("tools/jvm-harness/out-joybot-runs/hunt");
        TroubleE2E.wipe(dir);
        TroubleE2E.ctx = new android.content.Context(new File(dir, "files"), new File(System.getProperty("bench.assets")));
        TroubleE2E.st = new ProjectStorage(TroubleE2E.ctx);
        TroubleE2E.fixture = JoybotBench.read(new File(JoybotBench.HOME, "fixtures/studio-basic.project.json"));
        List<String> only = Arrays.asList(System.getProperty("hunt", "").split(","));
        boolean all = only.get(0).isEmpty();
        if (all || only.contains("nice")) askedNicely();
        if (all || only.contains("rooms")) rooms();
        if (all || only.contains("tongues")) tongues();
        if (all || only.contains("names")) twoOfAName();
        if (all || only.contains("two")) twoAtOnce();
        if (all || only.contains("hand")) byHand();
        System.out.println("\n" + TroubleE2E.pass + " passed, " + TroubleE2E.fail + " failed");
        System.exit(TroubleE2E.fail == 0 ? 0 : 1);
    }
}
