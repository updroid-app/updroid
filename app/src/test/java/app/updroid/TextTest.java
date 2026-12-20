package app.updroid;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public class TextTest {

    @Test
    public void cleanNormalizesWhatScreensShow() {
        assertEquals("checking for update", Text.clean("Checking for update\u2026"));
        assertEquals("checking for update", Text.clean("  Checking  for\u00A0update... "));
        assertEquals("you're all set", Text.clean("You\u2019re all set"));
        assertEquals("android system webview", Text.clean("Android System WebView   "));
    }

    @Test
    public void installLabelsMatchExactly() {
        List<String> install = Arrays.asList("Update", "Update all", "Install now");
        assertTrue(Text.isExactly("Update", install));
        assertTrue(Text.isExactly("update all", install));
        assertFalse(Text.isExactly("Updated", install));
        assertFalse(Text.isExactly("Update Play Store", install));
        assertFalse(Text.isExactly("Restart now", install));
    }

    @Test
    public void startsWithAnyIsAPrefixMatch() {
        List<String> checking = Arrays.asList("Checking for", "Buscando actualizaci");
        assertTrue(Text.startsWithAny("Checking for update\u2026", checking));
        assertTrue(Text.startsWithAny("Buscando actualizaciones", checking));
        assertFalse(Text.startsWithAny("Downloading", checking));
        assertFalse(Text.startsWithAny("Your system is up to date", checking));
    }

    @Test
    public void partialMatchesFindTheAccountButton() {
        assertTrue(Text.matches("Signed in as A Person, a@example.com", "Signed in as", true));
        assertFalse(Text.matches("Signed in as A Person", "Signed in as", false));
        assertTrue(Text.matches("Settings", "Settings", false));
        assertFalse(Text.matches(null, "Settings", false));
    }

    @Test
    public void afterHeadingReturnsWhatFollows() {
        List<String> headings = Arrays.asList("Available updates", "Actualizaciones disponibles");
        assertEquals("\nAndroid System WebView",
                Text.afterHeading("Available updates\nAndroid System WebView", headings));
        assertEquals("", Text.afterHeading("Available updates", headings));
        assertNull(Text.afterHeading("Up to date", headings));
    }

    @Test
    public void addPartsSplitsMergedTextsOnce() {
        List<String> out = new ArrayList<>();
        Text.addParts(out, "Android System WebView\nGoogle Play services \u2022 Trichrome Library");
        Text.addParts(out, "Google Play services");
        assertEquals(Arrays.asList("Android System WebView", "Google Play services", "Trichrome Library"), out);
    }
}
