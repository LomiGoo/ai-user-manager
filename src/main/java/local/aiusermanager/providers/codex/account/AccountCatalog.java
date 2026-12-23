package local.aiusermanager.providers.codex.account;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Discovers local Codex homes and is the shared source for tracker and launcher accounts. */
public final class AccountCatalog {
    private AccountCatalog() { }

    public static List<AccountConfiguration> defaults() {
        String userProfile = System.getenv("USERPROFILE");
        if (userProfile == null || userProfile.isBlank()) userProfile = System.getProperty("user.home");
        if (userProfile == null || userProfile.isBlank()) return List.of();
        return discover(Path.of(userProfile));
    }

    public static List<AccountConfiguration> discover(Path userHome) {
        if (userHome == null) return List.of();
        final Path home;
        try {
            home = userHome.toRealPath();
        } catch (IOException | SecurityException inaccessible) {
            return List.of();
        }
        if (!Files.isDirectory(home) || !Files.isReadable(home)) return List.of();

        Map<Path, AccountConfiguration> discovered = new LinkedHashMap<>();
        Set<String> aliases = new HashSet<>();
        try (DirectoryStream<Path> entries = Files.newDirectoryStream(home)) {
            List<Path> paths = new ArrayList<>();
            entries.forEach(paths::add);
            paths.sort(Comparator.comparing(p -> p.getFileName().toString().toLowerCase(Locale.ROOT)));
            for (Path path : paths) {
                String name = path.getFileName().toString();
                String normalizedName = name.toLowerCase(Locale.ROOT);
                if (!isCodexHomeDirectory(normalizedName)) continue;
                try {
                    // Account homes must be immediate, real directories below the selected
                    // profile. Do not follow junctions/symlinks into unrelated locations.
                    if (Files.isSymbolicLink(path) || !Files.isDirectory(path) || !Files.isReadable(path)) continue;
                    Path normalized = path.toRealPath();
                    if (!home.equals(normalized.getParent())) continue;
                    String alias = aliasFor(name);
                    if (discovered.containsKey(normalized) || !aliases.add(alias.toLowerCase(Locale.ROOT))) continue;
                    discovered.put(normalized, new AccountConfiguration(alias, normalized));
                } catch (IOException | SecurityException ignored) {
                    // A broken or inaccessible home should not prevent other accounts from loading.
                }
            }
        } catch (IOException | SecurityException ignored) {
            return List.of();
        }
        return List.copyOf(discovered.values());
    }

    private static boolean isCodexHomeDirectory(String normalizedName) {
        if (normalizedName.equals(".codex")) return true;
        if (!normalizedName.startsWith(".codex-") || normalizedName.length() == ".codex-".length()) return false;
        return !normalizedName.endsWith("-vscode-data")
                && !normalizedName.endsWith("-android-studio-data");
    }

    private static String aliasFor(String directoryName) {
        if (directoryName.equalsIgnoreCase(".codex")) return "Codex";
        String value = directoryName.substring(".codex-".length());
        StringBuilder alias = new StringBuilder(value.length());
        boolean capitalize = true;
        for (char c : value.toCharArray()) {
            if (c == '-' || c == '_' || c == '.') {
                alias.append(' ');
                capitalize = true;
            } else if (!Character.isISOControl(c)) {
                alias.append(capitalize ? Character.toUpperCase(c) : c);
                capitalize = false;
            }
        }
        String safe = alias.toString().strip();
        if (safe.length() > 80) safe = safe.substring(0, 80).stripTrailing();
        return safe.isEmpty() ? "Codex Account" : safe;
    }
}
