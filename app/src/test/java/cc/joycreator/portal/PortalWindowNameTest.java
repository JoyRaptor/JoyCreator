package cc.joycreator.portal;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** What stands on the key of an open window. */
public class PortalWindowNameTest {

    private static void is(String shown, String title, String program) {
        assertEquals(shown, PortalWindowName.of(title, program));
    }

    @Test public void foldersOfTheFileExplorer() {
        is("Downloads", "Downloads and 1 more tab - File Explorer", "File Explorer");
        is("Downloads", "Downloads and 12 more tabs - File Explorer", "File Explorer");
        is("+DeroAds", "+DeroAds - File Explorer", "File Explorer");
        is("Xpadder.v2015.01", "Xpadder.v2015.01 - File Explorer", "File Explorer");
        is("Documents", "Documents", "File Explorer");
        is("Windows (C:)", "Windows (C:) - File Explorer", "File Explorer");
        is("File Explorer", "File Explorer", "File Explorer");
    }

    @Test public void pagesOfABrowser() {
        is("Dinosaurs - YouTube", "Dinosaurs - YouTube - Google Chrome", "Google Chrome");
        is("News", "News and 3 more pages - Personal - Microsoft\u200B Edge", "Microsoft Edge");
        is("Recipes", "Recipes — Mozilla Firefox", "Firefox");
        is("Work - Personal", "Work - Personal - Google Chrome", "Google Chrome");
    }

    @Test public void foldersOfTheExplorer() {
        is("Home", "Home - File Explorer", "Windows Explorer");
        is("Home", "Home - File Explorer", "File Explorer");
        is("Art", "Art and 2 more tabs - File Explorer", "Windows Explorer");
    }

    @Test public void worksOfAProgram() {
        is("horse.kra", "horse.kra - Krita", "Krita");
        is("notes.txt", "*notes.txt - Notepad", "Notepad");
        is("main.js - portal", "● main.js - portal - Visual Studio Code", "Visual Studio Code");
        is("room.blend", "* [C:\\Art\\room.blend] - Blender 4.2", "Blender");
        is("cmd.exe", "C:\\WINDOWS\\system32\\cmd.exe", "Terminal");
        is("#general | Friends", "Discord | #general | Friends", "Discord");
    }

    @Test public void theProgramWhenThereIsNothingElse() {
        is("Spotify", "", "Spotify");
        is("Krita", " - Krita", "Krita");
        is("Joy Portal", "Joy Portal", "Joy Portal");
        is("Untitled", "Untitled", "");
        is("Half - done", "Half - done", "Paint");
    }

    @Test public void whereANameMayBreak() {
        assertArrayEquals(new int[]{7}, PortalWindowName.breaks("Xpadder.v2015"));
        assertArrayEquals(new int[]{4}, PortalWindowName.breaks("Joy Portal"));
        assertArrayEquals(new int[0], PortalWindowName.breaks("Downloads"));
    }
}
