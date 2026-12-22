package local.codex.tracker.cli;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

/** Shared compact box layout and best-effort terminal viewport detection. */
final class TerminalLayout {
    private TerminalLayout() { }

    static List<String> box(String title, List<String> body, int minimumWidth, int terminalWidth) {
        List<String> spacedBody = spaceSections(body);
        int width = Math.max(minimumWidth, spacedBody.stream().mapToInt(String::length).max().orElse(0));
        if (terminalWidth > 0) width = Math.min(width, Math.max(1, terminalWidth - 4));
        List<String> lines = new ArrayList<>();
        String border = "+" + "-".repeat(width + 2) + "+";
        lines.add(border);
        for (String titleLine : wrap(title, width)) lines.add(frame(titleLine, width, true));
        lines.add(border);
        for (String line : spacedBody) {
            if (line.equals(TerminalMenu.DIVIDER)) lines.add(border);
            else lines.add(frame(line, width, isHeading(line)));
        }
        lines.add(border);
        return lines;
    }

    static void printLeftAligned(PrintStream output, List<String> frame, String prompt) {
        StringBuilder rendered = new StringBuilder();
        for (String line : frame) rendered.append(line).append(System.lineSeparator());
        rendered.append(System.lineSeparator()).append(prompt);
        output.print(rendered);
        output.flush();
    }

    static Size detect(PrintStream output) {
        int width = env("COLUMNS"), height = env("LINES");
        if (output != System.out) return new Size(width, height);
        Size detected = isWindows() ? detectWindows(width, height) : detectUnix(width, height);
        return new Size(detected.width() > 0 ? detected.width() : width,
                detected.height() > 0 ? detected.height() : height);
    }

    private static Size detectWindows(int width, int height) {
        try {
            String query = "$size = $Host.UI.RawUI.WindowSize; Write-Output $size.Width; Write-Output $size.Height";
            Process process = new ProcessBuilder("powershell.exe", "-NoProfile", "-NonInteractive", "-Command", query)
                    .redirectErrorStream(true).start();
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
                width = parse(reader.readLine(), width);
                height = parse(reader.readLine(), height);
            }
            if (process.waitFor(1, TimeUnit.SECONDS)) return new Size(width, height);
            process.destroyForcibly();
        } catch (Exception ignored) { }
        return new Size(width, height);
    }

    private static Size detectUnix(int width, int height) {
        try {
            Process process = new ProcessBuilder("stty", "size").redirectInput(ProcessBuilder.Redirect.INHERIT).start();
            String result;
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
                result = reader.readLine();
            }
            if (!process.waitFor(1, TimeUnit.SECONDS)) {
                process.destroyForcibly();
                return new Size(width, height);
            }
            if (result != null) {
                String[] dimensions = result.trim().split("\\s+");
                if (dimensions.length == 2) return new Size(parse(dimensions[1], width), parse(dimensions[0], height));
            }
        } catch (Exception ignored) { }
        return new Size(width, height);
    }

    static List<String> wrap(String value, int width) {
        List<String> lines = new ArrayList<>();
        if (value.isEmpty()) return List.of("");
        for (int start = 0; start < value.length(); start += width) lines.add(value.substring(start, Math.min(value.length(), start + width)));
        return lines;
    }

    private static String frame(String text, int width, boolean center) {
        int padding = center ? Math.max(0, (width - text.length()) / 2) : 0;
        String inside = " ".repeat(padding) + text;
        return "| " + inside + " ".repeat(Math.max(0, width - inside.length())) + " |";
    }

    private static boolean isHeading(String text) {
        return text.equals("ACCOUNTS") || text.equals("ACTIONS") || text.equals("MAIN MENU")
                || text.equals("UPDATE AVAILABLE")
                || text.equals("NAVIGATION") || text.equals("QUICK ACCESS")
                || text.equals("CODEX LAUNCHER") || text.equals("VISUAL STUDIO CODE")
                || text.equals("ANDROID STUDIO");
    }

    private static List<String> spaceSections(List<String> body) {
        List<String> spaced = new ArrayList<>();
        addBlank(spaced);
        for (String line : body) {
            if (isHeading(line)) {
                while (!spaced.isEmpty() && spaced.get(spaced.size() - 1).isEmpty()) {
                    spaced.remove(spaced.size() - 1);
                }
                addBlank(spaced);
                spaced.add(line);
                addBlank(spaced);
            } else if (line.isEmpty()) {
                addBlank(spaced);
            } else {
                spaced.add(line);
            }
        }
        return spaced;
    }

    private static void addBlank(List<String> lines) {
        if (lines.isEmpty() || !lines.get(lines.size() - 1).isEmpty()) lines.add("");
    }

    private static int env(String key) {
        try { return Math.max(0, Integer.parseInt(System.getenv(key))); }
        catch (RuntimeException ignored) { return 0; }
    }

    private static int parse(String value, int fallback) {
        try { return Math.max(0, Integer.parseInt(value.trim())); }
        catch (RuntimeException ignored) { return fallback; }
    }

    private static boolean isWindows() {
        return System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");
    }

    record Size(int width, int height) { }
}
