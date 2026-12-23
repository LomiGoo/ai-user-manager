package local.aiusermanager.cli.formatter;

import java.util.Arrays;
import java.util.List;

public final class CommandParser {
    public record Command(String name, List<String> arguments) { }
    public Command parse(String line) {
        if (line == null || line.isBlank()) return new Command("", List.of());
        List<String> words = Arrays.stream(line.trim().split("\\s+")).toList();
        return new Command(words.getFirst().toLowerCase(java.util.Locale.ROOT), words.subList(1, words.size()));
    }
}
