package local.codex.tracker.cli;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TerminalLayoutTest {
    @Test void alignsTheBoxAndPromptAtTheLeftEdge() {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (PrintStream output = new PrintStream(bytes, true, StandardCharsets.UTF_8)) {
            TerminalLayout.printLeftAligned(output, List.of("+----------+", "|  MENU    |", "+----------+"), "Select: ");
        }

        String[] lines = bytes.toString(StandardCharsets.UTF_8).split(System.lineSeparator());
        assertEquals("+----------+", lines[0]);
        assertEquals("|  MENU    |", lines[1]);
        assertEquals("+----------+", lines[2]);
        assertEquals("", lines[3]);
        assertEquals("Select: ", lines[4]);
    }

    @Test void avoidsNegativeOffsetsWhenTheTerminalIsNarrowerThanTheBox() {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (PrintStream output = new PrintStream(bytes, true, StandardCharsets.UTF_8)) {
            TerminalLayout.printLeftAligned(output, List.of("+--------------------+"), "Select: ");
        }
        assertTrue(bytes.toString(StandardCharsets.UTF_8).startsWith("+--------------------+"));
    }

    @Test void givesSectionTitlesExactlyOneBlankLineAboveAndBelow() {
        List<String> box = TerminalLayout.box("TEST SCREEN", List.of(
                "MAIN MENU", "", "[1] Start", "", "", TerminalMenu.DIVIDER, "NAVIGATION", "", "[0] Back"), 20, 0);

        int mainMenu = indexOfContaining(box, "MAIN MENU");
        int navigation = indexOfContaining(box, "NAVIGATION");
        assertTrue(mainMenu > 0);
        assertTrue(navigation > 0);
        assertTrue(isBlankFrame(box.get(mainMenu - 1)));
        assertTrue(isBlankFrame(box.get(mainMenu + 1)));
        assertTrue(isBlankFrame(box.get(navigation - 1)));
        assertTrue(isBlankFrame(box.get(navigation + 1)));
    }

    private boolean isBlankFrame(String line) {
        return line.startsWith("| ") && line.endsWith(" |")
                && line.substring(2, line.length() - 2).isBlank();
    }

    private int indexOfContaining(List<String> lines, String text) {
        for (int i = 0; i < lines.size(); i++) if (lines.get(i).contains(text)) return i;
        return -1;
    }
}
