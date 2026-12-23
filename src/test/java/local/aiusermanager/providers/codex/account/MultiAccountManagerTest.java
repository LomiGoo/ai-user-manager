package local.aiusermanager.providers.codex.account;

import local.aiusermanager.providers.codex.account.AccountConfiguration;
import local.aiusermanager.providers.codex.process.AppServerProcessManager;
import local.aiusermanager.providers.codex.usage.UsageModels.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class MultiAccountManagerTest {
    @TempDir Path temp;

    @Test void keepsTwoAccountProcessesSnapshotsErrorsAndNotificationsIndependent() throws Exception {
        Path executable = fakeServer();
        var processManager = new AppServerProcessManager(executable);
        try (var accounts = new MultiAccountManager(processManager)) {
            var configured = List.of(
                    new AccountConfiguration("Main", temp.resolve(".codex-main-home")),
                    new AccountConfiguration("Worker 1", temp.resolve(".codex-worker-home")));
            var sessions = accounts.addAll(configured);
            var main = accounts.byAlias("Main"); var worker = accounts.byAlias("Worker 1");
            assertEquals(2, sessions.size()); assertNotEquals(main.id(), worker.id());
            assertNotEquals(main.configuration().codexHome(), worker.configuration().codexHome());
            awaitInitialized(main, worker);
            assertTrue(main.isProcessAlive()); assertTrue(worker.isProcessAlive());
            assertNull(main.initializationError()); assertNull(worker.initializationError());

            var mainSnapshot = main.refresh(); var workerSnapshot = worker.refresh();
            assertEquals("plus", mainSnapshot.account().planType());
            assertEquals("pro", workerSnapshot.account().planType());
            assertEquals(11.0, mainSnapshot.rateLimits().primaryView().primary().usedPercent());
            assertEquals(20.0, workerSnapshot.rateLimits().primaryView().primary().usedPercent());
            assertEquals(1000L, mainSnapshot.tokenUsage().lifetimeTokens());
            assertNull(workerSnapshot.tokenUsage());
            assertNull(mainSnapshot.tokenUsageError()); assertTrue(workerSnapshot.tokenUsageError().contains("server error code -1"));
            assertFalse(mainSnapshot.account().metadata().containsKey("email"));
            assertNotNull(workerSnapshot.account()); // endpoint failure did not discard unrelated account data

            // Server sends a distinct rate-limit update to each process; each session exposes only its own update.
            mainSnapshot = main.refresh(); workerSnapshot = worker.refresh();
            assertEquals(11.0, mainSnapshot.rateLimits().primaryView().primary().usedPercent());
            assertEquals(20.0, workerSnapshot.rateLimits().primaryView().primary().usedPercent());
            assertTrue(accounts.remove("Worker 1"));
            assertFalse(worker.isProcessAlive()); assertTrue(main.isProcessAlive());
            assertEquals(11.0, main.snapshot().rateLimits().primaryView().primary().usedPercent());
        }
    }

    @Test void synchronizingDiscoveryAddsNewHomesAndRemovesHomesThatDisappeared() throws Exception {
        Path executable = fakeServer();
        try (var accounts = new MultiAccountManager(new AppServerProcessManager(executable))) {
            var initial = List.of(new AccountConfiguration("First", temp.resolve(".codex-first-home")),
                    new AccountConfiguration("Second", temp.resolve(".codex-second-home")));
            accounts.synchronize(initial);
            assertEquals(Set.of("First", "Second"), accounts.accounts().stream().map(AccountSession::alias).collect(java.util.stream.Collectors.toSet()));
            assertTrue(accounts.accounts().stream().allMatch(AccountSession::isInitializing), "registered sessions remain lazy until a module needs them");
            assertTrue(accounts.accounts().stream().noneMatch(AccountSession::isProcessAlive));

            var updated = List.of(new AccountConfiguration("Second", temp.resolve(".codex-second-home")),
                    new AccountConfiguration("New", temp.resolve(".codex-new-home")));
            accounts.synchronize(updated);
            assertEquals(Set.of("Second", "New"), accounts.accounts().stream().map(AccountSession::alias).collect(java.util.stream.Collectors.toSet()));
            assertNull(accounts.byAlias("First"));
        }
    }

    private void awaitInitialized(local.aiusermanager.providers.codex.account.AccountSession... sessions) throws InterruptedException {
        long deadline=System.nanoTime()+java.util.concurrent.TimeUnit.SECONDS.toNanos(5);
        while(System.nanoTime()<deadline) {
            boolean done=java.util.Arrays.stream(sessions).allMatch(s -> !s.isInitializing());
            if(done) return;
            Thread.sleep(10);
        }
        fail("Fake App Server initialization did not finish in time");
    }

    private Path fakeServer() throws Exception {
        Path dir=Files.createDirectories(temp.resolve(".codex-fake")); Path ps=dir.resolve("server.ps1");
        Files.writeString(ps, """
                $accountHome = $env:CODEX_HOME
                $plan = if ($accountHome -like '*worker-home') { 'pro' } else { 'plus' }
                $used = if ($plan -eq 'pro') { 20 } else { 10 }
                $tokens = if ($plan -eq 'pro') { 2000 } else { 1000 }
                while ($null -ne ($line = [Console]::ReadLine())) {
                  $m = $line | ConvertFrom-Json
                  if ($m.method -eq 'initialized') { continue }
                  if ($m.method -eq 'test/update') {
                    [Console]::WriteLine((@{method='account/rateLimits/updated';params=@{rateLimits=@{limitId='codex';primary=@{usedPercent=$used}}}} | ConvertTo-Json -Compress -Depth 8))
                    $res=@{}
                  } elseif ($m.method -eq 'account/read') { $res=@{account=@{type='chatgpt';planType=$plan;email='excluded@example.test'};requiresOpenaiAuth=$true} }
                  elseif ($m.method -eq 'account/rateLimits/read') { $res=@{rateLimits=@{limitId='codex';primary=@{usedPercent=$used;windowDurationMins=30};secondary=$null};rateLimitsByLimitId=@{codex=@{limitId='codex';primary=@{usedPercent=$used}}}} }
                  elseif ($m.method -eq 'account/usage/read' -and $plan -eq 'pro') { [Console]::WriteLine((@{id=$m.id;error=@{code=-1;message='fake failure'}} | ConvertTo-Json -Compress)); continue }
                  elseif ($m.method -eq 'account/usage/read') {
                    [Console]::WriteLine((@{method='account/rateLimits/updated';params=@{rateLimits=@{limitId='codex';primary=@{usedPercent=($used + 1)}}}} | ConvertTo-Json -Compress -Depth 8))
                    $res=@{summary=@{lifetimeTokens=$tokens;peakDailyTokens=$null};dailyUsageBuckets=@(@{startDate='2026-12-20';tokens=$tokens})}
                  }
                  else { $res=@{} }
                  if ($null -ne $m.id) { [Console]::WriteLine((@{id=$m.id;result=$res} | ConvertTo-Json -Compress -Depth 10)) }
                }
                """, StandardCharsets.UTF_8);
        Path cmd=dir.resolve("codex.cmd"); Files.writeString(cmd,"@echo off\r\npowershell.exe -NoProfile -ExecutionPolicy Bypass -File \""+ps+"\"\r\n",StandardCharsets.UTF_8); return cmd;
    }
}
