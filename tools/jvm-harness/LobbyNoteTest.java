package com.fadcam.ui.lobby;

import com.fadcam.joyfolder.FileKind;
import com.fadcam.ui.library.LibraryItem;
import com.fadcam.ui.library.LibraryKind;

/** The lobby put away and read back (12-23): nothing lost, and a damaged or strange note is no note, never a crash. */
public final class LobbyNoteTest {
    private static int ok, bad;

    private static void is(String what, Object want, Object got) {
        if (java.util.Objects.equals(want, got)) ok++;
        else { bad++; System.out.println("FAIL " + what + ": wanted " + want + ", got " + got); }
    }

    public static void main(String[] a) {
        LobbyNote n = new LobbyNote();
        LobbyNote.Project p = new LobbyNote.Project();
        p.id = "p1"; p.name = "A \"quoted\" name \u2603\nsecond line"; p.cover = "content://x/1"; p.created = 5; p.modified = 1766540000123L;
        n.projects.add(p);
        LobbyNote.Drawing d = new LobbyNote.Drawing();
        d.file = "d1.jb"; d.name = "Drawing 3"; d.modified = 9;
        n.drawings.add(d);
        LobbyNote.Card c = new LobbyNote.Card();
        c.kind = "PROJECT"; c.name = p.name; c.project = "p1"; c.when = 7;
        n.cards.add(c);
        LobbyNote.Card s = new LobbyNote.Card();
        s.kind = "SHEET"; s.name = "Dust"; s.image = true;
        s.part = new LibraryItem("folder:Sprites/Dust.5x4.sprite.png", LibraryKind.SPRITE_SHEETS, "Dust", 11, 12, true);
        s.part.fileKind = FileKind.values()[0]; s.part.thumbSheet = "Dust.5x4.sprite.png"; s.part.folderPath = "Sprites/Dust.5x4.sprite.png"; s.part.inPack = true;
        n.cards.add(s);
        n.libraryItems = 2064; n.folderAway = true; n.filmed = true;

        String text = n.write();
        LobbyNote r = LobbyNote.read(text);
        is("read back", true, r != null);
        is("the same words again", text, r.write());
        is("name", p.name, r.projects.get(0).name);
        is("no video stays none", null, r.projects.get(0).video);
        is("modified", p.modified, r.projects.get(0).modified);
        is("drawing", "d1.jb", r.drawings.get(0).file);
        is("items", 2064, r.libraryItems);
        is("away", true, r.folderAway);
        LibraryItem it = r.cards.get(1).part;
        is("part key", s.part.key, it.key);
        is("part kind", s.part.kind, it.kind);
        is("part file kind", s.part.fileKind, it.fileKind);
        is("part sheet", s.part.thumbSheet, it.thumbSheet);
        is("part shared", true, it.sharedIn);
        is("part in pack", true, it.inPack);
        is("a card with no part", null, r.cards.get(0).part);

        is("an empty lobby", true, LobbyNote.read(new LobbyNote().write()) != null);
        is("nothing", null, LobbyNote.read(""));
        is("zeros", null, LobbyNote.read("\0\0\0\0"));
        is("another version", null, LobbyNote.read(text.replace("\"v\":1", "\"v\":2")));
        is("a kind from a later app", null, LobbyNote.read(text.replace("SPRITE_SHEETS", "HOLOGRAMS")));
        int survived = 0;
        for (int i = 0; i < text.length(); i++) if (LobbyNote.read(text.substring(0, i)) != null) survived++;
        is("cut short anywhere", 0, survived);

        LobbyNote big = new LobbyNote();
        for (int i = 0; i < 900; i++) big.projects.add(p);
        is("a big one is kept short", 500, LobbyNote.read(big.write()).projects.size());
        System.out.println("LobbyNoteTest: " + ok + " passed, " + bad + " failed");
        if (bad > 0) System.exit(1);
    }
}
