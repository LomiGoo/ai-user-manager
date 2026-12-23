package local.aiusermanager.providers.codex.usage;

import java.util.List;
import java.util.Map;

/** Immutable data returned by documented account and usage RPCs; null means unavailable. */
public final class UsageModels {
    private UsageModels() { }
    public record AccountInfo(boolean authenticated, String accountType, String planType,
                              boolean requiresOpenAiAuth, Map<String, String> metadata) { }
    public record Window(Double usedPercent, Long windowDurationMinutes, Long resetsAtEpochSeconds) { }
    public record RateLimit(String limitId, String limitName, Window primary, Window secondary,
                            String rateLimitReachedType, String planType) { }
    public record RateLimits(RateLimit primaryView, Map<String, RateLimit> byLimitId) { }
    public record DailyUsage(String startDate, Long tokens) { }
    public record TokenUsage(Long lifetimeTokens, Long peakDailyTokens, Long longestRunningTurnSeconds,
                             Long currentStreakDays, Long longestStreakDays, List<DailyUsage> dailyBuckets) { }
    public record AccountSnapshot(AccountInfo account, RateLimits rateLimits, TokenUsage tokenUsage) { }
}
