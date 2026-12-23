package local.aiusermanager.providers.antigravity.installation;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class AntigravityInstallationTest {
    @TempDir Path temp;

    @Test void detectsDesktopAndCliIndependentlyAtDefaultLocations() throws Exception {
        Path local = Files.createDirectories(temp.resolve("local"));
        Path desktop = Files.createDirectories(local.resolve("Programs/Antigravity")).resolve("Antigravity.exe");
        Path cli = Files.createDirectories(local.resolve("agy/bin")).resolve("agy.exe");
        Files.createFile(desktop); Files.createFile(cli);
        var found = AntigravityInstallation.detect(Map.of("LOCALAPPDATA", local.toString()), temp);
        assertTrue(found.desktopInstalled()); assertTrue(found.cliInstalled());
        assertEquals(desktop.toAbsolutePath(), found.desktopPath());
        assertEquals(cli.toAbsolutePath(), found.cliPath());
    }

    @Test void detectsDesktopWithoutCli() throws Exception {
        Path desktop = Files.createDirectories(temp.resolve("Programs/Antigravity")).resolve("Antigravity.exe");
        Files.createFile(desktop);
        var found = AntigravityInstallation.detect(Map.of("LOCALAPPDATA", temp.toString()), temp);
        assertTrue(found.desktopInstalled()); assertFalse(found.cliInstalled());
    }

    @Test void detectsCliWithoutDesktopFromPath() throws Exception {
        Path bin = Files.createDirectories(temp.resolve("custom/bin"));
        Path cli = Files.createFile(bin.resolve("agy.exe"));
        var found = AntigravityInstallation.detect(Map.of("PATH", bin.toString()), temp);
        assertFalse(found.desktopInstalled()); assertTrue(found.cliInstalled());
        assertEquals(cli.toAbsolutePath(), found.cliPath());
    }

    @Test void detectsDesktopInNonDefaultProgramFilesDirectory() throws Exception {
        Path custom = Files.createDirectories(temp.resolve("custom/apps/Antigravity")).resolve("Antigravity.exe");
        Files.createFile(custom);
        var found = AntigravityInstallation.detect(Map.of("ProgramFiles", temp.resolve("custom/apps").toString()), temp);
        assertTrue(found.desktopInstalled());
        assertEquals(custom.toAbsolutePath(), found.desktopPath());
        assertFalse(found.cliInstalled());
    }

    @Test void reportsBothMissingAndIgnoresInvalidInstallPaths() throws Exception {
        Path local = Files.createDirectories(temp.resolve("local"));
        Files.createDirectories(local.resolve("Programs/Antigravity"));
        Files.createDirectories(local.resolve("agy/bin"));
        var missing = AntigravityInstallation.detect(Map.of("LOCALAPPDATA", local.toString(), "PATH", temp.toString()), temp);
        assertFalse(missing.desktopInstalled()); assertFalse(missing.cliInstalled());
        assertNull(missing.desktopPath()); assertNull(missing.cliPath());
    }
}
