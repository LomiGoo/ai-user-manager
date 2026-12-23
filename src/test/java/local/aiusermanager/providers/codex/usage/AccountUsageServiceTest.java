package local.aiusermanager.providers.codex.usage;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import local.aiusermanager.providers.codex.account.AccountConfiguration;
import local.aiusermanager.providers.codex.process.AppServerProcessManager;
import local.aiusermanager.providers.codex.rpc.CodexAppServerClient;
import local.aiusermanager.providers.codex.rpc.JsonRpcException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

class AccountUsageServiceTest {
    @TempDir Path temp;
    private final ObjectMapper mapper = new ObjectMapper();

    @Test void parsesAccountLimitsUsagePartialDataAndUpdateNotificationPerAccount() throws Exception {
        Path fake = fakeServer();
        try (var manager = new AppServerProcessManager(fake)) {
            var p1 = manager.start(new AccountConfiguration("Main", temp.resolve(".codex-complete")));
            var p2 = manager.start(new AccountConfiguration("Worker 1", temp.resolve(".codex-partial")));
            try (var c1 = new CodexAppServerClient(p1); var c2 = new CodexAppServerClient(p2)) {
                var main = new AccountUsageService(c1); var worker = new AccountUsageService(c2);
                var account = main.readAccount();
                assertTrue(account.authenticated()); assertEquals("chatgpt", account.accountType());
                assertEquals("plus", account.planType()); assertTrue(account.requiresOpenAiAuth());
                assertFalse(account.metadata().containsKey("email"));
                var limits = main.readRateLimits();
                assertEquals(25.0, limits.primaryView().primary().usedPercent());
                assertEquals(15L, limits.primaryView().primary().windowDurationMinutes());
                assertEquals(60L, limits.primaryView().secondary().windowDurationMinutes());
                assertEquals(2, limits.byLimitId().size());
                var usage = main.readTokenUsage();
                assertEquals(1234567L, usage.lifetimeTokens()); assertEquals(45678L, usage.peakDailyTokens());
                assertEquals(1, usage.dailyBuckets().size()); assertEquals(12345L, usage.dailyBuckets().get(0).tokens());

                var partial = worker.readAccount(); assertFalse(partial.authenticated()); assertNull(partial.planType());
                var partialLimits = worker.readRateLimits(); assertNull(partialLimits.primaryView());
                var partialUsage = worker.readTokenUsage(); assertNull(partialUsage.lifetimeTokens());
                assertNull(partialUsage.dailyBuckets());

                c1.rpc().request("test/update", mapper.createObjectNode(), java.time.Duration.ofSeconds(2));
                long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(2);
                while (main.latestRateLimits() == limits && System.nanoTime() < deadline) Thread.sleep(10);
                assertEquals(77.0, main.latestRateLimits().primaryView().primary().usedPercent());
                assertEquals(partialLimits, worker.latestRateLimits(), "Main notification must not replace Worker 1 data");
            }
        }
    }

    @Test void endpointFailuresRemainIndependent() throws Exception {
        Path fake = fakeServer();
        for (String endpoint : new String[]{"account", "limits", "usage"}) {
            try (var manager = new AppServerProcessManager(fake)) {
                var p = manager.start(new AccountConfiguration("failure", temp.resolve(".codex-fail-" + endpoint)));
                try (var client = new CodexAppServerClient(p)) {
                    var service = new AccountUsageService(client);
                    if (endpoint.equals("account")) {
                        assertThrows(JsonRpcException.class, service::readAccount);
                        assertNotNull(service.readRateLimits()); assertNotNull(service.readTokenUsage());
                    } else if (endpoint.equals("limits")) {
                        assertNotNull(service.readAccount()); assertThrows(JsonRpcException.class, service::readRateLimits);
                        assertNotNull(service.readTokenUsage());
                    } else {
                        assertNotNull(service.readAccount()); assertNotNull(service.readRateLimits());
                        assertThrows(JsonRpcException.class, service::readTokenUsage);
                    }
                }
            }
        }
    }

    @Test void reportsUnsupportedMethodsAndInvalidResponsesWithoutLeakingServerText() throws Exception {
        Path fake = fakeServer();
        for (String mode : new String[]{"unsupported", "invalid"}) {
            try (var manager = new AppServerProcessManager(fake)) {
                var process = manager.start(new AccountConfiguration("diagnostic", temp.resolve(".codex-" + mode)));
                try (var client = new CodexAppServerClient(process)) {
                    var service = new AccountUsageService(client);
                    JsonRpcException error = assertThrows(JsonRpcException.class, service::readAccount);
                    if (mode.equals("unsupported")) assertTrue(error.getMessage().contains("RPC method unsupported: account/read"));
                    else assertTrue(error.getMessage().contains("Invalid response from account/read"));
                    assertFalse(error.getMessage().contains("private"));
                }
            }
        }
    }

    @Test void nullAccountIsReportedAsUnauthenticated() throws Exception {
        try (var manager = new AppServerProcessManager(fakeServer())) {
            var process = manager.start(new AccountConfiguration("signed out", temp.resolve(".codex-partial")));
            try (var client = new CodexAppServerClient(process)) {
                assertFalse(new AccountUsageService(client).readAccount().authenticated());
            }
        }
    }

    @Test void requestTimeoutHasAnIdentifiableDiagnostic() throws Exception {
        try (var manager = new AppServerProcessManager(fakeServer())) {
            var process = manager.start(new AccountConfiguration("timeout", temp.resolve(".codex-timeout")));
            try (var client = new CodexAppServerClient(process)) {
                JsonRpcException error = assertThrows(JsonRpcException.class,
                        () -> client.rpc().request("noResponse", mapper.createObjectNode(), java.time.Duration.ofMillis(100)));
                assertTrue(error.getMessage().contains("Request timeout for RPC method noResponse"));
            }
        }
    }

    private Path fakeServer() throws Exception {
        Path dir = Files.createDirectories(temp.resolve(".codex-fake")); Path ps = dir.resolve("server.ps1");
        Files.writeString(ps, """
                $mode = [System.IO.Path]::GetFileName($env:CODEX_HOME.TrimEnd([char]92, [char]47)).Replace('.codex-', '')
                while ($null -ne ($line = [Console]::ReadLine())) {
                  $m = $line | ConvertFrom-Json
                  if (($mode -eq 'timeout' -and $m.method -eq 'noResponse') -or ($mode -eq 'unsupported' -and $m.method -eq 'account/read')) {
                    if ($mode -eq 'timeout') { continue }
                    [Console]::WriteLine((@{id=$m.id;error=@{code=-32601;message='private server detail'}} | ConvertTo-Json -Compress -Depth 8)); continue
                  }
                  if ($mode -eq 'invalid' -and $m.method -eq 'account/read') {
                    [Console]::WriteLine((@{id=$m.id;result=@{unexpected=$true}} | ConvertTo-Json -Compress -Depth 8)); continue
                  }
                  if ($m.method -eq 'test/update') {
                    [Console]::WriteLine('{"method":"account/rateLimits/updated","params":{"rateLimits":{"limitId":"codex","primary":{"usedPercent":77}}}}')
                    $res = @{}
                  } elseif (($mode -eq 'fail-account' -and $m.method -eq 'account/read') -or ($mode -eq 'fail-limits' -and $m.method -eq 'account/rateLimits/read') -or ($mode -eq 'fail-usage' -and $m.method -eq 'account/usage/read')) {
                    [Console]::WriteLine((@{id=$m.id;error=@{code=-1;message='fake failure'}} | ConvertTo-Json -Compress -Depth 8)); continue
                  } elseif ($mode -eq 'partial') {
                    if ($m.method -eq 'account/read') { $res = @{account=$null;requiresOpenaiAuth=$null} }
                    elseif ($m.method -eq 'account/rateLimits/read') { $res = @{rateLimits=$null;rateLimitsByLimitId=@{empty=@{primary=$null;secondary=@{usedPercent=$null}}}} }
                    elseif ($m.method -eq 'account/usage/read') { $res = @{summary=@{lifetimeTokens=$null};dailyUsageBuckets=$null} }
                    else { $res=@{} }
                  } elseif ($m.method -eq 'account/read') { $res = @{account=@{type='chatgpt';planType='plus';email='private@example.test'};requiresOpenaiAuth=$true} }
                  elseif ($m.method -eq 'account/rateLimits/read') { $res = @{rateLimits=@{limitId='codex';limitName='Codex';primary=@{usedPercent=25;windowDurationMins=15;resetsAt=1730947200};secondary=@{usedPercent=50;windowDurationMins=60;resetsAt=1730950800}};rateLimitsByLimitId=@{codex=@{limitId='codex';primary=@{usedPercent=25}};other=@{limitId='other';primary=@{usedPercent=42}}}} }
                  elseif ($m.method -eq 'account/usage/read') { $res = @{summary=@{lifetimeTokens=1234567;peakDailyTokens=45678;longestRunningTurnSec=540;currentStreakDays=8;longestStreakDays=14};dailyUsageBuckets=@(@{startDate='2026-06-18';tokens=12345})} }
                  else { $res=@{} }
                  [Console]::WriteLine((@{id=$m.id;result=$res} | ConvertTo-Json -Compress -Depth 12))
                }
                """, StandardCharsets.UTF_8);
        Path cmd=dir.resolve("codex.cmd"); Files.writeString(cmd,"@echo off\r\npowershell.exe -NoProfile -ExecutionPolicy Bypass -File \""+ps+"\"\r\n",StandardCharsets.UTF_8); return cmd;
    }
}
