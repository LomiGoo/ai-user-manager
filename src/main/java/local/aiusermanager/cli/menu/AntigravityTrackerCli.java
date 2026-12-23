package local.aiusermanager.cli.menu;
import local.aiusermanager.cli.input.MenuInput;
import local.aiusermanager.cli.layout.*;
import local.aiusermanager.cli.formatter.*;

import local.aiusermanager.providers.antigravity.authentication.AntigravityAuthentication;
import local.aiusermanager.providers.antigravity.account.AntigravityAccountStore;
import local.aiusermanager.providers.antigravity.installation.AntigravityCliInstaller;
import local.aiusermanager.providers.antigravity.usage.AntigravityUsage;
import local.aiusermanager.providers.antigravity.usage.AntigravityUsageStore;

import java.io.IOException;
import java.io.PrintStream;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Scanner;

/** Antigravity quota table, independent from Codex account retrieval. */
public final class AntigravityTrackerCli {
    private static final int TABLE_COLUMN_GAP = 1;
    private static final DateTimeFormatter RESET_DATE = DateTimeFormatter.ofPattern("MMMM d, uuuu", Locale.ENGLISH);
    private static final DateTimeFormatter RESET_TIME = DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH);
    private final MenuInput input;
    private final PrintStream output;
    private final AntigravityUsage usage;
    private final AntigravityAuthentication authentication;
    private final AntigravityAccountStore accountStore;
    private final AntigravityUsageStore usageStore;
    private final java.util.function.Supplier<AntigravityCliInstaller.Result> setup;
    private final UsageProgressBar progressBar = new UsageProgressBar();
    private AntigravityCliInstaller.Result installResult;

    public AntigravityTrackerCli(Scanner input, PrintStream output, AntigravityUsage usage) {
        this(new MenuInput(input), output, usage, new AntigravityAuthentication(), new AntigravityAccountStore(), new AntigravityUsageStore(), new AntigravityCliInstaller());
    }
    AntigravityTrackerCli(MenuInput input, PrintStream output, AntigravityUsage usage,
                          AntigravityAuthentication authentication) {
        this(input, output, usage, authentication, new AntigravityAccountStore(), new AntigravityUsageStore(), new AntigravityCliInstaller());
    }
    AntigravityTrackerCli(MenuInput input, PrintStream output, AntigravityUsage usage,
                          AntigravityAuthentication authentication, AntigravityCliInstaller installer) {
        this(input, output, usage, authentication, new AntigravityAccountStore(), new AntigravityUsageStore(), installer);
    }
    AntigravityTrackerCli(MenuInput input, PrintStream output, AntigravityUsage usage,
                          AntigravityAuthentication authentication, AntigravityAccountStore accountStore,
                          AntigravityCliInstaller installer) {
        this(input, output, usage, authentication, accountStore, new AntigravityUsageStore(), installer);
    }
    AntigravityTrackerCli(MenuInput input, PrintStream output, AntigravityUsage usage,
                          AntigravityAuthentication authentication, AntigravityAccountStore accountStore,
                          AntigravityUsageStore usageStore, AntigravityCliInstaller installer) {
        this.input = input; this.output = output; this.usage = usage;
        this.authentication = authentication; this.accountStore = accountStore; this.usageStore = usageStore;
        this.setup = installer::ensureInstalled;
    }
    AntigravityTrackerCli(MenuInput input, PrintStream output, AntigravityUsage usage,
                          AntigravityAuthentication authentication,
                          java.util.function.Supplier<AntigravityCliInstaller.Result> setup) {
        this(input, output, usage, authentication, new AntigravityAccountStore(), new AntigravityUsageStore(), setup);
    }
    AntigravityTrackerCli(MenuInput input, PrintStream output, AntigravityUsage usage,
                          AntigravityAuthentication authentication, AntigravityAccountStore accountStore,
                          java.util.function.Supplier<AntigravityCliInstaller.Result> setup) {
        this(input, output, usage, authentication, accountStore, new AntigravityUsageStore(), setup);
    }
    AntigravityTrackerCli(MenuInput input, PrintStream output, AntigravityUsage usage,
                          AntigravityAuthentication authentication, AntigravityAccountStore accountStore,
                          AntigravityUsageStore usageStore,
                          java.util.function.Supplier<AntigravityCliInstaller.Result> setup) {
        this.input = input; this.output = output; this.usage = usage;
        this.authentication = authentication; this.accountStore = accountStore; this.usageStore = usageStore; this.setup = setup;
    }

    public void run() {
        Data data = loadData();
        render(data.rows(), data.messages());
        input.readLine();
    }

    public Data loadData() {
        if (installResult == null) installResult = setup.get();
        AntigravityCliInstaller.Result install = installResult;
        List<String> messages = new ArrayList<>();
        if (!install.ready()) messages.addAll(List.of(installMessage(install), "Manual installation:",
                "PowerShell: irm https://antigravity.google/cli/install.ps1 | iex", "Verify: agy --version"));
        AntigravityAuthentication.Account account = install.ready() ? authentication.checkAccount()
                : new AntigravityAuthentication.Account(AntigravityAuthentication.Status.CLI_MISSING, null);
        List<String> registered = new ArrayList<>();
        try { registered.addAll(accountStore.accounts()); }
        catch (IOException e) { messages.add("Saved Google accounts are unavailable: the local account list could not be read."); }
        boolean accountListAvailable = messages.stream().noneMatch(message -> message.startsWith("Saved Google accounts are unavailable:"));
        boolean discovered = install.ready() && accountListAvailable
                && account.status() == AntigravityAuthentication.Status.AUTHENTICATED
                && account.email() != null
                && registered.stream().noneMatch(email -> email.equalsIgnoreCase(account.email()));
        if (discovered) {
            try {
                accountStore.add(account.email());
                registered.add(account.email());
                messages.add("A newly authenticated Google account was automatically detected and registered.");
            } catch (IOException | IllegalArgumentException e) {
                messages.add("A Google account was detected, but it could not be added to the local account list.");
            }
        }
        if (install.ready()) {
            switch (account.status()) {
                case NOT_AUTHENTICATED -> messages.add("Antigravity is signed out; saved accounts and usage history are retained.");
                case EXPIRED -> messages.add("Antigravity authentication has expired; saved accounts and usage history are retained.");
                case TIMEOUT, COMMAND_FAILED -> messages.add("Antigravity account status is unavailable; saved accounts and usage history are retained.");
                case AUTHENTICATED -> {
                    if (account.email() == null)
                        messages.add("Antigravity is authenticated, but its status command did not verify an account email.");
                }
                default -> { }
            }
        }
        Map<String, AntigravityUsageStore.AccountSnapshot> cached = Map.of();
        try {
            cached = usageStore.accounts();
        } catch (IOException e) {
            messages.add("Saved usage information could not be read.");
        }
        boolean authenticatedWithIdentity = account.status() == AntigravityAuthentication.Status.AUTHENTICATED
                && account.email() != null;
        boolean activeAccountRegistered = authenticatedWithIdentity
                && registered.stream().anyMatch(email -> email.equalsIgnoreCase(account.email()));

        AntigravityUsage.Result fresh = null;
        if (install.ready() && activeAccountRegistered) {
            fresh = usage.read();
            if (fresh.status() == AntigravityUsage.Status.AVAILABLE) {
                try { usageStore.save(account.email(), fresh, Instant.now()); }
                catch (IOException e) { messages.add("Fresh usage was retrieved but could not be saved locally."); }
            } else messages.add(usageMessage(fresh.status()));
        }

        List<Row> rows = new ArrayList<>();
        for (int i = 0; i < registered.size(); i++) {
            String accountId = registered.get(i);
            boolean active = activeAccountRegistered && accountId.equalsIgnoreCase(account.email());
            AntigravityUsageStore.AccountSnapshot snapshot = active && fresh != null
                    && fresh.status() == AntigravityUsage.Status.AVAILABLE
                    ? snapshot(accountId, fresh, Instant.now()) : findSnapshot(cached, accountId);
            if (snapshot == null || snapshot.quotas() == null || snapshot.quotas().isEmpty()) {
                rows.add(new Row(AntigravityAccountLabels.label(i), "Not yet tracked", "N/A", "N/A"));
                continue;
            }
            boolean saved = !(active && fresh != null && fresh.status() == AntigravityUsage.Status.AVAILABLE);
            AntigravityUsageStore.QuotaSnapshot quota = displayQuota(snapshot.quotas());
            boolean resetPassed = saved && passed(quota.resetTime(), Instant.now());
            double remaining = resetPassed ? 1.0 : quota.remainingFraction();
            String label = AntigravityAccountLabels.label(i) + (saved ? " (saved)" : "")
                    + (resetPassed ? " (reset estimated)" : "");
            rows.add(new Row(label, progressBar.formatRemainingPercent(remaining * 100.0),
                    resetDate(quota.resetTime()), resetTime(quota.resetTime())));
        }
        if (registered.isEmpty()) messages.add("No registered Google accounts are saved by this manager.");
        if (rows.stream().anyMatch(row -> row.account().contains("reset estimated")))
            messages.add("Expired reset times are estimates until usage is refreshed successfully.");
        return new Data(rows, messages);
    }

    private static AntigravityUsageStore.QuotaSnapshot displayQuota(
            List<AntigravityUsageStore.QuotaSnapshot> quotas) {
        return quotas.stream().filter(quota -> quota.limitName() != null
                        && quota.limitName().toLowerCase(Locale.ROOT).contains("weekly"))
                .findFirst().orElse(quotas.getFirst());
    }

    private static AntigravityUsageStore.AccountSnapshot findSnapshot(
            Map<String, AntigravityUsageStore.AccountSnapshot> snapshots, String accountId) {
        return snapshots.entrySet().stream().filter(entry -> entry.getKey().equalsIgnoreCase(accountId))
                .map(Map.Entry::getValue).findFirst().orElse(null);
    }

    private static AntigravityUsageStore.AccountSnapshot snapshot(String accountId, AntigravityUsage.Result result,
                                                                    Instant fetchedAt) {
        List<AntigravityUsageStore.QuotaSnapshot> quotas = result.quotas().stream()
                .map(quota -> new AntigravityUsageStore.QuotaSnapshot(quota.modelGroup(), quota.limitName(),
                        quota.remainingFraction(), quota.resetTime())).toList();
        return new AntigravityUsageStore.AccountSnapshot(accountId, fetchedAt.toString(), quotas);
    }

    private static boolean passed(String resetTime, Instant now) {
        if (resetTime == null || resetTime.isBlank()) return false;
        try { return !Instant.parse(resetTime).isAfter(now); }
        catch (RuntimeException e) { return false; }
    }

    private void render(List<Row> rows, List<String> messages) {
        int usageWidth = 23;
        int resetDateWidth = 18;
        int resetTimeWidth = 10;
        int accountWidth = Math.max(7, rows.stream().mapToInt(row -> row.account().length()).max().orElse(7));
        int contentWidth = accountWidth + usageWidth + resetDateWidth + resetTimeWidth + 3 * TABLE_COLUMN_GAP;
        List<String> body = new ArrayList<>(List.of("", "ACCOUNTS", ""));
        body.add(String.format("%-" + accountWidth + "s %-" + usageWidth + "s %-" + resetDateWidth + "s %-" + resetTimeWidth + "s",
                "ACCOUNT", "REMAINING", "RESET DATE", "TIME"));
        body.add("-".repeat(accountWidth) + " " + "-".repeat(usageWidth) + " " + "-".repeat(resetDateWidth) + " " + "-".repeat(resetTimeWidth));
        for (Row row : rows) {
            body.add(String.format("%-" + accountWidth + "s %-" + usageWidth + "s %-" + resetDateWidth + "s %-" + resetTimeWidth + "s",
                    row.account(), row.remaining(), row.resetDate(), row.resetTime()));
        }
        if (!messages.isEmpty()) {
            body.add("");
            body.addAll(messages);
        }
        body.add(""); body.add(TerminalMenu.DIVIDER); body.add("NAVIGATION"); body.add("");
        TerminalMenu.addOption(body, "0", "Back to Usage Tracker");
        List<String> frame = TerminalLayout.box("GEMINI ANTIGRAVITY USAGE TRACKER", body, contentWidth, 0);
        TerminalLayout.printLeftAligned(output, frame, "Select an option: ");
    }

    private String resetDate(String value) {
        if (value == null || value.isBlank()) return "N/A";
        try {
            return RESET_DATE.format(Instant.parse(value).atZone(ZoneId.systemDefault()));
        } catch (RuntimeException e) { return "N/A"; }
    }

    private String resetTime(String value) {
        if (value == null || value.isBlank()) return "N/A";
        try { return RESET_TIME.format(Instant.parse(value).atZone(ZoneId.systemDefault())); }
        catch (RuntimeException e) { return "N/A"; }
    }

    private String usageMessage(AntigravityUsage.Status status) {
        return switch (status) {
            case CLI_MISSING -> "Antigravity CLI (agy) is not installed.";
            case AUTHENTICATION_UNAVAILABLE -> "Usage unavailable: agy requires an authenticated Google sign-in.";
            case TIMEOUT -> "Usage unavailable: agy usage --json timed out.";
            case NETWORK_ERROR -> "Usage unavailable: a network connection to Antigravity failed.";
            case API_ERROR -> "Usage unavailable: Antigravity's quota service returned an error.";
            case COMMAND_FAILED -> "Usage unavailable: agy usage --json failed.";
            case INVALID_RESPONSE -> "Quota information unavailable: agy returned invalid JSON.";
            case NO_QUOTA_DATA -> "Quota information unavailable from agy usage --json.";
            case AVAILABLE -> "";
        };
    }

    private String installMessage(AntigravityCliInstaller.Result result) {
        String message = switch (result.status()) {
            case INSTALL_FAILED -> "Could not install Antigravity CLI (agy) using Google's official installer.";
            case VERIFICATION_FAILED -> "Antigravity CLI was found, but agy --version verification failed.";
            case UNSUPPORTED_PLATFORM -> "Automatic agy installation is supported on Windows only.";
            default -> "Antigravity CLI is unavailable.";
        };
        return message;
    }

    public record Row(String account, String remaining, String resetDate, String resetTime) { }

    public record Data(List<Row> rows, List<String> messages) {
        public Data {
            rows = List.copyOf(rows);
            messages = List.copyOf(messages);
        }
    }
}
