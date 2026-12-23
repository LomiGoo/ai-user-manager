package local.aiusermanager.providers.antigravity.launcher;
import local.aiusermanager.providers.antigravity.installation.AntigravityInstallation;

import java.io.IOException;
import java.nio.file.Path;
import java.util.function.Supplier;

/** Starts the desktop executable directly, independently of the Antigravity CLI. */
public final class AntigravityDesktopLauncher {
    private final Supplier<Path> executable;
    public AntigravityDesktopLauncher() { this(() -> AntigravityInstallation.detect().desktopPath()); }
    public AntigravityDesktopLauncher(Supplier<Path> executable) { this.executable = executable; }
    public boolean isAvailable() { Path path = executable.get(); return path != null && java.nio.file.Files.isRegularFile(path); }
    public void launch() throws IOException {
        Path path = executable.get();
        if (path == null || !java.nio.file.Files.isRegularFile(path))
            throw new IOException("Antigravity desktop app was not found. Install it from antigravity.google/download.");
        new ProcessBuilder(path.toAbsolutePath().toString()).start();
    }
}
