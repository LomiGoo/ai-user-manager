package local.aiusermanager.providers.antigravity.installation;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

class AntigravityCliInstallerTest {
    @Test void verifiesExistingCliWithoutRunningInstaller() {
        Path exe = Path.of("agy.exe");
        var installer = new AntigravityCliInstaller((command, timeout) -> {
            assertEquals(List.of(exe.toString(), "--version"), command);
            return new AntigravityCliInstaller.CommandResult(0, "1.6.3", "", false);
        }, () -> exe, true);
        var result = installer.ensureInstalled();
        assertEquals(AntigravityCliInstaller.Status.READY, result.status());
        assertEquals(exe, result.executable());
    }

    @Test void usesOnlyOfficialWindowsInstallerAndVerifiesIt() {
        Path exe = Path.of("agy.exe");
        AtomicReference<Path> detected = new AtomicReference<>();
        var installer = new AntigravityCliInstaller((command, timeout) -> {
            if (command.stream().anyMatch(part -> part.contains("install.ps1"))) {
                assertTrue(command.getLast().contains("antigravity.google/cli/install.ps1"));
                detected.set(exe);
                return new AntigravityCliInstaller.CommandResult(0, "installed", "", false);
            }
            return new AntigravityCliInstaller.CommandResult(0, "1.6.3", "", false);
        }, detected::get, true);
        var result = installer.ensureInstalled();
        assertEquals(AntigravityCliInstaller.Status.INSTALLED, result.status());
    }

    @Test void reportsInstallerAndVerificationFailures() {
        var failed = new AntigravityCliInstaller((command, timeout) -> {
            throw new IOException("network unavailable");
        }, () -> null, true).ensureInstalled();
        assertEquals(AntigravityCliInstaller.Status.INSTALL_FAILED, failed.status());

        var verifyFailed = new AntigravityCliInstaller((command, timeout) ->
                new AntigravityCliInstaller.CommandResult(1, "", "failed", false), () -> Path.of("agy.exe"), true).ensureInstalled();
        assertEquals(AntigravityCliInstaller.Status.VERIFICATION_FAILED, verifyFailed.status());
    }

    @Test void doesNotAttemptNonWindowsInstall() {
        var result = new AntigravityCliInstaller((command, timeout) -> fail("installer should not run"), () -> null, false).ensureInstalled();
        assertEquals(AntigravityCliInstaller.Status.UNSUPPORTED_PLATFORM, result.status());
    }
}
