package local.aiusermanager.cli.layout;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.PrintStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

/** Shared compact box layout and best-effort terminal viewport detection. */
public final class TerminalLayout {
    private static final BorderStyle BORDER_STYLE = detectBorderStyle();
    private TerminalLayout() { }

    public static List<String> box(String title, List<String> body, int minimumWidth, int terminalWidth) {
        List<String> spacedBody = spaceSections(body);
        int width = Math.max(minimumWidth, spacedBody.stream().mapToInt(String::length).max().orElse(0));
        if (terminalWidth > 0) width = Math.min(width, Math.max(1, terminalWidth - 4));
        List<String> lines = new ArrayList<>();
        String border = BORDER_STYLE.topLeft() + BORDER_STYLE.horizontal().repeat(width + 2) + BORDER_STYLE.topRight();
        lines.add(border);
        for (String titleLine : wrap(title, width)) lines.add(frame(titleLine, width, true));
        lines.add(border);
        for (String line : spacedBody) {
            if (line.equals(TerminalMenu.DIVIDER))
                lines.add(BORDER_STYLE.leftIntersection() + BORDER_STYLE.horizontal().repeat(width + 2)
                        + BORDER_STYLE.rightIntersection());
            else lines.add(frame(line, width, isHeading(line)));
        }
        lines.add(BORDER_STYLE.bottomLeft() + BORDER_STYLE.horizontal().repeat(width + 2) + BORDER_STYLE.bottomRight());
        return lines;
    }

    public static void printLeftAligned(PrintStream output, List<String> frame, String prompt) {
        StringBuilder rendered = new StringBuilder();
        if (output == System.out && supportsScreenControl()) {
            // Clear any previous prompt or partial line, then redraw from the viewport origin.
            rendered.append("\u001b[0m\u001b[2J\u001b[H");
        }
        for (String line : frame) rendered.append(line).append(System.lineSeparator());
        rendered.append(System.lineSeparator()).append(prompt);
        output.print(rendered);
        output.flush();
    }

    private static boolean supportsScreenControl() {
        if (System.console() != null) return true;
        return System.getenv("WT_SESSION") != null || System.getenv("ANSICON") != null
                || System.getenv("ConEmuANSI") != null
                || (System.getenv("TERM") != null && !System.getenv("TERM").equalsIgnoreCase("dumb"));
    }

    public static Size detect(PrintStream output) {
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

    public static List<String> wrap(String value, int width) {
        List<String> lines = new ArrayList<>();
        if (value.isEmpty()) return List.of("");
        for (int start = 0; start < value.length(); start += width) lines.add(value.substring(start, Math.min(value.length(), start + width)));
        return lines;
    }

    public static List<String> wrapIndented(String value, int width) {
        int indentation = 0;
        while (indentation < value.length() && Character.isWhitespace(value.charAt(indentation))) indentation++;
        if (indentation == 0) return wrap(value, width);

        int prefixWidth = Math.min(indentation, Math.max(0, width - 1));
        String prefix = " ".repeat(prefixWidth);
        int textWidth = Math.max(1, width - prefixWidth);
        String text = value.substring(indentation);
        List<String> lines = new ArrayList<>();
        while (!text.isEmpty()) {
            if (text.length() <= textWidth) {
                lines.add(prefix + text);
                break;
            }
            int breakAt = text.lastIndexOf(' ', textWidth);
            if (breakAt <= 0) breakAt = textWidth;
            lines.add(prefix + text.substring(0, breakAt));
            text = text.substring(breakAt).stripLeading();
        }
        if (lines.isEmpty()) lines.add(prefix);
        return lines;
    }

    private static String frame(String text, int width, boolean center) {
        int padding = center ? Math.max(0, (width - text.length()) / 2) : 0;
        String inside = " ".repeat(padding) + text;
        return BORDER_STYLE.vertical() + " " + inside + " ".repeat(Math.max(0, width - inside.length()))
                + " " + BORDER_STYLE.vertical();
    }

    private static BorderStyle detectBorderStyle() {
        Charset charset = System.console() == null ? Charset.defaultCharset() : System.console().charset();
        boolean windowsTerminal = !isWindows() || System.getenv("WT_SESSION") != null;
        String glyphs = "\u2501\u2503\u250f\u2513\u2517\u251b\u2523\u252b";
        if (windowsTerminal && charset.newEncoder().canEncode(glyphs))
            return new BorderStyle("\u2501", "\u2503", "\u250f", "\u2513", "\u2517", "\u251b", "\u2523", "\u252b");
        return new BorderStyle("-", "|", "+", "+", "+", "+", "+", "+");
    }

    private record BorderStyle(String horizontal, String vertical, String topLeft, String topRight,
                               String bottomLeft, String bottomRight, String leftIntersection,
                               String rightIntersection) { }

    private static boolean isHeading(String text) {
        return text.equals("ACCOUNTS") || text.equals("ACTIONS") || text.equals("MAIN MENU") || text.equals("USAGE TRACKER")
                || text.equals("CODEX") || text.equals("GEMINI - ANTIGRAVITY")
                || text.equals("UPDATE AVAILABLE")
                || text.equals("NAVIGATION") || text.equals("QUICK ACCESS")
                || text.equals("CODEX LAUNCHER") || text.equals("PLATFORM LAUNCHER")
                || text.equals("GOOGLE ACCOUNTS") || text.equals("VISUAL STUDIO CODE")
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

    public record Size(int width, int height) { }
}
