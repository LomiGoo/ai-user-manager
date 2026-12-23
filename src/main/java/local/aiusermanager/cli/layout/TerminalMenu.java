package local.aiusermanager.cli.layout;

import java.io.PrintStream;
import java.util.ArrayList;
import java.util.List;

/** Renders the shared compact menu frame used by the application modules. */
public final class TerminalMenu {
    public static final String DIVIDER = "\u0000DIVIDER";
    private static final int MIN_WIDTH = 68;
    private static final int MAX_WIDTH = 78;
    private TerminalMenu() { }

    public static void addOption(List<String> body, String number, String label) {
        body.add(optionPrefix(number) + label);
    }

    public static void addOption(List<String> body, String number, String label, String description) {
        String prefix = optionPrefix(number);
        body.add(prefix + label);
        body.add(" ".repeat(prefix.length()) + description);
    }

    private static String optionPrefix(String number) {
        return "[" + number + "]  ";
    }

    public static void render(PrintStream output, String title, List<String> body, String prompt) {
        TerminalLayout.Size size = TerminalLayout.detect(output);
        int available = size.width() > 0 ? Math.max(1, size.width() - 8) : MAX_WIDTH;
        int limit = Math.min(MAX_WIDTH, available);
        List<String> wrapped = new ArrayList<>();
        for (String line : body) {
            if (line.equals(DIVIDER)) wrapped.add(line);
            else if (!line.isEmpty() && Character.isWhitespace(line.charAt(0)))
                wrapped.addAll(TerminalLayout.wrapIndented(line, limit));
            else wrapped.addAll(TerminalLayout.wrap(line, limit));
        }
        int contentWidth = wrapped.stream().filter(line -> !line.equals(DIVIDER))
                .mapToInt(String::length).max().orElse(MIN_WIDTH);
        int boxWidth = Math.min(limit, Math.max(MIN_WIDTH, contentWidth + 4));
        List<String> box = TerminalLayout.box(title, wrapped, boxWidth, 0);
        TerminalLayout.printLeftAligned(output, box, prompt);
    }
}
