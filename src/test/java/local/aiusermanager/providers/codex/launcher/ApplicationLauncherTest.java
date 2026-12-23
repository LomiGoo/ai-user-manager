package local.aiusermanager.providers.codex.launcher;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ApplicationLauncherTest {
    @TempDir Path temp;

    @Test void androidStudioAvailabilityTracksTheConfiguredInstallationDynamically() throws Exception {
        Path local = Files.createDirectory(temp.resolve("local"));
        Path install = local.resolve("Programs/Android Studio");
        ApplicationLauncher launcher = new ApplicationLauncher(Map.of("LOCALAPPDATA", local.toString(), "ANDROID_STUDIO_HOME", install.toString()));
        assertFalse(launcher.isAvailable(ApplicationLauncher.Target.ANDROID_STUDIO));

        Path executable = Files.createDirectories(install.resolve("bin")).resolve("studio64.exe");
        Files.createFile(executable);
        assertTrue(launcher.isAvailable(ApplicationLauncher.Target.ANDROID_STUDIO));
    }

    @Test void rejectsExecutablesFromUntrustedPathEntries() throws Exception {
        Path bin = Files.createDirectory(temp.resolve("vscode-bin"));
        Files.createFile(bin.resolve("Code.exe"));
        ApplicationLauncher launcher = new ApplicationLauncher(Map.of("PATH", bin.toString()));
        assertFalse(launcher.isAvailable(ApplicationLauncher.Target.VISUAL_STUDIO_CODE));
        assertFalse(launcher.isAvailable(ApplicationLauncher.Target.ANDROID_STUDIO));
    }

    @Test void acceptsExecutablesInExplicitUserInstallLocationWithoutCmd() throws Exception {
        Path local = Files.createDirectory(temp.resolve("local"));
        Path executable = Files.createDirectories(local.resolve("Programs/Microsoft VS Code")).resolve("Code.exe");
        Files.createFile(executable);
        ApplicationLauncher launcher = new ApplicationLauncher(Map.of("LOCALAPPDATA", local.toString()));
        assertTrue(launcher.isAvailable(ApplicationLauncher.Target.VISUAL_STUDIO_CODE));
    }

    @Test void accountEnvironmentIsAppliedToSelectedIde() {
        var account = new local.aiusermanager.providers.codex.account.AccountConfiguration("Work", temp.resolve(".codex-work"));
        Map<String, String> androidEnvironment = new HashMap<>(Map.of("CODEX_HOME", "existing-value", "PATH", "path"));
        ApplicationLauncher.configureAccountEnvironment(androidEnvironment,
                ApplicationLauncher.Target.ANDROID_STUDIO, account);
        assertTrue(androidEnvironment.get("CODEX_HOME").equals(account.codexHome().toString()));

        Map<String, String> vscodeEnvironment = new HashMap<>(Map.of("PATH", "path"));
        ApplicationLauncher.configureAccountEnvironment(vscodeEnvironment,
                ApplicationLauncher.Target.VISUAL_STUDIO_CODE, account);
        assertTrue(vscodeEnvironment.get("CODEX_HOME").equals(account.codexHome().toString()));
    }
}
