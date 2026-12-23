package local.codex.tracker.cli;

import local.codex.tracker.usage.AccountSession;
import local.codex.tracker.usage.MultiAccountManager;
import local.codex.tracker.usage.AccountSession.Snapshot;
import local.codex.tracker.usage.UsageModels.AccountInfo;
import local.codex.tracker.usage.UsageModels.RateLimit;
import local.codex.tracker.usage.UsageModels.RateLimits;

import java.io.PrintStream;
import java.util.List;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Map;
import java.util.Scanner;
import java.util.Set;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.concurrent.CompletionService;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorCompletionService;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

/** Numbered dashboard backed by the existing independent account sessions. */
public final class TrackerCli {
    private static final int MIN_CONTENT_WIDTH = 48;
    private static final int TABLE_COLUMN_GAP = 1;
    private static final long INITIALIZATION_WAIT_MILLIS = 12_000;
    private static final long LOAD_BATCH_TIMEOUT_MILLIS = 30_000;
    private static final long ANTIGRAVITY_DISCOVERY_INTERVAL_NANOS = TimeUnit.SECONDS.toNanos(60);
    private final MultiAccountManager accounts;
    private final MenuInput input;
    private final PrintStream output;
    private final UsageProgressBar progressBar = new UsageProgressBar();
    private final Set<String> refreshing = ConcurrentHashMap.newKeySet();
    private final java.util.Map<String, Snapshot> displayedSnapshots = new java.util.concurrent.ConcurrentHashMap<>();
    private final ExecutorService refreshWorkers = Executors.newFixedThreadPool(4, task -> {
        Thread thread = new Thread(task, "codex-account-usage-refresh");
        thread.setDaemon(true);
        return thread;
    });
    private final ExecutorService antigravityWorker = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "antigravity-usage-refresh");
        thread.setDaemon(true);
        return thread;
    });
    private final CompletionService<RefreshResult> refreshCompletions = new ExecutorCompletionService<>(refreshWorkers);
    private final Map<Future<RefreshResult>, AccountSession> submittedRefreshes = new ConcurrentHashMap<>();
    private volatile boolean running = true;
    private boolean standalone = true;
    private Supplier<AntigravityTrackerCli.Data> antigravityLoader;
    private AntigravityTrackerCli.Data antigravityData;
    private String antigravityFailure;
    private long lastAntigravityCheckNanos;
    private Future<AntigravityTrackerCli.Data> antigravityRefresh;
    private boolean renderAfterRequestedRefresh;

    public TrackerCli(MultiAccountManager accounts, Scanner input, PrintStream output) {
        this(accounts, new MenuInput(input), output);
    }

    TrackerCli(MultiAccountManager accounts, MenuInput input, PrintStream output) {
        this.accounts = accounts;
        this.input = input;
        this.output = output;
    }

    public void runAsSubmenu() {
        standalone = false;
        runLoop();
    }

    void runCombined(Supplier<AntigravityTrackerCli.Data> antigravityLoader) {
        standalone = false;
        this.antigravityLoader = antigravityLoader;
        runLoop();
    }

    public void run() {
        standalone = true;
        runLoop();
    }

    private void runLoop() {
        List<AccountSession> sessions = accounts.accounts();
        List<Future<RefreshResult>> startupRefreshes = new ArrayList<>();
        sessions.forEach(session -> {
            accounts.start(session);
            Future<RefreshResult> task = startRefresh(session);
            if (task != null) startupRefreshes.add(task);
        });
        List<String> queuedChoices = awaitStartupRefreshes(startupRefreshes);
        if (!running) {
            if (standalone) output.println("[OK] Stopping account processes.");
            else output.println("[OK] Returning to main menu.");
            stopRefreshWorkers();
            return;
        }
        if (antigravityLoader != null) refreshAntigravity();
        renderDashboard();
        try {
            for (String choice : queuedChoices) {
                output.println();
                handleChoice(choice);
                if (!running) break;
            }
            while (running) {
                String choice = input.poll(100, TimeUnit.MILLISECONDS);
                if (choice != null) { output.println(); handleChoice(choice); }
                applyCompletedRefreshes();
                applyCompletedAntigravityRefresh();
                if (running && renderAfterRequestedRefresh && refreshing.isEmpty() && antigravityRefresh == null) {
                    renderAfterRequestedRefresh = false;
                    renderDashboard();
                }
                if (running && antigravityLoader != null && System.nanoTime() - lastAntigravityCheckNanos
                        >= ANTIGRAVITY_DISCOVERY_INTERVAL_NANOS && antigravityRefresh == null) {
                    scheduleAntigravityRefresh();
                }
                if (choice == null && input.hasEnded()) running = false;
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            running = false;
            stopAntigravityWorker();
            stopRefreshWorkers();
        }
    }

    private void stopAntigravityWorker() {
        antigravityWorker.shutdownNow();
        try {
            antigravityWorker.awaitTermination(2, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private void stopRefreshWorkers() {
        refreshWorkers.shutdownNow();
        try {
            refreshWorkers.awaitTermination(2, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private void handleChoice(String line) {
        if (antigravityLoader != null && line.trim().equalsIgnoreCase("R")) {
            renderAfterRequestedRefresh = true;
            accounts.accounts().forEach(this::startRefresh);
            scheduleAntigravityRefresh();
            renderDashboard();
            return;
        }
        Integer choice;
        try { choice = Integer.valueOf(line.trim()); }
        catch (NumberFormatException e) { choice = null; }
        if (choice == null) {
            output.println("[WARN] Enter a menu number.");
            renderDashboard();
        } else if (choice == 0) {
            if (standalone) output.println("[OK] Stopping account processes.");
            else output.println("[OK] Returning to main menu.");
            running = false;
        } else {
            output.println("[WARN] Invalid menu selection.");
            renderDashboard();
        }
    }

    private void refreshAntigravity() {
        lastAntigravityCheckNanos = System.nanoTime();
        try {
            antigravityData = antigravityLoader.get();
            antigravityFailure = null;
        } catch (RuntimeException e) {
            if (antigravityData == null) antigravityData = new AntigravityTrackerCli.Data(List.of(), List.of());
            antigravityFailure = "Gemini - Antigravity refresh failed; the previous data is still shown.";
        }
    }

    private void scheduleAntigravityRefresh() {
        if (antigravityLoader == null || antigravityRefresh != null) return;
        lastAntigravityCheckNanos = System.nanoTime();
        antigravityRefresh = antigravityWorker.submit(antigravityLoader::get);
    }

    private void applyCompletedAntigravityRefresh() {
        Future<AntigravityTrackerCli.Data> completed = antigravityRefresh;
        if (completed == null || !completed.isDone()) return;
        antigravityRefresh = null;
        try {
            antigravityData = completed.get();
            antigravityFailure = null;
        } catch (java.util.concurrent.CancellationException | java.util.concurrent.ExecutionException e) {
            if (antigravityData == null) antigravityData = new AntigravityTrackerCli.Data(List.of(), List.of());
            antigravityFailure = "Gemini - Antigravity refresh failed; the previous data is still shown.";
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            if (antigravityData == null) antigravityData = new AntigravityTrackerCli.Data(List.of(), List.of());
            antigravityFailure = "Gemini - Antigravity refresh failed; the previous data is still shown.";
        }
    }

    private Future<RefreshResult> startRefresh(AccountSession session) {
        if (!refreshing.add(session.id())) return null;
        Future<RefreshResult> task = refreshCompletions.submit(() -> {
            try {
                long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(INITIALIZATION_WAIT_MILLIS);
                while (session.isInitializing() && System.nanoTime() < deadline && !Thread.currentThread().isInterrupted()) {
                    Thread.sleep(50);
                }
                if (session.isInitializing()) {
                    return new RefreshResult(session, null);
                }
                session.refresh();
                Snapshot snapshot = session.snapshot();
                return new RefreshResult(session, snapshot);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return new RefreshResult(session, null);
            } catch (RuntimeException e) {
                return new RefreshResult(session, null);
            }
        });
        submittedRefreshes.put(task, session);
        return task;
    }

    private List<String> awaitStartupRefreshes(List<Future<RefreshResult>> tasks) {
        Set<Future<RefreshResult>> pending = new HashSet<>(tasks);
        List<String> queuedChoices = new ArrayList<>();
        long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(LOAD_BATCH_TIMEOUT_MILLIS);
        while (!pending.isEmpty() && System.nanoTime() < deadline) {
            try {
                String choice = input.poll(100, TimeUnit.MILLISECONDS);
                if (choice != null) {
                    if (choice.trim().equals("0")) { running = false; break; }
                    queuedChoices.add(choice);
                } else if (input.hasEnded()) { running = false; break; }
                applyCompletedRefreshes();
                pending.removeIf(Future::isDone);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                running = false;
                break;
            }
        }
        for (Future<RefreshResult> task : pending) {
            AccountSession session = submittedRefreshes.remove(task);
            if (session != null) refreshing.remove(session.id());
            task.cancel(true);
        }
        return queuedChoices;
    }

    private boolean applyCompletedRefreshes() {
        boolean changed = false;
        Future<RefreshResult> completed;
        while ((completed = refreshCompletions.poll()) != null) {
            AccountSession session = submittedRefreshes.remove(completed);
            if (session != null) refreshing.remove(session.id());
            try {
                RefreshResult result = completed.get();
                if (result.snapshot() != null) displayedSnapshots.put(result.session().id(), result.snapshot());
            } catch (java.util.concurrent.CancellationException | java.util.concurrent.ExecutionException ignored) {
                // Other account rows remain independent when a session fails.
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return changed;
            }
            changed = true;
        }
        return changed;
    }

    private void renderDashboard() {
        if (antigravityLoader != null) {
            renderCombinedDashboard();
            return;
        }
        List<AccountSession> sessions = accounts.accounts();
        List<AccountRow> rows = new ArrayList<>();
        for (AccountSession session : sessions) {
            Snapshot snapshot = displayedSnapshots.getOrDefault(session.id(), session.snapshot());
            rows.add(new AccountRow(session.alias(), accountPlan(snapshot), usage(snapshot), resetDate(snapshot)));
        }
        TerminalLayout.Size terminal = TerminalLayout.detect(output);
        List<String> body = dashboardBody(rows, sessions.isEmpty());
        int width = body.stream().mapToInt(String::length).max().orElse(MIN_CONTENT_WIDTH);
        width = Math.max(MIN_CONTENT_WIDTH, width);
        int available = terminal.width() > 0 ? Math.max(1, terminal.width() - 4) : width;
        if (width > available) {
            body = compactBody(rows, sessions.isEmpty(), available);
            width = body.stream().mapToInt(String::length).max().orElse(available);
        }
        width = Math.min(width, available);
        List<String> framed = TerminalLayout.box("CODEX USAGE TRACKER", body, width, terminal.width());
        TerminalLayout.printLeftAligned(output, framed, "Select an option: ");
    }

    private void renderCombinedDashboard() {
        List<DashboardRow> codexRows = new ArrayList<>();
        for (AccountSession session : accounts.accounts()) {
            Snapshot snapshot = displayedSnapshots.getOrDefault(session.id(), session.snapshot());
            codexRows.add(new DashboardRow(session.alias(), accountPlan(snapshot), usage(snapshot),
                    resetDate(snapshot), "N/A"));
        }
        List<DashboardRow> geminiRows = antigravityData == null ? List.of() : antigravityData.rows().stream()
                .map(row -> new DashboardRow(row.account(), "N/A", row.remaining(), row.resetDate(), row.resetTime()))
                .toList();

        int codexWidth = tableWidth(codexRows, false);
        int geminiWidth = tableWidth(geminiRows, true);
        int tableWidth = Math.max(codexWidth, geminiWidth);
        TerminalLayout.Size terminal = TerminalLayout.detect(output);
        int available = terminal.width() > 0 ? Math.max(1, terminal.width() - 4) : tableWidth;
        List<String> body = tableWidth <= available
                ? combinedTableBody(codexRows, geminiRows, tableWidth)
                : compactCombinedBody(codexRows, geminiRows, available);
        int width = body.stream().mapToInt(String::length).max().orElse(Math.min(tableWidth, available));
        width = Math.min(Math.max(1, width), available);
        List<String> framed = TerminalLayout.box("AI USAGE TRACKER", body, width, terminal.width());
        TerminalLayout.printLeftAligned(output, framed, "Select an option: ");
    }

    private int tableWidth(List<DashboardRow> rows, boolean gemini) {
        int account = "ACCOUNT".length();
        int plan = gemini ? 0 : "PLAN".length();
        int remaining = "REMAINING".length();
        int resetDate = "RESET DATE".length();
        int time = gemini ? "TIME".length() : 0;
        for (DashboardRow row : rows) {
            account = Math.max(account, row.account().length());
            if (!gemini) plan = Math.max(plan, row.plan().length());
            remaining = Math.max(remaining, row.remaining().length());
            resetDate = Math.max(resetDate, row.resetDate().length());
            if (gemini) time = Math.max(time, row.time().length());
        }
        int widths = account + remaining + resetDate + (gemini ? time : plan);
        return widths + 3 * TABLE_COLUMN_GAP;
    }

    private List<String> combinedTableBody(List<DashboardRow> codexRows, List<DashboardRow> geminiRows, int tableWidth) {
        List<String> lines = new ArrayList<>();
        appendTableSection(lines, "CODEX", codexRows, false, "No configured accounts", tableWidth);
        appendTableSection(lines, "GEMINI - ANTIGRAVITY", geminiRows, true, "No registered Google accounts", tableWidth);
        appendProviderMessages(lines, tableWidth);
        lines.add("");
        lines.add(TerminalMenu.DIVIDER);
        lines.add("NAVIGATION");
        lines.add("");
        TerminalMenu.addOption(lines, "0", "Back to Main Menu");
        return lines;
    }

    private void appendTableSection(List<String> lines, String heading, List<DashboardRow> rows,
                                    boolean gemini, String emptyMessage, int sharedTableWidth) {
        int accountWidth = Math.max("ACCOUNT".length(), rows.stream().mapToInt(row -> row.account().length()).max().orElse(0));
        int planWidth = gemini ? 0 : Math.max("PLAN".length(), rows.stream().mapToInt(row -> row.plan().length()).max().orElse(0));
        int remainingWidth = Math.max("REMAINING".length(), rows.stream().mapToInt(row -> row.remaining().length()).max().orElse(0));
        int resetDateWidth = Math.max("RESET DATE".length(), rows.stream().mapToInt(row -> row.resetDate().length()).max().orElse(0));
        int timeWidth = gemini ? Math.max("TIME".length(), rows.stream().mapToInt(row -> row.time().length()).max().orElse(0)) : 0;
        int tableWidth = gemini ? tableWidth(rows, true) : sharedTableWidth;
        if (!gemini) {
            int extra = Math.max(0, tableWidth - tableWidth(rows, false));
            int[] widths = {accountWidth, planWidth, remainingWidth, resetDateWidth};
            for (int i = 0; extra > 0; i = (i + 1) % widths.length, extra--) widths[i]++;
            accountWidth = widths[0];
            planWidth = widths[1];
            remainingWidth = widths[2];
            resetDateWidth = widths[3];
        }
        lines.add(heading);
        lines.add("-".repeat(tableWidth));
        if (gemini) {
            lines.add(String.format("%-" + accountWidth + "s %-" + remainingWidth + "s %-" + resetDateWidth + "s %-" + timeWidth + "s",
                    "ACCOUNT", "REMAINING", "RESET DATE", "TIME"));
            lines.add("-".repeat(accountWidth) + " " + "-".repeat(remainingWidth) + " "
                    + "-".repeat(resetDateWidth) + " " + "-".repeat(timeWidth));
        } else {
            lines.add(String.format("%-" + accountWidth + "s %-" + planWidth + "s %-" + remainingWidth + "s %-" + resetDateWidth + "s",
                    "ACCOUNT", "PLAN", "REMAINING", "RESET DATE"));
            lines.add("-".repeat(accountWidth) + " " + "-".repeat(planWidth) + " "
                    + "-".repeat(remainingWidth) + " " + "-".repeat(resetDateWidth));
        }
        if (rows.isEmpty()) lines.add(emptyMessage);
        for (DashboardRow row : rows) {
            if (gemini) {
                lines.add(String.format("%-" + accountWidth + "s %-" + remainingWidth + "s %-" + resetDateWidth + "s %-" + timeWidth + "s",
                        row.account(), row.remaining(), row.resetDate(), row.time()));
            } else {
                lines.add(String.format("%-" + accountWidth + "s %-" + planWidth + "s %-" + remainingWidth + "s %-" + resetDateWidth + "s",
                        row.account(), row.plan(), row.remaining(), row.resetDate()));
            }
        }
        lines.add("");
    }

    private List<String> compactCombinedBody(List<DashboardRow> codexRows, List<DashboardRow> geminiRows, int width) {
        List<String> lines = new ArrayList<>();
        appendCompactSection(lines, "CODEX", codexRows, width, false, "No configured accounts");
        appendCompactSection(lines, "GEMINI - ANTIGRAVITY", geminiRows, width, true, "No registered Google accounts");
        appendProviderMessages(lines, width);
        lines.add("");
        lines.add(TerminalMenu.DIVIDER);
        lines.addAll(TerminalLayout.wrap("NAVIGATION", width));
        lines.add("");
        addWrappedOption(lines, "0", "Back to Main Menu", width);
        return lines;
    }

    private void appendCompactSection(List<String> lines, String heading, List<DashboardRow> rows,
                                      int width, boolean gemini, String emptyMessage) {
        lines.addAll(TerminalLayout.wrap(heading, width));
        lines.add("-".repeat(width));
        if (rows.isEmpty()) lines.addAll(TerminalLayout.wrap(emptyMessage, width));
        for (DashboardRow row : rows) {
            lines.addAll(TerminalLayout.wrapIndented("ACCOUNT: " + row.account(), width));
            if (!gemini) lines.addAll(TerminalLayout.wrapIndented("  PLAN: " + row.plan(), width));
            lines.addAll(TerminalLayout.wrapIndented("  REMAINING: " + row.remaining(), width));
            lines.addAll(TerminalLayout.wrapIndented("  RESET DATE: " + row.resetDate(), width));
            if (gemini) lines.addAll(TerminalLayout.wrapIndented("  TIME: " + row.time(), width));
            lines.add("");
        }
    }

    private void appendProviderMessages(List<String> lines, int width) {
        List<String> messages = antigravityData == null ? List.of() : antigravityData.messages();
        if (messages.isEmpty() && antigravityFailure == null) return;
        lines.add("");
        for (String message : messages) lines.addAll(TerminalLayout.wrapIndented(message, width));
        if (antigravityFailure != null) lines.addAll(TerminalLayout.wrapIndented(antigravityFailure, width));
    }

    private void addWrappedOption(List<String> lines, String key, String label, int width) {
        lines.addAll(TerminalLayout.wrap("[" + key + "]  " + label, width));
    }

    private List<String> dashboardBody(List<AccountRow> rows, boolean noAccounts) {
        int accountWidth = "ACCOUNT".length(), planWidth = "PLAN".length();
        int usageWidth = "REMAINING".length(), resetWidth = "RESET DATE".length();
        for (AccountRow row : rows) {
            accountWidth = Math.max(accountWidth, row.alias().length());
            planWidth = Math.max(planWidth, row.plan().length());
            usageWidth = Math.max(usageWidth, row.usage().length());
            resetWidth = Math.max(resetWidth, row.resetDate().length());
        }
        List<String> lines = new ArrayList<>();
        lines.add("");
        lines.add("ACCOUNTS"); lines.add("");
        lines.add(String.format("%-" + accountWidth + "s %-" + planWidth + "s %-" + usageWidth + "s %-" + resetWidth + "s", "ACCOUNT", "PLAN", "REMAINING", "RESET DATE"));
        lines.add("-".repeat(accountWidth) + " " + "-".repeat(planWidth) + " " + "-".repeat(usageWidth) + " " + "-".repeat(resetWidth));
        for (AccountRow row : rows) lines.add(String.format("%-" + accountWidth + "s %-" + planWidth + "s %-" + usageWidth + "s %-" + resetWidth + "s", row.alias(), row.plan(), row.usage(), row.resetDate()));
        if (rows.isEmpty() && noAccounts) lines.add("No configured accounts");
        lines.add("");
        lines.add(TerminalMenu.DIVIDER);
        lines.add("NAVIGATION"); lines.add("");
        TerminalMenu.addOption(lines, "0", standalone ? "Exit" : "Back to Main Menu");
        return lines;
    }

    private List<String> compactBody(List<AccountRow> rows, boolean noAccounts, int width) {
        List<String> lines = new ArrayList<>();
        lines.add("");
        lines.add("ACCOUNTS"); lines.add("");
        for (AccountRow row : rows) {
            lines.addAll(TerminalLayout.wrap("ACCOUNT:", width)); lines.addAll(TerminalLayout.wrap(row.alias(), width));
            lines.addAll(TerminalLayout.wrap("PLAN:", width)); lines.addAll(TerminalLayout.wrap(row.plan(), width));
            lines.addAll(TerminalLayout.wrap("REMAINING:", width)); lines.addAll(TerminalLayout.wrap(row.usage(), width));
            lines.addAll(TerminalLayout.wrap("RESET DATE:", width)); lines.addAll(TerminalLayout.wrap(row.resetDate(), width));
            lines.add("");
        }
        if (rows.isEmpty() && noAccounts) lines.add("No configured accounts");
        lines.add("");
        lines.add(TerminalMenu.DIVIDER);
        lines.addAll(TerminalLayout.wrap("NAVIGATION", width));
        lines.add("");
        TerminalMenu.addOption(lines, "0", standalone ? "Exit" : "Back to Main Menu");
        return lines;
    }

    private String accountPlan(Snapshot snapshot) {
        AccountInfo account = snapshot == null ? null : snapshot.account();
        return account == null ? "Unavailable" : displayPlan(account.planType());
    }

    private String usage(Snapshot snapshot) {
        RateLimit primary = primaryLimit(snapshot);
        if (primary == null || primary.primary() == null || primary.primary().usedPercent() == null)
            return "Unavailable";
        return progressBar.format(primary.primary().usedPercent());
    }

    private String resetDate(Snapshot snapshot) {
        RateLimit primary = primaryLimit(snapshot);
        Long reset = primary == null || primary.primary() == null ? null : primary.primary().resetsAtEpochSeconds();
        if (reset == null) return "Unavailable";
        try {
            return DateTimeFormatter.ofPattern("MMMM d, uuuu", java.util.Locale.ENGLISH)
                    .format(Instant.ofEpochSecond(reset).atZone(ZoneId.systemDefault()));
        } catch (RuntimeException ignored) { return "Unavailable"; }
    }

    private RateLimit primaryLimit(Snapshot snapshot) {
        RateLimits limits = snapshot == null ? null : snapshot.rateLimits();
        RateLimit primary = limits == null ? null : limits.primaryView();
        if ((primary == null || primary.primary() == null) && limits != null) {
            RateLimit codex = limits.byLimitId().get("codex");
            if (codex != null && codex.primary() != null) primary = codex;
        }
        return primary;
    }

    private String displayPlan(String plan) {
        if (plan == null || plan.isBlank()) return "Unavailable";
        String normalized = plan.replace('_', ' ');
        return normalized.substring(0, 1).toUpperCase(java.util.Locale.ROOT)
                + normalized.substring(1).toLowerCase(java.util.Locale.ROOT);
    }

    private record DashboardRow(String account, String plan, String remaining, String resetDate, String time) { }

    private record AccountRow(String alias, String plan, String usage, String resetDate) { }

    private record RefreshResult(AccountSession session, Snapshot snapshot) { }
}
