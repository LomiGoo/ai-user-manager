package local.aiusermanager.providers.antigravity.authentication;
import local.aiusermanager.providers.antigravity.installation.AntigravityExecutable;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Supplier;
import java.util.regex.Pattern;

/** Starts and ends Antigravity's own Google sign-in session through its supported CLI. */
public final class AntigravityGoogleSignIn {
    private static final Duration LOGIN_TIMEOUT = Duration.ofMinutes(5);
    private static final Duration LOGOUT_TIMEOUT = Duration.ofSeconds(15);
    private static final int MAX_LOG_DIAGNOSTIC_LENGTH = 1200;
    private static final Pattern URL = Pattern.compile("(?i)(?:\\b(?:https?|file)://[^\\s<>\\\"]+|\\baccounts\\.google\\.com/[^\\s<>\\\"]+)");
    private static final Pattern COOKIE = Pattern.compile("(?i)(\\b(?:set-cookie|cookie)\\s*:\\s*)[^\\r\\n]+");
    private static final Pattern SENSITIVE_VALUE = Pattern.compile(
            "(?i)(\\\"?\\b(?:access[_-]?token|refresh[_-]?token|id[_-]?token|session[_-]?token|client[_-]?secret|client[_-]?id|authorization|password|credentials?|secret|api[_-]?key|oauth[_-]?code|auth[_-]?code|token|code|state)\\b\\\"?\\s*[=:]\\s*)(\\\"?)([^\\s,;&\\\"}]+)(\\\"?)");
    private static final Pattern BEARER = Pattern.compile("(?i)\\bBearer\\s+[A-Za-z0-9._~+/-]+=*");
    private static final Pattern BASIC = Pattern.compile("(?i)\\bBasic\\s+[A-Za-z0-9+/]+=*");
    private static final Pattern EMAIL = Pattern.compile("(?i)\\b[A-Z0-9._%+-]+@[A-Z0-9.-]+\\.[A-Z]{2,}\\b");
    private final Supplier<List<String>> commandSupplier;
    private final CommandRunner runner;

    public AntigravityGoogleSignIn() {
        this(AntigravityExecutable::command, new ProcessCommandRunner());
    }

    public AntigravityGoogleSignIn(Supplier<List<String>> commandSupplier, CommandRunner runner) {
        this.commandSupplier = commandSupplier;
        this.runner = runner;
    }

    public Result login() { return run("login"); }
    public Result logout() { return run("logout"); }

    private Result run(String subcommand) {
        List<String> executable = commandSupplier.get();
        if (executable == null) return new Result(Status.CLI_MISSING);
        List<String> command = new ArrayList<>(executable);
        command.add(subcommand);
        try {
            CommandResult result = runner.run(command);
            Status status = classify(result);
            return new Result(status);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return new Result(Status.INTERRUPTED);
        } catch (IOException | RuntimeException e) {
            return new Result(Status.COMMAND_FAILED);
        }
    }

    private Status classify(CommandResult result) {
        if (result.timedOut()) return Status.TIMEOUT;
        String diagnostic = result.output() == null ? "" : result.output().toLowerCase(Locale.ROOT);
        if (diagnostic.contains("account verification is required")
                || diagnostic.contains("account verification required")
                || diagnostic.contains("verify your account to continue")
                || diagnostic.contains("validation_required")) {
            return Status.ACCOUNT_VERIFICATION_REQUIRED;
        }
        if (browserError(diagnostic)) return Status.BROWSER_ERROR;
        return result.exitCode() == 0 ? Status.SUCCEEDED : Status.COMMAND_FAILED;
    }

    private boolean browserError(String diagnostic) {
        return diagnostic.contains("failed to open browser")
                || diagnostic.contains("could not open browser")
                || diagnostic.contains("unable to open browser")
                || diagnostic.contains("failed to launch browser")
                || diagnostic.contains("could not launch browser")
                || diagnostic.contains("no browser found")
                || diagnostic.contains("browser launch failed")
                || diagnostic.contains("browser is unavailable");
    }

    static String sanitizeDiagnostic(String diagnostic) {
        if (diagnostic == null || diagnostic.isBlank()) return "no diagnostic output";
        String safe = URL.matcher(diagnostic).replaceAll("[redacted URL]");
        safe = COOKIE.matcher(safe).replaceAll("$1[redacted]");
        safe = BEARER.matcher(safe).replaceAll("Bearer [redacted]");
        safe = BASIC.matcher(safe).replaceAll("Basic [redacted]");
        safe = SENSITIVE_VALUE.matcher(safe).replaceAll("$1$2[redacted]$4");
        safe = EMAIL.matcher(safe).replaceAll("[redacted account]");
        safe = safe.replaceAll("[\\p{Cntrl}&&[^\\r\\n\\t]]", " ").replaceAll("\\s+", " ").trim();
        if (safe.length() > MAX_LOG_DIAGNOSTIC_LENGTH)
            safe = safe.substring(0, MAX_LOG_DIAGNOSTIC_LENGTH);
        return safe.isBlank() ? "no diagnostic output" : safe;
    }

    public enum Status {
        SUCCEEDED, CLI_MISSING, ACCOUNT_VERIFICATION_REQUIRED, BROWSER_ERROR, TIMEOUT, COMMAND_FAILED, INTERRUPTED
    }

    public record Result(Status status) {
        public Result(int exitCode) { this(exitCode == 0 ? Status.SUCCEEDED : Status.COMMAND_FAILED); }
        public boolean succeeded() { return status == Status.SUCCEEDED; }
    }

    public record CommandResult(int exitCode, String output, boolean timedOut) { }

    @FunctionalInterface public interface CommandRunner {
        CommandResult run(List<String> command) throws IOException, InterruptedException;
    }

    private static final class ProcessCommandRunner implements CommandRunner {
        @Override public CommandResult run(List<String> command) throws IOException, InterruptedException {
            // Keep OAuth output out of the TUI; it may contain a long sign-in URL or callback data.
            Process process = new ProcessBuilder(command).redirectErrorStream(true).start();
            InputStream stream = process.getInputStream();
            CompletableFuture<String> output = CompletableFuture.supplyAsync(() -> read(stream));
            String subcommand = command.getLast();
            Duration timeout = subcommand.equals("logout") ? LOGOUT_TIMEOUT : LOGIN_TIMEOUT;
            try {
                if (!process.waitFor(timeout.toMillis(), TimeUnit.MILLISECONDS)) {
                    process.destroyForcibly();
                    process.waitFor();
                    return new CommandResult(-1, collect(output, stream), true);
                }
                return new CommandResult(process.exitValue(), collect(output, stream), false);
            } catch (InterruptedException e) {
                process.destroyForcibly();
                throw e;
            }
        }

        private String read(java.io.InputStream stream) {
            try { return new String(stream.readAllBytes(), StandardCharsets.UTF_8); }
            catch (IOException ignored) { return ""; }
        }

        private String collect(CompletableFuture<String> output, InputStream stream) throws InterruptedException {
            try {
                return output.get(2, TimeUnit.SECONDS);
            } catch (ExecutionException | TimeoutException e) {
                try { stream.close(); }
                catch (IOException ignored) { }
                output.cancel(true);
                return "";
            }
        }
    }
}
