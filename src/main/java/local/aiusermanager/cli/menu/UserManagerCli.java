package local.aiusermanager.cli.menu;
import local.aiusermanager.cli.input.MenuInput;
import local.aiusermanager.cli.layout.*;
import local.aiusermanager.cli.formatter.*;

import local.aiusermanager.providers.codex.account.MultiAccountManager;
import local.aiusermanager.app.Version;
import local.aiusermanager.core.update.GitHubReleaseChecker;

import java.awt.Desktop;
import java.io.PrintStream;
import java.net.URI;
import java.util.Scanner;

/** Main navigation for AI User Manager. */
public final class UserManagerCli {
    private final MultiAccountManager accounts;
    private final MenuInput input;
    private final PrintStream output;
    private final GitHubReleaseChecker.CheckResult releaseCheck;

    public UserManagerCli(MultiAccountManager accounts, Scanner input, PrintStream output) {
        this(accounts, new MenuInput(input), output, GitHubReleaseChecker.CheckResult.unavailable());
    }

    public UserManagerCli(MultiAccountManager accounts, Scanner input, PrintStream output,
                          GitHubReleaseChecker.CheckResult releaseCheck) {
        this(accounts, new MenuInput(input), output, releaseCheck);
    }

    UserManagerCli(MultiAccountManager accounts, MenuInput input, PrintStream output) {
        this(accounts, input, output, GitHubReleaseChecker.CheckResult.unavailable());
    }

    UserManagerCli(MultiAccountManager accounts, MenuInput input, PrintStream output,
                   GitHubReleaseChecker.CheckResult releaseCheck) {
        this.accounts = accounts;
        this.input = input;
        this.output = output;
        this.releaseCheck = releaseCheck;
    }

    public void run() {
        while (true) {
            java.util.ArrayList<String> menu = new java.util.ArrayList<>();
            menu.add("VERSION       " + Version.current() + "                  RELEASE       " + releaseStatus().toUpperCase());
            menu.add("DEVELOPER     LomiGoo");
            menu.add(TerminalMenu.DIVIDER);
            menu.add("");
            releaseCheck.update().ifPresent(info -> {
                menu.add("UPDATE AVAILABLE");
                menu.add("A newer version of AI USER MANAGER is available.");
                menu.add("Installed version: " + info.installedVersion());
                menu.add("Latest version: " + info.latestVersion());
                menu.add("Visit GitHub Releases to download the latest version.");
                menu.add("");
            });
            menu.add("MAIN MENU");
            menu.add("");
            TerminalMenu.addOption(menu, "1", "USAGE TRACKER", "Monitor Codex and Gemini Antigravity usage.");
            menu.add("");
            TerminalMenu.addOption(menu, "2", "PLATFORM LAUNCHER", "Launch Codex IDEs or Gemini Antigravity.");
            menu.add("");
            menu.add(TerminalMenu.DIVIDER);
            menu.add("");
            menu.add("QUICK ACCESS");
            menu.add("");
            if (releaseCheck.update().isPresent()) {
                TerminalMenu.addOption(menu, "V", "View Release", "Open the latest release page to download the update.");
                menu.add("");
            }
            TerminalMenu.addOption(menu, "0", "Exit application");
            TerminalMenu.render(output, "AI USER MANAGER", menu, "Select an option: ");
            String next = input.readLine();
            if (next == null) return;
            String choice = next.trim();
            output.println();
            if (choice.equals("0")) {
                output.println("[OK] Exiting AI User Manager.");
                return;
            }
            if (choice.equalsIgnoreCase("v") && releaseCheck.update().isPresent()) {
                openRelease(releaseCheck.update().get().releaseUrl());
                continue;
            }
            if (choice.equals("1")) {
                new UsageTrackerCli(accounts, input, output).run();
            } else if (choice.equals("2")) {
                new PlatformLauncherCli(accounts, input, output).run();
            } else {
                output.println("[WARN] Choose a listed option.");
            }
        }
    }

    private String releaseStatus() {
        return switch (releaseCheck.status()) {
            case UP_TO_DATE -> "Up to date";
            case UPDATE_AVAILABLE -> "Update available";
            case UNAVAILABLE -> "Check unavailable";
        };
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
