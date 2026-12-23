package local.aiusermanager.providers.antigravity.installation;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.function.Supplier;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

/** Installs agy only through Google's documented Windows PowerShell installer. */
public final class AntigravityCliInstaller {
    private static final Duration TIMEOUT = Duration.ofMinutes(3);
    private final CommandRunner runner;
    private final Supplier<Path> cliPathSupplier;
    private final boolean windows;

    public AntigravityCliInstaller() { this(new ProcessCommandRunner(), () -> AntigravityInstallation.detect().cliPath(),
            System.getProperty("os.name", "").toLowerCase(java.util.Locale.ROOT).contains("win")); }
    public AntigravityCliInstaller(CommandRunner runner) { this(runner, () -> AntigravityInstallation.detect().cliPath(),
            System.getProperty("os.name", "").toLowerCase(java.util.Locale.ROOT).contains("win")); }
    AntigravityCliInstaller(CommandRunner runner, Supplier<Path> cliPathSupplier, boolean windows) {
        this.runner = runner; this.cliPathSupplier = cliPathSupplier; this.windows = windows;
    }

    public Result ensureInstalled() {
        Path installedPath = cliPathSupplier.get();
        if (installedPath != null) return verify(installedPath, false);
        if (!windows)
            return new Result(Status.UNSUPPORTED_PLATFORM, null, "Automatic installation is supported here only on Windows.");
        List<String> command = List.of("powershell.exe", "-NoProfile", "-NonInteractive", "-ExecutionPolicy", "Bypass",
                "-Command", "irm https://antigravity.google/cli/install.ps1 | iex");
        try {
            CommandResult install = runner.run(command, TIMEOUT);
            if (install.timedOut()) return new Result(Status.INSTALL_FAILED, null, "Google's installer timed out.");
            Path after = cliPathSupplier.get();
            if (install.exitCode() != 0 || after == null)
                return new Result(Status.INSTALL_FAILED, null, "Google's installer did not complete successfully.");
            return verify(after, true);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return new Result(Status.INSTALL_FAILED, null, "Google's installer was interrupted.");
        } catch (IOException | RuntimeException e) {
            return new Result(Status.INSTALL_FAILED, null, "Could not run Google's official installer.");
        }
    }

    private Result verify(Path executable, boolean installed) {
        try {
            CommandResult version = runner.run(List.of(executable.toString(), "--version"), Duration.ofSeconds(15));
            if (version.timedOut() || version.exitCode() != 0 || version.stdout().isBlank())
                return new Result(Status.VERIFICATION_FAILED, executable, "agy --version did not succeed.");
            return new Result(installed ? Status.INSTALLED : Status.READY, executable, "agy " + version.stdout().trim());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return new Result(Status.VERIFICATION_FAILED, executable, "agy --version was interrupted.");
        } catch (IOException | RuntimeException e) {
            return new Result(Status.VERIFICATION_FAILED, executable, "agy --version could not be run.");
        }
    }

    public enum Status { READY, INSTALLED, INSTALL_FAILED, VERIFICATION_FAILED, UNSUPPORTED_PLATFORM }
    public record Result(Status status, Path executable, String detail) {
        public boolean ready() { return status == Status.READY || status == Status.INSTALLED; }
    }
    public record CommandResult(int exitCode, String stdout, String stderr, boolean timedOut) { }
    @FunctionalInterface public interface CommandRunner { CommandResult run(List<String> command, Duration timeout) throws IOException, InterruptedException; }

    private static final class ProcessCommandRunner implements CommandRunner {
        @Override public CommandResult run(List<String> command, Duration timeout) throws IOException, InterruptedException {
            Process process = new ProcessBuilder(command).redirectErrorStream(false).start();
            CompletableFuture<String> stdout = CompletableFuture.supplyAsync(() -> read(process.getInputStream()));
            CompletableFuture<String> stderr = CompletableFuture.supplyAsync(() -> read(process.getErrorStream()));
            if (!process.waitFor(timeout.toMillis(), TimeUnit.MILLISECONDS)) {
                process.destroyForcibly(); process.waitFor(); return new CommandResult(-1, "", "", true);
            }
            return new CommandResult(process.exitValue(), stdout.join(), stderr.join(), false);
        }
        private String read(java.io.InputStream stream) {
            try { return new String(stream.readAllBytes(), StandardCharsets.UTF_8); }
            catch (IOException e) { return ""; }
        }
    }
}
