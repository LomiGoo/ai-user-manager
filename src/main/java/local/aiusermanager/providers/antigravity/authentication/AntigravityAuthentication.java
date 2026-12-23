package local.aiusermanager.providers.antigravity.authentication;
import local.aiusermanager.providers.antigravity.installation.AntigravityExecutable;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Uses the documented agy login status command without reading credentials. */
public final class AntigravityAuthentication {
    private static final Duration TIMEOUT = Duration.ofSeconds(10);
    private final CommandRunner runner;
    private final Supplier<List<String>> commandSupplier;
    private static final Pattern EMAIL = Pattern.compile(
            "(?im)^\\s*Signed in as\\s+([^\\s()]+@[^\\s()]+)\\s+\\([^)]+\\)\\.\\s*$");

    public AntigravityAuthentication() { this(new ProcessCommandRunner(), AntigravityExecutable::command); }
    public AntigravityAuthentication(CommandRunner runner, Supplier<List<String>> commandSupplier) {
        this.runner = runner;
        this.commandSupplier = commandSupplier;
    }

    public Status check() {
        return checkAccount().status();
    }

    public Account checkAccount() {
        List<String> executable = commandSupplier.get();
        if (executable == null) return new Account(Status.CLI_MISSING, null);
        var command = new java.util.ArrayList<>(executable);
        command.add("login");
        command.add("--status");
        try {
            CommandResult result = runner.run(command, TIMEOUT);
            if (result.timedOut()) return new Account(Status.TIMEOUT, null);
            if (result.exitCode() == 0) return new Account(Status.AUTHENTICATED, email(result.stdout()));
            String diagnostic = (result.stdout() + " " + result.stderr()).toLowerCase(java.util.Locale.ROOT);
            if (diagnostic.contains("expired") || diagnostic.contains("re-authenticate"))
                return new Account(Status.EXPIRED, null);
            if (result.exitCode() == 1) return new Account(Status.NOT_AUTHENTICATED, null);
            return new Account(Status.COMMAND_FAILED, null);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return new Account(Status.COMMAND_FAILED, null);
        } catch (IOException | RuntimeException e) {
            return new Account(Status.COMMAND_FAILED, null);
        }
    }

    private String email(String output) {
        Matcher matcher = EMAIL.matcher(output == null ? "" : output);
        return matcher.find() ? matcher.group(1) : null;
    }

    public enum Status { AUTHENTICATED, NOT_AUTHENTICATED, EXPIRED, CLI_MISSING, TIMEOUT, COMMAND_FAILED }
    public record Account(Status status, String email) { }
    public record CommandResult(int exitCode, String stdout, String stderr, boolean timedOut) { }
    @FunctionalInterface public interface CommandRunner {
        CommandResult run(List<String> command, Duration timeout) throws IOException, InterruptedException;
    }

    private static final class ProcessCommandRunner implements CommandRunner {
        @Override public CommandResult run(List<String> command, Duration timeout) throws IOException, InterruptedException {
            Process process = new ProcessBuilder(command).redirectErrorStream(false).start();
            CompletableFuture<String> stdout = CompletableFuture.supplyAsync(() -> read(process.getInputStream()));
            CompletableFuture<String> stderr = CompletableFuture.supplyAsync(() -> read(process.getErrorStream()));
            if (!process.waitFor(timeout.toMillis(), TimeUnit.MILLISECONDS)) {
                process.destroyForcibly();
                process.waitFor();
                return new CommandResult(-1, "", "", true);
            }
            return new CommandResult(process.exitValue(), stdout.join(), stderr.join(), false);
        }

        private String read(java.io.InputStream stream) {
            try { return new String(stream.readAllBytes(), StandardCharsets.UTF_8); }
            catch (IOException ignored) { return ""; }
        }
    }
}
