package local.codex.tracker.cli;

import local.codex.tracker.config.AccountConfiguration;
import local.codex.tracker.process.AppServerProcessManager;
import local.codex.tracker.usage.MultiAccountManager;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.PipedInputStream;
import java.io.PipedOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Scanner;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

class TrackerCliTest {
    @TempDir Path temp;

    @Test void combinedDashboardGroupsProviderRowsAndShowsRemainingQuota() {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (var manager = new MultiAccountManager()) {
            var data = new AntigravityTrackerCli.Data(List.of(
                    new AntigravityTrackerCli.Row("Google Account 1", "Not yet tracked", "N/A", "N/A"),
                    new AntigravityTrackerCli.Row("Google Account 2 (saved)", "[##############] 100%",
                            "December 30, 2026", "4:28 PM")), List.of());
            new TrackerCli(manager, new MenuInput(new Scanner("0\n")), new PrintStream(bytes))
                    .runCombined(() -> data);
        }
        String screen = bytes.toString(StandardCharsets.UTF_8);
        assertTrue(screen.contains("AI USAGE TRACKER"), screen);
        assertTrue(screen.contains("CODEX"), screen);
        assertTrue(screen.contains("GEMINI - ANTIGRAVITY"), screen);
        int codexStart = screen.indexOf("CODEX");
        int geminiStart = screen.indexOf("GEMINI - ANTIGRAVITY");
        assertTrue(codexStart < geminiStart, screen);
        String codexSection = screen.substring(codexStart, geminiStart);
        String geminiSection = screen.substring(geminiStart);
        assertTrue(codexSection.contains("PLAN"), screen);
        assertFalse(codexSection.contains("TIME"), screen);
        assertFalse(geminiSection.contains("PLAN"), screen);
        assertTrue(geminiSection.contains("TIME"), screen);
        assertTrue(screen.contains("REMAINING"), screen);
        assertTrue(screen.contains("Google Account 1"), screen);
        assertTrue(screen.contains("Not yet tracked"), screen);
        assertTrue(screen.contains("Google Account 2 (saved)"), screen);
        assertTrue(screen.contains("[##############] 100%"), screen);
        assertTrue(screen.contains("December 30, 2026"), screen);
        assertTrue(screen.contains("4:28 PM"), screen);
        assertTrue(screen.contains("[R]  Refresh All"), screen);
        assertTrue(screen.contains("[0]  Back to Main Menu"), screen);
        assertEquals(0, screen.lines().filter(line -> line.contains("  USAGE  ")).count(), screen);
    }

    @Test void refreshAllKeepsCodexRefreshRunningWhenGeminiRefreshFails() throws Exception {
        var manager = new MultiAccountManager(new AppServerProcessManager(fakeServer()));
        manager.addAll(List.of(new AccountConfiguration("Refresh Worker", temp.resolve(".codex-refresh-test"))));
        try (var inputWriter = new PipedOutputStream(); var cliInput = new PipedInputStream(inputWriter)) {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            AtomicInteger geminiLoads = new AtomicInteger();
            var initial = new AntigravityTrackerCli.Data(List.of(
                    new AntigravityTrackerCli.Row("Google Account 1", "[##########----] 70%",
                            "December 30, 2026", "4:28 PM")), List.of());
            var refreshed = new AntigravityTrackerCli.Data(List.of(
                    new AntigravityTrackerCli.Row("Google Account 1", "[##############] 100%",
                            "January 2, 2027", "4:46 PM")), List.of());
            Thread cliThread = new Thread(() -> new TrackerCli(manager, new Scanner(cliInput),
                    new PrintStream(bytes)).runCombined(() -> {
                int attempt = geminiLoads.incrementAndGet();
                if (attempt == 1) return initial;
                if (attempt == 2) return refreshed;
                throw new IllegalStateException("simulated Gemini failure");
            }));
            cliThread.start();
            assertTrue(await(bytes, "Google Account 1", 3_000), bytes.toString(StandardCharsets.UTF_8));
            inputWriter.write("R\n".getBytes(StandardCharsets.UTF_8)); inputWriter.flush();
            assertTrue(await(bytes, "January 2, 2027", 2_000), bytes.toString(StandardCharsets.UTF_8));
            assertTrue(await(bytes, "[##------------] 15%", 3_000), bytes.toString(StandardCharsets.UTF_8));
            inputWriter.write("R\n".getBytes(StandardCharsets.UTF_8)); inputWriter.flush();
            assertTrue(await(bytes, "Gemini - Antigravity refresh failed", 2_000), bytes.toString(StandardCharsets.UTF_8));
            assertTrue(await(bytes, "[#-------------] 10%", 3_000), bytes.toString(StandardCharsets.UTF_8));
            assertEquals(3, geminiLoads.get());
            assertTrue(bytes.toString(StandardCharsets.UTF_8).contains("[##########----] 70%"));
            assertTrue(bytes.toString(StandardCharsets.UTF_8).contains("[##############] 100%"));
            inputWriter.write("0\n".getBytes(StandardCharsets.UTF_8)); inputWriter.flush();
            cliThread.join(2_000);
            assertFalse(cliThread.isAlive());
            inputWriter.close();
        } finally {
            manager.close();
        }
    }

    @Test void startupShowsLoadingImmediatelyAndUpdatesRowsAsAccountsFinish() throws Exception {
        try (InteractiveCli cli = launch(List.of(
                new AccountConfiguration("Main", temp.resolve(".codex-slow-main")),
                new AccountConfiguration("Worker 1", temp.resolve(".codex-worker"))))) {
            assertTrue(cli.await("CODEX USAGE TRACKER", 3_000));
            assertTrue(cli.await("Worker 1", 3_000));
            assertTrue(cli.await("Main", 3_000));
            String initial = cli.output();
            assertEquals(1, cli.count("CODEX USAGE TRACKER"));
            assertFalse(initial.contains("Refresh"));
            assertFalse(initial.contains("Select account to refresh"));
            assertFalse(initial.contains("Loading..."));
            assertFalse(cli.output().contains("user@gmail.test"));
            assertFalse(cli.output().contains("user2@gmail.test"), cli.output());
            assertTrue(cli.output().contains("Plus"));
            assertTrue(cli.output().contains("Pro"));
            assertTrue(cli.output().contains("[###########---] 75%"));
            assertTrue(cli.output().contains("[######--------] 42%"));

            cli.send("0");
            assertTrue(cli.await("[OK] Stopping account processes.", 1_000));
            assertTrue(cli.join(1_000));
        }
    }

    @Test void failedAccountStillAppearsInTheSingleStartupRender() throws Exception {
        try (InteractiveCli cli = launch(List.of(
                new AccountConfiguration("Main", temp.resolve(".codex-main")),
                new AccountConfiguration("Worker", temp.resolve(".codex-fail-worker"))))) {
            assertTrue(cli.await("Main", 2_000));
            assertTrue(cli.await("Unavailable", 2_000));
            assertFalse(cli.output().contains("user@gmail.test"));
            assertTrue(cli.output().contains("Worker"));
            assertTrue(cli.output().contains("Unavailable"));
            assertFalse(cli.output().contains("data loaded"));
            assertFalse(cli.output().contains("[WARN]"));
            assertEquals(1, cli.count("CODEX USAGE TRACKER"));
            cli.send("0");
            assertTrue(cli.join(1_000));
        }
    }

    @Test void longAccountValuesRemainCompleteAndUsageColumnsStayAligned() throws Exception {
        String alias = "Main-account-with-a-deliberately-long-alias";
        String plan = "ProfessionalSubscriptionTierWithLongName";
        try (InteractiveCli cli = launch(List.of(new AccountConfiguration(alias, temp.resolve(".codex-long-values"))))) {
            assertTrue(cli.await("Professional subscription tier with long name", 2_000));
            String dashboard = cli.output();
            assertTrue(dashboard.contains(alias), dashboard);
            assertFalse(dashboard.contains("very.long.gmail.alias"), dashboard);
            assertTrue(dashboard.contains("Professional subscription tier with long name"), dashboard);
            assertTrue(dashboard.contains("RESET DATE"), dashboard);
            assertTrue(dashboard.contains("January 1, 2030"), dashboard);
            cli.send("0");
            assertTrue(cli.join(1_000));
        }
    }

    @Test void initializationFailureLeavesAnUnavailableAccountRowWithoutStatusNoise() throws Exception {
        try (InteractiveCli cli = launch(List.of(new AccountConfiguration("Broken", temp.resolve(".codex-init-fail"))))) {
            assertTrue(cli.await("Unavailable", 2_000));
            assertTrue(cli.count("CODEX USAGE TRACKER") >= 1);
            assertTrue(cli.output().contains("Broken"));
            assertTrue(cli.output().contains("Unavailable"));
            assertFalse(cli.output().contains("[WARN]"));
            cli.send("0");
            assertTrue(cli.join(1_000));
        }
    }

    @Test void dashboardRendersAfterStartupBatchAndExitWorks() throws Exception {
        Path executable = fakeServer();
        var manager = new MultiAccountManager(new AppServerProcessManager(executable));
        manager.addAll(List.of(new AccountConfiguration("Slow Account", temp.resolve(".codex-init-slow"))));
        try (var inputWriter = new PipedOutputStream(); var cliInput = new PipedInputStream(inputWriter)) {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            Thread cliThread = new Thread(() -> new TrackerCli(manager, new Scanner(cliInput), new PrintStream(bytes)).run());
            cliThread.start();
            Thread.sleep(200);
            assertTrue(bytes.toString(StandardCharsets.UTF_8).isEmpty(), "tracker waits for the completed dashboard data before rendering");
            inputWriter.write("0\n".getBytes(StandardCharsets.UTF_8)); inputWriter.flush();
            cliThread.join(4_000);
            assertFalse(cliThread.isAlive(), "exit should return while initialization or usage RPCs are running");
            assertTrue(bytes.toString(StandardCharsets.UTF_8).contains("[OK] Stopping account processes."));
            assertFalse(bytes.toString(StandardCharsets.UTF_8).contains("CODEX USAGE TRACKER"));
            inputWriter.close();
        } finally {
            manager.close();
        }
    }

    private InteractiveCli launch(List<AccountConfiguration> configs) throws Exception {
        return new InteractiveCli(configs);
    }

    private final class InteractiveCli implements AutoCloseable {
        private final MultiAccountManager manager = new MultiAccountManager(new AppServerProcessManager(fakeServer()));
        private final PipedOutputStream writer = new PipedOutputStream();
        private final PipedInputStream reader;
        private final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        private final Thread thread;

        private InteractiveCli(List<AccountConfiguration> configs) throws Exception {
            reader = new PipedInputStream(writer);
            manager.addAll(configs);
            thread = new Thread(() -> new TrackerCli(manager, new Scanner(reader), new PrintStream(bytes)).run());
            thread.start();
        }

        private void send(String line) throws Exception { writer.write((line + "\n").getBytes(StandardCharsets.UTF_8)); writer.flush(); }
        private String output() { return bytes.toString(StandardCharsets.UTF_8); }
        private boolean await(String text, long millis) throws InterruptedException { return TrackerCliTest.await(bytes, text, millis); }
        private int count(String text) { return output().split(java.util.regex.Pattern.quote(text), -1).length - 1; }
        private boolean awaitCount(String text, int count, long millis) throws InterruptedException {
            long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(millis);
            while (System.nanoTime() < deadline) {
                if (count(text) >= count) return true;
                Thread.sleep(10);
            }
            return false;
        }
        private boolean join(long millis) throws InterruptedException { thread.join(millis); return !thread.isAlive(); }
        @Override public void close() throws Exception {
            if (thread.isAlive()) { send("0"); thread.join(1_000); }
            writer.close(); manager.close();
        }
    }

    private static boolean await(ByteArrayOutputStream bytes, String text, long millis) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(millis);
        while (System.nanoTime() < deadline) {
            if (bytes.toString(StandardCharsets.UTF_8).contains(text)) return true;
            Thread.sleep(10);
        }
        return false;
    }

    private Path fakeServer() throws Exception {
        Path dir = Files.createDirectories(temp.resolve(".codex-fake-" + System.nanoTime()));
        Path ps = dir.resolve("server.ps1");
        Files.writeString(ps, """
                $accountPath = $env:CODEX_HOME
                $rateReads = 0
                while ($null -ne ($line=[Console]::ReadLine())) {
                  $m=$line|ConvertFrom-Json
                  if ($m.method -eq 'initialized') { continue }
                  if ($m.method -eq 'initialize' -and $accountPath -like '*init-slow') { Start-Sleep -Seconds 2 }
                  if ($m.method -eq 'initialize' -and $accountPath -like '*init-fail') {
                    [Console]::WriteLine((@{id=$m.id;error=@{code=-1;message='redacted fake error'}}|ConvertTo-Json -Compress)); continue
                  }
                  if ($m.method -eq 'account/read' -and $accountPath -like '*slow-main') { Start-Sleep -Milliseconds 1500 }
                  if ($m.method -eq 'account/read') {
                    $worker = $accountPath -like '*worker*'
                    $long = $accountPath -like '*long-values*'
                    $email = if ($long) { 'very.long.gmail.alias.for.codex.usage.tracker@gmail.test' } elseif ($worker) { 'user2@gmail.test' } else { 'user@gmail.test' }
                    $plan = if ($long) { 'professional_subscription_tier_with_long_name' } elseif ($worker) { 'pro' } else { 'plus' }
                    $r=@{account=@{type='chatgpt';planType=$plan;email=$email};requiresOpenaiAuth=$true}
                  } elseif ($m.method -eq 'account/rateLimits/read' -and $accountPath -like '*fail-worker') {
                    [Console]::WriteLine((@{id=$m.id;error=@{code=-1;message='redacted fake error'}}|ConvertTo-Json -Compress)); continue
                  } elseif ($m.method -eq 'account/rateLimits/read') {
                    $rateReads++
                    if ($accountPath -like '*fail-after-start' -and $rateReads -gt 1) {
                      [Console]::WriteLine((@{id=$m.id;error=@{code=-1;message='redacted fake error'}}|ConvertTo-Json -Compress)); continue
                    }
                    $used = if ($worker) { 58 } elseif ($accountPath -like '*refresh-test' -and $rateReads -gt 2) { 90 } elseif ($accountPath -like '*refresh-test' -and $rateReads -gt 1) { 85 } else { 25 }
                    $r=@{rateLimits=@{limitId='codex';primary=@{usedPercent=$used;windowDurationMins=30;resetsAt=1893456000};secondary=$null};rateLimitsByLimitId=@{}}
                  } elseif ($m.method -eq 'account/usage/read') { $r=@{summary=@{lifetimeTokens=100;peakDailyTokens=50};dailyUsageBuckets=@()} }
                  else { $r=@{} }
                  [Console]::WriteLine((@{id=$m.id;result=$r}|ConvertTo-Json -Compress -Depth 10))
                }
                """, StandardCharsets.UTF_8);
        Path cmd = dir.resolve("codex.cmd");
        Files.writeString(cmd, "@echo off\r\npowershell.exe -NoProfile -ExecutionPolicy Bypass -File \"" + ps + "\"\r\n", StandardCharsets.UTF_8);
        return cmd;
    }
}
