package local.codex.tracker.process;

import local.codex.tracker.config.AccountConfiguration;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Starts supported desktop applications from validated Windows install locations. */
public final class ApplicationLauncher {
    public enum Target { VISUAL_STUDIO_CODE, ANDROID_STUDIO }
    private final Map<String, String> environment;

    public ApplicationLauncher() { this(System.getenv()); }

    ApplicationLauncher(Map<String, String> environment) {
        this.environment = Map.copyOf(environment);
    }

    public boolean isAvailable(Target target) { return executableFor(target) != null; }

    public void launch(Target target, AccountConfiguration account) throws IOException {
        Path executable = executableFor(target);
        if (executable == null) throw new IOException(target == Target.VISUAL_STUDIO_CODE
                ? "Visual Studio Code was not found in a validated installation location."
                : "Android Studio was not found. Set ANDROID_STUDIO_HOME or install it in a standard location.");
        if (isRunning(executable)) throw new IOException("Close "
                + (target == Target.VISUAL_STUDIO_CODE ? "Visual Studio Code" : "Android Studio")
                + " completely before switching Codex accounts, then launch it again.");
        List<String> command = new ArrayList<>();
        command.add(executable.toString());
        if (target == Target.VISUAL_STUDIO_CODE) command.add("--new-window");
        ProcessBuilder builder = new ProcessBuilder(command);
        configureAccountEnvironment(builder.environment(), target, account);
        builder.start();
    }

    static void configureAccountEnvironment(Map<String, String> childEnvironment, Target target,
                                            AccountConfiguration account) {
        // Android Studio has no Codex account integration. Keep its inherited environment
        // untouched so Codex account selection cannot leak into unrelated IDE processes.
        if (target == Target.VISUAL_STUDIO_CODE) {
            childEnvironment.put("CODEX_HOME", account.codexHome().toString());
        }
    }

    private boolean isRunning(Path executable) {
        String expected = executable.getFileName().toString();
        return ProcessHandle.allProcesses().anyMatch(process -> process.info().command()
                .map(command -> {
                    try { return Path.of(command).getFileName().toString().equalsIgnoreCase(expected); }
                    catch (RuntimeException ignored) { return false; }
                }).orElse(false));
    }

    private Path executableFor(Target target) {
        List<Path> trustedRoots = trustedRoots();
        List<Path> candidates = new ArrayList<>();
        if (target == Target.VISUAL_STUDIO_CODE) {
            addHomeCandidate(candidates, environment.get("VSCODE_HOME"), "Code.exe");
            addHomeCandidate(candidates, environment.get("LOCALAPPDATA"), "Programs", "Microsoft VS Code", "Code.exe");
            addHomeCandidate(candidates, environment.get("ProgramFiles"), "Microsoft VS Code", "Code.exe");
            addHomeCandidate(candidates, environment.get("ProgramFiles(x86)"), "Microsoft VS Code", "Code.exe");
            addPathCandidates(candidates, List.of("Code.exe"), systemInstallRoots());
        } else {
            addHomeCandidate(candidates, environment.get("ANDROID_STUDIO_HOME"), "bin", "studio64.exe");
            addHomeCandidate(candidates, environment.get("STUDIO_HOME"), "bin", "studio64.exe");
            addHomeCandidate(candidates, environment.get("ProgramFiles"), "Android", "Android Studio", "bin", "studio64.exe");
            addHomeCandidate(candidates, environment.get("ProgramFiles(x86)"), "Android", "Android Studio", "bin", "studio64.exe");
            addHomeCandidate(candidates, environment.get("LOCALAPPDATA"), "Programs", "Android Studio", "bin", "studio64.exe");
            addPathCandidates(candidates, List.of("studio64.exe"), systemInstallRoots());
        }
        for (Path candidate : candidates) {
            Path validated = validate(candidate, trustedRoots);
            if (validated != null) return validated;
        }
        return null;
    }

    private List<Path> trustedRoots() {
        List<Path> roots = new ArrayList<>();
        addRoot(roots, environment.get("ProgramFiles"));
        addRoot(roots, environment.get("ProgramFiles(x86)"));
        addRoot(roots, environment.get("LOCALAPPDATA"));
        addConfiguredRoot(roots, environment.get("ANDROID_STUDIO_HOME"));
        addConfiguredRoot(roots, environment.get("STUDIO_HOME"));
        addConfiguredRoot(roots, environment.get("VSCODE_HOME"));
        return roots;
    }

    private void addConfiguredRoot(List<Path> roots, String value) {
        if (value == null || value.isBlank()) return;
        try {
            Path configured = Path.of(value).toRealPath();
            boolean userInstall = environment.containsKey("LOCALAPPDATA")
                    && configured.startsWith(Path.of(environment.get("LOCALAPPDATA")).toRealPath());
            boolean systemInstall = systemInstallRoots().stream().anyMatch(configured::startsWith);
            if (userInstall || systemInstall) roots.add(configured);
        } catch (Exception ignored) { }
    }

    private List<Path> systemInstallRoots() {
        List<Path> roots = new ArrayList<>();
        addRoot(roots, environment.get("ProgramFiles"));
        addRoot(roots, environment.get("ProgramFiles(x86)"));
        return roots;
    }

    private void addRoot(List<Path> roots, String value) {
        if (value == null || value.isBlank()) return;
        try { roots.add(Path.of(value).toRealPath()); }
        catch (Exception ignored) { }
    }

    private void addHomeCandidate(List<Path> candidates, String home, String... children) {
        if (home == null || home.isBlank()) return;
        try {
            Path path = Path.of(home);
            for (String child : children) path = path.resolve(child);
            candidates.add(path);
        } catch (RuntimeException ignored) { }
    }

    private void addPathCandidates(List<Path> candidates, List<String> names, List<Path> roots) {
        String value = environment.getOrDefault("PATH", environment.get("Path"));
        if (value == null) return;
        for (String directory : value.split(java.util.regex.Pattern.quote(java.io.File.pathSeparator))) {
            if (directory.isBlank()) continue;
            try {
                Path folder = Path.of(directory).toRealPath();
                if (roots.stream().noneMatch(folder::startsWith)) continue;
                for (String name : names) candidates.add(folder.resolve(name));
            } catch (Exception ignored) { }
        }
    }

    private Path validate(Path candidate, List<Path> roots) {
        try {
            if (Files.isSymbolicLink(candidate) || !Files.isRegularFile(candidate) || !Files.isReadable(candidate)) return null;
            Path real = candidate.toRealPath();
            if (!real.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".exe")) return null;
            return roots.stream().anyMatch(real::startsWith) ? real : null;
        } catch (Exception ignored) { return null; }
    }
}
