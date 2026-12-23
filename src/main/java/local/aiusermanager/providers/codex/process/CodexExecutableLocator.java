package local.aiusermanager.providers.codex.process;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/** Locates the per-user Codex executable or npm entry point without invoking a shell shim. */
public final class CodexExecutableLocator {
    public record Runtime(List<String> commandPrefix) { }

    public Runtime locate() throws IOException { return locate(System.getenv()); }

    Runtime locate(Map<String, String> environment) throws IOException {
        Path nativeExecutable = findExtensionExecutable(environment);
        if (nativeExecutable != null) return new Runtime(List.of(nativeExecutable.toString()));

        String appData = environment.get("APPDATA");
        if (appData == null || appData.isBlank()) throw new IOException("Codex installation was not found for this user.");
        Path npmRoot = Path.of(appData).resolve("npm").toAbsolutePath().normalize();
        Path script = npmRoot.resolve("node_modules").resolve("@openai").resolve("codex").resolve("bin").resolve("codex.js");
        Path validatedScript = regularFileBelow(script, npmRoot);
        if (validatedScript == null) throw new IOException("Codex installation was not found for this user.");
        Path node = findNode(environment);
        if (node == null) throw new IOException("A trusted Node.js installation was not found.");
        return new Runtime(List.of(node.toString(), validatedScript.toString()));
    }

    private Path findExtensionExecutable(Map<String, String> environment) {
        String profile = environment.getOrDefault("USERPROFILE", System.getProperty("user.home"));
        if (profile == null || profile.isBlank()) return null;
        Path home;
        try { home = Path.of(profile).toRealPath(); }
        catch (Exception ignored) { return null; }
        List<Path> extensionRoots = List.of(home.resolve(".vscode/extensions"), home.resolve(".vscode-insiders/extensions"));
        for (Path extensionRoot : extensionRoots) {
            if (!Files.isDirectory(extensionRoot) || Files.isSymbolicLink(extensionRoot)) continue;
            List<Path> candidates = new ArrayList<>();
            try (DirectoryStream<Path> entries = Files.newDirectoryStream(extensionRoot, "openai.chatgpt-*")) {
                for (Path entry : entries) if (Files.isDirectory(entry) && !Files.isSymbolicLink(entry)) candidates.add(entry);
            } catch (IOException | SecurityException ignored) { continue; }
            candidates.sort(Comparator.comparing((Path p) -> p.getFileName().toString()).reversed());
            for (Path entry : candidates) {
                Path executable = regularFileBelow(entry.resolve("bin/windows-x86_64/codex.exe"), extensionRoot);
                if (executable != null) return executable;
            }
        }
        return null;
    }

    private Path findNode(Map<String, String> environment) {
        List<Path> roots = new ArrayList<>();
        addRoot(roots, environment.get("ProgramFiles"));
        addRoot(roots, environment.get("ProgramFiles(x86)"));
        addRoot(roots, environment.get("LOCALAPPDATA"));
        List<Path> candidates = new ArrayList<>();
        add(candidates, environment.get("ProgramFiles"), "nodejs", "node.exe");
        add(candidates, environment.get("ProgramFiles(x86)"), "nodejs", "node.exe");
        add(candidates, environment.get("LOCALAPPDATA"), "Programs", "nodejs", "node.exe");
        String path = environment.getOrDefault("PATH", environment.get("Path"));
        if (path != null) for (String entry : path.split(java.util.regex.Pattern.quote(java.io.File.pathSeparator))) {
            if (entry.isBlank()) continue;
            try {
                Path directory = Path.of(entry).toRealPath();
                if (roots.stream().anyMatch(directory::startsWith)) candidates.add(directory.resolve("node.exe"));
            } catch (Exception ignored) { }
        }
        for (Path candidate : candidates) {
            Path found = regularFileBelow(candidate, roots);
            if (found != null) return found;
        }
        return null;
    }

    private void add(List<Path> candidates, String root, String... children) {
        if (root == null || root.isBlank()) return;
        try {
            Path candidate = Path.of(root);
            for (String child : children) candidate = candidate.resolve(child);
            candidates.add(candidate);
        } catch (RuntimeException ignored) { }
    }

    private void addRoot(List<Path> roots, String root) {
        if (root == null || root.isBlank()) return;
        try { roots.add(Path.of(root).toRealPath()); }
        catch (Exception ignored) { }
    }

    private Path regularFileBelow(Path path, Path root) {
        try { return regularFileBelow(path, List.of(root.toRealPath())); }
        catch (Exception ignored) { return null; }
    }

    private Path regularFileBelow(Path path, List<Path> roots) {
        try {
            if (Files.isSymbolicLink(path) || !Files.isRegularFile(path) || !Files.isReadable(path)) return null;
            Path real = path.toRealPath();
            return roots.stream().anyMatch(real::startsWith) ? real : null;
        } catch (Exception ignored) { return null; }
    }
}
