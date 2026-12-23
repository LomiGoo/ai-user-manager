package local.aiusermanager.providers.antigravity.usage;
import local.aiusermanager.providers.antigravity.installation.AntigravityExecutable;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

/** Reads the documented agy usage command's observed JSON structure. */
public final class AntigravityUsage {
    private static final Duration TIMEOUT = Duration.ofSeconds(20);
    private static final ObjectMapper JSON = new ObjectMapper();
    private final CommandRunner runner;
    private final Supplier<List<String>> commandSupplier;

    public AntigravityUsage() { this(new ProcessCommandRunner(), AntigravityExecutable::command); }
    public AntigravityUsage(CommandRunner runner) { this(runner, AntigravityExecutable::command); }
    public AntigravityUsage(CommandRunner runner, Supplier<List<String>> commandSupplier) {
        this.runner = runner; this.commandSupplier = commandSupplier;
    }

    public Result read() {
        List<String> executable = commandSupplier.get();
        if (executable == null) return new Result(Status.CLI_MISSING, List.of());
        List<String> command = new ArrayList<>(executable);
        command.add("usage"); command.add("--json");
        CommandResult response;
        try { response = runner.run(command, TIMEOUT); }
        catch (IOException e) { return new Result(Status.COMMAND_FAILED, List.of()); }
        catch (InterruptedException e) { Thread.currentThread().interrupt(); return new Result(Status.COMMAND_FAILED, List.of()); }
        if (response.timedOut()) return new Result(Status.TIMEOUT, List.of());
        if (response.exitCode() != 0) {
            String error = (response.stderr() + " " + response.stdout()).toLowerCase(java.util.Locale.ROOT);
            if (error.contains("auth") || error.contains("sign in") || error.contains("login") || error.contains("api key"))
                return new Result(Status.AUTHENTICATION_UNAVAILABLE, List.of());
            if (error.contains("network") || error.contains("connection") || error.contains("dns") || error.contains("socket"))
                return new Result(Status.NETWORK_ERROR, List.of());
            if (error.contains("http ") || error.contains("server error") || error.contains("backend") || error.contains("service unavailable"))
                return new Result(Status.API_ERROR, List.of());
            return new Result(Status.COMMAND_FAILED, List.of());
        }
        try {
            JsonNode root = JSON.readTree(response.stdout());
            JsonNode groups = root == null ? null : root.path("command").path("data").path("groups");
            if (groups == null || !groups.isArray()) return new Result(Status.NO_QUOTA_DATA, List.of());
            List<Quota> quotas = new ArrayList<>();
            for (JsonNode group : groups) {
                String groupName = text(group, "name");
                JsonNode buckets = group.path("buckets");
                if (groupName == null || !buckets.isArray()) continue;
                for (JsonNode bucket : buckets) {
                    String bucketName = text(bucket, "name");
                    JsonNode fraction = bucket.get("remaining_fraction");
                    String reset = text(bucket, "reset_time");
                    if (bucketName == null || fraction == null || !fraction.isNumber()) continue;
                    double remaining = fraction.doubleValue();
                    if (!Double.isFinite(remaining) || remaining < 0 || remaining > 1) continue;
                    quotas.add(new Quota(groupName, bucketName, remaining, reset));
                }
            }
            return new Result(quotas.isEmpty() ? Status.NO_QUOTA_DATA : Status.AVAILABLE, List.copyOf(quotas));
        } catch (IOException | RuntimeException e) { return new Result(Status.INVALID_RESPONSE, List.of()); }
    }

    private static String text(JsonNode node, String field) {
        JsonNode value = node.get(field);
        return value != null && value.isTextual() && !value.asText().isBlank() ? value.asText() : null;
    }

    public enum Status { AVAILABLE, NO_QUOTA_DATA, CLI_MISSING, AUTHENTICATION_UNAVAILABLE, TIMEOUT, NETWORK_ERROR, API_ERROR, COMMAND_FAILED, INVALID_RESPONSE }
    public record Quota(String modelGroup, String limitName, double remainingFraction, String resetTime) { }
    public record Result(Status status, List<Quota> quotas) { }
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
