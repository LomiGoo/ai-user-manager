package local.aiusermanager.providers.codex.process;

import local.aiusermanager.providers.codex.account.AccountConfiguration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

class AppServerProcessManagerTest {
    @TempDir Path temporaryDirectory;

    @Test
    void launchesBothAccountsWithIndependentHomesAndStreams() throws Exception {
        Path bin = temporaryDirectory.resolve(".codex-fake codex bin");
        Files.createDirectories(bin);
        Path script = bin.resolve("codex.cmd");
        Files.writeString(script, "@echo off\r\necho HOME=%CODEX_HOME%\r\n:readline\r\nset /p line=\r\nif \"%line%\"==\"STOP\" exit /b 0\r\necho OUT:%line%\r\necho ERR:%line% 1>&2\r\ngoto readline\r\n", StandardCharsets.UTF_8);
        try (AppServerProcessManager manager = new AppServerProcessManager(script)) {
            AccountConfiguration main = new AccountConfiguration("Main", temporaryDirectory.resolve(".codex-main-home"));
            AccountConfiguration worker = new AccountConfiguration("Worker 1", temporaryDirectory.resolve(".codex-worker-home"));
            AppServerProcess mainProcess = manager.start(main);
            AppServerProcess workerProcess = manager.start(worker);

            assertNotSame(mainProcess, workerProcess);
            assertTrue(mainProcess.isAlive());
            assertTrue(workerProcess.isAlive());
            assertEquals("HOME=" + main.codexHome(), mainProcess.pollStdout(5, TimeUnit.SECONDS));
            assertEquals("HOME=" + worker.codexHome(), workerProcess.pollStdout(5, TimeUnit.SECONDS));

            mainProcess.writeLine("main-message");
            workerProcess.writeLine("worker-message");
            assertEquals("OUT:main-message", mainProcess.pollStdout(5, TimeUnit.SECONDS));
            assertTrue(mainProcess.pollStderr(5, TimeUnit.SECONDS).startsWith("ERR:main-message"));
            assertEquals("OUT:worker-message", workerProcess.pollStdout(5, TimeUnit.SECONDS));
            assertTrue(workerProcess.pollStderr(5, TimeUnit.SECONDS).startsWith("ERR:worker-message"));

            mainProcess.writeLine("STOP");
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
            while (mainProcess.isAlive() && System.nanoTime() < deadline) Thread.sleep(10);
            assertFalse(mainProcess.isAlive());
            assertTrue(workerProcess.isAlive(), "Stopping Main must not stop Worker 1");
            workerProcess.writeLine("STOP");
            manager.close();
            assertFalse(workerProcess.isAlive());
        }
    }

    @Test
    void rejectsExplicitScriptPathsThatCouldChangeCmdParsing() throws Exception {
        Path directory = Files.createDirectory(temporaryDirectory.resolve(".codex-unsafe&path"));
        Path script = directory.resolve("codex.cmd");
        Files.writeString(script, "@echo off\r\nexit /b 0\r\n", StandardCharsets.UTF_8);
        try (AppServerProcessManager manager = new AppServerProcessManager(script)) {
            java.io.IOException error = assertThrows(java.io.IOException.class, () -> manager.start(
                    new AccountConfiguration("Test", temporaryDirectory.resolve(".codex-home"))));
            assertTrue(error.getMessage().contains("unsafe shell characters"));
        }
    }
}
