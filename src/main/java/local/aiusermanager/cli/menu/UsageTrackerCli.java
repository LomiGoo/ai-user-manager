package local.aiusermanager.cli.menu;
import local.aiusermanager.cli.input.MenuInput;
import local.aiusermanager.cli.layout.*;
import local.aiusermanager.cli.formatter.*;

import local.aiusermanager.providers.antigravity.usage.AntigravityUsage;
import local.aiusermanager.providers.antigravity.authentication.AntigravityAuthentication;
import local.aiusermanager.providers.antigravity.installation.AntigravityCliInstaller;
import local.aiusermanager.providers.antigravity.account.AntigravityAccountStore;
import local.aiusermanager.providers.antigravity.usage.AntigravityUsageStore;
import local.aiusermanager.providers.codex.account.MultiAccountManager;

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
    private final AntigravityAccountStore antigravityAccountStore;
    private final AntigravityUsageStore antigravityUsageStore;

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
        this(accounts, input, output, antigravityUsage, antigravityAuthentication, antigravitySetup,
                new AntigravityAccountStore(), new AntigravityUsageStore());
    }
    UsageTrackerCli(MultiAccountManager accounts, MenuInput input, PrintStream output,
                    AntigravityUsage antigravityUsage, AntigravityAuthentication antigravityAuthentication,
                    java.util.function.Supplier<AntigravityCliInstaller.Result> antigravitySetup,
                    AntigravityAccountStore antigravityAccountStore, AntigravityUsageStore antigravityUsageStore) {
        this.accounts = accounts;
        this.input = input;
        this.output = output;
        this.antigravityUsage = antigravityUsage;
        this.antigravityAuthentication = antigravityAuthentication;
        this.antigravitySetup = antigravitySetup;
        this.antigravityAccountStore = antigravityAccountStore;
        this.antigravityUsageStore = antigravityUsageStore;
    }

    public void run() {
        AntigravityTrackerCli antigravity = new AntigravityTrackerCli(input, output,
                antigravityUsage, antigravityAuthentication, antigravityAccountStore, antigravityUsageStore,
                antigravitySetup);
        new TrackerCli(accounts, input, output).runCombined(antigravity::loadData);
    }
}
