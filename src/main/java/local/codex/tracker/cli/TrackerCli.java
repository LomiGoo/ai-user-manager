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

/** Numbered dashboard backed by the existing independent account sessions. */
public final class TrackerCli {
    private static final int MIN_CONTENT_WIDTH = 48;
    private static final long INITIALIZATION_WAIT_MILLIS = 12_000;
    private static final long LOAD_BATCH_TIMEOUT_MILLIS = 30_000;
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
    private final CompletionService<RefreshResult> refreshCompletions = new ExecutorCompletionService<>(refreshWorkers);
    private final Map<Future<RefreshResult>, AccountSession> submittedRefreshes = new ConcurrentHashMap<>();
    private volatile boolean running = true;
    private boolean standalone = true;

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
                if (applyCompletedRefreshes()) renderDashboard();
                if (choice == null && input.hasEnded()) running = false;
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            running = false;
            stopRefreshWorkers();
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

    private List<String> dashboardBody(List<AccountRow> rows, boolean noAccounts) {
        int accountWidth = "ACCOUNT".length(), planWidth = "PLAN".length();
        int usageWidth = "USAGE".length(), resetWidth = "RESET DATE".length();
        for (AccountRow row : rows) {
            accountWidth = Math.max(accountWidth, row.alias().length());
            planWidth = Math.max(planWidth, row.plan().length());
            usageWidth = Math.max(usageWidth, row.usage().length());
            resetWidth = Math.max(resetWidth, row.resetDate().length());
        }
        List<String> lines = new ArrayList<>();
        lines.add("");
        lines.add("ACCOUNTS"); lines.add("");
        lines.add(String.format("%-" + accountWidth + "s  %-" + planWidth + "s  %-" + usageWidth + "s  %-" + resetWidth + "s", "ACCOUNT", "PLAN", "USAGE", "RESET DATE"));
        lines.add("-".repeat(accountWidth) + "  " + "-".repeat(planWidth) + "  " + "-".repeat(usageWidth) + "  " + "-".repeat(resetWidth));
        for (AccountRow row : rows) lines.add(String.format("%-" + accountWidth + "s  %-" + planWidth + "s  %-" + usageWidth + "s  %-" + resetWidth + "s", row.alias(), row.plan(), row.usage(), row.resetDate()));
        if (rows.isEmpty() && noAccounts) lines.add("No configured accounts");
        lines.add("");
        lines.add(TerminalMenu.DIVIDER);
        lines.add("NAVIGATION"); lines.add("");
        lines.add(standalone ? "[0] Exit" : "[0] Back to Main Menu");
        return lines;
    }

    private List<String> compactBody(List<AccountRow> rows, boolean noAccounts, int width) {
        List<String> lines = new ArrayList<>();
        lines.add("");
        lines.add("ACCOUNTS"); lines.add("");
        for (AccountRow row : rows) {
            lines.addAll(TerminalLayout.wrap("ACCOUNT:", width)); lines.addAll(TerminalLayout.wrap(row.alias(), width));
            lines.addAll(TerminalLayout.wrap("PLAN:", width)); lines.addAll(TerminalLayout.wrap(row.plan(), width));
            lines.addAll(TerminalLayout.wrap("USAGE:", width)); lines.addAll(TerminalLayout.wrap(row.usage(), width));
            lines.addAll(TerminalLayout.wrap("RESET DATE:", width)); lines.addAll(TerminalLayout.wrap(row.resetDate(), width));
            lines.add("");
        }
        if (rows.isEmpty() && noAccounts) lines.add("No configured accounts");
        lines.add("");
        lines.add(TerminalMenu.DIVIDER);
        lines.addAll(TerminalLayout.wrap("NAVIGATION", width));
        lines.add("");
        lines.addAll(TerminalLayout.wrap(standalone ? "[0] Exit" : "[0] Back to Main Menu", width));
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

    private record AccountRow(String alias, String plan, String usage, String resetDate) { }

    private record RefreshResult(AccountSession session, Snapshot snapshot) { }
}
