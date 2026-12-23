package local.aiusermanager.providers.codex.process;

import local.aiusermanager.providers.codex.account.AccountConfiguration;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Starts and owns at most one App Server process for each configured alias. */
public final class AppServerProcessManager implements AutoCloseable {
    private final CodexExecutableLocator locator;
    private final Path explicitExecutable;
    private final Map<String, AppServerProcess> processes = new LinkedHashMap<>();

    public AppServerProcessManager() {
        this.locator = new CodexExecutableLocator();
        this.explicitExecutable = null;
    }

    /** Creates a manager using a specific executable, useful for controlled local integrations. */
    public AppServerProcessManager(Path executableForTest) {
        this.locator = new CodexExecutableLocator();
        this.explicitExecutable = executableForTest;
    }

    public synchronized AppServerProcess start(AccountConfiguration account) throws IOException {
        AppServerProcess existing = processes.get(account.alias());
        if (existing != null && existing.isAlive()) return existing;
        if (existing != null) existing.close();

        ProcessBuilder builder;
        if (explicitExecutable == null) {
            CodexExecutableLocator.Runtime runtime = locator.locate();
            List<String> command = new ArrayList<>(runtime.commandPrefix());
            command.add("app-server");
            builder = new ProcessBuilder(command);
        } else {
            Path executable = explicitExecutable.toAbsolutePath().normalize();
            if (!java.nio.file.Files.isRegularFile(executable) || !java.nio.file.Files.isReadable(executable))
                throw new IOException("Explicit Codex executable is not a readable file.");
            String name = executable.getFileName().toString().toLowerCase(java.util.Locale.ROOT);
            if (name.endsWith(".exe")) {
                builder = new ProcessBuilder(executable.toString(), "app-server");
            } else if (name.endsWith(".cmd") || name.endsWith(".bat")) {
                String value = executable.toString();
                if (value.matches(".*[&|<>^()%!\\\"\\r\\n].*"))
                    throw new IOException("Explicit command script path contains unsafe shell characters.");
                // Retain legacy script integration for trusted paths, rejecting cmd metacharacters first.
                builder = new ProcessBuilder("cmd.exe", "/d", "/c", value, "app-server");
            } else {
                throw new IOException("Explicit Codex executable must be an .exe, .cmd, or .bat file.");
            }
        }
        builder.environment().put("CODEX_HOME", account.codexHome().toString());
        Process process = builder.start();
        AppServerProcess managed = new AppServerProcess(account, process);
        processes.put(account.alias(), managed);
        return managed;
    }

    public synchronized List<AppServerProcess> startAll(List<AccountConfiguration> accounts) throws IOException {
        List<AppServerProcess> started = new ArrayList<>();
        for (AccountConfiguration account : accounts) started.add(start(account));
        return List.copyOf(started);
    }

    public synchronized List<AppServerProcess> processes() { return List.copyOf(processes.values()); }

    @Override
    public synchronized void close() {
        processes.values().forEach(AppServerProcess::close);
        processes.clear();
    }
}
