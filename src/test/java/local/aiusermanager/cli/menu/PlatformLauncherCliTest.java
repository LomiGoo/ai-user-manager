package local.aiusermanager.cli.menu;

import local.aiusermanager.cli.input.MenuInput;

import local.aiusermanager.providers.codex.account.MultiAccountManager;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.Scanner;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class PlatformLauncherCliTest {
    @Test void offersCodexAndAntigravityAccountMenu() {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        AtomicInteger opened = new AtomicInteger();
        try (var accounts = new MultiAccountManager()) {
            new PlatformLauncherCli(accounts, new MenuInput(new Scanner("0\n")), new PrintStream(bytes), opened::incrementAndGet).run();
        }
        String screen = bytes.toString(StandardCharsets.UTF_8);
        assertTrue(screen.contains("[1]  CODEX"), screen);
        assertTrue(screen.contains("[2]  GEMINI ANTIGRAVITY"), screen);
        assertTrue(screen.contains("Manage the shared Google sign-in and launch Antigravity Desktop."), screen);
        assertFalse(screen.contains("GEMINI ANTIGRAVITY CLI"), screen);
        assertEquals(0, opened.get());
        assertTrue(screen.contains("[0]  Back to Main Menu"), screen);
    }

    @Test void delegatesAntigravitySelectionToItsAccountMenu() {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        AtomicInteger opened = new AtomicInteger();
        try (var accounts = new MultiAccountManager()) {
            new PlatformLauncherCli(accounts, new MenuInput(new Scanner("2\n0\n")), new PrintStream(bytes), opened::incrementAndGet).run();
        }
        assertEquals(1, opened.get());
    }
}
