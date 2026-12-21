package local.codex.tracker.cli;

import local.codex.tracker.usage.MultiAccountManager;
import local.codex.tracker.update.GitHubReleaseChecker;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.net.URI;
import java.util.Optional;
import java.util.Scanner;

import static org.junit.jupiter.api.Assertions.assertTrue;

class UserManagerCliTest {
    @Test void launcherCategoriesAndAccountPickerNavigateBackToMainMenu() {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (MultiAccountManager accounts = new MultiAccountManager();
             Scanner input = new Scanner("2\n0\n0\n");
             PrintStream output = new PrintStream(bytes, true, StandardCharsets.UTF_8)) {
            new UserManagerCli(accounts, input, output).run();
        }
        String rendered = bytes.toString(StandardCharsets.UTF_8);
        assertTrue(rendered.contains("CODEX USER MANAGER"), rendered);
        assertTrue(rendered.contains("CODEX LAUNCHER"), rendered);
        assertTrue(rendered.contains("Exiting Codex User Manager"), rendered);
    }

    @Test void updateNoticeAppearsAboveMainMenuAndOffersReleaseLink() {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        GitHubReleaseChecker.Update update = new GitHubReleaseChecker.Update("1.0.0", "1.0.1",
                URI.create("https://github.com/LomiGoo/codex-user-manager/releases/tag/v1.0.1"));
        try (MultiAccountManager accounts = new MultiAccountManager();
             Scanner input = new Scanner("0\n");
             PrintStream output = new PrintStream(bytes, true, StandardCharsets.UTF_8)) {
            new UserManagerCli(accounts, input, output, Optional.of(update)).run();
        }
        String rendered = bytes.toString(StandardCharsets.UTF_8);
        assertTrue(rendered.indexOf("UPDATE AVAILABLE") < rendered.indexOf("MAIN MENU"), rendered);
        assertTrue(rendered.contains("Installed version: 1.0.0"), rendered);
        assertTrue(rendered.contains("Latest version: 1.0.1"), rendered);
        assertTrue(rendered.contains("[V] View Release"), rendered);
    }
}
