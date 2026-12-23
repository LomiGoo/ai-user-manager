package local.aiusermanager.cli.menu;

import local.aiusermanager.cli.input.MenuInput;

import local.aiusermanager.providers.codex.account.MultiAccountManager;
import local.aiusermanager.core.update.GitHubReleaseChecker;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.net.URI;
import java.util.Scanner;

import static org.junit.jupiter.api.Assertions.assertTrue;

class UserManagerCliTest {
    @Test void launcherCategoriesAndAccountPickerNavigateBackToMainMenu() {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (MultiAccountManager accounts = new MultiAccountManager();
             Scanner input = new Scanner("2\n1\n0\n0\n0\n");
             PrintStream output = new PrintStream(bytes, true, StandardCharsets.UTF_8)) {
            new UserManagerCli(accounts, input, output).run();
        }
        String rendered = bytes.toString(StandardCharsets.UTF_8);
        assertTrue(rendered.contains("AI USER MANAGER"), rendered);
        assertTrue(rendered.contains("CODEX LAUNCHER"), rendered);
        assertTrue(rendered.contains("Exiting AI User Manager"), rendered);
    }

    @Test void updateNoticeAppearsAboveMainMenuAndOffersReleaseLink() {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        GitHubReleaseChecker.Update update = new GitHubReleaseChecker.Update("1.0.0", "1.0.1",
                URI.create("https://github.com/LomiGoo/ai-user-manager/releases/tag/v1.0.1"));
        try (MultiAccountManager accounts = new MultiAccountManager();
             Scanner input = new Scanner("0\n");
             PrintStream output = new PrintStream(bytes, true, StandardCharsets.UTF_8)) {
            new UserManagerCli(accounts, input, output,
                    GitHubReleaseChecker.CheckResult.updateAvailable(update)).run();
        }
        String rendered = bytes.toString(StandardCharsets.UTF_8);
        assertTrue(rendered.indexOf("UPDATE AVAILABLE") < rendered.indexOf("MAIN MENU"), rendered);
        assertTrue(rendered.contains("Installed version: 1.0.0"), rendered);
        assertTrue(rendered.contains("Latest version: 1.0.1"), rendered);
        assertTrue(rendered.contains("[V]  View Release"), rendered);
        assertTrue(rendered.contains("RELEASE       UPDATE AVAILABLE"), rendered);
        assertTrue(rendered.contains("LomiGoo"), rendered);
    }

    @Test void releaseStatusBannerShowsUpToDateAndUnavailableStates() {
        assertStatus(GitHubReleaseChecker.CheckResult.upToDate(), "RELEASE       UP TO DATE");
        assertStatus(GitHubReleaseChecker.CheckResult.unavailable(), "RELEASE       CHECK UNAVAILABLE");
    }

    private void assertStatus(GitHubReleaseChecker.CheckResult releaseCheck, String expectedStatus) {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (MultiAccountManager accounts = new MultiAccountManager();
             Scanner input = new Scanner("0\n");
             PrintStream output = new PrintStream(bytes, true, StandardCharsets.UTF_8)) {
            new UserManagerCli(accounts, input, output, releaseCheck).run();
        }
        String rendered = bytes.toString(StandardCharsets.UTF_8);
        assertTrue(rendered.contains("LomiGoo"), rendered);
        assertTrue(rendered.contains("VERSION       1.1.1"), rendered);
        assertTrue(rendered.contains("DEVELOPER     LomiGoo"), rendered);
        assertTrue(rendered.contains(expectedStatus), rendered);
        assertTrue(rendered.indexOf("VERSION       1.1.1") < rendered.indexOf("DEVELOPER     LomiGoo"), rendered);
        assertTrue(rendered.indexOf(expectedStatus) < rendered.indexOf("DEVELOPER     LomiGoo"), rendered);
        assertTrue(rendered.indexOf(expectedStatus) < rendered.lastIndexOf("MAIN MENU"), rendered);
        assertTrue(!rendered.contains("========================================"), rendered);
        if (!releaseCheck.update().isPresent()) assertTrue(!rendered.contains("[V] View Release"), rendered);
    }
}
