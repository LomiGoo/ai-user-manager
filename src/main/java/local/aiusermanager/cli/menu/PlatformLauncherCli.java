package local.aiusermanager.cli.menu;
import local.aiusermanager.cli.input.MenuInput;
import local.aiusermanager.cli.layout.*;
import local.aiusermanager.cli.formatter.*;

import local.aiusermanager.providers.codex.account.MultiAccountManager;

import java.io.PrintStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Scanner;

/** Chooses a platform, then delegates to its platform-specific launcher. */
public final class PlatformLauncherCli {
    private final MultiAccountManager accounts;
    private final MenuInput input;
    private final PrintStream output;
    private final AntigravityMenu antigravity;

    public PlatformLauncherCli(MultiAccountManager accounts, Scanner input, PrintStream output) {
        this(accounts, new MenuInput(input), output, null);
    }

    PlatformLauncherCli(MultiAccountManager accounts, MenuInput input, PrintStream output) {
        this(accounts, input, output, null);
    }

    PlatformLauncherCli(MultiAccountManager accounts, MenuInput input, PrintStream output, AntigravityMenu antigravity) {
        this.accounts = accounts;
        this.input = input;
        this.output = output;
        this.antigravity = antigravity;
    }

    public void run() {
        while (true) {
            List<String> body = new ArrayList<>(List.of("", "PLATFORM LAUNCHER", ""));
            TerminalMenu.addOption(body, "1", "CODEX", "Open VS Code or Android Studio with a selected Codex profile.");
            body.add("");
            TerminalMenu.addOption(body, "2", "GEMINI ANTIGRAVITY", "Manage the shared Google sign-in and launch Antigravity Desktop.");
            body.addAll(List.of("", TerminalMenu.DIVIDER, "NAVIGATION", ""));
            TerminalMenu.addOption(body, "0", "Back to Main Menu");
            TerminalMenu.render(output, "AI USER MANAGER", body, "Select a platform: ");
            String choice = input.readLine();
            if (choice == null || choice.trim().equals("0")) return;
            output.println();
            if (choice.trim().equals("1")) new LauncherCli(accounts, input, output).run();
            else if (choice.trim().equals("2")) {
                if (antigravity != null) antigravity.run();
                else new AntigravityAccountCli(input, output).run();
            } else output.println("[WARN] Choose a listed platform.");
        }
    }

    @FunctionalInterface interface AntigravityMenu { void run(); }
}
