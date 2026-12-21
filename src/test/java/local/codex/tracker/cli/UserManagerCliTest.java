package local.codex.tracker.cli;

import local.codex.tracker.usage.MultiAccountManager;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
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
}
