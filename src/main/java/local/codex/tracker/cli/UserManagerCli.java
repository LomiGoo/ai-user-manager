package local.codex.tracker.cli;

import local.codex.tracker.usage.MultiAccountManager;

import java.io.PrintStream;
import java.util.List;
import java.util.Scanner;

/** Main navigation for Codex User Manager. */
public final class UserManagerCli {
    private final MultiAccountManager accounts;
    private final MenuInput input;
    private final PrintStream output;

    public UserManagerCli(MultiAccountManager accounts, Scanner input, PrintStream output) {
        this(accounts, new MenuInput(input), output);
    }

    UserManagerCli(MultiAccountManager accounts, MenuInput input, PrintStream output) {
        this.accounts = accounts;
        this.input = input;
        this.output = output;
    }

    public void run() {
        while (true) {
            TerminalMenu.render(output, "CODEX USER MANAGER", List.of(
                    "MAIN MENU", "[1] CODEX USAGE TRACKER", "[2] CODEX LAUNCHER", "",
                    "NAVIGATION", "[0] Exit"), "Select an option: ");
            String next = input.readLine();
            if (next == null) return;
            String choice = next.trim();
            output.println();
            if (choice.equals("0")) {
                output.println("[OK] Exiting Codex User Manager.");
                return;
            }
            if (choice.equals("1")) {
                new TrackerCli(accounts, input, output).runAsSubmenu();
            } else if (choice.equals("2")) {
                new LauncherCli(accounts, input, output).run();
            } else {
                output.println("[WARN] Choose a listed option.");
            }
        }
    }
}
