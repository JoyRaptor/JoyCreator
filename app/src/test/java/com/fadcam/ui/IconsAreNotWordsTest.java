package com.fadcam.ui;

import static org.junit.Assert.assertEquals;

import org.junit.Test;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import javax.xml.parsers.DocumentBuilderFactory;

/**
 * An icon here is a letter of a font, written as a word ("chevron_right"), and a screen reader says that word: "speed,
 * playback speed". One that is only decoration has to be kept from it.
 */
public final class IconsAreNotWordsTest {

    /** The floating recorder and what is drawn over other apps: known, and another room's to change. */
    private static final String[] NOT_YET = {"annotation_toolbar_unified", "floating_unified_menu", "floating_webcam", "item_annotation_layer"};

    @Test public void noDecorationIsReadOut() throws Exception {
        List<String> read = new ArrayList<>();
        File res = new File("src/main/res").isDirectory() ? new File("src/main/res") : new File("app/src/main/res");
        for (File dir : res.listFiles((d, n) -> n.startsWith("layout"))) {
            for (File f : dir.listFiles((d, n) -> n.endsWith(".xml"))) {
                boolean skip = false;
                for (String n : NOT_YET) skip |= f.getName().equals(n + ".xml");
                if (skip) continue;
                NodeList all = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(f).getElementsByTagName("TextView");
                for (int i = 0; i < all.getLength(); i++) {
                    Element e = (Element) all.item(i);
                    // one with an id may be given its name in code
                    if (!e.getAttribute("android:fontFamily").contains("@font/materialicons") || e.hasAttribute("android:id")
                            || e.hasAttribute("android:importantForAccessibility") || e.hasAttribute("android:contentDescription")
                            || "true".equals(e.getAttribute("android:clickable"))) continue;
                    read.add(dir.getName() + "/" + f.getName() + ": " + e.getAttribute("android:text"));
                }
            }
        }
        assertEquals("icons a screen reader says as words", Collections.emptyList(), read);
    }
}
