package local.aiusermanager.providers.antigravity.launcher;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;
import java.nio.file.Path;
import java.nio.file.Files;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.*;

class AntigravityLauncherTest {
    @TempDir Path temp;
    @Test void missingCliFailsGracefully() {
        AntigravityLauncher launcher = new AntigravityLauncher(() -> null);
        assertFalse(launcher.isAvailable());
        IOException error = assertThrows(IOException.class, launcher::launch);
        assertTrue(error.getMessage().contains("not found"));
    }

    @Test void invalidCliExecutableFailsWithActionableIOException() {
        AntigravityLauncher launcher = new AntigravityLauncher(() -> List.of(temp.resolve("missing/agy.exe").toString()));
        IOException error = assertThrows(IOException.class, launcher::launch);
        assertNotNull(error.getMessage());
    }

    @Test void missingDesktopAppFailsWithInstallGuidance() {
        var launcher = new AntigravityDesktopLauncher(() -> null);
        IOException error = assertThrows(IOException.class, launcher::launch);
        assertTrue(error.getMessage().contains("antigravity.google/download"));
    }

    @Test void invalidDesktopExecutableFailsWithInstallGuidance() throws Exception {
        Path invalid = Files.createFile(temp.resolve("not-an-app.exe"));
        var launcher = new AntigravityDesktopLauncher(() -> invalid);
        assertThrows(IOException.class, launcher::launch);
    }
}
