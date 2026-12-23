package local.aiusermanager.providers.antigravity.usage;

import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Persists each account's last successful Antigravity quota response. */
public final class AntigravityUsageStore {
    private static final ObjectMapper JSON = new ObjectMapper();
    private final Path file;

    public AntigravityUsageStore() { this(defaultPath()); }
    public AntigravityUsageStore(Path file) { this.file = file.toAbsolutePath().normalize(); }

    public synchronized Map<String, AccountSnapshot> accounts() throws IOException {
        if (!Files.isRegularFile(file)) return Map.of();
        StoredData data = JSON.readValue(Files.readString(file, StandardCharsets.UTF_8), StoredData.class);
        Map<String, AccountSnapshot> result = new LinkedHashMap<>();
        if (data == null || data.accounts() == null) return Map.of();
        for (AccountSnapshot account : data.accounts()) {
            if (account != null && account.accountId() != null && !account.accountId().isBlank()
                    && account.quotas() != null && !account.quotas().isEmpty()) {
                result.put(account.accountId(), account);
            }
        }
        return Collections.unmodifiableMap(result);
    }

    public synchronized AccountSnapshot get(String accountId) throws IOException {
        return accounts().entrySet().stream()
                .filter(entry -> entry.getKey().equalsIgnoreCase(accountId))
                .map(Map.Entry::getValue).findFirst().orElse(null);
    }

    public synchronized void save(String accountId, AntigravityUsage.Result result, Instant fetchedAt) throws IOException {
        if (accountId == null || accountId.isBlank() || result == null
                || result.status() != AntigravityUsage.Status.AVAILABLE || result.quotas().isEmpty()) return;
        Map<String, AccountSnapshot> accounts = new LinkedHashMap<>(accounts());
        String key = accounts.keySet().stream().filter(value -> value.equalsIgnoreCase(accountId))
                .findFirst().orElse(accountId);
        List<QuotaSnapshot> quotas = new ArrayList<>();
        for (AntigravityUsage.Quota quota : result.quotas()) {
            if (quota == null || !Double.isFinite(quota.remainingFraction())
                    || quota.remainingFraction() < 0 || quota.remainingFraction() > 1) continue;
            quotas.add(new QuotaSnapshot(quota.modelGroup(), quota.limitName(), quota.remainingFraction(), quota.resetTime()));
        }
        if (quotas.isEmpty()) return;
        QuotaSnapshot primary = quotas.stream().filter(quota -> quota.limitName() != null
                        && quota.limitName().toLowerCase(java.util.Locale.ROOT).contains("weekly"))
                .findFirst().orElse(quotas.getFirst());
        quotas = List.of(primary);
        accounts.put(key, new AccountSnapshot(key, fetchedAt.toString(), List.copyOf(quotas)));
        Path parent = file.getParent();
        if (parent != null) Files.createDirectories(parent);
        Path temporary = file.resolveSibling(file.getFileName() + ".tmp");
        Files.writeString(temporary, JSON.writerWithDefaultPrettyPrinter()
                .writeValueAsString(new StoredData(List.copyOf(accounts.values()))), StandardCharsets.UTF_8);
        try {
            Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    public synchronized void retainAccounts(List<String> registeredAccountIds) throws IOException {
        Set<String> registered = registeredAccountIds.stream().map(value -> value.toLowerCase(java.util.Locale.ROOT))
                .collect(java.util.stream.Collectors.toSet());
        Map<String, AccountSnapshot> current = new LinkedHashMap<>(accounts());
        boolean changed = current.keySet().removeIf(accountId -> !registered.contains(accountId.toLowerCase(java.util.Locale.ROOT)));
        if (!changed) return;
        Path parent = file.getParent();
        if (parent != null) Files.createDirectories(parent);
        Path temporary = file.resolveSibling(file.getFileName() + ".tmp");
        Files.writeString(temporary, JSON.writerWithDefaultPrettyPrinter()
                .writeValueAsString(new StoredData(List.copyOf(current.values()))), StandardCharsets.UTF_8);
        try {
            Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private static Path defaultPath() {
        String local = System.getenv("LOCALAPPDATA");
        if (local != null && !local.isBlank()) return Path.of(local, "CodexUserManager", "antigravity-usage.json");
        return Path.of(System.getProperty("user.home", "."), ".codex-user-manager", "antigravity-usage.json");
    }

    public record AccountSnapshot(String accountId, String lastSuccessfulFetch, List<QuotaSnapshot> quotas) { }
    public record QuotaSnapshot(String modelGroup, String limitName, double remainingFraction, String resetTime) { }
    private record StoredData(List<AccountSnapshot> accounts) { }
}
