package local.codex.tracker.cli;

import local.codex.tracker.usage.MultiAccountManager;
import local.codex.tracker.update.GitHubReleaseChecker;

import java.awt.Desktop;
import java.io.PrintStream;
import java.net.URI;
import java.util.List;
import java.util.Optional;
import java.util.Scanner;

/** Main navigation for Codex User Manager. */
public final class UserManagerCli {
    private final MultiAccountManager accounts;
    private final MenuInput input;
    private final PrintStream output;
    private final Optional<GitHubReleaseChecker.Update> update;

    public UserManagerCli(MultiAccountManager accounts, Scanner input, PrintStream output) {
        this(accounts, new MenuInput(input), output, Optional.empty());
    }

    public UserManagerCli(MultiAccountManager accounts, Scanner input, PrintStream output,
                          Optional<GitHubReleaseChecker.Update> update) {
        this(accounts, new MenuInput(input), output, update);
    }

    UserManagerCli(MultiAccountManager accounts, MenuInput input, PrintStream output) {
        this(accounts, input, output, Optional.empty());
    }

    UserManagerCli(MultiAccountManager accounts, MenuInput input, PrintStream output,
                   Optional<GitHubReleaseChecker.Update> update) {
        this.accounts = accounts;
        this.input = input;
        this.output = output;
        this.update = update;
    }

    public void run() {
        while (true) {
            java.util.ArrayList<String> menu = new java.util.ArrayList<>();
            update.ifPresent(info -> {
                menu.add("UPDATE AVAILABLE");
                menu.add("A newer version of CODEX USER MANAGER is available.");
                menu.add("Installed version: " + info.installedVersion());
                menu.add("Latest version: " + info.latestVersion());
                menu.add("Visit GitHub Releases to download the latest version.");
                menu.add("");
            });
            menu.add("MAIN MENU");
            menu.add("[1] CODEX USAGE TRACKER");
            menu.add("[2] CODEX LAUNCHER");
            menu.add("");
            menu.add("NAVIGATION");
            if (update.isPresent()) menu.add("[V] View Release");
            menu.add("[0] Exit");
            TerminalMenu.render(output, "CODEX USER MANAGER", menu, "Select an option: ");
            String next = input.readLine();
            if (next == null) return;
            String choice = next.trim();
            output.println();
            if (choice.equals("0")) {
                output.println("[OK] Exiting Codex User Manager.");
                return;
            }
            if (choice.equalsIgnoreCase("v") && update.isPresent()) {
                openRelease(update.get().releaseUrl());
                continue;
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

    private void openRelease(URI releaseUrl) {
        try {
            if (!Desktop.isDesktopSupported() || !Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
                output.println("[WARN] A browser could not be opened. Release: " + releaseUrl);
                return;
            }
            Desktop.getDesktop().browse(releaseUrl);
        } catch (Exception ignored) {
            output.println("[WARN] A browser could not be opened. Release: " + releaseUrl);
        }
    }
}
