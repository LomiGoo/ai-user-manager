package local.aiusermanager.providers.antigravity.launcher;
import local.aiusermanager.providers.antigravity.installation.AntigravityExecutable;

import java.io.IOException;
import java.util.List;
import java.util.function.Supplier;

/** Starts the installed Antigravity CLI without changing its environment or authentication. */
public final class AntigravityLauncher {
    private final Supplier<List<String>> commandSupplier;
    public AntigravityLauncher() { this(AntigravityExecutable::command); }
    public AntigravityLauncher(Supplier<List<String>> commandSupplier) { this.commandSupplier = commandSupplier; }
    public boolean isAvailable() { return commandSupplier.get() != null; }
    public void launch() throws IOException {
        List<String> command = commandSupplier.get();
        if (command == null) throw new IOException("Antigravity CLI (agy) was not found.");
        new ProcessBuilder(command).inheritIO().start();
    }
}
