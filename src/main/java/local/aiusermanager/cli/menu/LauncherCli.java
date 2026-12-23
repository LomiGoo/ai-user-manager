package local.aiusermanager.cli.menu;
import local.aiusermanager.cli.input.MenuInput;
import local.aiusermanager.cli.layout.*;
import local.aiusermanager.cli.formatter.*;

import local.aiusermanager.providers.codex.launcher.ApplicationLauncher;
import local.aiusermanager.providers.codex.account.AccountSession;
import local.aiusermanager.providers.codex.account.MultiAccountManager;

import java.io.PrintStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Scanner;
import java.util.concurrent.TimeUnit;

/** Account picker and application launcher backed by the shared account sessions. */
public final class LauncherCli {
    private final MultiAccountManager accounts;
    private final MenuInput input;
    private final PrintStream output;
    private final ApplicationLauncher launcher;

    public LauncherCli(MultiAccountManager accounts, Scanner input, PrintStream output) {
        this(accounts, new MenuInput(input), output, new ApplicationLauncher());
    }

    LauncherCli(MultiAccountManager accounts, MenuInput input, PrintStream output) {
        this(accounts, input, output, new ApplicationLauncher());
    }

    LauncherCli(MultiAccountManager accounts, MenuInput input, PrintStream output, ApplicationLauncher launcher) {
        this.accounts = accounts;
        this.input = input;
        this.output = output;
        this.launcher = launcher;
    }

    public void run() {
        while (true) {
            List<ApplicationLauncher.Target> available = List.of(ApplicationLauncher.Target.values()).stream()
                    .filter(launcher::isAvailable).toList();
            List<String> menu = new ArrayList<>(List.of("", "CODEX LAUNCHER", ""));
            for (int i = 0; i < available.size(); i++) {
                if (i > 0) menu.add("");
                TerminalMenu.addOption(menu, String.valueOf(i + 1), label(available.get(i)),
                        "Launch " + label(available.get(i)) + " with a Codex profile.");
            }
            if (available.isEmpty()) menu.add("No supported IDE launchers found.");
            menu.add(""); menu.add(TerminalMenu.DIVIDER); menu.add("NAVIGATION"); menu.add("");
            TerminalMenu.addOption(menu, "0", "Back to Main Menu", "Return to the main menu.");
            TerminalMenu.render(output, "AI USER MANAGER", menu, "Select a category: ");
            String next = input.readLine();
            if (next == null) return;
            String choice = next.trim();
            output.println();
            if (choice.equals("0")) return;
            try {
                int index = Integer.parseInt(choice) - 1;
                if (index < 0 || index >= available.size()) throw new NumberFormatException();
                ApplicationLauncher.Target target = available.get(index);
                accountPicker(target, label(target));
            } catch (NumberFormatException e) { output.println("[WARN] Choose a listed category."); }
        }
    }

    private String label(ApplicationLauncher.Target target) {
        return target == ApplicationLauncher.Target.VISUAL_STUDIO_CODE ? "VISUAL STUDIO CODE" : "ANDROID STUDIO";
    }

    private void accountPicker(ApplicationLauncher.Target target, String title) {
        while (true) {
            List<AccountSession> sessions = accounts.accounts();
            boolean needsRender = true;
            while (true) {
                if (needsRender) {
                    TerminalMenu.render(output, "AI USER MANAGER", accountTable(title, sessions), "Select an account: ");
                    needsRender = false;
                }
                String next;
                try { next = input.poll(100, TimeUnit.MILLISECONDS); }
                catch (InterruptedException e) { Thread.currentThread().interrupt(); return; }
                if (next == null) {
                    if (input.hasEnded()) return;
                    continue;
                }
                output.println();
                String choice = next.trim();
                if (choice.equals("0")) return;
                try {
                    int index = Integer.parseInt(choice) - 1;
                    if (index < 0 || index >= sessions.size()) throw new NumberFormatException();
                    AccountSession selected = sessions.get(index);
                    try {
                        launcher.launch(target, selected.configuration());
                        output.println("[OK] Launched " + title + " for " + selected.alias() + ".");
                    } catch (Exception e) {
                        output.println("[WARN] Could not launch " + title + ": " + e.getMessage());
                    }
                    break;
                } catch (NumberFormatException e) {
                    output.println("[WARN] Choose a listed account or 0.");
                    needsRender = true;
                }
            }
        }
    }

    private List<String> accountTable(String title, List<AccountSession> sessions) {
        List<String> body = new ArrayList<>();
        body.add("");
        body.add(title);
        if (sessions.isEmpty()) body.add("No Codex accounts discovered.");
        int aliasWidth = Math.max("ACCOUNT".length(), sessions.stream().mapToInt(session -> session.alias().length()).max().orElse(0));
        int numberWidth = Math.max(1, ("" + sessions.size()).length() + 2);
        body.add(String.format("%-" + numberWidth + "s  %-" + aliasWidth + "s", "#", "ACCOUNT"));
        body.add("-".repeat(numberWidth) + "  " + "-".repeat(aliasWidth));
        for (int i = 0; i < sessions.size(); i++) body.add(String.format("%-" + numberWidth + "s  %-" + aliasWidth + "s",
                "[" + (i + 1) + "]", sessions.get(i).alias()));
        body.add(""); body.add(TerminalMenu.DIVIDER); body.add("NAVIGATION"); body.add("");
        TerminalMenu.addOption(body, "0", "Back to Launcher Categories");
        return body;
    }

}
