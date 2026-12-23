package local.codex.tracker.cli;

import local.codex.tracker.antigravity.AntigravityUsage;
import local.codex.tracker.antigravity.AntigravityAuthentication;
import local.codex.tracker.antigravity.AntigravityCliInstaller;
import local.codex.tracker.usage.MultiAccountManager;

import java.io.PrintStream;
import java.util.Scanner;

/** Combined Codex and Gemini Antigravity usage dashboard. */
public final class UsageTrackerCli {
    private final MultiAccountManager accounts;
    private final MenuInput input;
    private final PrintStream output;
    private final AntigravityUsage antigravityUsage;
    private final AntigravityAuthentication antigravityAuthentication;
    private final java.util.function.Supplier<AntigravityCliInstaller.Result> antigravitySetup;

    public UsageTrackerCli(MultiAccountManager accounts, Scanner input, PrintStream output) {
        this(accounts, new MenuInput(input), output, new AntigravityUsage(), new AntigravityAuthentication());
    }
    UsageTrackerCli(MultiAccountManager accounts, MenuInput input, PrintStream output) {
        this(accounts, input, output, new AntigravityUsage(), new AntigravityAuthentication());
    }
    UsageTrackerCli(MultiAccountManager accounts, MenuInput input, PrintStream output,
                    AntigravityUsage antigravityUsage, AntigravityAuthentication antigravityAuthentication) {
        this(accounts, input, output, antigravityUsage, antigravityAuthentication,
                new AntigravityCliInstaller()::ensureInstalled);
    }
    UsageTrackerCli(MultiAccountManager accounts, MenuInput input, PrintStream output,
                    AntigravityUsage antigravityUsage, AntigravityAuthentication antigravityAuthentication,
                    java.util.function.Supplier<AntigravityCliInstaller.Result> antigravitySetup) {
        this.accounts = accounts;
        this.input = input;
        this.output = output;
        this.antigravityUsage = antigravityUsage;
        this.antigravityAuthentication = antigravityAuthentication;
        this.antigravitySetup = antigravitySetup;
    }

    public void run() {
        AntigravityTrackerCli antigravity = new AntigravityTrackerCli(input, output,
                antigravityUsage, antigravityAuthentication, antigravitySetup);
        new TrackerCli(accounts, input, output).runCombined(antigravity::loadData);
    }
}
