package local.aiusermanager.providers.codex.rpc;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import local.aiusermanager.providers.codex.account.AccountConfiguration;
import local.aiusermanager.providers.codex.process.AppServerProcess;
import local.aiusermanager.providers.codex.process.AppServerProcessManager;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

class CodexAppServerClientTest {
    @TempDir Path temporaryDirectory;
    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void initializesAccountsIndependentlyMatchesResponsesAndHandlesBadInputAndExit() throws Exception {
        Path script = createFakeServer();
        try (AppServerProcessManager manager = new AppServerProcessManager(script)) {
            AppServerProcess mainProcess = manager.start(new AccountConfiguration("Main", temporaryDirectory.resolve(".codex-main")));
            AppServerProcess workerProcess = manager.start(new AccountConfiguration("Worker 1", temporaryDirectory.resolve(".codex-worker")));
            try (CodexAppServerClient main = new CodexAppServerClient(mainProcess);
                 CodexAppServerClient worker = new CodexAppServerClient(workerProcess)) {
                CountDownLatch notifications = new CountDownLatch(2);
                main.rpc().onMessage(message -> { if (message.path("method").asText().equals("server/notice")) notifications.countDown(); });
                worker.rpc().onMessage(message -> { if (message.path("method").asText().equals("server/notice")) notifications.countDown(); });
                main.initialize();
                worker.initialize();
                assertEquals(CodexAppServerClient.InitializationStatus.INITIALIZED, main.status());
                assertEquals(CodexAppServerClient.InitializationStatus.INITIALIZED, worker.status());
                assertTrue(notifications.await(2, TimeUnit.SECONDS));

                var slow = main.rpc().requestAsync("slow", mapper.createObjectNode(), Duration.ofSeconds(3));
                var fast = main.rpc().requestAsync("fast", mapper.createObjectNode(), Duration.ofSeconds(3));
                assertEquals("fast", fast.get(2, TimeUnit.SECONDS).path("method").asText());
                assertEquals("slow", slow.get(2, TimeUnit.SECONDS).path("method").asText());

                CountDownLatch malformed = new CountDownLatch(1);
                main.rpc().onProtocolError(message -> { if (message.startsWith("Malformed JSON")) malformed.countDown(); });
                main.rpc().notify("test/malformed", mapper.createObjectNode());
                assertTrue(malformed.await(2, TimeUnit.SECONDS));

                var pending = worker.rpc().requestAsync("wait", mapper.createObjectNode(), Duration.ofSeconds(5));
                worker.rpc().notify("test/exit", mapper.createObjectNode());
                assertThrows(Exception.class, () -> pending.get(2, TimeUnit.SECONDS));
                assertEquals(CodexAppServerClient.InitializationStatus.INITIALIZED, main.status());
            }
        }
    }

    private Path createFakeServer() throws Exception {
        Path directory = temporaryDirectory.resolve(".codex-fake codex");
        Files.createDirectories(directory);
        Path powershell = directory.resolve("fake-server.ps1");
        Files.writeString(powershell, """
                while ($null -ne ($line = [Console]::ReadLine())) {
                  try { $m = $line | ConvertFrom-Json } catch { [Console]::WriteLine('{broken'); continue }
                  if ($m.method -eq 'test/malformed') { [Console]::WriteLine('{broken'); continue }
                  if ($m.method -eq 'test/exit') { exit 0 }
                  if ($m.method -eq 'initialized') { continue }
                  if ($m.method -eq 'wait') { continue }
                  if ($m.method -eq 'initialize') {
                    [Console]::WriteLine((@{method='server/notice'; params=@{}} | ConvertTo-Json -Compress -Depth 8))
                  }
                  if ($null -ne $m.id) {
                    if ($m.method -eq 'slow') { Start-Sleep -Milliseconds 200 }
                    $result = @{ method=$m.method }
                    $response = @{ id=$m.id; result=$result }
                    [Console]::WriteLine(($response | ConvertTo-Json -Compress -Depth 8))
                  }
                }
                """, StandardCharsets.UTF_8);
        Path cmd = directory.resolve("codex.cmd");
        Files.writeString(cmd, "@echo off\r\npowershell.exe -NoProfile -ExecutionPolicy Bypass -File \"" + powershell + "\"\r\n", StandardCharsets.UTF_8);
        return cmd;
    }
}
