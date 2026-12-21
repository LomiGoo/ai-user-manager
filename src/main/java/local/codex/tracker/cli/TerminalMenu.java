package local.codex.tracker.cli;

import java.io.PrintStream;
import java.util.ArrayList;
import java.util.List;

/** Renders the shared compact menu frame used by the application modules. */
final class TerminalMenu {
    private static final int MIN_WIDTH = 58;
    private TerminalMenu() { }

    static void render(PrintStream output, String title, List<String> body, String prompt) {
        TerminalLayout.Size size = TerminalLayout.detect(output);
        int limit = size.width() > 0 ? Math.max(1, size.width() - 4) : Integer.MAX_VALUE;
        List<String> wrapped = new ArrayList<>();
        for (String line : body) wrapped.addAll(TerminalLayout.wrap(line, limit));
        List<String> box = TerminalLayout.box(title, wrapped, MIN_WIDTH, 0);
        TerminalLayout.printCentered(output, box, prompt, size);
    }
}
