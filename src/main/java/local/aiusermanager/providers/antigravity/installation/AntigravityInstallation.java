package local.aiusermanager.providers.antigravity.installation;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Independently locates the Antigravity desktop app and agy CLI without reading user data. */
public final class AntigravityInstallation {
    private final Path desktop;
    private final Path cli;

    private AntigravityInstallation(Path desktop, Path cli) { this.desktop = desktop; this.cli = cli; }

    public static AntigravityInstallation detect() { return detect(System.getenv(), Path.of(System.getProperty("user.home", "."))); }

    static AntigravityInstallation detect(Map<String, String> environment, Path userHome) {
        return new AntigravityInstallation(findDesktop(environment, userHome), findCli(environment));
    }

    public Path desktopPath() { return desktop; }
    public Path cliPath() { return cli; }
    public boolean desktopInstalled() { return desktop != null; }
    public boolean cliInstalled() { return cli != null; }

    private static Path findDesktop(Map<String, String> env, Path userHome) {
        List<Path> candidates = new ArrayList<>();
        String local = env.get("LOCALAPPDATA");
        if (local != null) {
            Path base = Path.of(local);
            candidates.add(base.resolve("Programs/Antigravity/Antigravity.exe"));
            candidates.add(base.resolve("Antigravity/Antigravity.exe"));
        }
        addIfSet(candidates, env.get("ProgramFiles"), "Antigravity/Antigravity.exe");
        addIfSet(candidates, env.get("ProgramFiles(x86)"), "Antigravity/Antigravity.exe");
        candidates.add(userHome.resolve("AppData/Local/Programs/Antigravity/Antigravity.exe"));
        for (Path candidate : candidates) if (Files.isRegularFile(candidate)) return candidate.toAbsolutePath().normalize();
        return null;
    }

    private static void addIfSet(List<Path> candidates, String base, String suffix) {
        if (base != null && !base.isBlank()) candidates.add(Path.of(base).resolve(suffix));
    }

    private static Path findCli(Map<String, String> env) {
        String local = env.get("LOCALAPPDATA");
        if (local != null) {
            Path installed = Path.of(local, "agy", "bin", "agy.exe");
            if (Files.isRegularFile(installed)) return installed.toAbsolutePath().normalize();
        }
        String path = env.getOrDefault("PATH", env.get("Path"));
        if (path != null) for (String entry : path.split(java.util.regex.Pattern.quote(File.pathSeparator))) {
            if (entry.isBlank()) continue;
            Path candidate = Path.of(entry).resolve(isWindows() ? "agy.exe" : "agy");
            if (Files.isRegularFile(candidate)) return candidate.toAbsolutePath().normalize();
        }
        return null;
    }

    private static boolean isWindows() { return System.getProperty("os.name", "").toLowerCase(java.util.Locale.ROOT).contains("win"); }
}
