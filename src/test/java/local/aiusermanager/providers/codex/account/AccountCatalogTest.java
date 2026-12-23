package local.aiusermanager.providers.codex.account;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AccountCatalogTest {
    @TempDir Path home;

    @Test void discoversCodexHomesDynamicallyWithoutHardcodedAccountEntries() throws Exception {
        Files.createDirectory(home.resolve(".codex"));
        Files.createDirectory(home.resolve(".codex-worker1"));
        Files.createDirectory(home.resolve(".codex-personal-team"));
        Files.createDirectory(home.resolve(".codex-vscode-data"));
        Files.createDirectory(home.resolve(".codex-android-studio-data"));
        Files.createDirectory(home.resolve(".other-app"));
        assertEquals(Set.of("Codex", "Worker1", "Personal Team"), aliases());

        Files.createDirectory(home.resolve(".codex-new-account"));
        assertEquals(Set.of("Codex", "Worker1", "Personal Team", "New Account"), aliases());
    }

    @Test void ignoresEmptyCodexSuffixAndNonDirectories() throws Exception {
        Files.createDirectory(home.resolve(".codex-"));
        Files.writeString(home.resolve(".codex-not-a-directory"), "file");
        assertTrue(AccountCatalog.discover(home).isEmpty());
    }

    @Test void rejectsAccountDirectoryLinksThatResolveOutsideTheProfile() throws Exception {
        Path profile = Files.createDirectory(home.resolve("profile"));
        Path outside = Files.createDirectory(home.resolve("outside"));
        Files.createSymbolicLink(profile.resolve(".codex-external"), outside);
        assertTrue(AccountCatalog.discover(profile).isEmpty());
    }

    @Test void stripsTerminalControlsFromConfiguredAliases() {
        var account = new AccountConfiguration("Safe\u001b[31mName", home.resolve(".codex-test"));
        assertEquals("Safe[31mName", account.alias());
    }

    @Test void rejectsDirectoriesReservedForOtherApplications() {
        assertThrows(IllegalArgumentException.class, () -> new AccountConfiguration("VS Code data",
                home.resolve(".codex-vscode-data")));
        assertThrows(IllegalArgumentException.class, () -> new AccountConfiguration("Android data",
                home.resolve(".codex-android-studio-data")));
        assertThrows(IllegalArgumentException.class, () -> new AccountConfiguration("VS Code", home.resolve(".vscode")));
    }

    private Set<String> aliases() {
        return AccountCatalog.discover(home).stream().map(AccountConfiguration::alias).collect(Collectors.toSet());
    }
}
