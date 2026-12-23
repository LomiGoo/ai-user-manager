package local.aiusermanager.providers.antigravity.usage;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class AntigravityUsageTest {
    @Test void parsesObservedOfficialJsonGroupsAndIndependentQuotaBuckets() {
        var result = usage("{\"command\":{\"data\":{\"groups\":[{\"name\":\"Gemini Models\",\"buckets\":[{\"name\":\"Weekly Limit Remaining\",\"remaining_fraction\":0.72,\"reset_time\":\"2030-01-01T00:00:00Z\"},{\"name\":\"Five-hour Limit Remaining\",\"remaining_fraction\":1.0,\"reset_time\":\"2030-01-02T00:00:00Z\"}]}]}}}").read();
        assertEquals(AntigravityUsage.Status.AVAILABLE, result.status());
        assertEquals(2, result.quotas().size());
        assertEquals("Gemini Models", result.quotas().get(0).modelGroup());
        assertEquals("Weekly Limit Remaining", result.quotas().get(0).limitName());
        assertEquals(0.72, result.quotas().get(0).remainingFraction());
        assertEquals("2030-01-01T00:00:00Z", result.quotas().get(0).resetTime());
    }

    @Test void invokesOfficialUsageJsonCommand() {
        var result = new AntigravityUsage((command, timeout) -> {
            assertEquals(List.of("agy", "usage", "--json"), command);
            assertEquals(Duration.ofSeconds(20), timeout);
            return new AntigravityUsage.CommandResult(0, "{}", "", false);
        }, () -> List.of("agy")).read();
        assertEquals(AntigravityUsage.Status.NO_QUOTA_DATA, result.status());
    }

    @Test void missingQuotaFieldsAreUnavailableInsteadOfZero() {
        var result = usage("{\"command\":{\"data\":{\"groups\":[{\"name\":\"Gemini Models\",\"buckets\":[{\"name\":\"Weekly Limit Remaining\"}]}]}}}").read();
        assertEquals(AntigravityUsage.Status.NO_QUOTA_DATA, result.status());
        assertTrue(result.quotas().isEmpty());
    }

    @Test void undocumentedLegacyFieldsAreNotGuessed() {
        var result = usage("{\"quotas\":[{\"model\":\"Gemini Pro\",\"remaining\":\"83%\"}]}").read();
        assertEquals(AntigravityUsage.Status.NO_QUOTA_DATA, result.status());
    }

    @Test void invalidJsonIsReportedWithoutThrowing() {
        assertEquals(AntigravityUsage.Status.INVALID_RESPONSE, usage("not-json").read().status());
    }

    @Test void missingCliIsReported() {
        assertEquals(AntigravityUsage.Status.CLI_MISSING,
                new AntigravityUsage((command, timeout) -> fail("runner should not run"), () -> null).read().status());
    }

    @Test void timeoutIsReported() {
        assertEquals(AntigravityUsage.Status.TIMEOUT,
                service(new AntigravityUsage.CommandResult(-1, "", "", true)).read().status());
    }

    @Test void authenticationFailureIsReportedWithoutPrintingCliError() {
        var result = service(new AntigravityUsage.CommandResult(1, "", "Please sign in", false)).read();
        assertEquals(AntigravityUsage.Status.AUTHENTICATION_UNAVAILABLE, result.status());
    }

    @Test void networkAndQuotaServiceErrorsAreDistinguished() {
        assertEquals(AntigravityUsage.Status.NETWORK_ERROR,
                service(new AntigravityUsage.CommandResult(1, "", "network connection failed", false)).read().status());
        assertEquals(AntigravityUsage.Status.API_ERROR,
                service(new AntigravityUsage.CommandResult(1, "", "HTTP 503 service unavailable", false)).read().status());
    }

    private AntigravityUsage usage(String json) {
        return service(new AntigravityUsage.CommandResult(0, json, "", false));
    }
    private AntigravityUsage service(AntigravityUsage.CommandResult response) {
        return new AntigravityUsage((command, timeout) -> response, () -> List.of("agy"));
    }
}
